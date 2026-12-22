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
import dev.lelonio.square.testing.NativeAccount
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.ui.navigation.PlaylistContextCaches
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

/**
 * The player's heart, from the press to what it ends up saying (G2-24; B-7, B-13, B-14).
 *
 * Through the app's own `MainViewModel.like`, with a made-up account: what the engine does with the write and what
 * the account answers when it is asked are each test's to say.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = SquareApplication::class, shadows = [SignedInApp::class, NativeAccount::class])
class HeartTest {
    private val app: SquareApplication get() = ApplicationProvider.getApplicationContext()
    private val account = AccountLocalDataFixture()
    private val store = ViewModelStore()
    private lateinit var model: MainViewModel
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val said = mutableListOf<String>()
    private val song = "spotify:track:one"
    private val title = "Notturno sul lago"

    /** What the account answers when asked whether the song is there; null for «no answer». */
    @Volatile private var truth: Boolean? = null

    @Before fun prepare() {
        runBlocking { account.connect() }
        SignedInApp.account = account
        SignedInApp.likedTracks = LikedTracks(Gateway(PathfinderKeys(app)), account.accounts, lookup = { asked -> truth?.let { answer -> asked.map { answer } } })
        NativeAccount.connected = { account.nativeReady }
        NativeAccount.write = { _, _ -> }
        NativeAccount.metadata = { "[]" }
        model = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(app))[MainViewModel::class.java]
        scope.launch { AppNotices.stream.collect { synchronized(said) { said += it.text } } }
        settle()
        said.clear()
    }

    @After fun clear() {
        store.clear()
        scope.cancel()
        settle()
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

    /** B-14: the copy of Liked Songs on the phone gains the song, and is not read again from nothing. */
    @Test fun theCopyOfLikedSongsGainsTheSong() {
        val collection = CatalogPlaylist(uri = "spotify:user:account-a:collection", name = "Brani che ti piacciono")
        ready(collection)
        val old = (1..40).map { CatalogTrack("spotify:track:old$it", "Song $it", "Artist") }
        val copy = PlaylistContextCaches(app)
        runBlocking { copy.disk(checkNotNull(account.accounts.capture())).write(collection.uri, old, null) }
        NativeAccount.metadata = { """[{"uri":"$song","name":"$title","artist":"Aurora Viola"}]""" }
        model.like(song, title)
        fun kept(): ContextCacheStore.Entry? = runBlocking { copy.read(collection.uri, checkNotNull(account.accounts.capture())) }
        until("in the copy") { kept()?.tracks?.size == 41 }
        assertEquals(song, kept()!!.tracks.first().uri)
        assertEquals(old, kept()!!.tracks.drop(1))
    }

    @Suppress("UNCHECKED_CAST")
    private fun ready(collection: CatalogPlaylist) {
        val field = MainViewModel::class.java.getDeclaredField("_state").apply { isAccessible = true }
        (field.get(model) as MutableStateFlow<MainViewModel.UiState>).value =
            MainViewModel.UiState.Ready("A", listOf(collection))
    }
}
