// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.State
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.playback.ACTION_OPEN_PLAYER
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
}
