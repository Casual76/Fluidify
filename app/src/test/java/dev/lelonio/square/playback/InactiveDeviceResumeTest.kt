@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.app.Application
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import dev.lelonio.square.data.RemoteConnect
import dev.lelonio.square.data.RemotePlayback
import dev.lelonio.square.data.RemoteQueue
import dev.lelonio.square.data.RemoteQueueItem
import dev.lelonio.square.data.SpotifyNetworkPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        screenSaysSoloist(false)
        SpotifyNetworkPolicy.setManual(false)
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /**
     * What the screen last drew about Soloist (RemoteConnect.soloistActive),
     * which follows the cluster a moment late; set by hand, as
     * PlaybackServiceReviewTest does.
     */
    private fun screenSaysSoloist(onSoloist: Boolean) {
        org.robolectric.util.ReflectionHelpers.getField<MutableStateFlow<Boolean>>(RemoteConnect, "_soloistActive")
            .value = onSoloist
        idle()
    }
    private data class Load(val index: Int, val playing: Boolean, val position: Int)

    /**
     * [adopted] is what the engine says about its Connect device. True is the
     * worst case and the one in the phone's log: nothing lowered it on the way.
     * False is what the native side says now that it lowers SPIRC_KNOWS at the
     * let-go; see [bothWays].
     */
    private inner class Rig(count: Int, start: Int = 0, var adopted: Boolean = true) {
        val tracks = (0 until count).map {
            PlayQueue.Track("spotify:track:idr$it", "Song $it", "Artist", durationMs = 60_000, artworkUri = null)
        }
        val queue = PlayQueue()
        val fades = mutableListOf<() -> Unit>()
        val loads = mutableListOf<Load>()
        var playCommands = 0
        /** The engine's live reading: the music is on another device, [activeDevice]. */
        var elsewhere = false
        var activeDevice = "pc"
        /** Soloist's Connect id while it is the phone's other player. */
        var soloist: String? = null
        var remoteRefreshes = 0
        val player = LibrespotPlayer(RuntimeEnvironment.getApplication(), Looper.getMainLooper(), queue,
            onSpeedAndPitch = { _, _ -> }, fadeOutThen = { fades += it }, fadeIn = {},
            onPlaybackActive = {}, onDuckReverb = {},
            loadQueueCommand = { _, index, playing, position, _, _, _ -> loads += Load(index, playing, position) },
            refreshRemoteState = { remoteRefreshes++ }, airPodsPauseCommand = {}, airPodsPlayCommand = {},
            playCommand = { playCommands++ }, pauseCommand = {},
            queueIsAdopted = { adopted }, nativeQueueSnapshot = { "{}" },
            remoteDeviceVolume = { null }, remoteIsThisPhone = { false },
            elsewhereCommand = { elsewhere }, takeOverCommand = {},
            elsewhereDevice = { activeDevice.takeIf { elsewhere } }, soloistDevice = { soloist },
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
        /** The same, with the engine saying [adopted] about its device from the let-go on. */
        fun deviceWentInactive(index: Int, adopted: Boolean) {
            this.adopted = adopted
            deviceWentInactive(index)
        }
        /** Audio focus changing, as Android tells the player (C15PausedSkipTest's way). */
        fun focus(change: Int) {
            val controller = LibrespotPlayer::class.java.getDeclaredField("focus")
                .apply { isAccessible = true }.get(player) as AudioFocusController
            val request = AudioFocusController::class.java.getDeclaredField("request")
                .apply { isAccessible = true }.get(controller) as AudioFocusRequest
            requireNotNull(org.robolectric.util.ReflectionHelpers.callInstanceMethod<AudioManager.OnAudioFocusChangeListener>(
                request, "getOnAudioFocusChangeListener")).onAudioFocusChange(change)
            idle()
        }
        fun next(times: Int = 1) {
            repeat(times) { player.seekToNextMediaItem(); idle() }
            finishFades()
        }
        fun previous() {
            player.seekToPreviousMediaItem(); idle()
            finishFades()
        }
    }

    /**
     * Each case twice: with the engine still saying its device holds the queue
     * (the phone's log), and with it saying it does not (the native side now
     * lowers SPIRC_KNOWS at the let-go, and then a skip is "offline").
     */
    private fun bothWays(test: (adopted: Boolean) -> Unit) = listOf(true, false).forEach(test)

    // Tab S9, T1. The pause comes only from Connect, there was no player.pause()
    // here. An inactive account with no new owner is not a handover to another device.
    @Test fun connectPauseThenInactiveThenMiniPlayKeepsFirstOfFiftyAtSixteenSeconds() {
        SpotifyNetworkPolicy.setManual(false); idle()
        val r = Rig(50)
        r.media3Play()
        r.emit("playing", 0)
        r.emit("position", 0, 15_800)
        r.emit("paused", 0, 16_000)
        r.finishFades()
        r.loads.clear(); r.playCommands = 0
        r.deviceWentInactive(0, adopted = false)
        r.player.showRemote(null); idle()
        assertFalse(r.player.playWhenReady)
        assertEquals(50, r.player.mediaItemCount)
        assertEquals(r.tracks[0].uri, r.player.currentMediaItem?.mediaId)
        assertTrue(r.loads.isEmpty())

        r.media3Play()

        assertEquals(listOf(Load(0, true, 16_000)), r.loads)
        assertEquals(0, r.playCommands)
    }

    @Test fun standbyAfterConnectPauseDoesNotReplaceTheLocalQueue() {
        SpotifyNetworkPolicy.setManual(false); idle()
        val r = Rig(50)
        r.media3Play()
        r.emit("playing", 0)
        r.emit("paused", 0, 16_000)
        r.finishFades()
        r.loads.clear()
        r.deviceWentInactive(0, adopted = false)
        r.player.showRemote(null); idle()
        r.player.showAccountLast(remote("", r.tracks[8].uri, playing = false)); idle()
        assertEquals(r.tracks[8].uri, r.player.currentMediaItem?.mediaId)
        assertFalse(r.player.playWhenReady)
        assertEquals(0, r.queue.currentIndex)
        assertTrue(r.loads.isEmpty())

        r.player.showAccountLast(null); idle()
        assertEquals(50, r.player.mediaItemCount)
        assertEquals(r.tracks[0].uri, r.player.currentMediaItem?.mediaId)
        r.media3Play()
        assertEquals(listOf(Load(0, true, 16_000)), r.loads)
    }

    // Also cross the real controller/session boundary. If the session loses
    // the timeline it can ask for a saved queue instead of resuming the live one.
    @Test fun controllerPlayAfterConnectPauseNeverReplacesTheQueueFromDisk() {
        SpotifyNetworkPolicy.setManual(false); idle()
        val r = Rig(50)
        val context = RuntimeEnvironment.getApplication()
        var resumptions = 0
        val session = MediaSession.Builder(context, r.player).setCallback(object : MediaSession.Callback {
            override fun onPlaybackResumption(
                mediaSession: MediaSession, controller: MediaSession.ControllerInfo, isForPlayback: Boolean,
            ): com.google.common.util.concurrent.ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                if (isForPlayback) resumptions++
                return com.google.common.util.concurrent.Futures.immediateFuture(
                    MediaSession.MediaItemsWithStartPosition(
                        (0 until 50).map { r.player.getMediaItemAt(it) }, 8, 0L))
            }
        }).build()
        val future = MediaController.Builder(context, session.token).buildAsync()
        try {
            idle()
            val controller = future.get(3, java.util.concurrent.TimeUnit.SECONDS)
            r.media3Play()
            r.emit("playing", 0)
            r.emit("paused", 0, 16_000)
            r.finishFades()
            r.loads.clear(); r.playCommands = 0
            r.deviceWentInactive(0, adopted = false)
            r.player.showRemote(null); idle()
            assertEquals(50, controller.mediaItemCount)
            assertFalse(controller.playWhenReady)
            controller.play()
            idle(); r.finishFades()
            assertEquals(0, resumptions)
            assertEquals(listOf(Load(0, true, 16_000)), r.loads)
        } finally {
            MediaController.releaseFuture(future)
            session.release()
        }
    }

    @Test fun playAfterTheDeviceWentInactiveLoadsTheTrackOnScreenWhereItWasLeft() = bothWays { adopted ->
        val r = Rig(5)
        r.pausedOn(0)
        r.deviceWentInactive(0, adopted)
        assertTrue("a stop alone takes nothing back: ${r.loads}", r.loads.isEmpty())

        r.media3Play()

        assertEquals("adopted=$adopted", listOf(Load(0, true, 12_000)), r.loads)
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

    @Test fun twoNextsLoadTwoAheadAndNoFurther() = bothWays { adopted ->
        val r = Rig(5)
        r.pausedOn(0)
        r.deviceWentInactive(0, adopted)

        r.next(times = 2)
        r.media3Play()

        assertEquals("adopted=$adopted", listOf(Load(2, true, 0)), r.loads)
        assertEquals(2, r.queue.currentIndex)
    }

    // Play pressed, and "next" before the engine has said a word about the load.
    // The next track starts at its beginning: Media3 asks for C.TIME_UNSET, which
    // as an Int was 1 ms on the road taken when the engine says "not adopted".
    @Test fun nextWhileThePlayIsOnItsWayLoadsTheNextTrackNotTheOneAfter() = bothWays { adopted ->
        val r = Rig(5)
        r.pausedOn(0)
        r.deviceWentInactive(0, adopted)
        r.media3Play()

        r.next()

        assertEquals("adopted=$adopted", listOf(Load(0, true, 12_000), Load(1, true, 0)), r.loads)
        assertEquals(1, r.queue.currentIndex)
    }

    @Test fun previousAfterTheDeviceWentInactiveLoadsTheTrackBefore() = bothWays { adopted ->
        val r = Rig(5, start = 2)
        r.pausedOn(2)
        r.deviceWentInactive(2, adopted)

        r.previous()
        r.media3Play()

        assertEquals("adopted=$adopted", listOf(Load(1, true, 0)), r.loads)
        assertEquals(1, r.queue.currentIndex)
    }

    // The second time in the phone's log: the engine on 2, the screen taken back
    // to 0 by a skip held while paused (C15), and then the stop. The skip is not
    // lost: play starts the track on screen, from its beginning.
    @Test fun aSkipHeldWhilePausedSurvivesTheStop() = bothWays { adopted ->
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

        r.deviceWentInactive(2, adopted)
        assertEquals("the screen stays where the listener left it", 0, r.queue.currentIndex)

        r.media3Play()
        assertEquals("adopted=$adopted", listOf(Load(0, true, 0)), r.loads)
        assertEquals(0, r.playCommands)
    }

    // A stop that a load follows is the engine holding the track again: the
    // next skip is a step through Spirc, as always, and not a reload.
    @Test fun aLoadAfterTheStopTurnsSkipsBackIntoSteps() = bothWays { adopted ->
        val r = Rig(5)
        r.pausedOn(0)
        r.deviceWentInactive(0, adopted)
        r.media3Play()
        // The load went through the device, which holds the queue again.
        r.adopted = true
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
        ), RemoteQueue(listOf(
            RemoteQueueItem("spotify:track:elsewhere", "u0", "Song", "Artist", "Album", ""),
            RemoteQueueItem("spotify:track:elsewhere2", "u1", "Song 2", "Artist", "Album", ""),
        ))); idle()
        assertTrue(r.player.isRemotePlayback)
        // Two songs over there: "next" is a real command, not a no-op of Media3's.
        assertEquals(2, r.player.mediaItemCount)
        assertTrue(r.player.hasNextMediaItem())

        r.player.prepare(); idle(); r.finishFades()
        assertTrue("a prepare takes nothing back: ${r.loads}", r.loads.isEmpty())

        r.player.play(); idle(); r.finishFades()
        r.next()
        assertTrue("play and next are the other device's: ${r.loads}", r.loads.isEmpty())
        assertEquals(0, r.playCommands)
    }

    // ------------------------------------------------------------------
    // After the review (docs/piano-4.0/revisioni/AVVIO-ASCOLTO/NEON.md).

    // Another device took the music, and nothing has shown it here yet: the
    // service calls showRemote a moment later, and on the watch never. A play
    // from a headset, a car or the notification in that moment went out as a
    // load that starts playing, which the engine lets through even with the
    // account elsewhere: the phone took the music back from the PC.
    @Test fun aPlayWithAnotherDeviceActiveTakesNothingBeforeItIsShown() = bothWays { adopted ->
        SpotifyNetworkPolicy.setManual(false); idle()
        val r = Rig(5)
        r.pausedOn(0)
        r.elsewhere = true
        r.deviceWentInactive(0, adopted)
        r.remoteRefreshes = 0

        r.media3Play()

        assertTrue("adopted=$adopted: nothing goes out: ${r.loads}", r.loads.isEmpty())
        assertEquals(0, r.playCommands)
        assertFalse("the button stays on play", r.player.playWhenReady)
        assertTrue("the account's state is asked for, so the screen shows the PC", r.remoteRefreshes > 0)
    }

    // The same with a skip held while paused (C15): play does not send it.
    @Test fun aHeldSkipWithAnotherDeviceActiveTakesNothing() = bothWays { adopted ->
        SpotifyNetworkPolicy.setManual(false); idle()
        val r = Rig(5)
        r.pausedOn(0)
        r.elsewhere = true
        r.deviceWentInactive(0, adopted)
        r.next()

        r.media3Play()

        assertTrue("adopted=$adopted: ${r.loads}", r.loads.isEmpty())
        assertEquals("the screen stays on the song chosen", 1, r.queue.currentIndex)
        assertFalse(r.player.playWhenReady)
    }

    // Play went out (nothing elsewhere then), the PC takes the music before the
    // engine answers, and "next" is pressed: the step is not a load either.
    @Test fun aSkipWithAnotherDeviceTakingTheMusicMeanwhileTakesNothing() = bothWays { adopted ->
        SpotifyNetworkPolicy.setManual(false); idle()
        val r = Rig(5)
        r.pausedOn(0)
        r.deviceWentInactive(0, adopted)
        r.media3Play()
        assertEquals(listOf(Load(0, true, 12_000)), r.loads)

        r.elsewhere = true
        r.next()

        assertEquals("adopted=$adopted", listOf(Load(0, true, 12_000)), r.loads)
        assertFalse(r.player.playWhenReady)
    }

    // A stop received just before play was pressed: the play went to an engine
    // that was emptying, and the stop, older than the play, was set aside. The
    // first tap after waking up stayed silent. Now the queue goes over at once.
    @Test fun aStopJustBeforeThePlayLoadsTheTrackOnScreen() = bothWays { adopted ->
        val r = Rig(5)
        r.pausedOn(0)
        r.adopted = adopted
        r.player.onEvent("stopped", r.tracks[0].uri, 0) // received, not handled yet
        r.player.prepare(); r.player.play()
        idle(); r.finishFades()

        assertEquals("adopted=$adopted", listOf(Load(0, true, 12_000)), r.loads)
    }

    // The same stop because the PC took the music, then a call: the end of the
    // call (focus.onResume) took the music back from the PC.
    @Test fun theEndOfACallTakesNothingFromAnotherDevice() = bothWays { adopted ->
        SpotifyNetworkPolicy.setManual(false); idle()
        val r = Rig(5)
        r.pausedOn(0)
        r.elsewhere = true
        r.adopted = adopted
        r.player.onEvent("stopped", r.tracks[0].uri, 0)
        r.player.prepare(); r.player.play()
        idle(); r.finishFades()

        r.focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        r.focus(AudioManager.AUDIOFOCUS_GAIN)
        r.finishFades()

        assertTrue("adopted=$adopted: ${r.loads}", r.loads.isEmpty())
        assertFalse(r.player.playWhenReady)
    }

    // The end of the queue, repeat off: Spirc stops after the last song. Play
    // starts that song again from its beginning, not a second before its end.
    @Test fun playAfterTheEndOfTheQueueStartsTheLastSongOver() {
        val r = Rig(3, start = 2)
        r.player.play(); idle(); r.finishFades()
        r.emit("playing", 2)
        r.emit("position", 2, position = 59_000)
        r.emit("end_of_track", 2)
        r.emit("stopped", 2)
        r.loads.clear(); r.playCommands = 0

        r.media3Play()

        assertEquals(listOf(Load(2, true, 0)), r.loads)
    }

    // A pause near the end is a place like any other: only a song that ended
    // starts over.
    @Test fun aPauseAfterTheEndWasAnnouncedKeepsItsPlace() {
        val r = Rig(3, start = 2)
        r.player.play(); idle(); r.finishFades()
        r.emit("playing", 2)
        r.emit("end_of_track", 2) // a crossfade announces the end early
        r.player.pause(); idle()
        r.emit("paused", 2, position = 57_000)
        r.deviceWentInactive(2)
        r.loads.clear(); r.playCommands = 0

        r.media3Play()

        assertEquals(listOf(Load(2, true, 57_000)), r.loads)
    }

    // A skip held on an empty engine, and then the PC hands the phone the very
    // song it was paused on: that is the PC's choice, and it wins. Held on the
    // old song, the skip was sent over the transfer.
    @Test fun aTransferOfTheOldSongWinsOverASkipHeldOnAnEmptyEngine() {
        val r = Rig(5)
        r.pausedOn(0)
        r.deviceWentInactive(0)
        r.next()
        assertEquals(1, r.queue.currentIndex)

        r.emit("loading", 0)
        r.emit("playing", 0)
        r.finishFades()

        assertEquals("the screen follows what plays", 0, r.queue.currentIndex)
        assertTrue(r.loads.isEmpty())
    }

    // ------------------------------------------------------------------
    // After the second review (docs/piano-4.0/revisioni/AVVIO-ASCOLTO/NEON-2.md).

    // Soloist has the account by the engine's live reading of the cluster, and
    // what the screen last drew about it has not caught up. librespot asked to
    // play is the service bringing it back in Soloist's place, and it loads.
    // Read from the late word, Soloist was "another device": silence.
    @Test fun aPlayWithSoloistOnTheAccountLoadsTheQueue() = bothWays { adopted ->
        SpotifyNetworkPolicy.setManual(false); idle()
        val r = Rig(5)
        r.soloist = "soloist"
        r.pausedOn(0)
        r.elsewhere = true; r.activeDevice = "soloist"
        r.deviceWentInactive(0, adopted)

        r.media3Play()

        assertEquals("adopted=$adopted", listOf(Load(0, true, 12_000)), r.loads)
    }

    // Soloist had the account and the PC has just taken it: the live reading
    // names the PC, the screen still says Soloist. A play from a headset, the
    // car or the notification took the music back from the PC.
    @Test fun aPlayRightAfterThePcTookTheMusicFromSoloistTakesNothing() = bothWays { adopted ->
        SpotifyNetworkPolicy.setManual(false); idle()
        val r = Rig(5)
        r.soloist = "soloist"
        r.pausedOn(0)
        r.elsewhere = true; r.activeDevice = "pc"
        screenSaysSoloist(true) // the late word: the cluster update not drawn yet
        r.deviceWentInactive(0, adopted)
        r.remoteRefreshes = 0

        r.media3Play()

        assertTrue("adopted=$adopted: ${r.loads}", r.loads.isEmpty())
        assertFalse(r.player.playWhenReady)
        assertTrue(r.remoteRefreshes > 0)
    }

    // The account's last track on screen (standby), play takes it here
    // (resumeAccount), and a stop received just before is handled after it:
    // it loaded this phone's old queue over the account's track.
    @Test fun aStopJustBeforeAPlayOfTheAccountsLastTrackLoadsNothing() {
        SpotifyNetworkPolicy.setManual(false); idle()
        val r = Rig(5)
        r.pausedOn(0)
        r.deviceWentInactive(0)
        r.player.showAccountLast(remote("", "spotify:track:account", playing = false)); idle()
        assertEquals("spotify:track:account", r.player.currentMediaItem?.mediaId)

        r.player.onEvent("stopped", r.tracks[0].uri, 0) // received, not handled yet
        r.player.prepare(); r.player.play()
        idle(); r.finishFades()

        assertTrue("the old queue is not loaded over the account's track: ${r.loads}", r.loads.isEmpty())
    }

    // The same with another device shown when the old stop is handled: what
    // plays is that device's.
    @Test fun aStopJustBeforeAPlayWithAnotherDeviceShownLoadsNothing() {
        SpotifyNetworkPolicy.setManual(false); idle()
        val r = Rig(5)
        r.pausedOn(0)
        r.player.onEvent("stopped", r.tracks[0].uri, 0) // received, not handled yet
        r.player.prepare(); r.player.play()
        r.player.showRemote(remote("pc", "spotify:track:elsewhere", playing = true))
        idle(); r.finishFades()

        assertTrue(r.player.isRemotePlayback)
        assertTrue("nothing loaded under the PC: ${r.loads}", r.loads.isEmpty())
    }

    // The end of a call that does reach focus.onResume: the queue on its way
    // to an empty engine when the call came, and the PC taking the music during
    // it. The first version of this test never got there (NEON-2.md, minor 1).
    @Test fun theEndOfACallOnAnEmptyEngineTakesNothingFromAnotherDevice() = bothWays { adopted ->
        SpotifyNetworkPolicy.setManual(false); idle()
        val r = Rig(5)
        r.pausedOn(0)
        r.deviceWentInactive(0, adopted)
        r.player.prepare(); r.player.play(); idle() // the load waits behind the fade
        r.focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        r.elsewhere = true
        r.finishFades()

        r.focus(AudioManager.AUDIOFOCUS_GAIN)
        r.finishFades()

        assertTrue("adopted=$adopted: ${r.loads}", r.loads.none { it.playing })
        assertFalse(r.player.playWhenReady)
    }

    // The same call with nobody else on the account: its end runs onResume,
    // which loads the queue playing. The guard is what stops the one above.
    @Test fun theEndOfACallOnAnEmptyEngineLoadsTheQueue() = bothWays { adopted ->
        SpotifyNetworkPolicy.setManual(false); idle()
        val r = Rig(5)
        r.pausedOn(0)
        r.deviceWentInactive(0, adopted)
        r.player.prepare(); r.player.play(); idle()
        r.focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        r.finishFades()

        r.focus(AudioManager.AUDIOFOCUS_GAIN)
        r.finishFades()

        assertEquals("adopted=$adopted", Load(0, true, 12_000), r.loads.last())
        assertTrue(r.player.playWhenReady)
    }

    // Offline the end of the queue is ENDED, not a stop (advanceOffline). A
    // seek after it is a place chosen: play starts there, not from 0:00.
    @Test fun aSeekAfterTheEndOfTheQueueOfflinePlaysFromThere() {
        val r = Rig(3, start = 2, adopted = false)
        r.player.play(); idle(); r.finishFades()
        r.emit("playing", 2)
        r.emit("end_of_track", 2)
        assertEquals(Player.STATE_ENDED, r.player.playbackState)
        r.loads.clear()

        r.player.seekTo(30_000); idle()
        r.media3Play()

        assertEquals(listOf(Load(2, true, 30_000)), r.loads)
    }

    // And with nothing chosen after it, the last song starts over.
    @Test fun playAfterTheEndOfTheQueueOfflineStartsTheLastSongOver() {
        val r = Rig(3, start = 2, adopted = false)
        r.player.play(); idle(); r.finishFades()
        r.emit("playing", 2)
        r.emit("position", 2, position = 59_000)
        r.emit("end_of_track", 2)
        r.loads.clear()

        r.media3Play()

        assertEquals(listOf(Load(2, true, 0)), r.loads)
    }

    private fun remote(device: String, uri: String, playing: Boolean) = RemotePlayback(
        device, device.uppercase(), uri, "Song", "Artist", "Album", "", "", 0, 60_000,
        playing = playing, shuffle = false, repeatContext = false, repeatTrack = false,
    )
}
