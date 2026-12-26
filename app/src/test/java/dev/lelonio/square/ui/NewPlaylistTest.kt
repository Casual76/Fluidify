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
import dev.lelonio.square.data.Gateway
import dev.lelonio.square.data.LikedTracks
import dev.lelonio.square.data.PathfinderKeys
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.nativecore.NativeBridge
import dev.lelonio.square.testing.NativeAccount
import dev.lelonio.square.testing.SavedSongs
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.testing.StillKeys
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * «New playlist» from the «add» sheet, once the playlist is there and the sheet is closed, or about another song: the
 * song goes in, the sheet is left as it is found, and what goes wrong is said by somebody (A5, D5).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = SquareApplication::class, qualifiers = "it-rIT",
    shadows = [SignedInApp::class, NativeAccount::class, SavedSongs::class, StillKeys::class])
class NewPlaylistTest {
    private val app: SquareApplication get() = ApplicationProvider.getApplicationContext()
    private val account = AccountLocalDataFixture()
    private val store = ViewModelStore()
    private lateinit var model: MainViewModel
    /** The engine's session, there to be taken: a write goes with one or does not go. */
    private lateinit var engine: AutoCloseable
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val said = CopyOnWriteArrayList<AppNotices.Notice>()
    private val sent = CopyOnWriteArrayList<Pair<String, List<String>>>()
    private val made = CatalogPlaylist("spotify:playlist:nuova", "Nuova", editable = true)
    private val other = CatalogPlaylist("spotify:playlist:altra", "Altra", editable = true)

