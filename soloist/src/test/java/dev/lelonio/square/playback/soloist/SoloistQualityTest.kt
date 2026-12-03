// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import dev.lelonio.square.playback.soloist.QualityChoice.Automatic
import dev.lelonio.square.playback.soloist.QualityChoice.Fixed
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Test

class SoloistQualityTest {

    private val wifi = QualityNetwork(metered = false)
    private val mobile = QualityNetwork(metered = true)

    @Test
    fun `automatic is lossless on Wi-Fi and very high on mobile data`() {
        val auto = QualitySettings()
        assertEquals(SoloistQuality.LOSSLESS, SoloistQualityPolicy.effective(auto, wifi))
        assertEquals(SoloistQuality.VERY_HIGH, SoloistQualityPolicy.effective(auto, mobile))
    }

    @Test
    fun `automatic is normal when roaming or with the data saver on mobile data`() {
        val auto = QualitySettings()
        assertEquals(SoloistQuality.NORMAL, SoloistQualityPolicy.effective(auto, mobile.copy(roaming = true)))
        assertEquals(SoloistQuality.NORMAL, SoloistQualityPolicy.effective(auto, mobile.copy(dataSaver = true)))
        // The data saver limits only metered networks.
        assertEquals(SoloistQuality.LOSSLESS, SoloistQualityPolicy.effective(auto, wifi.copy(dataSaver = true)))
    }

    @Test
    fun `a fixed choice is kept, lossless on mobile data included`() {
        val settings = QualitySettings(wifi = Fixed(SoloistQuality.HIGH), mobile = Fixed(SoloistQuality.LOSSLESS))
        assertEquals(SoloistQuality.HIGH, SoloistQualityPolicy.effective(settings, wifi))
        assertEquals(SoloistQuality.LOSSLESS, SoloistQualityPolicy.effective(settings, mobile))
        assertEquals(SoloistQuality.LOSSLESS, SoloistQualityPolicy.effective(settings, mobile.copy(dataSaver = true)))
        // Roaming on Wi-Fi is not a thing; roaming counts as mobile data.
        assertEquals(SoloistQuality.LOSSLESS, SoloistQualityPolicy.effective(settings, wifi.copy(roaming = true)))
        assertEquals(SoloistQuality.NORMAL, SoloistQualityPolicy.effective(QualitySettings(mobile = Automatic), wifi.copy(roaming = true)))
    }

    @Test
    fun `levels round trip`() {
        SoloistQuality.entries.forEach { assertEquals(it, SoloistQuality.ofLevel(it.level)) }
        assertEquals(null, SoloistQuality.ofLevel(1))
    }

    @Test
    fun `prefs keep Soloist's other keys and set Fluidify's four`() {
        val before = "app.player.autoplay=true\naudio.play_bitrate_enumeration=4\n\naudio.normalize_v2=true\nui.x=1\n"
        val after = SoloistPrefs.rewrite(before, SoloistQuality.LOSSLESS, normalize = false)
        assertEquals(
            "app.player.autoplay=true\nui.x=1\n" +
                "audio.play_bitrate_enumeration=5\naudio.play_bitrate_non_metered_enumeration=5\n" +
                "audio.play_bitrate_non_metered_migrated=true\naudio.normalize_v2=false\n",
            after,
        )
        assertEquals(5, SoloistPrefs.readLevel(after))
        assertEquals(after, SoloistPrefs.rewrite(after, SoloistQuality.LOSSLESS, normalize = false))
    }

    @Test
    fun `every account's prefs are written, none before the first login`() {
        val home = Files.createTempDirectory("soloist").toFile()
        assertEquals(0, SoloistPrefs.write(home, SoloistQuality.HIGH, normalize = true))
        val users = File(home, "data/settings/Users").apply { mkdirs() }
        File(users, "alice").mkdirs()
        File(users, "alice/prefs").writeText("a=1\n")
        File(users, "bob").mkdirs()
        assertEquals(1, SoloistPrefs.write(home, SoloistQuality.HIGH, normalize = true))
        assertEquals(3, SoloistPrefs.readLevel(File(users, "alice/prefs").readText()))
        home.deleteRecursively()
    }
}
