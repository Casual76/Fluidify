// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
@LooperMode(LooperMode.Mode.PAUSED)
class SharedAudioFocusTest {
    private val app = RuntimeEnvironment.getApplication()
    private val audio = shadowOf(app.getSystemService(AudioManager::class.java))

    private class Client {
        var pauses = 0
        var resumes = 0
        var ducked = false
        val focus = AudioFocusController(RuntimeEnvironment.getApplication(),
            onPause = { pauses++ }, onResume = { resumes++ }, onDuck = { ducked = it })
    }

    @Test fun threePlayersDoNotTakeFocusFromEachOther() {
        val players = List(3) { Client() }
        try {
            // Robolectric records requests but does not displace the previous Android client.
            // Reproduce the S25's LOSS whenever the listener changes.
            var owner: AudioManager.OnAudioFocusChangeListener? = null
            for (client in players) {
                assertTrue(client.focus.requestFocus())
                val next = audio.lastAudioFocusRequest.listener
                if (owner !== next) owner?.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
                owner = next
            }
            assertEquals(listOf(0, 0, 0), players.map { it.pauses })
            players.take(2).forEach { it.focus.release() }
            assertNull(audio.lastAbandonedAudioFocusRequest)
            owner!!.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            players.last().focus.onPlaybackPaused()
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            assertEquals(listOf(0, 0, 1), players.map { it.resumes })
            players.last().focus.release()
            assertSame(audio.lastAudioFocusRequest.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
        } finally { players.forEach { it.focus.release() } }
    }

    @Test fun aLateLossCannotPauseTheNextGrantEvenWithTheSameController() {
        val player = Client()
        val second = Client()
        try {
            assertTrue(player.focus.requestFocus())
            val before = audio.lastAudioFocusRequest.listener
            player.focus.release()
            assertTrue(player.focus.requestFocus())
            val after = audio.lastAudioFocusRequest.listener
            assertTrue(second.focus.requestFocus())
            assertSame(after, audio.lastAudioFocusRequest.listener)
            before.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
            assertEquals(0, player.pauses + second.pauses)
            assertNotSame(before, after)
            after.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
            assertEquals(2, player.pauses + second.pauses)
        } finally { player.focus.release(); second.focus.release() }
    }

    @Test fun aNewApplicationDoesNotInheritAnOldFocusGrant() {
        val old = Client()
        val freshApp = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
        }
        val fresh = AudioFocusController(freshApp, {}, {}, {})
        try {
            assertTrue(old.focus.requestFocus())
            val before = audio.lastAudioFocusRequest
            assertTrue(fresh.requestFocus())
            assertNotSame(before, audio.lastAudioFocusRequest)
            audio.lastAudioFocusRequest.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
            assertEquals(0, old.pauses)
        } finally { old.focus.release(); fresh.release() }
    }

    @Test fun secondOutputUsesTheExistingGrantAndHonoursDuckingAndTheCall() {
        val source = Client()
        val output = Client()
        try {
            assertTrue(source.focus.requestFocus())
            val owner = audio.lastAudioFocusRequest.listener
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
            audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
            assertTrue(output.focus.requestFocus())
            assertTrue(source.ducked && output.ducked)
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            assertFalse(source.ducked || output.ducked)
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            assertFalse(soloistFocusRequest(output.focus, takeBack = false))
            assertFalse(output.focus.requestFocus())
            source.focus.abandonFocus()
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            assertEquals(0, source.resumes)
            assertEquals(1, output.resumes)
        } finally { source.focus.release(); output.focus.release() }
    }

