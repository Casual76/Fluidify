// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.State
import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.playback.ACTION_OPEN_PLAYER
import dev.lelonio.square.playback.SpokenRequest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/**
 * What the app was opened with is answered once. Android hands the same intent back to an activity made again, for the
 * letters, the language, the dark or a process that had gone, and to a task taken back from the recents.
 *
 * And it is answered: what was still waiting, for the engine or for the player, is taken up by the activity made again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = SquareApplication::class, shadows = [SquareAppPlayerTest.NoStartup::class])
class OldRequestsTest {
    private val album = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:album:6dVIqQ8qmQ5GBnJ9shOYGE"))
    private val notification = Intent(ACTION_OPEN_PLAYER)

    private fun opened(intent: Intent, saved: Bundle? = null): ActivityController<MainActivity> =
        Robolectric.buildActivity(MainActivity::class.java, intent).create(saved)

    private fun ActivityController<MainActivity>.link(): LinkRequest? =
        ReflectionHelpers.getField<State<LinkRequest?>>(get(), "link\$delegate").value

    private fun ActivityController<MainActivity>.playerAsked(): Int =
        ReflectionHelpers.getField<State<Int>>(get(), "openPlayer\$delegate").value

    @Test fun aLinkAndTheNotificationAreAnsweredTheFirstTime() {
        assertEquals("spotify:album:6dVIqQ8qmQ5GBnJ9shOYGE", opened(album).link()?.uri)
        assertEquals(1, opened(notification).playerAsked())
    }

    @Test fun anActivityMadeAgainDoesNotAnswerThemAgain() {
        assertNull("the album is back over the page that was open", opened(album, Bundle()).link())
        assertEquals("the player is back", 0, opened(notification, Bundle()).playerAsked())
        assertEquals("the music starts by itself", 0, opened(Intent(ACTION_SHORTCUT_RESUME), Bundle()).playerAsked())
    }

    @Test fun norDoesATaskTakenBackFromTheRecents() {
        val again = Intent(album).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertNull(opened(again).link())
    }

    /** The same link tapped a second time is a second request. */
    @Test fun aNewIntentIsAnsweredWhateverTheActivityWasMadeFrom() {
        val activity = opened(album, Bundle())
        activity.newIntent(Intent(album))
        assertEquals(LinkRequest("spotify:album:6dVIqQ8qmQ5GBnJ9shOYGE", 1), activity.link())
        activity.newIntent(Intent(album))
        assertEquals(2, activity.link()?.n)
    }

    private fun ActivityController<MainActivity>.saved() = Bundle().also { saveInstanceState(it) }

    @Test fun aLinkStillWaitingIsOpenedByTheActivityMadeAgain() {
        val first = opened(album)
        val second = opened(album, first.saved())
        assertEquals("the link is lost", "spotify:album:6dVIqQ8qmQ5GBnJ9shOYGE", second.link()?.uri)

        ReflectionHelpers.callInstanceMethod<Unit>(second.get(), "linkOpened",
            ReflectionHelpers.ClassParameter.from(LinkRequest::class.java, second.link()))
        assertNull("the link is back, and it had been opened", opened(album, second.saved()).link())
        // The same one asked for again is another request, and does not look like the one that is done.
        second.newIntent(Intent(album))
        assertEquals(2, second.link()?.n)
    }

    @Test fun soIsThePlayerTheNotificationAskedFor() {
        val first = opened(notification)
        val second = opened(notification, first.saved())
        assertEquals("the player is not opened any more", 1, second.playerAsked())

        ReflectionHelpers.callInstanceMethod<Unit>(second.get(), "playerOpened")
        assertEquals("the player is back, and it had been opened", 0, opened(notification, second.saved()).playerAsked())
    }

    /** «Resume», with the player not connected yet: none of these activities is ever started. */
    private fun resumed(saved: Bundle? = null) = opened(Intent(ACTION_SHORTCUT_RESUME), saved)

    private fun ActivityController<MainActivity>.playAsked(): String? =
        ReflectionHelpers.getField<Intent?>(get(), "playWaiting")?.action

    private fun signedIn() {
        val account = AccountLocalDataFixture()
        runBlocking { account.connect() }
        ReflectionHelpers.setField(ApplicationProvider.getApplicationContext<SquareApplication>(),
            "accountLocalData\$delegate", lazyOf(account.accounts))
    }

    @Test fun resumeStillWaitingForThePlayerIsTakenUpByTheActivityMadeAgain() {
        signedIn()
        val first = resumed()
        assertEquals(ACTION_SHORTCUT_RESUME, first.playAsked())
        // As Android does it: marked as being made again, then stopped, then saved.
        ReflectionHelpers.setField(Activity::class.java, first.get(), "mChangingConfigurations", true)
        first.stop()
        assertEquals("the music does not start any more", ACTION_SHORTCUT_RESUME, resumed(first.saved()).playAsked())
    }

    /** Words said to an assistant are taken up again as well, unless a pause has come since: it was forgotten with the activity. */
    @Test fun wordsAreTakenUpAgainOnlyWhileTheyStand() {
        signedIn()
        val words = Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
        for (paused in listOf(false, true)) {
            val first = opened(Intent(words).putExtra(android.app.SearchManager.QUERY, "Marea"))
            assertEquals(words.action, first.playAsked())
            if (paused) SpokenRequest.decided()
            ReflectionHelpers.setField(Activity::class.java, first.get(), "mChangingConfigurations", true)
            first.stop()
            assertEquals("paused: $paused", words.action.takeUnless { paused }, opened(Intent(Intent.ACTION_MAIN), first.saved()).playAsked())
        }
    }

    /** The app left before the player was there: music does not start by itself when somebody comes back to it. */
    @Test fun butNotOnceTheAppWasLeft() {
        signedIn()
        val first = resumed()
        first.stop()
        assertNull("the music starts by itself", resumed(first.saved()).playAsked())
    }
}
