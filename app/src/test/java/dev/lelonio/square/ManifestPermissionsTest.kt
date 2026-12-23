// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The merged manifest, for what the system refuses without a word when it is not there. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class ManifestPermissionsTest {
    /**
     * CB-1: it went with the reverb it had been written for, and `SoloistOutput` lost the bit-perfect output on a
     * USB DAC with it: `setPreferredMixerAttributes` throws, and the music goes through the mixer.
     */
    @Test fun theDacPathHasThePermissionItAsksFor() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        assertTrue(Manifest.permission.MODIFY_AUDIO_SETTINGS in info.requestedPermissions.orEmpty())
    }
}
