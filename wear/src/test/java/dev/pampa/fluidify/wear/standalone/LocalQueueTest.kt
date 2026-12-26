@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.pampa.fluidify.wear.standalone

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.playback.CoreHost
import dev.lelonio.square.playback.LibrespotPlayer
import dev.lelonio.square.playback.PlayQueue
import dev.pampa.fluidify.wear.link.ArtStore
import dev.pampa.fluidify.wear.playback.ActivePlayback
import dev.pampa.fluidify.wear.protocol.AckErrors
import dev.pampa.fluidify.wear.protocol.LibraryItem
import dev.pampa.fluidify.wear.protocol.LibraryKind
import dev.pampa.fluidify.wear.ui.browse.copyAt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * The queue of the watch playing by itself, through a real Media3 session, controller, player and
 * queue. Only the native engine and the catalogue are stand-ins.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = LocalQueueTest.Host::class)
class LocalQueueTest {
    class Host : Application(), CoreHost { override val qualityIsAutomatic = false }

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val main = shadowOf(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * What [WatchPlaybackService] is behind its session: the real player and the real queue, new and
     * empty at every start. Only the engine under them is a stand-in, which plays what it is given.
     */
    private class ServicePlayer(context: Context, private val memory: WatchQueueMemory) {
        val queue = PlayQueue()
        val loads = mutableListOf<List<String>>()

        /** The engine starts some time after the service, and until then it takes nothing. */
        private var up = false
        lateinit var player: LibrespotPlayer
        private var gone = false

        init {
            player = LibrespotPlayer(context, Looper.getMainLooper(), queue,
                fadeOutThen = { it() }, fadeIn = {},
                loadQueueCommand = { uris, index, play, position, _, _, _ ->
                    check(up) { "engine not started" }
                    loads += uris
                    player.onEvent(if (play) "playing" else "paused", uris[index], position.toLong())
                },
                refreshRemoteState = {},
                playCommand = { player.onEvent("playing", current(), player.currentPosition) },
                pauseCommand = { player.onEvent("paused", current(), player.currentPosition) },
                elsewhereCommand = { false }, elsewhereDevice = { null }, soloistDevice = { null })
            player.shutdownEngineOnRelease = false
            memory.serviceUp(player, queue)
        }

        private fun current() = queue.items[queue.currentIndex].uri

        val playing get() = player.isPlaying
        val index get() = queue.currentIndex
        val position get() = player.currentPosition
        val shuffle get() = player.shuffleModeEnabled
        val now get() = current().substringAfterLast(':')
        fun names() = queue.items.map { it.uri.substringAfterLast(':') }

        /** The engine says the song a skip chose is the one it plays. */
        fun engineMoved() = player.onEvent("playing", current(), 0)

        /** It began to load the song on screen, and nothing has come of it. */
        fun engineLoads() = player.onEvent("loading", current(), 0)

        /** The engine is up, some time after the service. */
        fun engineCame() {
            up = true
            player.handOverToEngine()
        }

        fun destroy() {
            if (gone) return
            gone = true
            memory.serviceDown(queue)
            player.release()
        }
    }

    private val memory = WatchQueueMemory()
    private val players = mutableListOf<ServicePlayer>()
    private val sessions = mutableListOf<MediaSession>()
    private val player get() = players.last()

    private var engineUp = true
    private val list = ('a'..'l').map { it.toString() }
    private val asked = mutableListOf<String>()

    /** A playlist with the same song in it twice, as it is kept here. */
    private val twice = listOf("a", "b", "a", "c")

    /** How long Spotify takes to answer. */
    private var reading = CompletableDeferred(Unit)
    private fun track(name: String) = CatalogTrack("spotify:track:$name", name, "Artist", durationMs = 200_000)

    /** A change to the account waits here for its turn on the engine, and what came of each. */
    private var turn = CompletableDeferred(Unit)
    private val changes = java.util.concurrent.CopyOnWriteArrayList<Throwable?>()

    /** Each time the phone is asked for a heart: it answers when the test says. */
    private val hearts = mutableListOf<CompletableDeferred<Boolean?>>()
    private val heart get() = local.nowPlaying.value.snapshot?.liked

    private val local = LocalControls(context, scope, ArtStore(context),
        offlineTracks = { uri ->
            when (uri) {
                "spotify:playlist:p" -> list.map(::track)
                "spotify:playlist:twice" -> twice.map(::track)
                "spotify:track:kept" -> listOf(track("kept"))
                else -> emptyList()
            }
        },
        fullyKept = { it.startsWith("spotify:playlist:") },
        givenUp = { it == "spotify:track:notToBeHad" },
        bind = { app ->
            players += ServicePlayer(app, memory)
            sessions += MediaSession.Builder(app, player.player).setId("service-${players.size}").build()
            MediaController.Builder(app, sessions.last().token).buildAsync()
        },
        engineConnected = { engineUp },
        catalogue = { uris ->
            asked += uris
            reading.await()
            check(engineUp) { "no session" }
            uris.map { track(it.substringAfterLast(':')) }
        },
        memory = memory,
        likedLookup = { CompletableDeferred<Boolean?>().also { hearts += it }.await() },
        held = { change ->
            turn.await()
            changes += runCatching { change() }.exceptionOrNull()
        })
    private val errors = mutableListOf<String>()

    init { scope.launch { local.errors.collect { errors += it } } }

    @After fun tearDown() {
        local.disconnect()
        scope.cancel()
        sessions.forEach { it.release() }
        players.forEach { it.destroy() }
    }

    /**
     * Lets the main thread and the disk's threads finish what was asked, with the clock moving as it
     * does on a watch: a controller tells an old position from a new one by the time it came.
     */
    private fun settle(until: () -> Boolean = { true }) {
        repeat(200) {
            main.idleFor(Duration.ofMillis(5))
            if (it > 5 && until()) return
            Thread.sleep(10)
        }
        assertTrue("never settled", until())
    }

    private fun add(uri: String): Boolean {
        val answer = scope.async { local.addToQueue(uri) }
        settle { answer.isCompleted }
        return answer.getCompleted()
    }

    private fun playTheList(at: String) {
        local.playContext("spotify:playlist:p", "spotify:track:$at", label = "Lista")
        settle { players.isNotEmpty() && player.queue.items.isNotEmpty() }
        player.engineCame()
        settle { player.playing }
    }

    /** Two minutes of pause: the watch lets its player go. */
    private fun rest() {
        local.setPlaying(false)
        settle { !player.playing }
        main.idleFor(Duration.ofMinutes(3))
        settle { !local.isConnected }
        // Nothing holds the service any more, and it goes.
        sessions.last().release()
        player.destroy()
    }

    private fun playAgain() {
        val before = players.size
        local.setPlaying(true)
        settle { players.size > before }
        player.engineCame()
        settle { player.playing }
    }

    @Test fun aSongGoesRightAfterTheOnePlaying() {
        playTheList(at = "b")
        assertTrue(add("spotify:track:x"))
        assertEquals(listOf("a", "b", "x") + list.drop(2), player.names())
        assertTrue(errors.isEmpty())
    }

    @Test fun aSongAddedByHandIsStillThereAfterARest() {
        playTheList(at = "a")
        assertTrue(add("spotify:track:x"))
        local.seekTo(61_000)
        settle { player.position in 61_000L..62_000L }
        rest()
        playAgain()
        assertEquals(listOf("a", "x") + list.drop(1), player.names())
        assertEquals("a", player.now)
        assertEquals(62_000.0, player.position.toDouble(), 1_000.0)
    }

    @Test fun pausedOnASongAddedByHandItGoesOnFromThere() {
        playTheList(at = "a")
        assertTrue(add("spotify:track:x"))
        local.next()
        settle { player.index == 1 }
        player.engineMoved()
        settle { player.playing }
        local.seekTo(42_000)
        settle { player.position in 42_000L..43_000L }
        rest()
        playAgain()
        assertEquals("x", player.now)
        assertEquals(43_000.0, player.position.toDouble(), 1_000.0)
        assertEquals(listOf("a", "x") + list.drop(1), player.names())
        assertEquals("spotify:track:x", local.nowPlaying.value.snapshot?.track?.uri)
    }

    @Test fun theQueueIsStillThereToLookAtDuringARest() {
        playTheList(at = "b")
        assertTrue(add("spotify:track:x"))
        settle { local.queue().total == 13 }
        val before = local.queue()
        assertEquals(listOf("a", "b", "x", "c"), before.items.take(4).map { it.title })
        rest()
        assertEquals(before, local.queue())
        assertEquals("looking wakes nothing", 1, players.size)
        // And a row pressed there is the song that plays.
        local.playQueueIndex(2, "spotify:track:x")
        local.setPlaying(true)
        settle { players.size == 2 }
        player.engineCame()
        settle { player.playing }
        assertEquals("x", player.now)
        local.stop()
        assertEquals(0, local.queue().total)
    }

    /** Shuffle on, a song put up next, a rest: the same order goes on, and the playlist's own is still known. */
    @Test fun aShuffledQueueComesBackInTheOrderItWasPlayingIn() {
        playTheList(at = "c")
        local.setShuffle(true)
        settle { player.queue.isShuffled }
        local.next()
        settle { player.index == 1 }
        player.engineMoved()
        settle { player.playing }
        assertTrue(add("spotify:track:x"))
        settle { player.names()[2] == "x" }
        val order = player.names()
        rest()
        playAgain()
        assertEquals("the order it was playing in", order, player.names())
        assertEquals(1, player.index)
        assertTrue(local.nowPlaying.value.snapshot!!.shuffle)
        // The engine is handed that same order.
        assertEquals(order, player.loads.last().map { it.substringAfterLast(':') })
        val playing = player.now
        local.setShuffle(false)
        settle { !player.queue.isShuffled }
        assertEquals("the playlist's own order", list, player.names().filter { it != "x" })
        assertEquals(playing, player.now)
    }

    /** A song queued by hand belongs to the queue it was put in, a rest in between or not. */
    @Test fun aSongAddedBeforeARestDoesNotFollowIntoTheNextList() {
        playTheList(at = "a")
        assertTrue(add("spotify:track:x"))
        rest()
        playAgain()
        // Still next here, and one more goes after it.
        assertTrue(add("spotify:track:y"))
        assertEquals(listOf("a", "x", "y") + list.drop(1), player.names())
        local.playContext("spotify:playlist:p", "spotify:track:c", label = "Lista")
        settle { player.now == "c" }
        assertEquals(list, player.names())
    }

    /** Woken with no network and never played: the song that did not load keeps its place through the next rest. */
    @Test fun aSongThatNeverLoadedKeepsItsPlaceThroughASecondRest() {
        playTheList(at = "a")
        local.seekTo(62_000)
        settle { player.position in 62_000L..63_000L }
        rest()
        local.setShuffle(true)
        settle { players.size == 2 && player.shuffle }
        player.engineLoads()
        settle()
        main.idleFor(Duration.ofMinutes(3))
        settle { !local.isConnected }
        sessions.last().release(); player.destroy()
        playAgain()
        assertEquals("a", player.now)
        assertEquals(63_000.0, player.position.toDouble(), 1_000.0)
    }

    /** Two rests in a row, the second without a Play in between. */
    @Test fun aShuffledQueueSurvivesASecondRest() {
        playTheList(at = "a")
        local.setShuffle(true)
        settle { player.queue.isShuffled }
        val order = player.names()
        rest()
        local.setRepeat(dev.pampa.fluidify.wear.protocol.RepeatMode.ALL)
        settle { players.size == 2 && player.player.repeatMode == Player.REPEAT_MODE_ALL }
        assertEquals(order, player.names())
        main.idleFor(Duration.ofMinutes(3))
        settle { !local.isConnected }
        sessions.last().release(); player.destroy()
        playAgain()
        assertEquals(order, player.names())
        assertEquals(Player.REPEAT_MODE_ALL, player.player.repeatMode)
        local.setShuffle(false)
        settle { !player.queue.isShuffled }
        assertEquals(list, player.names())
    }

    /** Music that came from the phone is already in the phone's order: shuffle on, nothing reordered here. */
    @Test fun shuffleOnAListAlreadyShuffledElsewhereKeepsItsOrder() {
        val first = ServicePlayer(context, memory)
        first.queue.replace(list.map { PlayQueue.Track("spotify:track:$it", it, "Artist", durationMs = 200_000, artworkUri = null) }, 4)
        assertTrue(memory.save(1_000, Player.REPEAT_MODE_OFF, shuffle = true))
        first.destroy()
        val next = ServicePlayer(context, memory)
        assertEquals(list, next.names())
        assertEquals("e", next.now)
        assertTrue(next.shuffle)
        next.destroy()
    }

    /** Play pressed on a rested watch, before there is an engine: the queue goes over playing, once it is up. */
    @Test fun playPressedBeforeTheEngineIsUpPlaysWhenItComes() {
        playTheList(at = "b")
        rest()
        local.setPlaying(true)
        settle { players.size == 2 }
        settle()
        assertTrue("nothing is given to an engine that is not there", player.loads.isEmpty())
        assertFalse(player.playing)
        player.engineCame()
        settle { player.playing }
        assertEquals("b", player.now)
        assertEquals(1, player.loads.size)
    }

    /** A list kept on the watch reaches the player before there is an engine: refused then, it goes over later. */
    @Test fun aListPickedBeforeTheEngineIsUpPlaysWhenItComes() {
        playTheList(at = "b")
        rest()
        local.playContext("spotify:playlist:p", "spotify:track:d", label = "Lista")
        settle { players.size == 2 && player.queue.items.isNotEmpty() }
        settle()
        assertTrue(player.loads.isEmpty())
        assertFalse(player.playing)
        player.engineCame()
        settle { player.playing }
        assertEquals("d", player.now)
        assertEquals(1, player.loads.size)
    }

    @Test fun addingToARestedPlayerWakesItAndKeepsItsPlace() {
        playTheList(at = "b")
        rest()
        // The engine went with the player, and comes back with it.
        engineUp = false
        val answer = scope.async { local.addToQueue("spotify:track:x") }
        settle { players.size == 2 }
        assertFalse(answer.isCompleted)
        assertTrue("nothing asked of an engine that is not there", asked.isEmpty())
        engineUp = true
        main.idleFor(Duration.ofSeconds(5))
        settle { answer.isCompleted }
        assertTrue(answer.getCompleted())
        assertEquals(listOf("a", "b", "x") + list.drop(2), player.names())
        assertEquals(1, player.index)
        assertTrue(errors.isEmpty())
    }

    @Test fun wokenOnlyForTheQueueItGoesBackToSleep() {
        playTheList(at = "a")
        rest()
        assertTrue(add("spotify:track:kept"))
        assertTrue(local.isConnected)
        main.idleFor(Duration.ofMinutes(3))
        settle()
        assertFalse("the player stays bound", local.isConnected)
        // And what it was woken for is not lost with it.
        playAgain()
        assertEquals(listOf("a", "kept") + list.drop(1), player.names())
    }

    private fun network(there: Boolean) {
        val manager = shadowOf(context.getSystemService(android.net.ConnectivityManager::class.java))
        manager.setDefaultNetworkActive(there)
    }

    /** The phone's list on screen has a song that has not come to the watch yet: with no network, the first one played. */
    @Test fun aSongThatIsNotOnTheWatchDoesNotStartAnotherInItsPlace() =
        withNoNetworkItIsSaid(ActivePlayback.NOT_ON_WATCH, of = "stillToCome")

    /** The watch has stopped trying to download it: «not yet» would be a promise. */
    @Test fun aSongTheWatchHasGivenUpIsNotSaidToBeOnItsWay() =
        withNoNetworkItIsSaid(AckErrors.NOT_FOUND, of = "notToBeHad")

    /** The phone's list on screen has a song the kept one has not yet, and another list has brought it here: it is played. */
    @Test fun aSongAnotherListBroughtPlaysWithNoNetwork() {
        playTheList(at = "c")
        network(there = false)
        try {
            local.playContext("spotify:playlist:p", "spotify:track:kept", label = "Lista")
            settle { player.now == "kept" && player.playing }
            assertEquals(listOf("kept"), player.names())
            assertTrue(errors.isEmpty())
        } finally {
            network(there = true)
        }
    }

    /** Nor with nothing at all of the list it was tapped in: that was said not to be readable before the song was looked for. */
    @Test fun aSongAnotherListBroughtPlaysWithNothingOfItsOwnList() {
        playTheList(at = "c")
        network(there = false)
        try {
            local.playContext("spotify:playlist:nothingOfIt", "spotify:track:kept", label = "Lista")
            settle { player.now == "kept" && player.playing }
            assertEquals(listOf("kept"), player.names())
            assertTrue(errors.isEmpty())
            local.playContext("spotify:playlist:nothingOfIt", "spotify:track:stillToCome", label = "Lista")
            settle { errors.isNotEmpty() }
            assertEquals(listOf(AckErrors.CONTEXT), errors)
            assertEquals("kept", player.now)
        } finally {
            network(there = true)
        }
    }

    private fun withNoNetworkItIsSaid(error: String, of: String) {
        playTheList(at = "c")
        network(there = false)
        try {
            local.playContext("spotify:playlist:p", "spotify:track:$of", label = "Lista")
            settle { errors.isNotEmpty() }
            settle()
            assertEquals(listOf(error), errors)
            assertEquals("c", player.now)
            assertEquals(list, player.names())
            assertTrue(player.playing)
        } finally {
            network(there = true)
        }
    }

    /** With a network the song can still be had, whatever the kept list says: it is the one that plays. */
    @Test fun aSongTheKeptListIsWithoutPlaysByItselfWhereItCanBeHad() {
        playTheList(at = "c")
        local.playContext("spotify:playlist:p", "spotify:track:stillToCome", label = "Lista")
        settle { player.now == "stillToCome" }
        assertEquals(listOf("stillToCome"), player.names())
        assertTrue(errors.isEmpty())
    }

    /** Taps [row] of the list with a song in it twice, as [onScreen] has it. */
    private fun pickFromTheListWithTwo(onScreen: List<String>, row: Int) {
        val rows = onScreen.map { LibraryItem("spotify:track:$it", it, "Artist", LibraryKind.TRACK) }
        local.playContext("spotify:playlist:twice", rows[row].uri, label = "Doppia", startCopy = rows.copyAt(row))
        settle { player.names() == twice }
    }

    /** The second copy tapped played the first, and what came after was the song after that one. */
    @Test fun ofTwoCopiesOfASongTheOneTappedPlays() {
        playTheList(at = "l")
        pickFromTheListWithTwo(twice, row = 2)
        settle { player.index == 2 && local.nowPlaying.value.queueIndex == 2 }
        pickFromTheListWithTwo(twice, row = 0)
        settle { player.index == 0 && local.nowPlaying.value.queueIndex == 0 }
    }

    /** The first two songs on screen have not come to the watch: the row of the first copy is that of the second here. */
    @Test fun alsoWhereTheWatchHasFewerRowsThanTheScreen() {
        val onScreen = listOf("x", "y") + twice
        playTheList(at = "l")
        pickFromTheListWithTwo(onScreen, row = 4)
        settle { player.index == 2 }
        pickFromTheListWithTwo(onScreen, row = 2)
        settle { player.index == 0 }
    }

    /** The first of two songs picked is still being looked for when the second plays: found, it does not stop it. */
    @Test fun ofTwoSongsPickedInARowTheLastOnePlays() {
        playTheList(at = "a")
        reading = CompletableDeferred()
        local.playContext("spotify:playlist:p", "spotify:track:slow", label = "Lista")
        settle { "spotify:track:slow" in asked }
        local.playContext("spotify:playlist:p", "spotify:track:c", label = "Lista")
        settle { player.now == "c" }
        reading.complete(Unit)
        settle()
        assertEquals("c", player.now)
        assertEquals(list, player.names())
        assertTrue(player.playing)
    }

    /** Nor is it said that it could not be had: nobody is waiting for it. The queue is a choice like the list. */
    @Test fun aSongGivenUpForAnotherSaysNothingWhenItFails() {
        playTheList(at = "a")
        reading = CompletableDeferred()
        local.playContext("spotify:playlist:p", "spotify:track:slow", label = "Lista")
        settle { "spotify:track:slow" in asked }
        local.playQueueIndex(3, "spotify:track:d")
        settle { player.now == "d" }
        reading.completeExceptionally(IllegalStateException("no answer"))
        settle()
        assertEquals("d", player.now)
        assertTrue(errors.isEmpty())
    }

    /** Paused while the song picked is still being looked for: it does not come to play over the silence. */
    @Test fun aPauseGivesUpWhatWasPickedAndHasNotCome() {
        playTheList(at = "a")
        reading = CompletableDeferred()
        local.playContext("spotify:playlist:p", "spotify:track:slow", label = "Lista")
        settle { "spotify:track:slow" in asked }
        local.setPlaying(false)
        settle { !player.playing }
        reading.complete(Unit)
        settle()
        assertFalse("the music starts by itself", player.playing)
        assertEquals(list, player.names())
        assertTrue(errors.isEmpty())
        // And play goes on with what was paused.
        local.setPlaying(true)
        settle { player.playing }
        assertEquals("a", player.now)
    }

    /** Asked for with the two minutes nearly over, and answered after them: it still plays. */
    @Test fun aListAskedForJustBeforeTheRestIsNotDropped() {
        // The watch as the output, with nothing playing: an empty queue, which has nothing to come back to.
        local.connect()
        settle { players.size == 1 }
        player.engineCame()
        main.idleFor(Duration.ofSeconds(110))
        reading = CompletableDeferred()
        local.playContext("spotify:track:x")
        settle { asked.isNotEmpty() }
        main.idleFor(Duration.ofSeconds(30))
        assertTrue("let go in the middle of a request", local.isConnected)
        reading.complete(Unit)
        settle { player.playing }
        assertEquals(listOf("x"), player.names())
        assertTrue(errors.isEmpty())
    }

    @Test fun aSongAskedForJustBeforeTheRestIsNotDropped() {
        playTheList(at = "a")
        local.setPlaying(false)
        settle { !player.playing }
        main.idleFor(Duration.ofSeconds(110))
        reading = CompletableDeferred()
        val answer = scope.async { local.addToQueue("spotify:track:x") }
        settle { asked.isNotEmpty() }
        main.idleFor(Duration.ofSeconds(30))
        assertTrue(local.isConnected)
        reading.complete(Unit)
        settle { answer.isCompleted }
        assertTrue(answer.getCompleted())
        assertEquals(listOf("a", "x") + list.drop(1), player.names())
        assertTrue(errors.isEmpty())
    }

    /** Play on a song that never comes: waited for a while, then the watch rests, and the song is there to play. */
    @Test fun aSongThatNeverComesIsNotWaitedForAllNight() {
        playTheList(at = "b")
        rest()
        local.setPlaying(true)
        settle { players.size == 2 }
        // No engine, or no network: nothing is ever heard.
        main.idleFor(Duration.ofMinutes(13))
        settle()
        assertTrue("given up too soon", local.isConnected)
        main.idleFor(Duration.ofMinutes(5))
        settle()
        assertFalse("still waiting", local.isConnected)
        val shown = local.nowPlaying.value.snapshot!!
        assertEquals("spotify:track:b", shown.track?.uri)
        assertFalse("the button says it plays", shown.playWhenReady)
        assertEquals(list.size, local.queue().total)
        sessions.last().release(); player.destroy()
        playAgain()
        assertEquals("b", player.now)
    }

    @Test fun wokenOnlyForTheShuffleItGoesBackToSleep() {
        playTheList(at = "a")
        rest()
        local.setShuffle(true)
        settle { players.size == 2 && player.shuffle }
        main.idleFor(Duration.ofMinutes(3))
        settle()
        assertFalse("the player stays bound", local.isConnected)
    }

    @Test fun aPhoneThatTakesTheMusicBackIsNotTakenOverByASongStillWaiting() {
        playTheList(at = "b")
        rest()
        engineUp = false
        val answer = scope.async { local.addToQueue("spotify:track:x") }
        settle { players.size == 2 }
        // What ActivePlayback does when the phone starts playing.
        local.stop()
        engineUp = true
        main.idleFor(Duration.ofSeconds(5))
        settle { answer.isCompleted }
        assertFalse(answer.getCompleted())
        assertFalse("the watch's player came back", local.isConnected)
        assertEquals(2, players.size)
        assertTrue(errors.isEmpty())
    }

    /**
     * There is no engine under this test: a change that is let through fails for want of one, and only one that is
     * stopped before it gets there says that whoever asked has gone.
     */
    private fun stopped(failure: Throwable?) = failure is IllegalStateException

    @Test fun aHeartAndAPlaylistOfWhoeverHasSignedOutDoNotReachTheEngine() {
        playTheList(at = "a")
        turn = CompletableDeferred()
        local.setLiked(true)
        val added = scope.async { local.addToPlaylist("spotify:playlist:mine", "spotify:track:a") }
        settle()
        assertTrue(changes.isEmpty())
        // What ActivePlayback does at a sign-out.
        local.stop()
        turn.complete(Unit)
        settle { changes.size == 2 && added.isCompleted }
        assertTrue("$changes", changes.all(::stopped))
    }

    @Test fun aHeartOfWhoeverIsStillThereReachesTheEngine() {
        playTheList(at = "a")
        local.setLiked(true)
        settle { changes.size == 1 }
        assertFalse("$changes", stopped(changes.single()))
    }

    /** A sign-out, and somebody else plays the same song here. */
    private fun theNextOnePlaysTheSameSong() {
        local.stop()
        settle { !local.isConnected }
        sessions.last().release()
        player.destroy()
        val before = players.size
        local.playContext("spotify:playlist:p", "spotify:track:a", label = "Lista")
        settle { players.size > before && player.queue.items.isNotEmpty() }
        player.engineCame()
        settle { player.playing && hearts.size == 2 }
    }

    @Test fun theHeartOfWhoeverHasGoneIsNotShownToTheNext() {
        playTheList(at = "a")
        settle { hearts.size == 1 }
        hearts[0].complete(true)
        settle { heart == true }
        theNextOnePlaysTheSameSong()
        assertEquals("not known yet", null, heart)
        hearts[1].complete(false)
        settle { heart == false }
    }

    @Test fun aHeartThatComesAfterWhoeverAskedHasGoneIsDropped() {
        playTheList(at = "a")
        settle { hearts.size == 1 }
        theNextOnePlaysTheSameSong()
        hearts[0].complete(true)
        settle()
        assertEquals(null, heart)
        hearts[1].complete(false)
        settle { heart == false }
    }

    @Test fun aListStillBeingReadDoesNotTakeTheMusicBackFromThePhone() {
        playTheList(at = "a")
        engineUp = false
        local.playContext("spotify:track:x")
        settle()
        local.stop()
        engineUp = true
        main.idleFor(Duration.ofSeconds(5))
        settle()
        assertFalse(local.isConnected)
        assertEquals(1, players.size)
    }

    /** A list that is not on the watch, picked after a rest: the engine is what reads it. */
    @Test fun aListPickedAfterARestWaitsForTheEngine() {
        playTheList(at = "a")
        rest()
        engineUp = false
        local.playContext("spotify:track:x")
        settle { players.size == 2 }
        assertTrue(asked.isEmpty())
        player.engineCame()
        engineUp = true
        main.idleFor(Duration.ofSeconds(5))
        settle { player.playing && player.names() == listOf("x") }
        assertTrue(errors.isEmpty())
    }

    @Test fun aSongOnTheWatchNeedsNoEngine() {
        playTheList(at = "a")
        engineUp = false
        assertTrue(add("spotify:track:kept"))
        assertTrue(asked.isEmpty())
        assertEquals(listOf("a", "kept") + list.drop(1), player.names())
    }

    @Test fun anEngineThatDoesNotComeIsSaidAsThatAndNotAsNotFound() {
        playTheList(at = "a")
        engineUp = false
        val answer = scope.async { local.addToQueue("spotify:track:x") }
        settle()
        main.idleFor(Duration.ofSeconds(20))
        settle { answer.isCompleted }
        assertFalse(answer.getCompleted())
        assertEquals(listOf(ActivePlayback.ENGINE_FAILED), errors)
        assertFalse(AckErrors.NOT_FOUND in errors)
        assertEquals(list, player.names())
    }
}
