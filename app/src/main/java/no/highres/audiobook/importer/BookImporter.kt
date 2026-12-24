package no.highres.audiobook.importer

import android.content.ContentResolver
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import no.highres.audiobook.R
import no.highres.audiobook.data.Book
import no.highres.audiobook.data.BookDao
import no.highres.audiobook.data.BookFile
import no.highres.audiobook.data.Chapter
import no.highres.audiobook.data.ImageShrink

/** Something the user picked: one or more files, or a folder of files. */
sealed interface ImportSource {
    data class Files(val uris: List<Uri>) : ImportSource

    data class Folder(val treeUri: Uri) : ImportSource
}

sealed interface ImportOutcome {
    data class Imported(val bookId: String) : ImportOutcome

    data class AlreadyInLibrary(val bookId: String) : ImportOutcome

    data object NoAudio : ImportOutcome

    /** The phone hasn't room for the files (checked before copying, so nothing is half-copied for minutes). */
    data object NotEnoughSpace : ImportOutcome
}

/** Copies picked audio into app storage, reads tags and chapters, and stores a new [Book]. */
class BookImporter(private val context: Context, private val books: BookDao) {
    internal data class Picked(val uri: Uri, val name: String, val size: Long, val path: String = name)

    /** One book found in what the listener picked, ready to import. */
    class PickedBook internal constructor(
        internal val audio: List<Picked>,
        internal val cover: Picked?,
        internal val folderName: String?
    )

    /**
     * The books in [source]: one or more, see [BookGrouping]. Empty when there is no audio in it.
     */
    suspend fun booksIn(source: ImportSource): List<PickedBook> = withContext(Dispatchers.IO) {
        val everything = when (source) {
            is ImportSource.Files -> source.uris.mapNotNull { describe(it) }
            is ImportSource.Folder -> listFolder(source.treeUri)
        }
        val audio = everything.filter { ImportFilter.isBookAudio(it.name, it.size) }
            .sortedWith { a, b -> NaturalOrder.compare(a.path, b.path) }
        // Files picked one by one have no folder to be named after.
        val rootName = (source as? ImportSource.Folder)?.let { folderName(it.treeUri).orEmpty() }
        val groups = BookGrouping.split(audio.map { BookGrouping.Entry(it.path, it.size) })
        groups.map { g ->
            val paths = g.paths.toSet()
            // One book: any cover in the folder is its cover. Several: only one from the book's own folders.
            val own = g.paths.map { it.substringBeforeLast('/', "") }.toSet() + g.folder
            val images = everything.filter { groups.size == 1 || it.path.substringBeforeLast('/', "") in own - "" }
            val cover = FolderCover.pick(images.map { it.path })?.let { path -> images.first { it.path == path } }
            PickedBook(
                audio.filter { it.path in paths },
                cover,
                // A whole M4B among others is named by its tags or its file, never by the folder they share.
                if (g.folder in paths) null else g.folder.substringAfterLast('/').ifEmpty { null } ?: rootName
            )
        }
    }

    /**
     * Room for the book, counting cache Android would clear to make space. When the phone can't say, the import
     * goes ahead and a full disk fails the copy instead.
     */
    private fun freeBytes(): Long = runCatching {
        val storage = context.getSystemService(StorageManager::class.java)
        storage.getAllocatableBytes(storage.getUuidForPath(context.filesDir))
    }.getOrDefault(Long.MAX_VALUE)

    private fun chapterName(number: Int): String = context.getString(R.string.chapter_n, number)

    private val resolver: ContentResolver get() = context.contentResolver

