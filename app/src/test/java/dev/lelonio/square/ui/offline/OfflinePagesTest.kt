// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.offline

import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.testing.EnginePages
import dev.lelonio.square.testing.GatewayPages
import dev.lelonio.square.testing.MadeUpSpotify
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.testing.StillKeys
import dev.lelonio.square.ui.MainViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Home, the Library and an open playlist while the network goes and comes back (B-02, «Libreria senza rete»).
 *
 * The app's own view model, its account authority and its files; Spotify and the network are the test's.
 */
@RunWith(RobolectricTestRunner::class)
// 33 and no other test's: Robolectric keeps one stand-in for the engine (an object) per version of Android,
// and the other tests have theirs in 35 and 36.
@Config(sdk = [33], application = SquareApplication::class,
    shadows = [SignedInApp::class, EnginePages::class, GatewayPages::class, StillKeys::class])
class OfflinePagesTest {
    private lateinit var phone: PagesPhone
    private val model get() = phone.model
    private val a get() = MadeUpSpotify.account("alba")

    @Before fun prepare() { phone = PagesPhone(ApplicationProvider.getApplicationContext()) }
    @After fun clear() = phone.dispose()

    private fun whole() = phone.ready?.offline == false && model.savedAlbums.value?.size == a.albums.size &&
        model.followedArtists.value?.size == a.artists.size && model.homeShelves.value.isNotEmpty() &&
        model.feed.value.let { it.topTracks.isNotEmpty() && !it.loading }

    private fun loaded() {
        phone.signIn("alba")
        phone.open()
        phone.until("the pages") { whole() }
        phone.settle()
    }

    private fun assertWhole(why: String) {
        assertEquals(why, a.playlists.map { it.name }, phone.names().drop(1)) // Liked Songs first
        assertTrue("$why: ${phone.describe()}", whole())
    }

    /** B-02: the pages stay where they are, never an error or a spinner in their place. */
    @Test fun pagesAlreadyThereStayWhenTheNetworkGoes() {
        loaded()
        phone.seen.clear()
        phone.drop()
        phone.pass(5_000)
        assertWhole("without a network")
        assertTrue("${phone.seen}", phone.seen.all { it is MainViewModel.UiState.Ready })
    }

    @Test fun anOpenPlaylistStaysToo() {
        loaded()
        val list = a.playlists[1]
        phone.tap(list)
        phone.until("the songs") { model.playlist.value.tracks.size == 5 && !model.playlist.value.loading }
        phone.drop()
        phone.pass(2_000)
        assertEquals(a.songs[list.uri], model.playlist.value.tracks)
        assertNull(model.playlist.value.error)
    }

    /** A lift, a doorway: nothing is asked for again. */
    @Test fun aHoleOfAFewSecondsReadsNothingAgain() {
        loaded()
        phone.tap(a.playlists[0])
        phone.until("the songs") { model.playlist.value.tracks.size == 5 }
        phone.settle()
        val before = MadeUpSpotify.allReads()
        phone.seen.clear()
        repeat(2) {
            phone.drop()
            phone.pass(4_000)
            phone.connect()
            phone.pass(1_000)
        }
        assertWhole("after the hole")
        assertFalse("and says no more that they are old", phone.ready!!.stale)
        assertEquals(before, MadeUpSpotify.allReads())
        assertTrue("${phone.seen}", phone.seen.all { it is MainViewModel.UiState.Ready })
    }

    /** Longer than that, everything is brought up to date once, under what is being looked at. */
    @Test fun afterALongHoleEverythingIsReadOnceAndNothingLeavesTheScreen() {
        loaded()
        val before = MadeUpSpotify.reads("library")
        phone.drop()
        phone.pass(10 * 60_000)
        a.addPlaylist("new")
        phone.seen.clear()
        phone.connect()
        phone.until("the new one") { "Playlist alba new" in phone.names() }
        phone.until("all of it") { whole() }
        phone.settle()
        assertTrue("something was drawn", phone.seen.isNotEmpty())
        assertEquals(before + 1, MadeUpSpotify.reads("library"))
        assertTrue("${phone.seen}", phone.seen.all { it is MainViewModel.UiState.Ready })
        assertEquals(emptyList<String>(), MadeUpSpotify.twiceAtOnce.toList())
    }

    @Test fun reopenedWithoutANetworkTheLastPagesAreThere() {
        loaded()
        phone.pass(5_000)
        phone.close()
        MadeUpSpotify.reachable = false
        phone.open()
        phone.noSession()
        phone.until("the last pages") { phone.ready != null }
        phone.settle()
        assertWhole("reopened")
        assertEquals(listOf("Made for alba"), model.homeShelves.value.map { it.title })
    }

    @Test fun aPlaylistSeenBeforeOpensWithoutANetwork() {
        loaded()
        val list = a.playlists[2]
        val page = phone.tap(list)
        phone.until("the songs") { model.playlist.value.tracks.size == 5 && !model.playlist.value.loading }
        phone.settle()
        phone.leavePage(page)
        phone.pass(5_000)
        phone.close()
        MadeUpSpotify.reachable = false
        phone.open()
        phone.noSession()
        phone.until("the last pages") { phone.ready != null }
        phone.tap(list)
        phone.until("its songs") { model.playlist.value.tracks.isNotEmpty() }
        assertEquals(a.songs[list.uri], model.playlist.value.tracks)
        assertEquals(list.name, model.playlist.value.name)
        assertNull(model.playlist.value.error)
        // One nobody has opened says why it is empty.
        phone.tap(CatalogPlaylist("spotify:playlist:alba-p0", "Playlist alba p0"))
        phone.settle()
        assertTrue(model.playlist.value.tracks.isEmpty())
        assertFalse(model.playlist.value.loading)
        assertTrue(model.playlist.value.error != null)
    }
}
