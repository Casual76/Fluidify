// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import android.app.Application
import dev.lelonio.square.ui.togglePlay
import android.content.Intent
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import dev.lelonio.square.playback.soloist.MemorySoloistKeyStore
import dev.lelonio.square.playback.soloist.PcmPacket
import dev.lelonio.square.playback.soloist.SoloistAudio
import dev.lelonio.square.playback.soloist.SoloistMessages
import dev.lelonio.square.playback.soloist.SoloistAnnouncer
import dev.lelonio.square.playback.soloist.SoloistBuildStore
import dev.lelonio.square.playback.soloist.SoloistChannel
import dev.lelonio.square.playback.soloist.SoloistDiagnostics
import dev.lelonio.square.playback.soloist.SoloistEngine
import dev.lelonio.square.playback.soloist.SoloistFocus
import dev.lelonio.square.playback.soloist.SoloistHost
import dev.lelonio.square.playback.soloist.SoloistPlayRequest
import dev.lelonio.square.playback.soloist.SoloistPlayer
import dev.lelonio.square.playback.soloist.SoloistQueueSender
import dev.lelonio.square.playback.soloist.SoloistProcess
import dev.lelonio.square.playback.soloist.SoloistQuality
import dev.lelonio.square.playback.soloist.SoloistRemotePolicy
import java.io.File
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/**
 * Soloist losing the list it was playing (a restart, or its device taken off
 * the account): the Soloist half of the 14/12 defect, through the real
 * [SoloistPlayer] and in Media3's order (prepare, then play). The review of
 * the fix (docs/piano-4.0/revisioni/AVVIO-ASCOLTO/NEON.md) found the place shown
 * going back to 0:00 at the second word of the loss, and the end of a call
 * taking the music back from a PC that had taken it meanwhile.
 *
 * The rig is SoloistReconnectPlayerTest's: a real [SoloistEngine] on a fake
 * process and socket, and the app's own [AudioFocusController] wired as
 * SoloistLink wires it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
@LooperMode(LooperMode.Mode.PAUSED)
@UnstableApi
@OptIn(ExperimentalCoroutinesApi::class)
class SoloistLostListPlayerTest {
    @get:Rule val folder = TemporaryFolder()

    private val looper: Looper get() = Looper.getMainLooper()
    private fun idle() = shadowOf(looper).idle()

    private inner class Rig(withFocus: Boolean, home: File = folder.newFolder(), musicElsewhere: () -> Boolean = { false }) : AutoCloseable {
        val scope = TestScope()
        private val callbacks = mutableListOf<SocketCallbacks>()
        val sent = mutableListOf<String>()
        var failures = 0
        var allowConnect = true
        var linkTrack = true
        var device: FixtureSoloist? = null
        var failNextPlay = false
        var refusal: String? = "403"
        val log = File(home, "soloist.log")
        /** Soloist's music, while [waitMs] lets the time pass. */
        var pcm: SoloistTestFeed? = null
        /** Connect's picture, when it isn't the device's own at this moment. */
        var picture: (() -> String?)? = null
        /** What happens inside the blocking Connect write. */
        var duringReplace: () -> Unit = {}
        val plays = mutableListOf<SoloistPlayRequest>()
        private val logFinished = CountDownLatch(1)
        val audio = SoloistAudio(RuntimeEnvironment.getApplication())
        val engine: SoloistEngine
        val focus: AudioFocusController?
        val player: SoloistPlayer

        init {
            val build = File(home, "build").apply { writeText("test build") }
            val store = SoloistBuildStore(home)
            store.install(build, SoloistBuildStore.sha256(build), null)
            File(home, "engine.json").writeText("""{"paired":true,"owner":"$OWNER"}""")
            engine = SoloistEngine(
                host = Host(home), keys = MemorySoloistKeyStore(), store = store,
                launcher = { Process() },
                connector = { _, onText, onClosed ->
                    callbacks += SocketCallbacks(onText, onClosed)
                    object : SoloistChannel {
                        override fun send(text: String): Boolean {
                            if (failNextPlay && text == SoloistMessages.play()) {
                                failNextPlay = false
                                return false
                            }
                            if ("add_to_queue" in text) device?.socket(text)
                            return sent.add(text)
                        }
                        override fun close() = Unit
                    }
                },
                announcer = object : SoloistAnnouncer {
                    override fun announce(name: String, port: Int, path: String) = Unit
                    override fun withdraw() = Unit
                },
                strays = { 0 }, diagnostics = SoloistDiagnostics(), scope = scope,
                background = { name, work ->
                    if (name == "soloist-log") kotlin.concurrent.thread(isDaemon = true) {
                        try {
                            work()
                        } finally {
                            logFinished.countDown()
                        }
                    } else work()
                },
            )
            assertTrue(runBlocking { engine.setKey("fixture-key") { true } })
            engine.start()
            scope.runCurrent()
            val timeout = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (engine.status.value.deviceId == null) {
                check(System.nanoTime() < timeout) { "Soloist did not read the test process log" }
                Thread.sleep(5)
            }
            callbacks.single().text(AUTH)
            lateinit var made: SoloistPlayer
            // As SoloistLink.newPlayer: a call pauses Soloist, its end plays it again.
            focus = if (withFocus) AudioFocusController(
                RuntimeEnvironment.getApplication(),
                onPause = { made.pauseForFocusLoss() },
                onResume = { made.resumeAfterFocusLoss() },
                onDuck = {},
                isPlaybackIntended = { made.canResumeAfterFocusLoss },
            ) else null
            made = SoloistPlayer(
                looper, engine, audio = audio,
                sender = object : SoloistQueueSender {
                    override fun linkInternalTrack() = linkTrack
                    override fun refusal() = refusal
                    override fun play(request: SoloistPlayRequest) = plays.add(request) && allowConnect
                    override fun queueForEdit() = picture.let { if (it == null) device?.cluster() else it() }
                    override fun replaceQueue(device: String, body: String): Boolean {
                        duringReplace()
                        return this@Rig.device?.replace(device, body) == true
                    }
                    override fun edit(op: String, uid: String, before: String?) =
                        device?.edit(op, uid, before) == true
                },
                io = scope,
                focus = focus?.let { controller ->
                    object : SoloistFocus {
                        override fun request(takeBack: Boolean): Boolean = soloistFocusRequest(controller, takeBack)
                        override val awaitingResume get() = controller.awaitingResume
                        override fun paused() = controller.onPlaybackPaused()
                        override fun release() = controller.release()
                    }
                },
                musicElsewhere = musicElsewhere,
                onPlayFailed = { failures++ },
            )
            player = made
            settle()
        }

        fun settle() {
            scope.runCurrent()
            idle()
            scope.runCurrent()
        }

        /** Soloist says [json]. */
        fun receive(json: String) = callbacks.last().text(json)

        fun says(json: String) {
            callbacks.last().text(json)
            settle()
        }

        fun disconnect() {
            callbacks.last().close(null)
            settle()
            assertTrue(engine.status.value.reconnecting)
        }

        fun reconnect() {
            scope.advanceTimeBy(501)
            says(AUTH)
            assertFalse(engine.status.value.reconnecting)
        }

        fun holdsFocus(): Boolean = AudioFocusController::class.java.getDeclaredField("holdsFocus")
            .apply { isAccessible = true }.getBoolean(requireNotNull(focus))

        fun focusChange(change: Int) {
            val controller = requireNotNull(focus)
            val request = AudioFocusController::class.java.getDeclaredField("request")
                .apply { isAccessible = true }.get(controller) as AudioFocusRequest
            requireNotNull(org.robolectric.util.ReflectionHelpers.callInstanceMethod<AudioManager.OnAudioFocusChangeListener>(
                request, "getOnAudioFocusChangeListener")).onAudioFocusChange(change)
            settle()
        }

        /** The app's list of three, on the second, played and then paused at 1:35. */
        fun pausedOnTheSecond() {
            player.setMediaItems((0 until 3).map { MediaItem.Builder().setMediaId(track(it)).build() }, 1, 0L)
            settle()
            player.prepare(); player.play()
            settle()
            says(state("playing", track(1), 90_000, 1.0))
            player.pause()
            settle()
            says(state("paused", track(1), 95_000, 0.0))
        }

        override fun close() {
            player.release()
            engine.stop(force = true)
            logFinished.await(5, TimeUnit.SECONDS)
        }
    }

    @Test
    fun theSecondWordOfALossKeepsThePlaceAndPlaySendsTheListFromIt() {
        Rig(withFocus = false).use { r ->
            r.pausedOnTheSecond()
            assertEquals(1, r.plays.size)

            // A new Soloist process: first the song goes, then a state with nothing in it.
            r.says("""{"type":"track_changed","item":null}""")
            assertEquals(95_000L, r.player.currentPosition)
            r.says("""{"type":"playback_state","status":"idle","position":{"position_ms":0,"timestamp_ms":0,"speed":0}}""")
            assertEquals("the bar stays where the music stopped", 95_000L, r.player.currentPosition)
            assertEquals(1, r.player.currentMediaItemIndex)

            r.player.prepare(); r.player.play()
            r.settle()

            val request = r.plays.last()
            assertEquals(2, r.plays.size)
            assertEquals(1, request.index)
            assertEquals(95_000L, request.positionMs)
            assertEquals(3, request.uris.size)
        }
    }

    @Test
    fun aCallResumesSoloistOnceUnlessTheListenerPausedIt() {
        for (explicitPause in listOf(false, true)) Rig(withFocus = true).use { r ->
            r.player.setMediaItem(MediaItem.Builder().setMediaId(track(1)).build())
            r.player.prepare()
            r.player.play()
            r.settle()
            r.says(state("playing", track(1), 30_000, 1.0))
            r.sent.clear()
            r.focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            assertEquals(1, r.sent.count { it == SoloistMessages.pause() })
            r.says("""{"type":"playback_changed","status":"paused"}""")
            if (explicitPause) r.player.pause()
            repeat(2) { r.focusChange(AudioManager.AUDIOFOCUS_GAIN) }
            assertFalse(SoloistMessages.play() in r.sent)
            r.says(state("paused", track(1), 30_000, 0.0))
            assertEquals(if (explicitPause) 0 else 1, r.sent.count { it == SoloistMessages.play() })
        }
    }

    @Test fun aCallDuringReconnectStopsLocalPcmAndPausesAfterAuth() = interrupted(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
    @Test fun permanentLossDuringReconnectCannotBeReversedByAnEcho() = interrupted(AudioManager.AUDIOFOCUS_LOSS)
    @Test fun unplugDuringReconnectCannotBeReversedByAnEcho() = interrupted(null)

    private fun interrupted(loss: Int?) {
        Rig(withFocus = true).use { r ->
            r.says(state("playing", track(1), 30_000, 1.0))
            SoloistTestFeed(r.audio).use { feed ->
                feed.write()
                assertTrue(feed.playing && r.audio.audioWriteRevision > 0)
                val writes = r.audio.audioWriteRevision
                r.sent.clear()
                r.disconnect()
                if (loss != null) r.focusChange(loss) else {
                    RuntimeEnvironment.getApplication().sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
                    r.settle()
                }
                assertFalse("output must stop synchronously", feed.playing)
                feed.send(PcmPacket.Resume)
                feed.send(PcmPacket.Flush)
                feed.send(PcmPacket.Format(44_100, 2, 1))
                feed.write()
                assertFalse(feed.playing || r.audio.state.value.playing)
                assertEquals(writes, r.audio.audioWriteRevision)
                assertTrue(r.sent.isEmpty())
                r.reconnect()
                r.says(state("playing", track(1), 30_050, 1.0))
                assertEquals(1, r.sent.count { it == SoloistMessages.pause() })
                feed.write()
                assertEquals(writes, r.audio.audioWriteRevision)
                r.says("""{"type":"playback_changed","status":"paused"}""")
                repeat(2) { r.focusChange(AudioManager.AUDIOFOCUS_GAIN) }
                val resume = loss == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                r.says(state("paused", track(1), 30_000, 0.0))
                assertEquals(if (resume) 1 else 0, r.sent.count { it == SoloistMessages.play() })
                if (!resume) {
                    feed.write()
                    assertEquals(writes, r.audio.audioWriteRevision)
                    r.player.play()
                    r.settle()
                }
                r.says(state("paused", track(1), 30_000, 0.0))
                r.says(state("playing", track(1), 30_000, 1.0))
                feed.send(PcmPacket.Resume)
                feed.write()
                assertTrue(feed.playing && r.audio.audioWriteRevision > writes)
            }
        }
    }

    private fun items(vararg ids: Int) = ids.map { id ->
        MediaItem.Builder().setMediaId(track(id)).setMediaMetadata(androidx.media3.common.MediaMetadata.Builder()
            .setTitle("Song $id").setArtworkUri(android.net.Uri.parse("content://covers/$id")).build()).build()
    }

    private fun Rig.waitMs(ms: Long) {
        var left = ms
        while (left > 0) {
            val step = if (pcm == null) left else minOf(left, 500)
            pcm?.write()
            shadowOf(looper).idleFor(java.time.Duration.ofMillis(step))
            settle()
            left -= step
        }
    }

    /** [waitMs], for the waits of the command worker too. */
    private fun Rig.waitCommands(ms: Long) = repeat((ms / 250).toInt()) {
        scope.advanceTimeBy(250)
        waitMs(250)
    }

    @Test fun pauseBeforeConnectDispatchRestoresTheWholeSelection() = interruptedStart(false)
    @Test fun focusLossBeforeFirstEchoRestoresTheWholeSelection() = interruptedStart(true)

    private fun interruptedStart(call: Boolean) {
        Rig(withFocus = true).use { r ->
            r.player.setMediaItems(items(1, 2, 3), 1, 12_345)
            r.player.play()
            if (call) {
                r.settle()
                r.focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            } else r.player.pause()
            r.settle()
            r.says(state("playing", track(1), 0, 0.0))
            r.says("""{"type":"playback_state","status":"idle"}""")
            r.waitMs(9_000)
            assertFalse(r.player.playWhenReady)
            assertEquals(0, r.failures)
            assertEquals(1, r.player.currentMediaItemIndex)
            if (call) r.focusChange(AudioManager.AUDIOFOCUS_GAIN) else r.player.play()
            r.settle()
            assertEquals(if (call) 2 else 1, r.plays.size)
            val resumed = r.plays.last()
            assertEquals(listOf(track(1), track(2), track(3)), resumed.uris)
            assertEquals(1, resumed.index)
            assertEquals(12_345L, resumed.positionMs)
        }
    }

    @Test fun staleSmartShuffleAndEmptyReplyCannotHideTheSelection() {
        Rig(withFocus = false).use { r ->
            r.player.setMediaItems(items(1, 2, 3), 1, 12_345)
            r.player.play()
            r.settle()
            r.says("""{"type":"options_changed","options":{"modes":{"context_enhancement":"RECOMMENDATION"}}}""")
            r.says("""{"type":"queue_changed","upcoming":[]}""")
            r.says("""{"type":"playback_state","status":"idle","item":{"uri":""}}""")
            assertEquals(3, r.player.mediaItemCount)
            assertEquals("Song 2", r.player.currentMediaItem?.mediaMetadata?.title)
            assertEquals("content://covers/2", r.player.currentMediaItem?.mediaMetadata?.artworkUri.toString())
            assertEquals(12_345L, r.player.currentPosition)
        }
    }

    @Test fun twoConsecutiveCopiesAdvanceOnceAsTheQueueProgresses() {
        Rig(withFocus = false).use { r ->
            r.player.setMediaItems(items(1, 1, 2))
            r.player.play()
            r.settle()
            val a = state("playing", track(1), 0, 0.0)
            r.says(a)
            val next = """{"uid":"second","source":"queue","item":{"uri":"${track(1)}"}}"""
            val end = """{"uid":"last","source":"queue","item":{"uri":"${track(2)}"}}"""
            r.says("""{"type":"queue_changed","upcoming":[$next,$end]}""")
            r.says(a)
            assertEquals(0, r.player.currentMediaItemIndex)
            repeat(2) {
                r.says("""{"type":"track_changed","item":{"uri":"${track(1)}"}}""")
                r.says("""{"type":"queue_changed","previous":[{"uid":"first","item":{"uri":"${track(1)}"}}],"upcoming":[$end]}""")
                r.says(a)
            }
            assertEquals(1, r.player.currentMediaItemIndex)
            r.says(state("playing", track(2), 0, 0.0))
            assertEquals(2, r.player.currentMediaItemIndex)
        }
    }

    @Test fun aPlaylistCanSkipUnavailableTracksAndBufferForMoreThanEightSeconds() {
        Rig(withFocus = true).use { r ->
            r.player.stageHandover(items(1, 2, 3), 0, 0, "spotify:playlist:mix", false, 0)
            r.player.play()
            r.settle()
            r.says(state("buffering", track(2), 0, 0.0))
            r.waitMs(9_000)
            assertEquals(0, r.failures)
            assertEquals(1, r.player.currentMediaItemIndex)
            r.says(state("playing", track(2), 0, 0.0))
            assertTrue(r.player.isPlaying)
        }
    }

    @Test fun initiallyPausedJumpHasNoPlaybackDeadline() {
        Rig(withFocus = true).use { r ->
            r.pausedOnTheSecond()
            r.player.seekTo(0, 17_000)
            r.settle()
            assertTrue(r.plays.last().paused)
            r.says("""{"type":"playback_state","status":"idle"}""")
            r.waitMs(10_000)
            assertEquals(0, r.failures)
            assertEquals(track(0), r.player.currentMediaItem?.mediaId)
            assertFalse(r.player.playWhenReady)
        }
    }

    @Test fun noStartTimeoutRunsFromDispatch() {
        Rig(withFocus = false).use { r ->
            r.player.setMediaItems(items(1, 2))
            r.player.play()
            shadowOf(looper).idleFor(java.time.Duration.ofSeconds(9))
            assertEquals(0, r.failures)
            r.settle()
            r.waitMs(9_000)
            assertEquals(1, r.failures)
        }
    }

    @Test fun aQueueEditSupersedesTheOldDeadline() {
        Rig(withFocus = false).use { r ->
            r.player.setMediaItems(items(1, 2, 3))
            r.player.play()
            r.settle()
            r.says(state("playing", track(1), 0, 0.0))
            r.player.removeMediaItem(2)
            r.settle()
            r.says("""{"type":"queue_changed","upcoming":[{"source":"queue","item":{"uri":"${track(2)}"}}]}""")
            r.waitMs(10_000)
            assertEquals(0, r.failures)
            assertEquals(2, r.player.mediaItemCount)
        }
    }

    @Test fun contextCopiesOrLateQueueNeverInterruptTheCorrectTrack() {
        Rig(withFocus = true).use { r ->
            r.player.setMediaItems(items(1, 2))
            r.player.play()
            r.settle()
            r.says(state("playing", track(1), 0, 0.0))
            r.says("""{"type":"queue_changed","upcoming":[{"source":"queue","item":{"uri":"${track(2)}"}},{"source":"context","item":{"uri":"${track(1)}"}}]}""")
            r.waitMs(12_000)
            assertEquals(0, r.failures)
            assertTrue(r.player.isPlaying)
        }
    }

    @Test fun anUnsolicitedShortWindowCannotFinishQueueVerification() {
        Rig(withFocus = false).use { r ->
            r.player.setMediaItems(items(1, 2))
            r.player.play()
            r.settle()
            r.says(state("playing", track(1), 0, 0.0))
            r.says("""{"type":"queue_changed","upcoming":[{"source":"queue","item":{"uri":"${track(2)}"}}]}""")
            r.sent.clear()
            r.waitMs(1_200)
            assertTrue(SoloistMessages.getQueue() in r.sent)
        }
    }

    @Test fun theFullUnlinkedPageMustNotBeAppendedAgain() {
        Rig(withFocus = false).use { r ->
            r.linkTrack = false
            r.player.setMediaItems(items(1, 2, 3))
            r.player.play()
            r.linkTrack = true // the worker must still send the original variant
            r.settle()
            val device = FixtureSoloist(acceptUnlinked = true)
            r.device = device
            device.play(SoloistMessages.connectPlay(r.plays.single()))
            r.says(device.snapshot())
            assertFalse(r.sent.any { "add_to_queue" in it })
            assertTrue(device.replacements.isEmpty())
            assertEquals((1..3).map(::track), device.queue)
        }
    }

    @Test fun invalidStartIndexCannotCrashTheCommandWorkerOrMainThread() {
        Rig(withFocus = false).use { r ->
            val command = dev.lelonio.square.playback.soloist.SoloistCommand.Play(
                SoloistPlayRequest(listOf(track(1)), 4, 0L, false),
            )
            // Media3 validates public indices, inject a malformed internal command.
            val send = SoloistPlayer::class.java.getDeclaredMethod(
                "send", List::class.java, Long::class.javaObjectType,
            )
            send.isAccessible = true
            send.invoke(r.player, listOf(command), 1L)
            r.waitMs(9_000)
            assertTrue(r.plays.isEmpty())
            assertEquals(0, r.failures)
        }
    }

    @Test fun repeatAllOfAnInternalHandoverNeverLoopsTheSingleTrack() {
        Rig(withFocus = false).use { r ->
            r.player.stageHandover(items(1, 2, 3), 1, 0, null, false, androidx.media3.common.Player.REPEAT_MODE_ALL)
            r.player.play()
            r.settle()
            assertTrue(r.plays.isEmpty())
            assertEquals(1, r.failures)
        }
    }

    private fun Rig.pauseAt30() {
        says(state("playing", track(1), 30_000, 0.0))
        player.pause()
        says("""{"type":"playback_changed","status":"paused"}""")
        sent.clear()
    }

    @Test fun smallPauseLatencyPreservesTheLocalSeekAnchor() {
        Rig(withFocus = true).use { r ->
            r.pauseAt30()
            r.says(state("paused", track(1), 30_350, 0.0))
            r.player.play()
            r.settle()
            r.says(state("paused", track(1), 30_350, 0.0))
            assertTrue(SoloistMessages.seek(30_000) in r.sent)
        }
    }

    @Test fun aManualPlayReissuesTheQueueToARestartedIdleDevice() {
        Rig(withFocus = true).use { r ->
            r.player.setMediaItems(items(1, 2, 3), 1, 30_000)
            r.player.play()
            r.settle()
            r.says(state("playing", track(2), 30_000, 0.0))
            r.player.pause()
            r.says(state("paused", track(2), 30_000, 0.0))
            r.player.play()
            r.settle()
            r.says("""{"type":"playback_state","status":"idle","is_active":false}""")
            assertEquals(2, r.plays.size)
            assertEquals(listOf(track(1), track(2), track(3)), r.plays.last().uris)
            assertEquals(1, r.plays.last().index)
            assertEquals(30_000L, r.plays.last().positionMs)
        }
    }

    @Test fun aManualPlayStillActsOnAnInactiveSoloist() {
        Rig(withFocus = true).use { r ->
            r.pauseAt30()
            r.player.play()
            r.settle()
            r.says(state("paused", track(1), 30_000, 0.0).dropLast(1) + ""","is_active":false}""")
            assertTrue(r.sent.any { it == SoloistMessages.play() || it == SoloistMessages.play(track(1)) })
        }
    }

    @Test fun aPlayingDeviceThatIgnoresSeekCannotStayMutedForAMinute() {
        Rig(withFocus = true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pauseAt30()
                r.player.play()
                r.settle()
                r.says(state("paused", track(1), 30_000, 0.0))
                r.says(state("playing", track(1), 44_000, 1.0))
                val writes = r.audio.audioWriteRevision
                feed.write()
                assertEquals(writes, r.audio.audioWriteRevision)
                r.waitMs(3_100)
                r.says(state("playing", track(1), 47_100, 1.0))
                feed.write()
                assertTrue(r.audio.audioWriteRevision > writes)
            }
        }
    }

    @Test fun granularChangeBetweenResumeCheckAndSendRearmsTheSameChannel() {
        Rig(withFocus = true).use { r ->
            r.pauseAt30()
            r.player.play()
            r.settle()
            r.receive(state("paused", track(1), 30_000, 0.0))
            idle() // main queued the seek, the command worker hasn't run
            r.receive("""{"type":"track_changed","item":{"uri":"${track(1)}"}}""")
            r.settle()
            r.waitMs(600)
            r.says(state("paused", track(1), 30_000, 0.0))
            assertEquals(1, r.sent.count { it == SoloistMessages.play() })
        }
    }

    @Test fun disconnectWithoutPcmGivesBackFocusUntilPlaybackIsConfirmed() {
        Rig(withFocus = true).use { r ->
            r.player.setMediaItem(MediaItem.Builder().setMediaId(track(1)).build())
            r.player.play()
            r.settle()
            assertTrue(r.holdsFocus())
            r.disconnect()
            assertFalse(r.holdsFocus())
            r.reconnect()
            r.says("""{"type":"queue_changed","upcoming":[]}""")
            assertFalse(r.holdsFocus())
            r.says(state("playing", track(1), 0L, 0.0))
            assertTrue(r.holdsFocus())
        }
    }

    @Test fun aLongListRefillsInPlaybackOrderWithoutDroppingTheLocalTimeline() {
        Rig(withFocus = false).use { r ->
            val songs = List(120, ::track)
            val device = FixtureSoloist()
            r.device = device
            r.player.setMediaItems(songs.map { MediaItem.Builder().setMediaId(it).build() })
            r.player.play()
            r.settle()
            device.play(SoloistMessages.connectPlay(r.plays.single()))
            r.says(device.snapshot())
            r.waitMs(1_100)
            assertEquals(songs.take(79), device.queue)
            repeat(40) {
                r.says(device.advance())
                r.says(device.window())
            }
            r.waitMs(1_100)
            assertEquals(40, r.player.currentMediaItemIndex)
            assertEquals(songs.take(118), device.queue)
            repeat(39) {
                r.says(device.advance())
                r.says(device.window())
            }
            r.waitMs(1_100)
            assertEquals(songs, device.queue)
            assertEquals(3, device.replacements.size)
            assertEquals(songs.size, r.player.mediaItemCount)
        }
    }

    @Test fun clusterAdvancingToTheSecondCopyBeforeTheSocketCannotReinsertIt() {
        Rig(withFocus = false).use { r ->
            val device = FixtureSoloist()
            r.device = device
            r.player.setMediaItems(items(1, 1, 2))
            r.player.play()
            r.settle()
            device.play(SoloistMessages.connectPlay(r.plays.single()))
            r.says(device.snapshot())
            r.says(device.window())
            val second = device.advance()
            repeat(4) { r.waitMs(1_000) }
            assertEquals(1, device.replacements.size)
            r.says(second)
            r.says(device.window())
            assertEquals(1, r.player.currentMediaItemIndex)
            assertEquals(listOf(track(1), track(1), track(2)), device.queue)
        }
    }

    /** Independent model of the selected suffix and the user's FIFO. The
     * fixture only sees wire commands. Check each prefix, including restart
     * and the state that would be handed back on process death. */
    @Test fun seededSelectionsAndInterruptions() {
        val seed = 0x525600
        repeat(16) { round ->
            val trace = mutableListOf<String>()
            val random = kotlin.random.Random(seed + round)
            val delays = kotlin.random.Random((seed + round) xor 0xECE)
            try {
                Rig(true).use { r ->
                    var id = 100
                    val d = FixtureSoloist(rewriteUids = round % 2 == 0, checkRevision = round % 4 < 2,
                        keepUserQueue = round % 8 < 4)
                    r.device = d
                    val users = mutableListOf<Int>()
                    var songs = emptyList<Int>()
                    var index = 0
                    var current = 0
                    var playlist = false

                    fun choose(context: Boolean) {
                        playlist = context
                        songs = List(6) { ++id }
                        index = random.nextInt(3)
                        current = songs[index]
                        trace += "play($current,playlist=$playlist)"
                        val contextUri = if (playlist) "spotify:playlist:test" else null
                        r.player.stageHandover(items(*songs.toIntArray()), index, 0, contextUri, false, 0)
                        r.player.play()
                        r.deliver()
                    }

                    fun checkState(dead: Boolean = false) {
                        val suffix = (listOf(current) + users + songs.drop(index + 1)).map(::track)
                        assertEquals(track(current), d.uri)
                        assertEquals(track(current), r.player.currentMediaItem?.mediaId)
                        assertEquals(suffix.drop(1), d.future)
                        val back = requireNotNull(r.player.handover())
                        assertEquals(suffix, back.items.drop(back.index).map { it.mediaId })
                        assertEquals(if (dead) 1 else 0, r.failures)
                        if (dead) assertTrue(r.player.playbackRequested) else assertTrue(r.player.playWhenReady)
                        assertTrue(d.targets.all { it == d.device })
                    }

                    choose(random.nextBoolean())
                    SoloistTestFeed(r.audio).use { feed ->
                        repeat(12 + random.nextInt(12)) {
                            val stale = d.window()
                            d.delayed = delays.nextInt(4) == 0
                            when (random.nextInt(10)) {
                                0, 1 -> choose(random.nextBoolean())
                                2 -> {
                                    trace += "phone"
                                    users += ++id
                                    r.addManual(id)
                                }
                                3 -> {
                                    trace += "pc"
                                    users += ++id
                                    d.enqueue(track(id))
                                    r.says(d.window())
                                }
                                4 -> if (users.isNotEmpty() || index < songs.lastIndex) {
                                    trace += "next"
                                    current = if (users.isNotEmpty()) users.removeAt(0) else songs[++index]
                                    val count = r.plays.size
                                    r.sent.clear()
                                    r.player.seekToNextMediaItem()
                                    r.settle()
                                    if (count != r.plays.size) r.deliver() else {
                                        assertTrue(SoloistMessages.skipNext() in r.sent)
                                        r.says(d.advance())
                                        r.says(d.window())
                                    }
                                }
                                5 -> if (index > 0 && current == songs[index]) {
                                    trace += "previous"
                                    current = songs[--index]
                                    val count = r.plays.size
                                    r.sent.clear()
                                    r.player.seekToPreviousMediaItem()
                                    r.settle()
                                    if (count != r.plays.size) r.deliver() else {
                                        assertTrue(SoloistMessages.skipPrevious() in r.sent)
                                        r.says(d.socket(SoloistMessages.skipPrevious()))
                                        r.says(d.window())
                                    }
                                }
                                6 -> if (users.isNotEmpty() || !playlist && songs.lastIndex > index) {
                                    trace += "remove"
                                    val at = r.player.currentMediaItemIndex + 1
                                    if (users.isNotEmpty()) users.removeAt(0)
                                    else songs = songs.toMutableList().apply { removeAt(index + 1) }
                                    r.player.removeMediaItem(at)
                                    r.settle()
                                }
                                7, 8 -> {
                                    val call = random.nextBoolean()
                                    trace += if (call) "focus" else "pause"
                                    if (call) r.focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) else r.player.pause()
                                    r.says(state("paused", track(current), 0, 0.0))
                                    assertFalse(r.player.playWhenReady)
                                    if (call) r.focusChange(AudioManager.AUDIOFOCUS_GAIN) else r.player.play()
                                    r.settle()
                                    r.says(state("paused", track(current), 0, 0.0))
                                    r.says(d.snapshot())
                                }
                                else -> {
                                    trace += "delay"
                                    r.waitMs(random.nextLong(1, 1_500))
                                    r.says(stale)
                                }
                            }
                            val beforeWrite = r.audio.audioWriteRevision
                            feed.write()
                            assertTrue("PCM missing", r.audio.audioWriteRevision > beforeWrite)
                            if (d.delayed) {
                                trace += "late edit"
                                r.waitMs(delays.nextLong(1, 1_500))
                                d.flush()
                                d.delayed = false
                                r.says(d.window())
                                r.says(stale)
                                r.waitMs(1_100)
                            }
                            r.waitMs(100)
                            checkState()
                        }
                        trace += "death"
                        r.engine.stop(force = true)
                        r.settle()
                        assertFalse(r.engine.status.value.running)
                        checkState(dead = true)
                    }
                }
            } catch (failure: Throwable) {
                throw AssertionError("seed=${seed + round} trace=$trace", failure)
            }
        }
    }

    @Test fun previousAfterAManualTrackDoesNotEnqueueItAgain() {
        Rig(false).use { r ->
            val d = FixtureSoloist()
            r.device = d
            r.player.stageHandover(items(1, 2, 3), 0, 0, "spotify:playlist:test", false, 0)
            r.player.play()
            r.deliver()
            r.addManual(9)
            r.says(d.advance())
            r.says(d.advance())
            assertEquals(track(2), d.uri)
            r.player.seekToPreviousMediaItem()
            r.deliver()
            assertEquals((1..3).map(::track), d.queue)
            assertEquals((1..3).map(::track), r.player.handover()?.items?.map { it.mediaId })
        }
    }

    @Test fun failedConnectCannotPlayABareUriWithInheritedOptions() {
        Rig(false).use { r ->
            r.allowConnect = false
            r.player.stageHandover(items(1, 2, 3), 1, 123, "spotify:playlist:test", false, 0)
            r.player.play()
            r.settle()
            assertFalse(SoloistMessages.play(track(2)) in r.sent)
            assertEquals(1, r.failures)
            assertEquals(123L, r.player.currentPosition)
        }
    }

    @Test fun aPcAdditionObservedDuringAnUncheckedWriteCannotBeLost() {
        for (check in listOf(false, true)) Rig(false).use { r ->
            val d = FixtureSoloist(delayed = true, checkRevision = check, rewriteUids = true)
            r.device = d
            r.player.setMediaItems(items(1, 2, 3))
            r.player.play()
            r.deliver()
            d.enqueue(track(9))
            r.says(d.window())
            r.waitMs(1_100)
            d.flush()
            d.delayed = false
            r.says(d.window())
            repeat(6) { r.waitMs(1_000) }
            val expected = listOf(1, 9, 2, 3).map(::track)
            assertEquals(expected, r.player.handover()?.items?.map { it.mediaId })
            // Overwritten or lost, the device's queue lacks one of the two. The app's has both.
            assertEquals("check=$check", 1, r.failures)
            assertTrue(r.player.playbackRequested)
        }
    }

    @Test fun lateDirectEchoCannotReplaceANewerConfirmedPlay() {
        Rig(true).use { r ->
            r.player.setMediaItems(items(1, 2, 3))
            r.player.play()
            r.settle()
            r.player.setMediaItems(items(4, 5))
            r.settle()
            r.says(state("playing", track(4), 123, 0.0))
            SoloistTestFeed(r.audio).use { it.write() }
            r.says(state("playing", track(1), 0, 0.0))
            assertEquals(track(4), r.player.currentMediaItem?.mediaId)
            assertEquals(listOf(4, 5).map(::track), r.player.handover()?.items?.map { it.mediaId })
        }
    }

    @Test fun aManualResumeWithNoAnswerReturnsThePausedPosition() {
        Rig(true).use { r ->
            r.player.setMediaItems(items(1, 2))
            r.player.play()
            r.settle()
            r.pauseAt30()
            r.player.play()
            r.settle()
            r.waitMs(7_000)
            assertEquals(1, r.failures)
            assertEquals(30_000L, r.player.currentPosition)
            assertTrue(r.player.playbackRequested)
        }
    }

    @Test fun previousCarriesBothPendingAdditionsInTheHandback() {
        Rig(false).use { r ->
            val d = FixtureSoloist()
            r.device = d
            r.player.setMediaItems(items(1, 2, 3), 1, 0)
            r.player.play()
            r.deliver()
            d.enqueue(track(7))
            r.says(d.window())
            r.addManual(8)
            r.player.seekToPreviousMediaItem()
            r.deliver()
            val expected = listOf(1, 7, 8, 2, 3).map(::track)
            assertEquals(expected, d.queue)
            assertEquals(expected, r.player.handover()?.items?.map { it.mediaId })
        }
    }

    @Test fun identicalPcAndPhoneRequestsAreTwoOccurrencesEvenBeforeTheBroadcast() {
        Rig(false).use { r ->
            val d = FixtureSoloist(rewriteUids = true)
            r.device = d
            r.player.setMediaItems(items(1, 2))
            r.player.play()
            r.deliver()
            d.enqueue(track(9))
            r.addManual(9)
            assertEquals(listOf(1, 9, 9, 2).map(::track), d.queue)
            r.player.setMediaItems(items(3, 4))
            r.deliver()
            assertEquals(listOf(3, 9, 9, 4).map(::track), d.queue)
        }
    }

    @Test fun playbackEchoWithoutPcmAfterResumeAlsoHasADeadline() {
        Rig(true).use { r ->
            r.player.setMediaItems(items(1, 2))
            r.player.play()
            r.settle()
            r.pauseAt30()
            r.player.play()
            r.settle()
            r.says(state("paused", track(1), 30_000, 0.0))
            r.says(state("playing", track(1), 30_000, 1.0))
            r.waitMs(31_000)
            assertEquals(1, r.failures)
            assertEquals(30_000L, r.player.currentPosition)
        }
    }

    @Test fun anUnconfirmedManualNextCannotBecomeADuplicateAfterRestart() {
        Rig(false).use { r ->
            val d = FixtureSoloist(rewriteUids = true)
            r.device = d
            r.player.setMediaItems(items(1, 2, 3))
            r.player.play()
            r.deliver()
            r.addManual(9)
            r.player.setMediaItems(items(4, 5))
            r.settle()
            r.player.seekToNextMediaItem()
            r.settle()
            r.deliver()
            assertEquals(listOf(9, 5).map(::track), d.queue)
            assertEquals(track(9), r.player.currentMediaItem?.mediaId)
        }
    }

    /** The song after the one that was heard; if nothing was heard yet, the chosen one. */
    @Test fun aPlaylistNeverAdoptsAResidualSearchTrackDuringCleanup() {
        for (heard in listOf(true, false)) Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                val d = FixtureSoloist()
                r.device = d
                r.player.setMediaItems(items(1, 2, 3))
                r.player.play()
                r.deliver()
                d.delayed = true
                r.player.stageHandover(items(4, 5, 6), 0, 0, "spotify:playlist:test", false, 0)
                r.player.play()
                r.deliver()
                if (heard) r.pcm = feed
                r.waitMs(3_000)
                assertEquals(0, r.failures)
                r.says(d.advance())
                assertEquals(1, r.failures)
                assertEquals(track(if (heard) 5 else 4), r.player.currentMediaItem?.mediaId)
                assertEquals(0L, r.player.currentPosition)
                assertTrue(r.player.playbackRequested)
            }
        }
    }

    @Test fun restartedAppRecognizesTheReturnedUidsAndPreservesTheManualCopy() {
        val home = folder.newFolder()
        val d = FixtureSoloist(rewriteUids = true)
        Rig(false, home).use { r ->
            r.device = d
            r.player.setMediaItems(items(1, 2, 3))
            r.player.play()
            r.deliver()
        }
        d.enqueue(track(2))
        Rig(false, home).use { r ->
            r.device = d
            r.player.stageHandover(items(4, 5), 0, 0, "spotify:playlist:test", false, 0)
            r.player.play()
            r.deliver()
            assertEquals(listOf(4, 2, 5).map(::track), d.queue)
        }
    }

    @Test fun anIgnoredCommandDoesNotDisableTheNextProcess() {
        val home = folder.newFolder()
        val d = FixtureSoloist(setQueue = FixtureSoloist.SetQueue.IGNORE)
        Rig(false, home).use { r ->
            r.device = d
            r.player.setMediaItems(items(1, 2, 3))
            r.player.play()
            r.deliver()
            repeat(6) { r.waitMs(1_000) }
            assertEquals(1, r.failures)
        }
        d.setQueue = FixtureSoloist.SetQueue.ACCEPT
        Rig(false, home).use { r ->
            r.device = d
            r.player.setMediaItems(items(4, 5))
            r.player.play()
            r.deliver()
            assertEquals(listOf(4, 5).map(::track), d.queue)
        }
    }

    private fun Rig.deliver() {
        settle()
        val fixture = requireNotNull(device)
        sent.clear()
        fixture.start(SoloistMessages.connectPlay(plays.last()), ::says)
        settle()
    }

    private fun Rig.addManual(id: Int) {
        val metadata = androidx.media3.common.MediaMetadata.Builder().setTitle("Queued $id")
            .setExtras(android.os.Bundle().apply { putBoolean(dev.lelonio.square.ui.EXTRA_PLAY_NEXT, true) }).build()
        player.addMediaItem(MediaItem.Builder().setMediaId(track(id)).setMediaMetadata(metadata).build())
        settle()
    }

    @Test fun rewrittenOccurrencesAreLearnedEvenBeforeTheNextPlay() {
        for (revision in listOf(false, true)) Rig(false).use { r ->
            val d = FixtureSoloist(rewriteUids = true, checkRevision = revision)
            r.device = d
            r.player.setMediaItems(items(1, 2, 2))
            r.player.play()
            r.deliver()
            repeat(5) { r.waitMs(1_000) }
            assertEquals(1, d.replacements.size)
            assertEquals(listOf(1, 2, 2).map(::track), d.queue)
            d.enqueue(track(2))
            r.player.setMediaItems(items(3, 4))
            r.deliver()
            assertEquals(listOf(3, 2, 4).map(::track), d.queue)
            r.player.stageHandover(items(5, 6), 0, 0, "spotify:playlist:mix", false, 0)
            r.player.play()
            r.deliver()
            assertEquals(listOf(5, 2, 6).map(::track), d.queue)
        }
    }

    @Test fun manualRowsSurviveSearchAndMixAndAreConsumedExactlyOnce() {
        for (context in listOf(null, "spotify:album:record")) Rig(false).use { r ->
            val d = FixtureSoloist(rewriteUids = true)
            r.device = d
            r.player.stageHandover(items(1, 2, 3), 0, 0, context, false, 0)
            r.player.play()
            r.deliver()
            r.addManual(9)
            r.waitMs(1_000)
            assertEquals(track(9), r.player.getMediaItemAt(1).mediaId)
            d.enqueue(track(7))
            r.says(d.window())
            r.waitMs(1_000)
            assertEquals(listOf(1, 9, 7, 2, 3).map(::track), d.queue)
            r.player.seekToNextMediaItem()
            r.settle()
            assertTrue(SoloistMessages.skipNext() in r.sent)
            r.says(d.advance())
            r.says(d.window())
            assertEquals(track(9), r.player.currentMediaItem?.mediaId)
            r.player.stageHandover(items(5, 6), 0, 0, "spotify:playlist:mix", false, 0)
            r.player.play()
            r.deliver()
            assertEquals(listOf(5, 7, 6).map(::track), d.queue)
            assertEquals(listOf(5, 7, 6).map(::track), r.player.handover()?.items?.map { it.mediaId })
        }
    }

    @Test fun aPhoneAdditionBeforeTheFirstEchoSurvivesAChangeOfList() {
        Rig(false).use { r ->
            val d = FixtureSoloist()
            r.device = d
            r.player.setMediaItems(items(1, 2, 3))
            r.player.play()
            r.addManual(9)
            r.deliver()
            assertEquals(listOf(1, 9, 2, 3).map(::track), d.queue)
            r.player.setMediaItems(items(4, 5))
            r.deliver()
            assertEquals(listOf(4, 9, 5).map(::track), d.queue)
        }
    }

    @Test fun idleAndImmediateNextCannotPlayTheOldSearchInTheMix() {
        Rig(false).use { r ->
            val d = FixtureSoloist(checkRevision = false)
            r.device = d
            r.player.setMediaItems(items(1, 2, 3))
            r.player.play()
            r.deliver()
            d.delayed = true
            r.player.stageHandover(items(5, 6, 7), 0, 0, "spotify:playlist:mix", false, 0)
            r.player.play()
            r.settle()
            r.says(state("playing", track(1), 0, 0.0))
            r.deliver()
            assertEquals(track(5), r.player.currentMediaItem?.mediaId)
            r.player.seekToNextMediaItem()
            r.settle()
            assertFalse(SoloistMessages.skipNext() in r.sent)
            assertEquals(track(6), r.player.currentMediaItem?.mediaId)
            d.flush()
            assertFalse(d.queue.contains(track(2)))
        }
    }

    @Test fun noDestructiveReplacementOfAPossiblyTruncatedSnapshot() {
        Rig(false).use { r ->
            val d = FixtureSoloist()
            r.device = d
            r.player.setMediaItems(items(1, 2))
            r.player.play()
            r.settle()
            d.play(SoloistMessages.connectPlay(r.plays.single()))
            repeat(81) { d.enqueue(track(100 + it)) }
            r.says(d.snapshot())
            r.waitMs(2_000)
            assertTrue(d.replacements.isEmpty())
            assertEquals(track(180), d.queue.last())
            // The rest may be out of sight, so this list goes to librespot, whole.
            assertEquals(1, r.failures)
            assertTrue(r.player.playbackRequested)
            assertEquals(track(1), r.player.handover()?.items?.first()?.mediaId)
            assertEquals(track(2), r.player.handover()?.items?.last()?.mediaId)
            r.player.setMediaItems(items(3))
            r.player.play()
            r.settle()
            assertEquals("a full queue says nothing about the protocol", 2, r.plays.size)
        }
    }

    @Test fun longTailLeavesRoomForThePcAndTheNextSelectionKeepsIt() {
        Rig(false).use { r ->
            val d = FixtureSoloist()
            r.device = d
            r.player.setMediaItems(items(*(0..119).toList().toIntArray()))
            r.player.play()
            r.deliver()
            d.enqueue(track(150))
            r.player.setMediaItems(items(4, 5))
            r.deliver()
            assertEquals(listOf(4, 150, 5).map(::track), d.queue)
        }
    }

    @Test fun anUnsupportedReplacementReturnsTheWholeListAndIsNotTriedAgain() {
        for (mode in listOf(FixtureSoloist.SetQueue.REJECT, FixtureSoloist.SetQueue.IGNORE)) Rig(false).use { r ->
            val d = FixtureSoloist(setQueue = mode)
            r.device = d
            r.player.setMediaItems(items(1, 2, 3), 0, 7_000)
            r.player.play()
            r.deliver()
            repeat(10) { r.waitMs(1_000) }
            assertEquals(mode.name, 1, r.failures)
            assertEquals(listOf(1, 2, 3).map(::track), r.player.handover()?.items?.map { it.mediaId })
            assertEquals(1, d.replacements.size)
            r.player.setMediaItems(items(4, 5))
            r.player.play()
            r.settle()
            assertEquals(2, r.failures)
            assertEquals(1, r.plays.size)
        }
    }

    @Test fun everyPlaylistHasItsOwnDeadlineEvenAfterAudioAndAnEdit() {
        for (status in listOf("idle", "buffering", "playing")) Rig(true).use { r ->
            r.player.setMediaItems(items(1))
            r.player.play()
            r.settle()
            r.says(state("playing", track(1), 0, 1.0))
            SoloistTestFeed(r.audio).use { it.write() }
            r.player.stageHandover(items(4, 5, 6), 0, 12_345, "spotify:playlist:mix", false, 0)
            r.player.play()
            r.settle()
            r.device = FixtureSoloist().apply { play(SoloistMessages.connectPlay(r.plays.last())) }
            r.says(if (status == "idle") """{"type":"playback_state","status":"idle"}"""
                else state(status, track(4), 144_652, 0.0))
            if (status == "playing") r.says(requireNotNull(r.device).window())
            r.player.removeMediaItem(2)
            r.waitMs(29_000)
            assertEquals(0, r.failures)
            r.waitMs(1_100)
            assertEquals(status, 1, r.failures)
            assertEquals(12_345L, r.player.currentPosition)
            assertEquals(2, r.player.mediaItemCount)
        }
    }

    @Test fun anInactiveLocalRendererCanResumeAfterACall() {
        Rig(true).use { r ->
            r.callWithNoSocket()
            r.reconnect()
            r.says(state("paused", track(1), 30_000, 0.0).dropLast(1) + ""","is_active":false}""")
            assertEquals(1, r.sent.count { it == SoloistMessages.play() })
        }
    }

    @Test fun aSilentResumeReleasesFocusOnDisconnect() {
        Rig(true).use { r ->
            r.pauseAt30()
            r.player.play()
            r.settle()
            assertTrue(r.holdsFocus())
            r.disconnect()
            assertFalse(r.holdsFocus())
        }
    }

    @Test fun aTransferredQueueRestartsAtItsPlaceWhenTheRendererIsEmpty() {
        Rig(true).use { r ->
            r.says(state("playing", track(1), 30_000, 0.0))
            r.says("""{"type":"queue_changed","upcoming":[{"source":"context","item":{"uri":"${track(2)}"}}]}""")
            r.player.pause()
            r.says(state("paused", track(1), 30_000, 0.0))
            r.player.play()
            r.settle()
            r.says("""{"type":"playback_state","status":"idle","is_active":false}""")
            val restart = r.plays.single()
            assertEquals(30_000L, restart.positionMs)
            assertEquals(listOf(track(1), track(2)), restart.uris)
        }
    }

    @Test fun aQueueEditKeepsTheOriginalPlayDeadline() {
        Rig(withFocus = false).use { r ->
            r.player.setMediaItems(items(1, 2, 3))
            r.player.play()
            r.settle()
            r.player.removeMediaItem(2)
            r.waitMs(9_000)
            assertEquals(1, r.failures)
            assertEquals(2, r.player.mediaItemCount)
        }
    }

    @Test fun delayedEditIsNeverRepeatedDespiteOutOfOrderReplies() {
        Rig(withFocus = true).use { r ->
            val device = FixtureSoloist(contextCopies = 3, delayed = true)
            r.device = device
            val songs = (0 until 50).map(::track)
            r.player.setMediaItems(songs.map { MediaItem.Builder().setMediaId(it).build() })
            r.player.play()
            r.settle()
            device.play(SoloistMessages.connectPlay(r.plays.single()))
            device.replies += device.window()
            r.says(device.snapshot())
            assertEquals(1, device.replacements.size)
            r.waitMs(1_100)
            assertEquals(1, device.replacements.size)
            assertEquals(List(3) { songs.first() }, device.queue)
            repeat(2) { r.waitMs(1_000) }
            assertEquals(0, r.failures)
            device.flush()
            assertEquals(songs, device.queue)
            device.replies += device.window(0)
            device.replies += device.window(10)
            device.replies.asReversed().forEach(r::says)
            val attempts = device.replacements.size
            repeat(12) { r.waitMs(1_000) }
            assertEquals(attempts, device.replacements.size)
            assertEquals(0, r.failures)
            assertTrue(r.player.isPlaying)
        }
    }

    @Test fun simulatedSocketAcceptsLateAddsAndCanRefuseAnAdd() {
        val device = FixtureSoloist(contextCopies = 3, delayed = true, rejections = 1)
        device.play(SoloistMessages.connectPlay(SoloistPlayRequest(listOf(track(0)), 0, 0, false)))
        assertTrue(device.socket(SoloistMessages.addToQueue(track(1))).contains("error"))
        device.socket(SoloistMessages.addToQueue(track(2)))
        assertEquals(List(3) { track(0) }, device.queue)
        device.flush()
        assertEquals(listOf(track(0), track(2), track(0), track(0)), device.queue)
        val rows = org.json.JSONObject(device.window()).getJSONArray("upcoming")
        assertEquals("queue", rows.getJSONObject(0).getString("source"))
        assertEquals("context", rows.getJSONObject(1).getString("source"))
    }

    @Test fun queueReplacementWaitsForTheRightDeviceAndKeepsAManualDuplicate() {
        Rig(withFocus = false).use { r ->
            val device = FixtureSoloist()
            r.device = device
            r.player.setMediaItems(items(1, 2, 2))
            r.player.play()
            r.settle()
            device.play(SoloistMessages.connectPlay(r.plays.single()))
            device.enqueue(track(2))
            device.visibleDevice = "pc"
            r.says(device.snapshot())
            assertTrue(device.replacements.isEmpty())
            device.visibleDevice = device.device
            r.waitMs(1_000)
            val next = org.json.JSONObject(device.cluster()).getJSONArray("next_tracks")
            assertEquals(3, next.length())
            assertEquals(3, (0 until 3).map { next.getJSONObject(it).getString("uid") }.distinct().size)
            assertEquals(listOf(track(1), track(2), track(2), track(2)), device.queue)
            r.player.removeMediaItem(2)
            r.settle()
            assertEquals(listOf(track(1), track(2), track(2)), device.queue)
            r.player.seekToNextMediaItem()
            r.settle()
            assertTrue(SoloistMessages.skipNext() in r.sent)
            r.says(device.advance())
            r.says(device.window())
            assertEquals(track(2), device.uri)
            assertEquals(listOf(track(2)), device.future)
        }
    }

    @Test fun anOlderPlayCannotChargeItsDeadlineToALaterCommand() {
        Rig(withFocus = false).use { r ->
            r.player.setMediaItems(items(1, 2, 3))
            r.player.play()
            r.settle()
            r.waitMs(7_500)
            r.player.seekToNextMediaItem()
            r.settle()
            r.waitMs(1_000)
            assertEquals(0, r.failures)
            r.says(state("playing", track(2), 0, 0.0))
            r.waitMs(10_000)
            assertEquals(0, r.failures)
            assertEquals(1, r.player.currentMediaItemIndex)
        }
    }

    @Test fun s25InheritedRepeatAndPersistentQueueReproduceTheTwoPlaysAndDirtyMix() {
        val songs = (1..8).map(::track)
        val device = FixtureSoloist(repeatContext = true, shuffle = true)
        fun play(index: Int, context: String? = null) {
            val body = org.json.JSONObject(SoloistMessages.connectPlay(
                SoloistPlayRequest(songs, index, 0, false, context),
            ))
            body.getJSONObject("command").getJSONObject("options").remove("player_options_override")
            device.play(body.toString())
        }
        fun window(limit: Int = 10, fill: Boolean = true) =
            (SoloistMessages.parse(device.window(limit, fill)) as dev.lelonio.square.playback.soloist.SoloistEvent.QueueChanged)
                .upcoming.map { it.item?.uri }
        play(4)
        assertEquals(List(3) { track(5) }, window())
        songs.drop(5).forEach { device.socket(SoloistMessages.addToQueue(it)) }
        assertEquals(songs.drop(5), window(fill = false))
        assertEquals(songs.drop(5) + List(7) { track(5) }, window())
        play(1)
        assertEquals(songs.drop(5), window(fill = false))
        songs.drop(2).forEach { device.socket(SoloistMessages.addToQueue(it)) }
        assertEquals(songs.drop(5) + songs.drop(2) + track(2), window())
        assertEquals(80, window(0).size)
        play(0, "spotify:playlist:mix")
        device.advance()
        assertEquals(track(6), device.uri)
    }

    @Test fun s25TwoSearchPlaysThenMixHaveNoResidualRowsEvenWithoutAnInterveningAck() {
        Rig(withFocus = true).use { r ->
            val songs = items(1, 2, 3, 4, 5, 6, 7, 8)
            val device = FixtureSoloist(repeatContext = true, shuffle = true)
            r.device = device
            fun dispatch() {
                r.settle()
                device.play(SoloistMessages.connectPlay(r.plays.last()))
                r.says("""{"type":"track_changed","item":{"uri":"${device.uri}"}}""")
                r.says(device.window())
                r.says(device.snapshot())
            }
            r.player.setMediaItems(songs, 4, 0)
            r.player.play()
            dispatch()
            assertEquals((5..8).map(::track), device.queue)
            r.says(device.advance())
            assertEquals(track(6), device.uri)
            r.player.setMediaItems(songs, 1, 0)
            dispatch()
            assertEquals((2..8).map(::track), device.queue)
            val mix = List(50) { MediaItem.Builder().setMediaId(track(100 + it)).build() }
            r.player.stageHandover(mix, 0, 0, "spotify:playlist:mix", false, 0)
            r.player.play()
            dispatch()
            assertEquals(mix.map { it.mediaId }, device.queue)
            r.says(device.advance())
            r.waitMs(9_000)
            assertEquals(track(101), device.uri)
            assertEquals(1, r.player.currentMediaItemIndex)
            assertEquals(0, r.failures)
        }
    }

    @Test fun s25NewInternalPlayExplicitlyDisablesInheritedRepeatAndShuffle() {
        Rig(withFocus = false).use { r ->
            val songs = (1..8).map(::track)
            val device = FixtureSoloist(repeatContext = true, repeatTrack = true, shuffle = true)
            r.device = device
            r.player.setMediaItems(items(1, 2, 3, 4, 5, 6, 7, 8), 4, 0)
            r.player.play()
            r.settle()
            device.play(SoloistMessages.connectPlay(r.plays.single()))
            assertFalse(device.repeatContext || device.repeatTrack || device.shuffle)
            r.says(device.snapshot())
            assertEquals(songs.drop(4), device.queue)
            repeat(3) { r.says(device.advance()) }
            assertEquals(track(8), device.uri)
            device.advance()
            assertEquals(null, device.uri)
        }
    }

    @Test fun previousSecondSelectionAndPlaylistReplaceOnlyOurQueueRows() {
        for (keep in listOf(true, false)) for (copies in listOf(1, 3)) {
            Rig(withFocus = false).use { r ->
                val device = FixtureSoloist(keepUserQueue = keep, contextCopies = copies)
                r.device = device
                fun deliver() {
                    r.settle()
                    device.play(SoloistMessages.connectPlay(r.plays.last()))
                    r.sent.clear()
                    r.says(device.snapshot())
                    // The rig has already passed on the additions.
                    r.sent.toList().filterNot { "add_to_queue" in it }.forEach { r.says(device.socket(it)) }
                }
                r.player.setMediaItems(items(1, 2, 3, 4), 1, 0)
                r.player.play()
                deliver()
                device.enqueue(track(9))
                r.player.seekToPreviousMediaItem()
                deliver()
                val manual = listOf(track(9))
                assertEquals(listOf(track(1)) + manual + listOf(track(2), track(3), track(4)), device.queue)
                r.player.setMediaItems(items(1, 2, 3, 4), 2, 0)
                deliver()
                assertEquals(listOf(track(3)) + manual + track(4), device.queue)
                r.player.stageHandover(items(5, 6), 0, 0, "spotify:playlist:mix", false, 0)
                r.player.play()
                deliver()
                assertEquals(listOf(track(5)) + manual + track(6), device.queue)
            }
        }
    }

    @Test fun internalListQueuesOnlyTheFollowingSongsAndAdvancesOnTheDevice() {
        for (index in listOf(0, 20)) Rig(withFocus = true).use { r ->
            val songs = List(30) { if (it == 20) track(2) else track(it) }
            val items = songs.map { MediaItem.Builder().setMediaId(it).build() }
            r.player.setMediaItems(items, index, 12_345)
            r.player.play()
            r.settle()
            val request = r.plays.single()
            // Replay both old wire formats. The old linked page loses the
            // other songs even though Connect accepted the Play.
            val old = org.json.JSONObject(SoloistMessages.connectPlay(request, false))
            val context = old.getJSONObject("command").getJSONObject("context")
            context.put("uri", songs[index]).put("url", "context://${songs[index]}")
            val device = FixtureSoloist(contextCopies = 3)
            r.device = device
            device.play(old.toString())
            assertEquals(List(3) { songs[index] }, device.queue)
            device.play(SoloistMessages.connectPlay(request, false))
            assertTrue(device.queue.isEmpty() && device.uri == null)
            device.play(SoloistMessages.connectPlay(request))
            assertEquals(songs[index], device.uri)
            assertEquals(12_345L, device.positionMs)
            r.sent.clear()
            r.says("""{"type":"playback_state","status":"idle"}""")
            assertEquals(songs[index], r.player.currentMediaItem?.mediaId)
            assertTrue(r.sent.isEmpty())
            r.says(device.snapshot())
            r.says(device.snapshot())
            assertEquals(listOf(SoloistMessages.getQueue()), r.sent)
            r.sent.toList().forEach { r.says(device.socket(it)) }
            r.waitMs(1_100)
            assertEquals(1, device.replacements.size)
            assertEquals(songs.drop(index), device.queue)
            assertEquals(index, r.player.handover()?.index)
            assertEquals(30, r.player.mediaItemCount)
            for (next in index + 1 until songs.size) {
                r.says(device.advance())
                assertEquals(next, r.player.currentMediaItemIndex)
                assertEquals(songs[next], r.player.currentMediaItem?.mediaId)
            }
        }
    }

    @Test fun actualToggleStopsAnAudiblePlayBeforeFirstEchoDuringReconnect() {
        Rig(withFocus = true).use { r ->
            r.player.setMediaItem(MediaItem.Builder().setMediaId(track(1)).build())
            r.player.togglePlay()
            r.settle()
            SoloistTestFeed(r.audio).use { feed ->
                feed.write()
                r.disconnect()
                assertTrue(feed.playing && r.player.playWhenReady)
                r.player.togglePlay()
                assertFalse(feed.playing || r.player.playWhenReady || r.holdsFocus())
                r.reconnect()
                assertEquals(1, r.sent.count { it == SoloistMessages.pause() })
            }
        }
    }

    @Test fun gainQueriesStateAfterGranularTrackChangeEvenOnTheSameSocket() {
        Rig(withFocus = true).use { r ->
            r.says(state("playing", track(1), 30_000, 0.0))
            r.says("""{"type":"track_changed","item":{"uri":"${track(2)}"}}""")
            r.focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            r.sent.clear()
            r.focusChange(AudioManager.AUDIOFOCUS_GAIN)
            assertEquals(listOf(SoloistMessages.getState()), r.sent)
            r.says(state("paused", track(2), 8_000, 0.0))
            assertEquals(1, r.sent.count { it == SoloistMessages.play() })
            assertFalse(SoloistMessages.seek(0) in r.sent)
        }
    }

    @Test fun manualPlayDoesNotSeekToAnUnknownOrRemotelyChangedPosition() {
        for (unknown in listOf(true, false)) Rig(withFocus = true).use { r ->
            r.says(if (unknown) """{"type":"playback_state","status":"playing","item":{"uri":"${track(1)}"}}"""
                else state("playing", track(1), 30_000, 0.0))
            r.player.pause()
            r.says("""{"type":"playback_changed","status":"paused"}""")
            if (!unknown) r.says(state("paused", track(1), 77_000, 0.0))
            r.sent.clear()
            r.player.play()
            r.settle()
            assertEquals(listOf(SoloistMessages.play()), r.sent)
        }
    }

    @Test fun manualPlayDoesNotExposeOldPcmDuringSeekOrBeforeConfirmation() {
        Rig(withFocus = true).use { r ->
            r.says(state("playing", track(1), 30_000, 0.0))
            SoloistTestFeed(r.audio).use { feed ->
                feed.write()
                r.player.pause()
                r.says("""{"type":"playback_changed","status":"paused"}""")
                val writes = r.audio.audioWriteRevision
                r.player.play()
                feed.write()
                r.settle()
                r.says(state("paused", track(1), 44_000, 0.0))
                assertTrue(SoloistMessages.seek(30_000) in r.sent)
                r.says("""{"type":"command_result","command":"play"}""")
                r.says(state("playing", track(1), 44_000, 1.0))
                feed.write()
                assertEquals(writes, r.audio.audioWriteRevision)
                r.says(state("playing", track(1), 30_010, 1.0))
                feed.write()
                assertTrue(feed.playing && r.audio.audioWriteRevision > writes)
            }
        }
    }

    @Test fun newSocketConfirmsDeliveredPlayWithoutAnotherSeek() {
        Rig(withFocus = true).use { r ->
            r.callWithNoSocket()
            r.reconnect()
            r.says(state("paused", track(1), 33_000, 0.0))
            r.disconnect()
            r.reconnect()
            r.says(state("playing", track(1), 30_200, 1.0))
            assertTrue(r.player.isPlaying)
            assertEquals(1, r.sent.count { it == SoloistMessages.play() })
            assertEquals(1, r.sent.count { it == SoloistMessages.seek(30_000) })
        }
    }

    @Test fun socketAcceptsPlayThenDropsBeforeDeliveryAndWeRetryOnce() {
        Rig(withFocus = true).use { r ->
            r.callWithNoSocket()
            r.reconnect()
            r.says(state("paused", track(1), 33_000, 0.0))
            assertEquals(1, r.sent.count { it == SoloistMessages.play() })
            r.disconnect()
            r.reconnect()
            assertFalse(r.player.isPlaying)
            r.says(state("paused", track(1), 33_000, 0.0))
            r.says(state("playing", track(1), 30_010, 1.0))
            assertTrue(r.player.isPlaying)
            r.disconnect()
            r.reconnect()
            r.says(state("playing", track(1), 30_200, 1.0))
            assertEquals(2, r.sent.count { it == SoloistMessages.play() })
        }
    }

    @Test fun aSecondDisconnectBeforeThePauseEchoRetriesOnTheNewSocketOnly() {
        Rig(withFocus = true).use { r ->
            r.says(state("playing", track(1), 30_000, 1.0))
            r.sent.clear()
            r.focusChange(AudioManager.AUDIOFOCUS_LOSS)
            assertEquals(1, r.sent.count { it == SoloistMessages.pause() })
            r.disconnect()
            r.reconnect()
            assertEquals(2, r.sent.count { it == SoloistMessages.pause() })
            r.says("""{"type":"playback_changed","status":"paused"}""")
            r.disconnect()
            r.reconnect()
            assertEquals(2, r.sent.count { it == SoloistMessages.pause() })
            assertFalse(SoloistMessages.play() in r.sent)
        }
    }

    @Test fun releaseEvenDuringReconnectClosesPcmAndStopsWatchingTheProcess() {
        for (disconnected in listOf(false, true)) Rig(withFocus = true).use { r ->
            r.says(state("playing", track(1), 30_000, 1.0))
            SoloistTestFeed(r.audio).use { feed ->
                feed.write()
                assertTrue(feed.playing && r.holdsFocus())
                if (disconnected) r.disconnect()
                r.player.release()
                assertFalse(r.holdsFocus() || feed.playing)
                if (disconnected) r.reconnect()
                r.says(state("playing", track(2), 0, 1.0))
                feed.write()
                assertFalse(r.holdsFocus() || feed.playing)
            }
        }
    }

    @Test fun manualPauseWhileWaitingForFreshStateRevokesTheResume() {
        Rig(withFocus = true).use { r ->
            r.callWithNoSocket()
            r.player.pause()
            r.reconnect()
            r.says(state("playing", track(1), 33_000, 1.0))
            assertFalse(r.player.isPlaying || r.holdsFocus())
            assertEquals(1, r.sent.count { it == SoloistMessages.pause() })
            assertFalse(SoloistMessages.play() in r.sent)
        }
    }

    @Test fun disconnectBeforeManualPauseIsSent() = manualPause(disconnectBeforeSend = true)
    @Test fun disconnectBeforeManualPauseIsAcknowledged() = manualPause(disconnectBeforeSend = false)

    private fun manualPause(disconnectBeforeSend: Boolean) {
        Rig(withFocus = true).use { r ->
            r.says(state("playing", track(1), 30_000, 1.0))
            SoloistTestFeed(r.audio).use { feed ->
                feed.write()
                assertTrue(feed.playing)
                r.sent.clear()
                r.player.pause()
                val stoppedImmediately = !feed.playing
                if (!disconnectBeforeSend) r.settle()
                r.disconnect()
                val first = if (disconnectBeforeSend) 0 else 1
                assertEquals(first, r.sent.count { it == SoloistMessages.pause() })
                r.reconnect()
                r.says(state("playing", track(1), 34_000, 1.0))
                assertEquals(first + 1, r.sent.count { it == SoloistMessages.pause() })
                assertTrue("pause must stop PCM before returning", stoppedImmediately)
                r.says("""{"type":"playback_changed","status":"paused"}""")
                r.focusChange(AudioManager.AUDIOFOCUS_GAIN)
                feed.write()
                assertFalse(feed.playing || r.holdsFocus() || r.player.playWhenReady)
                assertFalse(SoloistMessages.play() in r.sent)
            }
        }
    }

    private fun Rig.callWithNoSocket() {
        says(state("playing", track(1), 30_000, 0.0))
        sent.clear()
        disconnect()
        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        focusChange(AudioManager.AUDIOFOCUS_GAIN)
    }

    @Test fun aCallEndingBeforeReconnectWaitsForTheSongOnTheNewSocket() {
        Rig(withFocus = true).use { r ->
            r.callWithNoSocket()
            r.reconnect()
            assertFalse("auth alone is not a playback state", SoloistMessages.play() in r.sent)
            assertFalse("no obsolete pause", SoloistMessages.pause() in r.sent)
            r.says(state("paused", track(1), 40_000, 0.0))
            r.says(state("playing", track(1), 30_050, 1.0))
            assertEquals(1, r.sent.count { it == SoloistMessages.play() })
        }
    }

    @Test fun reconnectNeverResumesAnotherSongOrDevice() {
        for (case in listOf("pc", "other track")) {
            var pc = false
            Rig(withFocus = true, musicElsewhere = { pc }).use { r ->
                r.callWithNoSocket()
                pc = case == "pc"
                r.reconnect()
                val item = if (case == "other track") track(2) else track(1)
                r.says(state("paused", item, 0, 0.0).dropLast(1) + ""","is_active":false}""")
                assertFalse(case, SoloistMessages.play() in r.sent)
                assertFalse(r.holdsFocus())
            }
        }
    }

    @Test fun aFailedPlayDoesNotConsumeTheResumeOnTheNextConnection() {
        Rig(withFocus = true).use { r ->
            r.callWithNoSocket()
            r.failNextPlay = true
            r.reconnect()
            r.says(state("paused", track(1), 45_000, 0.0))
            r.settle()
            assertTrue(r.engine.status.value.reconnecting)
            r.reconnect()
            r.says(state("paused", track(1), 45_000, 0.0))
            assertEquals(1, r.sent.count { it == SoloistMessages.play() })
        }
    }

    @Test fun resumeSeeksToTheLastHeardPositionBeforePlaying() {
        Rig(withFocus = true).use { r ->
            r.callWithNoSocket()
            r.reconnect()
            r.says(state("paused", track(1), 40_000, 0.0))
            assertEquals(listOf(SoloistMessages.seek(30_000), SoloistMessages.play(), SoloistMessages.getState()), r.sent.takeLast(3))
        }
    }

    @Test fun aReconnectAfterOneMinuteCannotResume() {
        Rig(withFocus = true).use { r ->
            r.callWithNoSocket()
            shadowOf(looper).idleFor(java.time.Duration.ofSeconds(61))
            r.reconnect()
            r.says(state("paused", track(1), 30_000, 0.0))
            assertFalse(SoloistMessages.play() in r.sent)
            assertFalse(r.holdsFocus())
        }
    }

    @Test
    fun aTrialSharesTheInterruptionButLeavesTheResumeToTheSource() {
        var resumes = 0
        val source = AudioFocusController(RuntimeEnvironment.getApplication(), {}, { resumes++ }, {})
        try {
            assertTrue(source.requestFocus())
            Rig(withFocus = true).use { r ->
                val items = listOf(MediaItem.Builder().setMediaId(track(1)).build())
                r.player.stageHandover(items, 0, 0, null, false, androidx.media3.common.Player.REPEAT_MODE_OFF)
                r.player.startHandover { !source.isPlaybackSuppressed }
                r.settle()
                r.says(state("playing", track(1), 0, 1.0))
                assertTrue(r.holdsFocus())
                r.sent.clear()
                r.focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
                assertTrue(SoloistMessages.pause() in r.sent)
                r.says("""{"type":"playback_changed","status":"paused"}""")
                assertFalse(r.player.takeHandoverFocus())
                r.focusChange(AudioManager.AUDIOFOCUS_GAIN)
                assertEquals(1, resumes)
                assertFalse(SoloistMessages.play() in r.sent)
            }
        } finally { source.release() }
    }

    @Test
    fun theEndOfACallDoesNotTakeTheMusicBackFromAPcThatTookIt() {
        Rig(withFocus = true).use { r ->
            r.player.setMediaItems((0 until 3).map { MediaItem.Builder().setMediaId(track(it)).build() }, 1, 0L)
            r.settle()
            r.player.prepare(); r.player.play()
            r.settle()
            r.says(state("playing", track(1), 30_000, 1.0))
            assertEquals(1, r.plays.size)

            // A call: Soloist is paused, to be played again when it ends.
            r.focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            r.says("""{"type":"playback_changed","status":"paused"}""")
            // Meanwhile the PC takes the music: Soloist holds nothing.
            r.says("""{"type":"track_changed","item":null}""")
            r.says("""{"type":"playback_state","status":"idle"}""")

            r.focusChange(AudioManager.AUDIOFOCUS_GAIN)

            assertEquals("no list sent again over the PC: ${r.plays}", 1, r.plays.size)
        }
    }

    // Second review (NEON-2.md): Soloist says only that the song went, with no
    // idle before it. The button stayed on pause, and the focus, given back at
    // the loss, was not asked for again when Soloist played a song after: it
    // played over calls and on through an unplugged headset.
    @Test fun anEmptyEchoAfterPlayingWithoutAudioDoesNotCancelRecovery() {
        Rig(true).use { r ->
            r.player.stageHandover(items(1, 2), 0, 12_345, "spotify:playlist:test", false, 0)
            r.player.play()
            r.settle()
            r.says(state("playing", track(1), 144_652, 0.0))
            r.says("""{"type":"track_changed","item":null}""")
            r.says("""{"type":"playback_state","status":"idle"}""")
            r.waitMs(30_100)
            assertEquals(1, r.failures)
            assertEquals(12_345L, r.player.handover()?.positionMs)
            assertTrue(r.player.playbackRequested)
        }
    }

    @Test
    fun aLossWithNoIdleShowsPlayAndTheNextSongAsksForTheFocus() {
        Rig(withFocus = true).use { r ->
            r.player.setMediaItems((0 until 3).map { MediaItem.Builder().setMediaId(track(it)).build() }, 1, 0L)
            r.settle()
            r.player.prepare(); r.player.play()
            r.settle()
            r.says(state("playing", track(1), 30_000, 1.0))
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                r.waitMs(3_000)
                r.pcm = null
            }
            assertTrue(r.holdsFocus())

            r.says("""{"type":"track_changed","item":null}""")
            assertFalse("the button goes back to play", r.player.playWhenReady)
            assertFalse("the focus is given back", r.holdsFocus())

            // Soloist plays a song again by its own word (a PC pressing play on it).
            r.says(state("playing", track(2), 0, 1.0))
            assertTrue(r.player.playWhenReady)
            assertTrue("Soloist plays with the focus", r.holdsFocus())
        }
    }

    // Second review: in the second and a half before the service puts
    // librespot back in front, a play (headset, car, notification) sent the
    // list Soloist had lost over a PC that had taken the music. The live
    // cluster is asked first: nothing goes, and no focus is taken for it.
    @Test
    fun aPlayAfterALossWithAnotherDeviceActiveSendsNothing() {
        var pc = true
        Rig(withFocus = true, musicElsewhere = { pc }).use { r ->
            r.pausedOnTheSecond()
            r.says("""{"type":"track_changed","item":null}""")
            r.says("""{"type":"playback_state","status":"idle"}""")

            r.player.prepare(); r.player.play()
            r.settle()
            assertEquals("no list sent over the PC: ${r.plays}", 1, r.plays.size)
            assertFalse(r.player.playWhenReady)
            assertFalse("no focus taken for it", r.holdsFocus())

            // Nobody else on the account: the play sends the list.
            pc = false
            r.player.play()
            r.settle()
            assertEquals(2, r.plays.size)
        }
    }

    // ---------------------------------------------------------------- giro 7

    private fun Rig.playlist(ids: IntRange, index: Int = 0, repeat: Int = 0) =
        playlist(ids.toList(), index, repeat)

    private fun Rig.playlist(ids: List<Int>, index: Int = 0, repeat: Int = 0) {
        player.stageHandover(items(*ids.toIntArray()), index, 0, "spotify:playlist:test", false, repeat)
        player.play()
        deliver()
    }

    private fun Rig.search(vararg ids: Int) {
        player.setMediaItems(items(*ids))
        player.play()
        deliver()
    }

    /** Librespot's own state, as Soloist repeats it when it isn't the device in use. */
    private fun echo(id: Int) = state("playing", track(id), 60_000, 1.0).dropLast(1) + ""","is_active":false}"""

    /** Tomorrow's reading on the phone: each answer to `set_queue` leaves its own lines. */
    @Test fun theLogTellsTheFourAnswersApart() {
        val answers = mapOf(
            "accepted" to FixtureSoloist(),
            "rewritten" to FixtureSoloist(rewriteUids = true),
            "ignored" to FixtureSoloist(setQueue = FixtureSoloist.SetQueue.IGNORE),
            "refused" to FixtureSoloist(setQueue = FixtureSoloist.SetQueue.REJECT),
        )
        for ((answer, fixture) in answers) Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                r.device = fixture
                r.search(1, 2, 3)
                r.says(fixture.window())
                r.waitMs(9_000)
                val lines = r.log.readLines().filter { " S2 " in it }
                val text = lines.joinToString("\n").also { println("[$answer]\n$it") }
                fun said(part: String) = assertTrue("$answer: $part\n$text", lines.any { part in it })
                fun silent(part: String) = assertFalse("$answer: $part\n$text", part in text)
                val ours = lines.filter { "ours=" in it && "queue read" in it }
                said("queue read connect=0 ws=")
                said("set_queue sending ours=2 manual=0 rows=2")
                assertEquals("one write only\n$text", 1, lines.count { "set_queue sending" in it })
                when (answer) {
                    "accepted", "rewritten" -> {
                        said("set_queue delivery=accepted ms=")
                        val uid = if (answer == "accepted") "same" else "qN"
                        assertTrue(text, Regex("connect=2 ws=-?\\d+ last=queue owned=2 ours=2/2 uid=$uid:2 " +
                            "provider=queue:2 is_queued=true:2 revision=changed after_ms=\\d+").containsMatchIn(ours.last()))
                        said(if (answer == "accepted") "queue confirmed ours=2 manual=0" else "queue confirmed rewritten ours=2")
                        silent("leaving Soloist")
                    }
                    "ignored" -> {
                        said("set_queue delivery=accepted ms=")
                        assertTrue(text, "ours=0/2 uid=none provider=none is_queued=none revision=same" in ours.last())
                        silent("queue confirmed")
                        said("leaving Soloist reason=\"set_queue ignored\" to=librespot")
                    }
                    else -> {
                        said("set_queue delivery=refused ms=")
                        said(" reason=403")
                        silent("queue confirmed")
                        said("leaving Soloist reason=\"set_queue refused\" to=librespot")
                    }
                }
                assertTrue(text, lines.count { "leaving Soloist" in it } <= 1)
                for (secret in listOf("spotify:", "lost1", "lost2", "Song ", "fluidify-s2", fixture.device)) silent(secret)
            }
        }
    }

    /** As [seededSelectionsAndInterruptions], on what the reviews of round 6
     * found uncovered: lists past Connect's window, Repeat all, an old song
     * still sounding, hurried gestures, Connect silent, librespot repeated. */
    @Test fun seededLongListsAndFalseStarts() {
        val covered = mutableSetOf<String>()
        repeat(24) { round ->
            val random = kotlin.random.Random(0x525700 + round)
            val trace = mutableListOf<String>()
            try {
                Rig(true).use { r -> SoloistTestFeed(r.audio).use { feed ->
                    val d = FixtureSoloist(rewriteUids = round % 2 == 0)
                    r.device = d
                    r.pcm = feed
                    var id = 1_000
                    var songs = emptyList<Int>()
                    var index = 0
                    var cycles = false
                    var playlist = false
                    var user: Int? = null
                    var failures = 0
                    val users = mutableListOf<Int>()
                    fun current() = user ?: songs[index]

                    /** The gesture alone: what the device says comes later. */
                    fun choose(kind: Int = random.nextInt(4), last: Boolean = true) {
                        songs = List(when (kind) { 0, 1 -> 3 + random.nextInt(4); 2 -> 120; else -> 5 }) { ++id }
                        playlist = kind > 0
                        cycles = kind == 3
                        user = null
                        index = random.nextInt(minOf(if (last) songs.size else songs.lastIndex, 100))
                        trace += "${listOf("search", "playlist", "long", "cycle")[kind]}(${songs.first()}, $index)"
                        r.player.stageHandover(items(*songs.toIntArray()), index, 0,
                            if (playlist) "spotify:playlist:test" else null, false,
                            if (cycles) androidx.media3.common.Player.REPEAT_MODE_ALL else 0)
                        r.player.play()
                        r.settle()
                    }

                    fun check() {
                        val rest = if (cycles) List(songs.size) { songs[(index + 1 + it) % songs.size] } else songs.drop(index + 1)
                        val expected = (users + rest).map(::track)
                        assertEquals("failures", failures, r.failures)
                        assertEquals(track(current()), r.player.currentMediaItem?.mediaId)
                        val back = requireNotNull(r.player.handover())
                        assertEquals(track(current()), back.items[back.index].mediaId)
                        val shown = back.items.drop(back.index + 1).map { it.mediaId }
                        val last = if (cycles) users.size + songs.lastIndex - index else expected.size
                        assertEquals(expected.take(last), shown.take(last))
                        assertTrue(r.player.playbackRequested)
                    }

                    fun checkDevice() {
                        check()
                        val rest = if (cycles) List(songs.size) { songs[(index + 1 + it) % songs.size] } else songs.drop(index + 1)
                        val rows = org.json.JSONObject(d.cluster()).getJSONArray("next_tracks")
                        val next = List(rows.length()) { rows.getJSONObject(it).getString("uri") }
                        val expected = (users + rest).map(::track).take(70)
                        assertEquals(track(current()), d.uri)
                        assertEquals(expected, next.take(expected.size))
                        if (!cycles && expected.size < 70) assertEquals(expected, next)
                    }

                    fun moved() {
                        if (users.isNotEmpty()) user = users.removeAt(0) else {
                            user = null
                            index = (index + 1) % songs.size
                        }
                    }
                    fun canMove() = users.isNotEmpty() || cycles || index < songs.lastIndex

                    choose()
                    r.deliver()
                    r.waitMs(8_000)
                    checkDevice()
                    repeat(8 + random.nextInt(6)) {
                        val action = listOf("select", "hurry", "old samples", "no picture", "librespot",
                            "phone", "pc", "next", "advance", "early stop", "early pause", "late picture",
                            "late answer")[random.nextInt(13)]
                        trace += action
                        covered += action + if (cycles) " cycle" else if (songs.size > 80) " long" else ""
                        when (action) {
                            "select" -> { choose(); r.deliver() }
                            "hurry" -> {
                                // The answers to the first gesture come after the second.
                                choose()
                                val first = SoloistMessages.connectPlay(r.plays.last())
                                choose()
                                d.start(first, r::says)
                                r.deliver()
                            }
                            "old samples" -> {
                                choose()
                                feed.write()
                                d.play(SoloistMessages.connectPlay(r.plays.last()))
                                r.says(d.snapshot())
                                feed.write()
                                r.pcm = null
                                r.waitMs(33_000)
                                failures++
                                check()
                                r.pcm = feed
                                choose()
                                r.deliver()
                            }
                            "no picture" -> {
                                d.visibleDevice = "pc"
                                choose(kind = 0, last = false)
                                r.deliver()
                                r.waitMs(26_000)
                                failures++
                                check()
                                d.visibleDevice = d.device
                                choose()
                                r.deliver()
                            }
                            "librespot" -> {
                                val before = current()
                                choose()
                                r.says(echo(before))
                                r.says(echo(songs[(index + 1) % songs.size]))
                                check()
                                r.deliver()
                            }
                            "early stop" -> {
                                choose()
                                r.pcm = null
                                r.deliver()
                                r.pcm = feed
                                r.waitMs(1_500)
                                r.pcm = null
                                r.says(stops.values.random(random))
                                r.waitMs(35_000)
                                assertEquals("failures", failures, r.failures)
                                assertFalse("silence shown as music", r.player.playbackRequested)
                                r.pcm = feed
                                choose()
                                r.deliver()
                            }
                            "early pause" -> {
                                choose()
                                r.deliver()
                                r.pcm = null
                                r.says(state("paused", track(current()), 0, 0.0))
                                r.waitMs(35_000)
                                assertFalse("the PC's pause", r.player.playbackRequested)
                                r.pcm = feed
                                r.says(d.snapshot())
                            }
                            "late picture" -> {
                                if (users.isEmpty()) {
                                    users += ++id
                                    r.addManual(id)
                                    r.waitMs(8_000)
                                }
                                val old = d.cluster()
                                r.picture = { old }
                                moved()
                                r.says(d.advance())
                                r.says(d.window())
                                choose()
                                r.deliver()
                                r.picture = null
                            }
                            "late answer" -> {
                                d.delayed = true
                                choose(kind = 0, last = false)
                                r.deliver()
                                choose()
                                r.waitCommands(1_000)
                                d.flush()
                                d.delayed = false
                                r.waitCommands(500)
                                r.deliver()
                            }
                            "phone" -> { users += ++id; r.addManual(id) }
                            "pc" -> { users += ++id; d.enqueue(track(id)); r.says(d.window()) }
                            "next" -> if (canMove()) {
                                val count = r.plays.size
                                r.sent.clear()
                                r.player.seekToNextMediaItem()
                                r.settle()
                                moved()
                                if (count != r.plays.size) r.deliver() else {
                                    assertTrue(SoloistMessages.skipNext() in r.sent)
                                    r.says(d.advance())
                                    r.says(d.window())
                                }
                            }
                            "advance" -> if (canMove()) {
                                moved()
                                r.says(d.advance())
                                r.says(d.window())
                            }
                        }
                        r.waitMs(8_000)
                        checkDevice()
                    }
                } }
            } catch (failure: Throwable) {
                throw AssertionError("round=$round trace=$trace", failure)
            }
        }
        for (case in listOf("phone long", "phone cycle", "next cycle", "old samples", "hurry", "no picture", "librespot",
            "early stop", "early pause", "late picture", "late answer"))
            assertTrue("$case in $covered", covered.any { it.startsWith(case) })
    }

    @Test fun anAdditionToALongOrRepeatingPlaylistStaysOnSoloist() {
        for (repeat in listOf(0, androidx.media3.common.Player.REPEAT_MODE_ALL)) Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                val d = FixtureSoloist()
                r.device = d
                r.playlist(if (repeat == 0) 1..120 else 1..5, repeat = repeat)
                r.waitMs(3_000)
                assertEquals(80, org.json.JSONObject(d.cluster()).getJSONArray("next_tracks").length())
                r.addManual(200)
                r.says(d.window())
                r.waitMs(8_000)
                assertEquals(0, r.failures)
                assertEquals(track(200), d.future.first())
                assertEquals(track(200), r.player.getMediaItemAt(1).mediaId)
                r.player.removeMediaItem(1)
                r.settle()
                r.waitMs(6_500)
                assertEquals(0, r.failures)
                assertFalse(track(200) in d.future)
                r.says(d.advance())
                assertEquals(track(2), r.player.currentMediaItem?.mediaId)
                // Nor does it close the door to the searches that follow.
                // With Repeat all they are librespot's.
                if (repeat == 0) {
                    r.search(300, 301)
                    assertEquals(listOf(300, 301).map(::track), d.queue)
                    assertEquals(0, r.failures)
                }
            }
        }
    }

    @Test fun aLongPlaylistAfterASearchIsCleanedWithoutLeavingSoloist() {
        for (repeat in listOf(0, androidx.media3.common.Player.REPEAT_MODE_ALL)) Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                val d = FixtureSoloist(rewriteUids = true)
                r.device = d
                r.search(301, 302, 303)
                r.playlist(1..120, repeat = repeat)
                r.waitMs(8_000)
                assertEquals(0, r.failures)
                assertEquals((2..79).map(::track), d.future.take(78))
                r.says(d.advance())
                r.says(d.advance())
                assertEquals(track(3), r.player.currentMediaItem?.mediaId)
                if (repeat == 0) {
                    r.search(304, 305)
                    assertEquals(listOf(304, 305).map(::track), d.queue)
                }
                assertEquals(0, r.failures)
            }
        }
    }

    @Test fun anEditThatCannotBeSentIsNotShown() {
        Rig(false).use { r ->
            val d = FixtureSoloist()
            r.device = d
            r.playlist(1..120)
            // The published row goes away on both sides.
            r.player.removeMediaItem(1)
            r.settle()
            assertEquals(track(3), d.future.first())
            assertEquals(track(3), r.player.getMediaItemAt(1).mediaId)
            val before = List(r.player.mediaItemCount) { r.player.getMediaItemAt(it).mediaId }
            fun shown() = List(r.player.mediaItemCount) { r.player.getMediaItemAt(it).mediaId }
            // Past Soloist's window nothing can be named, so nothing changes.
            r.player.removeMediaItem(110)
            r.settle()
            assertEquals(before, shown())
            // Connect has no picture of this device: same for a removal and a move.
            d.visibleDevice = "pc"
            r.player.removeMediaItem(1)
            r.settle()
            assertEquals(before, shown())
            r.player.moveMediaItem(1, 3)
            r.settle()
            assertEquals(before, shown())
            assertEquals(track(3), d.future.first())
            assertEquals(0, r.failures)
        }
    }

    @Test fun anIgnoredReplacementLeavesThePlaylistsOnSoloist() {
        Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                val d = FixtureSoloist(setQueue = FixtureSoloist.SetQueue.IGNORE)
                r.device = d
                r.search(1, 2, 3)
                r.waitMs(8_000)
                assertEquals(1, r.failures)
                for (first in listOf(10, 20)) {
                    r.playlist(first..first + 5)
                    r.waitMs(4_000)
                    r.addManual(first + 100)
                    r.says(d.window())
                    r.waitMs(8_000)
                    assertEquals(1, r.failures)
                    assertEquals(track(first), r.player.currentMediaItem?.mediaId)
                    assertTrue(track(first + 100) in d.future)
                }
                assertEquals(3, r.plays.size)
            }
        }
    }

    @Test fun onlyARefusalOfTheCommandItselfDisablesTheProcess() {
        for ((refusal, plays) in listOf("400" to 1, "403" to 1, "401" to 2, "404" to 2, "409" to 2, "503" to 2,
            "EngineException" to 2, null to 2)) {
            Rig(true).use { r ->
                SoloistTestFeed(r.audio).use { feed ->
                    r.pcm = feed
                    r.refusal = refusal
                    val d = FixtureSoloist(setQueue = FixtureSoloist.SetQueue.REJECT)
                    r.device = d
                    r.search(1, 2, 3)
                    r.waitMs(1_000)
                    assertEquals(1, r.failures)
                    d.setQueue = FixtureSoloist.SetQueue.ACCEPT
                    r.player.setMediaItems(items(4, 5))
                    r.player.play()
                    r.settle()
                    assertEquals(refusal, plays, r.plays.size)
                }
            }
        }
    }

    @Test fun aMissingSnapshotOnlyFailsThisSelection() {
        Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                val d = FixtureSoloist().apply { visibleDevice = "pc" }
                r.device = d
                r.search(1, 2, 3)
                r.waitMs(25_000)
                assertEquals(1, r.failures)
                d.visibleDevice = d.device
                r.search(4, 5)
                assertEquals(2, r.plays.size)
                assertEquals(listOf(4, 5).map(::track), d.queue)
                assertEquals(1, r.failures)
            }
        }
    }

    @Test fun aConfirmedQueueSurvivesALongSilenceOfConnect() {
        Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                val d = FixtureSoloist()
                r.device = d
                r.search(1, 2, 3)
                r.waitMs(3_000)
                d.visibleDevice = "pc"
                r.says(d.window())
                r.waitMs(25_000)
                assertEquals(0, r.failures)
                d.visibleDevice = d.device
                r.says(d.advance())
                assertEquals(track(2), r.player.currentMediaItem?.mediaId)
                r.search(4, 5)
                assertEquals(listOf(4, 5).map(::track), d.queue)
            }
        }
    }

    @Test fun theReplyTimeStartsWhenTheWriteEnds() {
        Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                val d = FixtureSoloist(delayed = true)
                r.device = d
                r.duringReplace = { shadowOf(looper).idleFor(java.time.Duration.ofMillis(4_000)) }
                r.search(1, 2, 3)
                r.waitMs(3_000)
                d.flush()
                r.waitMs(3_000)
                assertEquals(0, r.failures)
                assertEquals((1..3).map(::track), d.queue)
            }
        }
    }

    @Test fun aWriteLostToAPcEditDoesNotDisableTheProcess() {
        Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                val d = FixtureSoloist()
                r.device = d
                r.search(1, 2, 3)
                r.waitMs(3_000)
                d.delayed = true
                d.enqueue(track(9))
                r.says(d.window())
                d.enqueue(track(8))
                d.flush()
                d.delayed = false
                r.waitMs(8_000)
                assertEquals(1, r.failures)
                assertEquals(listOf(1, 9, 8, 2, 3).map(::track), r.player.handover()?.items?.map { it.mediaId })
                r.search(4, 5)
                assertEquals(2, r.plays.size)
                assertEquals(listOf(4, 9, 8, 5).map(::track), d.queue)
            }
        }
    }

    @Test fun theLastSamplesOfTheOldSongCannotConfirmTheNewOne() {
        for (idle in listOf(false, true)) Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                r.device = FixtureSoloist()
                r.playlist(1..3)
                r.waitMs(4_000)
                r.player.stageHandover(items(4, 5, 6), 1, 12_345, "spotify:playlist:test", false, 0)
                r.player.play()
                r.settle()
                feed.write()
                r.says(state("playing", track(5), 12_345, 1.0))
                feed.write()
                r.pcm = null
                if (idle) {
                    r.says("""{"type":"track_changed","item":null}""")
                    r.says("""{"type":"playback_state","status":"idle"}""")
                }
                r.waitMs(32_000)
                assertEquals("idle=$idle", 1, r.failures)
                assertEquals(track(5), r.player.currentMediaItem?.mediaId)
                assertTrue(r.player.playbackRequested)
            }
        }
    }

    @Test fun librespotsStateRepeatedBySoloistCannotConfirmTheSelection() {
        Rig(true).use { r ->
            r.player.stageHandover(items(*(1..10).toList().toIntArray()), 9, 7_000, "spotify:playlist:test", false, 0)
            r.player.play()
            r.settle()
            r.says(echo(3))
            assertEquals(9, r.player.currentMediaItemIndex)
            r.waitMs(31_500)
            assertEquals(1, r.failures)
            val back = requireNotNull(r.player.handover())
            assertEquals(9, back.index)
            assertEquals(7_000L, back.positionMs)
            assertTrue(r.player.playbackRequested)
        }
    }

    @Test fun theSongPlayingBeforeCannotConfirmAnotherOneOfTheSamePlaylist() {
        Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                r.device = FixtureSoloist()
                r.playlist(1..10, index = 2)
                r.waitMs(4_000)
                r.player.seekTo(9, 0)
                r.settle()
                r.says(state("playing", track(3), 5_000, 1.0))
                assertEquals(9, r.player.currentMediaItemIndex)
                r.pcm = null
                r.waitMs(32_000)
                assertEquals(1, r.failures)
                assertEquals(9, r.player.handover()?.index)
            }
        }
    }

    @Test fun aDirtyQueueThatCannotBeReadSendsThePlaylistBack() {
        Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                val d = FixtureSoloist()
                r.device = d
                r.search(1, 2, 3)
                r.waitMs(3_000)
                d.visibleDevice = "pc"
                r.playlist(4..6)
                r.waitMs(25_000)
                assertEquals(1, r.failures)
                assertEquals((4..6).map(::track), r.player.handover()?.items?.map { it.mediaId })
            }
        }
    }

    @Test fun aCleanPlaylistDoesNotNeedConnectsPicture() {
        Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                r.device = FixtureSoloist().apply { visibleDevice = "pc" }
                r.playlist(4..6)
                r.waitMs(45_000)
                assertEquals(0, r.failures)
            }
        }
    }

    @Test fun aResidueIsRefusedBeforeTheFirstReadAndWhenTheMixHoldsItToo() {
        for (mix in listOf(listOf(4, 5, 6), listOf(4, 5, 2, 6))) Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                val d = FixtureSoloist()
                r.device = d
                r.search(1, 2, 3)
                r.waitMs(3_000)
                if (mix.size == 3) d.visibleDevice = "pc" else d.delayed = true
                r.playlist(mix)
                r.waitMs(3_000)
                r.says(d.advance())
                assertEquals(track(2), d.uri)
                assertEquals("mix=$mix", 1, r.failures)
                assertEquals(track(5), r.player.currentMediaItem?.mediaId)
                assertEquals(0L, r.player.currentPosition)
                assertTrue("the listener was listening", r.player.playbackRequested)
            }
        }
    }

    @Test fun nextAndANaturalAdvanceWithoutSoundHaveADeadline() {
        for (tap in listOf(true, false)) Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                val d = FixtureSoloist()
                r.device = d
                r.playlist(1..4)
                r.waitMs(4_000)
                if (tap) {
                    r.player.seekToNextMediaItem()
                    r.settle()
                    assertTrue(SoloistMessages.skipNext() in r.sent)
                }
                r.says(d.advance())
                feed.write()
                r.pcm = null
                r.says("""{"type":"playback_changed","status":"buffering"}""")
                r.waitMs(32_000)
                assertEquals("tap=$tap", 1, r.failures)
                assertEquals(track(2), r.player.currentMediaItem?.mediaId)
                assertTrue(r.player.playbackRequested)
            }
        }
    }

    @Test fun aSoundingAdvanceOrARemotePauseHasNoDeadline() {
        for (paused in listOf(true, false)) Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                val d = FixtureSoloist()
                r.device = d
                r.playlist(1..4)
                r.waitMs(4_000)
                r.says(d.advance())
                if (paused) {
                    r.pcm = null
                    r.says(state("paused", track(2), 1_000, 0.0))
                }
                r.waitMs(40_000)
                assertEquals(0, r.failures)
            }
        }
    }

    // ---------------------------------------------- the review of giro 7

    private val stops = mapOf(
        "state" to """{"type":"playback_state","status":"idle","position":{"position_ms":1500}}""",
        "changed" to """{"type":"playback_changed","status":"idle"}""",
        "track" to """{"type":"track_changed","item":null}""",
    )

    @Test fun aStopInTheFirstMomentsOfSoundIsNeverSilenceShownAsMusic() {
        for (playlist in listOf(false, true)) for ((kind, stop) in stops) for (sound in listOf(500L, 1_500L)) Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                val case = "playlist=$playlist stop=$kind sound=$sound"
                r.device = FixtureSoloist()
                if (playlist) r.playlist(1..3) else r.search(1, 2, 3)
                r.pcm = feed
                r.waitMs(sound)
                r.pcm = null
                r.says(stop)
                r.waitMs(60_000)
                // Less than a second could still be the song before: librespot
                // plays this one. Otherwise Soloist's stop counts.
                assertEquals(case, if (sound < 1_000) 1 else 0, r.failures)
                assertEquals(case, sound < 1_000, r.player.playbackRequested)
                assertFalse(case, r.player.playWhenReady)
                assertEquals(case, track(1), r.player.currentMediaItem?.mediaId)
            }
        }
    }

    @Test fun musicThatGoesOnBeliesAStopOfTheStart() {
        for ((kind, stop) in stops) Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.device = FixtureSoloist()
                r.playlist(1..3)
                r.pcm = feed
                r.waitMs(1_500)
                r.says(stop)
                r.sent.clear()
                r.waitMs(5_000)
                assertTrue(kind, r.player.playWhenReady && feed.playing)
                assertTrue("it asks again", SoloistMessages.getState() in r.sent)
                r.says(state("playing", track(1), 5_000, 1.0))
                r.waitMs(3_000)
                r.pcm = null
                r.waitMs(40_000)
                assertEquals(kind, 0, r.failures)
                assertTrue(kind, r.player.playWhenReady)
            }
        }
    }

    @Test fun aPauseFromAPcWhileTheFirstSoundIsAwaitedStaysAPause() {
        for (playlist in listOf(false, true)) for (sound in listOf(0L, 1_000L)) Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                val case = "playlist=$playlist sound=$sound"
                r.device = FixtureSoloist()
                if (playlist) r.playlist(1..3) else r.search(1, 2, 3)
                r.pcm = feed
                if (sound > 0) r.waitMs(sound)
                r.pcm = null
                r.says(state("paused", track(1), sound, 0.0))
                r.waitMs(40_000)
                assertEquals(case, 0, r.failures)
                assertFalse(case, r.player.playWhenReady)
                // The PC plays it again, and nothing is heard: that has an end too.
                r.says(state("playing", track(1), sound, 1.0))
                r.waitMs(32_000)
                assertEquals(case, 1, r.failures)
                assertTrue(case, r.player.playbackRequested)
            }
        }
    }

    @Test fun aManualSongAlreadyStartedDoesNotComeBackFromAnOldPicture() {
        for (mix in listOf(true, false)) Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                val d = FixtureSoloist()
                r.device = d
                r.search(1, 2, 3)
                r.waitMs(3_000)
                r.addManual(101)
                r.addManual(102)
                r.says(d.window())
                r.waitMs(8_000)
                assertEquals(listOf(101, 102, 2, 3).map(::track), d.future)
                val old = d.cluster()
                r.picture = { old }
                r.says(d.advance())
                assertEquals(track(101), r.player.currentMediaItem?.mediaId)
                if (mix) r.playlist(11..13) else r.search(11, 12, 13)
                r.picture = null
                r.waitMs(8_000)
                assertEquals("mix=$mix", 0, r.failures)
                val expected = listOf(11, 102, 12, 13).map(::track)
                assertEquals("mix=$mix", expected, List(r.player.mediaItemCount) { r.player.getMediaItemAt(it).mediaId })
                assertEquals("mix=$mix", expected, d.queue)
            }
        }
    }

    @Test fun anEmptyWordAfterNextDoesNotLoseItsDeadline() {
        for (stop in stops.filterKeys { it != "changed" }.values) Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                r.device = FixtureSoloist()
                r.playlist(1..4)
                r.waitMs(4_000)
                r.player.seekToNextMediaItem()
                r.settle()
                assertTrue(SoloistMessages.skipNext() in r.sent)
                r.pcm = null
                r.says(stop)
                r.says(state("playing", track(2), 0, 1.0))
                r.waitMs(32_000)
                assertEquals(stop, 1, r.failures)
                assertEquals(track(2), r.player.currentMediaItem?.mediaId)
                assertTrue(stop, r.player.playbackRequested)
            }
        }
    }

    @Test fun theLogSaysWhyAPictureIsOfNoUse() {
        val other = FixtureSoloist().apply { play(SoloistMessages.connectPlay(SoloistPlayRequest(listOf(track(50)), 0, 0, false, "spotify:playlist:pc"))) }
        for ((cause, picture) in mapOf<String, String?>(
            "no picture" to null,
            "no song on any device" to "{}",
            "another device is active" to other.apply { visibleDevice = "pc" }.cluster(),
            "no active device" to other.apply { visibleDevice = "" }.cluster(),
            "another song in front" to other.apply { visibleDevice = device }.cluster(),
        )) Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                r.device = FixtureSoloist()
                r.picture = { picture }
                r.search(1, 2, 3)
                r.waitMs(25_000)
                val lines = r.log.readLines().filter { " S2 " in it }
                val text = lines.joinToString("\n").also { println("[$cause]\n$it") }
                assertEquals(text, 1, lines.count { "queue picture discarded cause=\"$cause\"" in it })
                assertEquals(text, 1, lines.count { "leaving Soloist reason=\"no picture from Connect in 20 s, $cause\" to=librespot" in it })
                assertFalse(text, "set_queue sending" in text)
                assertFalse(text, "spotify:" in text || "lost50" in text)
            }
        }
    }

    @Test fun rowsSeenOnlyOnTheSocketAreAnAcceptedReplacement() {
        for (ignored in listOf(false, true)) Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                val d = FixtureSoloist(setQueue = if (ignored) FixtureSoloist.SetQueue.IGNORE else FixtureSoloist.SetQueue.ACCEPT)
                r.device = d
                r.duringReplace = { d.cluster().let { old -> r.picture = { old } } }
                r.search(1, 2, 3)
                r.waitMs(2_000)
                r.sent.clear()
                r.waitMs(1_000)
                assertTrue("the window is asked for", SoloistMessages.getQueue() in r.sent)
                r.says(d.window())
                r.waitMs(6_000)
                val log = r.log.readText()
                assertEquals(log, ignored, "set_queue ignored" in log)
                assertEquals(log, !ignored, "queue confirmed ours=2 manual=0 by=websocket" in log)
                assertEquals(log, if (ignored) 1 else 0, r.failures)
                assertEquals(!ignored, r.engine.supportsInternalLists)
            }
        }
    }

    @Test fun aReplacementAppliedAfterItsTimeGivesTheListsBack() {
        Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                val d = FixtureSoloist(delayed = true)
                r.device = d
                r.search(1, 2, 3)
                r.waitMs(9_000)
                assertEquals(1, r.failures)
                assertFalse(r.engine.supportsInternalLists)
                r.says(d.window())
                assertFalse("still the old queue", r.engine.supportsInternalLists)
                d.flush()
                d.delayed = false
                r.says(d.window())
                assertTrue(r.engine.supportsInternalLists)
                assertTrue("set_queue applied late" in r.log.readText())
                r.search(4, 5)
                assertEquals(2, r.plays.size)
                assertEquals(listOf(4, 5).map(::track), d.queue)
            }
        }
    }

    @Test fun nextRightAfterASearchWaitsForItsQueueToShow() {
        for (answered in listOf(true, false)) Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                val d = FixtureSoloist(delayed = true)
                r.device = d
                r.search(1, 2, 3, 4)
                assertEquals(1, d.replacements.size)
                r.player.seekToNextMediaItem()
                r.settle()
                assertEquals(0, r.failures)
                r.waitCommands(1_000)
                assertEquals("answered=$answered", 1, r.plays.size)
                if (answered) d.flush()
                r.waitCommands(1_500)
                assertEquals("answered=$answered", if (answered) 2 else 1, r.plays.size)
                assertEquals("answered=$answered", if (answered) 0 else 1, r.failures)
                assertEquals(track(2), r.player.currentMediaItem?.mediaId)
                assertTrue(r.player.playbackRequested)
                assertTrue("never blamed on the process", r.engine.supportsInternalLists)
                if (!answered) return@use
                d.delayed = false
                r.deliver()
                r.waitMs(8_000)
                assertEquals(listOf(2, 3, 4).map(::track), d.queue)
                assertEquals(0, r.failures)
            }
        }
    }

    @Test fun aNewerChoiceEndsTheWaitOfTheOneBefore() {
        Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                val d = FixtureSoloist(delayed = true)
                r.device = d
                r.search(1, 2, 3, 4)
                r.player.seekToNextMediaItem()
                r.settle()
                r.waitCommands(1_000)
                r.player.setMediaItems(items(7, 8, 9))
                r.player.play()
                r.settle()
                r.waitCommands(500)
                d.flush()
                r.waitCommands(1_000)
                assertEquals(0, r.failures)
                assertEquals(listOf(track(1), track(7)), r.plays.map { it.uris[it.index] })
            }
        }
    }

    // ------------- guards that no test held in place, each on its own

    @Test fun anAdditionBetweenTheReadAndTheWriteIsNotOverwritten() {
        Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                // Some receivers take a write whatever its revision is.
                val d = FixtureSoloist(checkRevision = false)
                r.device = d
                var added = false
                r.picture = {
                    d.cluster().also {
                        if (d.uri == track(1) && !added) {
                            added = true
                            d.enqueue(track(9))
                        }
                    }
                }
                r.search(1, 2, 3)
                r.waitMs(8_000)
                assertTrue(added)
                assertEquals(listOf(1, 9, 2, 3).map(::track), d.queue)
                assertEquals(0, r.failures)
            }
        }
    }

    @Test fun aLateWordOnTheSongBeforeCannotTakeOverAChoiceInTheSameList() {
        Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                r.device = FixtureSoloist(active = true)
                r.playlist(1..10, index = 2)
                r.waitMs(4_000)
                r.player.seekTo(9, 0)
                r.settle()
                assertEquals(2, r.plays.size)
                // Soloist's own, with its music still sounding.
                r.says(state("playing", track(3), 5_000, 1.0).dropLast(1) + ""","is_active":true}""")
                assertEquals(9, r.player.currentMediaItemIndex)
                r.waitMs(32_000)
                assertEquals(1, r.failures)
                assertEquals(9, r.player.handover()?.index)
            }
        }
    }

    @Test fun onlySoundWrittenAfterTheConfirmationIsTheNewSong() {
        Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.device = FixtureSoloist()
                r.playlist(1..3)
                r.pcm = feed
                r.waitMs(4_000)
                val before = r.audio.audioWriteRevision
                r.player.stageHandover(items(4, 5, 6), 0, 0, "spotify:playlist:test", false, 0)
                r.player.play()
                r.settle()
                feed.write()
                assertTrue(r.audio.audioWriteRevision > before)
                assertFalse("the song before", r.player.audibleSince(before))
                r.says(state("playing", track(4), 0, 1.0))
                assertFalse("confirmed, and nothing heard yet", r.player.audibleSince(before))
                feed.write()
                assertTrue(r.player.audibleSince(before))
            }
        }
    }

    // ------------------------------------- the second review of giro 7

    private fun onDevice(d: FixtureSoloist, body: (Rig) -> Unit) = Rig(true).use { r ->
        SoloistTestFeed(r.audio).use { feed ->
            r.pcm = feed
            r.device = d
            body(r)
        }
    }

    /** Connect keeps the picture it had at the first write. */
    private fun Rig.freezeAtTheFirstWrite() {
        duringReplace = { if (picture == null) requireNotNull(device).cluster().let { old -> picture = { old } } }
    }

    @Test fun anIgnoredSearchBehindManualSongsIsNotConfirmedByThem() {
        for (limit in listOf(10, 0)) for (manual in listOf(2, 8, 9, 10, 12))
            onDevice(FixtureSoloist(setQueue = FixtureSoloist.SetQueue.IGNORE)) { r ->
                val case = "manual=$manual window=$limit"
                val d = requireNotNull(r.device)
                r.playlist(1..3)
                r.waitMs(4_000)
                repeat(manual) { d.enqueue(track(200 + it)) }
                r.search(11, 12, 13)
                repeat(9) { r.waitMs(1_000); r.says(d.window(limit)) }
                assertEquals(case, 1, r.failures)
                assertFalse(case, "by=websocket" in r.log.readText())
                assertFalse(case, r.engine.supportsInternalLists)
            }
    }

    @Test fun aLostCleanupIsNotConfirmedByTheRowsItKept() = onDevice(FixtureSoloist()) { r ->
        val d = requireNotNull(r.device)
        r.search(1, 2, 3)
        r.waitMs(4_000)
        r.addManual(101)
        r.waitMs(4_000)
        assertEquals(listOf(101, 2, 3).map(::track), d.future)
        d.delayed = true // lost
        r.playlist(11..14)
        repeat(9) { r.waitMs(1_000); r.says(d.window(0)) }
        assertTrue("the search is still on the device", track(2) in d.future)
        assertFalse("by=websocket" in r.log.readText())
        assertEquals(1, r.failures)
    }

    @Test fun aLostRemovalPutsTheSongBackOnTheScreen() = onDevice(FixtureSoloist()) { r ->
        val d = requireNotNull(r.device)
        r.playlist(1..5)
        r.waitMs(4_000)
        for (id in listOf(101, 102)) {
            r.addManual(id)
            r.says(d.window(0))
            r.waitMs(4_000)
        }
        d.delayed = true // lost
        r.player.removeMediaItem(2)
        r.settle()
        repeat(9) { r.waitMs(1_000); r.says(d.window(0)) }
        assertFalse("by=websocket" in r.log.readText())
        assertEquals("the screen shows what will play", d.queue, List(r.player.mediaItemCount) { r.player.getMediaItemAt(it).mediaId })
        assertEquals(0, r.failures)
    }

    /** A window with the rows of the search [1, 2, 3], as the device would show them. */
    private fun rowsOfTheSearch(source: String) = """{"type":"queue_changed","upcoming":[""" +
        listOf(2, 3).joinToString(",") { """{"uid":"w$it","source":"$source","item":{"uri":"${track(it)}"}}""" } + "]}"

    @Test fun onlyQueuedRowsAfterTheWriteConfirmIt() {
        for ((case, confirmed) in listOf("before" to false, "context" to false, "after" to true))
            onDevice(FixtureSoloist(setQueue = FixtureSoloist.SetQueue.IGNORE)) { r ->
                val d = requireNotNull(r.device)
                r.player.setMediaItems(items(1, 2, 3))
                r.player.play()
                r.settle()
                d.play(SoloistMessages.connectPlay(r.plays.last()))
                if (case == "before") r.says(rowsOfTheSearch("queue"))
                r.says(d.snapshot())
                assertEquals(1, d.replacements.size)
                r.waitMs(2_000)
                if (case != "before") r.says(rowsOfTheSearch(if (case == "context") "context" else "queue"))
                r.waitMs(7_000)
                assertEquals(case, if (confirmed) 0 else 1, r.failures)
                assertEquals(case, confirmed, r.engine.supportsInternalLists)
            }
    }

    @Test fun aWordOnTheOldSongDoesNotStealTheDeadlineOfNext() {
        for (word in listOf("idle", "paused", "buffering")) onDevice(FixtureSoloist()) { r ->
            r.playlist(1..4)
            r.waitMs(4_000)
            r.says(state("playing", track(1), 60_000, 1.0))
            r.player.seekToNextMediaItem()
            r.settle()
            assertTrue(SoloistMessages.skipNext() in r.sent)
            r.pcm = null
            r.says("""{"type":"playback_changed","status":"$word"}""")
            r.says("""{"type":"playback_changed","status":"playing"}""")
            r.waitMs(32_000)
            assertEquals(word, 1, r.failures)
            assertEquals(word, track(2), r.player.currentMediaItem?.mediaId)
            assertEquals(word, 0L, r.player.handover()?.positionMs)
        }
    }

    @Test fun aSongQueuedByHandIsNotALateAnswer() {
        for (choice in listOf(true, false)) onDevice(FixtureSoloist(setQueue = FixtureSoloist.SetQueue.IGNORE)) { r ->
            val d = requireNotNull(r.device)
            r.search(1, 2)
            r.waitMs(8_000)
            assertEquals(1, r.failures)
            assertFalse(r.engine.supportsInternalLists)
            if (choice) {
                r.playlist(21..24)
                r.waitMs(3_000)
                d.enqueue(track(2)) // from the PC
            } else {
                r.addManual(2)
                if (track(2) !in d.future) d.enqueue(track(2))
            }
            r.says(d.window(0))
            assertFalse("choice=$choice", r.engine.supportsInternalLists)
            assertFalse("choice=$choice", "applied late" in r.log.readText())
        }
    }

    @Test fun nothingIsWrittenAgainWhileConnectStandsStill() = onDevice(FixtureSoloist(checkRevision = false)) { r ->
        val d = requireNotNull(r.device)
        r.freezeAtTheFirstWrite()
        r.search(1, 2, 3)
        repeat(40) {
            r.waitMs(1_000)
            if (it == 10) d.enqueue(track(99))
            r.says(d.window(0))
        }
        assertEquals(0, r.failures)
        assertEquals(1, d.replacements.size)
        assertTrue("the PC's song is still there", track(99) in d.future)
        // Connect moves again: the PC's song goes where the user's songs go.
        r.picture = null
        r.duringReplace = {}
        r.says(d.window(0))
        r.waitMs(8_000)
        assertEquals(listOf(1, 99, 2, 3).map(::track), d.queue)
        assertEquals(0, r.failures)
    }

    @Test fun aMixAfterASocketConfirmationKnowsWhatMayBeWaiting() {
        for (rewrite in listOf(false, true)) onDevice(FixtureSoloist(rewriteUids = rewrite)) { r ->
            val d = requireNotNull(r.device)
            r.freezeAtTheFirstWrite()
            r.search(1, 2, 3)
            repeat(7) { r.waitMs(1_000); if (it < 2) r.says(d.window(0)) }
            assertEquals(0, r.failures)
            r.playlist(11..14)
            r.waitMs(3_000)
            r.says(d.advance())
            assertEquals(track(2), d.uri)
            assertEquals("rewrite=$rewrite", 1, r.failures)
            assertEquals("rewrite=$rewrite", track(12), r.player.currentMediaItem?.mediaId)
        }
    }

    /** Music that reaches the ear as it comes, for [ms]: nothing else tells the bar to go on. */
    private fun Rig.listen(ms: Long) = repeat((ms / 500).toInt()) {
        val feed = pcm ?: SoloistTestFeed(audio).also { pcm = it }
        feed.write()
        audio.clock.onReceived(23_520, 48_000)
        audio.clock.onFlush()
        shadowOf(looper).idleFor(java.time.Duration.ofMillis(500))
        settle()
    }

    private fun longState(id: Int, at: Long, repeat: String = "off") =
        """{"type":"playback_state","status":"playing","item":{"uri":"${track(id)}","decorations":{"playback":{"duration_ms":200000}}},""" +
            """"options":{"shuffle":false,"repeat":"$repeat"},"position":{"position_ms":$at,"timestamp_ms":${System.currentTimeMillis()},"speed":1}}"""

    /** Soloist says the place only when asked, and Connect's `position_sync` never comes (17/12). */
    @Test fun theBarGoesOnForTheWholeSongOnTheWordOfItsStart() = Rig(withFocus = true).use { r ->
        r.player.stageHandover(items(1, 2, 3), 0, 0, "spotify:playlist:mix", false, 0); r.player.play(); r.settle()
        r.says(longState(1, 0))
        r.listen(120_000)
        assertEquals(120_000L, r.player.currentPosition)
        assertEquals("what librespot and the saved queue take", 120_000L, r.player.handover()?.positionMs)

        // A pause from a PC, and play again: no place in either word.
        r.says("""{"type":"playback_changed","status":"paused"}""")
        shadowOf(looper).idleFor(java.time.Duration.ofSeconds(30))
        assertEquals(120_000L, r.player.currentPosition)
        r.says("""{"type":"playback_changed","status":"playing"}""")
        r.listen(20_000)
        assertEquals(140_000L, r.player.currentPosition)

        // The bar moved, and no word from Soloist but the command's result.
        r.player.seekTo(30_000)
        r.settle()
        r.says("""{"type":"command_result","command":"seek"}""")
        r.listen(15_000)
        assertEquals(45_000L, r.player.currentPosition)
    }

    @Test fun theNextSongsBarStartsFromZeroAndAsksForItsPlace() = Rig(withFocus = true).use { r ->
        r.player.stageHandover(items(1, 2, 3), 0, 0, "spotify:playlist:mix", false, 0); r.player.play(); r.settle()
        r.says(longState(1, 190_000))
        r.listen(10_000)
        r.sent.clear()
        r.says("""{"type":"track_changed","item":{"uri":"${track(2)}"}}""")
        assertTrue(SoloistMessages.getState() in r.sent)
        r.listen(15_000)
        assertEquals(1, r.player.currentMediaItemIndex)
        assertEquals("with no answer, from the start", 15_000L, r.player.currentPosition)
        r.says(longState(2, 14_000))
        r.listen(60_000)
        assertEquals(74_000L, r.player.currentPosition)
    }

    @Test fun aRepeatedSongStartsItsBarOverWithNobodySayingSo() = Rig(withFocus = true).use { r ->
        r.player.stageHandover(items(1, 2, 3), 0, 0, "spotify:playlist:mix", false, 0); r.player.play(); r.settle()
        r.says(longState(1, 190_000, repeat = "track"))
        r.listen(9_000)
        r.sent.clear()
        r.listen(16_000)
        assertEquals(15_000L, r.player.currentPosition)
        assertTrue("asked once its end has passed", SoloistMessages.getState() in r.sent)
        r.says(longState(1, 15_000, repeat = "off"))
        r.listen(190_000)
        assertEquals("never past the song", 200_000L, r.player.currentPosition)
    }

    private class SocketCallbacks(val text: (String) -> Unit, val close: (Throwable?) -> Unit)

    private class Process : SoloistProcess {
        override val output = PipedInputStream()
        private val writer = PipedOutputStream(output)
        private val gone = CountDownLatch(1)

        init {
            writer.write(
                """
                I [session] logged in as alice
                I [ws] websocket server listening on 127.0.0.1:39001
                I [connect] device_id=0123456789abcdef
                """.trimIndent().plus("\n").toByteArray(),
            )
        }

        override val pid = 1234
        override fun isAlive() = gone.count != 0L
        override fun waitFor(): Int = 0.also { gone.await() }
        override fun waitFor(ms: Long) = gone.await(ms, TimeUnit.MILLISECONDS)
        override fun terminate() = kill()
        override fun kill() {
            writer.close()
            gone.countDown()
        }
    }

    private class Host(override val home: File) : SoloistHost {
        override val nativeDir get() = home
        override val tmpDir get() = home
        override val testBuild = true
        override val fullLog = true
        override fun openAudio(): File? = null
        override fun closeAudio() = Unit
        override fun supported() = true
        override fun wanted() = true
        override fun online() = true
        override fun deviceName() = "Test"
        override fun appUsername() = "alice"
        override fun prepareRuntime() = Unit
        override fun writeResolver() = Unit
        override fun quality() = SoloistQuality.LOSSLESS
        override fun normalize() = false
        override fun freeBytes() = Long.MAX_VALUE
        override fun policy() = SoloistRemotePolicy.NONE
    }

    private companion object {
        val OWNER = java.security.MessageDigest.getInstance("SHA-256").digest("alice".toByteArray())
            .joinToString("") { "%02x".format(it) }
        const val AUTH = """{"type":"auth_state","logged_in":true,"is_active":true}"""
        fun track(n: Int) = "spotify:track:lost$n"
        fun state(status: String, uri: String, at: Long, speed: Double) =
            """{"type":"playback_state","status":"$status","item":{"uri":"$uri"},""" +
                """"position":{"position_ms":$at,"timestamp_ms":${System.currentTimeMillis()},"speed":$speed}}"""
    }
}
