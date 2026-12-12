package no.highres.audiobook.player

import android.content.Context
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.session.MediaSession
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import no.highres.audiobook.data.Book
import no.highres.audiobook.data.BookDao
import no.highres.audiobook.data.BookStatus
import no.highres.audiobook.data.Chapter
import no.highres.audiobook.data.StorageState

/** What the UI shows about the loaded book. Positions are in the whole book. */
data class NowPlaying(
    val book: Book,
    val chapters: List<Chapter>,
    val positionMs: Long,
    val durationMs: Long,
    val isPlaying: Boolean,
    val chapterIndex: Int,
    val speed: Float,
    val skipSilence: Boolean,
    val voiceBoost: Boolean,
    val sleepMode: SleepTimerMode,
    val sleepRemainingMs: Long?,
    /** True when the audio could not be played (missing, broken or unsupported file). */
    val playbackError: Boolean = false
) {
    val chapter: Chapter? get() = chapters.getOrNull(chapterIndex)
}

/**
 * Owns the one ExoPlayer and everything around it: book-level positions, chapters, saving, smart rewind,
 * speed and effects, and the sleep timer. [PlaybackService] exposes [sessionPlayer] to the system.
 * All methods must be called on the main thread.
 */
@OptIn(UnstableApi::class)
class PlaybackEngine(
    private val context: Context,
    private val books: BookDao,
    private val scope: CoroutineScope,
    val settings: PlaybackSettings
) {
    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(
                context,
                DefaultExtractorsFactory().setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)
            )
        )
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .build(),
            true
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build()

    /**
     * What the lock screen, notification, Bluetooth and Android Auto control. Previous/next and seek back/forward
     * become book-wide skips instead of jumping between files.
     */
    val sessionPlayer: Player = object : ForwardingPlayer(player) {
        override fun seekToPrevious() = skipBack()

        override fun seekToNext() = skipForward()

        override fun seekToPreviousMediaItem() = skipBack()

        override fun seekToNextMediaItem() = skipForward()

        override fun seekBack() = skipBack()

        override fun seekForward() = skipForward()

        override fun play() = playFromAnywhere()

        // The lock screen's Play after the end seeks to the default position of the current file first.
        // For a book that means the whole book from the start, not the start of its last file.
        override fun seekToDefaultPosition() {
            if (player.playbackState == Player.STATE_ENDED) restartBook() else super.seekToDefaultPosition()
        }

        override fun seekToDefaultPosition(mediaItemIndex: Int) {
            val ended = player.playbackState == Player.STATE_ENDED
            if (ended) restartBook() else super.seekToDefaultPosition(mediaItemIndex)
        }

        override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
            .addAll(
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_BACK,
                Player.COMMAND_SEEK_FORWARD
            )
            .build()

        override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)

        override fun getSeekBackIncrement(): Long = settings.skipBackMs

        override fun getSeekForwardIncrement(): Long = settings.skipForwardMs
    }

    private val _state = MutableStateFlow<NowPlaying?>(null)
    val state: StateFlow<NowPlaying?> = _state.asStateFlow()

    private class Prepared(
        val book: Book,
        val chapters: List<Chapter>,
        val timeline: BookTimeline,
        val items: List<MediaItem>,
        val startIndex: Int,
        val startPositionMs: Long
    )

    private val loadLock = Mutex()
    private var book: Book? = null
    private var chapters: List<Chapter> = emptyList()
    private var chapterStarts: List<Long> = emptyList()
    private var timeline = BookTimeline(emptyList())
    private var sleepMode: SleepTimerMode = SleepTimerMode.Off
    private var loudness: LoudnessEnhancer? = null
    private var ticker: Job? = null
    private var bookWatcher: Job? = null
    private var lastSavedAt = 0L
    private var lastTickAt = 0L
    private var pausedAtWallMs: Long? = null
    private var playbackError = false
    private val shake = ShakeDetector(context) { onShake() }

    init {
        player.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (isPlaying) onStartedPlaying() else onStoppedPlaying()
                    publish()
                }

                override fun onAudioSessionIdChanged(audioSessionId: Int) {
                    applyVoiceBoost(book?.voiceBoost == true)
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) markFinished()
                    if (playbackState == Player.STATE_READY) playbackError = false
                    publish()
                }

                override fun onPlayerError(error: PlaybackException) {
                    Log.w(TAG, "Playback failed", error)
                    playbackError = true
                    publish()
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int
                ) {
                    if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                        publish()
                        if (!player.isPlaying) saveNow()
                    }
                }
            }
        )
    }

    /**
     * Loads a book at its saved position, or just plays it if it is already loaded.
     * Returns false when the book has no audio on the phone (freed or downloading), so callers never seek or
     * control whatever other book is loaded.
     */
    suspend fun load(bookId: String, play: Boolean): Boolean = loadLock.withLock {
        if (book?.id == bookId) {
            if (play) playFromAnywhere()
            return@withLock true
        }
        val prepared = prepare(bookId) ?: return@withLock false
        // Pause first, so the old book gets its own pause time and position saved.
        if (player.isPlaying) player.pause()
        saveNow()
        apply(prepared)
        player.setMediaItems(prepared.items, prepared.startIndex, prepared.startPositionMs)
        player.prepare()
        player.playWhenReady = play
        publish()
        true
    }

    /** For a headset or car asking to resume after the app was closed: loads the last book without playing. */
    suspend fun prepareForResumption(): MediaSession.MediaItemsWithStartPosition? = loadLock.withLock {
        val id = book?.id ?: books.lastPlayed()?.id ?: return@withLock null
        val prepared = prepare(id) ?: return@withLock null
        apply(prepared)
        publish()
        MediaSession.MediaItemsWithStartPosition(prepared.items, prepared.startIndex, prepared.startPositionMs)
    }

    fun togglePlay() {
        if (player.isPlaying) player.pause() else playFromAnywhere()
    }

    fun skipBack() = seekTo(position() - settings.skipBackMs)

    fun skipForward() = seekTo(position() + settings.skipForwardMs)

    /** A seek the listener chose. Cancels smart rewind, because they picked this exact spot. */
    fun seekTo(bookMs: Long) {
        clearPause()
        val (index, pos) = timeline.toFile(bookMs)
        player.seekTo(index, pos)
        // "End of chapter" follows the listener to the chapter they moved to.
        if (sleepMode is SleepTimerMode.EndOfChapter) setSleepEndOfChapter()
        publish()
    }

    fun seekToChapter(index: Int) {
        chapters.getOrNull(index)?.let { seekTo(it.startMs) }
    }

    fun setSpeed(speed: Float) {
        player.playbackParameters = PlaybackParameters(speed.coerceIn(0.5f, 3f))
        saveAudio()
    }

    fun setSkipSilence(on: Boolean) {
        player.skipSilenceEnabled = on
        saveAudio()
    }

    fun setVoiceBoost(on: Boolean) {
        applyVoiceBoost(on)
        book = book?.copy(voiceBoost = on)
        saveAudio()
    }

    fun setSleep(mode: SleepTimerMode) {
        sleepMode = mode
        player.volume = 1f
        if (mode != SleepTimerMode.Off && player.isPlaying) shake.start() else shake.stop()
        publish()
    }

    fun setSleepMinutes(minutes: Int) = setSleep(SleepTimerMode.Minutes(minutes * 60_000L))

    /** Stops at the end of the chapter playing now. */
    fun setSleepEndOfChapter() {
        val chapter = chapters.getOrNull(chapterAt(chapterStarts, position())) ?: return
        setSleep(SleepTimerMode.EndOfChapter(chapter.endMs))
    }

    /** Stops and forgets the current book, for example before it is deleted. */
    fun unload() {
        if (player.isPlaying) player.pause()
        saveNow()
        player.stop()
        player.clearMediaItems()
        ticker?.cancel()
        bookWatcher?.cancel()
        setSleep(SleepTimerMode.Off)
        book = null
        chapters = emptyList()
        chapterStarts = emptyList()
        timeline = BookTimeline(emptyList())
        _state.value = null
    }

    /** Book-level position now. */
    fun position(): Long = timeline.toBook(player.currentMediaItemIndex, player.currentPosition)

    fun release() {
        saveNow()
        shake.stop()
        loudness?.release()
        player.release()
    }

    private suspend fun prepare(bookId: String): Prepared? {
        val b = books.get(bookId) ?: return null
        // A freed or downloading book has no audio on the phone yet.
        if (b.storage == StorageState.FREED || b.storage == StorageState.DOWNLOADING) return null
        val files = books.files(bookId)
        if (files.isEmpty()) return null
        val timeline = BookTimeline(files.map { it.durationMs })
        val artwork = b.coverPath?.let { Uri.fromFile(File(it)) }
        val items = files.map { f ->
            MediaItem.Builder()
                .setMediaId("${b.id}/${f.index}")
                .setUri(Uri.fromFile(File(f.localPath)))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(b.title)
                        .setArtist(b.author)
                        .setAlbumTitle(b.title)
                        .setArtworkUri(artwork)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK_CHAPTER)
                        .build()
                )
                .build()
        }
        val (index, pos) = timeline.toFile(b.positionMs)
        return Prepared(b, books.chapters(bookId), timeline, items, index, pos)
    }

    private fun apply(p: Prepared) {
        book = p.book
        chapters = p.chapters
        chapterStarts = p.chapters.map { it.startMs }
        timeline = p.timeline
        pausedAtWallMs = p.book.pausedAt
        setSleep(SleepTimerMode.Off)
        player.playbackParameters = PlaybackParameters(p.book.speed)
        player.skipSilenceEnabled = p.book.skipSilence
        applyVoiceBoost(p.book.voiceBoost)
        watchBook(p.book.id)
    }

    /** Keeps title, author, cover and status fresh when the user edits the book while it is loaded. */
    private fun watchBook(id: String) {
        bookWatcher?.cancel()
        bookWatcher = scope.launch {
            books.observe(id).collect { fresh ->
                val current = book
                if (fresh != null && current?.id == fresh.id) {
                    book = fresh.copy(voiceBoost = current.voiceBoost)
                    publish()
                }
            }
        }
    }

    private fun playFromAnywhere() {
        val b = book
        val atEnd = b != null && timeline.totalMs > 0 && position() >= timeline.totalMs - RESTART_WITHIN_MS
        if (player.playbackState == Player.STATE_ENDED || (b?.status == BookStatus.FINISHED && atEnd)) restartBook()
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
    }

    /** Listening again to a finished book: back to the start, and no longer finished. */
    private fun restartBook() {
        seekTo(0)
        book?.let { b ->
            book = b.copy(status = BookStatus.IN_PROGRESS)
            scope.launch { books.setStatus(b.id, BookStatus.IN_PROGRESS) }
        }
    }

    private fun clearPause() {
        if (pausedAtWallMs == null) return
        pausedAtWallMs = null
        book?.let { b -> scope.launch { books.setPausedAt(b.id, null) } }
    }

    private fun onStartedPlaying() {
        val pausedAt = pausedAtWallMs
        if (pausedAt != null) {
            val floor = chapterStarts.getOrNull(chapterAt(chapterStarts, position())) ?: 0L
            val target = SmartRewind.resumePositionMs(position(), System.currentTimeMillis() - pausedAt, floor)
            if (target < position()) {
                val (index, pos) = timeline.toFile(target)
                player.seekTo(index, pos)
            }
            clearPause()
        }
        if (sleepMode != SleepTimerMode.Off) shake.start()
        lastTickAt = SystemClock.elapsedRealtime()
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                tick()
                delay(TICK_MS)
            }
        }
    }

    private fun onStoppedPlaying() {
        ticker?.cancel()
        ticker = null
        shake.stop()
        if (player.playbackState == Player.STATE_ENDED || book == null) return
        val now = System.currentTimeMillis()
        pausedAtWallMs = now
        book?.let { b -> scope.launch { books.setPausedAt(b.id, now) } }
        saveNow()
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        sleepMode = SleepTimerLogic.advance(sleepMode, now - lastTickAt)
        lastTickAt = now
        val remaining = sleepRemaining()
        if (remaining != null) {
            player.volume = SleepTimerLogic.volume(remaining)
            if (SleepTimerLogic.shouldStop(remaining)) {
                player.pause()
                setSleep(SleepTimerMode.Off)
            }
        }
        if (now - lastSavedAt >= SAVE_EVERY_MS) saveNow()
        publish()
    }

    private fun onShake() {
        if (sleepMode == SleepTimerMode.Off) return
        sleepMode = SleepTimerLogic.extend(sleepMode, position(), player.playbackParameters.speed)
        player.volume = 1f
        publish()
    }

    private fun sleepRemaining(): Long? =
        SleepTimerLogic.remainingMs(sleepMode, position(), player.playbackParameters.speed)

    private fun applyVoiceBoost(on: Boolean) {
        loudness?.release()
        loudness = null
        if (!on) return
        val session = player.audioSessionId
        if (session == C.AUDIO_SESSION_ID_UNSET) return
        loudness = runCatching {
            LoudnessEnhancer(session).apply {
                setTargetGain(VOICE_BOOST_GAIN_MB)
                enabled = true
            }
        }.getOrNull()
    }

    private fun saveNow() {
        val b = book ?: return
        if (player.mediaItemCount == 0) return
        val pos = position()
        lastSavedAt = SystemClock.elapsedRealtime()
        book = b.copy(positionMs = pos)
        scope.launch { books.savePosition(b.id, pos, System.currentTimeMillis()) }
    }

    private fun saveAudio() {
        val b = book ?: return
        val speed = player.playbackParameters.speed
        val skip = player.skipSilenceEnabled
        val boost = b.voiceBoost
        book = b.copy(speed = speed, skipSilence = skip)
        scope.launch { books.saveAudio(b.id, speed, skip, boost) }
        publish()
    }

    private fun markFinished() {
        val b = book ?: return
        saveNow()
        scope.launch { books.setStatus(b.id, BookStatus.FINISHED) }
    }

    private fun publish() {
        val b = book ?: return
        val pos = position()
        _state.value = NowPlaying(
            book = b,
            chapters = chapters,
            positionMs = pos,
            durationMs = timeline.totalMs,
            isPlaying = player.isPlaying,
            chapterIndex = chapterAt(chapterStarts, pos),
            speed = player.playbackParameters.speed,
            skipSilence = player.skipSilenceEnabled,
            voiceBoost = b.voiceBoost,
            sleepMode = sleepMode,
            sleepRemainingMs = sleepRemaining(),
            playbackError = playbackError
        )
    }

    companion object {
        private const val TICK_MS = 500L
        private const val SAVE_EVERY_MS = 5_000L
        private const val VOICE_BOOST_GAIN_MB = 600
        private const val RESTART_WITHIN_MS = 5_000L
        private const val TAG = "PlaybackEngine"
    }
}
