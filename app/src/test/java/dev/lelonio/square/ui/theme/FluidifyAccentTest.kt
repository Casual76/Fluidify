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
 * F8.91d (engine R28): the phone and widget share the engine's Iris brand. Old Store colours and
 * saved Indigo names must resolve to that same brand so an upgrade keeps the selection active.
 */
class FluidifyAccentTest {
    @Test
    fun `the empty player starts from Iris`() {
        assertSame(FluidDefaultBrand, FluidifyDefaultBrand)
        assertEquals("Iris", FluidifyDefaultBrand.label)
        assertEquals(Color(0xFF504CC7), FluidifyDefaultBrand.light)
        assertEquals(Color(0xFF8A89E2), FluidifyDefaultBrand.dark)
    }

    @Test
    fun `with no Store choice the brand applies`() {
        assertEquals(AccentMode.BRAND, FluidifyDefaultAccentSettings.accentMode)
    }

    @Test
    fun `Store colors at or near the brand select Iris in both themes`() {
        listOf("#504CC7", "#8A89E2", "#514DC8").forEach(::assertIrisSelection)
    }

    @Test
    fun `legacy Indigo values select the same Iris brand`() {
        listOf("#5856D6", "#7D7AFF", "ocean", "indigo", "indaco", "iris").forEach(::assertIrisSelection)
    }

    private fun assertIrisSelection(value: String) {
        val settings = EngineAppearanceLayer(accent = value)
            .applyTo(FluidifyDefaultAccentSettings)
            .accentSettings()

        val choice = FluidAppearance.accentChoice(settings, dynamicSupported = false)
        assertEquals(value, FluidAccentChoice.Brand, choice)
        assertEquals(value, FluidifyDefaultBrand.light, fluidColorScheme(settings, false, FluidifyDefaultBrand).primary)
        assertEquals(value, FluidifyDefaultBrand.dark, fluidColorScheme(settings, true, FluidifyDefaultBrand).primary)
    }

    @Test
    fun `the playing cover is its own preset`() {
        val seed = Color(0xFF00AA55)
        val cover = artworkAccentPreset(seed)
        assertEquals(seed, fluidColorScheme(FluidifyDefaultAccentSettings, false, cover).primary)
        assertEquals(seed, fluidColorScheme(FluidifyDefaultAccentSettings, true, cover).primary)
    }
}
