// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import android.app.Application
import android.os.Bundle
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.playback.soloist.MemorySoloistKeyStore
import dev.lelonio.square.playback.soloist.SoloistAnnouncer
import dev.lelonio.square.playback.soloist.SoloistBuildStore
import dev.lelonio.square.playback.soloist.SoloistChannel
import dev.lelonio.square.playback.soloist.SoloistDiagnostics
import dev.lelonio.square.playback.soloist.SoloistEngine
import dev.lelonio.square.playback.soloist.SoloistHost
import dev.lelonio.square.playback.soloist.SoloistMessages
import dev.lelonio.square.playback.soloist.SoloistPlayRequest
import dev.lelonio.square.playback.soloist.SoloistPlayer
import dev.lelonio.square.playback.soloist.SoloistProcess
import dev.lelonio.square.playback.soloist.SoloistQuality
import dev.lelonio.square.playback.soloist.SoloistQueueSender
import dev.lelonio.square.playback.soloist.SoloistRemotePolicy
import java.io.File
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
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
 * The queue with Soloist, down the road the app takes: a [MediaController], the session with [MediaBrowseTree], and
 * the real [SoloistPlayer] on a fake process and socket.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
@LooperMode(LooperMode.Mode.PAUSED)
@UnstableApi
@OptIn(ExperimentalCoroutinesApi::class)
class SoloistQueueRoadTest {
    @get:Rule val folder = TemporaryFolder()

    private fun song(id: String, extras: Bundle? = null) = MediaItem.Builder().setMediaId("spotify:track:$id").setUri("spotify:track:$id")
        .setMediaMetadata(MediaMetadata.Builder().setTitle("Song $id").setExtras(extras).build()).build()

    /** With a [device] it answers by itself, as the real one does. */
    private inner class Rig(private val device: FixtureSoloist? = null) : AutoCloseable {
        private val inbox = ArrayDeque<String>()
        private val looper = Looper.getMainLooper()
        private val scope = TestScope()
        private val treeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private lateinit var hear: (String) -> Unit
        private lateinit var closed: (Throwable?) -> Unit
        private val logFinished = CountDownLatch(1)
        val sent = mutableListOf<String>()
        /** The channel stops taking messages after this many. */
        var takes = Int.MAX_VALUE
        /** Spotify, by which a song is taken out of a playlist's queue, cannot be reached. */
        var refusesEdits = false
        val engine: SoloistEngine
        val player: SoloistPlayer
        private val session: MediaLibrarySession
        val controller: MediaController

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
                    hear = onText
                    closed = onClosed
                    object : SoloistChannel {
                        override fun send(text: String): Boolean {
                            if (takes <= 0) return false
                            if ("add_to_queue" in text) takes--
                            device?.let { inbox += it.live(text) }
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
                        try { work() } finally { logFinished.countDown() }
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
            hear(AUTH)
            player = SoloistPlayer(looper, engine, audio = null, sender = object : SoloistQueueSender {
                override fun play(request: SoloistPlayRequest): Boolean {
                    device?.let { inbox += it.startLive(SoloistMessages.connectPlay(request), fromApp = true) }
                    return true
                }
                override fun queueForEdit() = device?.cluster()
                override fun replaceQueue(device: String, body: String) =
                    (this@Rig.device?.replace(device, body) == true).also { if (it) inbox += this@Rig.device!!.window() }
                override fun edit(op: String, uid: String, before: String?) =
                    (!refusesEdits && device?.edit(op, uid, before) == true).also { if (it) inbox += device!!.window() }
            }, io = scope)
            val context = RuntimeEnvironment.getApplication()
            val fixture = AccountLocalDataFixture().also { runBlocking { it.connect() } }
            val tree = MediaBrowseTree(context, treeScope, object : SessionLikedTracks {
                override suspend fun isLiked(uri: String) = false
                override suspend fun set(uri: String, liked: Boolean) = Unit
            }, fixture.accounts)
            session = MediaLibrarySession.Builder(context, player, tree).setId(java.util.UUID.randomUUID().toString()).build()
            controller = await(MediaController.Builder(context, session.token).buildAsync())
        }

        fun settle() = repeat(8) {
            scope.runCurrent()
            shadowOf(looper).idle()
            while (inbox.isNotEmpty()) {
                hear(inbox.removeFirst())
                scope.runCurrent()
                shadowOf(looper).idle()
            }
        }

        fun <T> await(future: com.google.common.util.concurrent.ListenableFuture<T>): T {
            val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (!future.isDone && System.nanoTime() < until) settle()
            return future.get(1, TimeUnit.SECONDS)
        }

        /** Time goes by for Android, for the app and for Soloist. */
        fun time(ms: Long) = repeat((ms / 100).toInt()) {
            shadowOf(looper).idleFor(java.time.Duration.ofMillis(100))
            scope.advanceTimeBy(100)
            scope.runCurrent()
            if (!engine.status.value.reconnecting) device?.tick(100)?.let { inbox += it }
            settle()
        }
        /** The touch has reached the session, and nothing has gone to Soloist yet. */
        fun tapped() = shadowOf(looper).idle()

        /** A playlist Soloist plays as such, and keeps in its own order. */
        fun playlist() {
            val extras = Bundle().apply {
                putString(SoloistPlayer.APP_CONTEXT_EXTRA, "spotify:playlist:p")
                putBoolean(SoloistPlayer.APP_CONTEXT_ORDERED_EXTRA, true)
            }
            controller.setMediaItems((0..5).map { song("$it", extras) }, 0, 0)
            controller.prepare()
            controller.play()
            settle()
            time(3_000)
        }

        fun says(json: String) { hear(json); settle() }
        fun disconnect() { closed(null); settle(); assertTrue(engine.status.value.reconnecting) }
        /** The channel opens again, and Soloist says who is signed in. */
        fun reconnect() {
            scope.advanceTimeBy(501)
            hear(AUTH)
            settle()
            assertTrue(!engine.status.value.reconnecting)
        }
        fun ids() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId.substringAfterLast(':') }
        fun added() = sent.filter { "add_to_queue" in it }.map { it.substringAfter("spotify:track:").substringBefore('"') }

        /** The list Soloist itself is playing, chosen elsewhere: it tells the first ten rows to come. */
        fun itsOwnList(rows: List<String>) = says("""{"type":"queue_changed","upcoming":[""" + rows.take(10).joinToString(",") {
            """{"item":{"uri":"spotify:track:$it"},"source":"context","uid":"u$it"}"""
        } + "]}")

        fun ask(items: List<MediaItem>) = controller.sendCustomCommand(
            SessionCommand(I06_ENQUEUE_CONFIRMED, Bundle.EMPTY), i06QueueArgs(items))
        fun enqueue(items: List<MediaItem>): SessionResult = await(ask(items))

        override fun close() {
            controller.release()
            session.release()
            player.release()
            engine.stop(force = true)
            treeScope.cancel()
            logFinished.await(5, TimeUnit.SECONDS)
        }
    }

