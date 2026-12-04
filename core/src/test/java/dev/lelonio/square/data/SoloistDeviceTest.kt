package dev.lelonio.square.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Soloist S5: while Soloist is the phone's player its Connect device is this phone's own.
 * In memory only: no engine, no JNI (the ids checked are Soloist's, answered before the engine).
 */
class SoloistDeviceTest {
    @After fun reset() = RemoteConnect.setSoloistDevice(null)

    @Test fun soloistsDeviceIsThisPhoneWhileItPlaysHere() {
        assertNull(RemoteConnect.soloistDevice)
        RemoteConnect.setSoloistDevice("  solo-1 ")
        assertEquals("solo-1", RemoteConnect.soloistDevice)
        assertTrue(RemoteConnect.isSoloist("solo-1"))
        assertTrue(RemoteConnect.isThisPhone("solo-1"))
        assertFalse(RemoteConnect.isSoloist(""))
        assertFalse(RemoteConnect.isSoloist("laptop"))
    }

    @Test fun noLongerOnceLibrespotIsThePhonesEngineAgain() {
        RemoteConnect.setSoloistDevice("solo-1")
        RemoteConnect.setSoloistDevice(null)
        assertNull(RemoteConnect.soloistDevice)
        assertFalse(RemoteConnect.isSoloist("solo-1"))
        assertFalse(RemoteConnect.soloistActive.value)
        RemoteConnect.setSoloistDevice("   ")
        assertNull(RemoteConnect.soloistDevice)
    }
    @Test fun soloistPlayingHereIsNeitherElsewhereNorAdoptedByLibrespot() {
        val onSoloist = RemoteConnect.placement(nativeElsewhere = true, active = "solo", soloistId = "solo")
        assertEquals(RemoteConnect.Placement(elsewhere = false, onSoloist = true, here = false), onSoloist)
        // A PC: elsewhere, as before.
        assertEquals(RemoteConnect.Placement(elsewhere = true, onSoloist = false, here = false),
            RemoteConnect.placement(nativeElsewhere = true, active = "pc", soloistId = "solo"))
        // librespot itself playing: here, as before.
        assertEquals(RemoteConnect.Placement(elsewhere = false, onSoloist = false, here = true),
            RemoteConnect.placement(nativeElsewhere = false, active = "phone", soloistId = "solo"))
        // Without Soloist nothing changes: its id unknown, the engine's word is the answer.
        assertEquals(RemoteConnect.Placement(elsewhere = true, onSoloist = false, here = false),
            RemoteConnect.placement(nativeElsewhere = true, active = "solo", soloistId = null))
        assertEquals(RemoteConnect.Placement(elsewhere = false, onSoloist = false, here = false),
            RemoteConnect.placement(nativeElsewhere = false, active = "", soloistId = null))
    }

    @Test fun aSessionEndingForgetsSoloistsDevice() {
        RemoteConnect.setSoloistDevice("solo-1")
        RemoteConnect.clear()
        assertNull(RemoteConnect.soloistDevice)
        assertFalse(RemoteConnect.soloistActive.value)
    }
}
