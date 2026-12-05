package dev.pampa.fluidify.wear.ui.theme

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.theme.FluidDefaultBrand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** F8.91d (engine R28): the empty watch player shares the engine's Iris brand. */
class FluidifyWearBrandTest {
    @Test
    fun `the watch starts from Iris`() {
        assertSame(FluidDefaultBrand, FluidifyWearBrand)
        assertEquals("Iris", FluidifyWearBrand.label)
        assertEquals(Color(0xFF504CC7), FluidifyWearBrand.light)
        assertEquals(Color(0xFF8A89E2), FluidifyWearBrand.dark)
    }
}
