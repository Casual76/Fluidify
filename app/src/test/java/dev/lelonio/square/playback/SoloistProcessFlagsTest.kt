// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Review of S4–S5, point 4: nothing of Soloist's stays set after a service (or before one). */
class SoloistProcessFlagsTest {
    private val original = SoloistProcessFlags.switches

    @After fun restore() {
        SoloistProcessFlags.switches = original
        SoloistFront.active.value = false
    }

    @Test fun resetTurnsEverySwitchOffAndSoloistOutOfFront() {
        val calls = mutableListOf<String>()
        SoloistProcessFlags.switches = object : SoloistProcessFlags.Switches {
            override fun keepSounding(on: Boolean) { calls += "keep=$on" }
            override fun soloistOwns(on: Boolean) { calls += "owns=$on" }
            override fun connectHidden(on: Boolean) { calls += "hidden=$on" }
        }
        SoloistFront.active.value = true
        SoloistProcessFlags.reset()
        assertFalse(SoloistFront.active.value)
        assertEquals(listOf("keep=false", "owns=false", "hidden=false"), calls)
    }

    @Test fun oneSwitchFailingDoesNotKeepTheOthersSet() {
        val calls = mutableListOf<String>()
        SoloistProcessFlags.switches = object : SoloistProcessFlags.Switches {
            override fun keepSounding(on: Boolean) = throw UnsatisfiedLinkError("old core")
            override fun soloistOwns(on: Boolean) { calls += "owns=$on" }
            override fun connectHidden(on: Boolean) { calls += "hidden=$on" }
        }
        SoloistProcessFlags.reset()
        assertEquals(listOf("owns=false", "hidden=false"), calls)
    }
}
