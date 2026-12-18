package no.highres.audiobook.player

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/**
 * Makes the ambience sounds (rain, fireplace, wind, space hum) as endless 16-bit stereo audio, so they need no files
 * and never loop audibly: everything moves slowly and at random. Pure Kotlin; [AmbiencePlayer] feeds it to an
 * AudioTrack. Each sound is levelled to about [TARGET_RMS], the level the music tracks are made at, so the volume
 * slider means the same for all of them. Not thread-safe: one thread calls [fill].
 */
class AmbienceSynth(val ambience: Ambience, seed: Long = System.nanoTime()) {
    init {
        require(ambience.kind == AmbienceKind.SOUND) { "$ambience is music, not a made sound" }
    }

    private val rng = Rng(seed)
    private val voice: Voice = when (ambience) {
        Ambience.RAIN -> Rain(rng)
        Ambience.FIREPLACE -> Fire(rng)
        Ambience.WIND -> Wind(rng)
        else -> SpaceHum(rng)
    }

    // Removes any slow drift away from zero (brown noise wanders), which would waste headroom.
    private val dcLeft = DcBlock()
    private val dcRight = DcBlock()

    /** Fills [out] with interleaved stereo frames (left, right, left, right…). */
    fun fill(out: ShortArray) {
        var i = 0
        while (i + 1 < out.size) {
            voice.next()
            out[i] = toPcm(dcLeft.next(voice.left) * voice.gain)
            out[i + 1] = toPcm(dcRight.next(voice.right) * voice.gain)
            i += 2
        }
    }

    private fun toPcm(x: Double): Short {
        // Soft limit: never clips hard, even when a gust and a crackle meet.
        val y = when {
            x > KNEE -> KNEE + (x - KNEE) / (1 + (x - KNEE) * 5)
            x < -KNEE -> -KNEE + (x + KNEE) / (1 - (x + KNEE) * 5)
            else -> x
        }
        return (y.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).roundToInt().toShort()
    }

    companion object {
        const val SAMPLE_RATE = 44_100

        /** About -24 dBFS: the level ambience is made at. The narration usually sits near -20 dBFS. */
        const val TARGET_RMS = 0.063

        /** Above this the soft limiter starts to bend the wave. */
        private const val KNEE = 0.8

        // Each sound's level, found by measuring a minute of it (AmbienceSynthTest checks they stay near the target).
        private const val RAIN_GAIN = 0.67
        private const val WIND_GAIN = 0.72
        private const val FIRE_GAIN = 1.0
        private const val HUM_GAIN = 0.31
    }

    /** One sound. [next] moves one frame forward and leaves the frame in [left] and [right]. */
    private abstract class Voice {
        var left = 0.0
        var right = 0.0

        /** Brings the sound to [TARGET_RMS]; measured by AmbienceSynthTest. */
        abstract val gain: Double

        abstract fun next()
    }

    /** Small, fast, seedable random numbers (xorshift), so tests can repeat a sound exactly. */
    private class Rng(seed: Long) {
        private var s = if (seed == 0L) 0x2545F4914F6CDD1DL else seed

        fun nextLong(): Long {
            s = s xor (s shl 13)
            s = s xor (s ushr 7)
            s = s xor (s shl 17)
            return s
        }

        /** 0 until 1. */
        fun unit(): Double = (nextLong() ushr 11).toDouble() / (1L shl 53).toDouble()

        /** -1 until 1. */
        fun white(): Double = unit() * 2 - 1

        fun between(a: Double, b: Double): Double = a + (b - a) * unit()

        /** True on average [perSecond] times a second. */
        fun chance(perSecond: Double): Boolean = unit() < perSecond / SAMPLE_RATE
    }

    /** A value that drifts smoothly between [low] and [high], picking a new goal every few seconds. */
    private class Drift(private val rng: Rng, private val low: Double, private val high: Double, seconds: Double) {
        private val coef = exp(-1.0 / (seconds * SAMPLE_RATE))
        private val holdFrames = (seconds * SAMPLE_RATE).toInt()
        private var goal = rng.between(low, high)
        private var smooth = goal
        var value = goal
            private set
        private var left = holdFrames

        fun next(): Double {
            if (--left <= 0) {
                goal = rng.between(low, high)
                left = (holdFrames * rng.between(0.5, 1.5)).toInt()
            }
            // Two smoothing stages: no corners, so no audible steps.
            smooth = goal + (smooth - goal) * coef
            value = smooth + (value - smooth) * coef
            return value
        }
    }

