package no.highres.audiobook.drive

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonPrimitive
import no.highres.audiobook.net.Http
import no.highres.audiobook.net.await
import no.highres.audiobook.podcast.PartialDownload
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** Thrown when Google says the token is no longer valid. The caller should ask the user to reconnect. */
class DriveAuthException : IOException("Google Drive access expired")

/**
 * Minimal Google Drive REST v3 client. Every call takes a fresh access token from [token].
 * Blocking: call from a background thread.
 */
class DriveApi(
    private val token: suspend () -> String,
    private val invalidate: suspend (String) -> Unit = {},
    private val http: OkHttpClient = defaultClient()
) {

    suspend fun findFolder(name: String, parentId: String?): DriveFile? {
        val q = buildString {
            append("mimeType='$FOLDER_MIME' and trashed=false and name='${escape(name)}'")
            if (parentId != null) append(" and '$parentId' in parents")
        }
        // Oldest first, so a folder made twice by a race still resolves to the same one.
        return list(q).firstOrNull()
    }

    suspend fun createFolder(name: String, parentId: String?): DriveFile {
        val parents = parentId?.let { ""","parents":["$it"]""" } ?: ""
        val body = """{"name":${jsonString(name)},"mimeType":"$FOLDER_MIME"$parents}"""
        val r = call(
            Request.Builder().url("$API/files?fields=$FIELDS")
                .post(body.toRequestBody(JSON_MIME))
        )
        return parseFile(r)
    }

    suspend fun findOrCreateFolder(name: String, parentId: String?): DriveFile =
        findFolder(name, parentId) ?: createFolder(name, parentId)

    /** Gives a file or folder a new name. Its id, contents and place stay the same. */
    suspend fun rename(id: String, name: String): DriveFile = parseFile(
        call(
            Request.Builder().url("$API/files/$id?fields=$FIELDS")
                .patch("""{"name":${jsonString(name)}}""".toRequestBody(JSON_MIME))
        )
    )

    suspend fun findFile(name: String, parentId: String): DriveFile? =
        list("trashed=false and name='${escape(name)}' and '$parentId' in parents").firstOrNull()

    /** The file, or null when it is gone or in the trash (a trashed copy is not a backup). */
    suspend fun getFile(id: String): DriveFile? {
        val req = Request.Builder().url("$API/files/$id?fields=$FIELDS").get()
        return try {
            parseFile(call(req)).takeUnless { it.trashed }
        } catch (e: HttpException) {
            if (e.code == 404) null else throw e
        }
    }

    /** Starts a resumable upload and returns the session URI to send bytes to. */
    suspend fun startUpload(name: String, parentId: String, mime: String, size: Long): String {
        val body = """{"name":${jsonString(name)},"parents":["$parentId"]}"""
        val req = Request.Builder()
            .url("$UPLOAD/files?uploadType=resumable&fields=$FIELDS")
            .header("X-Upload-Content-Type", mime)
            .header("X-Upload-Content-Length", size.toString())
            .post(body.toRequestBody(JSON_MIME))
        val r = execute(req)
        r.use {
            if (it.code == 401) throw DriveAuthException()
            if (!it.isSuccessful) throw HttpException(it.code, it.body.string())
            return it.header("Location") ?: throw IOException("Drive did not return an upload address")
        }
    }

    /**
     * Sends [file] to an upload session, continuing where an earlier attempt stopped.
     * Returns the finished Drive file, or null when the session has expired and a new one is needed.
     */
    suspend fun upload(sessionUri: String, file: File, mime: String, onProgress: (Long) -> Unit): DriveFile? {
        val total = file.length()
        var offset = statusOffset(sessionUri, total) ?: return null
        if (offset < 0) return null
        var stalls = 0
        RandomAccessFile(file, "r").use { raf ->
            while (true) {
                currentCoroutineContext().ensureActive()
                if (offset >= total && total > 0) break
                val len = minOf(CHUNK, total - offset).toInt()
                val buf = ByteArray(len)
                raf.seek(offset)
                raf.readFully(buf)
                val req = Request.Builder().url(sessionUri)
                    .header(
                        "Content-Range",
                        if (total == 0L) "bytes */0" else ContentRange.chunk(offset, len.toLong(), total)
                    )
                    .put(buf.toRequestBody(mime.toMediaType()))
                execute(req).use { r ->
                    when (r.code) {
                        200, 201 -> return parseFile(r.body.string())

                        308 -> {
                            val next = ContentRange.nextOffset(r.header("Range"))
                            stalls = if (next <= offset) stalls + 1 else 0
                            if (stalls >= MAX_STALLS) throw IOException("Upload is not moving forward")
                            offset = next
                            onProgress(offset)
                        }

                        404, 410 -> return null

                        401 -> throw DriveAuthException()

                        else -> throw HttpException(r.code, r.body.string())
                    }
                }
            }
        }
        // All bytes were already stored: ask once more for the finished file.
        return finishedFile(sessionUri, total)
    }

    /** Downloads a Drive file into [target], resuming a partial download. */
    suspend fun download(id: String, target: File, onProgress: (Long) -> Unit) {
        val have = if (target.exists()) target.length() else 0L
        val req = Request.Builder().url("$API/files/$id?alt=media").get()
        if (have > 0) req.header("Range", "bytes=$have-")
        execute(req).use { r ->
            when {
                r.code == 416 -> return
                r.code == 401 -> throw DriveAuthException()
                !r.isSuccessful -> throw HttpException(r.code, r.body.string())
            }
            // Only append a part that starts where the file stops. A part from elsewhere would be spliced in and
            // cost a whole download before the checksum noticed: drop the file so the next try starts clean.
            val rangeStart = PartialDownload.contentRange(r.header("Content-Range"))?.first
            if (r.code == 206 && rangeStart != null && rangeStart != have) {
                target.delete()
                throw IOException("Drive sent the wrong part of the file")
            }
            val append = r.code == 206
            var written = if (append) have else 0L
            FileOutputStream(target, append).use { out ->
                r.body.byteStream().use { input ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        written += n
                        onProgress(written)
                    }
                }
            }
        }
    }

    suspend fun downloadText(id: String): String = call(Request.Builder().url("$API/files/$id?alt=media").get())

    suspend fun downloadBytes(id: String): ByteArray = execute(Request.Builder().url("$API/files/$id?alt=media").get())
        .use { r ->
            if (r.code == 401) throw DriveAuthException()
            if (!r.isSuccessful) throw HttpException(r.code, r.body.string())
            r.body.bytes()
        }

    /** Creates or replaces a small file (library.json, covers) in one request. */
    suspend fun putSmallFile(
        existingId: String?,
        name: String,
        parentId: String,
        mime: String,
        bytes: ByteArray
    ): DriveFile {
        if (existingId != null) {
            val req = Request.Builder()
                .url("$UPLOAD/files/$existingId?uploadType=media&fields=$FIELDS")
                .patch(bytes.toRequestBody(mime.toMediaType()))
            try {
                return parseFile(call(req))
            } catch (e: HttpException) {
                if (e.code != 404) throw e
            }
        }
        val session = startUpload(name, parentId, mime, bytes.size.toLong())
        val req = Request.Builder().url(session).put(bytes.toRequestBody(mime.toMediaType()))
        return parseFile(call(req))
    }

    private suspend fun statusOffset(sessionUri: String, total: Long): Long? {
        val req = Request.Builder().url(sessionUri)
            .header("Content-Range", ContentRange.status(total))
            .put(ByteArray(0).toRequestBody(null))
        execute(req).use { r ->
            return when (r.code) {
                308 -> ContentRange.nextOffset(r.header("Range"))
                200, 201 -> total
                404, 410 -> null
                401 -> throw DriveAuthException()
                else -> throw HttpException(r.code, r.body.string())
            }
        }
    }

    private suspend fun finishedFile(sessionUri: String, total: Long): DriveFile? {
        val req = Request.Builder().url(sessionUri)
            .header("Content-Range", ContentRange.status(total))
            .put(ByteArray(0).toRequestBody(null))
        execute(req).use { r ->
            return if (r.code == 200 || r.code == 201) parseFile(r.body.string()) else null
        }
    }

    private suspend fun list(q: String): List<DriveFile> {
        val url = "$API/files?spaces=drive&orderBy=createdTime&fields=files($FIELDS)&q=" +
            URLEncoder.encode(q, "UTF-8")
        return DriveFiles.parseList(call(Request.Builder().url(url).get()))
    }

    /**
     * Sends the request. A 401 is often a stale cached token, so the token is dropped and the request is sent once
     * more with a fresh one before the caller sees the 401 and asks the user to reconnect.
     */
    private suspend fun execute(builder: Request.Builder): Response {
        val first = token()
        val r = http.newCall(builder.header("Authorization", "Bearer $first").build()).await()
        if (r.code != 401) return r
        r.close()
        invalidate(first)
        return http.newCall(builder.header("Authorization", "Bearer ${token()}").build()).await()
    }

    private suspend fun call(builder: Request.Builder): String = execute(builder).use { r ->
        val text = r.body.string()
        when {
            r.code == 401 -> throw DriveAuthException()
            !r.isSuccessful -> throw HttpException(r.code, text)
            else -> text
        }
    }

    private fun parseFile(text: String) = DriveFiles.parse(text)

    private fun escape(s: String) = s.replace("\\", "\\\\").replace("'", "\\'")

    private fun jsonString(s: String) = JsonPrimitive(s).toString()

    class HttpException(val code: Int, body: String) : IOException("Drive error $code: ${body.take(300)}") {
        /** Set when waiting won't help (Drive is full, access refused): stop retrying and tell the listener. */
        val problem: DriveProblem? = DriveProblem.of(code, body)

        /** The Drive API is turned off in the app's Google Cloud project: only the project's owner can fix it. */
        val apiDisabled: Boolean =
            code == 403 && (body.contains("accessNotConfigured") || body.contains("SERVICE_DISABLED"))
    }

    companion object {
        private const val API = "https://www.googleapis.com/drive/v3"
        private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
        private const val FIELDS = "id,name,md5Checksum,size,trashed"
        private const val FOLDER_MIME = "application/vnd.google-apps.folder"
        private const val CHUNK = 8L * 1024 * 1024
        private const val MAX_STALLS = 3
        private val JSON_MIME = "application/json; charset=UTF-8".toMediaType()

        fun defaultClient(): OkHttpClient = Http.base.newBuilder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .build()
    }
}
