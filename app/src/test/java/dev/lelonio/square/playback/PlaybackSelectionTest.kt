// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import java.lang.reflect.Proxy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R-2 (21/12): a list chosen on the watch goes to a player that can play it, and the answer is the truth. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, manifest = Config.NONE, sdk = [35])
class PlaybackSelectionTest {
    private class Recorder(private val takes: Boolean = true, private val offered: Boolean = true) {
        val calls = mutableListOf<String>()
        private var current: MediaItem? = null
        val player = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Player::class.java)) { _, method, args ->
            when (method.name) {
                "isCommandAvailable" -> offered
                "getCurrentMediaItem" -> current
                "setMediaItems" -> { calls += "set"; if (takes) current = (args[0] as List<*>)[args[1] as Int] as MediaItem; null }
                "setShuffleModeEnabled", "prepare", "play" -> { calls += method.name; null }
                else -> error("unexpected ${method.name}")
            }
        } as Player
    }

    private val songs = listOf("one", "two").map { MediaItem.Builder().setMediaId("spotify:track:$it").build() }

    @Test fun aWatchSelectionChoosesThePlayerFirst() = runTest {
        val file = Recorder()
        val spotify = Recorder()
        var front = file
        val asked = mutableListOf<String?>()
        assertTrue(playSelection({ asked += it; front = spotify }, { front.player }, songs, 1, shuffle = true))
        assertEquals(listOf<String?>("spotify:track:two"), asked)
        assertEquals(emptyList<String>(), file.calls)
        assertEquals(listOf("set", "setShuffleModeEnabled", "prepare", "play"), spotify.calls)
    }

    @Test fun aListThePlayerDidNotTakeIsNotCalledDone() = runTest {
        assertFalse(playSelection({}, { Recorder(takes = false).player }, songs, 0))
        val deaf = Recorder(offered = false)
        assertFalse(playSelection({}, { deaf.player }, songs, 0))
        assertEquals(emptyList<String>(), deaf.calls)
        assertFalse(playSelection({}, { null }, songs, 0))
        assertFalse(playSelection({}, { Recorder().player }, emptyList(), 0))
    }
}