    /**
     * [onProgress] gets 0..1 while copying, and [onFindingChapters] 0..1 while a long file without chapters is
     * read to find its chapter breaks.
     */
    suspend fun import(
        found: PickedBook,
        onProgress: (Float) -> Unit = {},
        onFindingChapters: (Float) -> Unit = {}
    ): ImportOutcome =
        withContext(Dispatchers.IO) {
            val picked = found.audio
            val folderCover = found.cover
            if (picked.isEmpty()) return@withContext ImportOutcome.NoAudio

            val key = sourceKey(picked)
            books.findBySource(key)?.let { return@withContext ImportOutcome.AlreadyInLibrary(it.id) }

            // Sizes a provider doesn't know count as 0, so this only stops imports that surely can't fit.
            val needed = picked.sumOf { it.size.coerceAtLeast(0) } + SPACE_MARGIN_BYTES
            if (freeBytes() < needed) return@withContext ImportOutcome.NotEnoughSpace

            val id = UUID.randomUUID().toString()
            val dir = bookDir(context, id).apply { mkdirs() }
            try {
                val total = picked.sumOf { it.size }.coerceAtLeast(1)
                var copied = 0L
                val local = picked.mapIndexed { i, p ->
                    val ext = ImportFilter.safeExtension(p.name)
                    val target = File(dir, "%03d.%s".format(i, ext))
                    val stream = resolver.openInputStream(p.uri)
                        ?: throw java.io.IOException("The file provider gave nothing for ${p.name}")
                    stream.use { input ->
                        target.outputStream().use { out ->
                            val buf = ByteArray(256 * 1024)
                            while (true) {
                                ensureActive()
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                copied += n
                                onProgress((copied.toFloat() / total).coerceAtMost(1f))
                            }
                        }
                    }
                    p to target
                }

                val tags = readTags(local.first().second, dir).let { t ->
                    // No picture in the audio: the folder's own cover.jpg or folder.jpg, if it has one.
                    if (t.coverPath != null ||
                        folderCover == null
                    ) {
                        t
                    } else {
                        t.copy(coverPath = copyCover(folderCover, dir))
                    }
                }
                val imported = local.map { (p, f) ->
                    val marks = when (f.extension) {
                        in MP4_EXTENSIONS -> RandomAccessFile(f, "r").use { Mp4Chapters.read(FileByteSource(it)) }

                        // MP3 books from many shops carry their chapters in the ID3 tag; then no silence search.
                        "mp3" -> RandomAccessFile(f, "r").use { Id3Chapters.read(FileByteSource(it)) }

                        else -> emptyList()
                    }
                    ImportedFile(p.name, durationOf(f), marks)
                }.let { files -> withFoundChapters(files, local.map { it.second }, onFindingChapters) }
                val planned = ChapterPlan.build(imported, ::chapterName)
                val title = ChapterPlan.bookTitle(
                    album = tags.album,
                    trackTitle = tags.title,
                    folderName = found.folderName,
                    fileName = picked.first().name
                )

                val book = Book(
                    id = id,
                    title = title,
                    author = tags.author.orEmpty(),
                    coverPath = tags.coverPath,
                    durationMs = imported.sumOf { it.durationMs },
                    sourceKey = key
                )
                val files = local.mapIndexed { i, (p, f) ->
                    BookFile(id, i, p.name, f.absolutePath, f.length(), imported[i].durationMs)
                }
                val chapters = planned.mapIndexed { i, c -> Chapter(id, i, c.title, c.startMs, c.endMs, c.fileIndex) }
                books.insertImported(book, files, chapters)
                ImportOutcome.Imported(id)
            } catch (e: Throwable) {
                dir.deleteRecursively()
                throw e
            }
        }

    /**
     * A book in one long file with no chapter marks (an MP3 book in one file) gets chapters at its long silences, or
     * even parts when it has none or can't be decoded. Books in many files, files that already have chapters, and
     * short files stay as they are.
     */
    private suspend fun withFoundChapters(
        files: List<ImportedFile>,
        local: List<File>,
        onProgress: (Float) -> Unit
    ): List<ImportedFile> {
        // Only a book in one file: a folder of parts keeps one chapter per file, named after its files (SPEC).
        val long = files.indices.filter { i ->
            files.size == 1 && files[i].marks.isEmpty() && files[i].durationMs >= SilenceChapters.MIN_FILE_MS
        }
        if (long.isEmpty()) return files
        val total = long.sumOf { files[it].durationMs }.toFloat()
        var done = 0L
        return files.mapIndexed { i, f ->
            if (i !in long) return@mapIndexed f
            val before = done
            val levels = SilenceScanner.levels(local[i], f.durationMs) { p ->
                onProgress(((before + p * f.durationMs) / total).coerceIn(0f, 1f))
            }
            done += f.durationMs
            val breaks = levels?.let { SilenceChapters.breaks(it, SilenceScanner.WINDOW_MS, f.durationMs) }
                ?.takeIf { it.isNotEmpty() }
                ?: SilenceChapters.evenBreaks(f.durationMs)
            f.copy(marks = SilenceChapters.marks(breaks, ::chapterName))
        }
    }

    /** Deletes book folders left behind by an import that never finished (for example the app was killed). */
    suspend fun removeUnfinishedImports(importRunning: Boolean) = withContext(Dispatchers.IO) {
        if (importRunning) return@withContext
        val known = books.allIds().toSet()
        // Only folders left for a while: an import that starts right now can never lose its fresh folder.
        val before = System.currentTimeMillis() - LEFTOVER_AGE_MS
        File(context.filesDir, "books").listFiles()
            ?.filter { it.isDirectory && it.name !in known && it.lastModified() < before }
            ?.forEach { it.deleteRecursively() }
    }

