// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.download

import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.wear.WatchUpdateCoordinator
import dev.lelonio.square.wear.WatchUpdateNotifications
import dev.lelonio.square.R
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    /** And so is what is said of the watch's update: the bridge and the worker both ask for it with the plain application. */
    @Test fun whatIsSaidOfTheWatchIsToo() {
        val app = ApplicationProvider.getApplicationContext<SquareApplication>()
        SignedInApp.account = AccountLocalDataFixture()
        app.language.set("it")
        val words = app.language.wrap(app)
        val waiting = WatchUpdateNotifications.notification(app, WatchUpdateCoordinator.State.Offered("9.0.0"))
        assertEquals(words.getString(R.string.watch_update_offered, "9.0.0"),
            waiting.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        val failed = WatchUpdateNotifications.notification(app, WatchUpdateCoordinator.State.Failed("install"))
        assertEquals(words.getString(R.string.retry), failed.actions.single().title.toString())
        assertFalse("they were other words", app.getString(R.string.retry) == words.getString(R.string.retry))
    }

    /** N-7: and so are the two buttons of the music's own, while the service goes on. */
    @Test fun theButtonsOfTheMusicAreToo() {
        val app = ApplicationProvider.getApplicationContext<SquareApplication>()
        SignedInApp.account = AccountLocalDataFixture()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob())
        val player = androidx.media3.exoplayer.ExoPlayer.Builder(app).build()
        val tree = dev.lelonio.square.playback.MediaBrowseTree(app, scope)
        fun names() = tree.layoutFor(player).map { it.displayName.toString() }
        val english = names()
        app.language.set("it")
        val words = app.language.wrap(app)
        assertEquals(listOf(words.getString(R.string.shuffle),
            words.getString(R.string.repeat) + ": " + words.getString(R.string.repeat_state_off)), names())
        assertEquals("they were other words", emptySet<String>(), english.toSet() intersect names().toSet())
        player.release()
        scope.cancel()
    }

    /** N-8: from Android 13 on, the words change when the system says so, a moment after the choice; or without one. */
    @Config(sdk = [35])
    @Test fun whatIsDrawnOutsideTheAppWaitsForTheWords() {
        val app = ApplicationProvider.getApplicationContext<SquareApplication>()
        SignedInApp.account = AccountLocalDataFixture()
        val heard = mutableListOf<String>()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        scope.launch { app.language.spoken.collect { heard += it } }
        assertEquals(listOf("en-US"), heard)
        app.language.set("it")
        assertEquals("chosen, and not there yet", listOf("en-US"), heard)
        app.onConfigurationChanged(android.content.res.Configuration(app.resources.configuration).apply {
            setLocales(android.os.LocaleList.forLanguageTags("it")) })
        assertEquals(listOf("en-US", "it"), heard)
        scope.cancel()
        // And the next time the app starts, in yet another one, it knows that what it drew is old.
        assertFalse(app.language.changedWhileClosed)
        assertTrue(dev.lelonio.square.data.LanguageStore(app).changedWhileClosed)
    }
}