    /** Pink noise (Paul Kellet's filter): even energy per octave, softer than white. */
    private class Pink(private val rng: Rng) {
        private var b0 = 0.0
        private var b1 = 0.0
        private var b2 = 0.0

        fun next(): Double {
            val w = rng.white()
            b0 = 0.99765 * b0 + w * 0.0990460
            b1 = 0.96300 * b1 + w * 0.2965164
            b2 = 0.57000 * b2 + w * 1.0526913
            return (b0 + b1 + b2 + w * 0.1848) * 0.2
        }
    }

    /** Brown noise: a leaky sum of white noise, deep and rumbling. */
    private class Brown(private val rng: Rng) {
        private var y = 0.0

        fun next(): Double {
            y = (y + rng.white() * 0.02) * 0.998
            return y * 3.5
        }
    }

    private class DcBlock {
        private var x1 = 0.0
        private var y1 = 0.0

        fun next(x: Double): Double {
            y1 = x - x1 + 0.9995 * y1
            x1 = x
            return y1
        }
    }

    private class LowPass(hz: Double) {
        private var a = coefFor(hz)
        private var y = 0.0

        fun set(hz: Double) {
            a = coefFor(hz)
        }

        fun next(x: Double): Double {
            y += a * (x - y)
            return y
        }

        private fun coefFor(hz: Double) = 1 - exp(-2 * PI * hz / SAMPLE_RATE)
    }

    private class HighPass(hz: Double) {
        private val low = LowPass(hz)

        fun next(x: Double): Double = x - low.next(x)
    }

    /** State-variable band-pass whose centre can move every frame (Chamberlin, TPT form for stability). */
    private class BandPass(hz: Double, private val q: Double) {
        private var g = 0.0
        private var k = 1 / q
        private var ic1 = 0.0
        private var ic2 = 0.0

        init {
            set(hz)
        }

        fun set(hz: Double) {
            g = tan(PI * hz.coerceIn(20.0, SAMPLE_RATE * 0.45) / SAMPLE_RATE)
            k = 1 / q
        }

        fun next(x: Double): Double {
            val a1 = 1 / (1 + g * (g + k))
            val v1 = a1 * (ic1 + g * (x - ic2))
            val v2 = ic2 + g * v1
            ic1 = 2 * v1 - ic1
            ic2 = 2 * v2 - ic2
            return v1
        }
    }

    /** A short ringing tick (a rain drop), panned somewhere between the ears. */
    private class Drop {
        var active = false
        private var phase = 0.0
        private var step = 0.0
        private var amp = 0.0
        private var decay = 0.0
        private var pan = 0.5

        fun start(rng: Rng) {
            active = true
            phase = 0.0
            step = 2 * PI * rng.between(1_400.0, 5_000.0) / SAMPLE_RATE
            val loud = rng.unit()
            amp = 0.02 + 0.10 * loud * loud * loud
            decay = exp(-1.0 / (rng.between(0.002, 0.009) * SAMPLE_RATE))
            pan = rng.unit()
        }

        fun next(out: DoubleArray) {
            val s = sin(phase) * amp
            phase += step
            amp *= decay
            out[0] += s * (1 - pan)
            out[1] += s * pan
            if (amp < 1e-4) active = false
        }
    }

    /** Steady hiss on two uncorrelated channels, with drops on top and slow swells in strength. */
    private class Rain(private val rng: Rng) : Voice() {
        override val gain = RAIN_GAIN
        private val pinkL = Pink(rng)
        private val pinkR = Pink(rng)
        private val hpL = HighPass(500.0)
        private val hpR = HighPass(500.0)
        private val lpL = LowPass(7_000.0)
        private val lpR = LowPass(7_000.0)
        private val strength = Drift(rng, 0.75, 1.0, 8.0)
        private val drops = Array(48) { Drop() }
        private val mix = DoubleArray(2)

        override fun next() {
            val s = strength.next()
            mix[0] = lpL.next(hpL.next(pinkL.next())) * 0.62 * s
            mix[1] = lpR.next(hpR.next(pinkR.next())) * 0.62 * s
            if (rng.chance(40.0 * s)) drops.firstOrNull { !it.active }?.start(rng)
            for (d in drops) if (d.active) d.next(mix)
            left = mix[0]
            right = mix[1]
        }
    }

    /** Wind: brown noise through a band that wanders with the gusts; louder gusts are brighter. */
    private class Wind(private val rng: Rng) : Voice() {
        override val gain = WIND_GAIN
        private val noiseL = Brown(rng)
        private val noiseR = Brown(rng)
        private val bandL = BandPass(400.0, 1.6)
        private val bandR = BandPass(420.0, 1.6)
        private val whistle = BandPass(1_200.0, 9.0)
        private val gust = Drift(rng, 0.0, 1.0, 4.0)
        private val spread = Drift(rng, -0.15, 0.15, 6.0)
        private var frame = 0

