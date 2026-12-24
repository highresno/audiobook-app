package no.highres.audiobook.player

import android.content.Context
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.session.MediaSession
import java.time.LocalTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import no.highres.audiobook.R
import no.highres.audiobook.auto.CoverProvider
import no.highres.audiobook.data.Chapter
import no.highres.audiobook.data.SessionEnd
import no.highres.audiobook.net.online
import no.highres.audiobook.podcast.FeedChapters
import no.highres.audiobook.podcast.IntroOutro

/** What the UI shows about the loaded item (a book or an episode). Positions are in the whole item. */
data class NowPlaying(
    val item: PlayableItem,
    val chapters: List<Chapter>,
    /** Each chapter's image, by index, for an episode's feed chapters; empty for books. */
    val chapterImages: List<String?> = emptyList(),
    val positionMs: Long,
    /** 0 while a stream's length is not known yet. */
    val durationMs: Long,
    val isPlaying: Boolean,
    val chapterIndex: Int,
    val speed: Float,
    val skipSilence: Boolean,
    val voiceBoost: Boolean,
    val sleepMode: SleepTimerMode,
    val sleepRemainingMs: Long?,
    /** True when the audio could not be played (missing, broken or unsupported file, or no network for a stream). */
    val playbackError: Boolean = false,
    /** True when the error came from the network (a stream with no connection), so Play can try again. */
    val playbackOffline: Boolean = false,
    /** The minutes option the sleep timer was set with, so the sleep sheet can show it as chosen. */
    val sleepChoiceMinutes: Int? = null,
    /** Mono, even volume and EQ for what plays. */
    val sound: SoundChoices = SoundChoices(),
    /** True while Play was pressed but the audio isn't coming yet (a stream connecting). */
    val buffering: Boolean = false,
    /** The ambience that goes with this item now (own choice or Automatic), and whether Automatic picked it. */
    val ambience: ResolvedAmbience = ResolvedAmbience(null, auto = false)
) {
    val chapter: Chapter? get() = chapters.getOrNull(chapterIndex)
}

/**
 * Owns the one ExoPlayer and everything around it: item-level positions, chapters, saving, smart rewind,
 * speed and effects, intro and outro skips, and the sleep timer. [PlaybackService] exposes [sessionPlayer] to the
 * system. All methods must be called on the main thread.
 */
