package no.highres.audiobook.podcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedImagesTest {
    @Test
    fun coverMustBeASquarePicture() {
        assertTrue(FeedImages.isCover(null, null, 0, 0, null))
        assertTrue(FeedImages.isCover("image/jpeg", "1/1", 3000, 3000, "artwork social"))
        assertTrue(FeedImages.isCover(null, null, 1400, 1400, null))
        assertFalse(FeedImages.isCover("video/mp4", null, 0, 0, null))
        assertFalse(FeedImages.isCover(null, "16/9", 0, 0, null))
        assertFalse(FeedImages.isCover(null, null, 1200, 400, null))
        assertFalse(FeedImages.isCover(null, null, 0, 0, "banner"))
    }

    @Test
    fun picksTheWidestInASrcset() {
        assertEquals(
            "https://x/b.jpg" to 1500,
            FeedImages.widestInSrcset("https://x/a.jpg 600w,\n https://x/b.jpg 1500w, https://x/c.jpg 150w")
        )
        assertNull(FeedImages.widestInSrcset("file:///a.jpg 600w"))
        assertNull(FeedImages.widestInSrcset(null))
    }

    @Test
    fun betterSourceWinsThenWiderImage() {
        val pick = ImagePick()
        pick.offer("https://x/thumb.jpg", ImageSource.MEDIA_THUMBNAIL, 3000)
        pick.offer("https://x/small.jpg", ImageSource.PODCAST_IMAGE, 300)
        pick.offer("https://x/large.jpg", ImageSource.PODCAST_IMAGE, 1400)
        pick.offer("https://x/logo.png", ImageSource.ATOM_LOGO)
        assertEquals("https://x/large.jpg", pick.url)
        pick.offer("  ", ImageSource.ITUNES)
        assertEquals("https://x/large.jpg", pick.url)
    }

    @Test
    fun borrowsTheNewestEpisodePicture() {
        fun item(id: String, at: Long, image: String?) =
            FeedItem(id, id, at, "https://x/$id.mp3", null, 0, 0, image)
        val items = listOf(item("a", 1, "https://x/a.jpg"), item("b", 3, null), item("c", 2, "https://x/c.jpg"))
        assertEquals("https://x/c.jpg", FeedImages.newestEpisodeImage(items))
        assertNull(FeedImages.newestEpisodeImage(listOf(item("b", 3, null))))
    }
}
