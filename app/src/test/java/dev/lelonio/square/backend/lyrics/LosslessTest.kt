package dev.lelonio.square.backend.lyrics

import android.app.Application
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
class LosslessTest {
    @Test fun aerodynamicDoesNotTakeAKaraokeDocumentFromANeighbouringRecording() {
        // Titles and durations returned for the studio track in V6. The test only uses the index.
        val answers = listOf(
            result("Aerodynamic Beats / Gabrielle, Forget About the World (Live)", 212, "medley"),
            result("One More Time / Aerodynamic (Live)", 371, "live"),
            result("Aerodynamic (Daft Punk Remix)", 371, "remix"),
            result("Aerodynamic (Slum Village Remix)", 218, "other-remix"),
        )
        assertNull(Lossless.pick(answers, "Aerodynamic", "Daft Punk", 212_546))
    }

    @Test fun aMatchingTitleAndArtistWinOverAnUnrelatedRecordingOfTheSameLength() {
        val answers = listOf(
            result("Other Song", 213, "other-song"),
            result("Aerodynamic", 213, "cover", artist = "Other Artist"),
            result("AERODYNAMIC - 2011 Remaster", 212, "studio"),
        )
        assertEquals("https://lyrics.example/studio.ttml", Lossless.pick(answers, "Aerodynamic", "Daft Punk", 212_546))
    }

    private fun result(title: String, seconds: Int, id: String, artist: String = "Daft Punk") = JSONObject()
        .put("track_name", title)
        .put("artist_name", artist)
        .put("duration", seconds)
        .put("timing_type", "line")
        .put("lyricsUrl", "https://lyrics.example/$id.ttml")
}
