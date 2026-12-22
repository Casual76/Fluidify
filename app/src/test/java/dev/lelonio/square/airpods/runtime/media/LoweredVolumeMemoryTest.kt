// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.media

import android.app.Application
import dev.lelonio.square.airpods.runtime.automation.LoweredVolume
import dev.lelonio.square.airpods.runtime.storage.PairAddress
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
class LoweredVolumeMemoryTest {
    private var now = 1_000_000_000_000L
    private val pair = PairAddress("02:00:00:00:00:08")
    private val other = PairAddress("02:00:00:00:00:09")
    private fun memory() = LoweredVolumeMemory(RuntimeEnvironment.getApplication()) { now }

    @Test fun itBelongsToOnePairAndSurvivesItsObject() {
        memory().remember(pair, LoweredVolume(10, 4, 15))
        assertEquals(LoweredVolume(10, 4, 15), memory().recall(pair))
        assertNull(memory().recall(other))
        memory().remember(pair, null)
        assertNull(memory().recall(pair))
    }
    @Test fun itLastsADayFromTheLastWriteAndNeverFromTheFuture() {
        for ((elapsed, kept) in listOf(LoweredVolumeMemory.LIFETIME_MS - 1 to true, LoweredVolumeMemory.LIFETIME_MS to false, -1L to false)) {
            now = 1_000_000_000_000L
            memory().remember(pair, LoweredVolume(10, 4, 15))
            now += elapsed
            assertEquals("after $elapsed", kept, memory().recall(pair) != null)
            now = 1_000_000_000_000L
            assertEquals("an expired one is gone for good", kept, memory().recall(pair) != null)
        }
    }
    @Test fun damagedNumbersAreDiscarded() {
        for (bad in listOf(LoweredVolume(4, 4, 15), LoweredVolume(4, 10, 15), LoweredVolume(20, 4, 15))) {
            memory().remember(pair, bad)
            assertNull("$bad", memory().recall(pair))
        }
    }
}
