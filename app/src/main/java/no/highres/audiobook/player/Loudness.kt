package no.highres.audiobook.player

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import java.io.File
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Measures how loud a book's narration is, so ambience can sit the same distance under every book (ADR 0008).
 * Decodes [PIECES] short pieces spread over the book and returns their RMS level in dBFS, or null when nothing
 * could be read. Runs off the main thread and takes a second or two.
 */
object Loudness {
    private const val TAG = "Loudness"
    private const val PIECES = 3
    private const val PIECE_US = 20_000_000L
    private const val TIMEOUT_US = 10_000L

    /** [files] with their lengths (ms), in book order. */
    suspend fun measure(files: List<Pair<File, Long>>): Float? = withContext(Dispatchers.IO) {
        val usable = files.filter { it.first.isFile }
        if (usable.isEmpty()) return@withContext null
        val total = usable.sumOf { it.second.coerceAtLeast(0) }
        val sums = RmsSum()
        for (i in 1..PIECES) {
            // A quarter, a half and three quarters into the book.
            val at = if (total > 0) total * i / (PIECES + 1) else 0L
            var left = at
            val (file, startMs) = usable.firstOrNull { (_, d) ->
                (left < d).also { inside -> if (!inside) left -= d }
            }?.let { it.first to left } ?: (usable.first().first to 0L)
            runCatching { decodePiece(file, startMs * 1000, sums) }
                .onFailure { Log.w(TAG, "Couldn't read ${file.name}", it) }
        }
        sums.dbfs()
    }

    private class RmsSum {
        var squares = 0.0
        var count = 0L

        fun dbfs(): Float? {
            if (count == 0L || squares <= 0.0) return null
            return (20 * log10(sqrt(squares / count))).toFloat()
        }
    }

    private fun decodePiece(file: File, startUs: Long, sums: RmsSum) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val endUs = extractor.sampleTime.coerceAtLeast(0) + PIECE_US
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(format, null, null, 0)
            codec.start()
            var float = false
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            while (true) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inIndex >= 0) {
                        val buf = codec.getInputBuffer(inIndex)!!
                        val size = extractor.readSampleData(buf, 0)
                        if (size < 0 || extractor.sampleTime > endUs) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val out = codec.outputFormat
                        float = out.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            out.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    }

                    outIndex >= 0 -> {
                        val buf = codec.getOutputBuffer(outIndex)!!.order(ByteOrder.nativeOrder())
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        if (float) {
                            val f = buf.asFloatBuffer()
                            while (f.hasRemaining()) {
                                val x = f.get().toDouble()
                                sums.squares += x * x
                                sums.count++
                            }
                        } else {
                            val s = buf.asShortBuffer()
                            while (s.hasRemaining()) {
                                val x = s.get() / 32768.0
                                sums.squares += x * x
                                sums.count++
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                }
            }
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }
}
