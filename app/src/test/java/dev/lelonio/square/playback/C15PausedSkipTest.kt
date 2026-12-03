@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.app.Application
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Looper
import androidx.media3.common.Player
import dev.lelonio.square.data.RemotePlayback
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
 * no audio keys. The engine is told once, when play is pressed, and a held skip
 * never outlives the music moving elsewhere.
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

    private inner class Rig(count: Int, var adopted: Boolean = false) {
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
            queueIsAdopted = { adopted }, nativeQueueSnapshot = { "{}" }).apply { shutdownEngineOnRelease = false }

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
        /** Playing track 0, as the engine reports. */
        fun playingFirst() {
            player.play(); idle(); finishFades()
            emit("playing", 0)
            loads.clear(); playCommands = 0
        }
        /** Playing track 0, then paused on it, as the engine reports. */
        fun pausedOnFirst() {
            playingFirst()
            player.pause(); idle()
            emit("paused", 0, position = 12_000)
            finishFades()
            loads.clear(); playCommands = 0
        }
        fun skip(times: Int) {
            repeat(times) { player.seekToNextMediaItem(); idle() }
            finishFades()
        }
        /** A change of audio focus, as Android delivers it (see I04PlaybackIntentRegressionTest). */
        fun focus(change: Int) {
            val controller = LibrespotPlayer::class.java.getDeclaredField("focus")
                .apply { isAccessible = true }.get(player) as AudioFocusController
            val request = AudioFocusController::class.java.getDeclaredField("request")
                .apply { isAccessible = true }.get(controller) as AudioFocusRequest
            requireNotNull(org.robolectric.util.ReflectionHelpers.callInstanceMethod<AudioManager.OnAudioFocusChangeListener>(
                request, "getOnAudioFocusChangeListener")).onAudioFocusChange(change)
            idle()
        }
    }

    private fun remote(uri: String) = RemotePlayback(
        "pc", "PC", uri, "Song", "Artist", "Album", "", "", 0, 60_000,
        playing = true, shuffle = false, repeatContext = false, repeatTrack = false,
    )

    private fun assertSkipsWhilePausedLoadNothingUntilPlay(adopted: Boolean) {
        val r = Rig(5, adopted)
        r.pausedOnFirst()

        r.skip(3)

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

    @Test fun skipsWhilePausedLoadNothingUntilPlay() = assertSkipsWhilePausedLoadNothingUntilPlay(adopted = false)

    @Test fun skipsWhilePausedLoadNothingUntilPlayOnAnAdoptedQueue() = assertSkipsWhilePausedLoadNothingUntilPlay(adopted = true)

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
        r.playingFirst()

        r.player.seekToNextMediaItem(); idle(); r.finishFades()
        assertEquals(1, r.loads.size)
        assertEquals(1, r.loads.single().index)
    }

    // Another device (or a headset) resumes the track the engine was paused
    // on: the listener goes on with the queue on screen.
    @Test fun playFromElsewhereOnTheHeldTrackSendsTheSkip() {
        val r = Rig(5)
        r.pausedOnFirst()
        r.skip(3)

        r.emit("playing", 0, position = 12_000)
        r.finishFades()
        assertEquals(listOf(Load(3, true, 0)), r.loads)
        assertEquals(3, r.queue.currentIndex)
    }

    // Another device starts a different track here: that choice wins, and the
    // held skip is not sent over it.
    @Test fun anotherTrackStartedElsewhereDropsTheHeldSkip() {
        val r = Rig(6)
        r.pausedOnFirst()
        r.skip(3)

        r.emit("playing", 5)
        r.finishFades()
        assertTrue("the held skip must not be sent: ${r.loads}", r.loads.isEmpty())
        assertEquals(5, r.queue.currentIndex)
    }

    // Paused on 0, skipped to 3, then the music went to the PC and came back:
    // the engine playing its track again must not be dragged back to 3.
    @Test fun aHandoverToAnotherDeviceDropsTheHeldSkip() {
        val r = Rig(5)
        r.pausedOnFirst()
        r.skip(3)

        r.player.showRemote(remote(r.tracks[2].uri)); idle()
        r.player.showRemote(null); idle()
        r.emit("playing", 0)
        r.finishFades()
        assertTrue("the held skip must not be sent after a handover: ${r.loads}", r.loads.isEmpty())
        assertEquals(0, r.queue.currentIndex)
    }

    // The engine stopping leaves nothing to step from.
    @Test fun aStopDropsTheHeldSkip() {
        val r = Rig(5)
        r.pausedOnFirst()
        r.skip(2)

        r.emit("stopped", 0)
        r.emit("playing", 0)
        r.finishFades()
        assertTrue(r.loads.isEmpty())
    }

    // Skipped during a call: when the call ends the chosen track starts, not
    // the old one for a moment.
    @Test fun theEndOfACallPlaysTheHeldSkipNotTheOldTrack() {
        val r = Rig(5)
        r.playingFirst()
        r.focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        r.emit("paused", 0, position = 12_000)
        r.finishFades()
        r.loads.clear(); r.playCommands = 0

        r.skip(2)
        assertTrue(r.loads.isEmpty())

        r.focus(AudioManager.AUDIOFOCUS_GAIN)
        r.finishFades()
        assertEquals("no play of the old track", 0, r.playCommands)
        assertEquals(listOf(Load(2, true, 0)), r.loads)
    }
}
