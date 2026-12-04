package dev.lelonio.square.playback.soloist

import kotlinx.coroutines.test.runTest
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
        hasQueue = true, playing = true, librespotInFront = true, mirroring = false,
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
            "paused: it waits for the next queue" to playing.copy(playing = false),
            "nothing to move" to playing.copy(hasQueue = false),
            "a local file, a video or Soloist already in front" to playing.copy(librespotInFront = false),
            "librespot drawing another device or the account's last track" to playing.copy(mirroring = true),
            "the account plays on another device" to playing.copy(accountElsewhere = true),
            "a downloaded song, a file, no network" to playing.copy(soloistTakesCurrent = false),
        )
        cases.forEach { (why, state) -> assertFalse(why, SoloistTakeover.AT_ONCE.movesNow(state)) }
    }

    @Test
    fun `saved, Soloist in front, then play, in this order`() = runTest {
        val steps = mutableListOf<String>()
        var front = false
        val asked = takeOverPlayingQueue(
            save = { steps += "save" },
            putSoloistInFront = { steps += "front"; front = true },
            soloistInFront = { front },
            play = { steps += "play" },
        )
        assertTrue(asked)
        assertEquals(listOf("save", "front", "play"), steps)
    }

    @Test
    fun `no play when Soloist did not get in front`() = runTest {
        val steps = mutableListOf<String>()
        val asked = takeOverPlayingQueue(
            save = { steps += "save" },
            putSoloistInFront = { steps += "front" },
            soloistInFront = { false },
            play = { steps += "play" },
        )
        assertFalse(asked)
        assertEquals(listOf("save", "front"), steps)
    }

    @Test
    fun `Soloist is sent the same queue, the song playing included, once`() {
        // What the service does: the saved queue put back paused (restoreTimeline), then play.
        val queue = SoloistQueue<String> { it }
        val tracks = (0 until 30).map { "spotify:track:t$it" }
        assertTrue("nothing goes out before the play", queue.setItems(tracks, 7, 81_000, "spotify:playlist:p").isEmpty())

        val sent = queue.setPlayWhenReady(true)

        assertEquals(
            listOf(SoloistCommand.Play(SoloistPlayRequest(tracks, 7, 81_000, paused = false, contextUri = "spotify:playlist:p"))),
            sent,
        )
        assertTrue("a second play starts nothing again", queue.setPlayWhenReady(true).none { it is SoloistCommand.Play })
    }
}