    /**
     * CB-3: an album of fourteen while Soloist plays a list of its own. All fourteen went, Soloist names ten, and
     * the app said it could not add them: whoever tried again had them twice.
     */
    @Test fun anAlbumLongerThanWhatSoloistTellsIsAddedWhenAllOfItWasTaken() = Rig().use { rig ->
        rig.says(PLAYING)
        rig.itsOwnList((1..6).map { "c$it" })
        rig.sent.clear()
        val album = (1..14).map { "a$it" }

        val answer = rig.enqueue(album.map(::song))

        assertEquals(album, rig.added())
        assertEquals(SessionResult.RESULT_SUCCESS, answer.resultCode)
        assertEquals(14, answer.extras.getInt(I06_QUEUE_ADDED))
    }

    /** CB-4: the channel goes after the fourth. */
    @Test fun anAlbumHalfTakenBySoloistSaysHowMuchOfItIsThere() = Rig().use { rig ->
        rig.says(PLAYING)
        rig.itsOwnList((1..6).map { "c$it" })
        rig.sent.clear()
        rig.takes = 4

        val answer = rig.enqueue((1..14).map { song("a$it") })

        assertEquals((1..4).map { "a$it" }, rig.added())
        assertEquals(4, answer.extras.getInt(I06_QUEUE_ADDED))
    }

    /** The app's own list: the song is in it at once, and Soloist hears of it once the channel is back, one time. */
    @Test fun aSongAddedToTheAppsListWhileSoloistReconnectsIsThereAtOnce() = Rig().use { rig ->
        rig.controller.setMediaItems((0..2).map { song("$it") }, 0, 0)
        rig.settle()
        rig.disconnect()
        rig.sent.clear()
        val answer = rig.enqueue(listOf(song("new")))
        assertEquals(SessionResult.RESULT_SUCCESS, answer.resultCode)
        assertEquals(1, answer.extras.getInt(I06_QUEUE_ADDED))
        assertEquals(1, rig.ids().count { it == "new" })
        rig.reconnect()
        assertEquals("not twice", 1, rig.ids().count { it == "new" })
    }

