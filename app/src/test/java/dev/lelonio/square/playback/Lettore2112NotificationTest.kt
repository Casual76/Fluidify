// SPDX-License-Identifier: GPL-3.0-or-later
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.app.Application
import android.os.Bundle
import android.os.Looper
import android.os.Process
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.R
import dev.lelonio.square.ui.PlainPages
import dev.lelonio.square.ui.downloads.DownloadsPageRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/**
 * The two buttons beside the transport in the shade: Shuffle and Repeat, as in the player (Alessio, 21/12;
 * it was Radio, which is G2-25 and G2-26). Real session, no native engine and no account.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class Lettore2112NotificationTest {
    private lateinit var app: Application
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaLibrarySession
    private lateinit var tree: MediaBrowseTree
    // The names other apps send, written out: changing them would break whoever does.
    private val shuffleCommand = "dev.lelonio.square.SHUFFLE"
    private val repeatCommand = "dev.lelonio.square.REPEAT"
    private val radioCommand = "dev.lelonio.square.RADIO"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Before fun prepare() {
        app = ApplicationProvider.getApplicationContext()
        player = ExoPlayer.Builder(app).build()
        player.setMediaItem(MediaItem.fromUri("file:///music/one.flac").buildUpon().setMediaId("local:one").build())
        tree = MediaBrowseTree(app, scope, object : SessionLikedTracks {
            override suspend fun isLiked(uri: String) = false
            override suspend fun set(uri: String, liked: Boolean) = Unit
        })
        session = MediaLibrarySession.Builder(app, player, tree).build()
    }

    @After fun release() {
        session.release()
        player.release()
        scope.cancel()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private val shade = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
        "dev.pampa.fluidify", Process.myPid(), Process.myUid(), 1, 1, true, Bundle.EMPTY, true)

    private fun press(action: String) = assertEquals(SessionResult.RESULT_SUCCESS,
        tree.onCustomCommand(session, shade, SessionCommand(action, Bundle.EMPTY), Bundle.EMPTY)
            .get(3, TimeUnit.SECONDS).resultCode)

    private fun actions(buttons: List<CommandButton>) = buttons.map { it.sessionCommand?.customAction }
    private fun repeat(state: Int) = "${app.getString(R.string.repeat)}: ${app.getString(state)}"

    @Test fun theShadeHasThePlayersOwnPairAndKeepsIt() {
        val pair = listOf(shuffleCommand, repeatCommand)
        assertEquals(pair, actions(tree.onConnect(session, shade).mediaButtonPreferences.orEmpty()))
        press(shuffleCommand)
        assertEquals("after Shuffle", pair, actions(session.mediaButtonPreferences))
        assertEquals(CommandButton.ICON_SHUFFLE_ON, session.mediaButtonPreferences[0].icon)
        assertEquals("Repeat is where it was", CommandButton.ICON_REPEAT_OFF, session.mediaButtonPreferences[1].icon)
        press(repeatCommand)
        assertEquals("after Repeat", pair, actions(session.mediaButtonPreferences))
        assertEquals("Shuffle is where it was", CommandButton.ICON_SHUFFLE_ON, session.mediaButtonPreferences[0].icon)
    }

    @Test fun repeatShowsWhichOfTheThreeItIs() {
        val states = listOf(
            Triple(Player.REPEAT_MODE_ALL, CommandButton.ICON_REPEAT_ALL, R.string.repeat_state_all),
            Triple(Player.REPEAT_MODE_ONE, CommandButton.ICON_REPEAT_ONE, R.string.repeat_state_one),
            Triple(Player.REPEAT_MODE_OFF, CommandButton.ICON_REPEAT_OFF, R.string.repeat_state_off),
        )
        for ((mode, icon, word) in states) {
            press(repeatCommand)
            assertEquals(mode, player.repeatMode)
            val button = session.mediaButtonPreferences[1]
            assertEquals(icon, button.icon)
            assertEquals(repeat(word), button.displayName.toString())
        }
    }

    /** The radio left the shade, not the session: whoever still asks for it is answered. */
    @Test fun theRadioIsStillACommand() {
        assertTrue(tree.onConnect(session, shade).availableSessionCommands
            .contains(SessionCommand(radioCommand, Bundle.EMPTY)))
    }

    /** G2-31: Previous on the first song starts it over, on the card as in the app. */
    @Test fun previousOnTheFirstSongStartsItOver() {
        player.seekTo(42_000L)
        shadowOf(Looper.getMainLooper()).idle()
        val args = Bundle().apply {
            putLong(I06_WIDGET_ACCOUNT_EPOCH, PlaybackService.mediaAccountEpoch)
            putString(I06_WIDGET_ACTION, "previous")
        }
        val answer = tree.onCustomCommand(session, shade, SessionCommand(I06_WIDGET_TRANSPORT, Bundle.EMPTY), args)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(SessionResult.RESULT_SUCCESS, answer.get(3, TimeUnit.SECONDS).resultCode)
        assertEquals(0L, player.currentPosition)
    }

    /** G2-27: a press on the downloads' notification asks the app for the downloads. */
    @Test fun theDownloadsNotificationLeadsToTheDownloads() {
        val intent = shadowOf(DownloadsPageRequest.intent(app)).savedIntent
        assertEquals(DownloadsPageRequest.ACTION, intent.action)
        assertEquals("dev.lelonio.square.ui.MainActivity", intent.component?.className)
        assertFalse("not a plain page: the library has to be told which of its own", intent.action in PlainPages)
        DownloadsPageRequest.request()
        assertTrue(DownloadsPageRequest.pending.value)
        DownloadsPageRequest.consume()
        assertFalse(DownloadsPageRequest.pending.value)
    }
}