    @Test fun onlyTheIncomingPlayerResumesIfACallInterruptsTheFade() {
        val source = Client()
        val incoming = Client()
        try {
            assertTrue(source.focus.requestFocus())
            assertTrue(incoming.focus.requestFocus(takeBack = false))
            val owner = audio.lastAudioFocusRequest.listener
            repeat(2) { owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) }
            assertTrue(source.pauses > 0 && incoming.pauses > 0)
            source.focus.onPlaybackPaused()
            incoming.focus.onPlaybackPaused()
            repeat(2) { owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN) }
            assertEquals(0, source.resumes)
            assertEquals(1, incoming.resumes)
        } finally { source.focus.release(); incoming.focus.release() }
    }

    /** A song paused by a call waits for its end. Another player started meanwhile takes its place: paused in
     * its turn, nothing plays any more and Android gets the focus back. */
    @Test fun aPlayDuringACallLeavesNoPausedPlayerHoldingTheFocus() {
        val waiting = Client()
        val started = Client()
        try {
            assertTrue(waiting.focus.requestFocus())
            audio.lastAudioFocusRequest.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            waiting.focus.onPlaybackPaused()
            assertTrue(started.focus.requestFocus())
            assertFalse(waiting.focus.isPlaybackSuppressed || started.focus.isPlaybackSuppressed)
            assertNull(audio.lastAbandonedAudioFocusRequest)
            started.focus.abandonFocus()
            assertSame(audio.lastAudioFocusRequest.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
            assertEquals(0, waiting.resumes)
            // It is not left out: its next play asks again.
            assertTrue(waiting.focus.requestFocus())
            assertNotSame(audio.lastAbandonedAudioFocusRequest, audio.lastAudioFocusRequest.audioFocusRequest)
        } finally { waiting.focus.release(); started.focus.release() }
    }

    /** The outgoing side of a fade is paused by the call and never says so (AirPods' Exo player). */
    @Test fun aPlayerThatDoesNotResumeAfterACallLetsTheFocusGo() {
        val outgoing = Client()
        val incoming = Client()
        try {
            assertTrue(outgoing.focus.requestFocus())
            assertTrue(incoming.focus.requestFocus(takeBack = false))
            val owner = audio.lastAudioFocusRequest.listener
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            assertEquals(listOf(0, 1), listOf(outgoing.resumes, incoming.resumes))
            incoming.focus.abandonFocus()
            assertSame(audio.lastAudioFocusRequest.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
        } finally { outgoing.focus.release(); incoming.focus.release() }
    }

    /** The one to resume is stopped during the call: whoever else it paused is silent too, and nobody plays after it. */
    @Test fun stoppingTheOneToResumeGivesTheFocusBackAfterTheCall() {
        val outgoing = Client()
        val incoming = Client()
        try {
            assertTrue(outgoing.focus.requestFocus())
            assertTrue(incoming.focus.requestFocus(takeBack = false))
            val owner = audio.lastAudioFocusRequest.listener
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            assertTrue(incoming.focus.awaitingResume)
            incoming.focus.release()
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            assertEquals(listOf(0, 0), listOf(outgoing.resumes, incoming.resumes))
            assertSame(audio.lastAudioFocusRequest.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
        } finally { outgoing.focus.release(); incoming.focus.release() }
    }

    @Test fun aCallThatFindsNothingToResumeGivesTheFocusBack() {
        val player = AudioFocusController(app, onPause = {}, onResume = { fail("unexpected resume") }, onDuck = {},
            isPlaybackIntended = { false })
        try {
            assertTrue(player.requestFocus())
            val owner = audio.lastAudioFocusRequest.listener
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            assertSame(audio.lastAudioFocusRequest.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
        } finally { player.release() }
    }

    /** Started while the end of the call is being told around, a player was not paused by it and stays. */
    @Test fun theEndOfACallCannotDropAPlayerStartedMeanwhile() {
        val joined = Client()
        var enter = false
        val outgoing = AudioFocusController(app, onPause = {}, onResume = {}, onDuck = { ducked ->
            if (!ducked && enter) { enter = false; assertTrue(joined.focus.requestFocus()) }
        })
        val incoming = Client()
        try {
            assertTrue(outgoing.requestFocus())
            assertTrue(incoming.focus.requestFocus())
            val owner = audio.lastAudioFocusRequest.listener
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            enter = true
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            assertFalse(enter)
            incoming.focus.release()
            assertNull(audio.lastAbandonedAudioFocusRequest)
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
            assertEquals(1, joined.pauses)
        } finally { outgoing.release(); incoming.focus.release(); joined.focus.release() }
    }

    /** The last of the others leaves while it hears that somebody else took over: the new grant stays. */
    @Test fun theLastPlayerLeavingDuringATakeBackKeepsTheNewGrant() {
        val incoming = Client()
        var leave = false
        lateinit var outgoing: AudioFocusController
        outgoing = AudioFocusController(app, onPause = {}, onResume = {}, onDuck = { ducked ->
            if (!ducked && leave) { leave = false; outgoing.release() }
        })
        try {
            assertTrue(outgoing.requestFocus())
            val owner = audio.lastAudioFocusRequest.listener
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            leave = true
            assertTrue(incoming.focus.requestFocus())
            assertFalse(leave)
            assertNull(audio.lastAbandonedAudioFocusRequest)
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
            assertEquals(1, incoming.pauses)
        } finally { outgoing.release(); incoming.focus.release() }
    }

    /** It plays by itself on the word that the call is over: the automatic resume has nothing left to do. */
    @Test fun aPlayerBackByItselfIsNotResumedASecondTime() {
        var resumes = 0
        var again = false
        lateinit var player: AudioFocusController
        player = AudioFocusController(app, onPause = {}, onResume = { resumes++ }, onDuck = { ducked ->
            if (!ducked && again) { again = false; assertTrue(player.requestFocus()) }
        })
        try {
            assertTrue(player.requestFocus())
            val owner = audio.lastAudioFocusRequest.listener
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            again = true
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            assertFalse(again)
            assertEquals(0, resumes)
            assertNull(audio.lastAbandonedAudioFocusRequest)
            player.abandonFocus()
            assertSame(audio.lastAudioFocusRequest.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
        } finally { player.release() }
    }

    /** Released by somebody who hears that it took over, the newcomer holds nothing. */
    @Test fun aNewcomerReleasedDuringItsTakeBackDoesNotKeepTheGrant() {
        val incoming = Client()
        var cancel = false
        val outgoing = AudioFocusController(app, onPause = {}, onResume = {},
            onDuck = { if (!it && cancel) incoming.focus.release() })
        try {
            assertTrue(outgoing.requestFocus())
            audio.lastAudioFocusRequest.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            cancel = true
            assertFalse(incoming.focus.requestFocus())
            assertSame(audio.lastAudioFocusRequest.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
        } finally { outgoing.release(); incoming.focus.release() }
    }

    /** The engine's echo of a player that has not heard yet that the call is over is refused, and costs it nothing. */
    @Test fun aRefusedEchoDoesNotUseUpTheResume() {
        val resuming = Client()
        var echo = false
        val other = AudioFocusController(app, onPause = {}, onResume = {},
            onDuck = { if (!it && echo) { echo = false; assertFalse(soloistFocusRequest(resuming.focus, false)) } })
        try {
            assertTrue(other.requestFocus())
            assertTrue(resuming.focus.requestFocus())
            val owner = audio.lastAudioFocusRequest.listener
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            echo = true
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            assertFalse(echo)
            assertEquals(1, resuming.resumes)
            resuming.focus.abandonFocus()
            assertSame(audio.lastAudioFocusRequest.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
        } finally { other.release(); resuming.focus.release() }
    }

    /** The listener's own play, before the player has heard that the call is over: it takes the place of the resume. */
    @Test fun aPlayWhileTheEndOfTheCallIsToldIsNotFollowedByAResume() {
        val resuming = Client()
        var play = false
        val other = AudioFocusController(app, onPause = {}, onResume = {},
            onDuck = { if (!it && play) { play = false; assertTrue(resuming.focus.requestFocus()) } })
        try {
            assertTrue(other.requestFocus())
            assertTrue(resuming.focus.requestFocus())
            val owner = audio.lastAudioFocusRequest.listener
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            play = true
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            assertFalse(play)
            assertEquals(0, resuming.resumes)
            assertFalse(resuming.focus.isPlaybackSuppressed)
            assertNull(audio.lastAbandonedAudioFocusRequest)
            resuming.focus.abandonFocus()
            assertSame(audio.lastAudioFocusRequest.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
        } finally { other.release(); resuming.focus.release() }
    }

    @Test fun disconnectDuringACallCancelsResumeForAllOutputs() {
        val players = List(2) { Client() }
        try {
            players.forEach { assertTrue(it.focus.requestFocus()) }
            val owner = audio.lastAudioFocusRequest.listener
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            assertTrue(players.all { it.focus.isPlaybackSuppressed })
            app.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
            shadowOf(Looper.getMainLooper()).idle()
            owner.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            assertTrue(players.all { it.pauses == 2 && it.resumes == 0 })
        } finally { players.forEach { it.focus.release() } }
    }
}
