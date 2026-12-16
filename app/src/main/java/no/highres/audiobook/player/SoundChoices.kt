package no.highres.audiobook.player

/** The EQ presets the speed sheet offers. [stored] is what the database and library.json keep. */
enum class EqPreset(val stored: Int) {
    OFF(0),
    CLARITY(1),
    LESS_BOOM(2);

    companion object {
        fun of(stored: Int): EqPreset = entries.firstOrNull { it.stored == stored } ?: OFF
    }
}

/** Mono, even volume and EQ for a book or a podcast, beside speed, skip silence and voice boost. */
data class SoundChoices(val mono: Boolean = false, val evenVolume: Boolean = false, val eq: EqPreset = EqPreset.OFF)