@OptIn(UnstableApi::class)
class PlaybackEngine(
    private val context: Context,
    private val store: ListeningStore,
    private val scope: CoroutineScope,
    initialSettings: PlaybackSettings,
    private val upNext: UpNext,
    private val sessions: SessionRecorder,
    /** Called when the listener pauses, so the place they stopped reaches the Drive backup soon. */
    private val onPaused: () -> Unit = {},
    /** An episode's feed chapters (`podcast:chapters`); empty when it has none or they can't be fetched. */
    private val feedChapters: suspend (PlayableItem) -> List<FeedChapters.Entry> = { emptyList() },
    /** Plays the background sound under the narration (ADR 0008). Tests leave it silent. */
    private val ambienceOut: AmbienceOutput = AmbienceOutput.None,
    /** Measures a book's narration level (RMS dBFS) from its files; null when it can't. */
    private val measureLoudness: suspend (bookId: String) -> Float? = { null },
    /** Mixes to mono when the book or podcast asks for it; part of the player's audio chain. */
    private val mono: MonoAudioProcessor = MonoAudioProcessor(),
    /** Whether the phone has a network, for streams that lost theirs. */
    private val online: () -> Flow<Boolean> = { context.online() },
    /** Where the player is built from. Tests hand in one with a fake clock and fake renderers. */
    playerBuilder: (Context) -> ExoPlayer.Builder = { ExoPlayer.Builder(it, SoundRenderers(it, mono)) }
) {
    // Podcast hosts often redirect from http to https through trackers; Media3 refuses that unless allowed.
    private val dataSources = DefaultDataSource.Factory(
        context,
        DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent(USER_AGENT)
    )

    // Books: exact MP3 seeking from an index built while reading local files.
    private val fileSources = DefaultMediaSourceFactory(
        dataSources,
        DefaultExtractorsFactory().setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)
    )

    // Streams: index seeking would download everything up to the seek target, so estimate from the bitrate instead.
    private val streamSources = DefaultMediaSourceFactory(
        dataSources,
        DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
    )

    // What the player uses for items it is handed directly (resuming from a headset or the lock screen): pick by
    // address, so a resumed stream never reads everything up to the saved position first.
    private val sourcesByAddress = object : MediaSource.Factory by fileSources {
        override fun createMediaSource(mediaItem: MediaItem): MediaSource {
            val scheme = mediaItem.localConfiguration?.uri?.scheme
            val stream = scheme == "http" || scheme == "https"
            return (if (stream) streamSources else fileSources).createMediaSource(mediaItem)
        }
    }

    val player: ExoPlayer = playerBuilder(context)
        .setMediaSourceFactory(sourcesByAddress)
        .setAudioAttributes(AUDIO_ATTRIBUTES, !initialSettings.mixWithOthers)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()

    /**
     * What the lock screen, notification, Bluetooth and Android Auto control. Previous/next and seek back/forward
     * become item-wide skips instead of jumping between files.
     */
    val sessionPlayer: Player = object : ForwardingPlayer(player) {
        override fun seekToPrevious() = skipBack()

        override fun seekToNext() = skipForward()

        override fun seekToPreviousMediaItem() = skipBack()

        override fun seekToNextMediaItem() = skipForward()

        override fun seekBack() = skipBack()

        override fun seekForward() = skipForward()

        override fun play() = playFromAnywhere()

        // The lock screen, notification and car show the whole book: for a book made of many files, positions
        // and length are book-wide instead of the current file's (a single-file book already is the whole book).
        override fun getCurrentPosition(): Long = if (bookWide()) position() else super.getCurrentPosition()

        override fun getContentPosition(): Long = if (bookWide()) position() else super.getContentPosition()

        override fun getDuration(): Long = if (bookWide()) timeline.totalMs else super.getDuration()

        override fun getContentDuration(): Long = if (bookWide()) timeline.totalMs else super.getContentDuration()

        override fun getBufferedPosition(): Long = if (bookWide()) {
            timeline.toBook(player.currentMediaItemIndex, player.bufferedPosition)
        } else {
            super.getBufferedPosition()
        }

        override fun getContentBufferedPosition(): Long = bufferedPosition

        // The notification seekbar and Bluetooth seeks: route them through the engine, so they cancel smart rewind
        // and move an "End of chapter" timer like any other seek. Book-wide when the position shown is book-wide.
        override fun seekTo(positionMs: Long) = this@PlaybackEngine.seekTo(
            if (bookWide()) positionMs else timeline.toBook(player.currentMediaItemIndex, positionMs)
        )

        // Speed changed from the car or another controller is remembered like a change in the app.
        override fun setPlaybackParameters(playbackParameters: PlaybackParameters) = setSpeed(playbackParameters.speed)

        override fun setPlaybackSpeed(speed: Float) = setSpeed(speed)

        override fun seekTo(mediaItemIndex: Int, positionMs: Long) =
            this@PlaybackEngine.seekTo(timeline.toBook(mediaItemIndex, positionMs))

        // The lock screen's Play after the end seeks to the default position of the current file first.
        // For a book that means the whole book from the start, not the start of its last file.
        override fun seekToDefaultPosition() {
            if (player.playbackState == Player.STATE_ENDED) restartItem() else super.seekToDefaultPosition()
        }

        override fun seekToDefaultPosition(mediaItemIndex: Int) {
            val ended = player.playbackState == Player.STATE_ENDED
            if (ended) restartItem() else super.seekToDefaultPosition(mediaItemIndex)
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

        // Android Auto: a picked row is loaded by the engine first (PlaybackService), then the session hands
        // the engine's own items back here. They are already loaded, so loading them again is skipped.
        override fun setMediaItems(mediaItems: List<MediaItem>, resetPosition: Boolean) {
            if (!isLoaded(mediaItems)) super.setMediaItems(mediaItems, resetPosition)
        }

        override fun setMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long) {
            if (!isLoaded(mediaItems)) super.setMediaItems(mediaItems, startIndex, startPositionMs)
        }

        override fun setMediaItems(mediaItems: List<MediaItem>) {
            if (!isLoaded(mediaItems)) super.setMediaItems(mediaItems)
        }
    }

    /** A loaded book of several files whose lengths are all known: shown book-wide outside the app. */
    private fun bookWide(): Boolean {
        val it = item ?: return false
        val files = timeline.fileDurationsMs
        return !it.isEpisode && files.size > 1 && files.all { d -> d > 0 }
    }

    /**
     * True when [items] are exactly the files the player holds now for the loaded item. Checks the player itself,
     * not just the engine's note of what is loaded, so a resume from a headset is never skipped into an empty player.
     */
    private fun isLoaded(items: List<MediaItem>): Boolean = PlayerItems.alreadyLoaded(
        loadedItemId = item?.id,
        requestedIds = items.map { it.mediaId },
        playerIds = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
    )

    /** What Android Auto is told plays now, right after [load]: the loaded files and where in them. */
    fun sessionItemsNow(): MediaSession.MediaItemsWithStartPosition? {
        if (item == null || player.mediaItemCount == 0) return null
        val items = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
        return MediaSession.MediaItemsWithStartPosition(items, player.currentMediaItemIndex, player.currentPosition)
    }

    /** Skip intervals, smart rewind and the sleep timer's shake and fade, kept up to date from Settings. */
    var settings: PlaybackSettings = initialSettings
        set(value) {
            val automaticChanged = value.automaticAmbience != field.automaticAmbience
            // "Mix with other apps": without audio focus, music in another app no longer pauses us, and we don't
            // pause it.
            if (value.mixWithOthers != field.mixWithOthers) {
                player.setAudioAttributes(AUDIO_ATTRIBUTES, !value.mixWithOthers)
            }
            field = value
            if (automaticChanged) applyAmbience()
            // Turned off while a timer runs: stop listening for shakes, and bring a fading volume back up.
            if (!value.shake) {
                shake.stop()
            } else if (sleepMode != SleepTimerMode.Off && player.isPlaying) {
                shake.start()
            }
            if (!value.fade) setVoiceVolume(1f)
        }

    private val _state = MutableStateFlow<NowPlaying?>(null)
    val state: StateFlow<NowPlaying?> = _state.asStateFlow()

    private class Prepared(
        val item: PlayableItem,
        val chapters: List<Chapter>,
        val timeline: BookTimeline,
        val items: List<MediaItem>,
        val streams: Boolean,
        val startIndex: Int,
        val startPositionMs: Long,
        val pendingStartMs: Long?
    )

    private val loadLock = Mutex()
    private var item: PlayableItem? = null
    private var chapters: List<Chapter> = emptyList()
    private var chapterImages: List<String?> = emptyList()
    private var feedEntries: List<FeedChapters.Entry> = emptyList()
    private var chapterStarts: List<Long> = emptyList()
    private var timeline = BookTimeline(emptyList())
    private var sleepMode: SleepTimerMode = SleepTimerMode.Off
    private var sleepChoiceMinutes: Int? = null
    private var loudness: LoudnessEnhancer? = null
    private val soundEffects = SoundEffects()
    private var ticker: Job? = null
    private var itemWatcher: Job? = null
    private var lastSavedAt = 0L
    private var lastTickAt = 0L
    private var pausedAtWallMs: Long? = null

    /** Read from other threads by the updater: whether something plays or is about to, and when it last did. */
    @Volatile var wantsToPlay = false
        private set

    @Volatile var lastActiveWallMs = 0L
        private set

    /**
     * Android Auto or a car's media app is connected to the session (set by the playback service). A sleep timer
     * that runs when the car connects is stopped: the book must not stop in the middle of a drive.
     */
    @Volatile var carConnected = false
        set(value) {
            val connected = value && !field
            field = value
            if (connected) scope.launch { if (sleepMode != SleepTimerMode.Off) setSleep(SleepTimerMode.Off) }
        }
    private var playbackError = false
    private var playbackOffline = false

    /** Set while the engine itself seeks (placing a saved position), so History doesn't log it as a jump. */
    private var placingSeek = false

    /** When playing started while a saved position still waited for file lengths (elapsed realtime). */
    private var pendingPlayingSince: Long? = null

    /** The player has been ready since the item was loaded: only then can an "ended" mean the real end. */
    private var readySinceLoad = false

    /** True from Play until a real stop; a seek's buffering while playing is not a stop. */
    private var listening = false

    /** Something has actually been heard since this item loaded (a load or seek alone is not listening). */
    private var playedSinceLoad = false

    /** Counts loads, so an automatic Up next start never replaces something the listener just chose. */
    private var loadGeneration = 0

    /**
     * A saved book position that can't be placed yet because some file lengths are unknown (0). It is placed once
     * the player has measured them; until then the saved position is not overwritten.
     */
    private var pendingStartMs: Long? = null

    /** Why playing is about to stop, for the listening session; a plain pause when not set. */
    private var stopReason: SessionEnd? = null
    private val shake = ShakeDetector(context) { onShake() }

    init {
        player.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    lastActiveWallMs = System.currentTimeMillis()
                    if (isPlaying) {
                        if (!listening) {
                            listening = true
                            playedSinceLoad = true
                            onStartedPlaying()
                        }
                    } else if (listening && !isBuffering()) {
                        listening = false
                        onStoppedPlaying()
                    }
                    publish()
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    wantsToPlay = playWhenReady
                    lastActiveWallMs = System.currentTimeMillis()
                    if (!playWhenReady && networkWait != null) {
                        stopWaitingForNetwork()
                        publish()
                    }
                    // Paused while a seek was still buffering: that is a real stop.
                    if (!playWhenReady && listening && !player.isPlaying) {
                        listening = false
                        onStoppedPlaying()
                        publish()
                    }
                }

                override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                    learnFileDurations()
                }

                override fun onAudioSessionIdChanged(audioSessionId: Int) {
                    applyVoiceBoost(item?.voiceBoost == true)
                    item?.let { applySound(it.sound) }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) {
                        // An empty player, or one that never got ready, has not played anything to the end.
                        if (EndOfItem.reachedRealEnd(player.mediaItemCount, readySinceLoad)) {
                            markFinished()
                            endOfItem(stoppedBySleep = false)
                        }
                    }
                    if (playbackState == Player.STATE_READY) {
                        readySinceLoad = true
                        playbackError = false
                        playbackOffline = false
                        stopWaitingForNetwork()
                        learnStreamDuration()
                    }
                    // Ended or failed while buffering: no isPlaying change will come, so stop here.
                    if (listening && !player.isPlaying && !isBuffering()) {
                        listening = false
                        onStoppedPlaying()
                    }
                    publish()
                }

                override fun onPlayerError(error: PlaybackException) {
                    Log.w(TAG, "Playback failed", error)
                    playbackError = true
                    // Nothing can be heard after an error, so an app update need not wait for this item.
                    wantsToPlay = false
                    placingSeek = false
                    playbackOffline = error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                        error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                    publish()
                    if (playbackOffline && player.playWhenReady) resumeWhenOnline()
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int
                ) {
                    if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                        if (placingSeek) {
                            placingSeek = false
                        } else {
                            sessions.seeked(
                                timeline.toBook(oldPosition.mediaItemIndex, oldPosition.positionMs),
                                position()
                            )
                        }
                        publish()
                        if (!listening) saveNow()
                    }
                }
            }
        )
    }

    /**
     * Loads a book or an episode at its saved position, or just plays it if it is already loaded.
     * Returns false when the item has no audio on the phone (a freed or downloading book), so callers never seek
     * or control whatever other item is loaded.
     */
    suspend fun load(id: String, play: Boolean): Boolean = loadLock.withLock { loadLocked(id, play) }

    /**
     * Up next starting [id] after an item ended, unless the listener has loaded something since [generation]. The
     * check sits under the load lock, so a pick made while the queue was being read always wins.
     */
    private suspend fun loadUnlessMoved(id: String, generation: Int): Boolean = loadLock.withLock {
        if (loadGeneration != generation) return@withLock false
        val started = loadLocked(id, play = true)
        // Nothing was loaded (a book only in Drive): the next queued item is still measured against the same pick.
        if (!started) loadGeneration = generation
        started
    }

    private suspend fun loadLocked(id: String, play: Boolean): Boolean {
        loadGeneration++
        // A seek of the engine's own that never reported back must not hide the next real jump from History.
        placingSeek = false
        if (item?.id == id) {
            if (play) playFromAnywhere()
            return true
        }
        val prepared = prepare(id) ?: return false
        // Pause first, so the old item gets its own pause time and position saved.
        if (listening || player.isPlaying) {
            stopReason = SessionEnd.SWITCHED
            player.pause()
        }
        saveNow()
        apply(prepared)
        val factory = if (prepared.streams) streamSources else fileSources
        val sources: List<MediaSource> = prepared.items.map(factory::createMediaSource)
        player.setMediaSources(sources, prepared.startIndex, prepared.startPositionMs)
        // Shown in the mini player only: nothing is read (or streamed) until the first Play.
        if (play) player.prepare()
        player.playWhenReady = play
        publish()
        return true
    }

    /** Listen again / Play from the start. */
    suspend fun playFromStart(id: String): Boolean = playAt(id, 0)

    /**
     * Plays [id] from [positionMs]: a chapter, a bookmark, History's Go back. It is placed there before any sound, so
     * the old spot is never heard for a moment first. Returns false when the item has no audio on the phone, so
     * nothing else moves.
     */
    suspend fun playAt(id: String, positionMs: Long): Boolean = loadLock.withLock {
        if (!loadLocked(id, play = false)) return@withLock false
        seekTo(positionMs)
        if (!listening && !player.isPlaying) playFromAnywhere()
        true
    }

    /** For a headset or car asking to resume after the app was closed: loads the last item without playing. */
    suspend fun prepareForResumption(): MediaSession.MediaItemsWithStartPosition? = loadLock.withLock {
        sessionItemsNow()?.let { return@withLock it }
        val id = item?.id ?: store.lastPlayableId() ?: return@withLock null
        val prepared = prepare(id) ?: store.lastPlayableId()?.takeIf { it != id }?.let { prepare(it) }
            ?: return@withLock null
        apply(prepared)
        // Give the player the files now, with the right source for each, so the session's own set of the same
        // items is skipped and its Play starts this item at its saved place.
        val factory = if (prepared.streams) streamSources else fileSources
        player.setMediaSources(
            prepared.items.map(factory::createMediaSource),
            prepared.startIndex,
            prepared.startPositionMs
        )
        publish()
        MediaSession.MediaItemsWithStartPosition(prepared.items, prepared.startIndex, prepared.startPositionMs)
    }

    /** Waits for the network after a stream was cut off (see [resumeWhenOnline]). Null when not waiting. */
    private var networkWait: Job? = null

    /**
     * A stream lost its network (a tunnel, a lift): it goes on by itself once there is one again, for a few minutes.
     * It counts as playing meanwhile, so the button says Pause, and a pause or another item ends the wait.
     */
    private fun resumeWhenOnline() {
        if (networkWait != null) return
        wantsToPlay = true
        networkWait = scope.launch {
            withTimeoutOrNull(NETWORK_WAIT_FOR_MS) {
                while (isActive) {
                    delay(NETWORK_WAIT_EVERY_MS)
                    online().first { it }
                    if (player.playbackState == Player.STATE_IDLE) {
                        wantsToPlay = true
                        player.prepare()
                    }
                }
            }
            // Given up: only the listener starts it again.
            networkWait = null
            player.pause()
            wantsToPlay = false
            publish()
        }
        publish()
    }

    private fun stopWaitingForNetwork() {
        networkWait?.cancel()
        networkWait = null
    }

    /** Id of the book or episode loaded now, if any. */
    fun loadedId(): String? = item?.id

    fun togglePlay() {
        if (listening || player.isPlaying || networkWait != null) player.pause() else playFromAnywhere()
    }

    /** Waiting for audio after a seek (or a slow stream) while meant to play: not a pause. */
    private fun isBuffering(): Boolean = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING

    fun skipBack() = seekTo(listenerPosition() - settings.skipBackMs)

    fun skipForward() = seekTo(SkipRules.forwardTarget(listenerPosition(), settings.skipForwardMs, knownDuration()))

    /**
     * Where the listener is in the item. While a saved place waits for file lengths it is that saved place, not
     * the spot the player waits at, so a skip moves from where the listener really is.
     */
    private fun listenerPosition(): Long = pendingStartMs ?: position()

    /** A seek the listener chose. Cancels smart rewind, because they picked this exact spot. */
    fun seekTo(itemMs: Long) {
        clearPause()
        val target = itemMs.coerceAtLeast(0L)
        if (pendingStartMs != null && !FileDurations.canPlace(timeline.fileDurationsMs, target)) {
            // Still behind a file of unknown length: the new place waits too, and nothing is saved meanwhile, so
            // the saved position is never overwritten with the spot the player waits at.
            pendingStartMs = target
            publish()
            return
        }
        pendingStartMs = null
        val (index, pos) = timeline.toFile(target)
        player.seekTo(index, pos)
        // "End of chapter" follows the listener to the chapter they moved to.
        if (sleepMode is SleepTimerMode.EndOfChapter) stopAtEndOfChapter()
        publish()
    }

    /** Renames a chapter, and shows the new name at once when its book is the one loaded. */
    fun renameChapter(bookId: String, index: Int, title: String) {
        scope.launch { store.renameChapter(bookId, index, title) }
        if (item?.id != bookId) return
        chapters = chapters.map { if (it.index == index) it.copy(title = title) else it }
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
        item = item?.copy(voiceBoost = on)
        saveAudio()
    }

    /** Mono, even volume and EQ for the loaded book or podcast; remembered like speed. */
    fun setSound(choices: SoundChoices) {
        val it = item ?: return
        item = it.copy(sound = choices)
        applySound(choices)
        saveAudio()
    }

    /** Ambience for the loaded book or podcast; remembered like speed. */
    fun setAmbience(choice: AmbienceChoice) {
        val it = item ?: return
        val clean = choice.copy(volume = choice.volume.coerceIn(0, 100))
        item = it.copy(ambience = clean)
        applyAmbience()
        scope.launch { store.saveAmbience(it, clean) }
    }

    /** What ambience goes with the loaded item now, and how loud. Safe to call again: the output skips no-ops. */
    private fun applyAmbience() {
        val it = item
        if (it == null) {
            ambienceOut.show(null, 0f)
            return
        }
        val resolved = AmbienceRules.resolve(it.ambience, settings.automaticAmbience, it.genre, it.isEpisode)
        ambienceOut.show(resolved.ambience, AmbienceRules.gain(it.ambience.volume, it.loudnessDb))
        if (resolved.ambience != null) measureLoudnessIfNeeded(it)
        publish()
    }

    /** Books whose level was measured (or tried) since the app started: each is tried once. */
    private val loudnessTried = mutableSetOf<String>()

    /** A book's narration level is measured once, the first time it has ambience, so the ambience can match it. */
    private fun measureLoudnessIfNeeded(it: PlayableItem) {
        if (it.isEpisode || it.loudnessDb != null || !loudnessTried.add(it.id)) return
        scope.launch {
            val db = withTimeoutOrNull(LOUDNESS_TIMEOUT_MS) { runCatching { measureLoudness(it.id) }.getOrNull() }
            // The item watcher brings the saved level back into the loaded item, and applies it.
            if (db != null) store.saveLoudness(it.id, db)
        }
    }

    /**
     * Set when the sleep timer stops playing: the ambience stays silent until the next Play, instead of coming back
     * up for a moment when the timer resets the volume.
     */
    private var ambienceHeld = false

    /** The narration's volume, and the ambience's with it, so the sleep timer's fade lowers both. */
    private fun setVoiceVolume(volume: Float) {
        player.volume = volume
        if (!ambienceHeld) ambienceOut.setFade(volume)
    }

    /** The volume slider moving in the speed sheet: heard at once, saved by [setAmbience] when let go. */
    fun previewAmbienceVolume(volume: Int) {
        val it = item ?: return
        val resolved = AmbienceRules.resolve(it.ambience, settings.automaticAmbience, it.genre, it.isEpisode)
        ambienceOut.show(resolved.ambience, AmbienceRules.gain(volume, it.loudnessDb))
    }

    private fun applySound(choices: SoundChoices) {
        mono.enabled = choices.mono
        soundEffects.apply(player.audioSessionId, choices)
    }

    fun setSleep(mode: SleepTimerMode) {
        sleepMode = mode
        if (mode !is SleepTimerMode.Minutes) sleepChoiceMinutes = null
        setVoiceVolume(1f)
        if (mode != SleepTimerMode.Off && settings.shake &&
            (listening || player.isPlaying)
        ) {
            shake.start()
        } else {
            shake.stop()
        }
        publish()
    }

    fun setSleepMinutes(minutes: Int) {
        sleepChoiceMinutes = minutes
        setSleep(SleepTimerMode.Minutes(minutes * 60_000L))
        sleepTouched()
    }

    /** The listener set or extended the timer: they are awake here, and a timer set while paused waits from now. */
    private fun sleepTouched() {
        sessions.awakeAt(position())
        if (!listening) sleepIdleSince = SystemClock.elapsedRealtime()
    }

    /** Ten more minutes, from the sleep sheet or a shake of the phone. Also brings a fading volume back up. */
    fun extendSleep() {
        if (sleepMode == SleepTimerMode.Off || SleepTimerLogic.waitsForLength(sleepMode)) return
        sleepMode = SleepTimerLogic.extend(sleepMode, position(), player.playbackParameters.speed)
        sleepTouched()
        setVoiceVolume(1f)
        publish()
    }

    /** Stops at the end of the chapter playing now, or of the episode (which has no chapters). */
    fun setSleepEndOfChapter() {
        stopAtEndOfChapter()
        sleepTouched()
    }

    private fun stopAtEndOfChapter() {
        if (chapters.isEmpty()) {
            val total = knownDuration()
            if (total > 0) {
                setSleep(SleepTimerMode.EndOfChapter(EndOfItem.episodeEndMs(total, item?.outroSkipSec ?: 0)))
            } else {
                // A stream may not know its length yet: the timer shows "End of episode" now and gets its stop
                // point as soon as the length is known.
                setSleep(SleepTimerMode.EndOfChapter(SleepTimerLogic.END_NOT_KNOWN_MS))
            }
            return
        }
        val index = chapterAt(chapterStarts, position())
        val chapter = chapters.getOrNull(index) ?: return
        // An episode's last chapter ends with the episode: wait for a stream's length like "End of episode".
        if (item?.isEpisode == true && index == chapters.lastIndex) {
            val total = knownDuration()
            val end = if (total >
                0
            ) {
                EndOfItem.episodeEndMs(total, item?.outroSkipSec ?: 0)
            } else {
                SleepTimerLogic.END_NOT_KNOWN_MS
            }
            setSleep(SleepTimerMode.EndOfChapter(end))
            return
        }
        setSleep(SleepTimerMode.EndOfChapter(chapter.endMs))
    }

    /**
     * Marks the loaded item finished (a book) or played (an episode), or not, from a menu. Returns false when [id]
     * is not the loaded item, so the caller saves it directly. Finishing pauses; "not finished" near the end goes
     * back to the start, or Play would end it again at once. [keepPlace] (Undo) leaves the place alone.
     */
    suspend fun setFinished(id: String, finished: Boolean, keepPlace: Boolean = false): Boolean {
        val it = item?.takeIf { i -> i.id == id } ?: return false
        // Change the flag before pausing, so the pause's own save already knows.
        item = it.copy(finished = finished)
        if (finished) {
            player.pause()
        } else if (!keepPlace) {
            val total = knownDuration()
            if (total > 0 && position() >= total - NEAR_END_MS) {
                seekTo(if (it.isEpisode) IntroOutro.startPositionMs(0, it.introSkipSec, total) else 0L)
            }
        }
        saveNow()
        store.setFinished(item ?: it, finished)
        if (!it.isEpisode) {
            if (finished) sessions.finishedByHand(it.id, position()) else sessions.unfinishedByHand(it.id)
        }
        publish()
        return true
    }

    /** A book that is not loaded was marked finished from a menu: it counts in the stats like one listened to the end. */
    fun recordFinishedByHand(bookId: String, positionMs: Long) = sessions.finishedByHand(bookId, positionMs)

    /** A book that is not loaded was marked not finished: it leaves "finished this year" again. */
    fun recordUnfinishedByHand(bookId: String) = sessions.unfinishedByHand(bookId)

    /**
     * Stops and forgets the loaded item if [match] says so, for example before its files are deleted. It waits for
     * a load in flight, so a Play pressed a moment earlier can't bring the item back after this.
     */
    suspend fun unloadIf(match: (PlayableItem) -> Boolean) = loadLock.withLock {
        if (item?.let(match) == true) unloadLocked()
    }

    private fun unloadLocked() {
        loadGeneration++
        placingSeek = false
        if (player.isPlaying) player.pause()
        saveNow()
        stopWaitingForNetwork()
        player.stop()
        player.clearMediaItems()
        ticker?.cancel()
        itemWatcher?.cancel()
        setSleep(SleepTimerMode.Off)
        item = null
        pendingStartMs = null
        pendingPlayingSince = null
        chapters = emptyList()
        chapterStarts = emptyList()
        chapterImages = emptyList()
        feedEntries = emptyList()
        timeline = BookTimeline(emptyList())
        ambienceOut.setPlaying(false)
        ambienceOut.show(null, 0f)
        _state.value = null
    }

    /** Item-level position now. */
    fun position(): Long = timeline.toBook(player.currentMediaItemIndex, player.currentPosition)

    fun release() {
        saveNow()
        shake.stop()
        loudness?.release()
        soundEffects.release()
        ambienceOut.release()
        player.release()
    }

    private suspend fun prepare(id: String): Prepared? {
        val loaded = store.load(id) ?: return null
        val it = loaded.item
        val streams = loaded.sources.any { s -> s.isStream }
        val timeline = if (it.isEpisode) {
            // An episode's length is what the player measures once it is ready. The feed's figure is often short
            // (ads are added into the stream), so it never clamps the position nor triggers the outro or Played.
            BookTimeline(listOf(UNKNOWN_MS))
        } else {
            BookTimeline(loaded.sources.map { s -> s.durationMs })
        }
        val metadata = metadataFor(it)
        val items = loaded.sources.mapIndexed { index, s ->
            MediaItem.Builder()
                .setMediaId("${it.id}/$index")
                .setUri(s.uri)
                .setMediaMetadata(metadata)
                .build()
        }
        val start = if (it.isEpisode) {
            val from = if (it.finished) 0L else it.positionMs
            IntroOutro.startPositionMs(from, it.introSkipSec, it.durationMs)
        } else if (it.finished && it.positionMs >= it.durationMs - NEAR_END_MS) {
            // A finished book (from Up next, or resumed from a headset) starts over instead of ending at once.
            0L
        } else {
            it.positionMs
        }
        val placeable = it.isEpisode || FileDurations.canPlace(timeline.fileDurationsMs, start)
        // Not placeable yet: start at the first file of unknown length, so the player measures it first.
        val (index, pos) = if (placeable) {
            timeline.toFile(start)
        } else {
            FileDurations.firstUnknown(timeline.fileDurationsMs) to
                0L
        }
        return Prepared(it, loaded.chapters, timeline, items, streams, index, pos, if (placeable) null else start)
    }

    private fun metadataFor(it: PlayableItem): MediaMetadata {
        // Local images go out as content links: the car and System UI can't read the app's own files.
        val artwork = it.artwork?.let { a ->
            when {
                a.startsWith("http") -> a.toUri()
                it.isEpisode -> it.podcastId?.let { p -> CoverProvider.podcastUri(p, a) }
                else -> CoverProvider.bookUri(it.id, a)
            }
        }
        return MediaMetadata.Builder()
            .setTitle(it.title)
            .setArtist(it.subtitle)
            .setAlbumTitle(if (it.isEpisode) it.subtitle else it.title)
            .setArtworkUri(artwork)
            .setMediaType(
                if (it.isEpisode) {
                    MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE
                } else {
                    MediaMetadata.MEDIA_TYPE_AUDIO_BOOK_CHAPTER
                }
            )
            .build()
    }

    private fun apply(p: Prepared) {
        // A Wi-Fi lock is only needed while streaming; a book or downloaded episode keeps just the CPU awake.
        player.setWakeMode(if (p.streams) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL)
        // A sleep timer set before picking something else keeps going: minutes keep counting, and "end of
        // chapter" moves to the chapter (or episode) the new item starts in. Before, it was silently turned off.
        val keepMinutes = sleepMode as? SleepTimerMode.Minutes
        stopWaitingForNetwork()
        val keepChoice = sleepChoiceMinutes
        val keepEndOfChapter = sleepMode is SleepTimerMode.EndOfChapter
        item = p.item
        chapters = p.chapters
        chapterStarts = p.chapters.map { it.startMs }
        chapterImages = emptyList()
        feedEntries = emptyList()
        timeline = p.timeline
        pausedAtWallMs = p.item.pausedAt
        pendingStartMs = p.pendingStartMs
        pendingPlayingSince = null
        playbackError = false
        playbackOffline = false
        readySinceLoad = false
        playedSinceLoad = false
        setSleep(SleepTimerMode.Off)
        player.playbackParameters = PlaybackParameters(p.item.speed)
        player.skipSilenceEnabled = p.item.skipSilence
        applyVoiceBoost(p.item.voiceBoost)
        applySound(p.item.sound)
        applyAmbience()
        watchItem(p.item.id)
        loadFeedChapters(p.item)
        when {
            keepMinutes != null -> {
                setSleep(keepMinutes)
                sleepChoiceMinutes = keepChoice
                publish()
            }

            keepEndOfChapter -> setSleep(endOfChapterFrom(p.pendingStartMs ?: p.item.positionMs))
        }
    }

    /** An episode with feed chapters gets them once fetched; until then (or without them) it has none. */
    private fun loadFeedChapters(loaded: PlayableItem) {
        if (!loaded.isEpisode || loaded.chaptersUrl == null) return
        scope.launch {
            val entries = runCatching { feedChapters(loaded) }.getOrDefault(emptyList())
            if (entries.isEmpty() || item?.id != loaded.id) return@launch
            feedEntries = entries
            showFeedChapters()
        }
    }

    /** Builds the episode's chapters from the feed's, ending the last at the episode's length once known. */
    private fun showFeedChapters() {
        val it = item ?: return
        if (feedEntries.isEmpty()) return
        val total = knownDuration().takeIf { d -> d > 0 } ?: it.durationMs
        val shown = FeedChapters.toChapters(feedEntries, it.id, total) { n -> context.getString(R.string.chapter_n, n) }
        chapters = shown.map { s -> s.chapter }
        chapterImages = shown.map { s -> s.imageUrl }
        chapterStarts = chapters.map { c -> c.startMs }
        // A running "End of chapter" moves to the chapter now known to be playing.
        if (sleepMode is SleepTimerMode.EndOfChapter && !SleepTimerLogic.waitsForLength(sleepMode)) {
            stopAtEndOfChapter()
        }
        publish()
    }

    /** "End of chapter" for the item just loaded, counted from [startMs] (its saved place). */
    private fun endOfChapterFrom(startMs: Long): SleepTimerMode {
        if (chapters.isEmpty()) {
            val total = knownDuration()
            val end = if (total > 0) {
                EndOfItem.episodeEndMs(total, item?.outroSkipSec ?: 0)
            } else {
                SleepTimerLogic.END_NOT_KNOWN_MS
            }
            return SleepTimerMode.EndOfChapter(end)
        }
        val chapter = chapters.getOrNull(chapterAt(chapterStarts, startMs)) ?: return SleepTimerMode.Off
        return SleepTimerMode.EndOfChapter(chapter.endMs)
    }

    /**
     * Keeps title, artwork and settings fresh when the user edits the item while it is loaded. Position, length
     * and finished belong to the engine while the item is loaded: a database row written a moment earlier must
     * not undo a "Mark finished" or a measured length.
     */
    private fun watchItem(id: String) {
        itemWatcher?.cancel()
        itemWatcher = scope.launch {
            store.observe(id).collect { fresh ->
                val current = item
                // Deleted or unfollowed while loaded: nothing is left to play, so the mini player goes away.
                if (fresh == null) {
                    scope.launch { unloadIf { it.id == id } }
                    return@collect
                }
                if (current?.id == fresh.id) {
                    if (fresh.title != current.title || fresh.subtitle != current.subtitle ||
                        fresh.artwork != current.artwork
                    ) {
                        refreshSessionMetadata(fresh)
                    }
                    // Speed or Skip silence changed outside the player (a podcast's sheet, a restore): apply it now,
                    // not only at the next load. A change made through the player is already in effect.
                    if (fresh.speed != current.speed && player.playbackParameters.speed != fresh.speed) {
                        player.playbackParameters = PlaybackParameters(fresh.speed.coerceIn(0.5f, 3f))
                    }
                    if (fresh.skipSilence != current.skipSilence && player.skipSilenceEnabled != fresh.skipSilence) {
                        player.skipSilenceEnabled = fresh.skipSilence
                    }
                    if (fresh.sound != current.sound) applySound(fresh.sound)
                    item = fresh.copy(
                        voiceBoost = current.voiceBoost,
                        finished = current.finished,
                        positionMs = current.positionMs,
                        durationMs = current.durationMs.takeIf { it > 0 } ?: fresh.durationMs
                    )
                    // Ambience chosen in a podcast's sheet, a genre edited, or the level just measured.
                    if (fresh.ambience != current.ambience || fresh.genre != current.genre ||
                        fresh.loudnessDb != current.loudnessDb
                    ) {
                        applyAmbience()
                    }
                    publish()
                }
            }
        }
    }

    /**
     * An edited title or cover reaches the notification, lock screen, car and widget at once. Only the metadata
     * changes; the player keeps playing the same files without a pause.
     */
    private fun refreshSessionMetadata(fresh: PlayableItem) {
        for (i in 0 until player.mediaItemCount) {
            val old = player.getMediaItemAt(i)
            val updated = old.buildUpon().setMediaMetadata(metadataFor(fresh)).build()
            runCatching { player.replaceMediaItem(i, updated) }
                .onFailure { e -> Log.w(TAG, "Couldn't update what the lock screen shows", e) }
        }
    }

    /** Length of the item, or 0 while a stream has not told us yet. */
    private fun knownDuration(): Long = timeline.totalMs.takeIf { it < UNKNOWN_MS } ?: 0L

    /** Once a stream is ready its true length is known: use it, and remember it for the episode list. */
    private fun learnStreamDuration() {
        val it = item ?: return
        if (!it.isEpisode) return
        val real = player.duration
        if (real == C.TIME_UNSET || real <= 0 || real == timeline.totalMs) return
        timeline = BookTimeline(listOf(real))
        item = it.copy(durationMs = real)
        showFeedChapters()
        if (SleepTimerLogic.waitsForLength(sleepMode)) {
            setSleep(SleepTimerMode.EndOfChapter(EndOfItem.episodeEndMs(real, it.outroSkipSec)))
        }
        if (real != it.durationMs) scope.launch { store.setDuration(it, real) }
    }

    /**
     * Book file lengths read at import can be wrong (VBR MP3s) or 0. The player's own measurement wins: the
     * timeline and chapters are corrected and saved, and a saved position that had to wait is placed now.
     */
    private fun learnFileDurations() {
        val it = item ?: return
        if (it.isEpisode) return
        val known = player.currentTimeline
        if (known.windowCount != timeline.fileDurationsMs.size) return
        var durations = timeline.fileDurationsMs
        var learned = chapters
        var changed = false
        val window = Timeline.Window()
        for (i in 0 until known.windowCount) {
            known.getWindow(i, window)
            if (window.isPlaceholder || window.isDynamic || window.durationMs == C.TIME_UNSET) continue
            val r = FileDurations.relearn(durations, i, window.durationMs, learned) ?: continue
            durations = r.durations
            learned = r.chapters
            changed = true
        }
        if (changed) {
            timeline = BookTimeline(durations)
            chapters = learned
            chapterStarts = learned.map { c -> c.startMs }
            item = it.copy(durationMs = timeline.totalMs)
            scope.launch { store.saveLearnedDurations(it.id, durations, learned) }
            // "End of chapter" follows the chapter's corrected end.
            if (sleepMode is SleepTimerMode.EndOfChapter) stopAtEndOfChapter()
        }
        val pending = pendingStartMs
        if (pending != null) {
            if (FileDurations.canPlace(durations, pending)) {
                pendingStartMs = null
                pendingPlayingSince = null
                val (index, pos) = timeline.toFile(pending)
                placeTo(index, pos)
            } else {
                // Still a file of unknown length before the saved place: move on to it, so it gets measured next.
                val next = FileDurations.firstUnknown(durations)
                if (next != player.currentMediaItemIndex) placeTo(next, 0L)
            }
        }
        publish()
    }

    /** A seek the engine makes on its own: not a jump for History. */
    private fun placeTo(index: Int, positionMs: Long) {
        placingSeek = true
        player.seekTo(index, positionMs)
    }

    private fun playFromAnywhere() {
        val it = item
        val total = knownDuration()
        val pos = position()
        val atEnd = it != null && total > 0 &&
            (pos >= total - RESTART_WITHIN_MS || (it.isEpisode && IntroOutro.reachedEnd(pos, total, it.outroSkipSec)))
        if (player.playbackState == Player.STATE_ENDED || (it?.finished == true && atEnd)) restartItem()
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        // Rewind before the sound starts, so the old spot is never heard for a moment first.
        if (!listening) applySmartRewind()
        player.play()
    }

    /** After a pause, step back a little (3 to 30 s by how long it was), once. Smart rewind can be turned off. */
    private fun applySmartRewind() {
        val pausedAt = pausedAtWallMs ?: return
        if (settings.smartRewind) {
            val floor = chapterStarts.getOrNull(chapterAt(chapterStarts, position())) ?: 0L
            val target = SmartRewind.resumePositionMs(position(), System.currentTimeMillis() - pausedAt, floor)
            if (target < position()) {
                val (index, pos) = timeline.toFile(target)
                placeTo(index, pos)
            }
        }
        clearPause()
    }

    /** Listening again to a finished item: back to the start (after the intro), and no longer finished. */
    private fun restartItem() {
        val it = item ?: return
        seekTo(if (it.isEpisode) IntroOutro.startPositionMs(0, it.introSkipSec, knownDuration()) else 0L)
        item = it.copy(finished = false)
        scope.launch { store.setFinished(it, false) }
    }

    /** Playing a finished item from well before its end makes it in progress (or unplayed) again. */
    private fun unfinishIfListeningAgain() {
        val it = item ?: return
        if (!it.finished) return
        val total = knownDuration()
        if (total <= 0 || position() >= total - NEAR_END_MS) return
        item = it.copy(finished = false)
        scope.launch { store.setFinished(it, false) }
    }

    private fun clearPause() {
        if (pausedAtWallMs == null) return
        pausedAtWallMs = null
        item?.let { scope.launch { store.setPausedAt(it, null) } }
    }

    private fun onStartedPlaying() {
        unfinishIfListeningAgain()
        // Normally done before play() already; this covers a start that came another way.
        applySmartRewind()
        item?.let { sessions.start(it.id, position(), interrupted) }
        interrupted = false
        if (pendingStartMs != null && pendingPlayingSince == null) pendingPlayingSince = SystemClock.elapsedRealtime()
        dropLeftoverSleep()
        startNightSleepIfDue()
        ambienceHeld = false
        ambienceOut.setFade(player.volume)
        ambienceOut.setPlaying(true)
        if (sleepMode != SleepTimerMode.Off && settings.shake) shake.start()
        lastTickAt = SystemClock.elapsedRealtime()
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                tick()
                delay(TICK_MS)
            }
        }
    }

    /** Playing stopped without a pause (a notification sound, a call): it goes on as the same stretch of listening. */
    private var interrupted = false

    /** When a running sleep timer began to wait because nothing played (elapsed realtime). */
    private var sleepIdleSince: Long? = null

    /**
     * A timer left over from last night must not stop the book in the middle of the day: after half an hour without
     * playing it is gone. A shorter pause (or a call) keeps it.
     */
    private fun dropLeftoverSleep() {
        val since = sleepIdleSince
        sleepIdleSince = null
        if (since == null || sleepMode == SleepTimerMode.Off) return
        if (SystemClock.elapsedRealtime() - since < SLEEP_LEFTOVER_MS) return
        nightTimerDeclined = false
        setSleep(SleepTimerMode.Off)
    }

    /** The listener turned the timer off: the night timer leaves it off until they pause and play again. */
    private var nightTimerDeclined = false

    /** Turn off from the sleep sheet. */
    fun turnOffSleep() {
        nightTimerDeclined = true
        setSleep(SleepTimerMode.Off)
    }

    /** "Sleep timer at night": playing that starts inside the night's hours gets the last chosen timer. */
    private fun startNightSleepIfDue() {
        if (nightTimerDeclined) return
        val s = settings
        val now = LocalTime.now()
        val due = NightSleep.shouldStart(
            enabled = s.nightSleep,
            timerRunning = sleepMode != SleepTimerMode.Off,
            carConnected = carConnected,
            inWindow = NightSleep.inWindow(s.nightStartHour, s.nightEndHour, now.hour, now.minute)
        )
        if (!due) return
        when (val choice = NightSleep.choice(s.lastSleepChoice)) {
            NightSleep.Choice.EndOfChapter -> setSleepEndOfChapter()
            is NightSleep.Choice.Minutes -> setSleepMinutes(choice.minutes)
        }
    }

    private fun onStoppedPlaying() {
        sleepIdleSince = SystemClock.elapsedRealtime()
        // A pause by hand ends "turned off for now": the next Play at night gets the timer again.
        if (stopReason == null && !player.playWhenReady) nightTimerDeclined = false
        ticker?.cancel()
        ticker = null
        shake.stop()
        ambienceOut.setPlaying(false)
        // Paused by hand during the fade-out: the listener is awake, so the timer ends and the volume comes back.
        // A notification sound or the assistant only borrows the audio for a moment: the timer keeps going.
        if (SleepTimerLogic.pausedByHandWhileFading(sleepRemaining(), stopReason != null, player.playWhenReady)) {
            setSleep(SleepTimerMode.Off)
        }
        val ended = player.playbackState == Player.STATE_ENDED
        interrupted = player.playWhenReady && !ended
        // Stopped in the last seconds, in the closing words: as good as heard to the end.
        val nearEnd = pendingStartMs == null && IntroOutro.isPlayed(position(), knownDuration())
        val finishedBook = ended || (nearEnd && item?.isEpisode == false)
        sessions.end(position(), if (finishedBook) SessionEnd.FINISHED else stopReason ?: SessionEnd.PAUSED)
        stopReason = null
        val it = item ?: return
        if (ended) return
        val now = System.currentTimeMillis()
        pausedAtWallMs = now
        scope.launch { store.setPausedAt(it, now) }
        saveNow()
        if (!player.playWhenReady) onPaused()
        if (!it.finished && nearEnd) markFinished()
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        // Minutes count only while sound plays: a stream that buffers doesn't eat into the time asked for.
        sleepMode = SleepTimerLogic.advance(sleepMode, if (player.isPlaying) now - lastTickAt else 0L)
        lastTickAt = now
        val remaining = sleepRemaining()
        val it = item
        var stoppedBySleep = false
        if (remaining != null) {
            setVoiceVolume(if (settings.fade) SleepTimerLogic.volume(remaining) else 1f)
            if (SleepTimerLogic.shouldStop(remaining)) {
                // "End of chapter" on a book's last chapter stops a moment before the very end: that is finishing.
                val total = knownDuration()
                val atBookEnd = it != null && !it.isEpisode && total > 0 && total - position() <= AT_END_MS
                stopReason = if (atBookEnd) SessionEnd.FINISHED else SessionEnd.SLEEP_TIMER
                // Voice and ambience stop together.
                ambienceOut.setFade(0f)
                ambienceHeld = true
                player.pause()
                setSleep(SleepTimerMode.Off)
                stoppedBySleep = true
                if (atBookEnd) markFinished()
            }
        }
        if (it != null && it.isEpisode && !it.finished &&
            IntroOutro.reachedEnd(position(), knownDuration(), it.outroSkipSec)
        ) {
            // Skip outro: the episode is done here, and Up next moves on unless the sleep timer said stop.
            if (!stoppedBySleep) {
                stopReason = SessionEnd.FINISHED
                player.pause()
            }
            markFinished()
            endOfItem(stoppedBySleep)
        }
        // A file the player can't measure must never stop saving for good: after a while of listening, the place
        // the listener hears now counts.
        val waitingSince = pendingPlayingSince
        if (pendingStartMs != null && waitingSince != null && now - waitingSince >= PENDING_GIVE_UP_MS) {
            pendingStartMs = null
            pendingPlayingSince = null
        }
        if (now - lastSavedAt >= SAVE_EVERY_MS) saveNow()
        publish()
    }

    /** A shake adds ten minutes, with a short buzz so you can tell in the dark that it worked. */
    private fun onShake() {
        extendSleep()
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Vibrator::class.java)
            }
            vibrator?.vibrate(VibrationEffect.createOneShot(SHAKE_BUZZ_MS, VibrationEffect.DEFAULT_AMPLITUDE))
        }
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

    /** Place writes happen one at a time, in the order they were made: a pause then a seek can't land reversed. */
    private val saveLock = Mutex()

    private fun saveNow() {
        val write = placeToSave() ?: return
        // Undispatched: the write joins the lock's queue now, in call order, before this function returns.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { saveLock.withLock { write() } }
    }

    /**
     * Saves the place and returns only once it is written. For the widget, whose process may be stopped as soon as
     * its tap is handled: a skip saved later by the tick could be lost.
     */
    suspend fun saveNowAndWait() {
        val write = placeToSave() ?: return
        saveLock.withLock { write() }
    }

    /** Records the place in memory and returns the database write for it, or null when there is nothing to save. */
    private fun placeToSave(): (suspend () -> Unit)? {
        val it = item ?: return null
        if (player.mediaItemCount == 0 || pendingStartMs != null) return null
        val pos = position()
        lastSavedAt = SystemClock.elapsedRealtime()
        item = it.copy(positionMs = pos)
        // Only listening counts as "played": a load, a chapter tap or History's Go back while paused keeps the
        // place but must not move the item to the top of Continue or mark a new book In progress.
        val played = playedSinceLoad
        sessions.checkpoint(pos)
        return {
            if (played) store.savePosition(it, pos, System.currentTimeMillis()) else store.setPosition(it, pos)
        }
    }

    private fun saveAudio() {
        val it = item ?: return
        val speed = player.playbackParameters.speed
        val skip = player.skipSilenceEnabled
        val boost = it.voiceBoost
        item = it.copy(speed = speed, skipSilence = skip)
        val sound = it.sound
        scope.launch { store.saveAudio(it, speed, skip, boost, sound) }
        publish()
    }

    /**
     * The item played to its end. Up next starts the next one, unless the sleep timer meant to stop here: then the
     * timer is done and nothing else starts.
     */
    private fun endOfItem(stoppedBySleep: Boolean) {
        if (!stoppedBySleep && EndOfItem.advanceToNext(sleepMode, sleepRemaining())) {
            playNextInQueue()
        } else {
            setSleep(SleepTimerMode.Off)
        }
    }

    /** Starts the first thing in Up next. A minutes sleep timer keeps counting. */
    private fun playNextInQueue() {
        val keep = sleepMode as? SleepTimerMode.Minutes
        val keepChoice = sleepChoiceMinutes
        val generation = loadGeneration
        val ended = item?.id
        scope.launch {
            // The listener picked something else in the meantime: leave it playing.
            if (loadGeneration != generation) return@launch
            val started = upNext.playNext(ended) { id -> loadUnlessMoved(id, generation) }
            if (started && keep != null) {
                setSleep(keep)
                sleepChoiceMinutes = keepChoice
                publish()
            }
        }
    }

    private fun markFinished() {
        val it = item ?: return
        saveNow()
        item = item?.copy(finished = true)
        scope.launch { store.setFinished(it, true) }
    }

    private fun publish() {
        val it = item ?: return
        val pos = listenerPosition()
        _state.value = NowPlaying(
            item = it,
            chapters = chapters,
            chapterImages = chapterImages,
            positionMs = pos,
            // Until an episode's length is measured, the feed's figure is shown (but never acted on).
            durationMs = knownDuration().takeIf { d -> d > 0 } ?: if (it.isEpisode) it.durationMs else 0L,
            // Steady through a seek's short buffering, so the play button doesn't flicker.
            isPlaying = listening || player.isPlaying || networkWait != null,
            chapterIndex = chapterAt(chapterStarts, pos),
            speed = player.playbackParameters.speed,
            skipSilence = player.skipSilenceEnabled,
            voiceBoost = it.voiceBoost,
            sleepMode = sleepMode,
            sleepRemainingMs = sleepRemaining(),
            playbackError = playbackError,
            playbackOffline = playbackOffline,
            sleepChoiceMinutes = sleepChoiceMinutes.takeIf { sleepMode is SleepTimerMode.Minutes },
            sound = it.sound,
            buffering = isBuffering() || networkWait != null,
            ambience = AmbienceRules.resolve(it.ambience, settings.automaticAmbience, it.genre, it.isEpisode)
        )
    }

    companion object {
        private const val TICK_MS = 500L

        /** Measuring a book's level reads a minute of audio; a stuck decoder must not keep it going. */
        private const val LOUDNESS_TIMEOUT_MS = 30_000L

        /** A sleep timer nothing has played under for this long is a leftover from last night. */
        private const val SLEEP_LEFTOVER_MS = 30 * 60_000L

        /** How long, and how often, a cut-off stream tries to go on. */
        private const val NETWORK_WAIT_FOR_MS = 5 * 60_000L
        private const val NETWORK_WAIT_EVERY_MS = 3_000L
        private const val SAVE_EVERY_MS = 5_000L
        private const val VOICE_BOOST_GAIN_MB = 600
        private const val RESTART_WITHIN_MS = 5_000L
        private const val SHAKE_BUZZ_MS = 60L

        /** Spoken word played as media. */
        private val AUDIO_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()

        /**
         * How long playing may go on before a saved place that still can't be placed is given up. Long enough that
         * a slow first measurement never costs the saved place, short enough that saving can't stop for good.
         */
        private const val PENDING_GIVE_UP_MS = 60_000L

        /** A sleep stop this close to a book's end counts as finishing it. */
        private const val AT_END_MS = 2_000L

        /** Within this of the end, an item counts as listened to the end. */
        private const val NEAR_END_MS = 60_000L
        private const val TAG = "PlaybackEngine"
        private const val USER_AGENT = "Audiobook/1.0 (Android)"

        /** Stand-in length for a stream whose real length is not known yet. */
        private const val UNKNOWN_MS = Long.MAX_VALUE / 4
    }
}
