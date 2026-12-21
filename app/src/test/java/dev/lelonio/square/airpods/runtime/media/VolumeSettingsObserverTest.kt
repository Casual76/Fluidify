// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.media

import android.Manifest
import android.app.Application
import android.net.Uri
import android.os.Looper
import android.provider.Settings
import dev.lelonio.square.airpods.runtime.storage.PairAddress
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Settings.System carries brightness, ringtones and more: only the volume concerns this observer. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
class VolumeSettingsObserverTest {
    private fun changesFor(uri: Uri?): Int {
        val app: Application = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        val environment = AndroidMediaEnvironment(app)
        environment.pair = PairAddress("02:00:00:00:00:08")
        var changes = 0
        val observation = environment.observe { changes++ }
        try {
            shadowOf(Looper.getMainLooper()).idle()
            changes = 0
            shadowOf(app.contentResolver).getContentObservers(Settings.System.CONTENT_URI).toList()
                .forEach { it.dispatchChange(false, uri) }
            shadowOf(Looper.getMainLooper()).idle()
            return changes
        } finally { observation.close() }
    }
    @Test fun brightnessRotationAndRingtoneAreNotRead() {
        for (key in listOf(Settings.System.SCREEN_BRIGHTNESS, Settings.System.ACCELEROMETER_ROTATION, Settings.System.RINGTONE))
            assertEquals(key, 0, changesFor(Settings.System.getUriFor(key)))
    }
    @Test fun everyVolumeNameAnUnknownAddressAndTheWholeTableAreRead() {
        for (key in listOf("volume_music", "volume_music_bt_a2dp", "volume_music_headset", "sec_Volume_Music_x"))
            assertEquals(key, 1, changesFor(Settings.System.getUriFor(key)))
        assertEquals(1, changesFor(null))
        assertEquals(1, changesFor(Settings.System.CONTENT_URI))
    }
}
