// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** INT-3: Soloist's echo does not take a suspended focus back, as librespot's; the listener's play does. */
class SoloistFocusGateTest {
    private class FakeFocus(var suspended: Boolean = false, var refused: Boolean = false) : SoloistFocus {
        val asked = mutableListOf<Boolean>()
        var pauses = 0

        override fun request(takeBack: Boolean): Boolean {
            asked += takeBack
            if (refused) return false
            if (takeBack) suspended = false
            return !suspended
        }

        override fun paused() {
            pauses++
        }

        override fun release() = Unit
    }

    @Test
    fun `an echo with the focus suspended is told to pause, and does not take the focus back`() {
        val focus = FakeFocus(suspended = true)
        val gate = SoloistFocusGate(focus)
        assertFalse(gate.echoPlays())
        assertEquals(listOf(false), focus.asked)
        assertTrue(focus.suspended)
    }

    @Test
    fun `the listener's play takes a suspended focus back`() {
        val focus = FakeFocus(suspended = true)
        val gate = SoloistFocusGate(focus)
        assertTrue(gate.listenerPlays())
        assertEquals(listOf(true), focus.asked)
        assertFalse(focus.suspended)
        // Once the focus is ours again, an echo plays.
        assertTrue(gate.echoPlays())
    }

    @Test
    fun `refused by the system (a call), nothing plays either way`() {
        val focus = FakeFocus(refused = true)
        val gate = SoloistFocusGate(focus)
        assertFalse(gate.listenerPlays())
        assertFalse(gate.echoPlays())
    }

    @Test
    fun `without a focus everything plays, and a pause is passed on`() {
        assertTrue(SoloistFocusGate(null).echoPlays())
        assertTrue(SoloistFocusGate(null).listenerPlays())
        val focus = FakeFocus()
        SoloistFocusGate(focus).paused()
        assertEquals(1, focus.pauses)
    }
}
