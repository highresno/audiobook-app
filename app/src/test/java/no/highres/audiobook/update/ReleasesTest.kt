package no.highres.audiobook.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleasesTest {
    private fun release(
        tag: String,
        body: String = "- Change $tag",
        digest: String? = null,
        draft: Boolean = false
    ) = """
        {"tag_name":"$tag","draft":$draft,"prerelease":${tag.endsWith("-exp")},"body":${quote(body)},
         "assets":[{"name":"audiobook.apk","size":100,
           "browser_download_url":"https://example.com/$tag.apk"${digest?.let { ",\"digest\":\"$it\"" } ?: ""}}]}
    """.trimIndent()

    private fun quote(s: String) = "\"" + s.replace("\n", "\\n") + "\""

    private fun list(vararg r: String) = "[" + r.joinToString(",") + "]"

    @Test
    fun readsChannelVersionAndDigest() {
        val r = Releases.parse(list(release("v0.1.42-exp", digest = "sha256:ABC"), release("v0.1.40")))
        assertEquals(2, r.size)
        assertEquals(42, r[0].versionCode)
        assertEquals("0.1.42", r[0].versionName)
        assertEquals(UpdateChannel.Experimental, r[0].channel)
        assertEquals("abc", r[0].sha256)
        assertEquals(UpdateChannel.Stable, r[1].channel)
        assertNull(r[1].sha256)
    }

    @Test
    fun skipsDraftsUnknownTagsAndReleasesWithoutApk() {
        val noApk = """{"tag_name":"v0.1.50","body":"","assets":[]}"""
        val r = Releases.parse(list(release("v0.1.51", draft = true), release("stable-20261212-1000"), noApk))
        assertEquals(emptyList<AppRelease>(), r)
    }

    @Test
    fun picksNewestInChannelAndCollectsNotesSinceInstalled() {
        val r = Releases.parse(
            list(
                release("v0.1.45-exp", "- Third"),
                release("v0.1.44", "- Stable only"),
                release("v0.1.43-exp", "- Second"),
                release("v0.1.41-exp", "- Already installed")
            )
        )
        val u = Releases.pick(r, UpdateChannel.Experimental, currentCode = 42)!!
        assertEquals(45, u.release.versionCode)
        assertEquals(listOf("Third", "Second"), u.notes)
        assertEquals(44, Releases.pick(r, UpdateChannel.Stable, 42)!!.release.versionCode)
        assertNull(Releases.pick(r, UpdateChannel.Experimental, 45))
    }

    @Test
    fun cleansNoteLines() {
        val lines = Releases.noteLines("- Faster import [skip ci]\n- Merge branch 'x'\n\n* Better covers")
        assertEquals(listOf("Faster import", "Better covers"), lines)
    }
}
