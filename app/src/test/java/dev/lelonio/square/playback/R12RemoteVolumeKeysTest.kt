@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.app.Application
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.Player
import dev.lelonio.square.data.RemotePlayback
import dev.lelonio.square.data.SpotifyNetworkPolicy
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
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * R12 (from Square 6de91320): while the music plays on another device, the
 * phone's volume keys move that device's volume. Soloist's own device is this
 * phone, and the account's last track with nobody playing has no device: in
 * both the keys stay Android's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = R12RemoteVolumeKeysTest.Host::class)
@LooperMode(LooperMode.Mode.PAUSED)
class R12RemoteVolumeKeysTest {
    class Host : Application(), CoreHost { override val qualityIsAutomatic = false }

    private val volumes = mutableMapOf("pc" to 32_768, "soloist" to 65_535)
    private val sent = LinkedBlockingQueue<Pair<String, Int>>()
    private lateinit var player: LibrespotPlayer
    private var beforeSend: (String) -> Unit = {}

    @Before fun build() {
        SpotifyNetworkPolicy.setManual(false)
        player = LibrespotPlayer(RuntimeEnvironment.getApplication(), Looper.getMainLooper(), PlayQueue(),
            onSpeedAndPitch = { _, _ -> }, fadeOutThen = { it() }, fadeIn = {},
            onPlaybackActive = {}, onDuckReverb = {},
            loadQueueCommand = { _, _, _, _, _, _, _ -> },
            refreshRemoteState = {}, airPodsPauseCommand = {}, airPodsPlayCommand = {},
            playCommand = {}, pauseCommand = {},
            queueIsAdopted = { true }, nativeQueueSnapshot = { "{}" },
            remoteDeviceVolume = { volumes[it] },
            remoteVolumeCommand = { id, raw -> beforeSend(id); sent += id to raw },
            remoteIsThisPhone = { it == "soloist" },
        ).apply { shutdownEngineOnRelease = false }
        idle()
    }

    @After fun release() {
        player.release()
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun playingOn(device: String) = RemotePlayback(
        device, device.uppercase(), "spotify:track:r12", "Song", "Artist", "Album", "", "", 0, 60_000,
        playing = true, shuffle = false, repeatContext = false, repeatTrack = false,
    )

    @Test fun anotherDevicePlayingTakesTheVolumeKeys() {
        player.showRemote(playingOn("pc")); idle()

        assertEquals(DeviceInfo.PLAYBACK_TYPE_REMOTE, player.deviceInfo.playbackType)
        assertEquals(0, player.deviceInfo.minVolume)
        assertEquals(16, player.deviceInfo.maxVolume)
        assertEquals("half of 65535 is step 8", 8, player.deviceVolume)
        assertTrue(player.isCommandAvailable(Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS))
        assertTrue(player.isCommandAvailable(Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS))

        player.increaseDeviceVolume(C.VOLUME_FLAG_SHOW_UI); idle()
        assertEquals("pc" to LibrespotConnect.remoteVolumeToRaw(9), sent.poll(5, TimeUnit.SECONDS))
        assertEquals("shown at once, before the account says it", 9, player.deviceVolume)

        player.setDeviceVolume(0, 0); idle()
        assertEquals("pc" to 0, sent.poll(5, TimeUnit.SECONDS))

        player.decreaseDeviceVolume(0); idle()
        assertEquals("never below zero", "pc" to 0, sent.poll(5, TimeUnit.SECONDS))
    }

    @Test fun theAccountsWordComesBackAfterTheHold() {
        player.showRemote(playingOn("pc")); idle()
        player.setDeviceVolume(12, 0); idle()
        assertEquals(12, player.deviceVolume)

        // The other device answered with something else (its own limit, say).
        volumes["pc"] = 16_384
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(LibrespotConnect.REMOTE_VOLUME_HOLD_MS + 100))
        assertEquals(4, player.deviceVolume)
    }

    @Test fun soloistsDeviceIsThisPhoneAndKeepsAndroidsVolume() {
        player.showRemote(playingOn("soloist")); idle()

        assertEquals(DeviceInfo.PLAYBACK_TYPE_LOCAL, player.deviceInfo.playbackType)
        assertFalse(player.isCommandAvailable(Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS))
        player.increaseDeviceVolume(0); idle()
        assertEquals(null, sent.poll(300, TimeUnit.MILLISECONDS))
    }

    @Test fun aDeviceWithNoPublishedVolumeKeepsAndroidsVolume() {
        player.showRemote(playingOn("speaker")); idle()
        assertEquals(DeviceInfo.PLAYBACK_TYPE_LOCAL, player.deviceInfo.playbackType)
    }

    @Test fun musicOnThisPhoneAndTheAccountsLastTrackKeepAndroidsVolume() {
        assertEquals(DeviceInfo.PLAYBACK_TYPE_LOCAL, player.deviceInfo.playbackType)

        // The other device let go: its track stays shown (standby), nobody to turn up.
        player.showRemote(playingOn("pc")); idle()
        player.showRemote(null); idle()
        assertEquals(DeviceInfo.PLAYBACK_TYPE_LOCAL, player.deviceInfo.playbackType)
        assertFalse(player.isCommandAvailable(Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS))
    }

    @Test fun queuedVolumeKeysGoOnlyToTheCurrentRouteAndMergeOnThatRoute() {
        val started = java.util.concurrent.CountDownLatch(1)
        val unblock = java.util.concurrent.CountDownLatch(1)
        beforeSend = { id ->
            if (id == "pc") {
                started.countDown()
                unblock.await(5, TimeUnit.SECONDS)
            }
        }
        player.showRemote(playingOn("pc"))
        player.setDeviceVolume(6, 0)
        assertTrue(started.await(5, TimeUnit.SECONDS))
        try {
            player.setDeviceVolume(7, 0)
            player.setDeviceVolume(8, 0)
            player.showRemote(null)
            volumes["speaker"] = 32_768
            player.showRemote(playingOn("speaker"))
            player.setDeviceVolume(10, 0)
            player.setDeviceVolume(11, 0)
        } finally {
            unblock.countDown()
        }
        assertEquals("pc" to LibrespotConnect.remoteVolumeToRaw(6), sent.poll(5, TimeUnit.SECONDS))
        assertEquals("speaker" to LibrespotConnect.remoteVolumeToRaw(11), sent.poll(5, TimeUnit.SECONDS))
        assertEquals(null, sent.poll(300, TimeUnit.MILLISECONDS))
    }

    @Test fun stepsAndRawAgree() {
        assertEquals(0, LibrespotConnect.remoteVolumeToSteps(0))
        assertEquals(16, LibrespotConnect.remoteVolumeToSteps(65_535))
        assertEquals(0, LibrespotConnect.remoteVolumeToRaw(0))
        assertEquals(65_535, LibrespotConnect.remoteVolumeToRaw(16))
        (0..16).forEach { assertEquals(it, LibrespotConnect.remoteVolumeToSteps(LibrespotConnect.remoteVolumeToRaw(it))) }
    }
}
