// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.ContextCacheStore
import dev.lelonio.square.data.LikedTracks
import dev.lelonio.square.data.PathfinderKeys
import dev.lelonio.square.data.Gateway
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.data.GatewayPage
import dev.lelonio.square.data.UnconfirmedLikes
import dev.lelonio.square.data.orderPlaylistTracksByAddedAt
import dev.lelonio.square.testing.NativeAccount
import dev.lelonio.square.testing.SavedSongs
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.testing.StillKeys
import dev.lelonio.square.ui.navigation.PlaylistContextCaches
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * The player's heart, from the press to what it ends up saying (G2-24; B-7, B-13, B-14).
 *
 * Through the app's own `MainViewModel.like`, with a made-up account: what the engine does with the write and what
 * the account answers when it is asked are each test's to say.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = SquareApplication::class, shadows = [SignedInApp::class, NativeAccount::class, SavedSongs::class, StillKeys::class])
class HeartTest {
    private val app: SquareApplication get() = ApplicationProvider.getApplicationContext()
    private val account = AccountLocalDataFixture()
    private val store = ViewModelStore()
    private lateinit var model: MainViewModel
    /** The engine's session, there to be taken: a write goes with one or does not go. */
    private lateinit var engine: AutoCloseable
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val said = mutableListOf<String>()
    private val song = "spotify:track:one"
    private val title = "Notturno sul lago"

    /** What the account answers when asked whether the song is there; null for «no answer». */
    @Volatile private var truth: Boolean? = null

