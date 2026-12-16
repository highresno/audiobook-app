package no.highres.audiobook.drive

import java.io.File
import no.highres.audiobook.settings.PlaybackPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrivePureTest {
    @Test
    fun contentRange() {
        assertEquals("bytes 0-99/1000", ContentRange.chunk(0, 100, 1000))
        assertEquals("bytes */1000", ContentRange.status(1000))
        assertEquals(1235L, ContentRange.nextOffset("bytes=0-1234"))
        assertEquals(0L, ContentRange.nextOffset(null))
    }

    @Test
    fun md5MatchesKnownValue() {
        val f = File.createTempFile("md5", ".txt").apply { writeText("hello") }
        assertEquals("5d41402abc4b2a76b9719d911017c592", Md5.of(f))
        assertTrue(Md5.matches("5D41402ABC4B2A76B9719D911017C592", "5d41402abc4b2a76b9719d911017c592"))
        assertFalse(Md5.matches(null, "x"))
        f.delete()
    }

    @Test
    fun snapshotRoundTripAndRestorable() {
        val good = SnapshotBook(
            id = "a",
            title = "Book",
            author = "Author",
            durationMs = 1000,
            positionMs = 10,
            speed = 1.2f,
            skipSilence = true,
            voiceBoost = false,
            status = "IN_PROGRESS",
            addedAt = 1,
            files = listOf(SnapshotFile(0, "a.m4b", 10, 1000, "abc", "drive1")),
            chapters = listOf(SnapshotChapter(0, "One", 0, 1000, 0)),
            bookmarks = listOf(SnapshotBookmark(5, "note", 2))
        )
        val notUploaded = good.copy(id = "b", files = listOf(SnapshotFile(0, "b.mp3", 10, 1000)))
        val snap = LibrarySnapshot(savedAt = 3, books = listOf(good, notUploaded))
        val back = LibrarySnapshotJson.decode(LibrarySnapshotJson.encode(snap))
        assertEquals(snap, back)
        assertEquals(listOf(good), LibrarySnapshotJson.restorable(back!!))
        assertNull(LibrarySnapshotJson.decode("not json"))
    }

    @Test
    fun booksThatCannotBeRestoredAreCarried() {
        val good = SnapshotBook(
            id = "a",
            title = "Book",
            author = "Author",
            durationMs = 1000,
            positionMs = 10,
            speed = 1f,
            skipSilence = false,
            voiceBoost = false,
            status = "IN_PROGRESS",
            addedAt = 1,
            files = listOf(SnapshotFile(0, "a.m4b", 10, 1000, "abc", "drive1")),
            chapters = emptyList()
        )
        val halfUploaded = good.copy(id = "b", files = listOf(SnapshotFile(0, "b.mp3", 10, 1000, "abc", null)))
        val alreadyHere = halfUploaded.copy(id = "c")
        val unsafe = halfUploaded.copy(id = "../x")
        val snap = LibrarySnapshot(savedAt = 3, books = listOf(good, halfUploaded, alreadyHere, unsafe))
        val carried = LibrarySnapshotJson.carried(snap, knownIds = setOf("c"))
        assertEquals(listOf(halfUploaded), carried)
        val f = File.createTempFile("carried", ".json")
        val store = CarriedBooks(f)
        store.save(carried)
        assertEquals(carried, store.load())
        store.save(emptyList())
        assertEquals(emptyList<SnapshotBook>(), store.load())
    }

    @Test
    fun aBookImportedAgainOnANewPhoneIsNotRestoredTwice() {
        val inDrive = SnapshotBook(
            id = "old-id",
            title = "Book",
            author = "Author",
            durationMs = 1000,
            positionMs = 10,
            speed = 1f,
            skipSilence = false,
            voiceBoost = false,
            status = "IN_PROGRESS",
            sourceKey = "same-files",
            addedAt = 1,
            files = listOf(SnapshotFile(0, "a.m4b", 10, 1000, "abc", "drive1")),
            chapters = emptyList()
        )
        val other = inDrive.copy(id = "other", sourceKey = "other-files")
        val noKey = inDrive.copy(id = "no-key", sourceKey = "")
        val halfUploaded = inDrive.copy(id = "half", files = listOf(SnapshotFile(0, "b.mp3", 10, 1000, "abc", null)))
        val snap = LibrarySnapshot(savedAt = 3, books = listOf(inDrive, other, noKey, halfUploaded))
        // This phone imported the same files under a new id; an empty key never matches anything.
        val keys = setOf("same-files", "")
        assertEquals(listOf(other, noKey), LibrarySnapshotJson.missing(snap, knownIds = setOf("new-id"), keys))
        assertEquals(emptyList<SnapshotBook>(), LibrarySnapshotJson.carried(snap, setOf("new-id"), keys))
    }

    @Test
    fun carriedBooksArePrunedOnceTheBookIsBack() {
        val carried = SnapshotBook(
            id = "old",
            title = "Book",
            author = "Author",
            durationMs = 1000,
            positionMs = 10,
            speed = 1f,
            skipSilence = false,
            voiceBoost = false,
            status = "IN_PROGRESS",
            sourceKey = "files",
            addedAt = 1,
            files = listOf(SnapshotFile(0, "b.mp3", 10, 1000, "abc", null)),
            chapters = emptyList()
        )
        val other = carried.copy(id = "other", sourceKey = "other-files")
        val list = listOf(carried, other, other)
        assertEquals(listOf(other), LibrarySnapshotJson.stillCarried(list, setOf("new"), setOf("files")))
        assertEquals(listOf(other), LibrarySnapshotJson.stillCarried(list, setOf("old"), emptySet()))
        assertEquals(listOf(carried, other), LibrarySnapshotJson.stillCarried(list, emptySet(), emptySet()))
    }

    @Test
    fun settingsTravelInLibraryJson() {
        val snap = LibrarySnapshot(
            savedAt = 1,
            books = emptyList(),
            settings = SnapshotSettings(skipBackSec = 10, skipForwardSec = 60, smartRewind = false, theme = "DARK")
        )
        assertEquals(snap, LibrarySnapshotJson.decode(LibrarySnapshotJson.encode(snap)))
        // Files from before settings were backed up still read, without settings.
        assertNull(LibrarySnapshotJson.decode("""{"version":1,"savedAt":1,"books":[]}""")?.settings)
    }

    @Test
    fun coversPerRowTravelAndOldFilesKeepTheDefaults() {
        val snap = LibrarySnapshot(
            savedAt = 1,
            books = emptyList(),
            settings = SnapshotSettings(booksPerRow = 3, podcastsPerRow = 2)
        )
        assertEquals(snap, LibrarySnapshotJson.decode(LibrarySnapshotJson.encode(snap)))
        val old = LibrarySnapshotJson.decode("""{"version":1,"savedAt":1,"books":[],"settings":{"theme":"DARK"}}""")
        assertEquals(2, old?.settings?.booksPerRow)
        assertEquals(1, old?.settings?.podcastsPerRow)
        // A hand-edited backup can't ask for more covers than a row holds.
        val prefs = PlaybackPrefs(booksPerRow = 9, podcastsPerRow = 0).withinChoices()
        assertEquals(4, prefs.booksPerRow)
        assertEquals(1, prefs.podcastsPerRow)
    }

    @Test
    fun backgroundToneTravelsAndOldFilesKeepTheDefault() {
        val snap = LibrarySnapshot(
            savedAt = 1,
            books = emptyList(),
            settings = SnapshotSettings(toneLight = 2, toneDark = 8)
        )
        assertEquals(snap, LibrarySnapshotJson.decode(LibrarySnapshotJson.encode(snap)))
        val old = LibrarySnapshotJson.decode("""{"version":1,"savedAt":1,"books":[],"settings":{"theme":"DARK"}}""")
        assertEquals(5, old?.settings?.toneLight)
        assertEquals(5, old?.settings?.toneDark)
        // A hand-edited backup can't go past the slider's ends.
        val prefs = PlaybackPrefs(toneLight = 99, toneDark = -1).withinChoices()
        assertEquals(10, prefs.toneLight)
        assertEquals(0, prefs.toneDark)
    }

    @Test
    fun snapshotFromNewerAppIsRejected() {
        val text = """{"version":${LibrarySnapshotJson.VERSION + 1},"savedAt":1,"books":[]}"""
        assertNull(LibrarySnapshotJson.decode(text))
        assertNull(LibrarySnapshotJson.decode("{not json"))
        assertEquals(0, LibrarySnapshotJson.decode("""{"version":1,"savedAt":1,"books":[]}""")?.books?.size)
    }

    @Test
    fun aLibraryFileFromANewerAppIsRecognised() {
        assertTrue(LibrarySnapshotJson.isNewer("""{"version": 99, "books": []}"""))
        assertFalse(LibrarySnapshotJson.isNewer("""{"version": ${LibrarySnapshotJson.VERSION}, "books": []}"""))
        assertFalse(LibrarySnapshotJson.isNewer("not json"))
        assertFalse(LibrarySnapshotJson.isNewer("""{"books": []}"""))
    }
}
