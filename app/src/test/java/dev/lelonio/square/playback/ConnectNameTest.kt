package dev.lelonio.square.playback

import dev.lelonio.square.playback.soloist.SoloistConnectName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** R13 (from Square cec76126 and 6de91320): this phone in Spotify's device list says it is Fluidify. */
class ConnectNameTest {

    @Test fun thePhonesNameAndTheApps() {
        assertEquals("Galaxy S25 (Fluidify)", ConnectName.of("Galaxy S25", testBuild = false))
    }

    @Test fun theTestCopyHasANameOfItsOwn() {
        val real = ConnectName.of("Galaxy S25", testBuild = false)
        val test = ConnectName.of("Galaxy S25", testBuild = true)
        assertEquals("Galaxy S25 (Fluidify prova)", test)
        assertNotEquals(real, test)
        assertTrue(ConnectName.isTestBuild("dev.pampa.fluidify.e4"))
        assertFalse(ConnectName.isTestBuild("dev.pampa.fluidify"))
    }

    @Test fun librespotAndSoloistReadAsTwoPlayersOfTheSamePhone() {
        for (test in listOf(false, true)) {
            val librespot = ConnectName.of("Galaxy S25", test)
            val soloist = SoloistConnectName.of("Galaxy S25", test)
            assertNotEquals("two devices, two names", librespot, soloist)
            assertEquals("the same phone first", librespot.substringBefore(" ("), soloist.substringBefore(" · "))
        }
    }

    @Test fun blankOrControlCharactersFallBackAndLongNamesKeepTheSuffix() {
        assertEquals("Android (Fluidify)", ConnectName.of("  ", testBuild = false))
        assertEquals("Android (Fluidify)", ConnectName.of(null, testBuild = false))
        assertEquals("Pixel (Fluidify)", ConnectName.of("Pix\u0000el", testBuild = false))
        val long = ConnectName.of("x".repeat(200), testBuild = true)
        assertEquals(ConnectName.MAX_LENGTH, long.length)
        assertTrue(long.endsWith(" (Fluidify prova)"))
    }
    @Test fun aUnicodeCharacterIsNeverCutByEitherSuffix() {
        val suffix = " (Fluidify)"
        val prefix = "x".repeat(ConnectName.MAX_LENGTH - suffix.length - 1)
        assertEquals(prefix + suffix, ConnectName.of(prefix + "👩‍🔬", false))
        val soloistSuffix = " · Soloist (Fluidify prova)"
        val soloistPrefix = "x".repeat(SoloistConnectName.MAX_LENGTH - soloistSuffix.length - 1)
        assertEquals(soloistPrefix + soloistSuffix, SoloistConnectName.of(soloistPrefix + "👩‍🔬", true))
    }
}
