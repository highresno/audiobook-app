package no.highres.audiobook.importer

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import java.io.File
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive

/**
 * Decodes an audio file with Android's own decoders and measures its loudness every [WINDOW_MS], for
 * [SilenceChapters]. Returns null when the file can't be decoded; the importer then uses even parts.
 */
object SilenceScanner {
    const val WINDOW_MS = 100L
    private const val TAG = "SilenceScanner"
    private const val MAX_IDLE_ROUNDS = 200
    private const val TIMEOUT_US = 10_000L
    private const val INT32_FULL_SCALE = 2_147_483_648f

    // The 24- and 32-bit constants are Android 12 values; on older phones decoders never report them, so the
    // inlined numbers simply never match.
    @SuppressLint("InlinedApi")
    private val READABLE_ENCODINGS = setOf(
        AudioFormat.ENCODING_PCM_16BIT,
        AudioFormat.ENCODING_PCM_FLOAT,
        AudioFormat.ENCODING_PCM_32BIT,
        AudioFormat.ENCODING_PCM_24BIT_PACKED
    )

    /** [onProgress] gets 0..1 as the file is read. Cancelling the import stops the scan. */
    suspend fun levels(file: File, durationMs: Long, onProgress: (Float) -> Unit): FloatArray? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(file.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull { i ->
                extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()
            decode(extractor, decoder, format, durationMs, onProgress)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't read ${file.name} to find chapters", e)
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private suspend fun decode(
        extractor: MediaExtractor,
        codec: MediaCodec,
        input: MediaFormat,
        durationMs: Long,
        onProgress: (Float) -> Unit
    ): FloatArray? {
        val info = MediaCodec.BufferInfo()
        var meter = LevelMeter(
            input.getInteger(MediaFormat.KEY_SAMPLE_RATE),
            input.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
            WINDOW_MS
        )
        var encoding = AudioFormat.ENCODING_PCM_16BIT
        var inputDone = false
        var lastPct = -1
        // Rounds in a row where the decoder neither took input nor gave output. Some decoders never signal the
        // end of the stream (or stall on a damaged tail); without this the import would wait forever.
        var idle = 0
        while (true) {
            coroutineContext.ensureActive()
            var moved = false
            if (!inputDone) {
                val inIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                if (inIndex >= 0) {
                    moved = true
                    val buffer = codec.getInputBuffer(inIndex)!!
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        val timeUs = extractor.sampleTime
                        codec.queueInputBuffer(inIndex, 0, size, timeUs, 0)
                        extractor.advance()
                        if (durationMs > 0) {
                            val pct = (timeUs / 10 / durationMs).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct / 100f)
                            }
                        }
                    }
                }
            }
            val outIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
            if (outIndex >= 0 || outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) moved = true
            idle = if (moved) 0 else idle + 1
            if (idle >= MAX_IDLE_ROUNDS) {
                // Everything was read: keep what was measured. Stuck midway: give up, and the caller splits evenly.
                if (inputDone) break else return null
            }
            when {
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val out = codec.outputFormat
                    encoding = if (out.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        out.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    } else {
                        AudioFormat.ENCODING_PCM_16BIT
                    }
                    // A sample format this can't read would give nonsense levels: the caller splits evenly instead.
                    if (encoding !in READABLE_ENCODINGS) return null
                    // Only the first format change can come before any samples: start counting with the real format.
                    meter = LevelMeter(
                        out.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                        out.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                        WINDOW_MS
                    ).takeIf { meter.levels().isEmpty() } ?: meter
                }

                outIndex >= 0 -> {
                    val buffer = codec.getOutputBuffer(outIndex)
                    if (buffer != null && info.size > 0) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        val ordered = buffer.order(ByteOrder.nativeOrder())
                        when (encoding) {
                            AudioFormat.ENCODING_PCM_FLOAT -> {
                                val f = ordered.asFloatBuffer()
                                val chunk = FloatArray(f.remaining())
                                f.get(chunk)
                                for (v in chunk) meter.add(v)
                            }

                            AudioFormat.ENCODING_PCM_32BIT -> {
                                val i = ordered.asIntBuffer()
                                val chunk = IntArray(i.remaining())
                                i.get(chunk)
                                for (v in chunk) meter.add(v / INT32_FULL_SCALE)
                            }

                            AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                                val bytes = ByteArray(ordered.remaining())
                                ordered.get(bytes)
                                var k = 0
                                while (k + 2 < bytes.size) {
                                    meter.add(Pcm.packed24(bytes[k], bytes[k + 1], bytes[k + 2]))
                                    k += 3
                                }
                            }

                            else -> {
                                val s = ordered.asShortBuffer()
                                val chunk = ShortArray(s.remaining())
                                s.get(chunk)
                                for (v in chunk) meter.addPcm16(v)
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
        }
        onProgress(1f)
        return meter.levels()
    }
}
