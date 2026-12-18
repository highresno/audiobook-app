package no.highres.audiobook.player

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * `ambience.json` on the `ambience-v1` GitHub release: every music track, with its size, MD5 and licence. Pure, so
 * the parsing and checks are unit-tested.
 */
@Serializable
data class AmbienceManifest(val version: Int = 1, val tracks: List<Track> = emptyList()) {
    @Serializable
    data class Track(
        /** [Ambience.stored] of the mood it belongs to. */
        val mood: String,
        val file: String,
        val size: Long,
        val md5: String,
        val license: String = "CC0-1.0",
        val source: String = ""
    )

    /** The tracks of [mood], in file order. Only safe file names: a manifest must never steer a path elsewhere. */
    fun tracksOf(mood: Ambience): List<Track> =
        tracks.filter { it.mood == mood.stored && SAFE_NAME.matches(it.file) && it.size in 1..MAX_TRACK_BYTES }
            .sortedBy { it.file }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val SAFE_NAME = Regex("""^[a-z0-9_-]+\.(ogg|opus|m4a|mp3)$""")

        /** No ambience track is anywhere near this; a bigger one is a mistake, not something to download. */
        const val MAX_TRACK_BYTES = 30L * 1024 * 1024

        fun parse(text: String): AmbienceManifest? = runCatching { json.decodeFromString<AmbienceManifest>(text) }
            .getOrNull()
    }
}
