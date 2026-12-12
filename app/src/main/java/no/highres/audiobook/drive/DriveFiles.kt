package no.highres.audiobook.drive

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A file or folder in Drive, with the fields the app uses. */
data class DriveFile(val id: String, val name: String, val md5: String?, val size: Long?, val trashed: Boolean = false)

/** Reads Drive's JSON answers. Pure, so it is unit tested. */
object DriveFiles {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): DriveFile = parse(json.parseToJsonElement(text).jsonObject)

    fun parseList(text: String): List<DriveFile> =
        json.parseToJsonElement(text).jsonObject["files"]?.jsonArray?.map { parse(it.jsonObject) } ?: emptyList()

    fun parse(o: JsonObject) = DriveFile(
        id = o["id"]!!.jsonPrimitive.content,
        name = o["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        md5 = o["md5Checksum"]?.jsonPrimitive?.contentOrNull,
        size = o["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
        // A trashed copy is not a backup: Drive deletes it for good after 30 days.
        trashed = o["trashed"]?.jsonPrimitive?.booleanOrNull ?: false
    )
}
