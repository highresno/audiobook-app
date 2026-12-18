package no.highres.audiobook.player

import android.content.Context
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import no.highres.audiobook.BuildConfig
import no.highres.audiobook.drive.Md5
import no.highres.audiobook.net.Http
import no.highres.audiobook.net.await
import no.highres.audiobook.net.stringCapped
import okhttp3.Request

/** Where a music mood is on this phone. */
sealed interface AmbienceDownload {
    data object Missing : AmbienceDownload

    /** 0–1 of the mood's bytes. */
    data class Downloading(val progress: Float) : AmbienceDownload

    data object Ready : AmbienceDownload

    data object Failed : AmbienceDownload
}

/**
 * The downloaded music moods (ADR 0008). A mood is fetched whole (all its tracks) from the `ambience-v1` release the
 * first time it is chosen, kept only when every file's MD5 matches, and stays on the phone until removed in
 * Settings. Never in Drive.
 */
class AmbienceLibrary(context: Context) {
    private val dir = File(context.filesDir, "ambience")
    private val lock = Mutex()
    private val _states = MutableStateFlow(
        Ambience.entries.filter { it.kind == AmbienceKind.MUSIC }.associateWith { initial(it) }
    )
    val states: StateFlow<Map<Ambience, AmbienceDownload>> = _states.asStateFlow()

    private val _bytes = MutableStateFlow(sizeOnDisk())

    /** Space the downloaded music takes, for Settings. */
    val bytes: StateFlow<Long> = _bytes.asStateFlow()

    private fun doneFile(mood: Ambience) = File(dir, "${mood.stored}.done")

    private fun initial(mood: Ambience): AmbienceDownload =
        if (tracks(mood).isNotEmpty()) AmbienceDownload.Ready else AmbienceDownload.Missing

    /** The mood's track files, or empty when it isn't (fully) downloaded. */
    fun tracks(mood: Ambience): List<File> {
        val done = doneFile(mood).takeIf { it.isFile } ?: return emptyList()
        val files = runCatching { done.readLines() }.getOrDefault(emptyList())
            .filter { it.isNotBlank() }
            .map { File(dir, it) }
        return if (files.isNotEmpty() && files.all { it.isFile }) files else emptyList()
    }

    /**
     * Downloads [mood] unless it is already here. Returns true when it is ready. One download per mood at a time;
     * a second call waits for the first and then finds it ready.
     */
    suspend fun download(mood: Ambience): Boolean = withContext(Dispatchers.IO) {
        if (mood.kind != AmbienceKind.MUSIC) return@withContext false
        lock.withLock {
            if (tracks(mood).isNotEmpty()) return@withLock true
            set(mood, AmbienceDownload.Downloading(0f))
            var ok = false
            var finished = false
            try {
                ok = fetch(mood)
                finished = true
            } catch (e: IOException) {
                finished = true
            } finally {
                // Stopped half-way (the listener picked something else): not failed, just not here yet.
                if (!ok) dir.listFiles { f -> f.name.endsWith(".part") }?.forEach { it.delete() }
                set(
                    mood,
                    when {
                        ok -> AmbienceDownload.Ready
                        finished -> AmbienceDownload.Failed
                        else -> AmbienceDownload.Missing
                    }
                )
                _bytes.value = sizeOnDisk()
            }
            ok
        }
    }

    private suspend fun fetch(mood: Ambience): Boolean {
        val manifest = Http.base.newCall(Request.Builder().url("$BASE/$MANIFEST").build()).await().use { r ->
            if (!r.isSuccessful) return false
            AmbienceManifest.parse(r.body.stringCapped(MAX_MANIFEST_BYTES))
        } ?: return false
        val wanted = manifest.tracksOf(mood).takeIf { it.isNotEmpty() } ?: return false
        dir.mkdirs()
        val total = wanted.sumOf { it.size }.toFloat()
        var done = 0L
        for (t in wanted) {
            val target = File(dir, t.file)
            if (!(target.isFile && Md5.matches(Md5.of(target), t.md5))) {
                val part = File(dir, "${t.file}.part")
                Http.base.newCall(Request.Builder().url("$BASE/${t.file}").build()).await().use { r ->
                    if (!r.isSuccessful) return false
                    part.outputStream().use { out ->
                        r.body.byteStream().use { input ->
                            val buf = ByteArray(64 * 1024)
                            var got = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                got += n
                                if (got > t.size) return false
                                out.write(buf, 0, n)
                                set(mood, AmbienceDownload.Downloading(((done + got) / total).coerceIn(0f, 1f)))
                            }
                        }
                    }
                }
                if (!Md5.matches(Md5.of(part), t.md5)) {
                    part.delete()
                    return false
                }
                if (!part.renameTo(target)) return false
            }
            done += t.size
        }
        doneFile(mood).writeText(wanted.joinToString("\n") { it.file })
        return true
    }

    /** Removes every downloaded mood. The next choice of one downloads it again. */
    suspend fun removeAll() = withContext(Dispatchers.IO) {
        lock.withLock {
            dir.deleteRecursively()
            _states.value = _states.value.mapValues { AmbienceDownload.Missing }
            _bytes.value = 0L
        }
    }

    private fun set(mood: Ambience, state: AmbienceDownload) = _states.update { it + (mood to state) }

    private fun sizeOnDisk(): Long =
        dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") }?.sumOf { it.length() } ?: 0L

    companion object {
        /** The release that holds the music. Tags that are not `vX.Y.Z` are skipped by the app updater. */
        private const val BASE = "https://github.com/${BuildConfig.UPDATE_REPO}/releases/download/ambience-v1"
        private const val MANIFEST = "ambience.json"
        private const val MAX_MANIFEST_BYTES = 256L * 1024
    }
}