    private fun describe(uri: Uri): Picked? = resolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
        null,
        null,
        null
    )?.use { c -> if (c.moveToFirst()) Picked(uri, c.getString(0) ?: "audio", c.getLong(1)) else null }
        ?.let { p ->
            // A picked file whose name has no audio extension: tell its type from its first bytes or its MIME type,
            // so it imports at all, and an M4B keeps its chapters.
            if (ImportFilter.hasAudioExtension(p.name)) return@let p
            val head = runCatching {
                resolver.openInputStream(uri)?.use { input ->
                    val buf = ByteArray(SNIFF_BYTES)
                    var n = 0
                    while (n < buf.size) {
                        val r = input.read(buf, n, buf.size - n)
                        if (r < 0) break
                        n += r
                    }
                    buf.copyOf(n)
                }
            }.getOrNull()
            p.copy(name = AudioType.named(p.name, head, resolver.getType(uri)))
        }

    private fun listFolder(treeUri: Uri): List<Picked> {
        val out = mutableListOf<Picked>()
        val rootDoc = DocumentsContract.getTreeDocumentId(treeUri)
        fun walk(docId: String, depth: Int, prefix: String) {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            resolver.query(
                children,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE
                ),
                null,
                null,
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val name = c.getString(1) ?: continue
                    if (ImportFilter.isHidden(name)) continue
                    if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (depth < MAX_FOLDER_DEPTH) walk(id, depth + 1, "$prefix$name/")
                    } else {
                        out += Picked(
                            DocumentsContract.buildDocumentUriUsingTree(treeUri, id),
                            name,
                            c.getLong(3),
                            "$prefix$name"
                        )
                    }
                }
            }
        }
        walk(rootDoc, 0, "")
        return out
    }

    /** Copies a folder's cover image next to the book, or null when it can't be read or is too big to be one. */
    private fun copyCover(image: Picked, dir: File): String? = runCatching {
        if (image.size > MAX_COVER_BYTES) return null
        val bytes = resolver.openInputStream(image.uri)?.use { it.readNBytesCapped(MAX_COVER_BYTES) } ?: return null
        File(dir, "cover.jpg").apply {
            writeBytes(bytes)
            ImageShrink.shrink(this)
        }.absolutePath
    }.getOrNull()

    private fun InputStream.readNBytesCapped(max: Long): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_BYTES)
        var total = 0L
        while (true) {
            val n = read(buffer)
            if (n < 0) break
            total += n
            if (total > max) return null
            out.write(buffer, 0, n)
        }
        return out.toByteArray().takeIf { it.isNotEmpty() }
    }

    private fun folderName(treeUri: Uri): String? =
        DocumentsContract.getTreeDocumentId(treeUri).substringAfterLast(':').substringAfterLast('/').ifBlank { null }

    private data class Tags(val title: String?, val album: String?, val author: String?, val coverPath: String?)

    private fun readTags(file: File, dir: File): Tags {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(file.absolutePath)
            fun meta(key: Int) = r.extractMetadata(key)?.trim()?.ifBlank { null }
            val cover = r.embeddedPicture?.let { bytes ->
                File(dir, "cover.jpg").apply {
                    writeBytes(bytes)
                    // A whole-album scan can be many MB: keep covers small for the phone and the Drive backup.
                    ImageShrink.shrink(this)
                }.absolutePath
            }
            Tags(
                title = meta(MediaMetadataRetriever.METADATA_KEY_TITLE),
                album = meta(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                author = meta(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?: meta(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                    ?: meta(MediaMetadataRetriever.METADATA_KEY_AUTHOR),
                coverPath = cover
            )
        } catch (_: Exception) {
            Tags(null, null, null, null)
        } finally {
            r.release()
        }
    }

    /**
     * The file's length. Some files give no length to the metadata reader; the media extractor is asked next. A 0
     * that is left is measured by the player the first time the book plays (see FileDurations).
     */
    private fun durationOf(file: File): Long {
        val r = MediaMetadataRetriever()
        val fromRetriever = try {
            r.setDataSource(file.absolutePath)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            r.release()
        }
        return if (fromRetriever > 0) fromRetriever else extractorDurationOf(file)
    }

    private fun extractorDurationOf(file: File): Long {
        val x = MediaExtractor()
        return try {
            x.setDataSource(file.absolutePath)
            (0 until x.trackCount)
                .map { x.getTrackFormat(it) }
                .filter { it.containsKey(MediaFormat.KEY_DURATION) }
                .maxOfOrNull { it.getLong(MediaFormat.KEY_DURATION) / 1000 } ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            x.release()
        }
    }

    private fun sourceKey(picked: List<Picked>): String {
        val md = MessageDigest.getInstance("SHA-256")
        // Some providers (cloud drives, network shares) report no sizes. Names alone like 01.mp3, 02.mp3… would
        // make different books look the same, so the files' own addresses are part of the key then.
        val sizesKnown = picked.all { it.size > 0 }
        picked.forEach { md.update("${it.name}:${it.size};".toByteArray()) }
        if (!sizesKnown) picked.forEach { md.update("${it.uri};".toByteArray()) }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private val MP4_EXTENSIONS = setOf("m4b", "m4a", "mp4")

        /** A book folder with no book row older than this is a leftover from an import that never finished. */
        private const val LEFTOVER_AGE_MS = 10 * 60_000L

        /** Room kept free after an import, for covers, the database and the system. */
        private const val SPACE_MARGIN_BYTES = 100L * 1024 * 1024

        /** Author / series / book / disc. */
        private const val MAX_FOLDER_DEPTH = 4
        private const val SNIFF_BYTES = 16

        /** A folder image larger than this is not a cover (a scan or a poster); the generated cover is used. */
        private const val MAX_COVER_BYTES = 15L * 1024 * 1024
        private const val BUFFER_BYTES = 64 * 1024
        fun isAudio(name: String) = ImportFilter.hasAudioExtension(name)

        fun bookDir(context: Context, bookId: String) = File(context.filesDir, "books/$bookId")
    }
}
