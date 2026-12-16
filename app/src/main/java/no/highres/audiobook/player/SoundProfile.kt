package no.highres.audiobook.player

/**
 * The numbers behind the Sound choices, kept pure so they are tested without a phone. [SoundEffects] hands them to
 * Android's DynamicsProcessing, which works the same on every phone (unlike the older Equalizer's device bands).
 */
object SoundProfile {
    /** A pre-EQ band: everything up to [cutoffHz] (from the band below) is raised or lowered by [gainDb]. */
    data class Band(val cutoffHz: Float, val gainDb: Float)

    /** Upper edges of the EQ bands, low to high. */
    val CUTOFFS_HZ = listOf(120f, 250f, 500f, 1_000f, 2_000f, 4_000f, 8_000f, 20_000f)

    // Clarity: a little less low rumble, more presence where consonants live (2–8 kHz).
    private val CLARITY_DB = listOf(-4f, -2f, 0f, 0f, 2f, 4f, 2f, 0f)

    // Less boom: for close, bassy microphones and narrators who sound muffled.
    private val LESS_BOOM_DB = listOf(-9f, -6f, -3f, 0f, 0f, 0f, 0f, 0f)

    /** The bands for [preset], or none for Off. */
    fun eqBands(preset: EqPreset): List<Band> {
        val gains = when (preset) {
            EqPreset.OFF -> return emptyList()
            EqPreset.CLARITY -> CLARITY_DB
            EqPreset.LESS_BOOM -> LESS_BOOM_DB
        }
        return CUTOFFS_HZ.zip(gains) { hz, db -> Band(hz, db) }
    }

    /** One full-range compressor band that lifts quiet speech and holds back loud parts, then a limiter. */
    data class Leveller(
        val attackMs: Float = 10f,
        val releaseMs: Float = 300f,
        val ratio: Float = 3f,
        val thresholdDb: Float = -30f,
        val kneeDb: Float = 6f,
        val makeUpGainDb: Float = 8f,
        val limiterThresholdDb: Float = -2f
    )

    /** The leveller for Even volume, or null when it is off. */
    fun leveller(evenVolume: Boolean): Leveller? = if (evenVolume) Leveller() else null

    /** Whether DynamicsProcessing is needed at all. Mono is done in the audio pipeline instead. */
    fun needsProcessing(choices: SoundChoices): Boolean = choices.evenVolume || choices.eq != EqPreset.OFF

    /** Left and right as one: the average of the two 16-bit samples, for both ears. */
    fun monoSample(left: Short, right: Short): Short = ((left.toInt() + right.toInt()) / 2).toShort()
}
