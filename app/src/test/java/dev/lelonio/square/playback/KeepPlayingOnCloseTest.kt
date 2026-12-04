package dev.lelonio.square.playback

import android.app.Application
import androidx.media3.common.Player
import dev.lelonio.square.data.PreferencesStore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** R10 (from Square 951f8bf1): the music can survive the app being swiped away, if asked. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = KeepPlayingOnCloseTest.Host::class)
class KeepPlayingOnCloseTest {
    class Host : Application()

    @Test fun theSettingIsOffByDefaultAndRemembered() {
        val context = RuntimeEnvironment.getApplication()
        assertFalse(PreferencesStore(context).keepPlayingOnClose.value)
        PreferencesStore(context).setKeepPlayingOnClose(true)
        assertTrue("a new store reads the choice back", PreferencesStore(context).keepPlayingOnClose.value)
        PreferencesStore(context).setKeepPlayingOnClose(false)
        assertFalse(PreferencesStore(context).keepPlayingOnClose.value)
    }

    @Test fun offTheSwipeStopsTheMusicAsBefore() {
        assertFalse(KeepPlayingOnClose.keepsService(false, true, Player.STATE_READY))
        assertFalse(KeepPlayingOnClose.keepsService(false, true, Player.STATE_BUFFERING))
    }

    @Test fun onMusicThatPlaysGoesOn() {
        assertTrue(KeepPlayingOnClose.keepsService(true, true, Player.STATE_READY))
        // A skip made just before the swipe: the chosen song is on its way.
        assertTrue(KeepPlayingOnClose.keepsService(true, true, Player.STATE_BUFFERING))
    }

    @Test fun onPausedOrEmptyStillStops() {
        assertFalse(KeepPlayingOnClose.keepsService(true, false, Player.STATE_READY))
        assertFalse(KeepPlayingOnClose.keepsService(true, true, Player.STATE_IDLE))
        assertFalse(KeepPlayingOnClose.keepsService(true, true, Player.STATE_ENDED))
    }
}
