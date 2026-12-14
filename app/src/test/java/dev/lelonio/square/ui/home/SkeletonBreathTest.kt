package dev.lelonio.square.ui.home

import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The home page's one shared breath for its placeholders: off the clock, so every block on the
 * page — and the engine's own pulses — are at the same point of it at the same moment.
 */
class SkeletonBreathTest {
    private val half = FluidMotion.PulseMillis.toLong()

    @Test fun lowAtTheStartOfEachCycleAndHighHalfWay() {
        assertEquals(0f, skeletonBreathAt(0L), 1e-4f)
        assertEquals(1f, skeletonBreathAt(half), 1e-4f)
        assertEquals(0f, skeletonBreathAt(half * 2), 1e-4f)
        assertEquals(0f, skeletonBreathAt(half * 2 * 1_000_003), 1e-4f)
    }

    @Test fun risesThenFallsTheSameWay() {
        var previous = -1f
        for (t in 0L..half step 50L) {
            val level = skeletonBreathAt(t)
            assertTrue("rising at $t", level >= previous)
            assertEquals("symmetric at $t", level, skeletonBreathAt(half * 2 - t), 1e-4f)
            previous = level
        }
    }

    @Test fun staysBetweenLowAndHigh() {
        for (t in 0L..(half * 4) step 37L) {
            val level = skeletonBreathAt(1_734_000_000_000L + t)
            assertTrue(level in 0f..1f)
        }
    }
}
