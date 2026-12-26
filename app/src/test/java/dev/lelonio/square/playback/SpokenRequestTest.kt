// SPDX-License-Identifier: GPL-3.0-or-later
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.content.Context
import android.os.Looper
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaController
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.SessionError
import androidx.test.core.app.ApplicationProvider
import com.google.common.util.concurrent.ListenableFuture
import dev.lelonio.square.R
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.PlaybackStore
import dev.lelonio.square.data.RemoteConnect
import dev.lelonio.square.data.RemoteQueue
import dev.lelonio.square.data.SavedPlayback
import dev.lelonio.square.data.SpotifyNetworkPolicy
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/**
 * Music asked for by name, down the road it takes: a [MediaController] that sends the words, Media3's own session, and
 * the player behind the same front the service puts before it. Nothing here calls the callbacks by hand.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = PlaybackCoherenceTest.Host::class)
class SpokenRequestTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val fixture = AccountLocalDataFixture().also { runBlocking { it.connect() } }
    /** Spotify takes its time to answer, for as long as the test wants. */
    private var found = CompletableDeferred(Unit)
    private var songs: () -> List<CatalogTrack> = { listOf(track("marea"), track("marea-live")) }
    private val engine by lazy { ExoPlayer.Builder(context).build() }
    private val player by lazy {
        // A synthetic address is not to be opened in a test.
        I05PlaybackIntentPlayer(object : ForwardingPlayer(engine) { override fun prepare() = Unit }, {}, {})
    }
    private val session by lazy {
        MediaLibrarySession.Builder(context, player, MediaBrowseTree(context, scope, object : SessionLikedTracks {
            override suspend fun isLiked(uri: String) = false
            override suspend fun set(uri: String, liked: Boolean) = Unit
        }, fixture.accounts) { _, _ -> found.await(); songs() }).setId(UUID.randomUUID().toString()).build()
    }
    /** What the car was told, in the words it can show. */
    private val told = mutableListOf<String>()
    private val car by lazy { controller() }
    /** Somebody else with the same buttons: the shade, the headphones, the widget. */
    private val shade by lazy { controller() }

    private fun controller() = await(MediaController.Builder(context, session.token)
        .setListener(object : MediaController.Listener {
            override fun onError(controller: MediaController, error: SessionError) { told += error.message }
        }).buildAsync())

    private val projection get() = ReflectionHelpers.getField<MutableStateFlow<RemoteConnect.Projection>>(RemoteConnect, "_projection")
    private lateinit var before: RemoteConnect.Projection

    @Before fun open() { SpotifyNetworkPolicy.setManual(false); before = projection.value; car; shade; settle() }
    @After fun close() {
        projection.value = before
        car.release(); shade.release(); session.release(); player.release(); scope.cancel()
        settle()
    }

    private fun settle() = repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(2) }
    private fun <T> await(future: ListenableFuture<T>): T {
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!future.isDone && System.nanoTime() < until) shadowOf(Looper.getMainLooper()).idle()
        return future.get(1, TimeUnit.SECONDS)
    }

    private fun track(id: String) = CatalogTrack("spotify:track:$id", id, "Artist", durationMs = 180_000)
    private fun say(words: String) = car.setMediaItem(MediaItem.Builder().setRequestMetadata(
        MediaItem.RequestMetadata.Builder().setSearchQuery(words).build()).build())
    /** Another title every time: the same one, said again at once, is the same question. */
    private fun sayATitle() = say("Marea ${++titles}")
    /** As a car that speaks Media3 does it: all together, and the last two wait for the first to be answered. */
    private fun playATitle() { sayATitle(); car.prepare(); car.play() }
    private var titles = 0
    private fun queue() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId.substringAfterLast(':') }

    /** The queue that is there, on its second song, seven seconds in. */
    private fun something(playing: Boolean = false) {
        player.setMediaItems(listOf(track("a").toQueueItem(), track("b").toQueueItem()), 1, 7_000)
        if (playing) player.play()
        settle()
    }

    @Test fun aTitlePlaysWhatIsFoundWithTheOthersBehind() {
        something()
        sayATitle(); car.prepare(); car.play(); settle()
        assertEquals(listOf("marea", "marea-live"), queue())
        assertEquals(0, player.currentMediaItemIndex)
        assertTrue(player.playWhenReady)
        assertTrue("$told", told.isEmpty())
    }

    /** «No results» is said of a song that is not there, and not of a network that is not. */
    @Test fun aSearchThatFailedIsNotASongThatIsNotThere() {
        something()
        songs = { throw java.io.IOException("Synthetic network failure") }
        sayATitle(); settle()
        assertEquals(listOf(context.getString(R.string.cannot_connect)), told)
        songs = { emptyList() }
        sayATitle(); settle()
        assertEquals(context.getString(R.string.no_results_for, "Marea $titles"), told.last())
        assertEquals("the music is left alone", listOf("a", "b"), queue())
    }

    /** The search of a car's own screen is two questions, one behind the other, and Android Auto counts ten seconds in all. */
    @Test fun aSearchOnTheScreenIsAnsweredInTime() {
        found = CompletableDeferred()
        val screen = await(MediaBrowser.Builder(context, session.token).buildAsync())
        try {
            fun now() = android.os.SystemClock.elapsedRealtime()
            fun <T> answer(future: ListenableFuture<T>): T {
                while (!future.isDone) shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
                return future.get()
            }
            val asked = now()
            assertNotEquals(LibraryResult.RESULT_SUCCESS, answer(screen.search("Marea", null)).resultCode)
            assertNotEquals(LibraryResult.RESULT_SUCCESS, answer(screen.getSearchResult("Marea", 0, 10, null)).resultCode)
            assertTrue("${now() - asked} ms", now() - asked in 8_000L..9_500L)
            found.complete(Unit); settle()
            assertEquals(2, answer(screen.getSearchResult("Marea", 0, 10, null)).value!!.size)
        } finally { screen.release() }
    }

    /** No words at all: the queue that is there. Media3 says whether it is to play, and to get ready is not to play. */
    @Test fun gettingReadyWithNoWordsStartsNothing() {
        something()
        say(""); car.prepare(); settle()
        assertFalse("asked only to get ready", player.playWhenReady)
        fun asItWas() {
            assertEquals(listOf("a", "b"), queue())
            assertEquals(1, player.currentMediaItemIndex)
            assertEquals(7_000L, player.currentPosition)
        }
        asItWas()
        say(""); car.prepare(); car.play(); settle()
        assertTrue("and now to play", player.playWhenReady)
        asItWas()
    }

    /** Pressed while the title was still being looked for: the music came back over it. */
    @Test fun whatIsDecidedAfterTheWordsWins() {
        val later = mapOf<String, () -> Unit>("pause" to { shade.pause() }, "another song" to { shade.seekToPreviousMediaItem() },
            "stop" to { shade.stop() }, "«play some music»" to { shade.setMediaItem(MediaItem.Builder().setRequestMetadata(
                MediaItem.RequestMetadata.Builder().setSearchQuery("").build()).build()) })
        for ((what, decide) in later) {
            found = CompletableDeferred()
            something(playing = true)
            playATitle(); settle()
            decide(); settle()
            val wanted = player.playWhenReady
            found.complete(Unit); settle()
            assertEquals(what, listOf("a", "b"), queue())
            assertEquals(what, wanted, player.playWhenReady)
        }
        assertTrue("nobody is waiting for it: $told", told.isEmpty())
        // A pause that is already there is one as well: the player has nothing to say of it.
        found = CompletableDeferred()
        player.pause(); something()
        playATitle(); settle()
        shade.pause(); player.pause(); settle()
        found.complete(Unit); settle()
        assertEquals(listOf("a", "b"), queue())
        assertFalse(player.playWhenReady)
        // And Play is not against it: it is what the words were for.
        found = CompletableDeferred()
        sayATitle(); settle()
        shade.play(); settle()
        found.complete(Unit); settle()
        assertEquals(listOf("marea", "marea-live"), queue())
    }

    /** The Play that came with the words is not to start the old music; one given after the pause is. */
    @Test fun thePlayThatCameWithTheWordsGoesWithThem() {
        for (again in listOf(false, true)) {
            found = CompletableDeferred()
            something(playing = true)
            playATitle(); settle()
            shade.pause(); settle()
            if (again) { car.play(); settle() }
            found.complete(Unit); settle()
            assertEquals(listOf("a", "b"), queue())
            assertEquals(1, player.currentMediaItemIndex)
            assertEquals("Play given again: $again", again, player.playWhenReady)
        }
        // With nothing in the queue a Play brings back the one that was left, and that is not wanted either.
        PlaybackStore(context).save(SavedPlayback(listOf(track("left")), index = 0, positionMs = 0))
        try {
            player.pause(); player.clearMediaItems()
            found = CompletableDeferred()
            playATitle(); settle()
            shade.pause(); settle()
            found.complete(Unit); settle()
            assertEquals(emptyList<String>(), queue())
            assertFalse(player.playWhenReady)
        } finally { PlaybackStore(context).clear() }
    }

    /** What the same car does just before the words is not a second thought. */
    @Test fun aPauseSentAheadOfTheWordsIsNotAgainstThem() {
        something(playing = true)
        car.pause(); playATitle(); settle()
        assertEquals(listOf("marea", "marea-live"), queue())
        assertTrue(player.playWhenReady)
    }

    /** A speaker chosen meanwhile, from here or from another phone, keeps its music; one only heard of now does not count. */
    @Test fun aSpeakerChosenAfterTheWordsKeepsTheMusic() {
        val permit = SpotifyNetworkPolicy.capture()
        fun music(on: String?) = RemoteConnect.Projection(null, RemoteQueue(), permit, elsewhere = on != null, activeDeviceId = on)
        for ((start, then, plays) in listOf(Triple(music(null), music("speaker"), false),
            Triple(music("speaker"), music("speaker"), true), Triple(music("speaker"), music("kitchen"), false),
            Triple(RemoteConnect.Projection(null, RemoteQueue(), null), music("speaker"), true))) {
            player.pause(); something()
            projection.value = start
            found = CompletableDeferred()
            playATitle(); settle()
            projection.value = then
            found.complete(Unit); settle()
            assertEquals("$start, and then $then", if (plays) listOf("marea", "marea-live") else listOf("a", "b"), queue())
            assertEquals("$start, and then $then", plays, player.playWhenReady)
        }
        // Chosen here, it is known before the speaker has it.
        player.pause(); something()
        found = CompletableDeferred()
        playATitle(); settle()
        SpokenRequest.decided()
        found.complete(Unit); settle()
        assertEquals(listOf("a", "b"), queue())
        assertFalse(player.playWhenReady)
    }
}
