// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** R-18 (21/12): a file that is gone stopped the whole list. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, manifest = Config.NONE, sdk = [35])
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class SkipBrokenFilesTest {
    private val player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
    private var skipped = 0
    private val skip = SkipBrokenFiles(player) { skipped++ }
    private val gone = PlaybackException("gone", null, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)

    private fun files(count: Int, at: Int) = player.setMediaItems((0 until count).map {
        MediaItem.Builder().setMediaId("local:track:$it").setUri("local:track:$it").build()
    }, at, 0L)

    @After fun release() = player.release()

    @Test fun theNextFilePlaysInItsPlace() {
        files(3, 0)
        player.play()
        skip.onPlayerError(gone)
        assertEquals(1, player.currentMediaItemIndex)
        assertTrue(player.playWhenReady)
        assertEquals(1, skipped)
    }

    @Test fun onRepeatOneItIsStillTheNext() {
        files(3, 0)
        player.repeatMode = Player.REPEAT_MODE_ONE
        player.play()
        skip.onPlayerError(gone)
        assertEquals(1, player.currentMediaItemIndex)
    }

    @Test fun theLastOneStopsThere() {
        files(3, 2)
        player.play()
        skip.onPlayerError(gone)
        assertEquals(2, player.currentMediaItemIndex)
        assertFalse(player.playWhenReady)
    }

    @Test fun aWholeListOfBrokenFilesIsNotWalkedForEver() {
        files(3, 0)
        player.repeatMode = Player.REPEAT_MODE_ALL
        player.play()
        repeat(100) { skip.onPlayerError(gone) }
        assertFalse(player.playWhenReady)
        assertEquals("said once, not at each file", 1, skipped)
        assertEquals((SkipBrokenFiles.LIMIT - 1) % 3, player.currentMediaItemIndex)
    }

    @Test fun aPausedPlayerIsLeftAlone() {
        files(3, 0)
        skip.onPlayerError(gone)
        assertEquals(0, player.currentMediaItemIndex)
        assertEquals(0, skipped)
    }
}
