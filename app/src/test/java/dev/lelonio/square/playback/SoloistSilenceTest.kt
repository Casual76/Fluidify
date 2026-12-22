// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import dev.lelonio.square.playback.SoloistSilence.Facts
import dev.lelonio.square.playback.SoloistSilence.Step
import org.junit.Assert.assertEquals
import org.junit.Test

/** R-5 and R-6 (21/12): what a silent Soloist means, second by second. */
class SoloistSilenceTest {
    private var now = 0L
    private var written = 0L
    private val silence = SoloistSilence { now }

    private fun after(seconds: Int, facts: Facts, sounding: Boolean = false): List<Step> = (1..seconds * 4).map {
        now += 250
        if (sounding) written++
        silence.update(facts.copy(written = written))
    }.distinct()

    private val playing = Facts(wanted = true, written = 0, network = true, copy = false)

    @Test fun musicThatIsHeardIsLeftAloneWhateverTheNetwork() {
        for (network in listOf(true, false)) for (copy in listOf(true, false)) for (preferred in listOf(true, false)) {
            assertEquals(listOf(Step.NOTHING),
                after(60, playing.copy(network = network, copy = copy, copyPreferred = preferred), sounding = true))
        }
    }

    @Test fun withACopyAndNoNetworkTheCopyTakesOverAtOnce() {
        after(5, playing, sounding = true)
        assertEquals(listOf(Step.NOTHING), after(1, playing.copy(network = false, copy = true)))
        assertEquals(listOf(Step.LEAVE), after(1, playing.copy(network = false, copy = true)))
    }

    @Test fun theCopyTakesOverOnMobileDataTooWhenTheListenerWantsIt() {
        after(5, playing, sounding = true)
        assertEquals(Step.LEAVE, after(2, playing.copy(copy = true, copyPreferred = true)).last())
    }

    /** A-3: Android believes in a Wi-Fi left behind for a good while. With a copy nobody waits for it to find out. */
    @Test fun withACopySecondsOfSilenceAreEnoughWhateverAndroidSays() {
        after(5, playing, sounding = true)
        assertEquals(listOf(Step.NOTHING), after(2, playing.copy(copy = true)))
        assertEquals(Step.LEAVE, after(1, playing.copy(copy = true)).last())
        silence.reset()
        assertEquals("a song still on its way has its own time", listOf(Step.NOTHING),
            after(9, playing.copy(copy = true, starting = true)))
    }

    /** A2-12: a resume that takes three seconds is no silence of three seconds: its music is about to be heard. */
    @Test fun theTimeASongTakesToStartIsNotASilence() {
        after(5, playing, sounding = true)
        assertEquals(listOf(Step.NOTHING), after(4, playing.copy(copy = true, starting = true)))
        assertEquals(listOf(Step.NOTHING), after(2, playing.copy(copy = true)))
        assertEquals(Step.LEAVE, after(1, playing.copy(copy = true)).last())
    }

    @Test fun withoutACopyItWaitsForAsLongAsItTakes() {
        after(5, playing, sounding = true)
        assertEquals(listOf(Step.NOTHING, Step.WAIT), after(3_600, playing.copy(network = false)))
        // Back: Soloist has its ten seconds, still waiting, then the song goes to librespot.
        assertEquals(listOf(Step.WAIT), after(9, playing))
        assertEquals(Step.LEAVE, after(2, playing).last())
    }

    @Test fun soloistHeardAgainInTimeKeepsTheSong() {
        after(5, playing, sounding = true)
        after(30, playing.copy(network = false))
        after(5, playing)
        assertEquals(listOf(Step.NOTHING), after(60, playing, sounding = true))
    }

    @Test fun aNetworkThatComesAndGoesGivesSoloistItsTimeEachTime() {
        after(5, playing, sounding = true)
        repeat(20) {
            after(5, playing.copy(network = false))
            assertEquals(listOf(Step.WAIT), after(8, playing))
        }
    }

    @Test fun nothingIsDoneForMusicNobodyWants() {
        after(5, playing, sounding = true)
        after(5, playing.copy(network = false))
        assertEquals(listOf(Step.NOTHING), after(600, playing.copy(network = false, wanted = false, copy = true)))
        assertEquals(listOf(Step.NOTHING), after(600, playing.copy(wanted = false)))
        // Wanted again: what was silent before does not count.
        assertEquals(listOf(Step.NOTHING), after(9, playing))
    }

    @Test fun aSongJustAskedForHasItsOwnTimeWithANetwork() {
        assertEquals(listOf(Step.NOTHING), after(40, playing.copy(starting = true)))
        assertEquals(Step.WAIT, after(5, playing.copy(starting = true, network = false)).last())
        assertEquals(Step.LEAVE, after(11, playing.copy(starting = true)).last())
    }

    @Test fun aLongSilenceWithANetworkGivesTheSongBack() {
        after(5, playing, sounding = true)
        assertEquals(listOf(Step.NOTHING), after(9, playing))
        assertEquals(Step.LEAVE, after(2, playing).last())
    }
}
