// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.playlist

import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.ui.MainViewModel
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** CA-2: keeping something, or letting it go, moves one row and leaves the page being looked at where it is. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LibraryKeepingTest {
    private val a = CatalogPlaylist("spotify:playlist:a", "A", owner = "somebody", editable = false)
    private val b = CatalogPlaylist("spotify:playlist:b", "B", owner = "somebody", editable = false)
    private val c = CatalogPlaylist("spotify:playlist:c", "C", owner = "somebody", editable = false)
    private val album = CatalogPlaylist("spotify:album:one", "One")
    private val other = CatalogPlaylist("spotify:album:two", "Two")

    private class Write(val uri: String, val keep: Boolean) {
        val answer = CompletableDeferred<Unit>()
        fun taken() { answer.complete(Unit) }
        fun refused() { answer.completeExceptionally(IOException("Synthetic refusal")) }
    }

    private inner class Harness(val account: AccountLocalDataFixture, scope: CoroutineScope) {
        val library = MutableStateFlow<MainViewModel.UiState>(MainViewModel.UiState.Ready("Account", listOf(a, b, c)))
        val page = MutableStateFlow(MainViewModel.PlaylistState())
        val albums = KeptItems<CatalogPlaylist>({ it.uri })
        val artists = KeptItems<SearchItem>({ it.uri }, ordered = { rows -> rows.sortedBy { it.title } })
        val entries = dev.lelonio.square.ui.navigation.PlaylistEntries()
        val writes = mutableListOf<Write>()
        var rootlist = emptyList<CatalogPlaylist>()
        val edits = PlaylistEdits(scope, account.accounts, library, page, { error("Not used") },
            invalidate = { _, _ -> }, stopDetailRead = {}, reloadDetail = {}, readAgain = { error("Not used") })
        val keeping = LibraryKeeping(scope, account.accounts, edits, albums, artists, { listOf(page) + entries.showing(it) },
            write = { _, uri, keep -> Write(uri, keep).also { writes += it }.answer.await() },
            rowOf = { uri -> rootlist.firstOrNull { it.uri == uri } },
            inDoubt = { _, uri -> doubts += uri; said })
        /** Whose answer did not come, and whether that has been said. */
        val doubts = mutableListOf<String>()
        var said = true
        val states = mutableListOf<MainViewModel.UiState>()

        fun rows() = (library.value as MainViewModel.UiState.Ready).playlists.map { it.uri }
        fun neverEmptied() = assertTrue("the page was taken away: $states", states.all { it is MainViewModel.UiState.Ready })
    }

    private suspend fun TestScope.harness(): Harness =
        Harness(AccountLocalDataFixture().also { it.connect() }, backgroundScope).also { h ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { h.library.toList(h.states) }
            runCurrent()
        }

    @Test fun lettingAPlaylistGoMovesOnlyItsRowAndUndoPutsItBackWhereItWas() = runTest {
        val h = harness()
        h.page.value = MainViewModel.PlaylistState(uri = b.uri, name = b.name, saved = true)
        val change = h.keeping.changeOf(CatalogPlaylist(b.uri, b.name))

        val gone = async { change(false) }
        runCurrent()
        assertEquals("nothing moves before Spotify has answered", listOf(a.uri, b.uri, c.uri), h.rows())
        h.writes.single().taken()
        assertTrue(gone.await())
        assertEquals(listOf(a.uri, c.uri), h.rows())
        assertEquals(false, h.page.value.saved)

        val back = async { change(true) }
        runCurrent()
        h.writes.last().taken()
        assertTrue(back.await())
        assertEquals("not at the top, and with all that was known of it",
            listOf(a, b, c), (h.library.value as MainViewModel.UiState.Ready).playlists)
        assertEquals(true, h.page.value.saved)
        h.neverEmptied()
    }

    /** The «Undo» that seemed to do nothing: the library was still being read, from before it. */
    @Test fun anUndoDuringASlowReadingIsNotLost() = runTest {
        val h = harness()
        val change = h.keeping.changeOf(b)
        val gone = async { change(false) }
        runCurrent()
        h.writes.last().taken()
        gone.await()
        val reading = h.edits.readVersion() // Spotify answers with the list as it is now, without B

        val back = async { change(true) }
        runCurrent()
        h.writes.last().taken()
        back.await()
        h.edits.publishLibraryRead(MainViewModel.UiState.Ready("Account", listOf(a, c)), reading)
        assertEquals(listOf(a.uri, b.uri, c.uri), h.rows())

        // One begun afterwards is believed: it can have been let go from another device.
        h.edits.publishLibraryRead(MainViewModel.UiState.Ready("Account", listOf(a, c)), h.edits.readVersion())
        assertEquals(listOf(a.uri, c.uri), h.rows())
    }

    /** D-5: two let go, two «Undo»: whatever the order, every row is where it was, here and in the lists of the key. */
    @Test fun severalLetGoComeBackEachInItsPlace() = runTest {
        val all = listOf(a, b, c)
        val records = listOf(album, other, CatalogPlaylist("spotify:album:three", "Three"))
        for (gone in listOf(listOf(0, 1), listOf(1, 0), listOf(1, 2), listOf(2, 1), listOf(0, 1, 2), listOf(2, 0, 1)))
            for (back in listOf(gone, gone.reversed())) {
                val h = harness()
                h.albums.publish(records, h.albums.readVersion())
                suspend fun set(item: CatalogPlaylist, keep: Boolean) {
                    val asked = async { h.keeping.changeOf(item)(keep) }
                    runCurrent()
                    h.writes.last().taken()
                    assertTrue(asked.await())
                }
                for (row in gone) { set(all[row], false); set(records[row], false) }
                for (row in back) { set(all[row], true); set(records[row], true) }
                assertEquals("$gone then $back", all.map { it.uri }, h.rows())
                assertEquals("$gone then $back", records, h.albums.items.value)
            }
    }

    /** D-7: an album's page, the artist's over it, and the album kept from there: the page under it hears of it. */
    @Test fun aPageUnderAnotherKnowsWhatWasKeptFromTheOneOver() = runTest {
        val h = harness()
        val under = h.entries.entry("under", album)
        h.entries.select(under)
        under.state.value = under.state.value.copy(loading = false, saved = false)
        h.entries.select(h.entries.entry("over", CatalogPlaylist("spotify:artist:x", "X")))
        val asked = async { h.keeping.changeOf(album)(true) }
        runCurrent()
        h.writes.last().taken()
        assertTrue(asked.await())
        assertEquals(true, under.state.value.saved)
        assertEquals("the page over it is another's", h.entries.activeState.value.copy(saved = null), h.entries.activeState.value)
    }

    @Test fun anUndoNeverOvertakesTheRemovalItUndoes() = runTest {
        val h = harness()
        val change = h.keeping.changeOf(b)
        val gone = async { change(false) }
        val back = async { change(true) }
        runCurrent()
        assertEquals(listOf(false), h.writes.map { it.keep })
        h.writes.last().taken()
        runCurrent()
        assertEquals(listOf(false, true), h.writes.map { it.keep })
        h.writes.last().taken()
        assertTrue(gone.await() && back.await())
        assertEquals(listOf(a.uri, b.uri, c.uri), h.rows())
    }

    @Test fun aRefusalMovesNothingAndIsSaid() = runTest {
        val h = harness()
        h.albums.publish(listOf(album), h.albums.readVersion())
        h.said = false
        for (item in listOf(b, album)) {
            val asked = async { h.keeping.changeOf(item)(false) }
            runCurrent()
            h.writes.last().refused()
            assertFalse(asked.await())
        }
        assertEquals(listOf(a.uri, b.uri, c.uri), h.rows())
        assertEquals(listOf(album), h.albums.items.value)
        h.neverEmptied()
    }

    /** Sent, and the network gone before the answer: neither yes nor no, asked once, and nothing moves on a guess. */
    @Test fun anAnswerThatNeverCameIsNotARefusal() = runTest {
        for (arrived in listOf(true, false)) for (item in listOf(b, album)) {
            val h = harness()
            h.albums.publish(listOf(album), h.albums.readVersion())
            val asked = async { h.keeping.outcomeOf(item)(false) }
            runCurrent()
            h.account.nativeReady = false
            h.account.accounts.capture()
            if (arrived) h.writes.single().taken() else h.writes.single().refused()
            assertNull("$item", asked.await())
            assertEquals(listOf(item.uri), h.doubts)
            assertEquals(1, h.writes.size)
            assertEquals(listOf(a.uri, b.uri, c.uri), h.rows())
            assertEquals(listOf(album), h.albums.items.value)
        }
    }

    /** A tile says neither whose a playlist is nor whether it can be edited: the menu goes by that. */
    @Test fun aPlaylistKeptFromATileLearnsWhoseItIsWithoutAWaitOrAReload() = runTest {
        val h = harness()
        val found = CatalogPlaylist("spotify:playlist:d", "D", owner = "somebody", editable = false)
        h.rootlist = listOf(found)
        val asked = async { h.keeping.changeOf(CatalogPlaylist(found.uri, "D", "cover"))(true) }
        runCurrent()
        h.writes.single().taken()
        assertTrue(asked.await())
        runCurrent()
        val rows = (h.library.value as MainViewModel.UiState.Ready).playlists
        assertEquals(listOf(found.copy(artworkUrl = "cover"), a, b, c), rows)
        h.neverEmptied()
    }

    @Test fun anAlbumGoesAndComesBackInItsPlaceAndAReadingFromBeforeDoesNotUndoIt() = runTest {
        val h = harness()
        h.albums.publish(listOf(other, album), h.albums.readVersion())
        val reading = h.albums.readVersion()
        val change = h.keeping.changeOf(CatalogPlaylist(album.uri, ""))
        val gone = async { change(false) }
        runCurrent()
        h.writes.last().taken()
        gone.await()
        h.albums.publish(listOf(other, album), reading)
        assertEquals("the older reading put it back", listOf(other), h.albums.items.value)
        val back = async { change(true) }
        runCurrent()
        h.writes.last().taken()
        back.await()
        assertEquals(listOf(other, album), h.albums.items.value)
        h.neverEmptied()
    }

    @Test fun anArtistFollowedStandsInTheOrderOfTheNamesAndThePageKnows() = runTest {
        val h = harness()
        val first = SearchItem("spotify:artist:a", "Anna", "", null)
        val last = SearchItem("spotify:artist:z", "Zoe", "", null)
        h.artists.publish(listOf(first, last), h.artists.readVersion())
        h.page.value = MainViewModel.PlaylistState(uri = "spotify:artist:m", following = false)
        val asked = async { h.keeping.changeOf(CatalogPlaylist("spotify:artist:m", "Mia"))(true) }
        runCurrent()
        h.writes.single().taken()
        assertTrue(asked.await())
        assertEquals(listOf("Anna", "Mia", "Zoe"), h.artists.items.value?.map { it.title })
        assertEquals(true, h.page.value.following)
    }

    /** CA-3: a list nobody has read holds nothing for certain, and a change does not make it a list of one. */
    @Test fun aListNotReadYetIsNotAnEmptyOne() = runTest {
        val h = harness()
        assertNull(h.albums.holds(album.uri))
        val reading = h.albums.readVersion()
        val asked = async { h.keeping.changeOf(album)(true) }
        runCurrent()
        h.writes.single().taken()
        asked.await()
        assertNull(h.albums.items.value)
        h.albums.publish(listOf(other), reading)
        assertEquals(true, h.albums.holds(album.uri))
        assertEquals(false, h.albums.holds("spotify:album:none"))
        h.albums.clear()
        assertNull(h.albums.holds(album.uri))
    }

    /** CA-7: the notice that asks for a key goes by this, and not by the key alone. */
    @Test fun aListIsMissingOnlyWhenItWasAskedForAndNothingIsThere() = runTest {
        val albums = harness().albums
        assertFalse("still being read", albums.missing.value)
        albums.unanswered()
        assertTrue(albums.missing.value)
        albums.publish(emptyList(), albums.readVersion())
        assertFalse("none is an answer", albums.missing.value)
        albums.unanswered()
        assertFalse("what was read before is still there", albums.missing.value)
        albums.clear()
        assertFalse(albums.missing.value)
    }

    @Test fun withoutAConnectionNothingIsAskedAndTheAnswerIsNo() = runTest {
        val h = harness()
        val change = h.keeping.changeOf(b)
        h.account.nativeReady = false
        assertFalse(change(false))
        assertTrue(h.writes.isEmpty())
        assertEquals(listOf(a.uri, b.uri, c.uri), h.rows())
    }

    @Test fun anUndoLeftOnScreenNeverWritesToTheNextAccount() = runTest {
        val h = harness()
        val change = h.keeping.changeOf(b)
        val gone = async { change(false) }
        runCurrent()
        h.writes.single().taken()
        gone.await()
        h.account.connect("account-b")
        runCurrent()
        assertFalse(change(true))
        assertEquals(1, h.writes.size)
    }
}
