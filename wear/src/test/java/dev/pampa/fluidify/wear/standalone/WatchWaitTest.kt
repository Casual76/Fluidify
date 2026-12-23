package dev.pampa.fluidify.wear.standalone

import dev.pampa.fluidify.wear.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the watch says of a song it waits for, and of one it has stopped waiting for. */
class WatchWaitTest {
    private val wait = WatchWait()
    private val said get() = wait.words.value

    @Test fun nothingIsSaidWhileNothingIsWaitedFor() {
        wait.update(wanted = true, waits = false, online = false, song = "a")
        assertNull(said)
    }

    @Test fun whatIsMissingIsTheNetworkOrTheSong() {
        wait.update(wanted = true, waits = true, online = false, song = "a")
        assertEquals(R.string.rete_in_attesa, said)
        wait.update(wanted = true, waits = true, online = true, song = "a")
        assertEquals(R.string.rete_brano_riprovo, said)
    }

    @Test fun theNetworkIsNotNamedForAMomentOfSilence() {
        wait.update(wanted = true, waits = true, online = false, song = "a", quietLong = false)
        assertNull(said)
        wait.update(wanted = true, waits = true, online = false, song = "a", quietLong = true)
        assertEquals(R.string.rete_in_attesa, said)
        // Said once, it is not taken back by a command that starts the count again.
        wait.update(wanted = true, waits = true, online = false, song = "b", quietLong = false)
        assertEquals(R.string.rete_in_attesa, said)
    }

    @Test fun howAWaitEndedStaysUntilPlay() {
        wait.update(wanted = true, waits = true, online = false, song = "a")
        wait.giveUp("a")
        assertEquals(R.string.rete_non_tornata, said)
        // The pause that ends the wait, the service going, and the next one with the same song.
        wait.update(wanted = false, waits = false, online = true, song = "a")
        wait.stop()
        assertEquals(R.string.rete_non_tornata, said)
        wait.update(wanted = true, waits = false, online = true, song = "a")
        assertNull(said)
    }

    @Test fun itGoesWithAnotherSongAndWithThePlayer() {
        wait.update(wanted = true, waits = true, online = true, song = "a")
        wait.giveUp("a")
        assertEquals(R.string.rete_brano_non_caricato, said)
        wait.update(wanted = false, waits = false, online = true, song = "b")
        assertNull(said)
        wait.giveUp("b")
        wait.forget()
        assertNull(said)
    }

    /** With the service gone nothing is being tried, so nothing says it is. */
    @Test fun aWaitDoesNotOutliveTheService() {
        wait.update(wanted = true, waits = true, online = false, song = "a")
        wait.stop()
        assertNull(said)
    }
}
