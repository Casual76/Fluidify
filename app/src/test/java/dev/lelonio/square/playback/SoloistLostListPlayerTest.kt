// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import android.app.Application
import dev.lelonio.square.ui.togglePlay
import android.content.Intent
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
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
        /** What the catalogue says of a song, and the songs it was asked of. */
        var catalogue: ((String) -> dev.lelonio.square.data.CatalogTrack?)? = null
        val lookedUp = mutableListOf<String>()
        var onPlay: () -> Unit = {}
        var beforeAdmission: () -> Unit = {}
        /** What happens inside the blocking Connect write. */
        var duringReplace: () -> Unit = {}
        /** The device answers by itself, as the real one, and its songs last what they last. */
        var live = false
        private val inbox = ArrayDeque<Pair<Long, String>>()
        private val now get() = android.os.SystemClock.elapsedRealtime()
        fun hear(messages: List<String>) {
            if (!live || messages.isEmpty()) return
            val at = maxOf(now + (device?.replyMs?.invoke() ?: 0L), inbox.lastOrNull()?.first ?: 0L)
            inbox += messages.map { at to it }
        }
        val plays = mutableListOf<SoloistPlayRequest>()
        var clockOffset = 0L
        var availableHere = true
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
                            if (live) device?.let { hear(it.live(text)) } else if ("add_to_queue" in text) device?.socket(text)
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
                clock = { System.currentTimeMillis() + clockOffset },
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
                    override fun playFailure(request: SoloistPlayRequest, expectedDevice: String?, current: (Boolean) -> Boolean): String? {
                        if (!current(false)) return "superseded"
                        beforeAdmission()
                        return super<SoloistQueueSender>.playFailure(request, expectedDevice, current)
                    }
                    override fun play(request: SoloistPlayRequest): Boolean {
                        plays.add(request)
                        onPlay()
                        if (allowConnect && live) device?.let { hear(it.startLive(SoloistMessages.connectPlay(request), fromApp = true)) }
                        return allowConnect
                    }
                    override suspend fun songs(uris: List<String>) =
                        uris.also { lookedUp += it }.mapNotNull { catalogue?.invoke(it) }.map { it.toQueueItem() }
                    override fun queueForEdit() = picture.let { if (it == null) device?.cluster() else it() }
                    override fun replaceQueue(device: String, body: String): Boolean {
                        duringReplace()
                        return (this@Rig.device?.replace(device, body) == true).also { if (it) hear(listOf(this@Rig.device!!.window())) }
                    }
                    override fun edit(op: String, uid: String, before: String?) =
                        (device?.edit(op, uid, before) == true).also { if (it) hear(listOf(device!!.window())) }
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
                canResumeHere = { availableHere },
                onPlayFailed = { failures++ },
            )
            player = made
            settle()
        }

        fun settle() {
            scope.runCurrent()
            idle()
            scope.runCurrent()
            while (inbox.isNotEmpty() && inbox.first().first <= now) {
                receive(inbox.removeFirst().second)
                scope.runCurrent()
                idle()
                scope.runCurrent()
            }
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
            val step = minOf(left, 500)
            if (!live) pcm?.write() else device?.let { d ->
                if (d.sounding) {
                    pcm?.write()
                    audio.clock.onReceived((step - 10).coerceAtLeast(0) * 48, 48_000)
                    audio.clock.onFlush()
                }
                hear(d.tick(step))
            }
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
            assertEquals("filled again before half of it is left\n" + r.notes(), songs.take(device.queue.size), device.queue)
            assertTrue(device.future.size > 35)
            assertTrue("not at every song", device.replacements.size <= 2)
            repeat(79) {
                r.says(device.advance())
                r.says(device.window())
            }
            r.waitMs(1_100)
            assertEquals(songs, device.queue)
            assertEquals(119, r.player.currentMediaItemIndex)
            assertTrue("${device.replacements.size}", device.replacements.size <= 4)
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
                    val d = FixtureSoloist(asSent = true, checkRevision = round % 4 < 2)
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
                                r.waitMs(2_100)
                            }
                            r.waitMs(1_100)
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
            val d = FixtureSoloist(asSent = true)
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

    private fun Rig.firstPlay404() {
        refusal = "404"
        allowConnect = false
        player.stageHandover(items(1, 2, 3), 1, 123, "spotify:playlist:test", false, Player.REPEAT_MODE_ALL)
        player.play()
        settle()
        assertEquals(1, plays.size)
        assertEquals(0, failures)
    }

    @Test fun firstPlay404PauseWhileCheckingTheTargetStopsTheNativeWrite() {
        var intervene: (() -> Unit)? = null
        Rig(false, musicElsewhere = {
            val action = intervene
            intervene = null
            action?.invoke()
            false
        }).use { r ->
            r.firstPlay404()
            r.allowConnect = true
            intervene = { r.player.pause() }
            r.waitCommands(2_500)
            assertNull(intervene)
            assertEquals(1, r.plays.size)
            assertFalse(r.player.playWhenReady)
            assertEquals(0, r.failures)
        }
    }

    @Test fun firstPlay404CannotRestoreRepeat() {
        Rig(false).use { r ->
            r.firstPlay404()
            r.player.repeatMode = Player.REPEAT_MODE_ONE
            r.allowConnect = true
            r.waitCommands(2_500)
            assertEquals(2, r.plays.size)
            val next = r.plays.last()
            assertEquals(Player.REPEAT_MODE_ONE, next.orderedRepeat ?: next.repeatMode)
            assertEquals(Player.REPEAT_MODE_ONE, r.player.repeatMode)
        }
    }

    @Test fun firstPlay404RechecksAtAdmissionEvenAfterTheDeviceCheck() = Rig(false).use { r ->
        r.firstPlay404()
        r.allowConnect = true
        r.beforeAdmission = { r.player.pause() }
        r.waitCommands(2_500)
        assertEquals(1, r.plays.size)
        assertFalse(r.player.playWhenReady)
        assertEquals(0, r.failures)
    }

    @Test fun firstPlay404BecomesReadyOnceTheRetriedTrackIsConfirmed() = Rig(false).use { r ->
        r.firstPlay404()
        r.allowConnect = true
        r.waitCommands(750)
        assertEquals(2, r.plays.size)
        assertFalse(r.player.isPlaying)
        r.says(state("playing", track(2), 0, 0.0))
        assertTrue(r.player.isPlaying)
        assertEquals(Player.STATE_READY, r.player.playbackState)
    }

    @Test fun firstPlay404CannotRestoreADeletedRow() {
        Rig(false).use { r ->
            r.firstPlay404()
            r.player.removeMediaItem(2)
            r.allowConnect = true
            r.waitCommands(2_500)
            assertEquals(1, r.plays.size)
            assertEquals(1, r.failures)
            assertEquals(listOf(track(1), track(2)), r.player.handover()!!.items.map { it.mediaId })
            assertEquals(1, r.player.currentMediaItemIndex)
        }
    }

    @Test fun firstPlay404DoesNotCountTheWaitAsListening() = Rig(false).use { r ->
        r.firstPlay404()
        repeat(5) {
            assertTrue(r.player.playWhenReady)
            assertFalse(r.player.isPlaying)
            assertEquals(Player.STATE_BUFFERING, r.player.playbackState)
            r.waitCommands(250)
        }
        r.waitCommands(1_000)
        assertEquals(3, r.plays.size)
        assertEquals(1, r.failures)
        assertFalse(r.player.isPlaying)
    }

    @Test fun firstPlay404OldEchoBeforeAdmissionCannotCancelTheRequestedPosition() = Rig(false).use { r ->
        var observed = false
        r.beforeAdmission = {
            r.says(state("playing", track(2), 0, 0.0))
            observed = true
        }
        r.player.stageHandover(items(1, 2, 3), 1, 90_000, "spotify:playlist:test", false, 0)
        r.player.play()
        r.settle()
        assertTrue(observed)
        assertEquals(1, r.plays.size)
        assertEquals(90_000L, r.plays.single().positionMs)
        assertFalse(r.player.isPlaying)
    }

    @Test fun firstPlay404DisconnectBeforeAdmissionRetriesOnceAfterAuth() = Rig(false).use { r ->
        var disconnected = false
        r.beforeAdmission = {
            r.beforeAdmission = {}
            r.disconnect()
            disconnected = true
        }
        r.player.stageHandover(items(1, 2, 3), 1, 90_000, "spotify:playlist:test", false, 0)
        r.player.play()
        r.settle()
        assertTrue(disconnected)
        assertTrue(r.plays.isEmpty())
        r.reconnect()
        r.waitCommands(1_000)
        assertEquals(1, r.plays.size)
        assertEquals(90_000L, r.plays.single().positionMs)
        assertEquals(0, r.failures)
    }

    @Test fun firstPlay404ReconnectBeforeAdmissionCannotReplayARemovedSelection() = Rig(false).use { r ->
        var disconnected = false
        r.beforeAdmission = {
            r.beforeAdmission = {}
            r.player.removeMediaItem(1)
            r.disconnect()
            disconnected = true
        }
        r.player.stageHandover(items(1, 2, 3), 1, 90_000, "spotify:playlist:test", false, 0)
        r.player.play()
        r.settle()
        assertTrue(disconnected)
        r.reconnect()
        r.waitCommands(1_000)
        assertEquals(emptyList<SoloistPlayRequest>(), r.plays)
        assertEquals(1, r.failures)
        assertEquals(track(3), r.player.currentMediaItem?.mediaId)
        val saved = r.player.handover()!!
        assertEquals(listOf(track(1), track(3)), saved.items.map { it.mediaId })
        assertEquals(1, saved.index)
        assertEquals(0L, saved.positionMs)
    }

    @Test fun firstPlay404RemovingTheSelectionStartsItsSuccessorAtZero() = Rig(false).use { r ->
        r.firstPlay404()
        r.player.removeMediaItem(1)
        r.waitCommands(1_000)
        assertEquals(1, r.plays.size)
        assertEquals(1, r.failures)
        assertEquals(track(3), r.player.currentMediaItem?.mediaId)
        assertEquals(0L, r.player.currentPosition)
        assertEquals(0L, r.player.handover()!!.positionMs)
    }

    @Test fun firstPlay404HistoryOnlyCountsAfterPcm() = kotlinx.coroutines.test.runTest {
        val context = RuntimeEnvironment.getApplication()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context,
            dev.lelonio.square.data.ListeningDatabase::class.java).build()
        val history = dev.lelonio.square.data.ListeningRepository(context, db)
        history.connect(dev.lelonio.square.data.HistoryAccount("soloist-fixture"))
        Rig(withFocus = true).use { r ->
            r.firstPlay404()
            r.allowConnect = true
            r.waitCommands(750)
            r.says(state("playing", track(2), 0, 1.0))
            val recorder = ListeningRecorder(history, this, { r.player },
                { testScheduler.currentTime + 1_000 }, { testScheduler.currentTime })
            try {
                runCurrent()
                advanceTimeBy(4_000)
                SoloistTestFeed(r.audio).use { feed ->
                    feed.write()
                    assertTrue(r.audio.audioWriteRevision > 0)
                    runCurrent()
                    advanceTimeBy(3_000)
                    runCurrent()
                }
                recorder.stop()
                runCurrent()
                recorder.awaitCheckpoints()
                val access = history.session.value.access!!
                assertEquals(3_000L, history.aggregate(access, 0, 100_000).measuredLocalMs)
            } finally {
                recorder.stop()
                runCurrent()
                recorder.awaitCheckpoints()
                db.close()
            }
        }
    }

    @Test fun firstPlay404RetriesOnlyTheOriginalSelection() = Rig(false).use { r ->
        r.firstPlay404()
        r.allowConnect = true
        r.waitCommands(2_500)
        assertEquals(2, r.plays.size)
        assertEquals(r.plays.first(), r.plays.last())
        assertEquals(0, r.failures)
        assertFalse(SoloistMessages.play(track(2)) in r.sent)
    }

    @Test fun firstPlay404IsBoundedAndKeepsThePositionForFallback() = Rig(false).use { r ->
        r.firstPlay404()
        r.waitCommands(3_000)
        assertEquals(3, r.plays.size)
        assertEquals(1, r.failures)
        assertEquals(123L, r.player.currentPosition)
        assertEquals(1, r.player.currentMediaItemIndex)
    }

    @Test fun firstPlay404CannotRestartAfterPauseOrAnotherChoice() {
        for (pause in listOf(true, false)) Rig(false).use { r ->
            r.firstPlay404()
            r.allowConnect = true
            r.player.pause()
            if (!pause) {
                r.player.stageHandover(items(4, 5), 0, 0L, null, false, 0)
                r.player.play()
            }
            r.settle()
            r.waitCommands(2_500)
            assertEquals(1, r.plays.count { it == r.plays.first() })
            assertEquals(if (pause) 1 else 2, r.plays.size)
            assertEquals(0, r.failures)
        }
    }

    @Test fun firstPlay404YieldsWhenAnotherDeviceStarts() {
        var elsewhere = false
        Rig(false, musicElsewhere = { elsewhere }).use { r ->
            r.firstPlay404()
            elsewhere = true
            r.waitCommands(2_500)
            assertEquals(1, r.plays.size)
            assertEquals(0, r.failures)
            assertFalse(r.player.playWhenReady)
        }
    }

    @Test fun firstPlay404OnlyRetriesAtStartupAndOnlyOnTheOriginalDevice() {
        Rig(false).use { r ->
            r.firstPlay404()
            r.availableHere = false
            r.waitCommands(2_500)
            assertEquals(1, r.plays.size)
            assertEquals(1, r.failures)
        }
        Rig(false).use { r ->
            r.firstPlay404()
            org.robolectric.util.ReflectionHelpers.setField(r.player, "localDevice", "changed")
            r.waitCommands(2_500)
            assertEquals(1, r.plays.size)
            assertEquals(1, r.failures)
        }
        for (error in listOf("404", "timeout", "403", null)) Rig(false).use { r ->
            if (error == "404") r.clockOffset = 11_000L
            r.refusal = error
            r.allowConnect = false
            r.player.stageHandover(items(1, 2), 0, 0, null, false, Player.REPEAT_MODE_ALL)
            r.player.play()
            r.settle()
            r.waitCommands(2_500)
            assertEquals(1, r.plays.size)
            assertEquals(1, r.failures)
        }
    }

    @Test fun firstPlay404RequiresAnHttpStatusRatherThanADuration() {
        assertEquals("404", soloistCommandFailure(IllegalStateException(
            "command failed: Requested entity was not found { Response status code: 404 Not Found }")))
        assertEquals("403", soloistCommandFailure(IllegalStateException("Response status code: 403 Forbidden")))
        assertEquals("IllegalStateException", soloistCommandFailure(IllegalStateException("Timed out after 404 ms")))
    }

    @Test fun firstPlay404SearchKeepsTheListAndRepeat() = Rig(false).use { r ->
        r.refusal = "404"
        r.allowConnect = false
        r.player.stageHandover(items(1, 2, 3), 0, 0, null, false, Player.REPEAT_MODE_ALL)
        r.player.play()
        r.settle()
        r.allowConnect = true
        r.waitCommands(2_500)
        assertEquals(2, r.plays.size)
        assertEquals(r.plays.first(), r.plays.last())
        assertEquals(Player.REPEAT_MODE_ALL, r.plays.last().repeatMode)
        assertEquals(0, r.failures)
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

    @Test fun aPcAdditionObservedDuringAWriteCannotBeLost() = onDevice(FixtureSoloist(delayed = true)) { r ->
        val d = requireNotNull(r.device)
        r.search(1, 2, 3)
        d.enqueue(track(9))
        r.says(d.window())
        r.waitMs(1_100)
        d.flush()
        d.delayed = false
        r.says(d.window())
        r.waitMs(6_000)
        val expected = listOf(1, 9, 2, 3).map(::track)
        assertEquals(expected, r.player.handover()?.items?.map { it.mediaId })
        assertEquals(expected, d.queue)
        assertEquals(0, r.failures)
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
            val d = FixtureSoloist()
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
            val d = FixtureSoloist()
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
        val d = FixtureSoloist(asSent = true)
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

    @Test fun manualRowsSurviveSearchAndMixAndAreConsumedExactlyOnce() {
        for (context in listOf(null, "spotify:album:record")) Rig(false).use { r ->
            val d = FixtureSoloist(asSent = true)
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

    @Test fun aRefusedReplacementReturnsTheWholeListAndOnlyThatOne() {
        Rig(false).use { r ->
            val d = FixtureSoloist(setQueue = FixtureSoloist.SetQueue.REJECT)
            r.device = d
            r.player.setMediaItems(items(1, 2, 3), 0, 7_000)
            r.player.play()
            r.deliver()
            repeat(10) { r.waitMs(1_000) }
            assertEquals(1, r.failures)
            assertEquals(listOf(1, 2, 3).map(::track), r.player.handover()?.items?.map { it.mediaId })
            assertEquals("a few tries, then no more", 3, d.replacements.size)
            d.setQueue = FixtureSoloist.SetQueue.ACCEPT
            r.player.setMediaItems(items(4, 5))
            r.player.play()
            r.deliver()
            assertEquals(1, r.failures)
            assertEquals(listOf(4, 5).map(::track), d.queue)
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
            r.device = FixtureSoloist(asSent = true).apply { play(SoloistMessages.connectPlay(r.plays.last())) }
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

    /** A2-9: a playlist shuffled on a PC, and a song that ends in the gap: the same songs follow, in the same order. */
    @Test fun aShuffledListFromAPcKeepsItsOrderAcrossTheGap() = afterTheGap("shuffle") { plays, player ->
        assertNull("asked for the playlist, Soloist would start it in its own order", plays.contextUri)
        assertTrue("the shuffle went off", player.shuffleModeEnabled)
    }

    /** And one in its own order goes on as that playlist. */
    @Test fun aListFromAPcGoesOnAsItsPlaylistAcrossTheGap() = afterTheGap("repeat_track") { plays, _ ->
        assertEquals("spotify:playlist:pc", plays.contextUri)
    }

    private fun afterTheGap(option: String, then: (SoloistPlayRequest, SoloistPlayer) -> Unit) = Rig(true).use { r ->
        val options = """{"shuffle":${option == "shuffle"},"repeat":"off"}"""
        r.says("""{"type":"playback_state","status":"playing","item":{"uri":"${track(3)}","decorations":{"playback":{"duration_ms":200000}}},""" +
            """"context":{"uri":"spotify:playlist:pc"},"options":$options,""" +
            """"position":{"position_ms":199500,"timestamp_ms":${System.currentTimeMillis()},"speed":0}}""")
        r.says("""{"type":"queue_changed","upcoming":[{"source":"context","item":{"uri":"${track(1)}"}},""" +
            """{"source":"context","item":{"uri":"${track(2)}"}}]}""")
        assertTrue(r.player.goToAwaitedSong())
        r.settle()
        assertEquals(track(1), r.player.currentMediaItem?.mediaId)
        assertTrue(r.player.resumeStarved())
        r.settle()
        val play = r.plays.last()
        assertEquals(listOf(track(3), track(1), track(2)), play.uris)
        assertEquals(1, play.index)
        assertEquals(0L, play.positionMs)
        assertFalse(play.shuffleContext)
        then(play, r.player)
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
            r.waitMs(1_000)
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
            val device = FixtureSoloist(asSent = true, repeatContext = true, shuffle = true)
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
        for (copies in listOf(1, 3)) {
            Rig(withFocus = false).use { r ->
                val device = FixtureSoloist(asSent = true, contextCopies = copies)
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

    /** D-6: whose names the songs queued by hand have on the device, and never which. */
    @Test fun theLogTellsWhoNamedTheSongsAdded() {
        for ((codes, kind) in listOf(FixtureSoloist.Codes.NEW to "other", FixtureSoloist.Codes.REUSED to "qN")) Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                r.device = FixtureSoloist(asSent = true, codes = codes)
                r.playlist(0..5)
                r.waitMs(6_000)
                r.player.addMediaItems(items(7, 8))
                r.deliver()
                r.says(r.device!!.window())
                r.waitMs(6_000)
                val read = r.log.readLines().last { "queue read" in it }
                assertTrue(read, "added=2 names=$kind:2 ws_names=$kind:2 old_names=0" in read)
                assertFalse("a name is in the log", "device-" in read || Regex("\\bq\\d").containsMatchIn(read))
            }
        }
    }

    /** Tomorrow's reading on the phone: each answer to `set_queue` leaves its own lines. */
    @Test fun theLogTellsWhatBecameOfTheQueue() {
        for (accepted in listOf(true, false)) Rig(true).use { r ->
            SoloistTestFeed(r.audio).use { feed ->
                r.pcm = feed
                val fixture = FixtureSoloist(setQueue = if (accepted) FixtureSoloist.SetQueue.ACCEPT else FixtureSoloist.SetQueue.REJECT)
                r.device = fixture
                r.search(1, 2, 3)
                r.says(fixture.window())
                r.waitMs(9_000)
                val lines = r.log.readLines().filter { " S2 " in it }
                val text = lines.joinToString("\n")
                fun said(part: String) = assertTrue("$part\n$text", lines.any { part in it })
                fun silent(part: String) = assertFalse("$part\n$text", part in text)
                said("queue read connect=0 ws=")
                said("set_queue sending ours=2 manual=0")
                if (accepted) {
                    assertEquals(text, 1, lines.count { "set_queue sending" in it })
                    said("set_queue delivery=accepted ms=")
                    val read = lines.last { "ours=" in it && "queue read" in it }
                    assertTrue(text, Regex("connect=2 ws=-?\\d+ last=queue owned=2 ours=2/2 uid=same:2 " +
                        "provider=queue:2 is_queued=true:2 revision=changed after_ms=\\d+").containsMatchIn(read))
                    said("queue confirmed ours=2 manual=0")
                    silent("leaving Soloist")
                } else {
                    said("set_queue delivery=refused ms=")
                    said(" reason=403")
                    silent("queue confirmed")
                    said("leaving Soloist reason=\"set_queue refused, 403\" to=librespot")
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
                    val d = FixtureSoloist(asSent = true)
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
                assertFalse("repeat=$repeat\n" + r.notes(), track(200) in d.future)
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
                val d = FixtureSoloist(asSent = true)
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
            val d = FixtureSoloist(asSent = true)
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
                assertEquals("written again over the new picture", 0, r.failures)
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
                val d = FixtureSoloist(asSent = true)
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
                assertEquals(text, 1, lines.count { "leaving Soloist reason=\"queue not settled in 20 s, $cause\" to=librespot" in it })
                assertFalse(text, "set_queue sending" in text)
                assertFalse(text, "spotify:" in text || "lost50" in text)
            }
        }
    }

    @Test fun nextRightAfterASearchDoesNotWaitForItsQueueToShow() = onDevice(FixtureSoloist(delayed = true)) { r ->
        val d = requireNotNull(r.device)
        r.search(1, 2, 3, 4)
        assertEquals(1, d.replacements.size)
        r.player.seekToNextMediaItem()
        r.settle()
        assertEquals(2, r.plays.size)
        r.deliver()
        // The first answer comes with the second song already there.
        d.flush()
        d.delayed = false
        r.waitMs(4_000)
        assertEquals(listOf(2, 3, 4).map(::track), d.queue)
        assertEquals(0, r.failures)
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

    /** What the private log of a test build says of the queue. */
    private fun Rig.notes() = log.takeIf { it.exists() }?.readLines().orEmpty()
        .filter { " S2 " in it && "Soloist {" !in it && "Connect {" !in it }.joinToString("\n") { it.take(200) }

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

    @Test fun aLostCleanupIsNotConfirmedByTheRowsItKept() = onDevice(FixtureSoloist()) { r ->
        val d = requireNotNull(r.device)
        r.search(1, 2, 3)
        r.waitMs(4_000)
        r.addManual(101)
        r.waitMs(4_000)
        assertEquals(listOf(101, 2, 3).map(::track), d.future)
        d.delayed = true // lost
        r.playlist(11..14)
        repeat(21) { r.waitMs(1_000); r.says(d.window(0)) }
        assertTrue("the search is still on the device", track(2) in d.future)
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
        repeat(22) { r.waitMs(1_000); r.says(d.window(0)) }
        assertEquals("the screen shows what will play", d.queue, List(r.player.mediaItemCount) { r.player.getMediaItemAt(it).mediaId })
        assertEquals(0, r.failures)
    }

    /** A window with the rows of the search [1, 2, 3], as the device would show them. */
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

    @Test fun nothingIsWrittenAgainWhileConnectStandsStill() = onDevice(FixtureSoloist(checkRevision = false)) { r ->
        val d = requireNotNull(r.device)
        r.freezeAtTheFirstWrite()
        r.search(1, 2, 3)
        repeat(40) {
            r.waitMs(1_000)
            if (it == 10) d.enqueue(track(99))
            r.says(d.window(0))
        }
        assertEquals(1, r.failures)
        assertEquals(1, d.replacements.size)
        assertTrue("the PC's song is still there", track(99) in d.future)
    }

    @Test fun aMixAfterASocketConfirmationKnowsWhatMayBeWaiting() {
        onDevice(FixtureSoloist()) { r ->
            val d = requireNotNull(r.device)
            r.freezeAtTheFirstWrite()
            r.search(1, 2, 3)
            repeat(7) { r.waitMs(1_000); if (it < 2) r.says(d.window(0)) }
            assertEquals(0, r.failures)
            r.playlist(11..14)
            r.waitMs(3_000)
            r.says(d.advance())
            assertEquals(track(2), d.uri)
            assertEquals(1, r.failures)
            assertEquals(track(12), r.player.currentMediaItem?.mediaId)
        }
    }

    // ------------------------------------------------------------ a device as the one of 17/12

    private fun live(d: FixtureSoloist = FixtureSoloist(autoplay = 58, lagMs = 600), body: (Rig, FixtureSoloist) -> Unit) =
        onDevice(d) { r ->
            r.live = true
            body(r, d)
        }

    private fun Rig.touch(ids: List<Int>, at: Int, context: String? = MIX) {
        val list = items(*ids.toIntArray()).map { item ->
            if (context == null) return@map item
            val extras = android.os.Bundle().apply {
                putString(dev.lelonio.square.ui.EXTRA_CONTEXT_URI, context)
                putBoolean(dev.lelonio.square.ui.EXTRA_CONTEXT_ORDERED, true)
            }
            item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(extras).build()).build()
        }
        player.setMediaItems(list, at, 0L)
        player.play()
        settle()
    }

    private fun Rig.shown() = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
    private fun Rig.coming() = shown().drop(player.currentMediaItemIndex + 1)
    private fun tracks(vararg ids: Int) = ids.map(::track)

    /** The song in front is the device's, and what follows here is what follows there. */
    private fun Rig.agrees(d: FixtureSoloist, why: String = "") {
        val said = "$why\n${notes()}"
        assertEquals(said, d.uri, player.currentMediaItem?.mediaId)
        val there = d.future.filterNot { "auto" in it }
        // A song from the PC that came up before it was seen: Soloist's own window, with its choices.
        val here = if (player.showsSoloistQueue) coming().filterNot { "auto" in it } else coming()
        if (d.repeatContext || player.repeatMode == androidx.media3.common.Player.REPEAT_MODE_ALL) {
            val n = minOf(there.size, here.size, 80)
            assertEquals(said, there.take(n), here.take(n))
        } else if (shown().size > 78 && plays.last().internalList) {
            // A long list of the app's: the device has its next part, filled again at half.
            assertEquals(said, there, here.take(there.size))
            assertTrue(said, there.size in minOf(39, here.size)..78)
        } else assertEquals(said, there.take(80), here.take(80)) // Connect shows no more, and a shuffled rest is unknown
    }

    /** Songs chosen while the music plays load one after the other: the network has nothing to do with it. */
    @Test fun choosingSongsDoesNotLowerTheQuality() = live { r, d ->
        for (first in listOf(1, 11, 21, 31)) {
            r.touch((first..first + 4).toList(), at = 0)
            r.waitMs(5_000)
        }
        val high = dev.lelonio.square.playback.soloist.SoloistQuality.VERY_HIGH
        assertEquals(high, r.engine.qualityWatch.effective(high))
        repeat(2) { // the same song stops twice: that is the network
            r.says("""{"type":"playback_changed","status":"buffering"}""")
            r.says("""{"type":"playback_changed","status":"playing"}""")
        }
        assertTrue(r.engine.qualityWatch.effective(high) < high)
        assertEquals(track(31), d.uri)
    }

    /** Their Mix is not ours: the song touched is not in it, and the first of theirs starts. */
    @Test fun theSongTouchedStartsThoughTheirMixLacksIt() = live { r, d ->
        d.catalog[MIX] = tracks(11, 1, 2, 3, 12, 13, 14)
        r.touch((1..8).toList(), at = 5)
        assertEquals(track(6), d.uri)
        assertEquals(2, r.plays.size)
        val heard = mutableListOf(d.uri)
        repeat(700) {
            r.waitMs(1_000)
            if (heard.last() != d.uri) heard += d.uri
            if ("auto" !in d.uri.orEmpty()) assertEquals(d.uri, r.player.currentMediaItem?.mediaId)
        }
        assertEquals("ours, once each, and nothing of theirs", tracks(6, 7, 8), heard.take(3))
        assertFalse(heard.drop(3).any { it in tracks(1, 2, 3, 6, 7, 8, 11) })
        assertEquals(0, r.failures)
        assertTrue(r.notes(), "another song than the one asked started" in r.notes())
        assertFalse("lost" in r.notes() || "spotify" in r.notes())
        // Known by now: no wrong start at all.
        r.touch((1..8).toList(), at = 5)
        assertEquals(3, r.plays.size)
        assertEquals(track(6), d.uri)
    }

    @Test fun theWrongSongIsNotHeard() = Rig(true).use { r -> SoloistTestFeed(r.audio).use { feed ->
        val d = FixtureSoloist(active = true)
        r.device = d
        d.catalog[MIX] = tracks(11, 1, 2)
        r.touch((1..8).toList(), at = 5)
        feed.write()
        val writes = r.audio.audioWriteRevision
        val first = r.plays.single()
        d.start(SoloistMessages.connectPlay(first), r::says)
        assertEquals(track(11), d.uri)
        feed.write()
        assertEquals("silence until the song asked for", writes, r.audio.audioWriteRevision)
        assertEquals(track(6), r.player.currentMediaItem?.mediaId)
        assertTrue(r.player.playWhenReady)
        assertEquals(2, r.plays.size)
        r.deliver()
        feed.write()
        assertTrue(r.audio.audioWriteRevision > writes)
    } }

    /** The first song of theirs is the one already playing: it starts again, and that is not an old echo. */
    @Test fun theSongTouchedStartsThoughTheirFirstWasAlreadyPlaying() = live { r, d ->
        d.catalog[MIX] = tracks(1, 2, 3, 11, 12)
        r.touch((1..8).toList(), at = 0)
        r.waitMs(60_000)
        assertEquals(1, r.plays.size)
        r.touch((1..8).toList(), at = 6)
        r.waitMs(5_000)
        assertEquals(track(7), d.uri)
        r.agrees(d)
        assertEquals(0, r.failures)
    }

    @Test fun theQueueShownIsTheOneThatPlays() = live { r, d ->
        d.catalog[MIX] = tracks(11, 3, 1, 12, 5, 13)
        r.touch((1..8).toList(), at = 2)
        r.waitMs(6_000)
        assertEquals("their playlist, with its context", 1, r.plays.size)
        assertTrue(d.replacements.isEmpty())
        assertEquals(tracks(1, 12, 5, 13), r.coming())
        r.agrees(d)
        val unknown = r.player.getMediaItemAt(r.player.currentMediaItemIndex + 2)
        assertEquals("Their lost12", unknown.mediaMetadata.title)
        assertEquals(MIX, unknown.mediaMetadata.extras?.getString(dev.lelonio.square.ui.EXTRA_CONTEXT_URI))
        assertEquals("Song 1", r.player.getMediaItemAt(r.player.currentMediaItemIndex + 1).mediaMetadata.title)
        assertTrue(r.notes(), Regex("the device's list differs rows=\\d+/\\d+ unknown=2").containsMatchIn(r.notes()))
        assertFalse("lost" in r.notes() || "spotify" in r.notes())
        for (next in listOf(1, 12, 5, 13)) {
            if (next % 2 == 0) r.player.seekToNextMediaItem() else r.waitMs(200_000)
            r.waitMs(3_000)
            assertEquals(track(next), d.uri)
            r.agrees(d, "at $next")
        }
        assertEquals(0, r.failures)
    }

    @Test fun aPlaylistAsTheirsKeepsItsContextAndItsRows() = live(FixtureSoloist(autoplay = 58, lagMs = 600, asSent = true)) { r, d ->
        for (repeat in listOf(0, androidx.media3.common.Player.REPEAT_MODE_ALL)) for (size in listOf(8, 150)) {
            r.player.repeatMode = repeat
            r.touch((1..size).toList(), at = 2)
            val before = List(size) { r.player.getMediaItemAt(it) }
            r.waitMs(6_000)
            repeat(5) { r.player.seekToNextMediaItem(); r.waitMs(1_500) }
            assertEquals(tracks(*(1..size).toList().toIntArray()), r.shown())
            assertTrue(before.zip(List(size) { r.player.getMediaItemAt(it) }).all { (a, b) -> a === b })
            assertEquals(track(8), d.uri)
            assertFalse("differs" in r.notes())
        }
        assertEquals(4, r.plays.size)
        assertTrue(r.plays.all { it.contextUri == MIX })
        assertTrue(d.replacements.isEmpty())
    }

    @Test fun nextBeforeTheListsAreComparedGoesToTheSongOnScreen() = live { r, d ->
        d.catalog[MIX] = tracks(11, 1, 12, 2, 3)
        r.touch((1..8).toList(), at = 0)
        r.player.seekToNextMediaItem()
        r.settle()
        assertEquals(track(2), d.uri)
        assertFalse(SoloistMessages.skipNext() in r.sent)
        r.waitMs(6_000)
        r.agrees(d)
        assertEquals(0, r.failures)
    }

    @Test fun shuffleShowsTheOrderItPlays() = live { r, d ->
        r.touch((1..12).toList(), at = 3)
        r.waitMs(5_000)
        for (on in listOf(true, false)) {
            r.player.shuffleModeEnabled = on
            r.waitMs(8_000)
            r.agrees(d, "shuffle=$on")
        }
        // And from a PC.
        r.hear(d.live(SoloistMessages.setShuffle(true)))
        r.waitMs(8_000)
        r.agrees(d, "from a PC")
        assertEquals(1, r.plays.size)
    }

    // ------------------------------------------------------------ repeat all on a list of the app's

    @Test fun repeatAllOnASearchStartsOverFromTheFirstSong() = live { r, d ->
        r.player.repeatMode = androidx.media3.common.Player.REPEAT_MODE_ALL
        r.touch(listOf(1, 2, 3), at = 1, context = null)
        assertEquals(androidx.media3.common.Player.REPEAT_MODE_ALL, r.player.repeatMode)
        val heard = mutableListOf(d.uri)
        repeat(10) {
            r.waitMs(200_000)
            heard += d.uri
            assertEquals("the list as it is", tracks(1, 2, 3), r.shown())
            r.agrees(d, "song $it")
        }
        assertEquals(List(11) { track(1 + (1 + it) % 3) }, heard)
        assertEquals(0, r.failures)
        assertEquals(1, r.plays.size)
        assertFalse("the device would repeat the one song it was given", d.repeatContext)
        assertTrue("${d.replacements.size}", d.replacements.size <= 2)
        // The last song, then Next: the first, and a song queued by hand plays once.
        while (d.uri != track(3)) { r.player.seekToNextMediaItem(); r.waitMs(2_000) }
        r.addManual(50)
        r.waitMs(3_000)
        for (next in listOf(50, 1, 2, 3, 1)) {
            r.player.seekToNextMediaItem()
            r.waitMs(2_000)
            assertEquals(r.notes() + d.future.take(5), track(next), d.uri)
            assertEquals(track(next), r.player.currentMediaItem?.mediaId)
        }
        assertEquals(tracks(1, 2, 3), r.shown())
        assertEquals(1, r.plays.size)
    }

    @Test fun repeatAllCanBeTurnedOnAndOffWhileASearchPlays() = live { r, d ->
        val all = androidx.media3.common.Player.REPEAT_MODE_ALL
        r.touch(listOf(1, 2, 3), at = 2, context = null)
        r.waitMs(3_000)
        r.player.repeatMode = all
        r.waitMs(3_000)
        assertEquals(all, r.player.repeatMode)
        r.waitMs(200_000)
        assertEquals(track(1), d.uri)
        assertEquals(0, r.player.currentMediaItemIndex)
        r.player.repeatMode = 0
        r.waitMs(3_000)
        assertEquals(tracks(2, 3), d.future.filterNot { "auto" in it })
        // From a PC, which can only turn on the device's own.
        r.hear(d.live(SoloistMessages.setRepeat("context").last()))
        r.waitMs(4_000)
        assertEquals(all, r.player.repeatMode)
        assertFalse(d.repeatContext)
        repeat(3) { r.waitMs(200_000) }
        assertEquals(track(1), d.uri)
        assertEquals(0, r.failures)
        assertEquals(1, r.plays.size)
    }

    @Test fun repeatAllOnASingleSongIsTheDevicesOwn() = live { r, d ->
        r.player.repeatMode = androidx.media3.common.Player.REPEAT_MODE_ALL
        r.touch(listOf(1), at = 0, context = null)
        assertTrue(d.repeatContext)
        repeat(3) { r.waitMs(200_000); assertEquals(track(1), d.uri) }
        assertEquals(tracks(1), r.shown())
        assertTrue(d.replacements.isEmpty())
        r.addManual(9)
        r.waitMs(200_000)
        assertEquals(track(9), d.uri)
        r.waitMs(200_000)
        assertEquals(track(1), d.uri)
        assertEquals(tracks(1), r.shown())
        assertEquals(0, r.failures)
    }

    // ------------------------------------------------------------ the queue by hand, from here and from a PC

    private fun FixtureSoloist.without(id: Int) = takeOut(track(id))

    /** What the PC takes out stays out: a song queued by hand, one of the list, in a search and in a playlist. */
    @Test fun whatThePcTakesOutStaysOut() {
        for (context in listOf(null, MIX)) live(FixtureSoloist(autoplay = 58, lagMs = 600, asSent = true)) { r, d ->
            r.touch((1..6).toList(), at = 0, context = context)
            r.waitMs(3_000)
            for (id in listOf(21, 22)) { r.addManual(id); r.waitMs(3_000) }
            assertEquals(tracks(21, 22, 2, 3, 4, 5, 6), r.coming())
            for (gone in listOf(21, 4)) {
                r.hear(d.without(gone))
                r.waitMs(7_000)
                assertFalse("$context: $gone is back\n${r.notes()}", track(gone) in r.coming())
                r.agrees(d, "$context without $gone")
            }
            assertEquals(tracks(22, 2, 3, 5, 6), r.coming())
            assertEquals(0, r.failures)
        }
    }

    @Test fun quickRemovalsAreAllKept() {
        for (context in listOf(null, MIX)) live(FixtureSoloist(autoplay = 58, lagMs = 600, asSent = true)) { r, d ->
            r.touch((1..4).toList(), at = 0, context = context)
            r.waitMs(3_000)
            for (id in 21..25) r.addManual(id)
            r.waitMs(4_000)
            repeat(3) {
                r.player.removeMediaItem(2)
                r.settle()
                r.waitMs(100)
            }
            r.waitMs(8_000)
            assertEquals("$context", tracks(21, 25, 2, 3, 4), r.coming())
            r.agrees(d, "$context")
            assertEquals(0, r.failures)
        }
    }

    @Test fun aRemovalWhileTheNextListLoadsIsKept() {
        for (context in listOf(null, MIX)) live(FixtureSoloist(autoplay = 58, lagMs = 600, asSent = true)) { r, d ->
            r.touch((1..4).toList(), at = 0, context = context)
            r.waitMs(3_000)
            for (id in listOf(21, 22)) r.addManual(id)
            r.waitMs(4_000)
            r.live = false
            r.touch((5..8).toList(), at = 0, context = context)
            assertEquals(tracks(21, 22, 6, 7, 8), r.coming())
            r.player.removeMediaItem(1)
            r.settle()
            r.live = true
            r.hear(d.startLive(SoloistMessages.connectPlay(r.plays.last())))
            r.waitMs(6_000)
            assertEquals("$context", tracks(22, 6, 7, 8), r.coming())
            r.agrees(d, "$context")
        }
    }

    @Test fun draggedSongsStayWhereTheyAreLeft() {
        for (context in listOf(null, MIX)) live(FixtureSoloist(autoplay = 58, lagMs = 600, asSent = true)) { r, d ->
            r.touch((1..5).toList(), at = 0, context = context)
            r.waitMs(3_000)
            for (id in listOf(21, 22, 23)) r.addManual(id)
            r.waitMs(4_000)
            // Among the songs queued by hand.
            r.player.moveMediaItem(3, 1)
            r.waitMs(5_000)
            assertEquals("$context", tracks(23, 21, 22, 2, 3, 4, 5), r.coming())
            r.agrees(d, "$context, by hand")
            // A song of the list ahead of them, and one of theirs in the list.
            r.player.moveMediaItem(5, 1)
            r.waitMs(5_000)
            if (context != null) {
                // Spotify's playlist keeps its songs: the one dragged goes back.
                assertEquals(tracks(23, 21, 22, 2, 3, 4, 5), r.coming())
                r.agrees(d, "back")
                return@live
            }
            assertEquals("$context", tracks(3, 23, 21, 22, 2, 4, 5), r.coming())
            r.agrees(d, "$context, up")
            r.player.moveMediaItem(2, 6)
            r.waitMs(5_000)
            assertEquals("$context", tracks(3, 21, 22, 2, 4, 23, 5), r.coming())
            r.agrees(d, "$context, down")
            assertEquals(0, r.failures)
            assertEquals(1, r.plays.size)
        }
    }

    /** B asked for, then A again, and the old Play of B arrives while A plays. */
    @Test fun aWithdrawnPlayIsNotTheNextSong() = onDevice(FixtureSoloist(active = true)) { r ->
        val d = requireNotNull(r.device)
        r.touch(listOf(1, 2, 3), at = 1, context = MIX)
        r.touch(listOf(1, 2, 3), at = 0, context = MIX)
        r.deliver()
        r.waitMs(3_000)
        assertEquals(track(1), r.player.currentMediaItem?.mediaId)
        r.says(longState(1, 20_000))
        r.says(longState(2, 0))
        assertEquals("brought back to what was asked last", 1, r.failures)
        assertEquals(track(1), r.player.currentMediaItem?.mediaId)
        assertTrue(r.player.playbackRequested)
    }

    /** The same song, when it comes at the end of the one before or because it was asked for. */
    @Test fun afterAWithdrawnPlayTheNextSongStillComes() {
        for (asked in listOf(true, false)) live { r, d ->
            r.allowConnect = true
            r.touch(listOf(1, 2, 3), at = 1, context = MIX)
            r.touch(listOf(1, 2, 3), at = 0, context = MIX)
            r.waitMs(4_000)
            if (asked) r.player.seekToNextMediaItem() else {
                r.player.seekTo(190_000)
                r.waitMs(12_000)
            }
            r.waitMs(2_000)
            assertEquals(track(2), d.uri)
            assertEquals(track(2), r.player.currentMediaItem?.mediaId)
            assertEquals(0, r.failures)
        }
    }

    @Test fun aPlaceAskedForBeforeTheSoundIsTheOneLibrespotStartsFrom() = onDevice(FixtureSoloist(active = true)) { r ->
        r.pcm = null
        r.playlist(1..3)
        r.waitMs(3_000)
        r.player.seekTo(90_000)
        r.waitMs(40_000)
        assertEquals(1, r.failures)
        assertEquals(90_000L, r.player.currentPosition)
        assertEquals(90_000L, r.player.handover()?.positionMs)
    }

    /** A song shorter than the check of its queue: the device has nothing after it. */
    @Test fun aSongThatEndsBeforeItsQueueIsThereIsFollowedByTheNext() =
        live(FixtureSoloist(autoplay = 58, lagMs = 600, durationMs = 6_000)) { r, d ->
            d.visibleDevice = "pc" // no picture yet
            r.touch(listOf(1, 2, 3), at = 0, context = null)
            r.waitMs(7_000)
            assertEquals(track(2), d.uri)
            assertEquals(track(2), r.player.currentMediaItem?.mediaId)
            assertEquals(0, r.failures)
            assertEquals(2, r.plays.size)
            d.visibleDevice = d.device
            r.waitMs(5_500)
            assertEquals(track(3), d.uri)
            assertEquals(track(3), r.player.currentMediaItem?.mediaId)
            assertEquals(0, r.failures)
        }

    /**
     * Any sequence of gestures on a device as the real one, whose Mix is not
     * ours. After each: the song touched is the one that plays, the queue
     * shown is the device's, each song queued by hand is there once, and
     * nothing has gone to librespot.
     */
    @Test fun seededGesturesOnADeviceWithAListOfItsOwn() {
        val all = androidx.media3.common.Player.REPEAT_MODE_ALL
        val covered = mutableSetOf<String>()
        repeat(210) { round ->
            val random = kotlin.random.Random(0x525800 + round)
            val trace = mutableListOf<String>()
            val home = folder.newFolder()
            val d = FixtureSoloist(autoplay = 58, lagMs = 600, durationMs = 30_000)
            // Late answers, as on a busy phone: the words of a Play after the one that follows it.
            val late = listOf(0L, 0L, 150L, 400L)[random.nextInt(4)]
            val jitter = kotlin.random.Random(round)
            d.replyMs = { if (late == 0L) 0L else jitter.nextLong(late) }
            // The song before started again, or still going? With a song just begun it can't be told
            // before 3 s (R5, OLD_MS): so long the sound stays shut, and then the song asked plays.
            val started = 3_500 + 4 * late
            var theirs = false
            var id = 0
            var users = emptyList<Int>()
            val played = mutableSetOf<String?>()
            var saved: Triple<List<MediaItem>, Int, Int>? = null
            repeat(2) { opening -> Rig(true, home).use { r -> SoloistTestFeed(r.audio).use { feed ->
                r.device = d
                r.pcm = feed
                r.live = true
                var allowed = emptySet<String?>()
                try {
                    fun touch(kind: String) {
                        val ours = List(if (random.nextInt(4) == 0) 100 else 4 + random.nextInt(5)) { ++id }
                        val at = random.nextInt(minOf(ours.size, 60))
                        trace += "$kind(${ours.first()}..${ours.last()} at ${ours[at]})"
                        when (kind) {
                            "search" -> r.touch(ours, at, context = null)
                            "playlist" -> { d.catalog.remove(MIX); r.touch(ours, at) }
                            else -> {
                                // Songs missing, songs of theirs, another order.
                                val kept = ours.filter { random.nextInt(3) > 0 }.let { if (random.nextBoolean()) it.shuffled(random) else it }
                                d.catalog[MIX] = (kept + List(1 + random.nextInt(4)) { ++id }).map(::track)
                                    .let { if (random.nextBoolean()) it.shuffled(random) else it }
                                r.touch(ours, at)
                            }
                        }
                        allowed = (ours.map(::track) + d.catalog[MIX].orEmpty() + FixtureSoloist.THEIRS).toSet()
                        theirs = false
                        if (kind != "playlist" && random.nextInt(3) == 0 && at < ours.lastIndex && users.isEmpty()) {
                            trace += "next at once"
                            covered += "next at once $kind"
                            // The one on screen: shuffled, if shuffle is on and their list lacks the song.
                            val wanted = r.coming().first()
                            if (!r.player.shuffleModeEnabled) assertEquals(track(ours[at + 1]), wanted)
                            r.player.seekToNextMediaItem()
                            r.waitMs(started)
                            assertEquals(wanted, d.uri)
                        } else {
                            r.waitMs(started)
                            assertEquals(track(ours[at]), d.uri)
                        }
                    }

                    fun check() {
                        assertEquals("failures\n${r.notes()}", 0, r.failures)
                        r.agrees(d)
                        assertTrue("${d.uri} is of another list", d.uri in allowed || d.uri == track(users.firstOrNull() ?: -1) || d.uri in played)
                        val by = r.coming().filter { it in users.map(::track) }
                        assertEquals("queued by hand", users.map(::track), by)
                        assertEquals(users.map(::track), r.coming().take(users.size))
                        assertTrue(r.player.playWhenReady)
                        assertFalse(!theirs && d.repeatContext && r.plays.last().internalList && r.shown().size > 1 + users.size)
                        if (theirs) assertTrue("the PC's list is shown", r.player.showsSoloistQueue)
                    }
                    /** What was queued by hand and has come up. */
                    fun heard() {
                        while (users.isNotEmpty() && track(users.first()) !in d.future) {
                            played += track(users.first())
                            users = users.drop(1)
                        }
                    }

                    saved?.let { (items, index, repeat) ->
                        trace += "reopened"
                        theirs = false
                        r.player.repeatMode = repeat
                        allowed = items.map { it.mediaId }.toSet() + d.catalog[MIX].orEmpty()
                        r.player.setMediaItems(items, index, 0L)
                        r.player.play()
                        r.settle()
                        assertEquals(items[index].mediaId, d.uri)
                    } ?: touch(listOf("search", "mix", "playlist").random(random))
                    r.waitMs(9_000)
                    check()
                    repeat(6 + random.nextInt(6)) {
                        if ("auto" in d.uri.orEmpty() || r.coming().isEmpty() && d.future.all { "auto" in it }) {
                            touch(listOf("search", "mix", "playlist").random(random))
                            r.waitMs(9_000)
                            heard()
                        }
                        val action = listOf("touch", "phone", "pc", "pc takes out", "remove", "drag", "next", "songs go by",
                            "repeat", "shuffle", "pause", "pc shuffles", "pc plays")[random.nextInt(13)]
                        trace += action
                        val internal = r.plays.last().internalList
                        covered += action + if (theirs) " theirs" else if (internal) " search" else " playlist"
                        when (action) {
                            "touch" -> touch(listOf("search", "mix", "playlist").random(random))
                            "phone" -> { users = users + ++id; r.addManual(id) }
                            "pc" -> { users = users + ++id; d.enqueue(track(id)); r.hear(listOf(d.window())) }
                            "pc takes out" -> if (users.isNotEmpty()) {
                                val gone = users.random(random)
                                users = users - gone
                                r.hear(d.takeOut(track(gone)))
                            }
                            "remove" -> if (users.isNotEmpty()) {
                                val at = random.nextInt(users.size)
                                users = users - users[at]
                                r.player.removeMediaItem(r.player.currentMediaItemIndex + 1 + at)
                            }
                            "drag" -> if (users.size > 1) {
                                val from = random.nextInt(users.size)
                                val to = random.nextInt(users.size)
                                users = users.toMutableList().apply { add(to, removeAt(from)) }
                                val first = r.player.currentMediaItemIndex + 1
                                r.player.moveMediaItem(first + from, first + to)
                            }
                            "next" -> repeat(1 + random.nextInt(3)) {
                                if (r.coming().isEmpty()) return@repeat
                                val wanted = r.coming().first()
                                r.player.seekToNextMediaItem()
                                r.settle()
                                assertEquals(wanted, d.uri)
                                r.waitMs(700)
                            }
                            "songs go by" -> repeat(if (internal && r.player.repeatMode == all) 12 else 2) {
                                if (r.player.repeatMode == all || r.coming().isNotEmpty()) r.waitMs(30_000)
                            }
                            "repeat" -> {
                                r.player.repeatMode = if (r.player.repeatMode == all) 0 else all
                                trace += "to ${r.player.repeatMode}"
                            }
                            "shuffle" -> r.player.shuffleModeEnabled = !r.player.shuffleModeEnabled
                            "pc shuffles" -> r.hear(d.live(SoloistMessages.setShuffle(!d.shuffle)))
                            "pc plays" -> {
                                val list = List(3 + random.nextInt(6)) { track(++id) }
                                trace += "${list.size} of theirs"
                                r.hear(d.pcPlays(list, "spotify:playlist:pc$id"))
                                allowed = allowed + list
                                theirs = true
                            }
                            "pause" -> {
                                r.player.pause()
                                r.waitMs(2_000)
                                assertFalse(d.sounding)
                                r.player.play()
                                r.waitMs(2_000)
                                assertTrue(d.sounding)
                            }
                        }
                        r.waitMs(9_000)
                        // Not while a song has just changed.
                        while (d.positionMs < 6_000) r.waitMs(1_000)
                        heard()
                        if ("auto" !in d.uri.orEmpty()) check()
                    }
                    if ("auto" in d.uri.orEmpty()) touch("search").also { r.waitMs(9_000); heard() }
                    // As the service saves it: somebody else's list without Spotify's choices after it.
                    saved = r.player.handover()?.takeIf { r.player.showsSoloistQueue }?.let { Triple(it.items, it.index, r.player.repeatMode) }
                        ?: Triple(List(r.player.mediaItemCount) { r.player.getMediaItemAt(it) }, r.player.currentMediaItemIndex, r.player.repeatMode)
                    r.player.pause()
                    r.settle()
                } catch (failure: Throwable) {
                    throw AssertionError("round=$round late=$late trace=$trace\n${r.notes().lines().takeLast(25).joinToString("\n")}", failure)
                }
            } } }
        }
        assertTrue("next at once search" in covered && "next at once mix" in covered)
        for (case in listOf("songs go by", "phone", "pc", "pc takes out", "remove", "drag", "next", "repeat", "shuffle", "pc shuffles", "pc plays"))
            for (list in listOf("search", "playlist", "theirs")) assertTrue("$case $list", "$case $list" in covered)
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

    // ------------------------------------------------------------ after the review of giro 8

    private fun Rig.pcPlays(d: FixtureSoloist, ids: List<String>, link: String = "spotify:playlist:pc") {
        hear(d.pcPlays(ids, link))
    }

    private fun FixtureSoloist.coming() = future.filterNot { "auto" in it }

    /** Alessio's everyday case: Repeat always on, a search here, then a playlist chosen on the PC. */
    @Test fun aPlaylistChosenOnThePcPlaysAloneAndGoesRound() = live { r, d ->
        r.player.repeatMode = androidx.media3.common.Player.REPEAT_MODE_ALL
        r.touch(listOf(1, 2, 3), at = 0, context = null)
        r.waitMs(5_000)
        r.pcPlays(d, tracks(50, 51, 52))
        r.waitMs(6_000)
        assertEquals(track(50), r.player.currentMediaItem?.mediaId)
        assertEquals("the queue shown is theirs", tracks(51, 52), r.coming().take(2))
        assertTrue("repeat all stays on, now on the device", d.repeatContext)
        assertEquals(androidx.media3.common.Player.REPEAT_MODE_ALL, r.player.repeatMode)
        val heard = mutableListOf(d.uri)
        repeat(5) { r.waitMs(200_000); heard += d.uri }
        assertEquals(tracks(50, 51, 52, 50, 51, 52), heard)
        // Next goes where the screen says, and a list chosen here is ours again.
        val next = r.coming().first()
        r.player.seekToNextMediaItem()
        r.waitMs(2_000)
        assertEquals(next, d.uri)
        r.touch(listOf(4, 5), at = 0, context = null)
        r.waitMs(5_000)
        assertEquals(tracks(5, 4, 5), d.future.take(3))
        assertEquals(tracks(4, 5), r.shown())
        assertEquals(0, r.failures)
    }

    /** Before the search's songs are confirmed on the device, the PC's choice still is the PC's. */
    @Test fun aChoiceOnThePcBeforeTheQueueIsSettledStaysOnSoloist() = live { r, d ->
        for (repeat in listOf(0, androidx.media3.common.Player.REPEAT_MODE_ALL)) for (after in listOf(0L, 400L, 1_200L)) {
            r.player.repeatMode = repeat
            r.touch(listOf(1, 2, 3), at = 0, context = null)
            r.waitMs(after)
            r.pcPlays(d, tracks(50, 51, 52))
            r.waitMs(8_000)
            assertEquals("$repeat $after ${r.notes()}", 0, r.failures)
            assertEquals(track(50), d.uri)
            assertEquals(track(50), r.player.currentMediaItem?.mediaId)
            assertTrue(r.player.playWhenReady)
            assertFalse("$repeat $after ${r.notes()}", d.future.any { it in tracks(1, 2, 3) })
        }
    }

    /** A Soloist that never names its context: Connect's picture tells a song of another one. */
    @Test fun aPlaylistChosenOnThePcIsSeenWithoutItsNameToo() {
        for (first in listOf(50, 2)) live(FixtureSoloist(autoplay = 58, lagMs = 600, calls = { "" })) { r, d ->
            r.player.repeatMode = androidx.media3.common.Player.REPEAT_MODE_ALL
            r.touch(listOf(1, 2, 3), at = 0, context = null)
            r.waitMs(5_000)
            r.pcPlays(d, tracks(first, 51, 52))
            r.waitMs(10_000)
            assertEquals(r.notes(), tracks(51, 52), d.coming().take(2))
            assertFalse(d.future.any { it in tracks(1, 2, 3) && it != track(first) })
            assertEquals(track(first), r.player.currentMediaItem?.mediaId)
            assertEquals(tracks(51, 52), r.coming().take(2))
            assertEquals(0, r.failures)
        }
    }

    @Test fun thePcsQueueByHandSurvivesOurCleanup() = live { r, d ->
        r.touch(listOf(1, 2, 3), at = 0, context = null)
        r.waitMs(5_000)
        r.addManual(9)
        r.waitMs(3_000)
        r.pcPlays(d, tracks(50, 51, 52))
        r.waitMs(8_000)
        assertEquals("ours by hand too: only the search goes", tracks(9, 51, 52), d.coming())
        assertEquals(tracks(9, 51, 52), r.coming().filterNot { "auto" in it })
    }

    /** A song queued by hand gone while the PC's playlist plays (taken out here, or heard) is not queued again by the next list. */
    @Test fun aSongByHandGoneAmongThePcsDoesNotComeBack() {
        for (how in listOf("removed", "heard")) live { r, d ->
            r.touch(listOf(1, 2, 3), at = 0, context = null)
            r.waitMs(5_000)
            r.addManual(9)
            r.waitMs(3_000)
            r.pcPlays(d, tracks(50, 51, 52))
            r.waitMs(8_000)
            assertEquals(tracks(9, 51, 52), r.coming().filterNot { "auto" in it })
            if (how == "removed") r.player.removeMediaItem(r.player.currentMediaItemIndex + 1) else r.player.seekToNextMediaItem()
            r.waitMs(9_000)
            assertFalse(how, track(9) in d.future)
            // One more, queued and taken out while theirs plays.
            r.addManual(10)
            r.waitMs(9_000)
            r.player.removeMediaItem(r.player.currentMediaItemIndex + 1)
            r.waitMs(9_000)
            assertEquals(how, tracks(51, 52), d.coming())
            d.catalog[MIX] = tracks(5, 6, 7)
            r.touch(listOf(5, 6, 7), at = 0)
            r.player.seekToNextMediaItem()
            r.waitMs(5_000)
            assertEquals(how, track(6), d.uri)
            assertEquals(how, tracks(7), r.coming())
            assertEquals(how, tracks(7), d.coming())
        }
    }

    /** The PC's playlist longer than the ten rows Soloist tells: all of it is shown, also after a song queued here. */
    @Test fun aLongListOfThePcsIsShownWhole() = live { r, d ->
        r.touch(listOf(1, 2, 3), at = 0, context = null)
        r.waitMs(5_000)
        r.pcPlays(d, (50..63).map(::track))
        r.waitMs(8_000)
        assertEquals((51..63).map(::track), r.coming().filterNot { "auto" in it })
        r.addManual(9)
        r.waitMs(8_000)
        assertEquals(listOf(track(9)) + (51..63).map(::track), r.coming().filterNot { "auto" in it })
        r.agrees(d)
    }

    /** After the PC's shuffle a song queued by hand is dragged among those of the playlist, as it is on screen. */
    @Test fun aDragAfterThePcsShuffleIsSent() = live(FixtureSoloist(autoplay = 58, lagMs = 600, asSent = true)) { r, d ->
        d.catalog[MIX] = tracks(1, 2, 3, 4, 5, 6, 7, 8)
        r.touch((1..8).toList(), at = 0)
        r.waitMs(5_000)
        for (id in listOf(21, 22)) { r.addManual(id); r.waitMs(3_000) }
        r.hear(d.live(SoloistMessages.setShuffle(true)))
        r.waitMs(9_000)
        val shown = r.coming()
        assertEquals(tracks(21, 22), shown.take(2))
        r.agrees(d, "shuffled")
        // 21 after 22, before the first of the playlist in its new order.
        val first = r.player.currentMediaItemIndex + 1
        r.player.moveMediaItem(first, first + 1)
        r.waitMs(5_000)
        assertFalse(r.notes(), "edit not sent" in r.notes())
        assertEquals(listOf(track(22), track(21)) + shown.drop(2), r.coming())
        r.agrees(d, "dragged")
    }

    /** Saved while it plays, the song queued by hand is not of the PC's playlist: it starts again as itself. */
    @Test fun aSongByHandAmongThePcsIsNotOfItsPlaylist() = live { r, d ->
        r.touch(listOf(1, 2, 3), at = 0, context = null)
        r.waitMs(5_000)
        r.addManual(9)
        r.waitMs(3_000)
        r.pcPlays(d, tracks(50, 51, 52))
        r.waitMs(8_000)
        r.player.seekToNextMediaItem()
        r.waitMs(3_000)
        assertEquals(track(9), d.uri)
        val saved = requireNotNull(r.player.handover())
        val playing = saved.items[saved.index]
        assertEquals(track(9), playing.mediaId)
        assertNull(playing.mediaMetadata.extras?.getString(dev.lelonio.square.ui.EXTRA_CONTEXT_URI))
        val of = saved.items.first { it.mediaId == track(51) }
        assertEquals("spotify:playlist:pc", of.mediaMetadata.extras?.getString(dev.lelonio.square.ui.EXTRA_CONTEXT_URI))
        r.player.pause()
        r.settle()
        val notes = r.notes().length
        r.player.setMediaItems(saved.items, saved.index, 0L)
        r.player.play()
        r.settle()
        assertEquals(track(9), d.uri)
        r.waitMs(5_000)
        assertEquals(track(9), d.uri)
        assertFalse(r.notes(), "another song than" in r.notes().drop(notes))
    }

    /** What must never be taken for somebody else's. */
    @Test fun ourOwnListIsNotTakenForSomebodyElses() {
        val all = androidx.media3.common.Player.REPEAT_MODE_ALL
        // Soloist's own name for a context, and for a song given alone.
        for (calls in listOf<(String) -> String>({ it }, { it.replace("spotify:playlist:", "spotify:user:x:playlist:") },
            { "spotify:internal:" + it.hashCode() }, { "" })) for (context in listOf(MIX, null)) for (repeat in listOf(0, all))
            live(FixtureSoloist(autoplay = 58, lagMs = 600, calls = calls, asSent = true)) { r, d ->
                r.player.repeatMode = repeat
                r.touch(listOf(1, 2, 3), at = 0, context = context)
                r.waitMs(5_000)
                r.addManual(9)
                r.waitMs(3_000)
                for (next in listOf(9, 2, 3)) {
                    r.waitMs(200_000)
                    assertEquals(track(next), d.uri)
                    assertEquals(track(next), r.player.currentMediaItem?.mediaId)
                }
                assertEquals(tracks(1, 2, 3), r.shown())
                r.waitMs(200_000)
                if (repeat == all) assertEquals(track(1), d.uri) else assertTrue("auto" in d.uri.orEmpty())
                assertFalse(r.notes(), "somebody else" in r.notes())
                assertEquals(0, r.failures)
            }
    }

    /** News of the choice before, late: this one is still ours. */
    @Test fun lateNewsOfTheListBeforeIsNotSomebodyElsesChoice() = live { r, d ->
        r.touch(listOf(1, 2, 3), at = 0)
        r.waitMs(5_000)
        val late = d.live(SoloistMessages.getState())
        d.calls = { MIX } // the new song, and still the old name
        r.hear(late)
        r.touch(listOf(4, 5, 6), at = 0, context = null)
        r.waitMs(700)
        d.calls = { it }
        r.waitMs(8_000)
        assertEquals(r.notes(), tracks(5, 6), d.coming())
        assertEquals(tracks(4, 5, 6), r.shown())
        assertFalse(r.notes(), "somebody else" in r.notes())
        assertEquals(0, r.failures)
    }

    /** A row of the PC's queue touched here: that queue goes on from there, without our old list. */
    @Test fun aRowOfThePcsQueueStartsThatQueue() = live { r, d ->
        r.touch(listOf(1, 2, 3), at = 0, context = null)
        r.waitMs(5_000)
        r.pcPlays(d, tracks(50, 51, 52, 53))
        r.waitMs(8_000)
        r.player.seekTo(2, 0L)
        r.settle()
        r.waitMs(6_000)
        assertEquals(track(52), d.uri)
        assertEquals("spotify:playlist:pc", r.plays.last().contextUri)
        assertEquals(tracks(53), d.coming())
        assertEquals(0, r.failures)
    }

    private fun fromTheCatalogue(uri: String) = dev.lelonio.square.data.CatalogTrack(
        uri = uri, name = "Catalogue ${uri.substringAfterLast(':')}", artist = "An artist", artistUri = "spotify:artist:a",
        artists = listOf(dev.lelonio.square.data.CatalogArtist("An artist", "spotify:artist:a")),
        album = "A record", albumUri = "spotify:album:r", durationMs = 210_000,
        artworkUrl = "https://example.invalid/cover")

    /** R2. Cover, length, artist and record also for the songs only their playlist has, and nobody else's item is touched. */
    @Test fun theirSongsHaveTheirLinksToo() = live { r, d ->
        r.catalogue = ::fromTheCatalogue
        d.catalog[MIX] = tracks(1, 12, 2) + tracks(*(20..40).toList().toIntArray())
        r.touch(listOf(1, 2, 3), at = 0)
        val mine = r.player.getMediaItemAt(1)
        r.waitMs(8_000)
        assertEquals(tracks(1, 12, 2, 20), r.shown().take(4))
        assertTrue(mine === r.player.getMediaItemAt(2))
        assertFalse(track(2) in r.lookedUp)
        assertEquals("asked once", r.lookedUp.toSet().size, r.lookedUp.size)
        for (at in listOf(1, 3, 20)) { // Soloist names only the first ten
            val meta = r.player.getMediaItemAt(at).mediaMetadata
            assertTrue("$at ${meta.title}", meta.title.toString().startsWith("Catalogue"))
            assertEquals(210_000L, meta.durationMs)
            assertEquals("https://example.invalid/cover", meta.artworkUri.toString())
            val extras = requireNotNull(meta.extras)
            assertEquals("spotify:artist:a", extras.getString(dev.lelonio.square.ui.EXTRA_ARTIST_URI))
            assertEquals("spotify:album:r", extras.getString(dev.lelonio.square.ui.EXTRA_ALBUM_URI))
            assertEquals(MIX, extras.getString(dev.lelonio.square.ui.EXTRA_CONTEXT_URI))
            assertTrue(extras.getBoolean(dev.lelonio.square.ui.EXTRA_CONTEXT_ORDERED))
        }
        // A PC's playlist and a song it queues by hand.
        r.hear(d.run { enqueue(track(60)); listOf(window()) })
        r.waitMs(6_000)
        assertEquals("Catalogue lost60", r.player.getMediaItemAt(1).mediaMetadata.title)
        assertTrue(requireNotNull(r.player.getMediaItemAt(1).mediaMetadata.extras).getBoolean(dev.lelonio.square.ui.EXTRA_PLAY_NEXT))
        r.pcPlays(d, tracks(*(70..95).toList().toIntArray()))
        r.waitMs(8_000)
        assertTrue(r.player.showsSoloistQueue)
        assertEquals("Catalogue lost70", r.player.currentMediaItem?.mediaMetadata?.title)
        assertTrue(List(r.player.mediaItemCount) { r.player.getMediaItemAt(it).mediaMetadata.title }.all { it != null })
    }

    /** R3. [edit] takes song 3 out of a playlist; opened again, the queue is the one left. */
    private fun aSongTakenOutStaysOut(edit: (Rig, FixtureSoloist) -> Unit) {
        val saved = live2(edit)
        assertEquals(null, SoloistPlayer.contextOf(saved))
        assertEquals("still says where it comes from", MIX,
            saved.first().mediaMetadata.extras?.getString(dev.lelonio.square.ui.EXTRA_CONTEXT_URI))
        // Another process: nothing of the first one is left to help.
        live { r, d ->
            d.catalog[MIX] = tracks(1, 2, 3, 4, 5, 6)
            r.player.setMediaItems(saved, 0, 0L)
            r.player.play()
            r.waitMs(8_000)
            assertEquals(tracks(2, 4, 5, 6), r.coming())
            assertEquals(tracks(2, 4, 5, 6), d.coming())
        }
    }

    private fun live2(edit: (Rig, FixtureSoloist) -> Unit): List<MediaItem> {
        var saved = emptyList<MediaItem>()
        live { r, d ->
            d.catalog[MIX] = tracks(1, 2, 3, 4, 5, 6)
            r.touch((1..6).toList(), at = 0)
            r.waitMs(5_000)
            assertEquals(MIX, SoloistPlayer.contextOf(List(6, r.player::getMediaItemAt)))
            edit(r, d)
            r.waitMs(8_000)
            assertEquals(tracks(2, 4, 5, 6), r.coming())
            assertEquals(tracks(2, 4, 5, 6), d.coming())
            assertEquals(r.shown(), requireNotNull(r.player.handover()).items.map { it.mediaId })
            assertEquals("to librespot too", null, requireNotNull(r.player.handover()).contextUri)
            assertEquals(null, SoloistPlayer.contextOf(requireNotNull(r.player.handover()).items))
            saved = List(r.player.mediaItemCount, r.player::getMediaItemAt)
        }
        return saved
    }

    @Test fun aSongTakenOutHereStaysOut() = aSongTakenOutStaysOut { r, _ -> r.player.removeMediaItem(2) }

    @Test fun aSongTakenOutOnThePcStaysOut() = aSongTakenOutStaysOut { r, d -> r.hear(d.takeOut(track(3))) }

    /** Their version, another shuffle: the playlist is still that playlist. */
    @Test fun anotherOrderOfThePlaylistIsNoEdit() = live { r, d ->
        fun context() = SoloistPlayer.contextOf(List(r.player.mediaItemCount, r.player::getMediaItemAt))
        d.catalog[MIX] = tracks(1, 11, 2, 12, 3)
        r.touch(listOf(1, 2, 3), at = 0)
        r.waitMs(8_000)
        assertEquals(tracks(1, 11, 2, 12, 3), r.shown())
        assertEquals(MIX, context())
        for (on in listOf(true, false)) {
            r.player.shuffleModeEnabled = on
            r.waitMs(8_000)
            r.agrees(d)
            assertEquals(MIX, context())
        }
        r.hear(d.live(SoloistMessages.setShuffle(true)))
        r.waitMs(8_000)
        r.agrees(d)
        assertEquals(MIX, context())
        val next = r.coming()[1]
        r.hear(d.takeOut(next))
        r.waitMs(8_000)
        r.agrees(d)
        assertEquals("taken out of a shuffled one", null, context())
    }

    /** R4. The withdrawn song, reached by several steps, forward and back. */
    @Test fun quickStepsThroughAWithdrawnSongStayOnSoloist() = live { r, d ->
        r.live = false
        r.touch(listOf(1, 2, 3, 4, 5), at = 2)
        r.live = true
        r.touch(listOf(1, 2, 3, 4, 5), at = 0)
        r.waitMs(6_000)
        repeat(4) { r.player.seekToNextMediaItem() }
        r.settle()
        assertEquals(track(5), d.uri)
        r.waitMs(3_000)
        assertEquals(track(5), r.player.currentMediaItem?.mediaId)
        for (expected in listOf(4, 3)) {
            r.player.seekToPreviousMediaItem()
            r.settle()
            r.waitMs(1_000)
            assertEquals(r.notes(), track(expected), r.player.currentMediaItem?.mediaId)
        }
        assertEquals(track(3), d.uri)
        assertEquals(0, r.failures)
        // Asked for nothing: the same song out of turn is the withdrawn Play after all.
        r.player.seekToNextMediaItem()
        r.waitMs(3_000)
        r.says("""{"type":"track_changed","item":{"uri":"${track(3)}"}}""")
        assertEquals(1, r.failures)
    }

    /** The memory of the songs their playlist lacks, gone at each Play. */
    private fun Rig.forgetsWhatIsMissing() {
        val missing = engine.javaClass.methods.single { it.name.startsWith("getMissing") }.invoke(engine) as MutableSet<*>
        onPlay = { missing.clear() }
    }

    /** R5. A device that always starts another song: one more try, then librespot, whatever is remembered. */
    @Test fun aDeviceThatNeverStartsTheSongAskedIsNotAskedForever() {
        for (remembers in listOf(true, false)) for (playing in listOf(false, true)) live { r, d ->
            if (!remembers) r.forgetsWhatIsMissing()
            if (playing) {
                r.touch(listOf(21, 22), at = 0)
                r.waitMs(5_000)
            }
            val before = r.plays.size
            d.stubborn = track(99)
            r.touch(listOf(1, 2, 3), at = 1)
            r.waitMs(60_000)
            assertEquals("$remembers $playing ${r.notes()}", 2, r.plays.size - before)
            assertEquals(1, r.failures)
            assertEquals(track(2), r.player.currentMediaItem?.mediaId)
        }
    }

    /** R5. With another playlist playing, theirs without the song is seen at Soloist's first word on it. */
    @Test fun theSongTouchedStartsSoonAlsoWhileAnotherListPlays() = live { r, d ->
        r.touch(listOf(21, 22), at = 0, context = "spotify:playlist:other")
        r.waitMs(20_000)
        d.catalog[MIX] = tracks(11, 1, 2)
        r.touch((1..8).toList(), at = 5)
        assertEquals(track(6), d.uri)
        assertEquals(3, r.plays.size)
        r.waitMs(6_000)
        r.agrees(d)
        assertEquals(0, r.failures)
        // Their list of the next day has it: the context says so by playing it, and is asked for again.
        d.catalog[MIX] = tracks(1, 6, 2)
        r.touch((1..8).toList(), at = 0)
        r.waitMs(5_000)
        r.player.seekToNextMediaItem()
        r.waitMs(5_000)
        assertEquals(track(6), d.uri)
        r.touch((1..8).toList(), at = 5)
        r.waitMs(5_000)
        assertEquals(MIX, r.plays.last().contextUri)
        assertEquals(track(6), d.uri)
        assertEquals(5, r.plays.size)
    }

    /** R5. Next at once after a touch, and theirs lacks the next song: it starts the one touched, which is no echo. */
    @Test fun nextAtOnceToASongTheirListLacks() = live(FixtureSoloist(autoplay = 58, lagMs = 600, replyMs = { 150L })) { r, d ->
        d.catalog[MIX] = tracks(2, 4, 5, 6)
        r.touch(listOf(1, 2, 3, 4), at = 1)
        r.player.seekToNextMediaItem()
        r.waitMs(4_000)
        assertEquals(r.notes(), track(3), d.uri)
        assertEquals(track(3), r.player.currentMediaItem?.mediaId)
        assertEquals(0, r.failures)
    }

    /** R5. A list gone row by row is saved so: opened again, the song touched starts at once, not the context's first. */
    @Test fun aListGoneRowByRowIsSavedWithoutItsContext() {
        val home = folder.newFolder()
        val d = FixtureSoloist(autoplay = 58, lagMs = 600, replyMs = { 150L })
        d.catalog[MIX] = tracks(1, 2, 4, 5)
        var saved = emptyList<MediaItem>()
        repeat(2) { opening -> Rig(true, home).use { r -> SoloistTestFeed(r.audio).use { feed ->
            r.device = d
            r.pcm = feed
            r.live = true
            if (opening == 0) {
                r.touch(listOf(1, 2, 3, 4, 5), at = 2)
                r.waitMs(4_000)
                assertEquals(track(3), d.uri)
                assertTrue(r.notes(), "row by row" in r.notes())
                saved = List(r.player.mediaItemCount, r.player::getMediaItemAt)
                assertNull(SoloistPlayer.contextOf(saved))
                r.player.pause()
                r.settle()
            } else {
                r.player.setMediaItems(saved, 2, 0L)
                r.player.play()
                r.settle()
                assertEquals(track(3), d.uri)
                r.waitMs(4_000)
                assertEquals(track(3), d.uri)
                // The log is the one of the first opening too.
                assertEquals(r.notes(), 1, r.notes().split("another song than").size - 1)
                assertEquals(tracks(4, 5), r.coming())
            }
            assertEquals(0, r.failures)
        } } }
    }

    /** R5. A slow Play: the old song goes on, and that is no reason for another one. */
    @Test fun aSlowPlayIsNotAskedTwice() = onDevice(FixtureSoloist(active = true)) { r ->
        val d = requireNotNull(r.device)
        r.touch(listOf(1, 2, 3, 4, 5), at = 0)
        r.deliver()
        r.waitMs(30_000)
        r.player.seekToNextMediaItem()
        r.settle()
        d.advance()
        r.touch(listOf(1, 2, 3, 4, 5), at = 4)
        r.says("""{"type":"track_changed","item":{"uri":"${track(2)}"}}""")
        for (at in listOf(0, 1_000, 2_000)) {
            r.says(longState(2, 1_500L + at))
            r.waitMs(1_000)
        }
        assertEquals(r.notes(), 2, r.plays.size)
        r.deliver()
        assertEquals(track(5), r.player.currentMediaItem?.mediaId)
        assertEquals(track(5), d.uri)
        assertEquals(0, r.failures)
    }

    /** R8. The refusal of the choice before is not this one's. */
    @Test fun theRefusalOfAWithdrawnPlayDoesNotStopTheNewOne() {
        for (arrives in listOf(true, false)) onDevice(FixtureSoloist(active = true)) { r ->
            r.touch(listOf(1, 2, 3), at = 0)
            r.touch(listOf(4, 5, 6), at = 0)
            r.says("""{"type":"error","message":"playback_error"}""")
            assertEquals(0, r.failures)
            if (arrives) r.deliver() else r.pcm = null
            r.waitMs(3_000)
            assertEquals("$arrives", if (arrives) 0 else 1, r.failures)
            assertEquals(track(4), r.player.currentMediaItem?.mediaId)
        }
    }

    /** R8. Other errors, and those of a song already heard, stop nothing. */
    @Test fun anErrorOfAnotherKindDoesNotLeaveSoloist() = live { r, d ->
        r.touch(listOf(1, 2, 3), at = 0)
        r.says("""{"type":"error","message":"rejected"}""")
        r.waitMs(5_000)
        r.says("""{"type":"error","message":"playback_error"}""")
        r.waitMs(10_000)
        assertEquals(0, r.failures)
        assertEquals(track(1), d.uri)
    }

    /** R10. Repeat chosen on a PC too outlives the next Play from here. */
    @Test fun aNextDoesNotUndoThePcsRepeat() = live { r, d ->
        r.touch((1..12).toList(), at = 3)
        r.waitMs(6_000)
        r.hear(d.live(SoloistMessages.setRepeat("context").last()))
        r.settle()
        r.player.seekTo(6, 0)
        r.waitMs(6_000)
        assertEquals(2, r.plays.size)
        assertTrue(d.repeatContext)
        assertEquals(androidx.media3.common.Player.REPEAT_MODE_ALL, r.player.repeatMode)
    }

    /** R6. Shuffle on the app's own lists: every song once, the one queued by hand first, and back in order. */
    @Test fun shuffleOnASearchShufflesItAndTurningItOffPutsItBack() {
        val all = androidx.media3.common.Player.REPEAT_MODE_ALL
        val list = (1..20).map(::track)
        for (repeat in listOf(0, all)) for (fromPc in listOf(false, true)) live { r, d ->
            fun shuffle(on: Boolean) {
                if (fromPc) r.hear(d.live(SoloistMessages.setShuffle(on))) else r.player.shuffleModeEnabled = on
                r.waitMs(6_000)
                assertEquals(on, r.player.shuffleModeEnabled)
            }
            r.player.repeatMode = repeat
            r.touch((1..20).toList(), at = 4, context = null)
            r.waitMs(5_000)
            r.addManual(90)
            r.waitMs(3_000)
            shuffle(true)
            assertEquals(track(90), r.coming().first())
            val order = r.coming().drop(1)
            assertEquals("every song, once", (list - track(5)).toSet() to 19, order.toSet() to order.size)
            assertNotEquals(list - track(5), order)
            assertEquals(order, d.future.drop(1).take(19))
            r.agrees(d)
            assertEquals("the song does not start again", 1, r.plays.size)
            // The song by hand, then one of the list, taken out along the way.
            repeat(2) { r.player.seekToNextMediaItem(); r.waitMs(3_000) }
            assertEquals(order.first(), d.uri)
            r.player.removeMediaItem(2)
            r.waitMs(3_000)
            r.agrees(d)
            shuffle(false)
            val left = list - order[1]
            assertEquals(left, r.shown())
            assertEquals(left.drop(left.indexOf(d.uri) + 1), r.coming())
            r.agrees(d)
            assertEquals(0, r.failures)
            assertEquals(1, r.plays.size)
        }
    }

    /** R6. A search, and a playlist theirs lacks the song of, touched with shuffle already on. */
    @Test fun aListTouchedWithShuffleOnIsShuffled() {
        for (context in listOf(null, MIX)) live { r, d ->
            r.touch(listOf(30, 31, 32), at = 0)
            r.waitMs(5_000)
            r.player.shuffleModeEnabled = true
            r.waitMs(5_000)
            d.catalog[MIX] = tracks(41, 42)
            r.touch((1..20).toList(), at = 4, context = context)
            r.waitMs(8_000)
            assertEquals(track(5), d.uri)
            assertTrue(r.player.shuffleModeEnabled)
            assertEquals((1..20).map(::track).toSet(), r.shown().toSet())
            assertNotEquals((6..20).map(::track), r.coming().take(15))
            r.agrees(d)
            // A row of it: the order stays.
            val shown = r.shown()
            r.player.seekTo(7, 0L)
            r.waitMs(6_000)
            assertEquals(shown, r.shown())
            assertEquals(shown[7], d.uri)
            r.player.shuffleModeEnabled = false
            r.waitMs(6_000)
            assertEquals((1..20).map(::track), r.shown())
            r.agrees(d)
            assertEquals(0, r.failures)
        }
    }

    /** R6. A playlist shuffled by librespot comes with the order it had, and goes back with it. */
    @Test fun aShuffledHandoverKnowsTheOrderItHad() = live { r, d ->
        val order = listOf(5, 2, 8, 1, 7, 3, 6, 4)
        val songs = items(*order.toIntArray())
        r.player.stageHandover(songs, 1, 0, null, true, 0, original = order.map { it - 1 })
        r.player.play()
        r.waitMs(6_000)
        assertEquals(track(2), d.uri)
        val (original, places) = requireNotNull(r.player.originalOrder())
        assertEquals((1..8).map(::track), original.map { it.mediaId })
        assertEquals(r.shown(), places.map { original[it].mediaId })
        r.player.shuffleModeEnabled = false
        r.waitMs(6_000)
        assertEquals((1..8).map(::track), r.shown())
        assertEquals((3..8).map(::track), r.coming())
        r.agrees(d)
        assertEquals(null, r.player.originalOrder())
        assertEquals(1, r.plays.size)
    }

    /** Shuffle was on when librespot gave way: the playlist opened next is shuffled as well, as the button says. */
    @Test fun aPlaylistOpenedAfterAShuffledHandoverIsShuffled() = live { r, d ->
        val order = listOf(5, 2, 8, 1, 7, 3, 6, 4)
        r.player.stageHandover(items(*order.toIntArray()), 1, 0, null, true, 0, original = order.map { it - 1 })
        r.player.play()
        r.waitMs(6_000)
        assertEquals(track(2), d.uri)
        assertTrue(r.player.shuffleModeEnabled)
        r.touch((21..32).toList(), at = 3)
        r.waitMs(6_000)
        assertEquals(track(24), d.uri)
        assertTrue("shuffle lost by opening a playlist after the handover", d.shuffle)
        assertTrue(r.player.shuffleModeEnabled)
    }

    /** The same with a search, which the app shuffles by itself. */
    @Test fun aSearchOpenedAfterAShuffledHandoverIsShuffled() = live { r, _ ->
        r.player.stageHandover(items(3, 1, 2), 0, 0, null, true, 0, original = listOf(2, 0, 1))
        r.player.play()
        r.waitMs(6_000)
        val search = (21..40).toList()
        r.touch(search, at = 3, context = null)
        r.waitMs(6_000)
        assertTrue(r.player.shuffleModeEnabled)
        assertEquals(search.map(::track).toSet(), r.shown().toSet())
        assertNotEquals(search.map(::track), r.shown())
    }

    /** Turned off after the handover, it stays off for the playlist opened next. */
    @Test fun shuffleTurnedOffAfterAHandoverStaysOff() = live { r, d ->
        r.player.stageHandover(items(3, 1, 2), 0, 0, null, true, 0, original = listOf(2, 0, 1))
        r.player.play()
        r.waitMs(6_000)
        r.player.shuffleModeEnabled = false
        r.settle()
        r.touch((21..32).toList(), at = 3)
        r.waitMs(6_000)
        assertEquals(track(24), d.uri)
        assertFalse(d.shuffle || r.player.shuffleModeEnabled)
    }

    /** A playlist librespot handed over in order is the device's: shuffled from a PC, so is what is opened next. */
    @Test fun shuffleFromAPcAfterAnOrderedHandoverHoldsForTheNextPlaylist() = pcShufflesAfterAHandover(MIX)

    @Test fun shuffleFromAPcAfterAnOrderedHandoverHoldsForTheNextSearch() = pcShufflesAfterAHandover(null)

    private fun pcShufflesAfterAHandover(next: String?) = live { r, d ->
        val old = "spotify:playlist:ordered"
        d.catalog[old] = tracks(1, 2, 3, 4, 5, 6)
        d.catalog[MIX] = (21..32).map(::track)
        r.player.stageHandover(items(1, 2, 3, 4, 5, 6), 1, 0, old, false, 0)
        r.player.play()
        r.waitMs(6_000)
        assertEquals(track(2), d.uri)
        assertFalse(r.player.shuffleModeEnabled)
        r.hear(d.live(SoloistMessages.setShuffle(true)))
        r.waitMs(6_000)
        assertTrue(d.shuffle)
        assertTrue("the button does not follow the PC", r.player.shuffleModeEnabled)
        r.touch((21..32).toList(), at = 3, context = next)
        r.waitMs(6_000)
        assertEquals(track(24), d.uri)
        assertTrue(r.player.shuffleModeEnabled)
        if (next != null) assertTrue(d.shuffle)
        assertEquals((21..32).map(::track), r.shown().filterNot { "auto" in it }.sorted())
        assertNotEquals((21..32).map(::track), r.shown())
        r.agrees(d)
    }

    /** Told by itself, without a whole state after it: the next Play asks for what the button shows. */
    @Test fun shuffleToldByItselfHoldsForTheNextPlay() = live { r, d ->
        r.touch((1..12).toList(), at = 0)
        r.waitMs(6_000)
        d.shuffle = true
        r.says("""{"type":"options_changed","options":{"shuffle":true}}""")
        assertTrue(r.player.shuffleModeEnabled)
        d.catalog[MIX] = (21..32).map(::track)
        r.touch((21..32).toList(), at = 3)
        r.waitMs(6_000)
        assertTrue(r.plays.last().shuffleContext)
        assertTrue(d.shuffle)
    }

    /** Shuffled from a PC before Soloist's first word of the song: that word is already the PC's. */
    @Test fun shuffleInTheFirstStateAfterAnOrderedHandoverIsSomebodysWish() = Rig(false).use { r ->
        r.player.stageHandover(items(1, 2, 3), 1, 0, "spotify:playlist:ordered", false, 0)
        r.player.play()
        r.settle()
        r.says(longState(2, 100).replace("\"shuffle\":false", "\"shuffle\":true"))
        assertTrue(r.player.shuffleModeEnabled)
        r.touch((21..32).toList(), at = 3)
        assertTrue(r.plays.last().shuffleContext)
    }

    /** The same when the first state says nothing of it and the options come by themselves. */
    @Test fun shuffleToldRightAfterTheFirstStateIsSomebodysWish() = Rig(false).use { r ->
        r.player.stageHandover(items(1, 2, 3), 1, 0, "spotify:playlist:ordered", false, 0)
        r.player.play()
        r.settle()
        r.says(longState(2, 100).replace("\"options\":{\"shuffle\":false,\"repeat\":\"off\"},", ""))
        assertFalse(r.player.shuffleModeEnabled)
        r.says("""{"type":"options_changed","options":{"shuffle":true}}""")
        assertTrue(r.player.shuffleModeEnabled)
        r.touch((21..32).toList(), at = 3)
        assertTrue(r.plays.last().shuffleContext)
    }

    /** Said while the song loads, and not again once it plays. */
    @Test fun shuffleToldWhileTheSongLoadsHoldsForTheNextPlaylist() = Rig(false).use { r ->
        r.player.stageHandover(items(1, 2, 3), 1, 0, "spotify:playlist:ordered", false, 0)
        r.player.play()
        r.settle()
        r.says(longState(2, 100).replace("\"playing\"", "\"buffering\"").replace("\"shuffle\":false", "\"shuffle\":true"))
        r.says("""{"type":"playback_changed","status":"playing"}""")
        assertTrue(r.player.shuffleModeEnabled)
        r.touch((21..32).toList(), at = 3)
        assertTrue(r.plays.last().shuffleContext)
    }

    /** Turned on and off again while the song loads: off it is. */
    @Test fun shuffleToldTwiceWhileTheSongLoadsIsTheLastOne() = Rig(false).use { r ->
        r.player.stageHandover(items(1, 2, 3), 1, 0, "spotify:playlist:ordered", false, 0)
        r.player.play()
        r.settle()
        val loading = longState(2, 100).replace("\"playing\"", "\"buffering\"")
        r.says(loading.replace("\"shuffle\":false", "\"shuffle\":true"))
        r.says(loading)
        r.says("""{"type":"playback_changed","status":"playing"}""")
        assertFalse(r.player.shuffleModeEnabled)
        r.touch((21..32).toList(), at = 3)
        assertFalse(r.plays.last().shuffleContext)
    }

    @Test fun shuffleInAnEmptyStateAfterAnOrderedHandoverIsNobodysWish() = Rig(false).use { r ->
        r.player.stageHandover(items(1, 2, 3), 1, 0, "spotify:playlist:ordered", false, 0)
        r.player.play()
        r.settle()
        r.says(longState(2, 100))
        r.player.pause()
        r.says("""{"type":"playback_changed","status":"paused"}""")
        r.says("""{"type":"playback_state","status":"idle","options":{"shuffle":true}}""")
        assertFalse(r.player.shuffleModeEnabled)
        r.touch((21..32).toList(), at = 3)
        assertFalse(r.plays.last().shuffleContext)
    }

    /** With the list goes Smart Shuffle, which was the device's. The plain shuffle is the listener's, and stays. */
    @Test fun smartShuffleEndsWithTheListAndTheShuffleStays() = Rig(false).use { r ->
        r.touch((1..12).toList(), at = 3)
        r.says(longState(4, 100))
        r.says("""{"type":"options_changed","options":{"shuffle":true,"modes":{"context_enhancement":"RECOMMENDATION"}}}""")
        assertTrue(dev.lelonio.square.playback.soloist.SoloistShuffle.smart.value)
        // Paused first: an empty state while it plays is held until the music is known to have stopped.
        r.player.pause()
        r.says("""{"type":"playback_changed","status":"paused"}""")
        r.says("""{"type":"playback_state","status":"idle","options":{"shuffle":false,"modes":{"context_enhancement":"NONE"}}}""")
        assertFalse(dev.lelonio.square.playback.soloist.SoloistShuffle.smart.value)
        assertTrue(r.player.shuffleModeEnabled)
    }

    /**
     * The rule behind all of these, over any order of messages and taps: the playlist opened next starts as the
     * button says. The button and the request used to be two values, kept equal by hand in six places.
     */
    @Test fun theNextPlaylistAlwaysStartsAsTheButtonSays() {
        repeat(300) { seed ->
            val random = kotlin.random.Random(0x525900 + seed)
            val trace = mutableListOf("seed $seed")
            Rig(false).use { r ->
                var id = 100
                fun song() = r.player.currentMediaItem?.mediaId
                fun state(status: String, on: Boolean, uri: String?) = """{"type":"playback_state","status":"$status",""" +
                    (uri?.let { """"item":{"uri":"$it"},""" } ?: "") + """"options":{"shuffle":$on}}"""
                fun touch(context: String?) {
                    val first = id; id += 12
                    r.touch((first until first + 12).toList(), at = random.nextInt(12), context = context)
                }
                when (random.nextInt(5)) {
                    0 -> { trace += "ordered handover"; r.player.stageHandover(items(1, 2, 3, 4), 1, 0, "spotify:playlist:ordered", false, 0); r.player.play() }
                    1 -> { trace += "shuffled handover"; r.player.stageHandover(items(3, 1, 4, 2), 1, 0, null, true, 0, original = listOf(2, 0, 3, 1)); r.player.play() }
                    2 -> { trace += "playlist"; touch("spotify:playlist:first") }
                    3 -> { trace += "search"; touch(null) }
                    else -> trace += "nothing yet"
                }
                r.settle()
                repeat(1 + random.nextInt(9)) {
                    val on = random.nextBoolean()
                    when (random.nextInt(9)) {
                        0, 1 -> song()?.let { trace += "playing shuffle=$on"; r.says(state("playing", on, it)) }
                        2 -> song()?.let { trace += "buffering shuffle=$on"; r.says(state("buffering", on, it)) }
                        3 -> { trace += "options shuffle=$on"; r.says("""{"type":"options_changed","options":{"shuffle":$on}}""") }
                        4 -> { trace += "plays"; r.says("""{"type":"playback_changed","status":"playing"}""") }
                        5 -> { trace += "empty shuffle=$on"; r.says(state("idle", on, null)) }
                        6 -> { trace += "button $on"; r.player.shuffleModeEnabled = on }
                        7 -> { trace += "playlist"; touch("spotify:playlist:number$id") }
                        else -> { trace += "search"; touch(null) }
                    }
                    r.settle()
                    trace += "-> ${r.player.shuffleModeEnabled}"
                }
                val button = r.player.shuffleModeEnabled
                val before = r.plays.size
                touch("spotify:playlist:next")
                assertEquals("no Play: $trace", before + 1, r.plays.size)
                assertEquals("$trace", button, r.plays.last().shuffleContext)
                assertEquals("the button changed by itself: $trace", button, r.player.shuffleModeEnabled)
            }
        }
    }

    /** A state of [uri], or of no song. Null leaves the word out, as Soloist does at times. */
    private fun word(status: String?, uri: String?, shuffle: Boolean?, smart: String? = null) = listOfNotNull(
        """"type":"playback_state"""",
        status?.let { """"status":"$it"""" },
        uri?.let { """"item":{"uri":"$it","decorations":{"playback":{"duration_ms":200000}}}""" },
        shuffle?.let { """"options":{"shuffle":$it${smart?.let { mode -> ""","modes":{"context_enhancement":"$mode"}""" }.orEmpty()}}""" },
    ).joinToString(",", "{", "}")

    private val plays = """{"type":"playback_changed","status":"playing"}"""

    /** Another song of a playlist handed over in order is a Play of its own: shuffled while that one loads. */
    @Test fun shuffleToldWhileAnotherSongOfTheHandoverLoadsHolds() = Rig(false).use { r ->
        r.player.stageHandover(items(1, 2, 3, 4, 5, 6), 1, 0, "spotify:playlist:ordered", false, 0)
        r.player.play()
        r.settle()
        r.says(longState(2, 100))
        r.player.seekTo(4, 0)
        r.settle()
        assertEquals(2, r.plays.size)
        r.says(word("buffering", track(5), true))
        r.says(plays)
        assertTrue(r.player.shuffleModeEnabled)
        r.touch((21..32).toList(), at = 3)
        assertTrue(r.plays.last().shuffleContext)
    }

    /** The same for a playlist opened here, be it told in a state or by itself. */
    @Test fun shuffleToldWhileAPlaylistLoadsHolds() {
        listOf(word("buffering", track(24), true), """{"type":"options_changed","options":{"shuffle":true}}""").forEach { told ->
            Rig(false).use { r ->
                r.touch((1..12).toList(), at = 3)
                r.says(longState(4, 100))
                r.touch((21..32).toList(), at = 3)
                r.says(told)
                r.says(plays)
                assertTrue(told, r.player.shuffleModeEnabled)
                r.touch((41..52).toList(), at = 3)
                assertTrue(told, r.plays.last().shuffleContext)
            }
        }
    }

    /** How the device was before our Play got there is nobody's wish, either way. */
    @Test fun theShuffleOfBeforeToldWhileAPlaylistLoadsIsNobodysWish() {
        listOf(true, false).forEach { on ->
            Rig(false).use { r ->
                r.touch((1..12).toList(), at = 3)
                r.says(word("playing", track(4), !on))
                assertEquals(!on, r.player.shuffleModeEnabled)
                r.player.shuffleModeEnabled = on
                r.touch((21..32).toList(), at = 3)
                r.says(word("buffering", track(24), !on))
                r.says(plays)
                assertEquals(on, r.player.shuffleModeEnabled)
                r.touch((41..52).toList(), at = 3)
                assertEquals(on, r.plays.last().shuffleContext)
            }
        }
    }

    /** Whatever the word that loses the list, and whatever it says of Smart Shuffle. */
    @Test fun smartShuffleEndsWithTheListHoweverItIsLost() {
        val smart = dev.lelonio.square.playback.soloist.SoloistShuffle.smart
        val losses = listOf("""{"type":"track_changed","item":null}""", word("idle", null, null), word("idle", null, true),
            word("idle", null, true, "RECOMMENDATION"))
        for (before in listOf("RECOMMENDATION", "NONE")) losses.forEach { loss ->
            Rig(false).use { r ->
                r.touch((1..12).toList(), at = 3)
                r.says(word("playing", track(4), true, before))
                assertEquals(before == "RECOMMENDATION", smart.value)
                r.player.pause()
                r.says("""{"type":"playback_changed","status":"paused"}""")
                r.says(loss)
                assertFalse("$before, $loss", smart.value)
                assertTrue("$before, $loss", r.player.shuffleModeEnabled)
                // The next press goes from shuffle to Smart Shuffle, and not to off.
                r.player.cycleShuffle()
                assertTrue("$before, $loss", smart.value && r.player.shuffleModeEnabled)
            }
        }
    }

    /** No song and no status, where the last status was a song about to come. */
    @Test fun shuffleSurvivesAnEmptyStateWithNoStatus() = Rig(false).use { r ->
        r.says("""{"type":"options_changed","options":{"shuffle":true}}""")
        r.says("""{"type":"playback_changed","status":"buffering"}""")
        r.disconnect()
        r.reconnect()
        r.says(word(null, null, false))
        assertTrue(r.player.shuffleModeEnabled)
        r.touch((21..32).toList(), at = 3)
        assertTrue(r.plays.last().shuffleContext)
    }

    /**
     * Over any order of things the button says what was chosen last, here or on a PC. The device here has a shuffle of
     * its own, which our Plays and our button change only once they get there: until then it tells the one of before.
     */
    @Test fun theButtonSaysWhatWasChosenLast() {
        repeat(300) { seed ->
            val random = kotlin.random.Random(0x525A00 + seed)
            val trace = mutableListOf("seed $seed")
            Rig(false).use { r ->
                val r0 = r.player
                var device = false
                var chosen = false
                var loading = false
                var held = false // a song is on the device
                var named = false // and it has said which
                var id = 100
                var seenPlays = 0
                var seenSent = r.sent.size
                val onItsWay = ArrayDeque<Boolean>()
                fun song() = requireNotNull(r0.currentMediaItem).mediaId
                /** What went out of here, for the device to get later. */
                fun gone() {
                    r.settle()
                    r.sent.drop(seenSent).forEach { if ("set_shuffle" in it) onItsWay += "true" in it }
                    seenSent = r.sent.size
                    r.plays.drop(seenPlays).forEach { onItsWay += it.shuffleContext && it.orderedRepeat == null; loading = true; held = true; named = false }
                    seenPlays = r.plays.size
                }
                fun arrives() { onItsWay.lastOrNull()?.let { device = it }; onItsWay.clear() }
                fun starts() {
                    arrives()
                    r.says(if (named && random.nextBoolean()) plays else word("playing", song(), device))
                    loading = false
                    named = true
                }
                fun open() {
                    val first = id; id += 12
                    r.touch((first until first + 12).toList(), at = random.nextInt(12), context = "spotify:playlist:number$first")
                }
                when (random.nextInt(4)) {
                    0 -> { trace += "ordered handover"; r0.stageHandover(items(1, 2, 3, 4, 5, 6), 1, 0, "spotify:playlist:ordered", false, 0); r0.play() }
                    1 -> { trace += "shuffled handover"; chosen = true
                        r0.stageHandover(items(3, 1, 6, 4, 2, 5), 1, 0, "spotify:playlist:ordered", true, 0, original = listOf(2, 0, 5, 3, 1, 4)); r0.play() }
                    else -> { trace += "playlist"; open() }
                }
                gone()
                repeat(3 + random.nextInt(10)) {
                    when (random.nextInt(10)) {
                        0, 1 -> if (held) { trace += "starts"; starts() }
                        2 -> if (held && loading) { trace += "loads, shuffle $device"; r.says(word("buffering", song(), device)); named = true }
                        3 -> { trace += "what is on its way arrives"; arrives() }
                        4, 5 -> if (held) {
                            arrives()
                            // Told first as our Play left it: else nobody could tell the two apart.
                            if (loading) r.says(word("buffering", song(), device))
                            named = true
                            device = !device
                            chosen = device
                            val alone = random.nextBoolean()
                            trace += "a PC says shuffle $device" + (if (loading) " while it loads" else "") + if (alone) ", told alone" else ""
                            r.says(if (alone) """{"type":"options_changed","options":{"shuffle":$device}}"""
                                else word(if (loading) "buffering" else "playing", song(), device))
                        }
                        6 -> { chosen = random.nextBoolean(); trace += "button $chosen"; r0.shuffleModeEnabled = chosen }
                        7 -> { trace += "another playlist"; open() }
                        8 -> if (held) (r0.currentMediaItemIndex + 2 + random.nextInt(3)).takeIf { it < r0.mediaItemCount }?.let {
                            trace += "song $it"; r0.seekTo(it, 0)
                        }
                        else -> if (held && !loading) {
                            arrives()
                            r0.pause()
                            r.says("""{"type":"playback_changed","status":"paused"}""")
                            if (random.nextBoolean()) { r.disconnect(); r.reconnect() }
                            device = random.nextInt(4) == 0
                            trace += "a new process, shuffle $device"
                            r.says(word("idle", null, device))
                            held = false
                            gone()
                            if (random.nextBoolean()) { trace += "play"; r0.play() }
                        }
                    }
                    gone()
                    assertEquals("$trace", chosen, r0.shuffleModeEnabled)
                }
                val before = r.plays.size
                open()
                assertEquals("no Play: $trace", before + 1, r.plays.size)
                assertEquals("$trace", chosen, r.plays.last().shuffleContext)
            }
        }
    }

    /** A process with no song says how it was born, not what anybody chose. */
    @Test fun shuffleSurvivesAnEmptyStateAfterAReconnect() = Rig(false).use { r ->
        r.touch((1..12).toList(), at = 3)
        r.says(longState(4, 100))
        r.player.shuffleModeEnabled = true
        r.settle()
        r.player.pause()
        r.says("""{"type":"playback_changed","status":"paused"}""")
        r.disconnect()
        r.reconnect()
        r.says("""{"type":"playback_state","status":"idle","is_active":false,"options":{"shuffle":false}}""")
        assertTrue("the button forgets the choice", r.player.shuffleModeEnabled)
        r.touch((21..32).toList(), at = 3)
        assertTrue(r.plays.last().shuffleContext)
    }

    /** A list that came shuffled, with no order to go back to: turned on from a PC it is on already. */
    @Test fun aListThatCameShuffledIsNotShuffledAgain() = live { r, _ ->
        val order = listOf(5, 2, 8, 1, 7, 3, 6, 4)
        r.player.stageHandover(items(*order.toIntArray()), 1, 0, null, true, 0, original = null)
        r.player.play()
        r.waitMs(6_000)
        r.says(longState(2, 100))
        val before = r.shown()
        assertEquals(1, r.player.currentMediaItemIndex)
        r.says("""{"type":"options_changed","options":{"shuffle":true}}""")
        assertEquals(1, r.player.currentMediaItemIndex)
        assertEquals(before, r.shown())
        assertTrue(r.player.shuffleModeEnabled)
        r.says("""{"type":"options_changed","options":{"shuffle":false}}""")
        assertFalse("turned off from the PC", r.player.shuffleModeEnabled)
    }

    /** One message for both: the queue goes over to Smart Shuffle with the button. */
    @Test fun smartShuffleFromAPcChangesTheQueueInTheSameWord() = Rig(false).use { r ->
        r.player.stageHandover(items(1, 2, 3), 1, 0, "spotify:playlist:ordered", false, 0)
        r.player.play()
        r.settle()
        r.says(longState(2, 100))
        assertFalse(r.player.showsSoloistQueue)
        r.says("""{"type":"options_changed","options":{"shuffle":true,"modes":{"context_enhancement":"RECOMMENDATION"}}}""")
        assertTrue(r.player.shuffleModeEnabled)
        assertTrue(r.player.showsSoloistQueue)
    }

    /** Before any song: what the button shows is what the first Play asks for. */
    @Test fun shuffleToldBeforeTheFirstSongHoldsForIt() = Rig(false).use { r ->
        r.says("""{"type":"options_changed","options":{"shuffle":true}}""")
        assertTrue(r.player.shuffleModeEnabled)
        r.touch((1..12).toList(), at = 3)
        assertTrue(r.plays.last().shuffleContext)
    }

    // ------------------------------------------------------------ the six protections no test saw (review of giro 8)

    /** A repeating search is filled again at half: neither at each song nor only once it is empty. */
    @Test fun protectionRepeatingListsAreFilledAgainAtHalf() =
        live(FixtureSoloist(autoplay = 58, lagMs = 600, durationMs = 10_000, asSent = true)) { r, d ->
            r.player.repeatMode = androidx.media3.common.Player.REPEAT_MODE_ALL
            r.touch(listOf(1, 2, 3), at = 0, context = null)
            r.waitMs(5_000)
            var fewest = Int.MAX_VALUE
            repeat(120) {
                r.waitMs(10_000)
                fewest = minOf(fewest, d.future.count { it in tracks(1, 2, 3) })
            }
            assertTrue(d.uri in tracks(1, 2, 3))
            assertTrue("never near the end: $fewest", fewest >= 36)
            assertTrue("not at each song: ${d.replacements.size}", d.replacements.size in 2..5)
            assertEquals(0, r.failures)
        }

    /** A playlist chosen on the PC over a playlist of ours is theirs: not taken into ours, which a touch brings back. */
    @Test fun protectionTheirContextIsNotTakenIntoOurs() = live { r, d ->
        r.touch((1..6).toList(), at = 0)
        r.waitMs(6_000)
        val ours = List(r.player.mediaItemCount, r.player::getMediaItemAt)
        r.pcPlays(d, tracks(60, 61, 62, 63))
        r.waitMs(8_000)
        assertTrue(r.player.showsSoloistQueue)
        assertEquals(tracks(61, 62, 63), r.coming().filterNot { "auto" in it })
        assertEquals("spotify:playlist:pc", requireNotNull(r.player.handover()).contextUri)
        r.player.seekToNextMediaItem()
        r.waitMs(3_000)
        assertEquals(track(61), d.uri)
        assertEquals(1, r.plays.size)
        r.player.setMediaItems(ours, 2, 0L)
        r.waitMs(6_000)
        assertEquals(track(3), d.uri)
        assertEquals(MIX, r.plays.last().contextUri)
        assertEquals(0, r.failures)
    }

    /** A song the PC queued plays: our list is not shown, and is not rewritten from that moment either. */
    @Test fun protectionASongQueuedOnThePcDoesNotRewriteOurList() = live { r, d ->
        d.catalog[MIX] = tracks(1, 11, 2, 3, 4)
        r.touch(listOf(1, 2, 3, 4), at = 0)
        r.waitMs(8_000)
        val ours = List(r.player.mediaItemCount, r.player::getMediaItemAt)
        assertEquals(tracks(1, 11, 2, 3, 4), ours.map { it.mediaId })
        // Queued and played at once: never one of the list's rows here.
        d.enqueue(track(70))
        r.hear(d.live(SoloistMessages.skipNext()))
        r.waitMs(3_000)
        assertEquals(track(70), d.uri)
        assertTrue(r.player.showsSoloistQueue)
        r.hear(d.takeOut(track(2)))
        r.waitMs(8_000)
        r.waitMs(200_000)
        assertEquals(track(11), d.uri)
        assertEquals(tracks(1, 11, 3, 4), r.shown())
        assertTrue("the items of the list are still its own", r.shown().indices.all { i ->
            r.player.getMediaItemAt(i).let { item -> ours.single { it.mediaId == item.mediaId }.mediaMetadata.title == item.mediaMetadata.title } })
        assertEquals(0, r.failures)
    }

    /** More than 80 songs queued on the PC: a write would lose those out of sight. */
    @Test fun protectionNoWriteOverAQueueLongerThanConnectShows() = live(FixtureSoloist(autoplay = 0, lagMs = 600, asSent = true)) { r, d ->
        r.touch(listOf(1), at = 0, context = null)
        r.waitMs(5_000)
        val theirs = (200 until 285).map(::track)
        r.hear(d.run { theirs.forEach(::enqueue); listOf(window()) })
        r.waitMs(6_000)
        r.player.removeMediaItem(3)
        r.waitMs(25_000)
        assertTrue("${d.future.size}", d.future.containsAll(theirs.drop(4)))
        // The edit can't be made: librespot has the list now, the device keeps its queue.
        assertEquals(1, r.failures)
    }

    /** Connect a second and a half behind: its picture, older than Soloist's own window, is not the queue.
     * Written over, it would take away the song the PC has just queued. */
    @Test fun protectionAPictureOlderThanTheWindowIsNotTheQueue() =
        live(FixtureSoloist(autoplay = 58, lagMs = 1_500, asSent = true, checkRevision = false)) { r, d ->
            r.touch(listOf(1, 2, 3), at = 0, context = null)
            r.waitMs(8_000)
            d.rejections = 1 // the first write doesn't go: the check goes on reading
            r.addManual(9)
            r.waitMs(500)
            r.hear(d.run { enqueue(track(80)); listOf(window()) })
            r.settle()
            r.waitMs(10_000)
            assertEquals(r.notes(), tracks(80, 9, 2, 3), d.coming().take(4))
            assertEquals(tracks(80, 9, 2, 3), r.coming())
            assertEquals(0, r.failures)
        }

    /** The song ends before its queue is there, and Soloist stops: the next one is played from here. */
    @Test fun protectionTheNextSongWhenSoloistStops() =
        live(FixtureSoloist(autoplay = 0, lagMs = 600, durationMs = 15_000, asSent = true)) { r, d ->
            r.picture = { null } // Connect tells nothing: the queue can't be put right
            r.touch(listOf(1, 2, 3), at = 0, context = null)
            r.waitMs(18_000)
            assertEquals(r.notes(), track(2), d.uri)
            assertEquals(track(2), r.player.currentMediaItem?.mediaId)
            assertTrue(r.player.playWhenReady)
            assertEquals(0, r.failures)
            assertTrue(r.notes(), "the song ended before its queue was there" in r.notes())
        }

    // ------------------------------------------------------------ REVISIONE SOLOIST 8
    // PROVE DELLA REVISIONE: FALLISCONO TUTTE su 363f959e. Tre (R6b, R8, R11) mostrano limiti che
    // l'autore ha dichiarato.
    // Vedi docs/piano-4.0/revisioni/SOLOIST8.md.

    /** Il PC sceglie [ids] da una playlist sua mentre qui suona una ricerca di tre brani. */
    private fun pcChoosesDuringASearch(repeat: Int, ids: List<String>) = live { r, d ->
        r.player.repeatMode = repeat
        r.touch(listOf(1, 2, 3), at = 0, context = null)
        r.waitMs(5_000)
        val theirs = SoloistPlayRequest(ids, 0, 0, false, "spotify:playlist:pc", repeatMode = 0)
        r.hear(d.startLive(SoloistMessages.connectPlay(theirs)))
        r.hear(d.live(SoloistMessages.getState()))
        r.waitMs(10_000)
        assertEquals(ids.first(), d.uri)
        val ours = d.future.filter { it in tracks(1, 2, 3) }.size
        assertEquals("$ours righe della ricerca davanti alla playlist del PC", ids.drop(1),
            d.future.filterNot { "auto" in it }.take(ids.size - 1))
    }

    /** R1. Con Ripeti tutto i giri della ricerca restano in coda davanti a qualunque scelta del PC. */
    @Test fun revisione8_iGiriDellaRicercaNonRestanoDavantiAllaPlaylistDelPc() =
        pcChoosesDuringASearch(androidx.media3.common.Player.REPEAT_MODE_ALL, tracks(50, 51, 52, 53))

    /** R1, senza Ripeti: ne restano quanti ne aveva la ricerca (c'era anche prima del giro 8). */
    @Test fun revisione8_laRicercaNonRestaDavantiAllaPlaylistDelPc() =
        pcChoosesDuringASearch(0, tracks(50, 51, 52, 53))

    /** R1. Se il primo brano del PC e' anche nella ricerca, l'app continua a rifornire i suoi giri. */
    @Test fun revisione8_laPlaylistDelPcNonDiventaLaNostraRicerca() =
        pcChoosesDuringASearch(androidx.media3.common.Player.REPEAT_MODE_ALL, tracks(2, 40, 41, 42))

    /** R7. Lo stesso da una playlist nostra: la coda mostrata e' quella che suona, e Avanti va dove dice. */
    @Test fun revisione8_laPlaylistDelPcSiVedeAncheSeIlBranoENellaNostra() = live { r, d ->
        r.touch(listOf(1, 2, 3), at = 0)
        r.waitMs(6_000)
        val theirs = SoloistPlayRequest(tracks(2, 40, 41, 42), 0, 0, false, "spotify:playlist:pc", repeatMode = 0)
        r.hear(d.startLive(SoloistMessages.connectPlay(theirs)))
        r.hear(d.live(SoloistMessages.getState()))
        r.waitMs(8_000)
        assertEquals(track(2), d.uri)
        assertEquals(tracks(40, 41, 42), d.future.filterNot { "auto" in it })
        assertEquals("la coda mostrata", tracks(40, 41, 42), r.coming().filterNot { "auto" in it })
    }

    /** R2. Un brano che solo Soloist conosce ha la sua durata e la sua provenienza, come gli altri. */
    @Test fun revisione8_ilBranoDelServerHaDurataEProvenienza() = live { r, d ->
        d.catalog[MIX] = tracks(1, 12, 2)
        r.touch(listOf(1, 2, 3), at = 0)
        r.waitMs(6_000)
        r.player.seekToNextMediaItem()
        r.waitMs(4_000)
        assertEquals(track(12), r.player.currentMediaItem?.mediaId)
        assertEquals("durata", 200_000L, r.player.duration)
    }

    /** R3. Un brano tolto dalla playlist mentre suona Soloist non torna alla riapertura (o al ritorno da librespot). */
    @Test fun revisione8_ilBranoToltoDallaPlaylistNonTornaRiaprendo() {
        for (fromPc in listOf(false, true)) live { r, d ->
            d.catalog[MIX] = tracks(1, 2, 3, 4, 5, 6) // la playlist di Spotify, che resta com'e'
            r.touch((1..6).toList(), at = 0)
            r.waitMs(5_000)
            if (fromPc) r.hear(d.takeOut(track(3))) else r.player.removeMediaItem(2)
            r.waitMs(8_000)
            assertEquals(tracks(2, 4, 5, 6), r.coming())
            assertEquals(tracks(2, 4, 5, 6), d.future.filterNot { "auto" in it })
            // Quello che la coda salvata e librespot ricevono: le righe con i loro extra.
            val saved = List(r.player.mediaItemCount) { r.player.getMediaItemAt(it) }
            r.player.pause()
            r.settle()
            r.player.setMediaItems(saved, 0, 0L)
            r.player.play()
            r.waitMs(8_000)
            assertEquals("dal PC=$fromPc", tracks(2, 4, 5, 6), r.coming())
        }
    }

    /** R4. Due Avanti veloci subito dopo essersi corretti: il brano scartato e' quello che segue, ed e' stato chiesto. */
    @Test fun revisione8_dueAvantiVelociDopoUnToccoSbagliatoRestanoSuSoloist() = live { r, d ->
        r.live = false // corretto prima che il primo risponda
        r.touch(listOf(1, 2, 3, 4), at = 2)
        r.live = true
        r.touch(listOf(1, 2, 3, 4), at = 0)
        r.waitMs(6_000)
        assertEquals(track(1), d.uri)
        r.player.seekToNextMediaItem()
        r.player.seekToNextMediaItem()
        r.settle()
        r.waitMs(3_000)
        assertEquals(r.notes(), 0, r.failures)
        assertEquals(track(3), r.player.currentMediaItem?.mediaId)
    }

    /** R11. Ricerca di un brano solo con Ripeti tutto: dopo il brano messo a mano si torna a lui, come sullo schermo. */
    @Test fun revisione8_unBranoSoloTornaDopoQuelloAMano() = live { r, d ->
        r.player.repeatMode = androidx.media3.common.Player.REPEAT_MODE_ALL
        r.touch(listOf(1), at = 0, context = null)
        r.waitMs(3_000)
        r.addManual(9)
        r.player.seekToNextMediaItem() // prima che la coda sia confermata
        r.waitMs(6_000)
        assertEquals(track(9), d.uri)
        r.waitMs(200_000)
        assertEquals("shown=${r.shown()}\n${r.notes()}", track(1), d.uri)
    }

    /** R6b. Il casuale su una ricerca: o cambia l'ordine, o non si accende. */
    @Test fun revisione8_ilCasualeSuUnaRicercaFaQualcosa() = live { r, d ->
        r.touch((1..20).toList(), at = 0, context = null)
        r.waitMs(5_000)
        r.player.shuffleModeEnabled = true
        r.waitMs(6_000)
        assertFalse("acceso=${r.player.shuffleModeEnabled} e la coda e' la stessa",
            r.player.shuffleModeEnabled && r.coming() == (2..20).map(::track))
    }

    /** R6a. Una playlist mescolata passata da librespot: spento il casuale, torna il suo ordine. */
    @Test fun revisione8_spegnereIlCasualeDopoIlPassaggioRimetteLOrdine() = live { r, d ->
        val order = listOf(5, 2, 8, 1, 7, 3, 6, 4)
        // Come PlaybackService.updateSoloistOwned: casuale acceso, nessun contesto, e l'ordine di partenza che librespot
        // passa sempre (`queue.shuffleOrder`). Senza, la prova passava solo perche' il tasto restava acceso (N2).
        r.player.stageHandover(items(*order.toIntArray()), 0, 0, null, true, 0, original = order.map { it - 1 })
        r.player.play()
        r.waitMs(6_000)
        assertEquals(order.drop(1).map(::track), r.coming())
        r.player.shuffleModeEnabled = false
        r.waitMs(8_000)
        assertFalse("acceso=${r.player.shuffleModeEnabled} e l'ordine e' ancora quello mescolato",
            !r.player.shuffleModeEnabled && r.coming() == order.drop(1).map(::track))
    }

    /** R8. Il brano toccato non si puo' suonare (Paese): Soloist lo dice subito, e il silenzio non dura. */
    @Test fun revisione8_unErroreDiRiproduzioneNonSonoOttoSecondiDiSilenzio() = onDevice(FixtureSoloist(active = true)) { r ->
        r.pcm = null
        r.search(1, 2, 3)
        r.says("""{"type":"error","message":"playback_error"}""")
        r.waitMs(3_000)
        assertEquals("tre secondi dopo l'errore si aspetta ancora", 1, r.failures)
    }

    /** R5. Due tocchi a un secondo l'uno dall'altro: lo stato del primo non vuol dire che il secondo manca. */
    @Test fun revisione8_loStatoDelBranoAppenaPartitoNonFaRipartireIlSecondoTocco() = onDevice(FixtureSoloist(active = true)) { r ->
        val d = requireNotNull(r.device)
        r.touch(listOf(1, 2, 3), at = 0)
        r.deliver()
        r.says(longState(1, 100))
        r.touch(listOf(1, 2, 3), at = 1)
        assertEquals(2, r.plays.size)
        // La risposta a un get_state gia' chiesto: il primo brano, a mezzo secondo.
        r.says(longState(1, 500))
        assertEquals("il Play del secondo rimandato senza motivo\n${r.notes()}", 2, r.plays.size)
        r.deliver()
        assertEquals(MIX, r.plays.last().contextUri)
    }

    /** R5. Avanti e subito un tocco: l'annuncio del brano dell'Avanti arriva dopo il tocco. */
    @Test fun revisione8_lAnnuncioDiUnAvantiNonVuolDireCheIlBranoToccatoManca() = onDevice(FixtureSoloist(active = true)) { r ->
        val d = requireNotNull(r.device)
        r.touch(listOf(1, 2, 3, 4, 5), at = 0)
        r.deliver()
        r.waitMs(6_000)
        r.sent.clear()
        r.player.seekToNextMediaItem()
        r.settle()
        assertTrue(SoloistMessages.skipNext() in r.sent)
        val late = d.advance()
        r.touch(listOf(1, 2, 3, 4, 5), at = 4)
        r.says("""{"type":"track_changed","item":{"uri":"${track(2)}"}}""")
        r.says(late)
        assertEquals("il Play del brano toccato rimandato senza motivo\n${r.notes()}", 2, r.plays.size)
    }

    /** R10. Il casuale acceso dal PC non si spegne con un Avanti. */
    @Test fun revisione8_unAvantiNonSpegneIlCasualeDelPc() = live { r, d ->
        r.touch((1..12).toList(), at = 3)
        r.waitMs(6_000)
        r.hear(d.live(SoloistMessages.setShuffle(true)))
        r.settle()
        assertTrue(r.player.shuffleModeEnabled)
        r.player.seekToNextMediaItem()
        r.waitMs(8_000)
        assertTrue("casuale del PC spento da un Avanti", d.shuffle)
    }

    // ------------------------------------------------------------ RICONTROLLO SOLOIST 8
    // Prove del ricontrollo su a773a8e6: N1 e N2 FALLISCONO (la terza, N3, e' in QueueDragTest).
    // Vedi la sezione «Ricontrollo» di SOLOIST8.md.

    /** N1. Nella coda del PC, dopo la sua playlist, le scelte di Spotify: toccarne una la fa partire, subito. */
    @Test fun ricontrollo8_unaSceltaDiSpotifyNellaCodaDelPcParteSubito() = live { r, d ->
        r.touch(listOf(1, 2, 3), at = 0, context = null)
        r.waitMs(5_000)
        r.pcPlays(d, tracks(50, 51, 52))
        r.waitMs(8_000)
        assertEquals(track(50), d.uri)
        val auto = r.coming().first { "auto" in it }
        val before = r.plays.size
        r.player.seekToDefaultPosition(r.shown().indexOf(auto))
        r.settle()
        r.waitMs(1_500)
        val plays = r.plays.drop(before)
        assertEquals(r.notes(), auto, d.uri)
        assertEquals("Play mandati: " + plays.map { it.contextUri }, 1, plays.size)
        assertFalse(r.notes(), "another song than" in r.notes())
    }

    /** Cercato senza trovare (passa). Un Avanti subito dopo il tocco, con un Soloist che chiama il contesto a modo suo: la lista resta nostra. */
    @Test fun ricontrollo8_unAvantiSubitoDopoIlToccoNonLasciaLaNostraLista() {
        val failures = mutableListOf<String>()
        for (context in listOf(MIX, null)) for (after in listOf(300L, 1_500L)) for (reply in listOf(0L, 400L))
            live(FixtureSoloist(autoplay = 58, lagMs = 600, asSent = true, replyMs = { reply },
                calls = { "spotify:internal:" + it.hashCode() })) { r, d ->
                r.touch(listOf(1, 2, 3, 4), at = 0, context = context)
                r.waitMs(after)
                r.player.seekToNextMediaItem()
                r.settle()
                r.waitMs(8_000)
                val notes = r.notes()
                if ("somebody else" in notes || r.shown() != tracks(1, 2, 3, 4) || d.uri != track(2))
                    failures += "contesto=$context dopo=$after risposta=$reply: suona ${d.uri}, mostrati ${r.shown()}, " +
                        "lasciata=${"somebody else" in notes}"
            }
        assertEquals(failures.joinToString("\n"), 0, failures.size)
    }

    /** N2. Una lista arrivata qui gia' mescolata, senza l'ordine di partenza: il casuale si spegne lo stesso. */
    @Test fun ricontrollo8_ilCasualeSiSpegneAncheSenzaOrdineDiPartenza() = live { r, d ->
        val order = listOf(5, 2, 8, 1, 7, 3, 6, 4)
        r.player.stageHandover(items(*order.toIntArray()), 1, 0, null, true, 0, original = null)
        r.player.play()
        r.waitMs(6_000)
        assertEquals(track(2), d.uri)
        assertTrue(r.player.shuffleModeEnabled)
        r.player.shuffleModeEnabled = false
        r.waitMs(3_000)
        assertFalse("il tasto del casuale resta acceso", r.player.shuffleModeEnabled)
    }

    // ------------------------------------------------------------ RICONTROLLO N1–N3 (su 2a56b12b)

    /** N1b. Una scelta di Spotify gia' suonata, due righe indietro nella coda del PC: toccata, parte lei, con un Play solo. */
    @Test fun ricontrollo8_unaSceltaDiSpotifyGiaSuonataParteSubito() = live { r, d ->
        r.touch(listOf(1, 2, 3), at = 0, context = null)
        r.waitMs(5_000)
        r.pcPlays(d, tracks(50, 51, 52))
        r.waitMs(8_000)
        repeat(5) { r.waitMs(200_000) }
        assertTrue(r.notes(), "auto" in d.uri.orEmpty())
        val here = r.player.currentMediaItemIndex
        val back = r.shown().take(here - 1).last { "auto" in it }
        val before = r.plays.size
        r.player.seekToDefaultPosition(r.shown().indexOf(back))
        r.settle()
        r.waitMs(1_500)
        val plays = r.plays.drop(before)
        assertEquals(r.notes(), back, d.uri)
        assertEquals("Play mandati: " + plays.map { it.contextUri }, 1, plays.size)
    }

    /** Ultimo sguardo a N1b, punto 1. Le scelte di Spotify gia' suonate non tornano a librespot con la lista dell'app:
     * resta solo quella che suona. */
    @Test fun ultimoSguardo8_leScelteDiSpotifyGiaSuonateNonTornanoALibrespot() = live { r, d ->
        r.touch(listOf(1, 2, 3), at = 0, context = null)
        r.waitMs(5_000)
        r.pcPlays(d, tracks(50, 51, 52))
        r.waitMs(8_000)
        repeat(5) { r.waitMs(200_000) }
        assertTrue(r.notes(), "auto" in d.uri.orEmpty())
        val here = r.player.currentMediaItemIndex
        assertTrue(r.shown().toString(), r.shown().take(here).any { "auto" in it })
        val back = requireNotNull(r.player.handover())
        val ids = back.items.map { it.mediaId }
        assertEquals(ids.toString(), listOf(d.uri), ids.filter { "auto" in it })
        assertEquals(d.uri, ids[back.index])
    }

    /** N1c. Smart Shuffle che segna la raccomandazione solo con `provider` (come prevede SoloistContexts.recommended):
     * toccata, non e' un brano della playlist. */
    @Test fun ricontrollo8_unaRaccomandazioneSegnataDalProviderNonHaIlContesto() = live { r, d ->
        d.catalog[MIX] = tracks(1, 2, 3, 4)
        r.touch(listOf(1, 2, 3, 4), at = 0)
        r.waitMs(6_000)
        fun row(uid: String, uri: String, provider: String? = null) = org.json.JSONObject().put("uid", uid).put("source", "context")
            .put("item", org.json.JSONObject().put("uri", uri))
            .apply { provider?.let { put("metadata", org.json.JSONObject().put("provider", it)) } }
        val upcoming = org.json.JSONArray(listOf(row("u2", track(2)), row("u9", "spotify:track:rec1", dev.lelonio.square.playback.soloist.SoloistContexts.RECOMMENDED),
            row("u3", track(3))))
        r.says("""{"type":"options_changed","options":{"modes":{"context_enhancement":"RECOMMENDATION"}}}""")
        r.says(org.json.JSONObject().put("type", "queue_changed").put("previous", org.json.JSONArray())
            .put("upcoming", upcoming).toString())
        assertTrue("la coda mostrata e' quella di Soloist", r.player.showsSoloistQueue)
        val at = r.shown().indexOf("spotify:track:rec1")
        assertTrue(r.shown().toString(), at > r.player.currentMediaItemIndex + 1)
        val before = r.plays.size
        r.player.seekToDefaultPosition(at)
        r.settle()
        val plays = r.plays.drop(before)
        assertEquals("contesto del Play: " + plays.map { it.contextUri }, null, plays.firstOrNull()?.contextUri)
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
        const val MIX = "spotify:playlist:mix"
        const val AUTH = """{"type":"auth_state","logged_in":true,"is_active":true}"""
        fun track(n: Int) = "spotify:track:lost$n"
        fun state(status: String, uri: String, at: Long, speed: Double) =
            """{"type":"playback_state","status":"$status","item":{"uri":"$uri"},""" +
                """"position":{"position_ms":$at,"timestamp_ms":${System.currentTimeMillis()},"speed":$speed}}"""
    }

    /** R-7 (21/12): the channel with Soloist is down for a moment, and a song is touched. */
    @Test fun aSongChosenWhileReconnectingPlaysOnceBack() {
        Rig(withFocus = false).use { r ->
            r.pausedOnTheSecond()
            r.disconnect()
            val before = r.plays.size
            assertTrue(r.player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS))
            r.player.setMediaItems(listOf(MediaItem.Builder().setMediaId("spotify:track:chosen").build()))
            r.player.prepare(); r.player.play()
            r.settle()
            assertEquals("spotify:track:chosen", r.player.currentMediaItem?.mediaId)
            assertTrue(r.player.playWhenReady)
            r.reconnect(); r.settle()
            assertEquals(before + 1, r.plays.size)
            assertEquals(listOf("spotify:track:chosen"), r.plays.last().uris)
        }
    }

    /** R-7: a channel that does not come back is no reason to lose the song: librespot plays it. */
    @Test fun aSongChosenWhileReconnectingGoesToLibrespotIfTheChannelStaysDown() {
        Rig(withFocus = false).use { r ->
            r.pausedOnTheSecond()
            r.disconnect()
            r.player.setMediaItems(listOf(MediaItem.Builder().setMediaId("spotify:track:chosen").build()))
            r.player.prepare(); r.player.play()
            r.settle()
            shadowOf(looper).idleFor(java.time.Duration.ofSeconds(9))
            assertEquals(1, r.failures)
            assertEquals("spotify:track:chosen", r.player.currentMediaItem?.mediaId)
            assertTrue(r.player.playbackRequested)
        }
    }

    /** R-7: a pause pressed after the choice, still without the channel, wins over it. */
    @Test fun aPauseWhileReconnectingUndoesTheChoice() {
        Rig(withFocus = false).use { r ->
            r.pausedOnTheSecond()
            r.disconnect()
            val before = r.plays.size
            r.player.setMediaItems(listOf(MediaItem.Builder().setMediaId("spotify:track:chosen").build()))
            r.player.prepare(); r.player.play()
            r.player.pause()
            r.settle()
            shadowOf(looper).idleFor(java.time.Duration.ofSeconds(9))
            r.reconnect(); r.settle()
            assertEquals(before, r.plays.size)
            assertEquals(0, r.failures)
            assertFalse(r.player.playWhenReady)
            assertEquals("spotify:track:chosen", r.player.currentMediaItem?.mediaId)
        }
    }

    /** R-7: another row of the queue is a choice as well. */
    @Test fun aRowOfTheQueueTouchedWhileReconnectingPlaysOnceBack() {
        Rig(withFocus = false).use { r ->
            r.pausedOnTheSecond()
            r.disconnect()
            val before = r.plays.size
            r.player.seekTo(2, 0L)
            r.player.play()
            r.reconnect(); r.settle()
            assertEquals(before + 1, r.plays.size)
            assertEquals(track(2), r.plays.last().let { it.uris[it.index] })
        }
    }

    /** R-14: for a sleep timer «at the end of the song», what comes by itself is the end of one, and a skip is not. */
    @Test fun onlyASongThatComesByItselfEndsTheOneBefore() {
        Rig(withFocus = false).use { r ->
            r.player.setMediaItems((0 until 3).map { MediaItem.Builder().setMediaId(track(it)).build() }, 0, 0L)
            r.settle()
            r.player.prepare(); r.player.play()
            r.settle()
            r.says(state("playing", track(0), 10_000, 1.0))
            r.says(state("playing", track(1), 0, 1.0))
            assertEquals(track(1), r.player.currentMediaItem?.mediaId)
            assertTrue(r.player.changedByItself)
            // A-17: a list chosen now has not come by itself, whatever came before it.
            r.player.setMediaItems(listOf(MediaItem.Builder().setMediaId("spotify:track:chosen").build()))
            assertFalse(r.player.changedByItself)
        }
    }

    private fun Rig.add(id: String) = player.addMediaItem(MediaItem.Builder().setMediaId(id).build())

    /** A-10: a song added while the channel is down is in the list at once, and there once when it is back. */
    @Test fun aSongAddedWhileReconnectingIsThereAtOnceAndOnce() = live { r, d ->
        r.touch(listOf(1, 2, 3), at = 0, context = null)
        r.waitMs(3_000)
        r.disconnect()
        assertTrue(r.player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS))
        r.add("spotify:track:added")
        r.settle()
        assertEquals(1, r.shown().count { it == "spotify:track:added" })
        r.reconnect()
        r.waitMs(6_000)
        assertEquals(1, r.shown().count { it == "spotify:track:added" })
        r.agrees(d)
    }

    /** A-10: the same with a playlist, which Soloist plays from its own queue. */
    @Test fun aSongAddedToAPlaylistWhileReconnectingIsThereAtOnceAndOnce() = live { r, d ->
        r.touch(listOf(1, 2, 3), at = 0)
        r.waitMs(3_000)
        r.disconnect()
        r.add("spotify:track:added")
        r.settle()
        assertEquals(1, r.shown().count { it == "spotify:track:added" })
        r.reconnect()
        r.waitMs(6_000)
        assertEquals(1, r.shown().count { it == "spotify:track:added" })
        r.agrees(d)
    }

    /** A-10: another list chosen meanwhile. A song queued by hand comes along, as it always does, and once. */
    @Test fun aSongAddedWhileReconnectingComesAlongOnce() = live { r, d ->
        r.touch(listOf(1, 2, 3), at = 0, context = null)
        r.waitMs(3_000)
        r.disconnect()
        r.add("spotify:track:added")
        r.settle()
        r.touch(listOf(7, 8), at = 0, context = null)
        r.reconnect()
        r.waitMs(6_000)
        assertEquals("${r.shown()}", 1, r.shown().count { it == "spotify:track:added" })
        r.agrees(d)
    }

    /**
     * A-10: into Soloist's own list a song goes only if the channel is back before whoever adds it is told that nobody
     * confirmed it. The watch then says «I don't know if it went in: look at the queue», and what is there stays so.
     */
    @Test fun aSongAddedToThePcsListGoesInSoonOrNotAtAll() {
        for (late in listOf(false, true)) live { r, d ->
            val theirs = SoloistPlayRequest(tracks(21, 22, 23), 0, 0, false, "spotify:playlist:pc", repeatMode = 0)
            r.hear(d.startLive(SoloistMessages.connectPlay(theirs)))
            r.hear(d.live(SoloistMessages.getState()))
            r.waitMs(3_000)
            assertTrue(r.player.showsSoloistQueue)
            r.disconnect()
            r.add("spotify:track:added")
            r.settle()
            assertFalse("shown before Soloist has it", "spotify:track:added" in r.shown())
            shadowOf(looper).idleFor(java.time.Duration.ofMillis(if (late) 5_000 else 1_000))
            r.reconnect()
            r.waitMs(6_000)
            assertEquals("late=$late", if (late) 0 else 1, r.sent.count { "add_to_queue" in it && "spotify:track:added" in it })
            assertEquals("late=$late", if (late) 0 else 1, d.future.count { it == "spotify:track:added" })
        }
    }

    /** A-14: the headset's «Next», which is another command than the app's. */
    @Test fun nextFromTheHeadsetWhileReconnectingIsKept() {
        Rig(withFocus = false).use { r ->
            r.pausedOnTheSecond()
            r.disconnect()
            assertTrue(r.player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
            assertTrue(r.player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS))
            val before = r.plays.size
            r.player.seekToNext()
            r.player.play()
            r.reconnect(); r.settle()
            assertEquals(before + 1, r.plays.size)
            assertEquals(track(2), r.plays.last().let { it.uris[it.index] })
        }
    }

    /** A-14: a row of a list that came from the PC, touched with the channel down. */
    @Test fun aRowOfThePcsListTouchedWhileReconnectingIsKept() = live { r, d ->
        val theirs = SoloistPlayRequest(tracks(21, 22, 23, 24), 0, 0, false, "spotify:playlist:pc", repeatMode = 0)
        r.hear(d.startLive(SoloistMessages.connectPlay(theirs)))
        r.hear(d.live(SoloistMessages.getState()))
        r.waitMs(3_000)
        assertEquals(track(21), r.player.currentMediaItem?.mediaId)
        val row = r.shown().indexOf(track(23))
        assertTrue("${r.shown()}", row > 0)
        r.disconnect()
        r.player.seekTo(row, 0L)
        r.player.play()
        r.settle()
        assertEquals(track(23), r.player.currentMediaItem?.mediaId)
        r.reconnect()
        r.waitMs(3_000)
        assertEquals(track(23), r.player.currentMediaItem?.mediaId)
        assertEquals(track(23), d.uri)
        assertEquals(track(24), r.coming().first())
        assertEquals(track(24), d.future.first())
    }

    /** A-14: shuffle and repeat, chosen on the watch with the channel down: shown at once, told when it is back. */
    @Test fun shuffleAndRepeatChosenWhileReconnectingAreKept() = live { r, d ->
        r.touch(listOf(1, 2, 3, 4), at = 0)
        r.waitMs(3_000)
        r.disconnect()
        assertTrue(r.player.isCommandAvailable(Player.COMMAND_SET_SHUFFLE_MODE))
        r.player.shuffleModeEnabled = true
        r.player.repeatMode = Player.REPEAT_MODE_ALL
        r.settle()
        assertTrue(r.player.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_ALL, r.player.repeatMode)
        r.reconnect()
        r.waitMs(6_000)
        assertTrue(d.shuffle)
        assertTrue(d.repeatContext)
        assertTrue(r.player.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_ALL, r.player.repeatMode)
    }
}
