package dev.lelonio.square.playback

import dev.lelonio.square.playback.soloist.SoloistConnectName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** R13 (from Square cec76126 and 6de91320): this phone in Spotify's device list says it is Fluidify. */
class ConnectNameTest {

    @Test fun theGalaxyS25HasTheSameNameAcrossRegions() {
        for (model in listOf("SM-S931B", "SM-S931U", "SM-S931U1", "SM-S931N", "SM-S9310", "SM-S931B/DS")) {
            assertEquals(model, "Galaxy S25 (Fluidify)", ConnectName.of(model, testBuild = false))
        }
    }

    @Test fun galaxyModelsKeepTheirOwnCommercialNames() {
        val models = mapOf(
            "SM-S936B" to "Galaxy S25+",
            "SM-S938U" to "Galaxy S25 Ultra",
            "SM-F966B" to "Galaxy Z Fold7",
            "SM-F766U1" to "Galaxy Z Flip7",
            "SM-A556B" to "Galaxy A55 5G",
            "SM-X710" to "Galaxy Tab S9",
            "SM-X716B" to "Galaxy Tab S9",
            "SM-X810" to "Galaxy Tab S9+",
            "SM-X910" to "Galaxy Tab S9 Ultra",
        )
        for ((model, name) in models) {
            assertEquals(model, "$name (Fluidify)", ConnectName.of(model, testBuild = false))
        }
    }

    @Test fun readableModelsAndUnknownCodesStayAsTheyAre() {
        for (model in listOf("Pixel 9 Pro", "Galaxy S25", "SM-S999B", "SM-S9312", "SM-S931B Extra")) {
            assertEquals("$model (Fluidify)", ConnectName.of(model, testBuild = false))
        }
    }

    @Test fun theTestCopyHasANameOfItsOwn() {
        val real = ConnectName.of("SM-S931B", testBuild = false)
        val test = ConnectName.of("SM-S931B", testBuild = true)
        assertEquals("Galaxy S25 (Fluidify prova)", test)
        assertNotEquals(real, test)
        assertTrue(ConnectName.isTestBuild("dev.pampa.fluidify.e4"))
        assertFalse(ConnectName.isTestBuild("dev.pampa.fluidify"))
    }

    @Test fun librespotAndSoloistReadAsTwoPlayersOfTheSamePhone() {
        for (test in listOf(false, true)) {
            val librespot = ConnectName.of("SM-S931B", test)
            val soloist = SoloistConnectName.of("SM-S931B", test)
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
