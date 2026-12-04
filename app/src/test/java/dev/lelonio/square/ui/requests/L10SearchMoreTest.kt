package dev.lelonio.square.ui.requests

import dev.lelonio.square.backend.SearchOutcome
import dev.lelonio.square.backend.searchFailure
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.data.SearchResultKind
import dev.lelonio.square.data.SearchResultKind.ARTISTS
import dev.lelonio.square.data.SearchResultKind.TRACKS
import dev.lelonio.square.data.SearchResults
import java.net.UnknownHostException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * L10 (Square a08d90bb): the next page of a search, per kind, appended once, for the search on
 * screen only, at most ten pages, and a failed page is not the end.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class L10SearchMoreTest {
    private fun track(n: Int) = CatalogTrack("spotify:track:$n", "Song $n", "Artist")
    private fun artist(n: Int) = SearchItem("spotify:artist:$n", "A$n", "", null)
    private fun page(tracks: IntRange = IntRange.EMPTY, artists: IntRange = IntRange.EMPTY) =
        SearchResults(tracks = tracks.map(::track), artists = artists.map(::artist))

    @Test fun pagesAreAppendedWithoutDuplicatesAndAKindEndsWithAShortPage() = runTest {
        var state = SearchRequestCoordinator.Snapshot()
        val offsets = mutableListOf<Int>()
        val pipe = SearchRequestCoordinator(this, { SearchResults() }, { state = it }, 0, pageSize = 2)
        pipe.submit("song", false) { SearchOutcome.Success(page(1..2, 1..2)) }
        advanceUntilIdle()
        assertEquals(2, state.nextOffset)
        assertTrue(state.canLoadMore(TRACKS))

        pipe.loadMore(TRACKS, { it() }) { offset -> offsets += offset; SearchOutcome.Success(page(2..3, 3..4)) }
        assertTrue(state.loadingMore)
        // A second request while one is on its way is not sent.
        assertNull(pipe.loadMore(TRACKS, { it() }) { error("Twice") })
        advanceUntilIdle()
        assertEquals((1..3).map(::track), state.results.tracks)
        assertEquals(4, state.nextOffset)
        assertEquals(2, state.pages)

        pipe.loadMore(TRACKS, { it() }) { offset -> offsets += offset; SearchOutcome.Success(page(4..4, 5..6)) }
        advanceUntilIdle()
        assertEquals(listOf(2, 4), offsets)
        // One track came: the songs have ended, the artists have not.
        assertFalse(state.canLoadMore(TRACKS))
        assertTrue(state.canLoadMore(ARTISTS))
        assertNull(pipe.loadMore(TRACKS, { it() }) { error("Tracks ended") })
        pipe.loadMore(ARTISTS, { it() }) { SearchOutcome.Success(page(artists = 7..8)) }
        advanceUntilIdle()
        assertEquals(8, state.results.artists.size)
    }

    @Test fun aKindWithNothingNewEndsEvenOnAFullPage() = runTest {
        var state = SearchRequestCoordinator.Snapshot()
        val pipe = SearchRequestCoordinator(this, { SearchResults() }, { state = it }, 0, pageSize = 2)
        pipe.submit("song", false) { SearchOutcome.Success(page(1..2, 1..2)) }
        advanceUntilIdle()
        pipe.loadMore(TRACKS, { it() }) { SearchOutcome.Success(page(1..2, 3..4)) }
        advanceUntilIdle()
        assertFalse(state.canLoadMore(TRACKS))
        assertTrue(state.canLoadMore(ARTISTS))
    }

    @Test fun aSearchStopsAtTenPages() = runTest {
        var state = SearchRequestCoordinator.Snapshot()
        val pipe = SearchRequestCoordinator(this, { SearchResults() }, { state = it }, 0, pageSize = 2)
        pipe.submit("song", false) { SearchOutcome.Success(page(1..2)) }
        advanceUntilIdle()
        var next = 3
        var asked = 0
        repeat(20) {
            pipe.loadMore(TRACKS, { it() }) { asked++; SearchOutcome.Success(page(next..next + 1)).also { next += 2 } }
            advanceUntilIdle()
        }
        assertEquals(SearchRequestCoordinator.MAX_PAGES - 1, asked)
        assertEquals(SearchRequestCoordinator.MAX_PAGES, state.pages)
        assertFalse(state.canLoadMore(TRACKS))
    }

    @Test fun aPageForAnOldQueryIsNotShownUnderTheNewOne() = runTest {
        var state = SearchRequestCoordinator.Snapshot()
        val pipe = SearchRequestCoordinator(this, { SearchResults() }, { state = it }, 0, pageSize = 1)
        pipe.submit("first", false) { SearchOutcome.Success(page(1..1)) }
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        pipe.loadMore(TRACKS, { it() }) {
            withContext(NonCancellable) { gate.await() }
            SearchOutcome.Success(page(99..99))
        }
        pipe.submit("second", false) { SearchOutcome.Success(page(5..5)) }
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals("second", state.query)
        assertEquals(listOf(track(5)), state.results.tracks)
        assertFalse(state.loadingMore)
    }

    @Test fun aFailedPageKeepsTheFirstAndCanBeAskedAgain() = runTest {
        var state = SearchRequestCoordinator.Snapshot()
        val pipe = SearchRequestCoordinator(this, { SearchResults() }, { state = it }, 0, pageSize = 1)
        pipe.submit("song", false) { SearchOutcome.Success(page(1..1)) }
        advanceUntilIdle()
        pipe.loadMore(TRACKS, { it() }) { searchFailure(UnknownHostException("offline")) }
        advanceUntilIdle()
        assertEquals(listOf(track(1)), state.results.tracks)
        assertTrue(state.moreFailed)
        assertFalse(state.loadingMore)
        // Not the end: scrolling to the end again asks again.
        assertTrue(state.canLoadMore(TRACKS))
        pipe.loadMore(TRACKS, { it() }) { SearchOutcome.Success(page(2..2)) }
        advanceUntilIdle()
        assertEquals((1..2).map(::track), state.results.tracks)
        assertFalse(state.moreFailed)
    }

    @Test fun offlineAsksNothingAndEndsNothing() = runTest {
        var online = true
        var state = SearchRequestCoordinator.Snapshot()
        val pipe = SearchRequestCoordinator(this, { SearchResults() }, { state = it }, 0,
            onlineAllowed = { online }, pageSize = 1)
        pipe.submit("song", false) { SearchOutcome.Success(page(1..1)) }
        advanceUntilIdle()
        online = false
        pipe.loadMore(TRACKS, { it() }) { error("No network while offline") }
        advanceUntilIdle()
        assertTrue(state.moreFailed)
        assertTrue(state.canLoadMore(TRACKS))
    }

    @Test fun mergingKeepsEveryKindOnce() {
        val merged = page(1..1, 1..1) + SearchResults(tracks = listOf(track(1), track(2), track(2)), artists = listOf(artist(1)))
        assertEquals(listOf(track(1), track(2)), merged.tracks)
        assertEquals(listOf(artist(1)), merged.artists)
        assertEquals(3, merged.count)
        assertEquals(SearchResultKind.entries.size, 4)
    }
}
