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
        I05PlaybackIntentPlayer(object : ForwardingPlayer(engine) {
            override fun prepare() = Unit
            override fun play() { if (focus?.requestFocus() != false) super.play() }
        }, {}, {})
    }
    /** Asked before a Play is done, as the players that play Spotify do. Only where a test is about it. */
    private var focus: AudioFocusController? = null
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

    /** The account's music, by its own word: on a device, or on none that is not this phone. */
    private fun music(on: String? = null) = RemoteConnect.Projection(null, RemoteQueue(), SpotifyNetworkPolicy.capture(),
        elsewhere = on != null, activeDeviceId = on)

    /** In an app that has just started. */
    private fun nobodyKnows() = RemoteConnect.Projection(null, RemoteQueue(), null)

    @Before fun open() {
        SpotifyNetworkPolicy.setManual(false)
        before = projection.value
        projection.value = music()
        car; shade; settle()
    }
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
    /** The words still being looked for, and with them whatever they hold on to. */
    private fun words() = ReflectionHelpers.getStaticField<SpokenRequest?>(SpokenRequest::class.java, "current")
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

    /** The Play that comes with a title is for the title. With none to play, it started whatever had been left on pause. */
    @Test fun theOldMusicDoesNotStartForATitleThatDoesNotCome() {
        val nothing = mapOf<String, () -> List<CatalogTrack>>("none by that name" to { emptyList<CatalogTrack>() },
            "no network" to { throw java.io.IOException("Synthetic network failure") })
        fun leftAlone(why: String) {
            assertEquals(why, listOf("a", "b"), queue())
            assertEquals(why, 1, player.currentMediaItemIndex)
            assertFalse(why, player.playWhenReady)
        }
        for ((why, answer) in nothing) for (slow in listOf(false, true)) {
            player.pause(); something()
            songs = answer
            found = if (slow) CompletableDeferred() else CompletableDeferred(Unit)
            playATitle(); settle()
            found.complete(Unit); settle()
            leftAlone("$why, slow: $slow")
            assertEquals("$why, slow: $slow: $told", 1, told.size)
            told.clear()
            car.play(); settle()
            assertTrue("$why, slow: $slow: pressed again it is another Play", player.playWhenReady)
        }
        // Nor for one that nobody answers about.
        player.pause(); something()
        found = CompletableDeferred()
        playATitle(); settle()
        shadowOf(Looper.getMainLooper()).idleFor(25, TimeUnit.SECONDS); settle()
        leftAlone("no answer")
        assertEquals(listOf(context.getString(R.string.cannot_connect)), told)
        // Asked only to get it ready, a Play of a while later is the listener's own.
        found = CompletableDeferred(Unit); songs = { emptyList() }
        sayATitle(); car.prepare(); settle()
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
        car.play(); settle()
        assertTrue(player.playWhenReady)
    }

    /** The search of a car's own screen is two questions, one behind the other, and Android Auto counts ten seconds in all. */
    @Test fun aSearchOnTheScreenIsAnsweredInTime() {
        found = CompletableDeferred()
        val screen = await(MediaBrowser.Builder(context, session.token).buildAsync())
        try {
            fun now() = android.os.SystemClock.elapsedRealtime()
            fun <T> answer(future: ListenableFuture<T>): T {
                val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
                while (!future.isDone) {
                    check(System.nanoTime() < until) { "the car is never answered" }
                    shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
                }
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
        val later = mapOf<String, () -> Unit>("pause" to { shade.pause() },
            "another song" to { shade.seekToPreviousMediaItem() }, "another place in it" to { shade.seekTo(3_000) },
            "stop" to { shade.stop() }, "the car's own pause" to { car.pause() }, "«play some music»" to { shade.setMediaItem(MediaItem.Builder().setRequestMetadata(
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
        // Another list is one too, and so is another title.
        found = CompletableDeferred()
        playATitle(); settle()
        shade.setMediaItem(track("c").toQueueItem()); shade.play(); settle()
        found.complete(Unit); settle()
        assertEquals(listOf("c"), queue())
    }

    /**
     * Whoever presses Play wants music. From who said the words it is for the title alone; from anybody else the music
     * that is there starts now, and the title takes its place when it comes. In a car they may be two different apps.
     */
    @Test fun nobodysPlayIsLostAndNoneIsAgainstTheTitle() {
        for (theirs in listOf(true, false)) for (comes in listOf(true, false)) for (askedToPlay in listOf(true, false)) {
            val case = "from who said the words: $theirs, found: $comes, asked to play: $askedToPlay"
            player.pause(); something()
            songs = { if (comes) listOf(track("marea"), track("marea-live")) else emptyList() }
            found = CompletableDeferred()
            if (askedToPlay) playATitle() else { sayATitle(); car.prepare() }
            settle()
            assertFalse(case, player.playWhenReady)
            (if (theirs) car else shade).play(); settle()
            assertEquals("the old music, $case", !theirs, player.playWhenReady)
            found.complete(Unit); settle()
            assertEquals(case, if (comes) listOf("marea", "marea-live") else listOf("a", "b"), queue())
            assertEquals(case, comes || !theirs, player.playWhenReady)
        }
        // A pause after that Play is a decision as ever.
        songs = { listOf(track("marea")) }
        player.pause(); something()
        found = CompletableDeferred()
        playATitle(); settle()
        shade.play(); shade.pause(); settle()
        found.complete(Unit); settle()
        assertEquals(listOf("a", "b"), queue())
        assertFalse(player.playWhenReady)
    }

    /** With nothing in the queue somebody else's Play brings back the one that was left, and the title comes over it. */
    @Test fun aPlayThatBringsBackTheOldQueueIsNotAgainstTheTitleEither() {
        PlaybackStore(context).save(SavedPlayback(listOf(track("left")), index = 0, positionMs = 0))
        try {
            for (comes in listOf(true, false)) {
                player.pause(); player.clearMediaItems(); settle()
                songs = { if (comes) listOf(track("marea")) else emptyList() }
                found = CompletableDeferred()
                playATitle(); settle()
                assertEquals(emptyList<String>(), queue())
                shade.play(); settle()
                assertEquals(listOf("left"), queue())
                assertTrue(player.playWhenReady)
                found.complete(Unit); settle()
                assertEquals(listOf(if (comes) "marea" else "left"), queue())
                assertTrue(player.playWhenReady)
            }
        } finally { PlaybackStore(context).clear() }
    }

    /** On Android 12 Media3 lets a Play through a moment later, when the session does not know any more whose it is. */
    @Test fun aPlayThatComesLateIsStillForTheTitle() {
        something()
        found = CompletableDeferred()
        sayATitle(); car.prepare(); settle()
        player.play(); settle()
        assertFalse(player.playWhenReady)
        found.complete(Unit); settle()
        assertEquals(listOf("marea", "marea-live"), queue())
        assertTrue(player.playWhenReady)
    }

    /** Kept behind the title, the car's pause stopped the music when it was found, or not at all. */
    @Test fun whatTheSameCarAsksForIsDoneAtOnce() {
        found = CompletableDeferred()
        something(playing = true)
        playATitle(); settle()
        assertTrue(player.playWhenReady)
        car.pause(); settle()
        assertFalse("the title is still being looked for", player.playWhenReady)
        found.complete(Unit); settle()
        assertEquals(listOf("a", "b"), queue())
        assertFalse(player.playWhenReady)
    }

    /** What was asked for before the words and is done only now does not take them back. */
    @Test fun aPauseOfBeforeTheWordsIsNotAgainstThem() {
        something()
        val words = SpokenRequest(from = "the car")
        runBlocking(SpokenRequest.Heard) { player.pause(); player.play() }
        assertTrue(words.stands)
        assertFalse("a Play of before the words is not for them", words.wanted)
        assertTrue(player.playWhenReady)
        player.pause()
        assertFalse(words.stands)
    }

    /** Nothing is kept for a Play that does not come: not past its time, nor by a service that is closed. */
    @Test fun aTitleGotReadyIsLetGoOf() {
        projection.value = music("speaker")
        something()
        sayATitle(); car.prepare(); settle()
        assertTrue(words()!!.stands)
        shadowOf(Looper.getMainLooper()).idleFor(31, TimeUnit.SECONDS); settle()
        assertEquals(null, words())
        sayATitle(); car.prepare(); settle()
        assertTrue(words()!!.stands)
        scope.cancel(); settle()
        assertEquals(null, words())
    }

    /** The timer stands still while the phone sleeps, and the clock does not. */
    @Test fun aPlayOfMuchLaterIsForTheMusicThatIsThere() {
        for (seconds in listOf(5L, 31L)) {
            projection.value = nobodyKnows()
            player.pause(); something()
            sayATitle(); car.prepare(); settle()
            org.robolectric.shadows.ShadowSystemClock.simulateDeepSleep(java.time.Duration.ofSeconds(seconds))
            player.play()
            settle()
            assertEquals("after $seconds s", if (seconds > 30) listOf("a", "b") else listOf("marea", "marea-live"), queue())
            assertTrue(player.playWhenReady)
        }
    }

    /** The title is found before the app knows where the music is. If it is here, anybody's Play is for it as well. */
    @Test fun aTitleFoundBeforeTheMusicIsKnownToBeHereStartsWithAnybodysPlay() {
        fun gotReady() {
            projection.value = nobodyKnows()
            player.pause(); something()
            sayATitle(); car.prepare(); settle()
            assertEquals("nobody has said Play", listOf("a", "b"), queue())
        }
        for (playFirst in listOf(true, false)) {
            gotReady()
            if (playFirst) shade.play() else projection.value = music()
            settle()
            assertEquals("Play first: $playFirst", listOf("a", "b"), queue())
            assertEquals("Play first: $playFirst", playFirst, player.playWhenReady)
            if (playFirst) projection.value = music() else shade.play()
            settle()
            assertEquals("Play first: $playFirst", listOf("marea", "marea-live"), queue())
            assertTrue("Play first: $playFirst", player.playWhenReady)
        }
        // On a speaker it waits for its own Play, and a pause is never taken for one.
        gotReady()
        shade.play(); settle()
        projection.value = music("speaker"); settle()
        assertEquals(listOf("a", "b"), queue())
        gotReady()
        projection.value = music(); settle()
        shade.pause(); settle()
        assertEquals(listOf("a", "b"), queue())
        assertFalse(player.playWhenReady)
        assertEquals(null, words())
    }

    /** Android gives the audio to nobody during a call, nor to an app behind the others. The car says so, and once. */
    @Test fun aTitleThatIsNotGivenTheAudioIsSaid() {
        val audio = shadowOf(context.getSystemService(android.media.AudioManager::class.java))
        focus = AudioFocusController(context, {}, {}, {})
        try {
            audio.setNextFocusRequestResponse(android.media.AudioManager.AUDIOFOCUS_REQUEST_FAILED)
            // The Play may come before the title is found, or right behind it.
            for (first in listOf("Play", "the title")) {
                told.clear()
                something()
                found = if (first == "Play") CompletableDeferred() else CompletableDeferred(Unit)
                playATitle(); settle()
                found.complete(Unit); settle()
                shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS); settle()
                assertEquals(first, listOf("marea", "marea-live"), queue())
                assertFalse(first, player.playWhenReady)
                assertEquals(first, listOf(context.getString(R.string.rete_audio_non_dato)), told)
            }
            // The title is there for the next Play.
            audio.setNextFocusRequestResponse(android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
            car.play(); settle()
            assertTrue(player.playWhenReady)
            playATitle(); settle()
            assertTrue(player.playWhenReady)
            assertEquals(1, told.size)
        } finally {
            audio.setNextFocusRequestResponse(android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
            focus?.release()
        }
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
            // Nor for a title that is not there; and one that is comes in its place.
            found = CompletableDeferred(Unit); songs = { emptyList() }
            playATitle(); settle()
            assertEquals(emptyList<String>(), queue())
            assertFalse(player.playWhenReady)
            songs = { listOf(track("marea")) }
            playATitle(); settle()
            assertEquals(listOf("marea"), queue())
            assertTrue(player.playWhenReady)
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
        for ((start, then, plays) in listOf(Triple(music(null), music("speaker"), false),
            Triple(music("speaker"), music("speaker"), true), Triple(music("speaker"), music("kitchen"), false),
            Triple(nobodyKnows(), music("speaker"), true))) {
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
        projection.value = music()
        player.pause(); something()
        found = CompletableDeferred()
        playATitle(); settle()
        SpokenRequest.decided()
        found.complete(Unit); settle()
        assertEquals(listOf("a", "b"), queue())
        assertFalse(player.playWhenReady)
    }
}