    @Before fun prepare() {
        engine = SpotifyNetworkPolicy.bindNative(enter = { AutoCloseable {} }) {}
        runBlocking { account.connect() }
        SignedInApp.account = account
        SignedInApp.likedTracks = LikedTracks(Gateway(PathfinderKeys(app)), account.accounts, lookup = { null })
        SavedSongs.read = { null }
        NativeAccount.connected = { account.nativeReady }
        NativeAccount.metadata = { "[]" }
        NativeAccount.add = { list, songs -> sent += list to songs }
        model = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(app))[MainViewModel::class.java]
        scope.launch { AppNotices.stream.collect { said += it } }
        settle()
        @Suppress("UNCHECKED_CAST")
        (MainViewModel::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(model) as MutableStateFlow<MainViewModel.UiState>)
            .value = MainViewModel.UiState.Ready("A", listOf(other, made))
        said.clear()
    }

    @After fun clear() {
        store.clear()
        scope.cancel()
        NativeAccount.add = { _, _ -> }
        NativeAccount.addMany = { list, songs, _ -> NativeAccount.add(list, songs) }
        settle()
        engine.close()
    }

    private fun settle() = repeat(6) { Thread.sleep(15); shadowOf(Looper.getMainLooper()).idle() }
    private fun until(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8)
        while (!condition()) {
            check(System.nanoTime() < end) { "$what: said ${said.map { it.text }}, sent $sent, ${model.addToPlaylist.value}" }
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
    private val sheet get() = model.addToPlaylist.value
    private fun notIn(song: String, list: String = "Nuova") = app.getString(R.string.pagine_not_added, song, list)

    /** The name was asked for with the sheet at «La prima»; [then] is what happens once the playlist is there. */
    private fun asked(): (CatalogPlaylist) -> Unit {
        model.openAddToPlaylist("spotify:track:a", "La prima")
        return model.newPlaylistRequest().then!!
    }

    @Test fun withTheSheetStillThereItSaysSoItself() {
        asked()(made)
        until("in") { sheet.done == "Nuova" }
        assertEquals(listOf(made.uri to listOf("spotify:track:a")), sent.toList())
        assertEquals(emptyList<String>(), said.map { it.text })
    }

    @Test fun aSongThatDidNotGoInIsSaidWithTheSheetClosed() {
        val then = asked()
        model.closeAddToPlaylist()
        NativeAccount.add = { _, _ -> throw IllegalStateException("unsent: playlist read failed") }
        then(made)
        until("said") { said.isNotEmpty() }
        assertEquals(listOf(notIn("La prima")), said.map { it.text })
        assertTrue("$sheet", !sheet.open)
        // And «Try again» does.
        NativeAccount.add = { list, songs -> sent += list to songs }
        said.single().retry!!()
        until("in") { sent.isNotEmpty() }
        settle()
        assertEquals(made.uri to listOf("spotify:track:a"), sent.single())
        assertEquals(1, said.size)
    }

    /** It went in, and the answer was lost: it said «not added», and its «Try again» put it there twice. */
    @Test fun aSongNobodyAnsweredForIsNotSaidToBeOutNorSentAgain() {
        val then = asked()
        model.closeAddToPlaylist()
        NativeAccount.add = { list, songs -> sent += list to songs; throw IOException("connection reset") }
        then(made)
        until("said") { said.isNotEmpty() }
        assertEquals(listOf(app.getString(R.string.pagine_add_unconfirmed, "La prima", "Nuova")), said.map { it.text })
        assertEquals(null, said.single().retry)
        assertEquals(1, sent.size)
    }

    @Test fun andTheSheetSaysTheSameWhenItIsOpen() {
        NativeAccount.add = { _, _ -> throw IOException("the playlist change took longer than 30 s") }
        model.openAddToPlaylist("spotify:track:a", "La prima")
        model.addToPlaylist(other)
        until("said") { sheet.error != null }
        assertEquals(app.getString(R.string.pagine_add_unconfirmed, "La prima", "Altra"), sheet.error)
        assertEquals(null, sheet.busy)
    }

    /** Closed while the song was on its way, whichever playlist it was for. */
    @Test fun soIsOneTheSheetWasClosedOn() {
        val on = CountDownLatch(1); val go = CountDownLatch(1)
        NativeAccount.add = { _, _ -> on.countDown(); check(go.await(8, TimeUnit.SECONDS)); throw IllegalStateException("refused: 403") }
        model.openAddToPlaylist("spotify:track:a", "La prima")
        model.addToPlaylist(other)
        until("on its way") { on.count == 0L }
        model.closeAddToPlaylist()
        go.countDown()
        until("said") { said.isNotEmpty() }
        assertEquals(listOf(notIn("La prima", "Altra")), said.map { it.text })
    }

    /** Another song on its way from the sheet in the meantime: it is still told how it went. */
    @Test fun theSheetOfAnotherSongIsLeftToIt() {
        val then = asked()
        val on = CountDownLatch(1); val go = CountDownLatch(1)
        NativeAccount.add = { list, songs -> if (list == other.uri) { on.countDown(); check(go.await(8, TimeUnit.SECONDS)) }; sent += list to songs }
        model.openAddToPlaylist("spotify:track:b", "La seconda")
        model.addToPlaylist(other)
        until("on its way") { on.count == 0L }
        then(made)
        until("the first is in") { sent.isNotEmpty() }
        assertEquals(made.uri to listOf("spotify:track:a"), sent.single())
        assertEquals("still on its way", other.uri, sheet.busy)
        go.countDown()
        until("the second is in") { sheet.done == "Altra" }
        assertTrue("$sheet", sheet.open && sheet.trackUri == "spotify:track:b" && sheet.playlists.first() == made)
        assertEquals(emptyList<String>(), said.map { it.text })
    }

    @Test fun andWhyWhenThereIsNoNetwork() {
        val then = asked()
        model.closeAddToPlaylist()
        account.nativeReady = false
        then(made)
        until("said") { said.isNotEmpty() }
        assertEquals("${notIn("La prima")} ${app.getString(checkNotNull(model.withoutNetwork()))}", said.single().text)
        assertNotNull(said.single().retry)
        assertEquals(emptyList<Any>(), sent.toList())
    }

    /** A whole album, stopped half way with the sheet closed: it was said by nobody until the sheet was opened again. */
    @Test fun anAlbumThatStopsHalfWayIsSaidToo() {
        model.openAddAllToPlaylist(List(3) { CatalogTrack("spotify:track:$it", "Song $it", "Artist") }, "Ore piccole", null)
        val then = model.newPlaylistRequest().then!!
        model.closeAddToPlaylist()
        NativeAccount.add = { _, _ -> throw checkNotNull(NativeBridge.PartialAdd.from(IllegalStateException("added:0:doubt:7-0a1b:timed out"))) }
        then(made)
        until("said") { said.isNotEmpty() }
        assertEquals(checkNotNull(model.collectionBatch.value?.error), said.single().text)
        // «Try again» hands the engine what it needs to look for them first.
        val marks = CopyOnWriteArrayList<String?>()
        NativeAccount.addMany = { list, songs, mark -> marks += mark; sent += list to songs }
        said.single().retry!!()
        until("in") { sent.isNotEmpty() }
        assertEquals(made.uri to List(3) { "spotify:track:$it" }, sent.single())
        assertEquals(listOf<String?>("7-0a1b"), marks.toList())
    }

    /** The sheet of another album is open as it fails: that one did not say it, and nobody else did either. */
    @Test fun anAlbumThatFailsUnderAnotherAlbumsSheetIsSaidToo() {
        val on = CountDownLatch(1); val go = CountDownLatch(1)
        val album = List(3) { CatalogTrack("spotify:track:$it", "Song $it", "Artist") }
        NativeAccount.add = { _, _ -> on.countDown(); check(go.await(8, TimeUnit.SECONDS)); throw IllegalStateException("refused: 403") }
        model.openAddAllToPlaylist(album, "Ore piccole", null)
        model.addToPlaylist(other)
        until("on its way") { on.count == 0L }
        model.closeAddToPlaylist()
        model.openAddAllToPlaylist(List(2) { CatalogTrack("spotify:track:x$it", "X $it", "Artist") }, "Un altro disco", null)
        go.countDown()
        until("said") { said.isNotEmpty() }
        assertTrue(said.single().text, app.getString(R.string.batch_partial, 0, 3, other.name) in said.single().text)
        // The other album is copied, and «Try again» is still about the first.
        NativeAccount.add = { list, songs -> sent += list to songs }
        model.addToPlaylist(made)
        until("the other album is in") { sent.size == 1 && model.collectionBatch.value?.finished == true }
        said.single().retry!!()
        until("the first one too") { sent.size == 2 }
        assertEquals(other.uri to album.map { it.uri }, sent[1])
        // While its own sheet is open it is said there, and only there.
        settle(); said.clear()
        NativeAccount.add = { _, _ -> throw IllegalStateException("refused: 403") }
        model.openAddAllToPlaylist(album.take(1), "Una sola", null)
        model.addToPlaylist(other)
        until("stopped") { model.collectionBatch.value?.error != null }
        settle()
        assertEquals(emptyList<String>(), said.map { it.text })
    }

    /** With no way to look for them, trying again is not offered: it says to open the playlist. */
    @Test fun anAlbumNobodyCanTellAboutIsNotSentAgain() {
        model.openAddAllToPlaylist(List(3) { CatalogTrack("spotify:track:$it", "Song $it", "Artist") }, "Ore piccole", null)
        val then = model.newPlaylistRequest().then!!
        model.closeAddToPlaylist()
        NativeAccount.add = { _, _ -> throw checkNotNull(NativeBridge.PartialAdd.from(IllegalStateException("added:0:the playlist has changed too much"))) }
        then(made)
        until("said") { said.isNotEmpty() }
        assertTrue(said.single().text, app.getString(R.string.batch_unknown, made.name) in said.single().text)
        assertEquals(null, said.single().retry)
    }
}
