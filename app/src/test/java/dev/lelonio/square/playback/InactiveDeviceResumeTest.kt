@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.app.Application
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
 * The defect of 14/12 (docs/piano-4.0/ricontrollo-14-12/AVVIO-ASCOLTO.md): left
 * paused for a while, the phone is no longer the account's active device, and
 * the engine reports "stopped" with nothing left in it. The song on screen did
 * not start, nor did the next; the one after did, because a jump of two reloads.
 *
 * Every play here is pressed as Media3 presses it: prepare(), then play(). The
 * prepare turns IDLE into BUFFERING, which is what hid the stop from the play.
 * The rig is C15PausedSkipTest's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InactiveDeviceResumeTest.Host::class)
@LooperMode(LooperMode.Mode.PAUSED)
class InactiveDeviceResumeTest {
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

    /**
     * [adopted] is what the engine says about its Connect device. True is the
     * worst case and the one in the phone's log: nothing lowered it on the way.
     */
    private inner class Rig(count: Int, start: Int = 0, var adopted: Boolean = true) {
        val tracks = (0 until count).map {
            PlayQueue.Track("spotify:track:idr$it", "Song $it", "Artist", durationMs = 60_000, artworkUri = null)
        }
        val queue = PlayQueue()
        val fades = mutableListOf<() -> Unit>()
        val loads = mutableListOf<Load>()
        var playCommands = 0
        var elsewhere = false
        val player = LibrespotPlayer(RuntimeEnvironment.getApplication(), Looper.getMainLooper(), queue,
            onSpeedAndPitch = { _, _ -> }, fadeOutThen = { fades += it }, fadeIn = {},
            onPlaybackActive = {}, onDuckReverb = {},
            loadQueueCommand = { _, index, playing, position, _, _, _ -> loads += Load(index, playing, position) },
            refreshRemoteState = {}, airPodsPauseCommand = {}, airPodsPlayCommand = {},
            playCommand = { playCommands++ }, pauseCommand = {},
            queueIsAdopted = { adopted }, nativeQueueSnapshot = { "{}" },
            remoteDeviceVolume = { null }, remoteIsThisPhone = { false },
            elsewhereCommand = { elsewhere }, takeOverCommand = {},
        ).apply { shutdownEngineOnRelease = false }

        init {
            rigs += this
            player.restore(tracks, null, start, 0, Player.REPEAT_MODE_OFF, null, false, "")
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
        /** Play pressed on the phone, in Media3's order. */
        fun media3Play() {
            player.prepare(); idle()
            player.play(); idle()
            finishFades()
        }
        /** Playing [index] and then paused on it 12 s in, as the engine reports. */
        fun pausedOn(index: Int) {
            player.play(); idle(); finishFades()
            emit("playing", index)
            player.pause(); idle()
            emit("paused", index, position = 12_000)
            finishFades()
            loads.clear(); playCommands = 0
        }
        /** The account takes the device away: Spirc empties the player. */
        fun deviceWentInactive(index: Int) = emit("stopped", index)
        fun next(times: Int = 1) {
            repeat(times) { player.seekToNextMediaItem(); idle() }
            finishFades()
        }
        fun previous() {
            player.seekToPreviousMediaItem(); idle()
            finishFades()
        }
    }

    @Test fun playAfterTheDeviceWentInactiveLoadsTheTrackOnScreenWhereItWasLeft() {
        val r = Rig(5)
        r.pausedOn(0)
        r.deviceWentInactive(0)
        assertTrue("a stop alone takes nothing back: ${r.loads}", r.loads.isEmpty())

        r.media3Play()

        assertEquals(listOf(Load(0, true, 12_000)), r.loads)
        assertEquals("no bare play to an empty engine", 0, r.playCommands)
        assertEquals(0, r.queue.currentIndex)
    }

    @Test fun nextAfterTheDeviceWentInactiveIsHeldAndLoadsTheNextTrack() {
        val r = Rig(5)
        r.pausedOn(0)
        r.deviceWentInactive(0)

        r.next()
        assertTrue("paused: nothing loads until play (C15): ${r.loads}", r.loads.isEmpty())
        assertEquals(1, r.queue.currentIndex)

        r.media3Play()
        assertEquals(listOf(Load(1, true, 0)), r.loads)
        assertEquals(0, r.playCommands)
    }

    // The same with the native side having lowered SPIRC_KNOWS, as it now does.
    @Test fun nextAfterTheDeviceWentInactiveWithTheEngineSayingSoLoadsTheNextTrack() {
        val r = Rig(5)
        r.pausedOn(0)
        r.adopted = false
        r.deviceWentInactive(0)

        r.next()
        r.media3Play()
        assertEquals(listOf(Load(1, true, 0)), r.loads)
        assertEquals(0, r.playCommands)
    }

    @Test fun twoNextsLoadTwoAheadAndNoFurther() {
        val r = Rig(5)
        r.pausedOn(0)
        r.deviceWentInactive(0)

        r.next(times = 2)
        r.media3Play()

        assertEquals(listOf(Load(2, true, 0)), r.loads)
        assertEquals(2, r.queue.currentIndex)
    }

    // Play pressed, and "next" before the engine has said a word about the load.
    @Test fun nextWhileThePlayIsOnItsWayLoadsTheNextTrackNotTheOneAfter() {
        val r = Rig(5)
        r.pausedOn(0)
        r.deviceWentInactive(0)
        r.media3Play()

        r.next()

        assertEquals(listOf(Load(0, true, 12_000), Load(1, true, 0)), r.loads)
        assertEquals(1, r.queue.currentIndex)
    }

    @Test fun previousAfterTheDeviceWentInactiveLoadsTheTrackBefore() {
        val r = Rig(5, start = 2)
        r.pausedOn(2)
        r.deviceWentInactive(2)

        r.previous()
        r.media3Play()

        assertEquals(listOf(Load(1, true, 0)), r.loads)
        assertEquals(1, r.queue.currentIndex)
    }

    // The second time in the phone's log: the engine on 2, the screen taken back
    // to 0 by a skip held while paused (C15), and then the stop. The skip is not
    // lost: play starts the track on screen, from its beginning.
    @Test fun aSkipHeldWhilePausedSurvivesTheStop() {
        val r = Rig(5)
        r.pausedOn(0)
        r.next(times = 2)
        r.media3Play()
        assertEquals(listOf(Load(2, true, 0)), r.loads)
        r.emit("loading", 2); r.emit("playing", 2)
        r.player.pause(); idle()
        r.emit("paused", 2, position = 30_000)
        r.loads.clear(); r.playCommands = 0

        r.previous(); r.previous()
        assertTrue(r.loads.isEmpty())
        assertEquals(0, r.queue.currentIndex)

        r.deviceWentInactive(2)
        assertEquals("the screen stays where the listener left it", 0, r.queue.currentIndex)

        r.media3Play()
        assertEquals(listOf(Load(0, true, 0)), r.loads)
        assertEquals(0, r.playCommands)
    }

    // A stop that a load follows is the engine holding the track again: the
    // next skip is a step through Spirc, as always, and not a reload.
    @Test fun aLoadAfterTheStopTurnsSkipsBackIntoSteps() {
        val r = Rig(5)
        r.pausedOn(0)
        r.deviceWentInactive(0)
        r.media3Play()
        r.emit("loading", 0); r.emit("playing", 0)
        r.loads.clear()

        r.next()

        assertTrue("a step goes to Spirc as next: ${r.loads}", r.loads.isEmpty())
        assertEquals(1, r.queue.currentIndex)
    }

    // The device went inactive because another one took the music. Nothing here
    // takes it back on its own: not the stop, not a prepare from the system, and
    // play pressed while the other device is shown goes to that device.
    @Test fun anotherDeviceTakingTheMusicIsLeftWithIt() {
        SpotifyNetworkPolicy.setManual(false); idle()
        val r = Rig(5)
        r.pausedOn(0)
        r.elsewhere = true
        r.deviceWentInactive(0)
        r.player.showRemote(RemotePlayback(
            "pc", "PC", "spotify:track:elsewhere", "Song", "Artist", "Album", "", "", 0, 60_000,
            playing = true, shuffle = false, repeatContext = false, repeatTrack = false,
        )); idle()
        assertTrue(r.player.isRemotePlayback)

        r.player.prepare(); idle(); r.finishFades()
        assertTrue("a prepare takes nothing back: ${r.loads}", r.loads.isEmpty())

        r.player.play(); idle(); r.finishFades()
        r.next()
        assertTrue("play and next are the other device's: ${r.loads}", r.loads.isEmpty())
        assertEquals(0, r.playCommands)
    }
}
