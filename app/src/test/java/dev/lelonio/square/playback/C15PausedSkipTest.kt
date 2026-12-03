@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.app.Application
import android.os.Looper
import androidx.media3.common.Player
import dev.lelonio.square.data.SpotifyNetworkPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/**
 * C15 (from Square 24c12e9a): skipping while paused loads nothing, so it spends
 * no audio keys. The engine is told once, when play is pressed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = C15PausedSkipTest.Host::class)
@LooperMode(LooperMode.Mode.PAUSED)
class C15PausedSkipTest {
    class Host : Application(), CoreHost { override val qualityIsAutomatic = false }

    private val rigs = mutableListOf<Rig>()
    @Before fun offline() { SpotifyNetworkPolicy.setManual(true) }
    @After fun release() {
        rigs.asReversed().forEach { it.player.release() }
        idle()
        SpotifyNetworkPolicy.setManual(false)
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private data class Load(val index: Int, val playing: Boolean, val position: Int)

    private inner class Rig(count: Int) {
        val tracks = (0 until count).map {
            PlayQueue.Track("spotify:track:c15$it", "Song $it", "Artist", durationMs = 60_000, artworkUri = null)
        }
        val queue = PlayQueue()
        val fades = mutableListOf<() -> Unit>()
        val loads = mutableListOf<Load>()
        var playCommands = 0
        val player = LibrespotPlayer(RuntimeEnvironment.getApplication(), Looper.getMainLooper(), queue,
            onSpeedAndPitch = { _, _ -> }, fadeOutThen = { fades += it }, fadeIn = {},
            onPlaybackActive = {}, onDuckReverb = {},
            loadQueueCommand = { _, index, playing, position, _, _, _ -> loads += Load(index, playing, position) },
            refreshRemoteState = {}, airPodsPauseCommand = {}, airPodsPlayCommand = {},
            playCommand = { playCommands++ }, pauseCommand = {},
            queueIsAdopted = { false }, nativeQueueSnapshot = { "{}" }).apply { shutdownEngineOnRelease = false }

        init {
            rigs += this
            player.restore(tracks, null, 0, 0, Player.REPEAT_MODE_OFF, null, false, "")
            finishFades()
            loads.clear()
        }

        fun finishFades() {
            while (fades.isNotEmpty()) { fades.removeAt(0).invoke(); idle() }
        }
        fun emit(type: String, index: Int, position: Long = 0) {
            player.onEvent(type, tracks[index].uri, position)
            idle()
        }
        /** Playing track 0, then paused on it, as the engine reports. */
        fun pausedOnFirst() {
            player.play(); idle(); finishFades()
            emit("playing", 0)
            player.pause(); idle()
            emit("paused", 0, position = 12_000)
            finishFades()
            loads.clear(); playCommands = 0
        }
    }

    @Test fun skipsWhilePausedLoadNothingUntilPlay() {
        val r = Rig(5)
        r.pausedOnFirst()

        repeat(3) { r.player.seekToNextMediaItem(); idle() }
        r.finishFades()

        assertTrue("a paused skip must not load: ${r.loads}", r.loads.isEmpty())
        assertEquals(3, r.queue.currentIndex)
        assertEquals(Player.STATE_READY, r.player.playbackState)
        assertEquals(r.tracks[3].uri, r.player.currentMediaItem?.mediaId)

        // What the engine still says about the old track does not pull the screen back.
        r.emit("paused", 0, position = 12_000)
        assertEquals(3, r.queue.currentIndex)
        assertEquals(0L, r.player.currentPosition)

        r.player.play(); idle(); r.finishFades()
        assertEquals(listOf(Load(3, true, 0)), r.loads)
    }

    @Test fun comingBackToTheHeldTrackWhilePausedLoadsNothingAtAll() {
        val r = Rig(3)
        r.pausedOnFirst()

        r.player.seekToNextMediaItem(); idle()
        r.player.seekTo(0, 12_000); idle()
        r.finishFades()
        assertTrue(r.loads.isEmpty())

        r.player.play(); idle(); r.finishFades()
        assertTrue("back on the engine's own track: a play, not a load: ${r.loads}", r.loads.isEmpty())
        assertEquals(1, r.playCommands)
        assertEquals(0, r.queue.currentIndex)
    }

    @Test fun aSkipWhilePlayingStillGoesOutAtOnce() {
        val r = Rig(3)
        r.player.play(); idle(); r.finishFades()
        r.emit("playing", 0)
        r.loads.clear()

        r.player.seekToNextMediaItem(); idle(); r.finishFades()
        assertEquals(1, r.loads.size)
        assertEquals(1, r.loads.single().index)
    }
}
