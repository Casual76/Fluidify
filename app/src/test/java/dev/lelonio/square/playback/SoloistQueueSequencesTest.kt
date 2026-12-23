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
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

    private inner class Rig(var device: FixtureSoloist) : AutoCloseable {
        private var process: Process? = null
        private var connections = 0
        private val inbox = ArrayDeque<String>()

        /** The channel does not open: the engine tries again by itself, less and less often. */
        private var cut = false
        private val looper = Looper.getMainLooper()
        private val scope = TestScope()
        private lateinit var hear: (String) -> Unit
        private lateinit var closed: (Throwable?) -> Unit
        private val engine: SoloistEngine
        val player: SoloistPlayer

        /** Every song that has been in front on the device, in the order they were. */
        val heard = mutableListOf<String>()

        init {
            val home = folder.newFolder()
            val build = File(home, "build").apply { writeText("test build") }
            val store = SoloistBuildStore(home)
            store.install(build, SoloistBuildStore.sha256(build), null)
            File(home, "engine.json").writeText("""{"paired":true,"owner":"$OWNER"}""")
            engine = SoloistEngine(
                host = Host(home), keys = MemorySoloistKeyStore(), store = store,
                launcher = { Process().also { process = it } },
                connector = { _, onText, onClosed ->
                    object : SoloistChannel {
                        override fun send(text: String) = (!cut).also { if (it) inbox += device.live(text) }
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
                    true.also { inbox += device.startLive(SoloistMessages.connectPlay(request), fromApp = true) }
                override fun queueForEdit() = device.cluster()
                override fun replaceQueue(device: String, body: String) = this@Rig.device.replace(device, body).also { told(it) }
                override fun edit(op: String, uid: String, before: String?) = device.edit(op, uid, before).also { told(it) }
                private fun told(changed: Boolean) { if (changed) inbox += device.window() }
            }, io = scope, onPlayFailed = { handedBack = true })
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

        fun settle() = repeat(8) {
            scope.runCurrent()
            shadowOf(looper).idle()
            while (inbox.isNotEmpty()) {
                hear(inbox.removeFirst())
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
                // Left without a channel for 15 s the engine starts it over, which is another story: [startsOver].
                downFor = if (cut) downFor + bit else 0
                if (downFor > 6_000) up()
                shadowOf(looper).idleFor(Duration.ofMillis(bit))
                scope.advanceTimeBy(bit)
                scope.runCurrent()
                device.tick(bit).let { if (!cut) inbox += it }
                settle()
            }
        }

        private var downFor = 0L

        /** The song in front on the device comes to its end. */
        fun songEnds() {
            if (device.sounding) device.positionMs = 199_950
            time(5_000)
        }

        val down get() = engine.status.value.reconnecting

        fun drop() {
            cut = true
            inbox.clear()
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
            device = FixtureSoloist(asSent = true, lagMs = device.lagMs)
            inbox.clear()
            process!!.kill()
            waitFor("Soloist did not start over") { connections > was || engine.status.value.gaveUp }
            if (connections == was) return false
            settle()
            inbox += device.snapshot()
            settle()
            return true
        }

        fun pc(songs: List<String>, link: String) {
            inbox += device.pcPlays(songs.map(::uri), link)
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
        fun shown() = (0 until player.mediaItemCount).map { id(player.getMediaItemAt(it)) }
        val now get() = player.currentMediaItemIndex
        fun coming() = shown().drop(now + 1)
        fun current() = player.currentMediaItem?.let(::id)
        /** By hand for the app too: one moved among the list's own songs is one of the list's from then on. */
        fun queued(row: Int) = player.showsSoloistQueue ||
            player.getMediaItemAt(row).mediaMetadata.extras?.getBoolean("dev.lelonio.square.PLAY_NEXT") == true
        fun ear() = device.uri?.substringAfterLast(':')

        /** The rest of what the device has, listened to from the song in front to the end. */
        fun listen(atMost: Int = 60): List<String> {
            val from = heard.size - 1
            repeat(atMost) { if (device.future.isNotEmpty()) songEnds() }
            return heard.drop(from.coerceAtLeast(0))
        }

        override fun close() {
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
     */
    private inner class Sequence(private val seed: Long) {
        private val dice = java.util.Random(seed)
        private val story = StringBuilder()
        private var wrong: String? = null
        private val rig = Rig(FixtureSoloist(asSent = dice.nextInt(3) != 0, lagMs = listOf(0L, 0L, 300L, 1_500L)[dice.nextInt(4)]))
        private var names = 0

        /** The songs added that are still to be heard, in their order, and the ones taken out. */
        private val hand = mutableListOf<String>()
        private val out = mutableSetOf<String>()
        private var read = 0

        /** Next pressed again before anything has changed goes one further, and the one between is not heard. */
        private var asked: String? = null
        private val passed = mutableSetOf<String>()

        /** Librespot has the list, or Soloist does not start any more. */
        private var over = false

        private fun byHand(id: String) = id.startsWith("n")
        private fun list() = rig.shown().mapIndexed { i, song -> if (i == rig.now) "[$song]" else song }.toString()
        private fun note(what: String) {
            story.append("\n  $what -> ${list()}${if (rig.down) " CHANNEL DOWN" else ""}, on Soloist ${rig.ear()} + " +
                "${rig.device.future.map { it.substringAfterLast(':') }}")
        }
        private fun never(what: String) { if (wrong == null) { wrong = what; story.append("\n  !!! $what") } }

        /** What has been in front, on the device or on the screen, is not to come any more. */
        private fun follows() {
            while (read < rig.heard.size) hand.remove(rig.heard[read++])
            rig.current()?.let(hand::remove)
        }

        private fun time(ms: Long) = repeat((ms / 100).toInt()) { rig.time(100); follows() }

        private fun chooses() {
            val name = "${"lpq"[listOf(0, 1, 1, 2)[dice.nextInt(4)]]}${names++}"
            val songs = (0..7).map { "$name-$it" }
            val theirs = name[0] == 'q' && !rig.down
            val play = theirs || rig.down || dice.nextInt(3) != 0
            if (!play) { rig.player.pause(); time(500) }
            // A PC's list plays over ours: of the songs queued by hand Soloist has those it was given.
            if (theirs) {
                rig.pc(songs, "spotify:playlist:$name")
                val there = rig.device.future.map { it.substringAfterLast(':') }.filter(hand::contains)
                hand.clear()
                hand += there
            } else rig.touch(songs, "spotify:playlist:$name".takeIf { name[0] == 'p' }, play)
            if (dice.nextBoolean()) rig.settle()
            follows()
            note(if (theirs) "a PC plays a list" else if (play) "a list is touched" else "a list is there, paused")
        }

        private fun something() {
            val coming = rig.now + 1 until rig.player.mediaItemCount
            when (dice.nextInt(22)) {
                0, 1, 2, 3, 4 -> if (!(rig.down && rig.player.showsSoloistQueue)) {
                    val songs = List(if (dice.nextInt(4) == 0) 1 + dice.nextInt(12) else 1) { "n${names++}" }
                    // A PC's list is only there: a change goes if Soloist takes it, and whoever makes it is told.
                    val told = rig.player.showsSoloistQueue
                    rig.add(*songs.toTypedArray())
                    if (told || dice.nextBoolean()) rig.settle()
                    hand += if (told) songs.filter { uri(it) in rig.device.future } else songs
                    note("added $songs")
                }
                5, 6 -> if (!rig.down && !coming.isEmpty()) {
                    val row = coming.first + dice.nextInt(coming.count())
                    val song = rig.shown()[row]
                    val told = rig.player.showsSoloistQueue
                    rig.player.removeMediaItem(row)
                    if (byHand(song)) { hand -= song; out += song }
                    if (told || dice.nextBoolean()) rig.settle()
                    note("$song taken out")
                }
                7, 8 -> if (!rig.down && coming.count() > 1) {
                    val from = coming.first + dice.nextInt(coming.count())
                    val to = coming.first + dice.nextInt(coming.count())
                    val song = rig.shown()[from]
                    val told = rig.player.showsSoloistQueue
                    rig.player.moveMediaItem(from, to)
                    if (told) rig.settle()
                    val now = rig.shown()
                    hand.clear()
                    hand += (rig.now + 1 until now.size).takeWhile { byHand(now[it]) && rig.queued(it) }.map(now::get)
                    if (dice.nextBoolean()) rig.settle()
                    note("$song moved from $from to $to")
                }
                9, 10 -> if (rig.player.hasNextMediaItem()) {
                    val next = rig.coming().first()
                    if (next == asked) passed += next
                    asked = next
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
                    // A PC's list was only there. Play finds nothing, and after a silence librespot takes it from here.
                    if (rig.player.showsSoloistQueue) over = true
                    // And so were the songs added to it, before a list was chosen here that is not playing yet.
                    hand.retainAll(rig.shown().toSet())
                    if (!rig.startsOver()) over = true
                    note("Soloist starts over")
                }
                18 -> if (dice.nextInt(3) == 0) chooses()
                else -> time(listOf(200L, 1_000L, 3_000L, 7_000L)[dice.nextInt(4)])
            }
            follows()
            if (dice.nextInt(3) != 0) time(listOf(100L, 400L, 2_000L)[dice.nextInt(3)])
            if (rig.handedBack) over = true
        }

        /** The queue on the screen, once it had the time to be put right. */
        private fun looks() {
            follows()
            rig.shown().filter(::byHand).groupBy { it }.values.firstOrNull { it.size > 1 }?.let { never("${it.first()} is on the screen ${it.size} times") }
            rig.coming().firstOrNull(out::contains)?.let { never("$it was taken out, and is on the screen") }
            val there = rig.coming().filter { it in hand }
            hand.removeAll { it in passed && it !in there }
            if (there != hand) never("the songs added are $there on the screen, and should be $hand")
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
                val before = rig.heard.size
                rig.songEnds()
                follows()
                val now = rig.heard.drop(before)
                if (now != listOfNotNull(next)) { note("after a song"); return never("$next was to come, and $now came") }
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

    private fun sequence(seed: Long) = assertNull(Sequence(seed).run())

    /** About a minute in all. The second and the third are those that failed before the corrections of 23/12. */
    @Test fun queueSequences() = (1L..40L).forEach(::sequence)
    @Test fun queueSequencesThatFailed() = listOf(
        72L, 77L, 94L, 100L, 107L, 119L, 122L, 123L, 126L, 152L, 165L, 167L, 178L, 180L, 183L, 211L, 231L, 241L,
        247L, 248L, 250L, 307L,
    ).forEach(::sequence)
    @Test fun otherQueueSequencesThatFailed() = listOf(
        311L, 324L, 356L, 367L, 382L, 393L, 413L, 428L, 429L, 432L, 456L, 460L, 468L, 490L, 493L, 513L, 528L, 538L,
        553L, 555L, 564L,
    ).forEach(::sequence)

    /** Any other, by its number: `-Dsequence`. */
    @Test fun anotherQueueSequence() = sequence(java.lang.Long.getLong("sequence", 1L))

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
    }
}
