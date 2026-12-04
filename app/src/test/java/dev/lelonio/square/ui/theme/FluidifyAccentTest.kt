package dev.lelonio.square.ui.theme

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.storage.EngineAppearanceLayer
import dev.antigravity.fluidengine.ui.fluid.FluidAccentChoice
import dev.antigravity.fluidengine.ui.fluid.FluidAppearance
import dev.antigravity.fluidengine.ui.theme.FluidDefaultBrand
import dev.antigravity.fluidengine.ui.theme.fluidColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * FY-02 (engine R25, F8.91): the phone and the widget start from the engine's Pampa indigo, the
 * same object the engine knows (its dark side softens the aurora only for that one), and no longer
 * from the R22 «ocean» preset looked up by name (#5856D6 / #7D7AFF).
 */
class FluidifyAccentTest {
    @Test
    fun `the empty player is the common Pampa indigo`() {
        assertSame(FluidDefaultBrand, FluidifyDefaultBrand)
        assertEquals(Color(0xFF504CC7), FluidifyDefaultBrand.light)
        assertEquals(Color(0xFF8A89E2), FluidifyDefaultBrand.dark)
    }

    @Test
    fun `with no Store choice the brand applies`() {
        assertEquals(AccentMode.BRAND, FluidifyDefaultAccentSettings.accentMode)
    }

    @Test
    fun `Store colors at or near the brand select Pampa in both themes`() {
        for (hex in listOf("#504CC7", "#8A89E2", "#514DC8")) {
            val settings = EngineAppearanceLayer(accent = hex)
                .applyTo(FluidifyDefaultAccentSettings)
                .accentSettings()

            val choice = FluidAppearance.accentChoice(settings, dynamicSupported = false)
            assertEquals(hex, FluidAccentChoice.Brand, choice)
            assertEquals("Pampa", FluidifyDefaultBrand.label)
            assertEquals(hex, FluidifyDefaultBrand.light, fluidColorScheme(settings, false, FluidifyDefaultBrand).primary)
            assertEquals(hex, FluidifyDefaultBrand.dark, fluidColorScheme(settings, true, FluidifyDefaultBrand).primary)
        }
    }

    @Test
    fun `the exact iOS indigo still selects its own preset`() {
        val settings = EngineAppearanceLayer(accent = "#5856D6")
            .applyTo(FluidifyDefaultAccentSettings)
            .accentSettings()

        assertEquals(FluidAccentChoice.Preset("ocean"), FluidAppearance.accentChoice(settings, dynamicSupported = false))
        assertEquals(Color(0xFF5856D6), fluidColorScheme(settings, false, FluidifyDefaultBrand).primary)
    }

    @Test
    fun `the playing cover is its own preset`() {
        val cover = artworkAccentPreset(Color(0xFF00AA55))
        assertEquals(Color(0xFF00AA55), cover.light)
        assertEquals(Color(0xFF00AA55), cover.dark)
    }
}
