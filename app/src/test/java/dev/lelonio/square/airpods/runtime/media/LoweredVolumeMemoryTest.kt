// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.media

import android.app.Application
import android.net.Uri
import android.os.Looper
import android.provider.Settings
import dev.lelonio.square.airpods.runtime.automation.AirPodsAutomationCoordinator
import dev.lelonio.square.airpods.runtime.automation.LoweredVolume
import dev.lelonio.square.airpods.runtime.automation.MediaVolume
import dev.lelonio.square.airpods.runtime.storage.PairAddress
import java.io.Closeable
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
class LoweredVolumeMemoryTest {
    private val pair = PairAddress("02:00:00:00:00:08")
    private val other = PairAddress("02:00:00:00:00:09")
    private var now = 1_000L
    /** What the phone reads; null while its music goes elsewhere. */
    private var level: MediaVolume? = MediaVolume(4, 15)
    private var tell: ((Uri?) -> Unit)? = null
    private val memory = LoweredVolumeMemory({ now }, { if (it == pair) level else null }, { changed ->
        tell = changed; Closeable { tell = null }
    })
    private fun changed(key: String) { tell?.invoke(Settings.System.getUriFor(key)) }
    private val headphones = "volume_music_bt_a2dp"

    @Test fun itBelongsToOnePairAndWatchesOnlyWhileThereIsSomethingToRemember() {
        assertNull(tell)
        memory.remember(pair, LoweredVolume(10, 4, 15))
        now += 60_000
        assertEquals(LoweredVolume(10, 4, 15, ageMillis = 60_000), memory.recall(pair))
        assertNull(memory.recall(other))
        assertNotNull(tell)
        memory.remember(pair, null)
        assertNull(memory.recall(pair)); assertNull(tell)
    }
    @Test fun itLastsAQuarterOfAnHour() {
        memory.remember(pair, LoweredVolume(10, 4, 15))
        now += AirPodsAutomationCoordinator.LOWERED_LIFETIME_MILLIS - 1
        assertNotNull(memory.recall(pair))
        now++
        assertNull(memory.recall(pair)); assertNull(tell)
    }
    @Test fun aLevelMovedAndPutBackIsNoLongerOurs() {
        memory.remember(pair, LoweredVolume(10, 4, 15))
        changed(headphones); changed(Settings.System.SCREEN_BRIGHTNESS)
        assertNotNull("our own write is told later, at our level", memory.recall(pair))
        level = MediaVolume(5, 15); changed(headphones)
        level = MediaVolume(4, 15); changed(headphones)
        assertNull(memory.recall(pair))
    }
    @Test fun whileTheMusicGoesElsewhereOnlyAChangeOfTheirOwnLevelCounts() {
        memory.remember(pair, LoweredVolume(10, 4, 15))
        level = null
        changed("volume_music_speaker")
        assertNotNull(memory.recall(pair))
        changed(headphones)
        assertNull("it cannot be read: in doubt it is theirs", memory.recall(pair))
        memory.remember(pair, LoweredVolume(10, 4, 15))
        tell!!.invoke(null)
        assertNull(memory.recall(pair))
    }
    @Test fun thePhonesOwnSettingsAreWatchedAndReleased() {
        val app: Application = RuntimeEnvironment.getApplication()
        fun observers() = shadowOf(app.contentResolver).getContentObservers(Settings.System.CONTENT_URI).toList()
        val real = LoweredVolumeMemory.of(app)
        assertSame(real, LoweredVolumeMemory.of(app))
        assertTrue(observers().isEmpty())
        real.remember(pair, LoweredVolume(10, 4, 15))
        assertEquals(LoweredVolume(10, 4, 15), real.recall(pair)?.copy(ageMillis = 0))
        observers().single().dispatchChange(false, Settings.System.getUriFor(headphones))
        shadowOf(Looper.getMainLooper()).idle()
        assertNull("no headphones here, so in doubt", real.recall(pair))
        assertTrue(observers().isEmpty())
    }
}
