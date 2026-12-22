// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.download

import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.ui.SquareAppPlayerTest
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/** CA-14: below Android 13 the language chosen in the app reached the screens only, not the notifications. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30], application = SquareApplication::class, shadows = [SquareAppPlayerTest.NoStartup::class])
class DownloadWordsTest {
    private val before = Locale.getDefault()
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()

    @After fun asItWas() = Locale.setDefault(before)

    @Test fun belowAndroid13TheNotificationReadsTheLanguageOfTheApp() {
        val channel = {
            Robolectric.buildService(DownloadService::class.java).create().destroy()
            app.getSystemService(NotificationManager::class.java).notificationChannels
                .single { it.id == "downloads" }.name.toString()
        }
        for (tag in listOf("de", "it", "fr")) {
            app.language.set(tag)
            val there = app.createConfigurationContext(android.content.res.Configuration(app.resources.configuration)
                .apply { setLocale(Locale.forLanguageTag(tag)) })
            for (id in listOf(R.string.downloading, R.string.download_waiting_wifi, R.string.cancel)) {
                assertEquals(tag, there.getString(id), app.words.getString(id))
            }
            assertEquals("the channel follows, even when it was already there", there.getString(R.string.downloads), channel())
        }
    }
}
