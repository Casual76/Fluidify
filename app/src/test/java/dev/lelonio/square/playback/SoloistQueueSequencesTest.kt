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
 * reviewer of the coherence.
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

    // What queues made at random have found (23/12), each on its own.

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
