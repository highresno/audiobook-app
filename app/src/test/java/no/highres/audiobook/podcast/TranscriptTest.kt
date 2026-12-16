package no.highres.audiobook.podcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TranscriptTest {
    @Test
    fun webVttCuesBecomeTimedLinesWithSpeakers() {
        val vtt = """
            WEBVTT

            1
            00:00:01.000 --> 00:00:03.500
            <v Anna>Hello and welcome.

            00:01:02.250 --> 00:01:05.000 align:start
            <v Bob>Thanks &amp; hi!
        """.trimIndent()
        val lines = Transcript.parse(vtt, "text/vtt")
        assertEquals(2, lines.size)
        assertEquals(1_000L, lines[0].startMs)
        assertEquals("Anna", lines[0].speaker)
        assertEquals("Hello and welcome.", lines[0].text)
        assertEquals(62_250L, lines[1].startMs)
        assertEquals("Thanks & hi!", lines[1].text)
    }

    @Test
    fun srtIsReadEvenWithoutItsType() {
        val srt = "1\n00:00:02,500 --> 00:00:04,000\nFirst line.\n\n2\n01:00:00,000 --> 01:00:01,000\nAn hour in."
        val lines = Transcript.parse(srt, null)
        assertEquals(listOf(2_500L, 3_600_000L), lines.map { it.startMs })
    }

    @Test
    fun podcastIndexJsonWordsAreJoinedIntoSentences() {
        val json = """
            {"version": "1.0.0", "segments": [
              {"speaker": "Anna", "startTime": 0.5, "endTime": 0.8, "body": "Good"},
              {"speaker": "Anna", "startTime": 0.8, "endTime": 1.2, "body": "morning."},
              {"speaker": "Anna", "startTime": 1.4, "endTime": 1.9, "body": "Today"},
              {"speaker": "Bob", "startTime": 2.0, "endTime": 2.2, "body": "Hi"}
            ]}
        """.trimIndent()
        val lines = Transcript.parse(json, "application/json")
        assertEquals(listOf("Good morning.", "Today", "Hi"), lines.map { it.text })
        assertEquals(listOf(500L, 1_400L, 2_000L), lines.map { it.startMs })
    }

    @Test
    fun htmlAndPlainTextAreShownWithoutTimes() {
        val lines = Transcript.parse("<p>One</p><p>Two &amp; three</p>", "text/html")
        assertEquals(listOf("One", "Two & three"), lines.map { it.text })
        assertNull(lines[0].startMs)
    }

    @Test
    fun theLinePlayingNowIsTheLastThatStarted() {
        val lines = listOf(
            Transcript.Line(1_000, null, "a"),
            Transcript.Line(5_000, null, "b"),
            Transcript.Line(9_000, null, "c")
        )
        assertEquals(-1, Transcript.lineAt(lines, 500))
        assertEquals(0, Transcript.lineAt(lines, 4_999))
        assertEquals(1, Transcript.lineAt(lines, 5_000))
        assertEquals(2, Transcript.lineAt(lines, 60_000))
    }

    @Test
    fun timedTypesRankAboveReadOnlyOnes() {
        assertEquals(true, Transcript.rank("text/vtt") > Transcript.rank("text/html"))
        assertEquals(0, Transcript.rank("audio/mpeg"))
    }
}
