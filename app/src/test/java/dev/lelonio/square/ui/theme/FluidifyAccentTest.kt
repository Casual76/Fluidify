package dev.lelonio.square.ui.theme

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.ui.theme.FluidDefaultBrand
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
    fun `the playing cover is its own preset`() {
        val cover = artworkAccentPreset(Color(0xFF00AA55))
        assertEquals(Color(0xFF00AA55), cover.light)
        assertEquals(Color(0xFF00AA55), cover.dark)
    }
}
