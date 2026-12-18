package no.highres.audiobook.player

import kotlin.math.pow

/** Made by the app while it plays ([AmbienceSynth]), or downloaded music tracks ([AmbienceLibrary]). */
enum class AmbienceKind { SOUND, MUSIC }

/**
 * Background sound under the narration. [stored] is what the database and library.json keep. Sounds work for books
 * and podcasts; music only for books.
 */
enum class Ambience(val stored: String, val kind: AmbienceKind) {
    RAIN("rain", AmbienceKind.SOUND),
    FIREPLACE("fireplace", AmbienceKind.SOUND),
    WIND("wind", AmbienceKind.SOUND),
    SPACE_HUM("space_hum", AmbienceKind.SOUND),
    SCI_FI("sci_fi", AmbienceKind.MUSIC),
    FANTASY("fantasy", AmbienceKind.MUSIC),
    DRAMA("drama", AmbienceKind.MUSIC),
    THRILLER("thriller", AmbienceKind.MUSIC),
    MYSTERY("mystery", AmbienceKind.MUSIC),
    CALM("calm", AmbienceKind.MUSIC),
    FOREST("forest", AmbienceKind.MUSIC);

    companion object {
        fun of(stored: String?): Ambience? = entries.firstOrNull { it.stored == stored }

        /** The choices a book or a podcast offers, in the sheet's order. */
        fun choicesFor(isEpisode: Boolean): List<Ambience> =
            if (isEpisode) entries.filter { it.kind == AmbienceKind.SOUND } else entries
    }
}

/**
 * A book's or podcast's ambience as saved. [stored] is null while the listener has never chosen (Automatic ambience
 * may then pick one), [AmbienceRules.OFF] once they chose Off, else an [Ambience.stored]. [volume] is 0–100.
 */
data class AmbienceChoice(val stored: String? = null, val volume: Int = AmbienceRules.DEFAULT_VOLUME)

/** What plays: the ambience (null = none) and whether Automatic ambience picked it. */
data class ResolvedAmbience(val ambience: Ambience?, val auto: Boolean)

object AmbienceRules {
    const val OFF = "off"
    const val DEFAULT_VOLUME = 20

    /**
     * Typical RMS level of narration, in dBFS. A book measured at this level gets the slider's volume as it is; a
     * louder book gets louder ambience and a quieter one quieter, so the same slider sounds the same in every book.
     */
    const val TYPICAL_NARRATION_DB = -20f

    /** The ambience never moves more than this far from the slider's level, whatever a book measured. */
    private const val MAX_LEVEL_SHIFT_DB = 12f

    /**
     * What plays for an item. The listener's own choice always wins; with none, Automatic ambience picks from a
     * book's genre. Podcasts never get an automatic choice nor music.
     */
    fun resolve(choice: AmbienceChoice, automatic: Boolean, genre: String?, isEpisode: Boolean): ResolvedAmbience {
        val stored = choice.stored
        if (stored != null) {
            val own = Ambience.of(stored)?.takeIf { it in Ambience.choicesFor(isEpisode) }
            return ResolvedAmbience(own, auto = false)
        }
        if (!automatic || isEpisode) return ResolvedAmbience(null, auto = false)
        val picked = GenreMood.moodFor(genre)
        return ResolvedAmbience(picked, auto = picked != null)
    }

    /**
     * The ambience player's volume (0–1): the slider, levelled to the book's narration ([loudnessDb], null when
     * not measured), times the sleep timer's fade.
     */
    fun gain(volumePercent: Int, loudnessDb: Float?, fade: Float = 1f): Float {
        val slider = volumePercent.coerceIn(0, 100) / 100f
        val shift = ((loudnessDb ?: TYPICAL_NARRATION_DB) - TYPICAL_NARRATION_DB)
            .coerceIn(-MAX_LEVEL_SHIFT_DB, MAX_LEVEL_SHIFT_DB)
        val level = 10f.pow(shift / 20f)
        return (slider * level * fade.coerceIn(0f, 1f)).coerceIn(0f, 1f)
    }
}
