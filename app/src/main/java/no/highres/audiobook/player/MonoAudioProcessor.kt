package no.highres.audiobook.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Mixes left and right into both ears when [enabled], for one earbud or hard-panned hosts. Always in the chain for
 * 16-bit stereo, so turning it on or off takes effect at once without rebuilding the player.
 */
@OptIn(UnstableApi::class)
class MonoAudioProcessor : BaseAudioProcessor() {
    @Volatile var enabled = false

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT && inputAudioFormat.channelCount == 2) {
            inputAudioFormat
        } else {
            AudioFormat.NOT_SET
        }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        if (!enabled) {
            out.put(inputBuffer)
        } else {
            inputBuffer.order(ByteOrder.nativeOrder())
            while (inputBuffer.remaining() >= FRAME_BYTES) {
                val m = SoundProfile.monoSample(inputBuffer.getShort(), inputBuffer.getShort())
                out.putShort(m)
                out.putShort(m)
            }
            while (inputBuffer.hasRemaining()) out.put(inputBuffer.get())
        }
        out.flip()
    }

    private companion object {
        const val FRAME_BYTES = 4
    }
}
