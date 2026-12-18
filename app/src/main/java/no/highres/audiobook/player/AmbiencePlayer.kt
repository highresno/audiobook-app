package no.highres.audiobook.player

import android.content.Context
import android.media.AudioAttributes as PlatformAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Plays the ambience under the narration (ADR 0008): made sounds through an [AudioTrack] fed by [AmbienceSynth],
 * music through a small second ExoPlayer that walks the mood's tracks in a shuffled loop. Neither asks for audio
 * focus: the narration's player holds it, and the engine starts and stops the ambience with the narration.
 * Starting, stopping and switching fade over [FADE_MS], so nothing cuts in or out hard. Main thread only.
 */
class AmbiencePlayer(
    private val context: Context,
    private val library: AmbienceLibrary,
    private val scope: CoroutineScope
) : AmbienceOutput {
    private var wanted: Ambience? = null
    private var gain = 0f
    private var fade = 1f
    private var playing = false

    /** What sounds now, and one that is fading out after a switch. */
    private var current: Source? = null
    private var outgoing: Source? = null
    private var ramp: Job? = null
    private var download: Job? = null

    override fun show(ambience: Ambience?, gain: Float) {
        this.gain = gain
        // The same ambience: only the volume changes, unless it isn't sounding yet (a music download that failed
        // and is tried again).
        if (ambience == wanted && (current != null || ambience == null || !playing || download?.isActive == true)) {
            applyVolumes()
            return
        }
        wanted = ambience
        switchSource()
    }

    override fun setPlaying(playing: Boolean) {
        if (this.playing == playing) return
        this.playing = playing
        if (playing && current == null) switchSource()
        current?.let { if (playing) it.play() }
        startRamp()
    }

    override fun setFade(fade: Float) {
        this.fade = fade.coerceIn(0f, 1f)
        applyVolumes()
    }

    override fun release() {
        ramp?.cancel()
        download?.cancel()
        current?.release()
        outgoing?.release()
        current = null
        outgoing = null
        wanted = null
    }

    /** Moves to [wanted]: the old source fades out while the new one fades in (only while playing). */
    private fun switchSource() {
        val old = current
        current = null
        if (old != null) {
            outgoing?.release()
            outgoing = old
        }
        download?.cancel()
        val next = wanted
        if (next != null && playing) {
            current = makeSource(next)
            current?.play()
        }
        startRamp()
    }

    private fun makeSource(ambience: Ambience): Source? = when (ambience.kind) {
        AmbienceKind.SOUND -> runCatching { SoundSource(ambience) }
            .onFailure { Log.w(TAG, "Couldn't start $ambience", it) }
            .getOrNull()

        AmbienceKind.MUSIC -> {
            val files = library.tracks(ambience)
            if (files.isEmpty()) {
                // Fetched the first time it is chosen (Wi-Fi or mobile data); it starts once it is here.
                download = scope.launch {
                    if (library.download(ambience) && wanted == ambience && current == null && playing) {
                        current = makeSource(ambience)
                        current?.play()
                        startRamp()
                    }
                }
                null
            } else {
                MusicSource(files)
            }
        }
    }

    private fun startRamp() {
        if (ramp?.isActive == true) return
        ramp = scope.launch {
            while (isActive) {
                val step = RAMP_TICK_MS.toFloat() / FADE_MS
                var moving = false
                current?.let { c ->
                    val target = if (playing) 1f else 0f
                    c.level = approach(c.level, target, step)
                    if (c.level != target) moving = true
                    if (!playing && c.level == 0f) c.pause()
                }
                outgoing?.let { o ->
                    o.level = approach(o.level, 0f, step)
                    if (o.level == 0f) {
                        o.release()
                        outgoing = null
                    } else {
                        moving = true
                    }
                }
                applyVolumes()
                if (!moving) break
                delay(RAMP_TICK_MS)
            }
        }
    }

    private fun applyVolumes() {
        current?.let { it.setVolume(gain * fade * it.level) }
        outgoing?.let { it.setVolume(gain * fade * it.level) }
    }

    private fun approach(from: Float, to: Float, step: Float): Float =
        if (from < to) minOf(to, from + step) else maxOf(to, from - step)

    /** One playing ambience. [level] is its own fade (0–1), on top of the slider and the sleep timer. */
    private abstract class Source {
        var level = 0f

        abstract fun play()

        abstract fun pause()

        abstract fun setVolume(volume: Float)

        abstract fun release()
    }

    /** A made sound: a thread writes [AmbienceSynth]'s audio into a streaming AudioTrack. */
    private class SoundSource(ambience: Ambience) : Source() {
        private val synth = AmbienceSynth(ambience)
        private val track: AudioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                PlatformAttributes.Builder()
                    .setUsage(PlatformAttributes.USAGE_MEDIA)
                    .setContentType(PlatformAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(AmbienceSynth.SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(
                maxOf(
                    AudioTrack.getMinBufferSize(
                        AmbienceSynth.SAMPLE_RATE,
                        AudioFormat.CHANNEL_OUT_STEREO,
                        AudioFormat.ENCODING_PCM_16BIT
                    ),
                    BUFFER_BYTES
                )
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        @Volatile private var running = true
        private val writer = Thread({
            val block = ShortArray(BLOCK_SHORTS)
            try {
                while (running) {
                    // Only writes while the track plays, so a write never waits on a paused track and release()
                    // always gets through.
                    if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                        Thread.sleep(IDLE_MS)
                        continue
                    }
                    synth.fill(block)
                    if (track.write(block, 0, block.size) < 0) break
                }
            } catch (_: InterruptedException) {
                // Released while idle.
            } finally {
                runCatching { track.release() }
            }
        }, "ambience-${ambience.stored}")

        init {
            track.setVolume(0f)
            writer.priority = Thread.NORM_PRIORITY + 1
            writer.start()
        }

        override fun play() {
            runCatching { track.play() }
        }

        override fun pause() {
            runCatching { track.pause() }
        }

        override fun setVolume(volume: Float) {
            runCatching { track.setVolume(volume) }
        }

        override fun release() {
            running = false
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.stop() }
            writer.interrupt()
        }
    }

    /** A music mood: its tracks one after another in a shuffled order, round and round. */
    private inner class MusicSource(files: List<File>) : Source() {
        private val player = ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                false
            )
            .build()
            .apply {
                setMediaItems(files.shuffled().map { MediaItem.fromUri(android.net.Uri.fromFile(it)) })
                repeatMode = Player.REPEAT_MODE_ALL
                volume = 0f
                prepare()
            }

        override fun play() = player.play()

        override fun pause() = player.pause()

        override fun setVolume(volume: Float) {
            player.volume = volume
        }

        override fun release() = player.release()
    }

    companion object {
        private const val TAG = "AmbiencePlayer"

        /** Fade in and out over about two seconds. */
        private const val FADE_MS = 2_000L
        private const val RAMP_TICK_MS = 40L

        /** About a quarter second of audio per write, and twice that in the track's buffer. */
        private const val BLOCK_SHORTS = 4_096
        private const val BUFFER_BYTES = 44_100

        /** How often the writer looks again while the sound is paused. */
        private const val IDLE_MS = 50L
    }
}
