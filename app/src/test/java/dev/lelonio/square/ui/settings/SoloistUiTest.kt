// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.settings

import dev.lelonio.square.R
import dev.lelonio.square.playback.soloist.NotificationAsker
import dev.lelonio.square.playback.soloist.QualityChoice
import dev.lelonio.square.playback.soloist.SoloistQuality
import dev.lelonio.square.playback.soloist.SoloistUiOptions
import dev.lelonio.square.ui.player.SoloistPlayerEffects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** S6, the app's side: the player's effects with Soloist, the quality choices, Alessio's open points. */
class SoloistUiTest {

    @Test
    fun `with Soloist in front the effect controls are hidden`() {
        assertFalse(SoloistPlayerEffects.karaoke(soloistFront = true))
        assertFalse(SoloistPlayerEffects.crossfade(soloistFront = true))
        assertTrue(SoloistPlayerEffects.karaoke(soloistFront = false))
        assertTrue(SoloistPlayerEffects.crossfade(soloistFront = false))
    }

    @Test
    fun `each network offers Spotify's five choices, automatic first`() {
        assertEquals(5, SoloistQualityChoices.size)
        assertEquals(QualityChoice.Automatic, SoloistQualityChoices.first())
        assertEquals(QualityChoice.Fixed(SoloistQuality.LOSSLESS), SoloistQualityChoices.last())
        assertEquals(R.string.soloist_quality_very_high, qualityLabel(QualityChoice.Fixed(SoloistQuality.VERY_HIGH)))
        assertEquals(R.string.quality_auto, qualityLabel(QualityChoice.Automatic))
    }

    @Test
    fun `the pure lossless switch is ready but not shown until Alessio decides`() {
        assertFalse(SoloistUiOptions.SHOW_PURE_LOSSLESS)
    }

    @Test
    fun `the renewal notification opens the Soloist page through the app's own action`() {
        assertEquals("dev.pampa.fluidify.SOLOIST_PAGE", NotificationAsker.ACTION_OPEN_PAGE)
    }
}
