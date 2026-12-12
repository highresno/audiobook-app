package no.highres.audiobook.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** The two update channels. Stable follows main, experimental follows the experimental branch. */
enum class UpdateChannel(val id: String) {
    Stable("stable"),
    Experimental("experimental");

    companion object {
        fun of(id: String?): UpdateChannel? = entries.firstOrNull { it.id == id }
    }
}

/** One build published by CI as a GitHub release. */
data class AppRelease(
    val versionCode: Int,
    val versionName: String,
    val channel: UpdateChannel,
    val apkUrl: String,
    val apkSize: Long,
    /** Lowercase hex SHA-256 of the APK, when GitHub reports it. */
    val sha256: String?,
    val notes: List<String>
)

/** An update to offer: the newest release, with the notes of every release since the installed one. */
data class AvailableUpdate(val release: AppRelease, val notes: List<String>)

object Releases {
    private val json = Json { ignoreUnknownKeys = true }
    private val tagPattern = Regex("""^v(\d+)\.(\d+)\.(\d+)(-exp)?$""")
    private const val MAX_NOTES = 12

    /** Parses the GitHub "list releases" response. Releases without an APK or a known tag are skipped. */
    fun parse(text: String): List<AppRelease> {
        val list = json.parseToJsonElement(text) as? JsonArray ?: return emptyList()
        return list.mapNotNull { (it as? JsonObject)?.toRelease() }
    }

    private fun JsonObject.toRelease(): AppRelease? {
        if ((this["draft"] as? JsonPrimitive)?.booleanOrNull == true) return null
        val tag = (this["tag_name"] as? JsonPrimitive)?.contentOrNull ?: return null
        val match = tagPattern.matchEntire(tag) ?: return null
        val code = match.groupValues[3].toIntOrNull() ?: return null
        val channel = if (match.groupValues[4].isNotEmpty()) UpdateChannel.Experimental else UpdateChannel.Stable
        val asset = (this["assets"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.firstOrNull { (it["name"] as? JsonPrimitive)?.contentOrNull?.endsWith(".apk") == true }
            ?: return null
        val url = (asset["browser_download_url"] as? JsonPrimitive)?.contentOrNull ?: return null
        val size = (asset["size"] as? JsonPrimitive)?.longOrNull ?: 0L
        val digest = (asset["digest"] as? JsonPrimitive)?.contentOrNull
            ?.takeIf { it.startsWith("sha256:") }
            ?.removePrefix("sha256:")
            ?.lowercase()
        val body = (this["body"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        return AppRelease(
            versionCode = code,
            versionName = "${match.groupValues[1]}.${match.groupValues[2]}.$code",
            channel = channel,
            apkUrl = url,
            apkSize = size,
            sha256 = digest,
            notes = noteLines(body)
        )
    }

    /** Turns a release body into short readable lines: list markers, merge lines and CI tags removed. */
    fun noteLines(body: String): List<String> = body.lines()
        .map { it.trim().removePrefix("- ").removePrefix("* ").trim() }
        .map { it.replace(Regex("""\[skip ci]|\[ci skip]""", RegexOption.IGNORE_CASE), "").trim() }
        .filter { it.isNotEmpty() && !it.startsWith("Merge ") }

    /** The newest release in [channel] that is newer than [currentCode], or null when up to date. */
    fun pick(releases: List<AppRelease>, channel: UpdateChannel, currentCode: Int): AvailableUpdate? {
        val newer = releases
            .filter { it.channel == channel && it.versionCode > currentCode }
            .sortedByDescending { it.versionCode }
        val newest = newer.firstOrNull() ?: return null
        val notes = newer.flatMap { it.notes }.distinct().take(MAX_NOTES)
        return AvailableUpdate(newest, notes)
    }
}
