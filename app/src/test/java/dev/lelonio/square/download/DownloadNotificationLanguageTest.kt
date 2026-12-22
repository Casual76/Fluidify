// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.download

import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.testing.SignedInApp
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** B-11: below Android 13 the downloads' notification is in the language of the app to its last word, and not in two. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = SquareApplication::class, qualifiers = "en-rUS", shadows = [SignedInApp::class])
class DownloadNotificationLanguageTest {
    @Test fun theButtonAndTheChannelAreInTheAppsLanguage() {
        val app = ApplicationProvider.getApplicationContext<SquareApplication>()
        SignedInApp.account = AccountLocalDataFixture()
        val service = Robolectric.buildService(DownloadService::class.java).get()
        fun channel() = app.getSystemService(NotificationManager::class.java).getNotificationChannel("downloads").name.toString()
        fun button(): String {
            ReflectionHelpers.callInstanceMethod<Unit>(service, "createChannel")
            val shown = ReflectionHelpers.callInstanceMethod<Notification>(service, "build",
                ClassParameter.from(DownloadQueue.Status::class.java, DownloadQueue.Status()))
            return shown.actions.single().title.toString()
        }
        assertEquals("Cancel" to "Downloads", button() to channel())
        app.language.set("it")
        assertEquals("Annulla" to "Download", button() to channel())
    }
}
