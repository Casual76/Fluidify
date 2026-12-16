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

    private inner class Rig(withFocus: Boolean, musicElsewhere: () -> Boolean = { false }) : AutoCloseable {
        val scope = TestScope()
        private val callbacks = mutableListOf<SocketCallbacks>()
        val sent = mutableListOf<String>()
        var failures = 0
        var linkTrack = true
        var device: FixtureSoloist? = null
        var revision = 0L
        var failNextPlay = false
        val plays = mutableListOf<SoloistPlayRequest>()
        private val logFinished = CountDownLatch(1)
        val audio = SoloistAudio(RuntimeEnvironment.getApplication())
        val engine: SoloistEngine
        val focus: AudioFocusController?
        val player: SoloistPlayer

        init {
            val home = folder.newFolder()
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
                    override fun play(request: SoloistPlayRequest) = plays.add(request)
                    override fun queueForEdit() = device?.cluster()
                    override fun replaceQueue(device: String, body: String) =
                        this@Rig.device?.replace(device, body) == true
                },
                commandRevision = { revision },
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
        shadowOf(looper).idleFor(java.time.Duration.ofMillis(ms))
        settle()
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
            assertEquals(songs.take(81), device.queue)
            repeat(40) { r.says(device.advance()) }
            r.waitMs(1_100)
            assertEquals(40, r.player.currentMediaItemIndex)
            assertEquals(songs, device.queue)
            assertEquals(2, device.replacements.size)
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

    @Test fun aNewCommandRetiresTheOriginalDeadlineEvenWithoutAnotherPlay() {
        Rig(withFocus = false).use { r ->
            r.player.setMediaItems(items(1, 2, 3))
            r.player.play()
            r.settle()
            r.revision++
            r.player.removeMediaItem(2)
            r.waitMs(9_000)
            assertEquals(0, r.failures)
            assertEquals(2, r.player.mediaItemCount)
        }
    }

    @Test fun delayedAndRejectedEditsUseTheSameOccurrencesDespiteOutOfOrderReplies() {
        Rig(withFocus = true).use { r ->
            val device = FixtureSoloist(contextCopies = 3, delayed = true, rejections = 1)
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
            assertEquals(2, device.replacements.size)
            assertEquals(device.replacements.first(), device.replacements.last())
            assertEquals(List(3) { songs.first() }, device.queue)
            repeat(8) { r.waitMs(1_000) }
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
            device.play(SoloistMessages.connectPlay(r.plays.last()))
            r.says(device.snapshot())
            assertEquals(listOf(track(2), track(2)), device.queue)
        }
    }

    @Test fun anOlderPlayCannotChargeItsDeadlineToALaterCommand() {
        Rig(withFocus = false).use { r ->
            r.player.setMediaItems(items(1, 2, 3))
            r.player.play()
            r.settle()
            r.waitMs(7_500)
            r.revision++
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
                    r.sent.toList().forEach { r.says(device.socket(it)) }
                }
                r.player.setMediaItems(items(1, 2, 3, 4), 1, 0)
                r.player.play()
                deliver()
                device.enqueue(track(9))
                r.player.seekToPreviousMediaItem()
                deliver()
                val manual = if (keep) listOf(track(9)) else emptyList()
                assertEquals(listOf(track(1), track(2), track(3), track(4)) + manual, device.queue)
                r.player.setMediaItems(items(1, 2, 3, 4), 2, 0)
                deliver()
                assertEquals(listOf(track(3), track(4)) + manual, device.queue)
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
        for (case in listOf("pc", "other track", "inactive")) {
            var pc = false
            Rig(withFocus = true, musicElsewhere = { pc }).use { r ->
                r.callWithNoSocket()
                pc = case == "pc"
                r.reconnect()
                val item = if (case == "other track") track(2) else track(1)
                r.says(state("paused", item, 0, 0.0).dropLast(1) + ""","is_active":${case != "inactive"}}""")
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
    @Test
    fun aLossWithNoIdleShowsPlayAndTheNextSongAsksForTheFocus() {
        Rig(withFocus = true).use { r ->
            r.player.setMediaItems((0 until 3).map { MediaItem.Builder().setMediaId(track(it)).build() }, 1, 0L)
            r.settle()
            r.player.prepare(); r.player.play()
            r.settle()
            r.says(state("playing", track(1), 30_000, 1.0))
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
