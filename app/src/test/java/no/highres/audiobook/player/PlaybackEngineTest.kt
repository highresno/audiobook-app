package no.highres.audiobook.player

import android.app.Application
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.test.utils.FakeAudioRenderer
import androidx.media3.test.utils.FakeClock
import androidx.media3.test.utils.robolectric.RobolectricUtil
import androidx.room.Room
import java.io.File
import java.io.RandomAccessFile
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import no.highres.audiobook.data.AppDatabase
import no.highres.audiobook.data.Book
import no.highres.audiobook.data.BookFile
import no.highres.audiobook.data.BookStatus
import no.highres.audiobook.data.Chapter
import no.highres.audiobook.data.Episode
import no.highres.audiobook.data.Podcast
import no.highres.audiobook.data.StorageState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Drives the real [PlaybackEngine] with a real ExoPlayer, real (tiny, silent) WAV files and an in-memory database.
 * Only the clock and the audio output are fake, so playback runs in a moment. These are the paths that broke
 * before: resuming, the end of a book, Up next, the sleep timer and books made of several files.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PlaybackEngineTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var engine: PlaybackEngine
    private val clock = FakeClock(true)
    private val ambience = RecordingAmbience()
    private val online = MutableStateFlow(false)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        engine = newEngine()
    }

    @After
    fun tearDown() {
        engine.release()
        scope.cancel()
        db.close()
    }

    private fun newEngine(): PlaybackEngine {
        val renderers = RenderersFactory { handler, _, audioListener, _, _ ->
            arrayOf(FakeAudioRenderer(clock.createHandler(handler.looper, null), audioListener))
        }
        return PlaybackEngine(
            context,
            ListeningStore(db.books(), db.podcasts()),
            scope,
            PlaybackSettings(smartRewind = false),
            UpNext(db.queue()),
            SessionRecorder(db.sessions(), scope),
            ambienceOut = ambience,
            online = { online },
            playerBuilder = { ctx -> ExoPlayer.Builder(ctx, renderers).setClock(clock) }
        )
    }

    @Test
    fun loadsAtTheSavedPlace() {
        addBook("a", listOf(3_000), positionMs = 1_500)
        assertTrue(await { engine.load("a", play = false) })
        assertEquals(1, engine.player.mediaItemCount)
        assertEquals(1_500L, engine.position())

        engine.togglePlay()
        runUntil { engine.player.isPlaying }
        runUntil { engine.position() >= 2_000 }
        assertTrue(engine.position() in 2_000L..3_000L)
    }

    @Test
    fun resumingWithTheAppClosedLoadsTheFilesAtTheSavedPlace() {
        addBook("a", listOf(3_000), positionMs = 1_200, lastPlayedAt = 5)
        val resumed = await { engine.prepareForResumption() }
        assertNotNull(resumed)
        assertEquals(1, engine.player.mediaItemCount)
        assertEquals("a", engine.loadedId())
        assertEquals(1_200L, resumed!!.startPositionMs)
        assertEquals(1_200L, engine.position())
    }

    @Test
    fun aBookIsFinishedOnlyWhenItPlaysToTheEnd() {
        addBook("a", listOf(1_000))
        assertTrue(await { engine.load("a", play = true) })
        runUntil { engine.player.playbackState == Player.STATE_READY }
        assertNotEquals(BookStatus.FINISHED, book("a").status)

        runUntil { engine.player.playbackState == Player.STATE_ENDED }
        runUntil { book("a").status == BookStatus.FINISHED }
    }

    @Test
    fun upNextStartsWhenABookEnds() {
        addBook("a", listOf(1_000))
        addBook("b", listOf(1_000))
        runBlocking { UpNext(db.queue()).add("b") }
        assertTrue(await { engine.load("a", play = true) })

        runUntil { engine.loadedId() == "b" }
        runUntil { engine.player.isPlaying }
    }

    @Test
    fun endOfChapterStopsAndNeverStartsUpNext() {
        addBook(
            "c",
            listOf(3_000),
            chapters = listOf(1_500L, 3_000L)
        )
        addBook("b", listOf(1_000))
        runBlocking { UpNext(db.queue()).add("b") }
        assertTrue(await { engine.load("c", play = true) })
        runUntil { engine.player.isPlaying }
        engine.setSleepEndOfChapter()

        runUntil { !engine.player.playWhenReady || engine.player.playbackState == Player.STATE_ENDED }
        idleMainLooper()
        assertEquals("c", engine.loadedId())
        assertTrue("stopped at ${engine.position()}", engine.position() >= 1_400)
    }

    @Test
    fun aSleepTimerKeepsRunningWhenTheListenerPicksSomethingElse() {
        addBook("a", listOf(3_000))
        addBook("b", listOf(3_000))
        assertTrue(await { engine.load("a", play = false) })
        engine.setSleepMinutes(15)
        assertTrue(await { engine.load("b", play = false) })
        assertTrue(engine.state.value!!.sleepMode is SleepTimerMode.Minutes)
    }

    @Test
    fun endOfChapterMovesToTheNewItemsChapter() {
        addBook("a", listOf(3_000), chapters = listOf(1_500L, 3_000L))
        addBook("c", listOf(4_000), positionMs = 2_500, chapters = listOf(2_000L, 4_000L))
        assertTrue(await { engine.load("a", play = false) })
        engine.setSleepEndOfChapter()
        assertTrue(await { engine.load("c", play = false) })
        assertEquals(SleepTimerMode.EndOfChapter(4_000L), engine.state.value!!.sleepMode)
    }

    @Test
    fun aBookInSeveralFilesMapsPositionsAcrossThem() {
        addBook("m", listOf(1_000, 1_000), positionMs = 1_500)
        assertTrue(await { engine.load("m", play = false) })
        assertEquals(2, engine.player.mediaItemCount)
        assertEquals(1, engine.player.currentMediaItemIndex)
        assertEquals(500L, engine.player.currentPosition)
        assertEquals(1_500L, engine.position())

        engine.seekTo(700)
        assertEquals(0, engine.player.currentMediaItemIndex)
        assertEquals(700L, engine.player.currentPosition)
        assertEquals(700L, engine.position())
    }

    @Test
    fun aSkipBeforeFileLengthsAreKnownNeverOverwritesTheSavedPlace() {
        // The first file's length was read as 0 at import, so the saved place has to wait until it is measured.
        addBook("u", listOf(10_000, 30_000), positionMs = 25_000, storedMs = listOf(0, 30_000))
        assertTrue(await { engine.load("u", play = false) })
        assertEquals(25_000L, engine.state.value!!.positionMs)

        engine.skipBack()
        idleMainLooper()
        assertEquals(25_000L, book("u").positionMs)
        assertEquals(10_000L, engine.state.value!!.positionMs)

        // Once playing measures the first file, the listener lands where the skip took them.
        engine.togglePlay()
        runUntil { engine.position() >= 10_000 }
        assertTrue("at ${engine.position()}", engine.position() in 10_000L..12_000L)
    }

    @Test
    fun aBookDeletedWhileLoadedLeavesThePlayer() {
        addBook("a", listOf(3_000), positionMs = 1_000)
        assertTrue(await { engine.load("a", play = false) })
        runBlocking { db.books().delete("a") }
        runUntil { engine.loadedId() == null }
        assertEquals(null, engine.state.value)
        assertEquals(0, engine.player.mediaItemCount)
    }

    @Test
    fun unloadWaitsForALoadInFlight() {
        addBook("a", listOf(3_000))
        var loaded: Boolean? = null
        scope.launch { loaded = engine.load("a", play = false) }
        await { engine.unloadIf { it.id == "a" } }
        runUntil { loaded != null }
        assertEquals(null, engine.loadedId())
        assertEquals(0, engine.player.mediaItemCount)
    }

    @Test
    fun ambienceFollowsTheNarration() {
        addBook("a", listOf(5_000))
        runBlocking { db.books().setAmbience("a", Ambience.RAIN.stored, 40) }
        assertTrue(await { engine.load("a", play = false) })
        assertEquals(Ambience.RAIN, ambience.shown)
        assertEquals(0.4f, ambience.gain, 0.001f)
        assertEquals(false, ambience.sounding)

        engine.togglePlay()
        runUntil { ambience.sounding }
        engine.togglePlay()
        runUntil { !ambience.sounding }

        engine.setAmbience(AmbienceChoice(AmbienceRules.OFF, 40))
        assertEquals(null, ambience.shown)
        runUntil { book("a").ambience == AmbienceRules.OFF }
    }

    @Test
    fun automaticAmbienceComesFromTheGenreUntilTheListenerChooses() {
        addBook("a", listOf(5_000))
        runBlocking { db.books().setGenre("a", "Fiction / Fantasy / Epic") }
        engine.settings = PlaybackSettings(smartRewind = false, automaticAmbience = true)
        assertTrue(await { engine.load("a", play = false) })
        assertEquals(Ambience.FANTASY, ambience.shown)
        assertTrue(engine.state.value!!.ambience.auto)

        engine.settings = PlaybackSettings(smartRewind = false, automaticAmbience = false)
        assertEquals(null, ambience.shown)
    }

    @Test
    fun theSleepTimerStopsVoiceAndAmbienceTogether() {
        addBook("a", listOf(3_000), chapters = listOf(1_500L, 3_000L))
        runBlocking { db.books().setAmbience("a", Ambience.WIND.stored, 20) }
        assertTrue(await { engine.load("a", play = true) })
        runUntil { ambience.sounding }
        engine.setSleepEndOfChapter()
        runUntil { !engine.player.playWhenReady }
        idleMainLooper()
        // The timer's reset of the voice's volume must not bring the ambience back up.
        assertEquals(0f, ambience.lastFade, 0f)
        runUntil { !ambience.sounding }
    }

    @Test
    fun unloadingSilencesTheAmbience() {
        addBook("a", listOf(5_000))
        runBlocking { db.books().setAmbience("a", Ambience.RAIN.stored, 20) }
        assertTrue(await { engine.load("a", play = false) })
        await { engine.unloadIf { true } }
        assertEquals(null, ambience.shown)
    }

    @Test
    fun playAtStartsAtThePlaceAlsoInAnotherBook() {
        addBook("a", listOf(3_000))
        addBook("b", listOf(5_000), positionMs = 500)
        assertTrue(await { engine.load("a", play = false) })
        assertTrue(await { engine.playAt("b", 2_000) })
        runUntil { engine.player.isPlaying }
        assertEquals("b", engine.loadedId())
        assertTrue("at ${engine.position()}", engine.position() >= 2_000)
    }

    @Test
    fun playAtSaysNoToABookWithoutAudioAndLeavesThePlayerAlone() {
        addBook("a", listOf(3_000))
        addBook("d", listOf(3_000))
        runBlocking { db.books().setStorage("d", StorageState.FREED) }
        assertTrue(await { engine.load("a", play = false) })
        assertEquals(false, await { engine.playAt("d", 1_000) })
        assertEquals("a", engine.loadedId())
    }

    @Test
    fun aBookPausedInItsLastSecondsIsFinished() {
        addBook("a", listOf(120_000), positionMs = 100_000)
        assertTrue(await { engine.load("a", play = true) })
        runUntil { engine.player.isPlaying }
        engine.togglePlay()
        runUntil { book("a").status == BookStatus.FINISHED }

        // Undo of a "Mark finished" keeps the place, also this near the end.
        val at = engine.position()
        await { engine.setFinished("a", finished = false, keepPlace = true) }
        assertEquals(at, engine.position())
    }

    @Test
    fun aSleepTimerFromLastNightIsGoneTheNextDay() {
        addBook("a", listOf(60_000))
        assertTrue(await { engine.load("a", play = false) })
        engine.setSleepMinutes(15)
        shadowOf(Looper.getMainLooper()).idleFor(5, TimeUnit.MINUTES)
        engine.togglePlay()
        runUntil { engine.player.isPlaying }
        // A short wait keeps it.
        assertTrue(engine.state.value!!.sleepMode is SleepTimerMode.Minutes)
        engine.togglePlay()
        runUntil { !engine.player.isPlaying }

        shadowOf(Looper.getMainLooper()).idleFor(31, TimeUnit.MINUTES)
        engine.togglePlay()
        runUntil { engine.player.isPlaying }
        runUntil { engine.state.value!!.sleepMode == SleepTimerMode.Off }
    }

    @Test
    fun aSleepTimerFromLastNightDoesNotFollowToAnotherBook() {
        addBook("a", listOf(60_000))
        addBook("b", listOf(60_000))
        assertTrue(await { engine.load("a", play = false) })
        engine.setSleepEndOfChapter()
        shadowOf(Looper.getMainLooper()).idleFor(31, TimeUnit.MINUTES)
        // Neither a move in the same book nor another book starts the wait over.
        engine.seekTo(1_000)
        assertTrue(await { engine.load("b", play = true) })
        runUntil { engine.player.isPlaying }
        runUntil { engine.state.value!!.sleepMode == SleepTimerMode.Off }
    }

    @Test
    fun aStreamWithoutNetworkWaitsUntilItIsPausedOrTheNetworkIsBack() {
        addEpisode("ep_1")
        assertTrue(await { engine.load("ep_1", play = true) })
        runUntil { engine.state.value!!.playbackOffline }
        // It still counts as playing, so the button pauses it instead of starting it over.
        assertTrue(engine.state.value!!.isPlaying)
        engine.togglePlay()
        idleMainLooper()
        assertEquals(false, engine.state.value!!.isPlaying)
        assertEquals(false, engine.player.playWhenReady)

        // Trying again waits again, and another item ends the wait.
        engine.togglePlay()
        runUntil { engine.state.value!!.playbackOffline && engine.state.value!!.isPlaying }
        addBook("a", listOf(3_000))
        assertTrue(await { engine.load("a", play = false) })
        assertEquals(false, engine.state.value!!.isPlaying)
    }

    /** Remembers what the engine last asked of the ambience. */
    private class RecordingAmbience : AmbienceOutput {
        var shown: Ambience? = null
        var gain = 0f
        var sounding = false
        var lastFade = 1f

        override fun show(ambience: Ambience?, gain: Float) {
            shown = ambience
            this.gain = gain
        }

        override fun setPlaying(playing: Boolean) {
            sounding = playing
        }

        override fun setFade(fade: Float) {
            lastFade = fade
        }

        override fun release() = Unit
    }

    // --- helpers ---

    /** A book of silent WAV files of [fileMs] each; [chapters] are chapter end times (one chapter per file if empty). */
    private fun addBook(
        id: String,
        fileMs: List<Long>,
        positionMs: Long = 0,
        lastPlayedAt: Long? = null,
        chapters: List<Long> = emptyList(),
        /** The file lengths the database holds, when they differ from the real ones (0 = unknown at import). */
        storedMs: List<Long> = fileMs
    ) {
        val dir = File(context.filesDir, "books/$id").apply { mkdirs() }
        val files = fileMs.mapIndexed { i, ms ->
            val f = File(dir, "$i.wav")
            writeSilentWav(f, ms)
            BookFile(id, i, f.name, f.absolutePath, f.length(), storedMs[i])
        }
        val total = storedMs.sum()
        val starts = storedMs.runningFold(0L) { acc, d -> acc + d }
        val chapterRows = if (chapters.isEmpty()) {
            fileMs.indices.map { i -> Chapter(id, i, "Part ${i + 1}", starts[i], starts[i + 1], i) }
        } else {
            chapters.mapIndexed { i, end ->
                val start = if (i == 0) 0L else chapters[i - 1]
                Chapter(id, i, "Chapter ${i + 1}", start, end, 0)
            }
        }
        val book = Book(
            id = id,
            title = id,
            durationMs = total,
            positionMs = positionMs,
            status = if (positionMs > 0) BookStatus.IN_PROGRESS else BookStatus.NOT_STARTED,
            sourceKey = "key-$id",
            lastPlayedAt = lastPlayedAt
        )
        runBlocking { db.books().insertImported(book, files, chapterRows) }
    }

    /** An episode at an address nothing answers on. */
    private fun addEpisode(id: String) = runBlocking {
        db.podcasts().insert(Podcast(id = "p", feedUrl = "u", title = "Show"))
        db.podcasts().insertEpisodes(
            listOf(
                Episode(
                    id = id,
                    podcastId = "p",
                    guid = id,
                    title = id,
                    publishedAt = 1,
                    audioUrl = "http://127.0.0.1:1/$id.mp3",
                    durationMs = 60_000
                )
            )
        )
    }

    private fun book(id: String): Book = runBlocking { db.books().get(id) }!!

    /** Runs a suspend call of the engine on the main thread, letting the main looper turn until it is done. */
    private fun <T> await(block: suspend () -> T): T {
        var result: Result<T>? = null
        scope.launch { result = runCatching { block() } }
        runUntil { result != null }
        return result!!.getOrThrow()
    }

    private fun runUntil(condition: () -> Boolean) {
        // Instant reads the real clock; Robolectric fakes the others.
        val deadline = Instant.now().plusSeconds(REAL_TIMEOUT_S)
        RobolectricUtil.runMainLooperUntil({
            check(Instant.now().isBefore(deadline)) { "Nothing happened in $REAL_TIMEOUT_S s: ${engine.state.value}" }
            condition()
        }, TIMEOUT_MS, clock)
    }

    private fun idleMainLooper() {
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun writeSilentWav(file: File, durationMs: Long) {
        val rate = 8_000
        val dataBytes = (rate * durationMs / 1000).toInt() * 2
        RandomAccessFile(file, "rw").use { f ->
            f.setLength(0)
            f.write("RIFF".toByteArray())
            f.write(le32(36 + dataBytes))
            f.write("WAVEfmt ".toByteArray())
            f.write(le32(16))
            f.write(le16(1)) // PCM
            f.write(le16(1)) // mono
            f.write(le32(rate))
            f.write(le32(rate * 2))
            f.write(le16(2))
            f.write(le16(16))
            f.write("data".toByteArray())
            f.write(le32(dataBytes))
            f.write(ByteArray(dataBytes))
        }
    }

    private fun le32(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())

    private fun le16(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())

    private companion object {
        /** On the fake clock, which runs ahead while the player's loader reads a file in real time: hence so long. */
        const val TIMEOUT_MS = 1_800_000L

        /** In real time, so a wait that never ends fails its own test and not the whole build. */
        const val REAL_TIMEOUT_S = 30L
    }
}
