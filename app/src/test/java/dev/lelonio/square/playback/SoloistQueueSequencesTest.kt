// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import android.app.Application
import android.os.Bundle
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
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
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/**
 * The songs queued by hand with Soloist: each is heard once, in its turn, and
 * then the list goes on (C-1, 23/12). The real [SoloistPlayer] and engine, on
 * the [FixtureSoloist] that answers by itself, first in the cases found by the
 * reviewer of the coherence and then in any order.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
@LooperMode(LooperMode.Mode.PAUSED)
@UnstableApi
@OptIn(ExperimentalCoroutinesApi::class)
class SoloistQueueSequencesTest {
    @get:Rule val folder = TemporaryFolder()

    private inner class Rig(
        var device: FixtureSoloist,
        /** The one that takes its place when it starts over. */
        private val again: () -> FixtureSoloist = { FixtureSoloist(asSent = true, lagMs = device.lagMs) },
    ) : AutoCloseable {
        private val home = folder.newFolder()
        private var process: Process? = null
        private var connections = 0
        var clock = 0L
            private set
        private val inbox = ArrayDeque<String>()
        /** How long each word of Soloist's takes to come, one after the other, and whether it comes twice. */
        var wordMs: () -> Long = { 0L }
        var twice: () -> Boolean = { false }
        private val onTheirWay = ArrayDeque<Pair<Long, String>>()

        /** The channel does not open: the engine tries again by itself, less and less often. */
        private var cut = false
        var network = true
        private val looper = Looper.getMainLooper()
        private val scope = TestScope()
        private lateinit var hear: (String) -> Unit
        private lateinit var closed: (Throwable?) -> Unit
        private val engine: SoloistEngine
        val player: SoloistPlayer

        /** Every song that has been in front on the device, in the order they were. */
        val heard = mutableListOf<String>()

        init {
            val build = File(home, "build").apply { writeText("test build") }
            val store = SoloistBuildStore(home)
            store.install(build, SoloistBuildStore.sha256(build), null)
            File(home, "engine.json").writeText("""{"paired":true,"owner":"$OWNER"}""")
            engine = SoloistEngine(
                host = Host(home), keys = MemorySoloistKeyStore(), store = store,
                launcher = { Process().also { process = it } },
                connector = { _, onText, onClosed ->
                    object : SoloistChannel {
                        override fun send(text: String) = (!cut).also { if (it) says(device.live(text)) }
                        override fun close() = Unit
                    }.also {
                        if (cut) onClosed(null) else {
                            connections++
                            hear = onText
                            closed = onClosed
                            // The first word of a channel, whoever opened it.
                            inbox += AUTH
                        }
                    }
                },
                announcer = object : SoloistAnnouncer {
                    override fun announce(name: String, port: Int, path: String) = Unit
                    override fun withdraw() = Unit
                },
                strays = { 0 }, diagnostics = SoloistDiagnostics(), scope = scope,
                background = { name, work ->
                    if (name == "soloist-log") kotlin.concurrent.thread(isDaemon = true) { work() } else work()
                },
            )
            assertTrue(runBlocking { engine.setKey("fixture-key") { true } })
            engine.start()
            scope.runCurrent()
            waitFor("Soloist did not read the log of its process") { engine.status.value.deviceId != null }
            player = SoloistPlayer(looper, engine, audio = null, sender = object : SoloistQueueSender {
                override fun play(request: SoloistPlayRequest) =
                    true.also { says(device.startLive(SoloistMessages.connectPlay(request), fromApp = true)) }
                override fun queueForEdit() = device.cluster()
                override fun replaceQueue(device: String, body: String) = this@Rig.device.replace(device, body).also { told(it) }
                override fun edit(op: String, uid: String, before: String?) = device.edit(op, uid, before).also { told(it) }
                private fun told(changed: Boolean) { if (changed) says(listOf(device.window())) }
            }, networkPresent = { network }, io = scope, onPlayFailed = { handedBack = true })
            settle()
        }

        /** Soloist could not go on with it, and librespot has the list that is shown. */
        var handedBack = false
            private set

        private fun waitFor(what: String, done: () -> Boolean) {
            val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (!done()) {
                check(System.nanoTime() < until) { what }
                scope.advanceTimeBy(100)
                scope.runCurrent()
                shadowOf(looper).idleFor(Duration.ofMillis(100))
                Thread.sleep(3)
            }
        }

        private fun says(words: List<String>) = words.forEach { word ->
            val at = maxOf(clock + wordMs(), onTheirWay.lastOrNull()?.first ?: 0L)
            repeat(if (twice()) 2 else 1) { onTheirWay += at to word }
        }

        fun settle() = repeat(8) {
            scope.runCurrent()
            shadowOf(looper).idle()
            while (inbox.isNotEmpty() || onTheirWay.firstOrNull()?.let { it.first <= clock } == true) {
                hear(inbox.removeFirstOrNull() ?: onTheirWay.removeFirst().second)
                scope.runCurrent()
                shadowOf(looper).idle()
            }
            ear()?.let { if (it != heard.lastOrNull()) heard += it }
        }

        /** Time goes by, for Android, for the app and for Soloist. */
        fun time(ms: Long) {
            var left = ms
            while (left > 0) {
                val bit = minOf(left, 100L)
                left -= bit
                clock += bit
                // Left without a channel for 15 s the engine starts it over, which is another story: [startsOver].
                downFor = if (cut) downFor + bit else 0
                if (down) lastDown = clock
                if (downFor > 6_000) up()
                shadowOf(looper).idleFor(Duration.ofMillis(bit))
                scope.advanceTimeBy(bit)
                scope.runCurrent()
                (device.arrivals() + device.tick(bit)).let { if (!cut) says(it) }
                settle()
            }
        }

        private var downFor = 0L

        /** The last moment without a channel: nothing could be asked of Soloist. */
        var lastDown = 0L
            private set

        /** The song in front on the device comes to its end. */
        fun songEnds() {
            if (device.sounding) device.positionMs = 199_950
            time(5_000)
        }

        val down get() = engine.status.value.reconnecting

        fun drop() {
            cut = true
            inbox.clear()
            onTheirWay.clear()
            closed(null)
            settle()
        }
        fun up() {
            cut = false
            waitFor("Soloist did not reconnect") { settle(); !down }
        }

        /** Its process ends, and the engine starts another, which has no song and no queue. False after too many. */
        fun startsOver(): Boolean {
            val was = connections
            device = again()
            inbox.clear()
            onTheirWay.clear()
            process!!.kill()
            waitFor("Soloist did not start over") {
                connections > was && engine.status.value.deviceId != null || engine.status.value.gaveUp
            }
            if (connections == was) return false
            settle()
            says(listOf(device.snapshot()))
            settle()
            return true
        }

        fun pc(songs: List<String>, link: String) {
            says(device.pcPlays(songs.map(::uri), link))
            settle()
        }

        /** Its word on where it is, for a place set by hand. */
        fun place(ms: Long) {
            device.positionMs = ms
            says(device.live("""{"command":"get_state"}"""))
            settle()
        }

        fun touch(songs: List<String>, link: String?, play: Boolean) {
            val extras = link?.let {
                Bundle().apply {
                    putString(SoloistPlayer.APP_CONTEXT_EXTRA, it)
                    putBoolean(SoloistPlayer.APP_CONTEXT_ORDERED_EXTRA, true)
                }
            }
            player.setMediaItems(songs.map { song(it, extras) }, 0, 0L)
            player.prepare()
            if (play) player.play() else player.pause()
        }
        fun add(vararg ids: String) = player.addMediaItems(ids.map { song(it) })

        /** As the app adds, which is told how many were taken; and as «Undo» puts back a row that was taken out. */
        fun enqueue(ids: List<String>) = player.enqueue(ids.map { song(it) }).let { told -> answer { told.await() } }
        fun putBack(row: QueueRow) = putBackInto(player, row).let { told -> answer { told() } }
        fun row(at: Int): QueueRow {
            fun id(row: Int) = if (row in 0 until player.mediaItemCount) player.getMediaItemAt(row).mediaId else null
            return QueueRow(player.getMediaItemAt(at), at, id(at - 1), id(at + 1), copies = shown().count { it == shown()[at] })
        }
        private fun <T> answer(wait: suspend () -> T): T {
            val answer = asking.async { wait() }
            settle()
            repeat(80) { if (!answer.isCompleted) time(100) }
            check(answer.isCompleted) { "nobody answered" }
            return runBlocking { answer.await() }
        }
        private val asking = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        fun shown() = (0 until player.mediaItemCount).map { id(player.getMediaItemAt(it)) }
        val now get() = player.currentMediaItemIndex
        fun coming() = shown().drop(now + 1)
        fun current() = player.currentMediaItem?.let(::id)
        /** By hand for the app too: one moved among the list's own songs is one of the list's from then on. */
        fun queued(row: Int) = player.showsSoloistQueue ||
            player.getMediaItemAt(row).mediaMetadata.extras?.getBoolean("dev.lelonio.square.PLAY_NEXT") == true
        fun ear() = device.uri?.substringAfterLast(':')

        /** The reason in the log for which the list went to librespot. */
        fun left() = home.walkTopDown().filter { it.name.startsWith("soloist.log") }.joinToString("") { it.readText() }
            .let { Regex("leaving Soloist reason=\"([^\"]*)\"").findAll(it).lastOrNull()?.groupValues?.get(1) ?: "?" }

        /** The rest of what the device has, listened to from the song in front to the end. */
        fun listen(atMost: Int = 60): List<String> {
            val from = heard.size - 1
            repeat(atMost) { if (device.future.isNotEmpty()) songEnds() }
            return heard.drop(from.coerceAtLeast(0))
        }

        override fun close() {
            asking.cancel()
            player.release()
            engine.stop(force = true)
        }
    }

    private fun uri(id: String) = "spotify:track:$id"
    private fun id(item: MediaItem) = item.mediaId.substringAfterLast(':')
    private fun song(id: String, extras: Bundle? = null) = MediaItem.Builder().setMediaId(uri(id))
        .setMediaMetadata(MediaMetadata.Builder().setTitle("Song $id").setExtras(extras).build()).build()

    private val playlist = (0..5).map { "$it" }
    private fun rig(lag: Long = 0L, test: (Rig) -> Unit) = Rig(FixtureSoloist(asSent = true, lagMs = lag)).use(test)

    // C-1: added while the list is held, on its way, or Soloist is reconnecting, a song came back for ever.

    /** An album still paused, a song added, then Play. */
    @Test fun aSongAddedToAnAlbumStillPausedIsHeardOnce() = rig { rig ->
        rig.touch(playlist, "spotify:album:p", play = false)
        rig.settle()
        rig.add("a")
        rig.time(2_000)
        rig.player.play()
        rig.time(10_000)
        assertEquals(listOf("0", "a", "1", "2", "3", "4", "5"), rig.shown())
        assertEquals(listOf("0", "a", "1", "2", "3", "4", "5"), rig.listen())
    }

    private fun early(held: Boolean, lag: Long) = rig(lag) { rig ->
        rig.touch(playlist, "spotify:playlist:p", play = !held)
        rig.add("a", "b")
        if (held) {
            rig.time(2_000)
            rig.player.play()
        }
        rig.time(20_000)
        assertEquals(listOf("0", "a", "b", "1", "2", "3", "4", "5"), rig.shown())
        assertEquals(listOf("0", "a", "b", "1", "2", "3", "4", "5"), rig.listen())
    }
    @Test fun songsAddedToAPlaylistStillPausedAreHeardOnce() = early(held = true, lag = 0)
    @Test fun songsAddedToAPlaylistStillPausedAreHeardOnceWithASlowConnect() = early(held = true, lag = 1_000)
    @Test fun songsAddedToAPlaylistOnItsWayAreHeardOnce() = early(held = false, lag = 0)
    @Test fun songsAddedToAPlaylistOnItsWayAreHeardOnceWithASlowConnect() = early(held = false, lag = 1_000)

    private fun down(next: Boolean) = rig { rig ->
        rig.touch(playlist, "spotify:playlist:p", play = true)
        rig.time(3_000)
        rig.drop()
        if (next) rig.player.seekToNextMediaItem()
        rig.add("a", "b")
        rig.up()
        rig.time(20_000)
        val rest = if (next) listOf("1", "a", "b", "2", "3", "4", "5") else listOf("0", "a", "b", "1", "2", "3", "4", "5")
        assertEquals(rest, listOf(rig.current()) + rig.coming())
        assertEquals(rest, rig.listen())
    }
    @Test fun songsAddedWhileItReconnectsAreHeardOnce() = down(next = false)
    @Test fun songsAddedAfterANextWhileItReconnectsAreHeardOnce() = down(next = true)

    // What the sequences below have found (23/12), each on its own.

    private fun Rig.plays(songs: List<String> = playlist, link: String? = "spotify:playlist:p") {
        touch(songs, link, play = true)
        time(6_000)
        assertEquals(songs.first(), ear())
    }
    private fun Rig.rest() = listOf(current()) + coming()
    private fun Rig.goesOnAs(vararg songs: String) {
        time(25_000)
        assertEquals("on the screen", songs.toList(), rest())
        assertEquals("in the ears", songs.toList(), listen())
    }

    /** The pause came before the song had gone to Soloist, and it never went. */
    @Test fun aSongAddedJustBeforeAPauseIsHeard() = rig { rig ->
        rig.plays()
        rig.add("a")
        rig.player.pause()
        rig.time(3_000)
        rig.player.play()
        rig.goesOnAs("0", "a", "1", "2", "3", "4", "5")
    }

    /** A Soloist that starts over has nothing queued, and what it had was taken for heard. */
    @Test fun songsAddedAreStillThereWhenSoloistStartsOver() = rig { rig ->
        rig.plays()
        rig.add("a", "b")
        rig.time(6_000)
        rig.player.pause()
        rig.time(1_000)
        assertTrue(rig.startsOver())
        rig.player.play()
        rig.goesOnAs("0", "a", "b", "1", "2", "3", "4", "5")
    }
    @Test fun songsAddedAreStillThereWhenSoloistStartsOverUnderAListNotPlayedYet() = rig { rig ->
        rig.plays()
        rig.add("a", "b")
        rig.time(6_000)
        rig.player.pause()
        rig.time(1_000)
        rig.touch(listOf("x", "y", "z"), null, play = false)
        assertTrue(rig.startsOver())
        rig.player.play()
        rig.goesOnAs("x", "a", "b", "y", "z")
    }

    @Test fun aSongAddedAsSoloistEndsIsStillToCome() = rig { rig ->
        rig.plays()
        rig.player.pause()
        rig.time(1_000)
        rig.add("a")
        assertTrue(rig.startsOver())
        rig.player.play()
        rig.goesOnAs("0", "a", "1", "2", "3", "4", "5")
    }

    /** Soloist went past the songs queued before it was given them, and they were taken for heard. */
    @Test fun songsAddedAreHeardWhenTheFirstSongEndsBeforeSoloistHasThem() = rig(lag = 1_500) { rig ->
        rig.plays(listOf("x", "y", "z"), "spotify:playlist:x")
        rig.player.pause()
        rig.touch(playlist, "spotify:playlist:p", play = false)
        rig.add("a", "b")
        rig.player.play()
        rig.time(200)
        rig.songEnds()
        rig.goesOnAs("1", "a", "b", "2", "3", "4", "5")
    }

    /** Each went by itself, and a check under way gave the later ones first. */
    @Test fun songsAddedOneByOneAroundAReconnectionKeepTheirOrder() = rig { rig ->
        rig.plays()
        rig.add("a")
        rig.drop()
        rig.add("b")
        rig.add("c", "d")
        rig.up()
        rig.add("e")
        rig.goesOnAs("0", "a", "b", "c", "d", "e", "1", "2", "3", "4", "5")
    }

    /** Taken out before Soloist had shown it: it was looked for under a name it did not have there. */
    @Test fun aSongTakenOutJustAfterItWasAddedIsNotHeard() = rig(lag = 1_500) { rig ->
        rig.plays()
        rig.add("a", "b", "c")
        rig.player.removeMediaItem(2)
        rig.goesOnAs("0", "a", "c", "1", "2", "3", "4", "5")
    }
    @Test fun aSongTakenOutAndAddedAgainIsHeardOnce() = rig(lag = 1_500) { rig ->
        rig.plays()
        rig.add("a", "b")
        rig.settle()
        rig.player.removeMediaItem(1)
        rig.time(300)
        rig.add("a")
        rig.time(25_000)
        assertEquals(setOf("a", "b"), rig.coming().take(2).toSet())
        assertEquals(listOf("1", "2", "3", "4", "5"), rig.coming().drop(2))
        assertEquals(rig.rest(), rig.listen())
    }

    @Test fun aSongTakenOutAndPutBackAfterSoloistHasStartedOverIsHeard() = rig { rig ->
        rig.plays()
        rig.add("a", "b")
        rig.time(6_000)
        rig.player.pause()
        rig.time(1_000)
        assertTrue(rig.startsOver())
        rig.player.removeMediaItem(1)
        rig.add("a")
        rig.player.play()
        rig.goesOnAs("0", "b", "a", "1", "2", "3", "4", "5")
    }

    /** Soloist still had it when its queue became the list here, and it was one of its songs. */
    @Test fun aSongTakenOutJustBeforeAPcTakesOverDoesNotComeBack() = rig(lag = 1_500) { rig ->
        rig.plays()
        rig.add("a", "b", "c")
        rig.player.removeMediaItem(2)
        rig.pc(listOf("x", "y", "z"), "spotify:playlist:q")
        rig.drop()
        rig.player.seekToNextMediaItem()
        rig.up()
        rig.goesOnAs("a", "c", "y", "z")
    }

    /** Next on a song queued on a PC's list, chosen here with the channel down: it is a Play, and the song was left in the queue too. */
    @Test fun aSongQueuedOnAPcsListAndReachedWhileItReconnectsIsHeardOnce() = rig { rig ->
        rig.pc(playlist, "spotify:playlist:q")
        rig.time(3_000)
        rig.add("a", "b", "c")
        rig.time(3_000)
        rig.drop()
        rig.player.seekToNextMediaItem()
        rig.player.seekToNextMediaItem()
        rig.up()
        rig.goesOnAs("b", "c", "1", "2", "3", "4", "5")
    }
    @Test fun aSongQueuedAndSteppedOverInAListNotPlayedYetDoesNotComeBack() = rig { rig ->
        rig.plays()
        rig.add("a", "b", "c")
        rig.time(6_000)
        rig.player.pause()
        rig.touch(listOf("x", "y", "z"), null, play = false)
        rig.player.seekToNextMediaItem()
        rig.player.seekToNextMediaItem()
        rig.player.play()
        rig.goesOnAs("b", "c", "y", "z")
    }

    /** Shuffled there, the songs already heard come again, and were in the list twice. */
    @Test fun aPcsShuffledListTakenOverHasEverySongOnce() = rig { rig ->
        rig.pc(playlist, "spotify:playlist:q")
        rig.time(3_000)
        rig.songEnds()
        rig.player.shuffleModeEnabled = true
        rig.time(3_000)
        assertTrue("${rig.shown()}", "0" in rig.coming())
        rig.drop()
        rig.player.seekToNextMediaItem()
        rig.up()
        rig.time(25_000)
        assertEquals(playlist, rig.shown().sorted())
    }

    /** It says ten rows by itself, and the others were not on the screen. */
    @Test fun everySongAddedToAPcsListIsShown() = rig { rig ->
        rig.pc(playlist, "spotify:playlist:q")
        rig.time(3_000)
        val many = (1..14).map { "n$it" }
        rig.add(*many.toTypedArray())
        rig.goesOnAs("0", *many.toTypedArray(), "1", "2", "3", "4", "5")
    }

    @Test fun everySongAddedIsShownWhenAPcTakesOver() = rig(lag = 1_500) { rig ->
        val many = (1..14).map { "n$it" }
        rig.plays()
        rig.add("a", *many.toTypedArray())
        rig.time(6_000)
        rig.player.removeMediaItem(1)
        rig.pc(listOf("x", "y", "z"), "spotify:playlist:q")
        rig.time(25_000)
        assertEquals(many + listOf("y", "z"), rig.coming())
    }

    /** The order made here a moment before was put on the PC's list, over the one made there since. */
    @Test fun theOrderOfAPcsListIsNotUndone() = rig(lag = 1_500) { rig ->
        rig.plays(link = null)
        rig.add("a", "b", "c")
        rig.time(6_000)
        rig.player.moveMediaItem(3, 1)
        rig.pc(listOf("x", "y", "z"), "spotify:playlist:q")
        val before = rig.coming()
        assertEquals(setOf("a", "b", "c"), before.take(3).toSet())
        rig.player.moveMediaItem(3, 2)
        rig.goesOnAs("x", before[0], before[2], before[1], "y", "z")
    }

    /** The row it was put in front of had just begun, and it went last. */
    @Test fun aSongMovedInFrontOfTheOneThatHasJustBegunComesNext() = rig { rig ->
        rig.pc(playlist, "spotify:playlist:q")
        rig.time(3_000)
        rig.add("a", "b", "c")
        rig.time(3_000)
        rig.player.seekToNextMediaItem()
        rig.player.moveMediaItem(3, 1)
        rig.goesOnAs("a", "c", "b", "1", "2", "3", "4", "5")
    }

    /** D-4: Play waited half a minute for nothing, or started the list that had been here before. */
    @Test fun aPcsListGoesOnAfterSoloistHasStartedOver() {
        for (before in listOf(false, true)) for (paused in listOf(true, false)) for (shuffled in listOf(false, true)) rig { rig ->
            if (before) rig.plays(listOf("x", "y", "z"))
            rig.pc(playlist, "spotify:playlist:q")
            rig.time(3_000)
            if (shuffled) rig.player.shuffleModeEnabled = true
            rig.time(3_000)
            rig.add("a", "b")
            rig.time(3_000)
            rig.songEnds()
            assertEquals("a", rig.ear())
            val rest = rig.rest()
            if (paused) rig.player.pause()
            rig.time(1_000)
            assertTrue(rig.startsOver())
            rig.time(3_000)
            assertEquals("the list on the screen", rest, rig.rest())
            assertEquals("it starts by itself", false, rig.device.sounding)
            rig.player.play()
            rig.goesOnAs(*rest.map { it!! }.toTypedArray())
        }
    }

    /**
     * D-5: taken out in the last second before its turn, while the removal was still on its way. Soloist began it all
     * the same, and the music went to librespot. It is stepped over, and nothing of it is heard.
     */
    @Test fun aSongTakenOutAsItsTurnComesIsSteppedOver() {
        for (link in listOf("spotify:playlist:p", null)) for (write in listOf(200L, 1_000L)) for (before in listOf(100L, 500L, 900L, 1_500L, 2_500L)) rig(write) { rig ->
            val at = "playlist=${link != null}, taken out $before ms before, written in $write ms"
            rig.device.writeMs = { write }
            rig.plays(link = link)
            rig.add("a", "b")
            rig.time(10_000)
            rig.place(200_000 - before)
            rig.player.removeMediaItem(1)
            rig.time(before + 10_000)
            assertEquals("librespot has the music, $at", false, rig.handedBack)
            assertEquals(at, listOf("b", "1", "2", "3", "4", "5"), rig.rest())
            assertEquals(at, "b", rig.ear())
            assertTrue(at, rig.device.sounding && rig.player.playWhenReady)
            assertEquals(at, rig.rest(), rig.listen())
        }
    }

    private fun rig(codes: FixtureSoloist.Codes, test: (Rig) -> Unit) =
        FixtureSoloist(asSent = true, codes = codes).let { Rig(it) { FixtureSoloist(asSent = true, codes = codes) }.use(test) }

    /** D-6: should Soloist give a song the name of one already heard, the row put in front of it went first. */
    @Test fun aSongMovedInFrontOfOneWithAnOldNameGoesThere() = rig(FixtureSoloist.Codes.REUSED) { rig ->
        rig.pc(playlist, "spotify:playlist:q")
        rig.time(3_000)
        rig.add("a")
        rig.time(3_000)
        repeat(2) {
            rig.songEnds()
            rig.time(3_000)
        }
        rig.add("b", "c", "d")
        rig.time(3_000)
        rig.player.moveMediaItem(rig.shown().indexOf("c"), rig.shown().indexOf("b"))
        rig.time(3_000)
        rig.player.moveMediaItem(rig.shown().indexOf("d"), rig.shown().indexOf("b"))
        rig.goesOnAs("1", "c", "d", "b", "2", "3", "4", "5")
    }

    @Test fun aSongWithTheNameOfOneTakenOutIsHeard() = rig(FixtureSoloist.Codes.REUSED) { rig ->
        rig.plays()
        rig.add("a")
        rig.time(3_000)
        rig.player.removeMediaItem(1)
        rig.time(100)
        rig.add("b")
        rig.goesOnAs("0", "b", "1", "2", "3", "4", "5")
    }

    @Test fun aSongPutBackWithTheNameItHadIsHeard() {
        for (link in listOf("spotify:playlist:p", null)) for (back in listOf(0L, 300L, 1_100L, 2_500L)) rig(FixtureSoloist.Codes.REUSED) { rig ->
            rig.plays(link = link)
            rig.add("a", "b")
            rig.time(6_000)
            rig.player.removeMediaItem(2)
            rig.time(back)
            rig.add("b")
            rig.goesOnAs("0", "a", "b", "1", "2", "3", "4", "5")
        }
    }

    /** D-6: should it not keep the names it is sent, the songs queued were given again and again. */
    @Test fun songsWhoseNamesAreNotKeptAreHeardOnce() {
        for (link in listOf("spotify:playlist:p", null)) rig(FixtureSoloist.Codes.REWRITTEN) { rig ->
            rig.plays(link = link)
            rig.add("a", "b", "c")
            rig.time(8_000)
            rig.player.removeMediaItem(2)
            rig.time(8_000)
            rig.player.moveMediaItem(2, 1)
            rig.time(8_000)
            rig.add("d", "e")
            rig.time(300)
            rig.player.moveMediaItem(2, 1)
            rig.time(8_000)
            // Played by a choice from here, it is not to come there as well.
            rig.drop()
            rig.player.seekToNextMediaItem()
            rig.up()
            rig.goesOnAs("a", "c", "d", "e", "1", "2", "3", "4", "5")
            assertEquals(false, rig.handedBack)
        }
    }

    /**
     * Found by the sequences (23/12): Play on a PC's list, with the channel down and Soloist gone on by itself. The list
     * that goes again had the songs queued by hand among its own, and Soloist had them already.
     */
    @Test fun aPcsListPlayedAgainHasTheSongsQueuedOnce() = rig { rig ->
        rig.pc(playlist, "spotify:playlist:q")
        rig.time(3_000)
        rig.add("a", "b", "c")
        rig.time(3_000)
        rig.drop()
        rig.player.pause()
        rig.time(100)
        rig.player.play()
        rig.device.positionMs = 199_950
        rig.time(1_000)
        assertEquals("a", rig.ear())
        rig.up()
        rig.time(25_000)
        assertEquals(1, rig.shown().count { it == "b" })
        assertEquals(1, rig.shown().count { it == "c" })
        assertEquals(rig.rest(), rig.listen())
    }

    /** Found by the sequences too: Pause, Play and at once Next on a PC's list. Only that song was left of it. */
    @Test fun theNextSongOfAPcsListAskedAsItComesBackIsOfThatList() {
        for (added in listOf(emptyList(), listOf("a"), listOf("a", "b"))) rig { rig ->
            rig.pc(playlist, "spotify:playlist:q")
            rig.time(3_000)
            if (added.isNotEmpty()) rig.add(*added.toTypedArray())
            rig.time(3_000)
            rig.player.pause()
            rig.time(2_000)
            rig.player.play()
            rig.player.seekToNextMediaItem()
            rig.time(25_000)
            val coming = added + listOf("1", "2", "3", "4", "5")
            assertEquals(coming, listOf(rig.current()) + rig.coming())
            assertEquals(coming, rig.listen())
            assertEquals(false, rig.handedBack)
        }
    }

    /** And the list held as Soloist starts over was on the screen only at the next change: a song was taken out, and it
     * was another one. */
    @Test fun aPcsListHeldAsSoloistStartsOverIsTheOneOnTheScreen() = rig { rig ->
        rig.pc(playlist, "spotify:playlist:q")
        rig.time(3_000)
        rig.add("a", "b")
        rig.time(3_000)
        rig.player.moveMediaItem(2, 5)
        rig.time(3_000)
        assertEquals(listOf("0", "a", "1", "2", "3", "b", "4", "5"), rig.shown())
        rig.startsOver()
        val shown = rig.shown()
        rig.player.removeMediaItem(shown.indexOf("1"))
        assertEquals(shown - "1", rig.shown())
        rig.player.play()
        rig.time(25_000)
        assertEquals(shown - "1", rig.shown())
        rig.goesOnAs(*(shown - "1").toTypedArray())
    }

    /** And a row moved just after the shuffle goes off, which Soloist cannot take: its new order never came to the screen,
     * with a Connect still at the one before. */
    @Test fun theOrderAfterAShuffleIsShownWhateverIsMovedMeanwhile() {
        for (lag in listOf(0L, 1_500L, 2_500L)) for (wait in listOf(100L, 1_000L, 1_700L, 2_300L)) rig(lag) { rig ->
            rig.plays()
            rig.player.shuffleModeEnabled = true
            rig.time(10_000)
            // The first songs of the playlist are past once it goes in its order again: they are no rows of Soloist's.
            fun past() = rig.coming().firstOrNull { it < rig.current()!! }
            while (past() == null) { rig.songEnds(); rig.time(6_000) }
            val row = rig.shown().indexOf(past())
            rig.player.shuffleModeEnabled = false
            rig.time(wait)
            rig.player.moveMediaItem(row, if (row == rig.now + 1) row + 1 else rig.now + 1)
            rig.time(15_000)
            val said = "lag $lag, moved after $wait"
            assertEquals(said, rig.device.future.map { it.substringAfterLast(':') }, rig.coming())
            assertEquals(said, rig.rest(), rig.listen())
        }
    }

    /** The song that begins is told a moment before the queue without it. Soloist ended in that moment, and the list held
     * had the song twice. */
    @Test fun aSongOfAPcsListThatBeginsIsNotTheNextOneToo() = rig { rig ->
        rig.pc(playlist, "spotify:playlist:q")
        rig.time(3_000)
        rig.add("a", "b")
        rig.time(3_000)
        var words = 0
        rig.wordMs = { if (words++ == 0) 0L else 60_000L }
        rig.device.positionMs = 199_950
        rig.time(500)
        assertEquals("a", rig.current())
        assertEquals(listOf("0", "a", "b", "1", "2", "3", "4", "5"), rig.shown())
        rig.wordMs = { 0L }
        rig.startsOver()
        rig.player.play()
        rig.goesOnAs("a", "b", "1", "2", "3", "4", "5")
    }

    private fun Rig.keeps(songs: List<String>, ms: Long) = repeat((ms / 500).toInt()) {
        time(500)
        assertEquals("after ${it * 500} ms", songs, coming().filter(songs::contains))
    }

    /** D-3: added with no network, the song is there for Soloist, and Connect's picture is still the one before. */
    @Test fun aSongAddedWithNoNetworkIsShownUntilItIsHeard() {
        for (link in listOf("spotify:playlist:p", null)) for (late in listOf(1_000L, 3_000L, 8_000L)) rig { rig ->
            rig.plays(link = link)
            rig.network = false
            rig.device.frozen = true
            rig.add("a")
            rig.keeps(listOf("a"), 20_000)
            rig.network = true
            rig.keeps(listOf("a"), late)
            rig.device.frozen = false
            rig.keeps(listOf("a"), 10_000)
            rig.goesOnAs("0", "a", "1", "2", "3", "4", "5")
        }
    }

    /** The same with a Connect that is always late. */
    @Test fun songsAddedWithAVerySlowConnectAreShownUntilTheyAreHeard() {
        for (lag in listOf(4_500L, 5_500L, 7_000L)) rig(lag) { rig ->
            rig.plays()
            rig.time(10_000)
            rig.add("a", "b")
            rig.keeps(listOf("a", "b"), 25_000)
            rig.goesOnAs("0", "a", "b", "1", "2", "3", "4", "5")
        }
    }

    /** More than Connect's picture holds: those past its end were taken for heard. */
    @Test fun aHundredAndTwentySongsAreAllShownAndHeard() = rig(lag = 900) { rig ->
        rig.plays()
        val many = (1..120).map { "n$it" }
        rig.add(*many.toTypedArray())
        rig.keeps(many, 15_000)
        assertEquals(listOf("0") + many + listOf("1", "2", "3", "4", "5"), rig.rest())
        rig.songEnds()
        rig.keeps(many.drop(1), 8_000)
        assertEquals(many + listOf("1", "2", "3", "4", "5"), rig.listen(atMost = 200))
        assertEquals(false, rig.handedBack)
    }

    /** D-2: of its queue Soloist tells ten rows by itself, and a row past those went back where it was, without a word. */
    @Test fun aSongPastTheTenthRowStaysWhereItIsPut() {
        for (link in listOf("spotify:playlist:p", null)) for (wait in listOf(0L, 300L, 6_000L)) for ((from, to) in listOf(11 to 1, 2 to 12)) rig(lag = 300) { rig ->
            rig.plays(link = link)
            val songs = (1..14).map { "n$it" }.toMutableList()
            rig.add(*songs.toTypedArray())
            rig.time(wait)
            rig.player.moveMediaItem(1 + from, 1 + to)
            songs.add(to, songs.removeAt(from))
            rig.goesOnAs("0", *songs.toTypedArray(), "1", "2", "3", "4", "5")
        }
    }
    @Test fun aSongOfAPlaylistPastTheTenthRowStaysWhereItIsPut() = rig(lag = 300) { rig ->
        rig.plays((0..29).map { "$it" })
        for ((from, to) in listOf(15 to 2, 18 to 3, 5 to 2)) {
            val songs = rig.coming().toMutableList()
            rig.player.moveMediaItem(1 + from, 1 + to)
            songs.add(to, songs.removeAt(from))
            rig.time(8_000)
            assertEquals("row $from to $to", songs, rig.coming())
        }
        assertEquals(rig.rest(), rig.listen())
    }

    /** Moved to the end of those queued it went in front of what was the next song here, which there was another. */
    @Test fun aSongMovedJustAfterAShuffleStaysAmongThoseQueued() = rig { rig ->
        rig.plays()
        rig.add("a", "b", "c")
        rig.time(6_000)
        rig.player.shuffleModeEnabled = true
        rig.player.moveMediaItem(1, 3)
        rig.time(25_000)
        assertEquals(listOf("b", "c", "a"), rig.coming().take(3))
        assertEquals(rig.rest(), rig.listen())
    }

    /** The song on its way was put anywhere, and all those before it were taken for heard. */
    @Test fun aShuffleJustAfterANextLosesNoSong() = rig { rig ->
        val songs = (0..29).map { "$it" }
        rig.plays(songs, link = null)
        rig.player.seekToNextMediaItem()
        rig.player.shuffleModeEnabled = true
        rig.time(25_000)
        assertEquals("1", rig.current())
        assertEquals((2..29).map { "$it" }.toSet(), rig.coming().toSet())
        assertEquals(rig.rest(), rig.listen())
    }

    /** The order Soloist gives a PC's list was asked for a moment later, and a pause meanwhile let it go. */
    @Test fun theNewOrderOfAPcsListIsShownWithAPauseJustAfter() = rig { rig ->
        rig.pc(playlist, "spotify:playlist:q")
        rig.time(3_000)
        rig.player.shuffleModeEnabled = true
        rig.time(200)
        rig.player.pause()
        rig.time(10_000)
        assertEquals(rig.device.future.map { it.substringAfterLast(':') }, rig.coming())
    }

    /**
     * What a listener, a PC and the network may do to that queue, in any order:
     * songs added, taken out and moved, Next, a song that ends, Shuffle, a
     * pause, other lists, a channel that falls and a Soloist that starts over.
     * Then, left in peace, everything is listened to the end.
     *
     * Each song added is heard once, in its turn, and the list goes on after
     * it; the screen and the device say the same song; none is there twice.
     * Whose turn it is, is decided here, and not read from the screen.
     *
     * [nasty]: a Soloist whose words come late and twice, that is reached late
     * by what is written, by a Connect that may be seconds behind, or none;
     * and that gives the songs names of its own.
     */
    private inner class Sequence(private val seed: Long, private val undo: Boolean, private val nasty: Boolean) {
        private val dice = java.util.Random(seed)
        private val story = StringBuilder()
        private var wrong: String? = null
        private val whims = java.util.Random(seed xor 0x5eedL)
        private fun soloist(asSent: Boolean, lagMs: Long, codes: FixtureSoloist.Codes) =
            FixtureSoloist(asSent = asSent, lagMs = lagMs, codes = codes, writeMs = { if (nasty) any(0L, 0L, 100L, 400L, 1_000L) else 0L })
        private fun <T> any(vararg of: T) = of[whims.nextInt(of.size)]
        private val rig = dice.let {
            val asSent = it.nextInt(3) != 0
            val lag = listOf(0L, 0L, 300L, 1_500L)[it.nextInt(4)].let { lag -> if (nasty) any(lag, lag, 2_500L) else lag }
            val codes = if (nasty) any(*FixtureSoloist.Codes.entries.toTypedArray()) else FixtureSoloist.Codes.NEW
            Rig(soloist(asSent, lag, codes)) { soloist(true, lag, codes) }
        }.also { if (nasty) { it.wordMs = { any(0L, 0L, 50L, 200L, 600L) }; it.twice = { whims.nextInt(4) == 0 } } }
        private var names = 0

        /** The songs added that are still to be heard, in their order, and the ones taken out, with the time. */
        private val hand = mutableListOf<String>()
        private val out = mutableMapOf<String, Long>()
        private var read = 0

        /** What plays was chosen on a PC. */
        private var pc = false

        /** Next pressed again before anything has changed goes one further, and those between may not be heard. */
        private var askedFrom: String? = null
        private val passed = mutableSetOf<String>()

        /** The rows taken out, with «Undo» still on the screen; the list's own songs put back, which are queued by hand
         * from then on; and those put back whose place is not known: Soloist had them already, where they were. */
        private val rows = mutableListOf<QueueRow>()
        private val adopted = mutableSetOf<String>()
        private val loose = mutableSetOf<String>()

        /** Librespot has the list, or Soloist does not start any more. */
        private var over = false

        /** Why the music went to librespot: such a sequence says nothing of what would have come after, and is counted apart. */
        val left: String? get() = if (rig.handedBack) rig.left() else null

        private fun byHand(id: String) = id.startsWith("n") || id in adopted
        private fun list() = rig.shown().mapIndexed { i, song -> if (i == rig.now) "[$song]" else song }.toString()
        private fun note(what: String) {
            story.append("\n  $what -> ${list()}${if (rig.down) " CHANNEL DOWN" else ""}, on Soloist ${rig.ear()} + " +
                "${rig.device.future.map { it.substringAfterLast(':') }}")
        }
        private fun never(what: String) { if (wrong == null) { wrong = what; story.append("\n  !!! $what") } }

        /** What has been in front, on the device or on the screen, is not to come any more. */
        private fun follows() {
            while (read < rig.heard.size) {
                val song = rig.heard[read++]
                hand.remove(song)
                // Connect takes a song out, and it is a couple of seconds behind.
                if (out[song]?.let { rig.clock - maxOf(it, rig.lastDown) > 8_000 } == true && !rig.handedBack) never("$song was taken out, and is heard")
            }
            rig.current()?.let(hand::remove)
        }

        private fun time(ms: Long) = repeat((ms / 100).toInt()) { rig.time(100); follows() }

        private fun chooses() {
            val name = "${"lpq"[listOf(0, 1, 1, 2)[dice.nextInt(4)]]}${names++}"
            QueueSelection.revision++
            rows.clear()
            val songs = (0..7).map { "$name-$it" }
            val theirs = name[0] == 'q' && !rig.down
            pc = theirs
            val play = theirs || rig.down || dice.nextInt(3) != 0
            if (!play) { rig.player.pause(); time(500) }
            // A PC's list plays over ours: of the songs queued by hand Soloist has those it was given.
            if (theirs) {
                rig.pc(songs, "spotify:playlist:$name")
                // What it says of it comes a moment later, and a listener who touches that queue has it on the screen.
                if (nasty) time(3_000)
                val there = rig.device.future.map { it.substringAfterLast(':') }.filter(hand::contains)
                hand.clear()
                hand += there
            } else {
                rig.touch(songs, "spotify:playlist:$name".takeIf { name[0] == 'p' }, play)
                // Those added to a PC's list only Soloist has: they are seen again once this one plays.
                loose += hand - rig.shown().toSet()
            }
            if (dice.nextBoolean()) rig.settle()
            follows()
            note(if (theirs) "a PC plays a list" else if (play) "a list is touched" else "a list is there, paused")
        }

        private fun something() {
            val coming = rig.now + 1 until rig.player.mediaItemCount
            when (dice.nextInt(if (undo) 26 else 22)) {
                0, 1, 2, 3, 4 -> if (!(rig.down && rig.player.showsSoloistQueue)) {
                    val songs = List(if (dice.nextInt(4) == 0) 1 + dice.nextInt(12) else 1) { "n${names++}" }
                    // A PC's list is only there: a change goes if Soloist takes it, and whoever makes it is told.
                    val told = rig.player.showsSoloistQueue
                    if (undo && dice.nextBoolean()) {
                        val taken = rig.enqueue(songs)
                        if (taken != songs.size) never("the app was told that $taken of $songs were taken")
                    } else rig.add(*songs.toTypedArray())
                    if (told || dice.nextBoolean()) rig.settle()
                    if (nasty && told) time(3_000)
                    if (!told) hand += songs
                    else {
                        // There it is Soloist that says where they go: after the first ones queued.
                        val queue = rig.device.future.map { it.substringAfterLast(':') }.filter { it in hand || it in songs }.distinct()
                        hand.clear()
                        hand += queue
                    }
                    note("added $songs")
                }
                // Soloist's own queue can be there for a moment under a list of the app's: a song just taken out that began
                // all the same.
                5, 6 -> if (!rig.down && (pc || !rig.player.showsSoloistQueue) && !coming.isEmpty()) {
                    val row = coming.first + dice.nextInt(coming.count())
                    val song = rig.shown()[row]
                    val told = rig.player.showsSoloistQueue
                    rows += rig.row(row)
                    rig.player.removeMediaItem(row)
                    if (byHand(song)) { hand -= song; if (song !in adopted) out[song] = rig.clock }
                    if (told || dice.nextBoolean()) rig.settle()
                    if (nasty && told) time(3_000)
                    note("$song taken out")
                }
                7, 8 -> if (!rig.down && (pc || !rig.player.showsSoloistQueue) && coming.count() > 1) {
                    val from = coming.first + dice.nextInt(coming.count())
                    val to = coming.first + dice.nextInt(coming.count())
                    val song = rig.shown()[from]
                    val told = rig.player.showsSoloistQueue
                    val order = afterMove(from, to)
                    rig.player.moveMediaItem(from, to)
                    if (told) rig.settle()
                    if (nasty && told) time(3_000)
                    hand.clear()
                    // With the channel down one may have begun there, and be shown as still to come.
                    hand += order().filter { it !in rig.heard || it in loose }
                    if (dice.nextBoolean()) rig.settle()
                    note("$song moved from $from to $to")
                }
                9, 10 -> if (rig.player.hasNextMediaItem()) {
                    if (rig.current() == askedFrom) passed += rig.coming().take(2)
                    askedFrom = rig.current()
                    rig.player.seekToNextMediaItem()
                    follows()
                    if (dice.nextBoolean()) rig.settle()
                    note("Next")
                }
                11, 12 -> { rig.songEnds(); note("the song has ended") }
                13 -> { rig.player.shuffleModeEnabled = !rig.player.shuffleModeEnabled; rig.settle(); note("Shuffle ${rig.player.shuffleModeEnabled}") }
                14, 15 -> { if (rig.down) rig.up() else rig.drop(); note(if (rig.down) "the channel falls" else "the channel is back") }
                16 -> { if (rig.player.playWhenReady) rig.player.pause() else rig.player.play(); rig.settle(); note(if (rig.player.playWhenReady) "Play" else "Pause") }
                17 -> if (!rig.down && dice.nextInt(3) == 0) {
                    // The songs added to a PC's list were only there, if another was chosen here that is not playing yet.
                    hand.retainAll(rig.shown().toSet())
                    pc = false
                    if (!rig.startsOver()) over = true
                    note("Soloist starts over")
                }
                18 -> if (dice.nextInt(3) == 0) chooses()
                22, 23, 24, 25 -> if (rows.isNotEmpty()) {
                    val row = rows.removeAt(rows.lastIndex)
                    val song = id(row.item)
                    val answer = rig.putBack(row)
                    if (dice.nextBoolean()) rig.settle()
                    if (nasty && rig.player.showsSoloistQueue) time(3_000)
                    if (answer == QueuePutBack.IN_PLACE || answer == QueuePutBack.ELSEWHERE) {
                        val at = rig.shown().lastIndexOf(song)
                        out -= song
                        if (at < 0) never("$song is said to be back, and is not there")
                        // Of a PC's list a row that is back in its place is one that had never left.
                        else if (at > rig.now && rig.queued(at) && song !in hand &&
                            !(rig.player.showsSoloistQueue && answer == QueuePutBack.IN_PLACE)
                        ) {
                            adopted += song
                            loose += song
                            hand += song
                        }
                    }
                    note("$song put back, $answer")
                }
                else -> time(listOf(200L, 1_000L, 3_000L, 7_000L)[dice.nextInt(4)])
            }
            follows()
            if (dice.nextInt(3) != 0) time(listOf(100L, 400L, 2_000L)[dice.nextInt(3)])
            if (rig.handedBack) over = true
        }

        /**
         * The songs queued by hand after that move, among those on the screen. Between them it goes where it is put. From
         * there into the list's own songs, or from these to there, it changes what it is in a list of the app's, and
         * is refused in a playlist Soloist plays as such: which of the two, is asked once it is done.
         */
        private fun afterMove(from: Int, to: Int): () -> List<String> {
            val first = rig.now + 1
            val rows = rig.shown().drop(first)
            val moved = rows.toMutableList().apply { add(to - first, removeAt(from - first)) }
            if (rig.player.showsSoloistQueue) return { moved.filter(::byHand).distinct() }
            val queued = rows.indices.takeWhile { byHand(rows[it]) && rig.queued(first + it) }.size
            val before = rows.take(queued)
            val song = rows[from - first]
            return when {
                from - first < queued && to - first < queued -> { { moved.take(queued) } }
                from - first >= queued && to - first >= queued -> { { before } }
                else -> { {
                    if (rig.shown().drop(first) == rows) before
                    else if (from - first < queued) before - song
                    else {
                        adopted += song
                        moved.take(queued + 1)
                    }
                } }
            }
        }

        /** The queue on the screen, once it had the time to be put right. */
        private fun looks() {
            follows()
            // The list's own songs may be there again: a shuffle brings back into a playlist those taken out of it. And
            // one put back as it was playing already is to come again.
            rig.shown().filterIndexed { i, song -> song[0] == 'n' && (i > rig.now || song !in loose) }.groupBy { it }.values.firstOrNull { it.size > 1 }?.let { never("${it.first()} is on the screen ${it.size} times") }
            rig.coming().firstOrNull(out::containsKey)?.let { never("$it was taken out, and is on the screen") }
            val there = rig.coming().filter { it in hand }.distinct()
            hand.removeAll { it in passed && it !in there }
            if (there - loose != hand - loose || there.toSet() != hand.toSet()) never("the songs added are $there on the screen, and should be $hand")
        }

        private fun peace() {
            if (rig.down) rig.up()
            time(25_000)
            if (!rig.handedBack && !(rig.device.sounding && rig.player.playWhenReady)) { rig.player.play(); time(25_000) }
            note("peace")
            if (rig.handedBack) over = true else looks()
            if (over || wrong != null) return
            if (!rig.device.sounding && (rig.coming() + rig.device.future).isNotEmpty()) return never("Play, and nothing plays")
            repeat(70) {
                if (rig.current() != rig.ear()) return never("${rig.current()} is on the screen, ${rig.ear()} in the ears")
                val next = rig.coming().firstOrNull()
                if (next == null && rig.device.future.isEmpty()) return
                val same = next == rig.ear()
                val before = rig.heard.size
                rig.songEnds()
                follows()
                val now = rig.heard.drop(before)
                if (now != listOfNotNull(next.takeUnless { same })) { note("after a song"); return never("$next was to come, and $now came") }
                if (rig.handedBack) { over = true; return }
            }
            never("it never ends")
        }

        fun run(): String? {
            try {
                chooses()
                repeat(3) {
                    repeat(4 + dice.nextInt(10)) { if (wrong == null && !over) something() }
                    if (wrong == null && !over) peace()
                    if (wrong == null && !over) chooses()
                }
            } finally {
                rig.close()
            }
            System.getenv("STORIA")?.let { File(it).writeText(story.toString()) }
            return wrong?.let { "the queue on Soloist, sequence $seed: $it$story" }
        }
    }

    /** What was wrong. In [left], why the music went to librespot, if it did. */
    private fun sequence(seed: Long, undo: Boolean = true, nasty: Boolean = false, left: MutableMap<Long, String> = mutableMapOf()) =
        Sequence(seed, undo, nasty).let { sequence ->
            assertNull(sequence.run())
            sequence.left?.let { left[seed] = it }
        }

    /** One that ends on librespot says nothing of what would have come after: they are few, or the group is no proof. */
    private fun sequences(seeds: Iterable<Long>, undo: Boolean = true, nasty: Boolean = false, left: Int) {
        val gone = mutableMapOf<Long, String>()
        seeds.forEach { sequence(it, undo, nasty, gone) }
        println("Sequences ${seeds.count()}, of which ended on librespot ${gone.size}: $gone")
        assertTrue("${gone.size} of ${seeds.count()} ended on librespot, at most $left should: $gone", gone.size <= left)
    }

    /** Some two minutes in all. The second and the third are those that failed before the corrections of 23/12, which
     * were written before «Undo» was there; the last has a Soloist that is late, says things twice, and gives names it
     * had given already, or changes those it is sent. */
    @Test fun queueSequences() = sequences(1L..40L, left = 8)
    @Test fun queueSequencesThatFailed() = sequences(listOf(
        72L, 77L, 94L, 100L, 107L, 119L, 122L, 123L, 126L, 152L, 165L, 167L, 178L, 180L, 183L, 211L, 231L, 241L,
        247L, 248L, 250L, 307L,
    ), undo = false, left = 5)
    @Test fun otherQueueSequencesThatFailed() = sequences(listOf(
        311L, 324L, 356L, 367L, 382L, 393L, 413L, 428L, 429L, 432L, 456L, 460L, 468L, 490L, 493L, 513L, 528L, 538L,
        553L, 555L, 564L,
    ), undo = false, left = 5)
    @Test fun queueSequencesOnAWorseSoloist() = sequences((1L..20L) + listOf(210333L, 210741L, 211137L, 211471L, 214385L, 216867L, 216891L), nasty = true, left = 5)

    /** Any other, by its number: `-Dsequence`, and `-Dnasty`. */
    @Test fun anotherQueueSequence() {
        val left = mutableMapOf<Long, String>()
        sequence(java.lang.Long.getLong("sequence", 1L), nasty = System.getProperty("nasty") != null, left = left)
        left.forEach { (seed, why) -> println("LEFT $seed $why") }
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
        override val fullLog get() = true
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
    }
}
