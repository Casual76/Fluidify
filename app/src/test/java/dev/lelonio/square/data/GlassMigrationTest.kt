package dev.lelonio.square.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** VETRO: the app's old bar frost to the engine's shared glass slider, once (see GlassMigration). */
class GlassMigrationTest {
    private fun carried(frost: Float?, profile: String? = null) =
        GlassMigration.carriedPreference(GlassMigration.Legacy(frost, profile))

    @Test fun neverMovedFollowsTheStore() {
        assertNull(carried(null))
        assertNull(carried(null, "quality"))
    }

    @Test fun movedClearerIsKeptAsThisAppsOwnInProportion() {
        assertEquals(0f, carried(0f)!!, 1e-6f)
        assertEquals(0.25f, carried(1f)!!, 1e-6f)
        assertEquals(0.375f, carried(1.5f)!!, 1e-6f)
    }

    @Test fun movedFrostierHasNothingFrostierToGoToAndFollowsTheStore() {
        assertNull(carried(2f))
        assertNull(carried(4f, "quality"))
        assertNull(carried(8f))
    }

    @Test fun aBrokenValueIsNotCarried() {
        assertNull(carried(Float.NaN))
        assertEquals(0f, carried(-3f)!!, 1e-6f)
    }
}
