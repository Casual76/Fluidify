@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.app.Application
import android.os.Looper
import androidx.media3.common.Player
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

/**
 * C18 (from Square a9d42238, e71a746c): a refusal reported by the engine
 * reaches the app once per run, only while a song is waiting to start, and the
 * account-wide one is remembered until a song plays or the account goes.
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
        // The note is the process's, kept in memory: each test starts clean.
        KeyRefusalNotes.forget(RuntimeEnvironment.getApplication())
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
    /** Play pressed, the song not started yet: someone is waiting on it. */
    private fun waiting() { player.play(); idle() }

    @Test fun aRunOfRefusalsIsSaidOnceAndAgainAfterItEnds() {
        waiting()
        refused(1); refused(1); refused(1)
        assertEquals(listOf(false), host.said)
        refused(0)
        refused(1)
        assertEquals(listOf(false, false), host.said)
    }

    @Test fun aRefusalNobodyIsWaitingOnSaysNothing() {
        // Nothing wanted: a download refused on its own.
        refused(1)
        // Music coming out of the speaker: a head start on the next song.
        waiting()
        player.onEvent("playing", tracks[0].uri, 0); idle()
        refused(1); refused(2)
        assertTrue(host.said.isEmpty())
        assertFalse(KeyRefusalNotes.accountRefused(RuntimeEnvironment.getApplication()))
    }

    @Test fun theAccountsRefusalIsSaidEvenMidRunAndRememberedUntilASongPlays() {
        waiting()
        refused(1); refused(2)
        assertEquals(listOf(false, true), host.said)

        // A fresh start: the first refusal already gets the account's words.
        player.release(); idle()
        player = newPlayer()
        waiting()
        refused(1)
        assertEquals(listOf(false, true, true), host.said)

        // A song playing forgets it.
        player.onEvent("playing", tracks[0].uri, 0); idle()
        assertFalse(KeyRefusalNotes.accountRefused(RuntimeEnvironment.getApplication()))
        player.onEvent("stopped", tracks[0].uri, 0); idle()
        refused(0)
        waiting()
        refused(1)
        assertEquals(listOf(false, true, true, false), host.said)
    }

    @Test fun signingOutForgetsTheAccountsRefusal() {
        val app = RuntimeEnvironment.getApplication()
        KeyRefusalNotes.setAccountRefused(app, true)
        assertTrue(KeyRefusalNotes.accountRefused(app))
        KeyRefusalNotes.forget(app)
        assertFalse(KeyRefusalNotes.accountRefused(app))
        waiting()
        refused(1)
        assertEquals(listOf(false), host.said)
    }
}
