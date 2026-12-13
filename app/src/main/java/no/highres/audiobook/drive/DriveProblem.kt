package no.highres.audiobook.drive

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A Drive error that waiting will not fix: retrying only spends data, so the app stops and tells the listener
 * what to do instead.
 */
enum class DriveProblem {
    /** The Google account's storage is full. */
    FULL,

    /** Drive refuses this app access to the file or folder (for example the folder was shared away). */
    NO_PERMISSION,

    /**
     * library.json is in Drive but can't be read (damaged, or written in a way this version doesn't understand).
     * Backups pause instead of replacing it, so nothing another phone wrote is lost.
     */
    UNREADABLE_LIBRARY;

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        private val FULL_REASONS = setOf("storageQuotaExceeded", "quotaExceeded", "teamDriveFileLimitExceeded")
        private val PERMISSION_REASONS = setOf(
            "insufficientPermissions",
            "insufficientFilePermissions",
            "forbidden",
            "appNotAuthorizedToFile",
            "cannotModifyFile"
        )

        /**
         * Reads Drive's error answer (`{"error":{"errors":[{"reason":…}],…}}`). Rate limits and server errors are
         * not problems: they pass by themselves and are retried as before.
         */
        fun of(code: Int, body: String): DriveProblem? {
            if (code != 403 && code != 413) return null
            val reasons = reasons(body)
            return when {
                reasons.any { it in FULL_REASONS } -> FULL
                reasons.any { it in PERMISSION_REASONS } -> NO_PERMISSION
                else -> null
            }
        }

        private fun reasons(body: String): List<String> = runCatching {
            val error = json.parseToJsonElement(body).jsonObject["error"] as? JsonObject ?: return emptyList()
            val list = (error["errors"] as? JsonArray)?.mapNotNull {
                it.jsonObject["reason"]?.jsonPrimitive?.contentOrNull
            }.orEmpty()
            val details = (error["details"] as? JsonArray)?.mapNotNull {
                (it as? JsonObject)?.get("reason")?.jsonPrimitive?.contentOrNull
            }.orEmpty()
            list + details
        }.getOrDefault(emptyList())

        /** For settings: the stored name, or null for one this version doesn't know. */
        fun parse(name: String?): DriveProblem? = name?.let { n -> entries.firstOrNull { it.name == n } }
    }
}
