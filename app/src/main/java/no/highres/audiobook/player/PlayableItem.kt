package no.highres.audiobook.player

/** What kind of thing the player holds. */
enum class ItemKind { BOOK, EPISODE }

/**
 * A book or an episode, whatever the player holds. [subtitle] is the author or the podcast's name.
 * [artwork] is a local file path or an https URL. Speed and effects come from the book, or the episode's podcast.
 */
data class PlayableItem(
    val id: String,
    val kind: ItemKind,
    val title: String,
    val subtitle: String,
    val artwork: String?,
    val durationMs: Long,
    val positionMs: Long,
    val speed: Float,
    val skipSilence: Boolean,
    val voiceBoost: Boolean,
    val pausedAt: Long?,
    val finished: Boolean,
    val podcastId: String? = null,
    val introSkipSec: Int = 0,
    val outroSkipSec: Int = 0,
    /** When an episode came out; null for a book. */
    val publishedAt: Long? = null,
    /** Mono, even volume and EQ, from the book or the episode's podcast. */
    val sound: SoundChoices = SoundChoices(),
    /** An episode's feed chapters link (`podcast:chapters`), if any. */
    val chaptersUrl: String? = null,
    /** Background sound, from the book or the episode's podcast (ADR 0008). */
    val ambience: AmbienceChoice = AmbienceChoice(),
    /** A book's genre, for Automatic ambience; null for episodes. */
    val genre: String? = null,
    /** A book's measured narration level (dBFS), or null. */
    val loudnessDb: Float? = null
) {
    val isEpisode: Boolean get() = kind == ItemKind.EPISODE
}
