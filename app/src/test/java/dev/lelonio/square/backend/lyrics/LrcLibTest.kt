package dev.lelonio.square.backend.lyrics

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** LRCLIB's answers, as the lyrics view gets them (T1). Invented lyrics. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
class LrcLibTest {

    @Test fun syncedLyricsWinAndKeepTheirGaps() {
        val lyrics = LrcLib.parseRecord(
            """{"id":1,"trackName":"Prova","artistName":"Nessuno","duration":180,"instrumental":false,
               "plainLyrics":"Prima riga\nSeconda riga",
               "syncedLyrics":"[00:01.50] Prima riga\n[00:04.00]\n[01:02.345] Seconda riga"}""",
        )!!
        assertTrue(lyrics.synced)
        assertEquals(listOf(1_500L, 4_000L, 62_345L), lyrics.lines.map { it.startTimeMs })
        assertEquals(listOf("Prima riga", "", "Seconda riga"), lyrics.lines.map { it.text })
    }

    @Test fun plainLyricsWhenThatIsAllThereIs() {
        val lyrics = LrcLib.parseRecord("""{"plainLyrics":"Riga uno\n\nRiga due","syncedLyrics":null}""")!!
        assertFalse(lyrics.synced)
        assertEquals(listOf("Riga uno", "Riga due"), lyrics.lines.map { it.text })
    }

    @Test fun anInstrumentalOrAnEmptyRecordIsNoLyrics() {
        assertNull(LrcLib.parseRecord("""{"instrumental":true,"plainLyrics":null,"syncedLyrics":null}"""))
        assertNull(LrcLib.parseRecord("""{"plainLyrics":"","syncedLyrics":""}"""))
        assertNull(LrcLib.parseRecord("not json"))
    }

    @Test fun anExactRecordOfAnotherRecordingIsNotTaken() {
        val record = """{"duration":240,"syncedLyrics":"[00:01.00] Versione lunga"}"""
        assertNull(LrcLib.parseRecord(record, durationMs = 180_000))
        assertEquals("Versione lunga", LrcLib.parseRecord(record, durationMs = 241_500)!!.lines.single().text)
        // Without its length a record is taken only when the song's is unknown too.
        val noLength = """{"syncedLyrics":"[00:01.00] Senza durata"}"""
        assertNull(LrcLib.parseRecord(noLength, durationMs = 180_000))
        assertEquals("Senza durata", LrcLib.parseRecord(noLength)!!.lines.single().text)
    }

    @Test fun theSearchPicksTheClosestLengthAndPrefersSynced() {
        val answers = """[
            {"duration":240,"syncedLyrics":"[00:01.00] Troppo lunga"},
            {"duration":183,"plainLyrics":"Solo testo"},
            {"duration":181,"syncedLyrics":"[00:01.00] Giusta"},
            {"duration":178,"syncedLyrics":"[00:01.00] Quasi"}
        ]"""
        assertEquals("Giusta", LrcLib.pickFromSearch(answers, 180_000)!!.lines.single().text)
        // Nothing synced close enough: the plain one of the right length.
        assertEquals(
            "Solo testo",
            LrcLib.pickFromSearch("""[{"duration":240,"syncedLyrics":"[00:01.00] No"},{"duration":180,"plainLyrics":"Solo testo"}]""", 180_000)!!
                .lines.single().text,
        )
        assertNull(LrcLib.pickFromSearch("""[{"duration":300,"syncedLyrics":"[00:01.00] No"}]""", 180_000))
        assertNull(LrcLib.pickFromSearch("""[{"duration":0,"syncedLyrics":"[00:01.00] No"},{"syncedLyrics":"[00:01.00] No"}]""", 180_000))
        assertNull(LrcLib.pickFromSearch("[]", 180_000))
    }

    @Test fun titlesAndArtistsAsLrclibFilesThem() {
        assertEquals("Canzone", "Canzone (feat. Qualcuno)".lyricsTitle())
        assertEquals("Canzone", "Canzone - 2011 Remaster".lyricsTitle())
        assertEquals("Canzone", "Canzone (Official Video)".lyricsTitle())
        assertEquals("Canzone - Live", "Canzone - Live".lyricsTitle())
        assertEquals("Primo", "Primo, Secondo".leadArtist())
        assertEquals("Primo", "Primo feat. Secondo".leadArtist())
        assertEquals("Solo", "Solo".leadArtist())
    }
}