    @Before fun prepare() {
        engine = SpotifyNetworkPolicy.bindNative(enter = { AutoCloseable {} }) {}
        runBlocking { account.connect() }
        SignedInApp.account = account
        SignedInApp.likedTracks = marks()
        SavedSongs.read = { null }
        NativeAccount.connected = { account.nativeReady }
        NativeAccount.write = { _, _ -> }
        NativeAccount.metadata = { "[]" }
        model = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(app))[MainViewModel::class.java]
        scope.launch { AppNotices.stream.collect { synchronized(said) { said += it.text } } }
        settle()
        said.clear()
    }

    private fun marks() = LikedTracks(Gateway(PathfinderKeys(app)), account.accounts,
        lookup = { asked -> truth?.let { answer -> asked.map { answer } } })

    @After fun clear() {
        store.clear()
        scope.cancel()
        settle()
        engine.close()
    }

    private fun settle() = repeat(6) { Thread.sleep(15); shadowOf(Looper.getMainLooper()).idle() }

    private fun until(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8)
        while (!condition()) {
            check(System.nanoTime() < end) { "$what: said $said, hearts ${model.likedOrLiking.value}" }
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idleFor(200, TimeUnit.MILLISECONDS)
        }
    }

    private val lit get() = song in model.likedOrLiking.value
    private fun text(id: Int) = app.getString(id, title)

    private fun lose() { account.nativeReady = false }
    private fun back() { account.nativeReady = true; runBlocking { check(account.accounts.verifyNativeAccount()) } }

    @Test fun aHeartTheAccountTookStaysWithoutAWord() {
        model.like(song, title)
        assertTrue("under the finger", lit)
        until("taken") { song in SignedInApp.likedTracks.known.value }
        settle()
        assertTrue(lit)
        assertEquals(emptyList<String>(), said)
    }

    /** The account took it, and the connection went before the app had said so: it is in Liked Songs all the same. */
    @Test fun aHeartTakenJustBeforeTheConnectionWentStays() {
        NativeAccount.write = { _, _ -> lose() }
        model.like(song, title)
        until("taken") { song in SignedInApp.likedTracks.known.value }
        settle()
        assertTrue("the heart is true", lit)
        assertEquals(emptyList<String>(), said)
    }

    @Test fun aHeartTheAccountRefusedEmptiesAndSaysOfWhichSong() {
        truth = false
        NativeAccount.write = { _, _ -> throw IOException("refused") }
        model.like(song, title)
        until("said") { said.isNotEmpty() }
        assertFalse(lit)
        assertEquals(listOf(text(R.string.lettore_like_failed)), said)
        assertTrue(title in said.single())
    }

    @Test fun aHeartPressedWithNoConnectionSaysSo() {
        lose()
        model.like(song, title)
        settle()
        assertFalse(lit)
        assertEquals(listOf(text(R.string.lettore_like_failed)), said)
    }

    /** In the lift: the write was on its way and nobody knows. Empty, said, and looked at again when there is a line. */
    @Test fun aHeartNobodyAnsweredForIsLookedAtAgainWhenTheLineComesBack() {
        NativeAccount.write = { _, _ -> lose(); throw IOException("connection reset") }
        model.like(song, title)
        until("said") { said.isNotEmpty() }
        assertEquals(listOf(text(R.string.lettore_like_unconfirmed)), said)
        assertFalse("no heart that may be false", lit)
        truth = true
        back()
        until("the truth") { lit }
        assertEquals("nothing more to say", 1, said.size)
    }

    @Test fun andIfItWasNotTakenItIsSaidThen() {
        NativeAccount.write = { _, _ -> lose(); throw IOException("connection reset") }
        model.like(song, title)
        until("said") { said.isNotEmpty() }
        truth = false
        back()
        until("the truth") { said.size > 1 }
        assertFalse(lit)
        assertEquals(text(R.string.lettore_like_failed), said.last())
    }

    /** Another account by the time it is answered: nothing of the first one's in the second, and nothing said of it. */
    @Test fun aHeartOfAnotherAccountIsNobodysBusiness() {
        val on = CountDownLatch(1)
        val go = CountDownLatch(1)
        NativeAccount.write = { _, _ -> on.countDown(); check(go.await(5, TimeUnit.SECONDS)) }
        model.like(song, title)
        check(on.await(5, TimeUnit.SECONDS))
        runBlocking { account.connect("account-b") }
        go.countDown()
        until("over") { !lit }
        settle()
        assertFalse(song in SignedInApp.likedTracks.known.value)
        assertEquals(emptyList<String>(), said)
    }

    private val collection = CatalogPlaylist(uri = "spotify:user:account-a:collection", name = "Brani che ti piacciono")
    private val old = (1..40).map { CatalogTrack("spotify:track:old$it", "Song $it", "Artist") }
    private val named = """[{"uri":"$song","name":"$title","artist":"Aurora Viola"}]"""
    private val copies by lazy { PlaylistContextCaches(app) }

    /** Liked Songs in the library, with a [copy] of it on this phone. */
    private fun library(copy: List<CatalogTrack> = old) {
        ready(collection)
        NativeAccount.metadata = { named }
        runBlocking { copies.disk(checkNotNull(account.accounts.capture())).write(collection.uri, copy, null) }
    }
    private fun kept(): ContextCacheStore.Entry? =
        runBlocking { copies.read(collection.uri, checkNotNull(account.accounts.capture())) }
    private fun page(tracks: List<CatalogTrack>) = GatewayPage(tracks, null, tracks.size)
    private fun withSong() = listOf(CatalogTrack(song, title, "Aurora Viola")) + old

    @Test fun oneOpeningChecksAPagedRemovalWithoutMovingTheMissingSongToTheTop() {
        val fresh = (1..201).map { CatalogTrack("spotify:track:long$it", "Song $it", "Artist") }
        val cached = fresh.toMutableList().apply { add(128, CatalogTrack(song, title, "Artist")) }
        library(cached)
        val starts = AtomicInteger()
        val confirm = CompletableDeferred<Unit>()
        SavedSongs.read = { offset ->
            if (offset == 0 && starts.incrementAndGet() == 2) confirm.await()
            if (offset == 0) GatewayPage(fresh.take(200), 200, fresh.size)
            else GatewayPage(fresh.drop(200), null, fresh.size)
        }
        model.openPlaylist(collection)
        until("the verification started") { starts.get() == 2 }
        assertEquals(song, model.playlist.value.tracks[128].uri)
        assertEquals(song, kept()!!.tracks[128].uri)
        confirm.complete(Unit)
        until("both lists and the heart agree on the first opening") {
            !lit && model.playlist.value.tracks == fresh && kept()?.tracks == fresh
        }
        assertEquals(2, starts.get())
    }

    @Test fun aPartialListCanCorrectAnOldNoOnScreenAndDisk() {
        library()
        truth = false
        assertEquals(false, runBlocking { SignedInApp.likedTracks.isLiked(song) })
        SavedSongs.read = { GatewayPage(withSong(), null, withSong().size + 1) }
        model.openPlaylist(collection)
        until("the partial page corrects the old answer") {
            lit && model.playlist.value.tracks == withSong() && kept()?.tracks == withSong()
        }
    }

    @Test fun aStaleListAskedForAfterTheLikeKeepsTheSongInTheCopy() {
        library(withSong())
        SignedInApp.likedTracks.recordConfirmed(song, true)
        val extra = CatalogTrack("spotify:track:new", "New", "Artist")
        SavedSongs.read = { page(old + extra) }
        model.openPlaylist(collection)
        until("the later read landed") { kept()?.tracks?.lastOrNull()?.uri == extra.uri }
        assertTrue(lit)
        assertTrue(model.playlist.value.tracks.any { it.uri == song })
        assertTrue(kept()!!.tracks.any { it.uri == song })
    }

    @Test fun aWholeRereadTakesAnExternalUnlikeOffThePlayerAndTheOpenPicker() {
        library(withSong())
        val answer = CompletableDeferred<GatewayPage>()
        SavedSongs.read = { answer.await() }
        model.openPlaylist(collection)
        until("the disk copy") { lit }
        model.openAddToPlaylist(song, title)
        assertTrue(model.addToPlaylist.value.liked)
        answer.complete(page(old))
        until("the fresh list") { model.playlist.value.tracks == old }
        settle()
        assertFalse(lit)
        assertFalse(model.addToPlaylist.value.liked)
        assertEquals(false, runBlocking { SignedInApp.likedTracks.isLiked(song) })
    }

    @Test fun aPageStartedBeforeAnUnlikeCannotTurnTheHeartBackOn() {
        library(withSong())
        val answer = CompletableDeferred<GatewayPage>()
        val reading = CompletableDeferred<Unit>()
        SavedSongs.read = { reading.complete(Unit); answer.await() }
        model.openPlaylist(collection)
        until("reading beyond the copy") { lit && reading.isCompleted }
        SignedInApp.likedTracks.recordConfirmed(song, false)
        val extra = CatalogTrack("spotify:track:new", "New", "Artist")
        answer.complete(page(withSong() + extra))
        until("the old answer landed") { extra.uri in model.likedTracks.value }
        settle()
        assertFalse(lit)
        assertFalse(model.playlist.value.tracks.any { it.uri == song })
        assertEquals(false, runBlocking { SignedInApp.likedTracks.isLiked(song) })
        model.openAddToPlaylist(song, title)
        assertFalse(model.addToPlaylist.value.liked)
    }

    @Test fun anUnlikeFromAControllerUpdatesTheOpenCollectionAndItsCopy() {
        library(withSong())
        SavedSongs.read = { page(withSong()) }
        model.openPlaylist(collection)
        until("the list is open") { lit && model.playlist.value.tracks.size == 41 }
        settle()
        SavedSongs.read = { page(old) }
        SignedInApp.likedTracks.recordConfirmed(song, false, fromController = true)
        until("off the screen and disk") { model.playlist.value.tracks == old && kept()?.tracks == old }
        assertFalse(lit)
    }

    /** B-14: the copy of Liked Songs on the phone gains the song, and is not read again from nothing. */
    @Test fun theCopyOfLikedSongsGainsTheSong() {
        library()
        model.like(song, title)
        until("in the copy") { kept()?.tracks?.size == 41 }
        assertEquals(song, kept()!!.tracks.first().uri)
        assertEquals(old, kept()!!.tracks.drop(1))
    }

    /** N-1: the list is whole on the screen and being read again behind it; what that reading ends with is from before. */
    @Test fun aHeartDuringASilentRereadingStaysInTheList() {
        library()
        val first = CompletableDeferred<GatewayPage>()
        val reads = AtomicInteger()
        SavedSongs.read = { if (reads.incrementAndGet() == 1) first.await() else page(withSong()) }
        model.openPlaylist(collection)
        until("the copy on the screen, and being read again") { model.playlist.value.tracks.size == 40 && reads.get() == 1 }
        assertFalse("without a sign", model.playlist.value.loading || model.playlist.value.loadingMore)
        model.like(song, title)
        until("taken") { song in SignedInApp.likedTracks.known.value }
        until("on the screen") { model.playlist.value.tracks.any { it.uri == song } }
        first.complete(page(old))
        repeat(5) { settle() }
        assertTrue("on the screen still", model.playlist.value.tracks.any { it.uri == song })
        assertTrue("and in the copy", kept()!!.tracks.any { it.uri == song })
    }

    /** N-4: taken off again before the phone knew what the song is called. */
    @Test fun aHeartTakenOffAtOnceDoesNotComeBackInTheCopy() {
        library()
        val asked = CountDownLatch(1)
        val answer = CountDownLatch(1)
        NativeAccount.metadata = { asked.countDown(); check(answer.await(8, TimeUnit.SECONDS)); named }
        model.like(song, title)
        until("its name is being looked for") { asked.count == 0L }
        SignedInApp.likedTracks.recordConfirmed(song, false)
        answer.countDown()
        repeat(5) { settle() }
        assertEquals(old, kept()!!.tracks)
    }

    /** N-5: Liked Songs kept on the phone, and open: the new one is sent for as well. */
    @Test fun aHeartWithTheListOnThePhoneSendsForTheSong() {
        library()
        val access = checkNotNull(account.accounts.capture())
        runBlocking { app.downloads.setOwner(access, collection.uri, old, DownloadStore.OwnerLabel(collection.name)) }
        val reads = AtomicInteger()
        SavedSongs.read = { page(if (reads.incrementAndGet() == 1) old else withSong()) }
        model.openPlaylist(collection)
        until("open, and read") { model.playlist.value.tracks.size == 40 && reads.get() == 1 }
        repeat(3) { settle() }
        model.like(song, title)
        until("among what is kept on the phone") { song in app.downloads.owners.value.getValue(collection.uri) }
    }

    /** N-9: a list that has the dates has this one's too, and in "recently added" it comes first and not last. */
    @Test fun aHeartInADatedListHasItsDate() {
        library(old.mapIndexed { index, track -> track.copy(addedAt = "2025-01-%02dT10:00:00Z".format(1 + index % 28)) })
        model.like(song, title)
        until("in the copy") { kept()?.tracks?.size == 41 }
        assertEquals(song, orderPlaylistTracksByAddedAt(kept()!!.tracks, oldestFirst = false).first().uri)
    }

    /** N-6: closed before the answer, the app asks when it is opened again, and says nothing of a heart that was taken. */
    @Test fun aHeartNobodyAnsweredForIsLookedAtAgainTheNextTimeTheAppIsOpened() {
        reopenedWith(true)
        until("the truth") { lit }
        assertEquals(emptyList<String>(), said)
        until("nothing left to ask") { UnconfirmedLikes(app).of(checkNotNull(account.accounts.capture()).namespace).isEmpty() }
    }

    @Test fun andSaysSoIfItWasNotTaken() {
        reopenedWith(false)
        until("said") { said.isNotEmpty() }
        assertFalse(lit)
        assertEquals(listOf(text(R.string.lettore_like_failed)), said)
    }

    private fun reopenedWith(answer: Boolean) {
        NativeAccount.write = { _, _ -> lose(); throw IOException("connection reset") }
        model.like(song, title)
        until("said") { said.isNotEmpty() }
        store.clear()
        settle()
        // Another run: nothing in memory of the one before.
        SignedInApp.likedTracks = marks()
        model = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(app))[MainViewModel::class.java]
        settle()
        synchronized(said) { said.clear() }
        truth = answer
        back()
    }

    @Test fun whatIsWaitingForAnAnswerIsEachAccountsOwnAndGoesWithTheSignOut() {
        val likes = UnconfirmedLikes(app)
        likes.add("a", song, title)
        likes.add("a", "spotify:track:two", "")
        likes.remove("b", song)
        assertEquals(mapOf(song to title, "spotify:track:two" to ""), UnconfirmedLikes(app).of("a"))
        assertEquals(emptyMap<String, String>(), likes.of("b"))
        likes.remove("a", song)
        assertEquals(setOf("spotify:track:two"), likes.of("a").keys)
        likes.clear()
        assertEquals(emptyMap<String, String>(), likes.of("a"))
    }

    @Suppress("UNCHECKED_CAST")
    private fun ready(collection: CatalogPlaylist) {
        val field = MainViewModel::class.java.getDeclaredField("_state").apply { isAccessible = true }
        (field.get(model) as MutableStateFlow<MainViewModel.UiState>).value =
            MainViewModel.UiState.Ready("A", listOf(collection))
    }
}