        override fun next() {
            val g = gust.next()
            val p = spread.next()
            if (frame++ % 32 == 0) {
                bandL.set(220 + 650 * g)
                bandR.set(240 + 620 * g)
                whistle.set(900 + 900 * g)
            }
            val level = 0.35 + 0.65 * g
            val w = whistle.next(noiseL.next() * 0.5 + noiseR.next() * 0.5) * 0.08 * g * g
            left = (bandL.next(noiseL.next()) * level * (1 + p) + w) * 0.75
            right = (bandR.next(noiseR.next()) * level * (1 - p) + w) * 0.75
        }
    }

    /** A fire: low roar, soft flame rush, and crackles that come alone or in small bursts. */
    private class Fire(private val rng: Rng) : Voice() {
        override val gain = FIRE_GAIN
        private val roarL = Brown(rng)
        private val roarR = Brown(rng)
        private val roarLpL = LowPass(350.0)
        private val roarLpR = LowPass(350.0)
        private val rushL = Pink(rng)
        private val rushR = Pink(rng)
        private val rushBandL = BandPass(900.0, 0.7)
        private val rushBandR = BandPass(1_000.0, 0.7)
        private val flicker = Drift(rng, 0.5, 1.0, 1.2)
        private var burstFrames = 0
        private var crackleAmp = 0.0
        private var crackleDecay = 0.0
        private var cracklePan = 0.5
        private val crackleHp = HighPass(1_200.0)

        override fun next() {
            val f = flicker.next()
            val baseL = roarLpL.next(roarL.next()) * 0.06 + rushBandL.next(rushL.next()) * 0.5 * f
            val baseR = roarLpR.next(roarR.next()) * 0.06 + rushBandR.next(rushR.next()) * 0.5 * f
            if (burstFrames > 0) {
                burstFrames--
            } else if (rng.chance(0.3)) {
                burstFrames = (rng.between(0.1, 0.5) * SAMPLE_RATE).toInt()
            }
            val rate = if (burstFrames > 0) 30.0 else 6.0
            if (rng.chance(rate)) {
                val r = rng.unit()
                // Mostly small ticks, now and then a pop.
                crackleAmp = 0.3 + 2.2 * r * r * r * r
                crackleDecay = exp(-1.0 / (rng.between(0.0008, if (r > 0.9) 0.012 else 0.004) * SAMPLE_RATE))
                cracklePan = rng.between(0.2, 0.8)
            }
            val c = crackleHp.next(rng.white() * crackleAmp)
            crackleAmp *= crackleDecay
            left = baseL + c * (1 - cracklePan)
            right = baseR + c * cracklePan
        }
    }

    /** A deep, slowly breathing drone: a few low partials, each ear slightly detuned so they beat gently. */
    private class SpaceHum(private val rng: Rng) : Voice() {
        override val gain = HUM_GAIN
        private val ratios = doubleArrayOf(1.0, 1.5, 2.0, 3.0, 4.01, 6.0)
        private val weights = doubleArrayOf(0.45, 0.6, 0.55, 0.35, 0.22, 0.12)
        private val base = 65.4
        private val stepsL = DoubleArray(ratios.size) { 2 * PI * (base * ratios[it] - 0.07 * (it + 1)) / SAMPLE_RATE }
        private val stepsR = DoubleArray(ratios.size) { 2 * PI * (base * ratios[it] + 0.07 * (it + 1)) / SAMPLE_RATE }
        private val phaseL = DoubleArray(ratios.size) { rng.between(0.0, 2 * PI) }
        private val phaseR = DoubleArray(ratios.size) { rng.between(0.0, 2 * PI) }
        private val swells = Array(ratios.size) { Drift(rng, 0.3, 1.0, rng.between(10.0, 25.0)) }
        private val air = Pink(rng)
        private val airLp = LowPass(600.0)

        override fun next() {
            var l = 0.0
            var r = 0.0
            for (i in ratios.indices) {
                val a = weights[i] * swells[i].next()
                l += sin(phaseL[i]) * a
                r += sin(phaseR[i]) * a
                phaseL[i] = (phaseL[i] + stepsL[i]) % (2 * PI)
                phaseR[i] = (phaseR[i] + stepsR[i]) % (2 * PI)
            }
            val n = airLp.next(air.next()) * 0.8
            left = l * 0.05 + n
            right = r * 0.05 + n
        }
    }
}
