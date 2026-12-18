package no.highres.audiobook.player

import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AmbienceSynthTest {
    private val sounds = Ambience.entries.filter { it.kind == AmbienceKind.SOUND }

    /** Ten seconds of [ambience], as one stereo stream filled in blocks like the AudioTrack thread does. */
    private fun render(ambience: Ambience, seconds: Int = 10, seed: Long = 7): ShortArray {
        val synth = AmbienceSynth(ambience, seed)
        val out = ShortArray(seconds * AmbienceSynth.SAMPLE_RATE * 2)
        val block = ShortArray(2048)
        var at = 0
        while (at < out.size) {
            synth.fill(block)
            val n = minOf(block.size, out.size - at)
            System.arraycopy(block, 0, out, at, n)
            at += n
        }
        return out
    }

    @Test
    fun everySoundSitsNearTheAmbienceLevel() {
        sounds.forEach { a ->
            val pcm = render(a)
            val rms = sqrt(pcm.sumOf { (it / 32767.0) * (it / 32767.0) } / pcm.size)
            assertTrue("$a rms $rms", rms in AmbienceSynth.TARGET_RMS * 0.7..AmbienceSynth.TARGET_RMS * 1.4)
        }
    }

    @Test
    fun noSoundClipsDriftsOrGoesSilent() {
        sounds.forEach { a ->
            val pcm = render(a)
            assertTrue("$a clips", pcm.none { abs(it.toInt()) >= 32_700 })
            assertEquals("$a drifts", 0.0, pcm.sumOf { it / 32767.0 } / pcm.size, 0.005)
            // No second-long hole of silence anywhere.
            val second = AmbienceSynth.SAMPLE_RATE * 2
            (0 until pcm.size / second).forEach { s ->
                val loudest = (s * second until (s + 1) * second).maxOf { abs(pcm[it].toInt()) }
                assertTrue("$a silent in second $s", loudest > 300)
            }
        }
    }

    @Test
    fun blocksJoinWithoutJumps() {
        // The biggest step between two frames stays small: no clicks where one block ends and the next begins.
        sounds.filter { it != Ambience.FIREPLACE && it != Ambience.RAIN }.forEach { a ->
            val pcm = render(a, seconds = 3)
            var biggest = 0
            for (i in 2 until pcm.size step 2) biggest = maxOf(biggest, abs(pcm[i] - pcm[i - 2]))
            assertTrue("$a jumps $biggest", biggest < 8_000)
        }
    }

    @Test
    fun theSameSeedMakesTheSameSound() {
        sounds.forEach { a -> assertArrayEquals(render(a, seconds = 1, seed = 3), render(a, seconds = 1, seed = 3)) }
    }

    @Test(expected = IllegalArgumentException::class)
    fun musicIsNotMade() {
        AmbienceSynth(Ambience.FANTASY)
    }
}
