package dev.pampa.fluidify.wear.ui.theme

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.theme.FluidDefaultBrand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** FY-02 (engine R25, F8.91): an empty player on the watch is always the common Pampa indigo. */
class FluidifyWearBrandTest {
    @Test
    fun `the watch starts from the common Pampa indigo`() {
        assertSame(FluidDefaultBrand, FluidifyWearBrand)
        assertEquals(Color(0xFF504CC7), FluidifyWearBrand.light)
        assertEquals(Color(0xFF8A89E2), FluidifyWearBrand.dark)
    }
}
