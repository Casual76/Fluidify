@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.app.Application
import android.os.Looper
import androidx.media3.common.Player
import dev.lelonio.square.data.SpotifyNetworkPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/**
 * C18 (from Square a9d42238, e71a746c): a refusal reported by the engine
 * reaches the app once per run, and the account-wide one is remembered until a
 * song plays.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = C18KeyRefusedTest.Host::class)
@LooperMode(LooperMode.Mode.PAUSED)
class C18KeyRefusedTest {
    class Host : Application(), CoreHost {
        override val qualityIsAutomatic = false
        val said = mutableListOf<Boolean>()
        override fun onPlaybackRefused(accountWide: Boolean) { said += accountWide }
    }

    private lateinit var player: LibrespotPlayer
    private val host get() = RuntimeEnvironment.getApplication() as Host
    private val tracks = listOf(PlayQueue.Track("spotify:track:c18", "Song", "Artist", durationMs = 60_000, artworkUri = null))

    @Before fun setUp() {
        SpotifyNetworkPolicy.setManual(true)
        player = newPlayer()
    }

    @After fun release() {
        player.release()
        idle()
        SpotifyNetworkPolicy.setManual(false)
        idle()
    }

    private fun newPlayer() = LibrespotPlayer(RuntimeEnvironment.getApplication(), Looper.getMainLooper(), PlayQueue(),
        onSpeedAndPitch = { _, _ -> }, fadeOutThen = { it() }, fadeIn = {},
        onPlaybackActive = {}, onDuckReverb = {},
        loadQueueCommand = { _, _, _, _, _, _, _ -> },
        refreshRemoteState = {}, airPodsPauseCommand = {}, airPodsPlayCommand = {},
        playCommand = {}, pauseCommand = {},
        queueIsAdopted = { false }, nativeQueueSnapshot = { "{}" }).apply {
        shutdownEngineOnRelease = false
        restore(tracks, null, 0, 0, Player.REPEAT_MODE_OFF, null, false, "")
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun refused(what: Long) { player.onEvent("key_refused", "", what); idle() }

    @Test fun aRunOfRefusalsIsSaidOnceAndAgainAfterItEnds() {
        refused(1); refused(1); refused(1)
        assertEquals(listOf(false), host.said)
        refused(0)
        refused(1)
        assertEquals(listOf(false, false), host.said)
    }

    @Test fun theAccountsRefusalIsSaidEvenMidRunAndRememberedUntilASongPlays() {
        refused(1); refused(2)
        assertEquals(listOf(false, true), host.said)

        // A fresh start: the first refusal already gets the account's words.
        player.release(); idle()
        player = newPlayer()
        refused(1)
        assertEquals(listOf(false, true, true), host.said)

        // A song playing forgets it.
        player.release(); idle()
        player = newPlayer()
        player.onEvent("playing", tracks[0].uri, 0); idle()
        refused(1)
        assertEquals(listOf(false, true, true, false), host.said)
    }
}