    /** Soloist's own list, and the channel back in time: the answer is Soloist's, and the song goes once. */
    @Test fun aSongAddedToSoloistsListWhileItReconnectsGoesWhenTheChannelIsBack() = Rig().use { rig ->
        rig.says(PLAYING)
        rig.itsOwnList((1..6).map { "c$it" })
        rig.disconnect()
        rig.sent.clear()
        val answer = rig.ask(listOf(song("new")))
        rig.settle()
        assertTrue("nobody has taken it yet", !answer.isDone)
        rig.reconnect()
        assertEquals(1, rig.await(answer).extras.getInt(I06_QUEUE_ADDED))
        assertEquals(listOf("new"), rig.added())
    }

    /** Back too late: it was called a failure, so it does not go afterwards, or whoever tried again has it twice. */
    @Test fun aSongCalledAFailureDoesNotGoWhenTheChannelIsBack() = Rig().use { rig ->
        rig.says(PLAYING)
        rig.itsOwnList((1..6).map { "c$it" })
        rig.disconnect()
        rig.sent.clear()
        val answer = rig.ask(listOf(song("new")))
        rig.settle()
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(6))
        rig.reconnect()
        val told = rig.await(answer)
        assertTrue("$told", told.resultCode != SessionResult.RESULT_SUCCESS && told.extras.getInt(I06_QUEUE_ADDED) == 0)
        assertEquals(emptyList<String>(), rig.added())
    }

    private fun Rig.undo(removed: RemovedQueueItem): QueuePutBack {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val answer = scope.async { removed.putBack() }
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!answer.isCompleted && System.nanoTime() < until) settle()
        // Waited for here it would never come: the looper's clock stands still.
        if (!answer.isCompleted) { scope.cancel(); error("nobody answered the undo") }
        return runBlocking { answer.await() }.also { settle() }
    }

    /** D-2: from a paused queue «Play» changed the song and left the silence. */
    @Test fun playFromTheQueuesMenuStartsAPausedSoloist() = Rig(FixtureSoloist(asSent = true)).use { rig ->
        rig.controller.setMediaItems((0..5).map { song("$it") }, 0, 0)
        rig.controller.prepare()
        rig.controller.play()
        rig.settle()
        rig.controller.pause()
        rig.settle()
        assertTrue("paused to begin with", !rig.player.playWhenReady)
        assertTrue(DisplayedPlaybackQueue(rig.controller, videoOwner = null).let { it.play(it.entries[3]) })
        rig.settle()
        assertEquals("3", rig.player.currentMediaItem?.mediaId?.substringAfterLast(':'))
        assertTrue("it is still paused", rig.player.playWhenReady)
        assertTrue("the device itself is silent", rig.controller.isPlaying)
    }

    /** CB-2: the song taken out came back as the next one, and counted as queued by hand from then on. */
    @Test fun aSongTakenOutOfTheAppsListGoesBackToItsPlace() = Rig().use { rig ->
        rig.controller.setMediaItems((0..5).map { song("$it") }, 0, 0)
        rig.settle()
        val removed = checkNotNull(DisplayedPlaybackQueue(rig.controller).remove(3))
        rig.settle()
        assertEquals(listOf("0", "1", "2", "4", "5"), rig.ids())
        assertEquals(QueuePutBack.IN_PLACE, rig.undo(removed))
        assertEquals((0..5).map { "$it" }, rig.ids())
    }

    /** The limit there is: a playlist Soloist plays as such keeps its own order, and what is added comes next. It is said. */
    @Test fun insideAPlaylistOfSoloistsTheSongComesBackElsewhereAndTheAnswerSaysSo() = Rig(FixtureSoloist(asSent = true)).use { rig ->
        val extras = Bundle().apply {
            putString(SoloistPlayer.APP_CONTEXT_EXTRA, "spotify:playlist:p")
            putBoolean(SoloistPlayer.APP_CONTEXT_ORDERED_EXTRA, true)
        }
        rig.controller.setMediaItems((0..5).map { song("$it", extras) }, 0, 0)
        rig.controller.prepare()
        rig.controller.play()
        rig.settle()
        assertEquals((0..5).map { "$it" }, rig.ids())
        val removed = checkNotNull(DisplayedPlaybackQueue(rig.controller).remove(3))
        rig.settle()
        assertEquals("taken out", listOf("0", "1", "2", "4", "5"), rig.ids())
        assertEquals(QueuePutBack.ELSEWHERE, rig.undo(removed))
        assertEquals("next, once, and not where it was", listOf("0", "3", "1", "2", "4", "5"), rig.ids())
    }

    /** C-2: Spotify did not take it out, the row came back, and «Undo» put a second one beside it. */
    @Test fun aSongThatWasNeverTakenOutIsNotThereTwiceAfterTheUndo() = Rig(FixtureSoloist(asSent = true)).use { rig ->
        rig.playlist()
        rig.refusesEdits = true
        val removed = checkNotNull(DisplayedPlaybackQueue(rig.controller).remove(3))
        rig.settle()
        rig.time(9_000)
        assertEquals("back by itself", (0..5).map { "$it" }, rig.ids())
        assertEquals(QueuePutBack.IN_PLACE, rig.undo(removed))
        rig.time(9_000)
        assertEquals((0..5).map { "$it" }, rig.ids())
    }

    /**
     * C-3: a song just added, taken out and put back, before Spotify has shown any of it. The removal still to be done
     * took away the one put back: on the screen, and never heard. It is there once, for Soloist too. With a Spotify
     * that shows it at once there is C-1 in the way, and that one is put right elsewhere: add 0 to the lags after it.
     */
    @Test fun aSongAddedTakenOutAndPutBackInAHurryIsStillHeard() {
        for (lag in listOf(1_500L, 2_500L)) for (out in listOf(200L, 1_000L)) for (back in listOf(200L, 1_000L, 2_000L, 4_000L)) {
            val device = FixtureSoloist(asSent = true, lagMs = lag)
            Rig(device).use { rig ->
                rig.playlist()
                rig.enqueue(listOf(song("a")))
                rig.time(out)
                val removed = checkNotNull(DisplayedPlaybackQueue(rig.controller).remove(rig.ids().indexOf("a")))
                rig.time(back)
                rig.undo(removed)
                rig.time(20_000)
                val at = "lag $lag, out after $out, back after $back: ${rig.ids()}, ${device.future}"
                assertEquals("on the screen, $at", 1, rig.ids().count { it == "a" })
                assertEquals("in Soloist's queue, $at", 1, device.future.count { it == "spotify:track:a" })
            }
        }
    }

    /** Soloist's channel does not take the song: it is not said to be back, and it can be asked for again. */
    @Test fun anUndoSoloistDoesNotTakeIsNotSaidToBeDone() {
        for (takes in listOf(0, 1)) Rig().use { rig ->
            rig.says(PLAYING)
            rig.itsOwnList((1..6).map { "c$it" })
            rig.takes = takes
            assertEquals(if (takes == 0) QueuePutBack.NOT_NOW else QueuePutBack.ELSEWHERE, rig.undo(RemovedQueueItem("X") {
                rig.controller.putBack(QueueRow(song("x"), 2, before = "spotify:track:c1", after = "spotify:track:c2", copies = 1))
            }))
            assertEquals(List(takes) { "x" }, rig.added())
        }
    }

    /** A playlist, and Soloist's commands held up past the answer: the songs called lost do not go afterwards. */
    @Test fun aSongTooLateForAPlaylistOfSoloistsIsNotAdded() = Rig(FixtureSoloist(asSent = true)).use { rig ->
        rig.playlist()
        rig.sent.clear()
        val answer = rig.ask(listOf(song("late")))
        rig.tapped()
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(SoloistPlayer.ADD_ANSWER_MS + 200))
        val told = rig.await(answer)
        assertTrue("$told", told.resultCode != SessionResult.RESULT_SUCCESS)
        rig.time(3_000)
        assertEquals(emptyList<String>(), rig.added())
        assertEquals(0, rig.ids().count { it == "late" })
    }

    /** With the channel down it is not half done: the song would have been added, and left where it landed. */
    @Test fun whileSoloistReconnectsNothingIsPutBackAndItCanBeAskedAgain() = Rig().use { rig ->
        rig.controller.setMediaItems((0..5).map { song("$it") }, 0, 0)
        rig.settle()
        val removed = checkNotNull(DisplayedPlaybackQueue(rig.controller).remove(3))
        rig.settle()
        rig.disconnect()
        assertEquals(QueuePutBack.NOT_NOW, rig.undo(removed))
        assertEquals(listOf("0", "1", "2", "4", "5"), rig.ids())
    }

    private class Process : SoloistProcess {
        override val output = PipedInputStream()
        private val writer = PipedOutputStream(output)
        private val gone = CountDownLatch(1)

        init {
            writer.write("""
                I [session] logged in as alice
                I [ws] websocket server listening on 127.0.0.1:39001
                I [connect] device_id=0123456789abcdef
                """.trimIndent().plus("\n").toByteArray())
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
        const val PLAYING = """{"type":"playback_state","status":"playing","item":{"uri":"spotify:track:one","name":"One"}}"""
    }
}
