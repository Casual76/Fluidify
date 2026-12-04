// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** S5: the account check from the app's Connect devices (#261), and the takeover choice. */
class SoloistConnectTest {
    private var clock = 0L
    private val sighting = SoloistDeviceSighting(now = { clock })
    private val others = listOf("laptop", "watch")

    @Test
    fun `seen in the app account's devices is the same account, said once`() {
        sighting.onSoloist("solo", loggedIn = true)
        assertNull(sighting.onDevices(others))
        assertEquals(true, sighting.onDevices(others + "solo"))
        assertNull(sighting.onDevices(others + "solo"))
        // Seen once: a later list without it is a list in flux, never another account.
        clock += 10 * SoloistDeviceSighting.GRACE_MS
        repeat(5) { assertNull(sighting.onDevices(others)) }
    }

    @Test
    fun `not seen in three lists after two minutes is another account`() {
        sighting.onSoloist("solo", loggedIn = true)
        repeat(5) { assertNull(sighting.onDevices(others)) }
        clock += SoloistDeviceSighting.GRACE_MS - 1
        assertNull(sighting.onDevices(others))
        clock += 1
        assertEquals(false, sighting.onDevices(others))
        assertNull(sighting.onDevices(others))
        // And it comes back if Spotify lists it after all.
        assertEquals(true, sighting.onDevices(listOf("solo")))
    }

    @Test
    fun `the grace alone is not enough, nor are empty lists`() {
        sighting.onSoloist("solo", loggedIn = true)
        clock += 10 * SoloistDeviceSighting.GRACE_MS
        assertNull(sighting.onDevices(emptyList()))
        assertNull(sighting.onDevices(emptyList()))
        assertNull(sighting.onDevices(others))
        assertNull(sighting.onDevices(others))
        assertEquals(false, sighting.onDevices(others))
    }

    @Test
    fun `nothing is said before Soloist is signed in with an id, and a new sign-in starts over`() {
        assertNull(sighting.onDevices(others))
        sighting.onSoloist(null, loggedIn = true)
        sighting.onSoloist("solo", loggedIn = false)
        clock += 10 * SoloistDeviceSighting.GRACE_MS
        repeat(4) { assertNull(sighting.onDevices(others)) }

        sighting.onSoloist("solo", loggedIn = true)
        assertEquals(true, sighting.onDevices(listOf("solo")))
        sighting.onSoloist("solo-2", loggedIn = true)
        clock += SoloistDeviceSighting.GRACE_MS
        assertNull(sighting.onDevices(listOf("solo")))
        assertNull(sighting.onDevices(listOf("solo")))
        assertEquals(false, sighting.onDevices(listOf("solo")))
    }

    @Test
    fun `with the log's name the name wins over a device not seen`() {
        assertEquals(AccountMatch.SAME, SoloistAccountCheck.match("alessio", "Alessio", seenInAppDevices = false))
        assertEquals(AccountMatch.DIFFERENT, SoloistAccountCheck.match(null, "alessio", seenInAppDevices = false))
        assertEquals(AccountMatch.SAME, SoloistAccountCheck.match("other", "alessio", seenInAppDevices = true))
    }

    @Test
    fun `a queue already on librespot waits for the next one unless the choice changes`() {
        assertFalse(SoloistTakeover.NEXT_QUEUE.movesNow(hasQueue = true, playing = true))
        assertTrue(SoloistTakeover.AT_ONCE.movesNow(hasQueue = true, playing = true))
        assertFalse(SoloistTakeover.AT_ONCE.movesNow(hasQueue = true, playing = false))
        assertFalse(SoloistTakeover.AT_ONCE.movesNow(hasQueue = false, playing = true))
    }
    @Test
    fun `lists that never change still count, by time, and the account is asked when overdue`() {
        sighting.onSoloist("solo", loggedIn = true)
        assertFalse(sighting.overdue())
        // The same list every 30 s (a tick, not a change of the StateFlow).
        repeat(3) {
            clock += 30_000
            assertNull(sighting.onDevices(others))
        }
        assertFalse(sighting.overdue())
        clock += 30_000
        assertTrue(sighting.overdue())
        assertEquals(false, sighting.onDevices(others))
        assertFalse(sighting.overdue())
    }

    @Test
    fun `another account in the app voids what was decided`() {
        sighting.onSoloist("solo", loggedIn = true)
        assertEquals(true, sighting.onDevices(listOf("solo")))
        sighting.reset()
        assertNull(sighting.onDevices(listOf("solo")))
        assertFalse(sighting.overdue())
        // Told again by the next refresh, it starts over.
        sighting.onSoloist("solo", loggedIn = true)
        assertEquals(true, sighting.onDevices(listOf("solo")))
    }

    @Test
    fun `a short drop keeps Soloist playing for the grace, a real stop does not`() {
        val grace = SoloistPlaysGrace(now = { clock })
        assertFalse(grace.update(ready = false, transient = true))
        assertTrue(grace.update(ready = true, transient = false))
        // Wi-Fi to mobile data: offline for a moment.
        assertTrue(grace.update(ready = false, transient = true))
        clock += SoloistPlaysGrace.GRACE_MS - 1
        assertTrue(grace.update(ready = false, transient = true))
        assertTrue(grace.update(ready = true, transient = false))
        // Back, then gone for longer than the grace.
        assertTrue(grace.update(ready = false, transient = true))
        clock += SoloistPlaysGrace.GRACE_MS
        assertFalse(grace.update(ready = false, transient = true))
        // Switched off, another account, given up: at once.
        assertTrue(grace.update(ready = true, transient = false))
        assertFalse(grace.update(ready = false, transient = false))
        val offline = EngineDecision(SoloistEngineChoice.LIBRESPOT, FallbackReason.OFFLINE)
        val off = EngineDecision(SoloistEngineChoice.LIBRESPOT, FallbackReason.NOT_WANTED)
        assertTrue(SoloistPlaysGrace.transient(offline, loggedIn = true))
        assertTrue(SoloistPlaysGrace.transient(EngineDecision(SoloistEngineChoice.SOLOIST), loggedIn = false))
        assertFalse(SoloistPlaysGrace.transient(off, loggedIn = true))
        assertFalse(SoloistPlaysGrace.transient(EngineDecision(SoloistEngineChoice.LIBRESPOT, FallbackReason.OTHER_ACCOUNT), loggedIn = true))
    }

    @Test
    fun `without Soloist nothing starts`() {
        // Off by default, off on a build without the runtime, off when switched off from afar.
        assertFalse(SoloistGate.activates(SoloistChoice(), packaged = true))
        assertFalse(SoloistGate.activates(SoloistChoice(wanted = true), packaged = false))
        assertFalse(SoloistGate.activates(SoloistChoice(wanted = true, remoteOff = true), packaged = true))
        assertTrue(SoloistGate.activates(SoloistChoice(wanted = true), packaged = true))
        assertEquals(SoloistChoice(), SoloistSwitch.current)
    }
}
