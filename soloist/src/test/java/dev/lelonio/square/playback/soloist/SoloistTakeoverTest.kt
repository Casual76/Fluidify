package dev.lelonio.square.playback.soloist

import androidx.media3.common.Player
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Soloist taking over a queue that already plays on librespot (Alessio, 4/12:
 * «quando si attiva Soloist viene ricaricata la stessa coda, ma il punto non
 * importa»). The service code around it needs Android; what it decides, the
 * order it does it in, and what Soloist is sent are here.
 */
class SoloistTakeoverTest {

    private val playing = TakeoverState(
        hasQueue = true, settled = true, librespotInFront = true, mirroring = false,
        accountElsewhere = false, soloistTakesCurrent = true,
    )

    @Test
    fun `a queue playing on librespot moves at once`() {
        assertTrue(SoloistTakeover.AT_ONCE.movesNow(playing))
        assertFalse("Square's way, kept for comparison", SoloistTakeover.NEXT_QUEUE.movesNow(playing))
    }

    @Test
    fun `what keeps it where it is`() {
        val cases = mapOf(
            "still loading" to playing.copy(settled = false),
            "nothing to move" to playing.copy(hasQueue = false),
            "a local file, a video or Soloist already in front" to playing.copy(librespotInFront = false),
            "librespot drawing another device or the account's last track" to playing.copy(mirroring = true),
            "the account plays on another device" to playing.copy(accountElsewhere = true),
            "a downloaded song, a file, no network" to playing.copy(soloistTakesCurrent = false),
        )
        cases.forEach { (why, state) -> assertFalse(why, SoloistTakeover.AT_ONCE.movesNow(state)) }
    }

    @Test
    fun `Soloist is sent the same queue, the song playing included, once`() {
        // What the service does: the saved queue put back paused (restoreTimeline), then play.
        val queue = SoloistQueue<String> { it }
        val tracks = (0 until 30).map { "spotify:track:t$it" }
        queue.stageHandover(tracks, 7, 81_000, "spotify:playlist:p", Player.REPEAT_MODE_ALL)
        assertFalse(queue.playWhenReady)
        assertEquals(tracks, queue.shown().app)
        assertTrue(queue.setPlayWhenReady(false).isEmpty())

        val sent = queue.setPlayWhenReady(true)

        assertEquals(
            listOf(SoloistCommand.Play(SoloistPlayRequest(tracks, 7, 81_000, paused = false, contextUri = "spotify:playlist:p", orderedRepeat = Player.REPEAT_MODE_ALL))),
            sent,
        )
        assertTrue("a second play starts nothing again", queue.setPlayWhenReady(true).none { it is SoloistCommand.Play })
    }
    @Test fun `Connect play disables a second shuffle in the same request`() {
        val request = SoloistPlayRequest(listOf("a", "c", "a", "b"), 2, 200, false,
            "spotify:playlist:p", Player.REPEAT_MODE_ALL)
        val command = Json.parseToJsonElement(SoloistMessages.connectPlay(request)).jsonObject
            .getValue("command").jsonObject
        val options = command.getValue("options").jsonObject
        val overrides = options.getValue("player_options_override").jsonObject
        assertEquals("false", overrides.getValue("shuffling_context").jsonPrimitive.content)
        assertEquals("true", overrides.getValue("repeating_context").jsonPrimitive.content)
        val selected = options.getValue("skip_to").jsonObject
        assertEquals("2", selected.getValue("track_index").jsonPrimitive.content)
        assertFalse("a URI would select the first copy of the track", "track_uri" in selected)
    }
}
