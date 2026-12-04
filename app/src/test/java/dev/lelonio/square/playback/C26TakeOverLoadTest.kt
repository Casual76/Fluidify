@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.app.Application
import android.os.Looper
import androidx.media3.common.MediaItem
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
import java.time.Duration

/**
 * C26 (from Square b4a7d7b9): a queue chosen right after taking playback back
 * waits for this phone to be the active device. Loaded before Spirc has handled
 * the activation, a paused queue was refused as one for a device not playing,
 * and the next play went to the engine bare: the chosen song never began.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = C26TakeOverLoadTest.Host::class)
@LooperMode(LooperMode.Mode.PAUSED)
class C26TakeOverLoadTest {
    class Host : Application(), CoreHost { override val qualityIsAutomatic = false }

    private data class Load(val index: Int, val playing: Boolean)

    /** The account playing on another device (the PC, or Soloist's own). */
    private var elsewhere = true
    private var takeOvers = 0
    private val loads = mutableListOf<Load>()
    private val refused = mutableListOf<Load>()
    private var playCommands = 0
    private lateinit var player: LibrespotPlayer

    private val tracks = (0 until 4).map { "spotify:track:c26$it" }

    @Before fun build() {
        SpotifyNetworkPolicy.setManual(false)
        player = LibrespotPlayer(RuntimeEnvironment.getApplication(), Looper.getMainLooper(), PlayQueue(),
            onSpeedAndPitch = { _, _ -> }, fadeOutThen = { it() }, fadeIn = {},
            onPlaybackActive = {}, onDuckReverb = {},
            loadQueueCommand = { _, index, playing, _, _, _, _ ->
                // As engine::load_queue: a paused queue is refused while another
                // device has the account.
                if (!playing && elsewhere) {
                    refused += Load(index, playing)
                    throw IllegalStateException("another device has playback")
                }
                loads += Load(index, playing)
            },
            refreshRemoteState = {}, airPodsPauseCommand = {}, airPodsPlayCommand = {},
            playCommand = { playCommands++ }, pauseCommand = {},
            queueIsAdopted = { true }, nativeQueueSnapshot = { "{}" },
            elsewhereCommand = { elsewhere },
            takeOverCommand = { takeOvers++ },
        ).apply { shutdownEngineOnRelease = false }
        idle()
    }

    @After fun release() {
        player.release()
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun after(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun choose(index: Int) {
        player.setMediaItems(tracks.map { MediaItem.Builder().setMediaId(it).build() }, index, 0)
        idle()
    }

    @Test fun theQueueWaitsForThisPhoneToBeActive() {
        choose(2)
        assertEquals(1, takeOvers)
        assertTrue("nothing goes out before the activation: $loads $refused", loads.isEmpty() && refused.isEmpty())

        after(200)
        assertTrue(loads.isEmpty() && refused.isEmpty())

        // Spirc has handled the activation.
        elsewhere = false
        after(50)
        assertEquals(listOf(Load(2, playing = false)), loads)
        assertTrue(refused.isEmpty())
    }

    @Test fun aPlayPressedWhileWaitingGoesOutWithTheQueue() {
        choose(1)
        player.play(); idle()
        elsewhere = false
        after(50)
        assertEquals(listOf(Load(1, playing = true)), loads)
    }

    @Test fun playAfterActivationBeforeTheNextPollCannotStartTheOldQueue() {
        choose(1)
        elsewhere = false
        player.play()
        assertTrue(loads.isEmpty())
        assertEquals(0, playCommands)
        after(LibrespotConnect.TAKE_OVER_POLL_MS)
        assertEquals(listOf(Load(1, playing = true)), loads)
    }

    @Test fun oldRemoteProjectionDoesNotRetakeTransportAndPauseWins() {
        choose(1)
        player.play()
        player.showRemote(dev.lelonio.square.data.RemotePlayback(
            "pc", "PC", "spotify:track:old", "Old", "", "", "", "", 0, 60_000,
            playing = true, shuffle = false, repeatContext = false, repeatTrack = false,
        ))
        assertTrue(!player.isRemotePlayback)
        player.pause()
        elsewhere = false
        after(50)
        assertEquals(0, playCommands)
        assertEquals(listOf(Load(1, playing = false)), loads)
    }

    @Test fun anAcceptedPlayWhileLoadingKeepsPlaybackOnClose() {
        choose(1)
        player.play()
        assertEquals(androidx.media3.common.Player.STATE_BUFFERING, player.playbackState)
        assertTrue(KeepPlayingOnClose.keepsService(true, player.playWhenReady, player.playbackState))
    }

    @Test fun media3RejectsPausingTheParkedPlayerFromTheFadeThread() {
        choose(1)
        val caught = java.util.concurrent.atomic.AtomicReference<Throwable>()
        val worker = Thread { caught.set(runCatching { player.pause() }.exceptionOrNull()) }
        worker.start()
        worker.join(3_000)
        assertTrue(!worker.isAlive)
        assertTrue(caught.get() is IllegalStateException)
    }

    @Test fun neverActivatedTheQueueGoesAnywayAndTheNextPlayHandsItOverAgain() {
        choose(3)
        after(LibrespotConnect.TAKE_OVER_WAIT_MS + 100)
        assertEquals("tried once the wait is over", listOf(Load(3, playing = false)), refused)
        assertTrue(loads.isEmpty())

        // Before C26 this play reached the engine bare, on what it held before.
        elsewhere = false
        player.play(); idle()
        assertEquals(listOf(Load(3, playing = true)), loads)
    }

    @Test fun withNobodyElsePlayingThereIsNoTakeoverAndNoWait() {
        elsewhere = false
        choose(0)
        assertEquals(0, takeOvers)
        assertEquals(listOf(Load(0, playing = false)), loads)
    }
}
