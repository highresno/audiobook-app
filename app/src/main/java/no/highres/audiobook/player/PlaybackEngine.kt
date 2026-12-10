package no.highres.audiobook.player

import androidx.annotation.OptIn
import android.content.Context
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import no.highres.audiobook.data.Book
import no.highres.audiobook.data.BookDao
import no.highres.audiobook.data.BookStatus
import no.highres.audiobook.data.Chapter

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
    val sleepRemainingMs: Long?
) {
    val chapter: Chapter? get() = chapters.getOrNull(chapterIndex)
}

/**
 * Owns the one ExoPlayer and everything around it: book-level positions, chapters, saving, smart rewind,
 * speed and effects, and the sleep timer. [PlaybackService] exposes [player] to the system through a session.
 */
@OptIn(UnstableApi::class)
class PlaybackEngine(
    private val context: Context,
    private val books: BookDao,
    private val scope: CoroutineScope,
    private val settings: PlaybackSettings
) {
    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .build(),
            true
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .setSeekBackIncrementMs(settings.skipBackMs)
        .setSeekForwardIncrementMs(settings.skipForwardMs)
        .build()

    private val _state = MutableStateFlow<NowPlaying?>(null)
    val state: StateFlow<NowPlaying?> = _state.asStateFlow()

    private var book: Book? = null
    private var chapters: List<Chapter> = emptyList()
    private var timeline = BookTimeline(emptyList())
    private var sleepMode: SleepTimerMode = SleepTimerMode.Off
    private var loudness: LoudnessEnhancer? = null
    private var ticker: Job? = null
    private var lastSavedAt = 0L
    private var pausedAtWallMs: Long? = null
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
                    publish()
                }
            }
        )
    }

    /** Loads a book at its saved position. Does nothing if it is already loaded. */
    suspend fun load(bookId: String, play: Boolean) {
        if (book?.id == bookId) {
            if (play) player.play()
            return
        }
        saveNow()
        val b = books.get(bookId) ?: return
        val files = books.files(bookId)
        chapters = books.chapters(bookId)
        timeline = BookTimeline(files.map { it.durationMs })
        book = b
        pausedAtWallMs = b.pausedAt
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
        player.setMediaItems(items, index, pos)
        player.playbackParameters = PlaybackParameters(b.speed)
        player.skipSilenceEnabled = b.skipSilence
        applyVoiceBoost(b.voiceBoost)
        player.prepare()
        player.playWhenReady = play
        publish()
    }

    fun togglePlay() {
        if (player.isPlaying) player.pause() else player.play()
    }

    fun skipBack() = seekTo(position() - settings.skipBackMs)

    fun skipForward() = seekTo(position() + settings.skipForwardMs)

    fun seekTo(bookMs: Long) {
        val (index, pos) = timeline.toFile(bookMs)
        player.seekTo(index, pos)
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
        if (mode == SleepTimerMode.Off) shake.stop() else shake.start()
        publish()
    }

    fun setSleepMinutes(minutes: Int) =
        setSleep(SleepTimerMode.Minutes(SystemClock.elapsedRealtime() + minutes * 60_000L))

    /** Stops and forgets the current book, for example before it is deleted. */
    fun unload() {
        player.stop()
        player.clearMediaItems()
        ticker?.cancel()
        setSleep(SleepTimerMode.Off)
        book = null
        chapters = emptyList()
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

    private fun onStartedPlaying() {
        val pausedAt = pausedAtWallMs
        if (pausedAt != null) {
            val floor = _state.value?.chapter?.startMs ?: 0L
            val target = SmartRewind.resumePositionMs(position(), System.currentTimeMillis() - pausedAt, floor)
            if (target < position()) seekTo(target)
            pausedAtWallMs = null
            book?.let { b -> scope.launch { books.setPausedAt(b.id, null) } }
        }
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
        val now = System.currentTimeMillis()
        pausedAtWallMs = now
        book?.let { b -> scope.launch { books.setPausedAt(b.id, now) } }
        saveNow()
    }

    private fun tick() {
        val remaining = sleepRemaining()
        if (remaining != null) {
            player.volume = SleepTimerLogic.volume(remaining)
            if (SleepTimerLogic.shouldStop(remaining)) {
                player.pause()
                setSleep(SleepTimerMode.Off)
            }
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastSavedAt >= SAVE_EVERY_MS) saveNow()
        publish()
    }

    private fun onShake() {
        if (sleepMode == SleepTimerMode.Off) return
        sleepMode = SleepTimerLogic.extend(sleepMode, SystemClock.elapsedRealtime(), msToChapterEnd())
        player.volume = 1f
        publish()
    }

    private fun sleepRemaining(): Long? =
        SleepTimerLogic.remainingMs(sleepMode, SystemClock.elapsedRealtime(), msToChapterEnd())

    private fun msToChapterEnd(): Long {
        val pos = position()
        val chapter = chapters.getOrNull(chapterAt(chapters.map { it.startMs }, pos)) ?: return 0L
        val speed = player.playbackParameters.speed.coerceAtLeast(0.1f)
        return ((chapter.endMs - pos) / speed).toLong()
    }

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
        scope.launch { books.update(b.copy(status = BookStatus.FINISHED)) }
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
            chapterIndex = chapterAt(chapters.map { it.startMs }, pos),
            speed = player.playbackParameters.speed,
            skipSilence = player.skipSilenceEnabled,
            voiceBoost = b.voiceBoost,
            sleepMode = sleepMode,
            sleepRemainingMs = sleepRemaining()
        )
    }

    companion object {
        private const val TICK_MS = 500L
        private const val SAVE_EVERY_MS = 5_000L
        private const val VOICE_BOOST_GAIN_MB = 600
    }
}
