package dev.lelonio.square.ui.airpods

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P5 (PRESTAZIONI.md): a refresh of the earbuds that found nothing new publishes nothing.
 *
 * The clock is the only thing that differs between two such refreshes, and it is read by the freshness
 * of a battery reading alone: the same screen, unless a reading has gone stale in between (which the
 * host's own deadline refresh is there to catch).
 */
class AirPodsSameScreenTest {
    @Test fun onlyTheClockMovedIsTheSameScreen() {
        val s = uiFixture()
        assertTrue(s.sameScreenAs(s.copy(nowMs = s.nowMs + 5_000)))
        assertTrue(s.sameScreenAs(s))
    }

    @Test fun aReadingThatWentStaleIsNotTheSameScreen() {
        val s = uiFixture() // battery of the earbuds read at 1 000 ms, fresh for five minutes
        assertFalse(s.sameScreenAs(s.copy(nowMs = 301_000)))
        assertTrue(s.sameScreenAs(s.copy(nowMs = 300_999)))
    }

    @Test fun anythingElseThatChangedIsNotTheSameScreen() {
        val s = uiFixture()
        assertFalse(s.sameScreenAs(s.copy(enabled = false)))
        assertFalse(s.sameScreenAs(s.copy(nowMs = s.nowMs + 1, localVolumePercent = 40)))
        assertFalse(s.sameScreenAs(s.copy(diagnostics = listOf("x"))))
    }
}
