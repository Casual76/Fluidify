package dev.lelonio.square.ui.requests

import dev.lelonio.square.backend.SearchOutcome
import dev.lelonio.square.backend.searchFailure
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.SearchItem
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

/** L10 (Square a08d90bb): the next page of a search, appended once, for the search on screen only. */
@OptIn(ExperimentalCoroutinesApi::class)
class L10SearchMoreTest {
    private fun track(n: Int) = CatalogTrack("spotify:track:$n", "Song $n", "Artist")
    private fun page(vararg n: Int) = SearchResults(tracks = n.map(::track))

    @Test fun pagesAreAppendedWithoutDuplicatesAndStopWhenNothingIsNew() = runTest {
        var state = SearchRequestCoordinator.Snapshot()
        val offsets = mutableListOf<Int>()
        val pipe = SearchRequestCoordinator(this, { SearchResults() }, { state = it }, 0, pageSize = 10)
        pipe.submit("song", false) { SearchOutcome.Success(page(1, 2)) }
        advanceUntilIdle()
        assertEquals(10, state.nextOffset)

        pipe.loadMore({ it() }) { offset -> offsets += offset; SearchOutcome.Success(page(2, 3)) }
        assertTrue(state.loadingMore)
        // A second request while one is on its way is not sent.
        assertNull(pipe.loadMore({ it() }) { error("Twice") })
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 3).map(::track), state.results.tracks)
        assertFalse(state.loadingMore)
        assertFalse(state.exhausted)
        assertEquals(20, state.nextOffset)

        pipe.loadMore({ it() }) { offset -> offsets += offset; SearchOutcome.Success(page(3)) }
        advanceUntilIdle()
        assertTrue(state.exhausted)
        assertNull(pipe.loadMore({ it() }) { error("Exhausted") })
        assertEquals(listOf(10, 20), offsets)
    }

    @Test fun aPageForAnOldQueryIsNotShownUnderTheNewOne() = runTest {
        var state = SearchRequestCoordinator.Snapshot()
        val pipe = SearchRequestCoordinator(this, { SearchResults() }, { state = it }, 0)
        pipe.submit("first", false) { SearchOutcome.Success(page(1)) }
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        pipe.loadMore({ it() }) {
            withContext(NonCancellable) { gate.await() }
            SearchOutcome.Success(page(99))
        }
        pipe.submit("second", false) { SearchOutcome.Success(page(5)) }
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals("second", state.query)
        assertEquals(listOf(track(5)), state.results.tracks)
        assertFalse(state.loadingMore)
    }

    @Test fun aFailedPageKeepsTheFirstAndStopsAsking() = runTest {
        var state = SearchRequestCoordinator.Snapshot()
        val pipe = SearchRequestCoordinator(this, { SearchResults() }, { state = it }, 0)
        pipe.submit("song", false) { SearchOutcome.Success(page(1)) }
        advanceUntilIdle()
        pipe.loadMore({ it() }) { searchFailure(UnknownHostException("offline")) }
        advanceUntilIdle()
        assertEquals(listOf(track(1)), state.results.tracks)
        assertTrue(state.exhausted)
        assertFalse(state.loadingMore)
    }

    @Test fun mergingKeepsEveryKindOnce() {
        val artist = SearchItem("spotify:artist:a", "A", "", null)
        val merged = SearchResults(tracks = listOf(track(1)), artists = listOf(artist)) +
            SearchResults(tracks = listOf(track(1), track(2), track(2)), artists = listOf(artist))
        assertEquals(listOf(track(1), track(2)), merged.tracks)
        assertEquals(listOf(artist), merged.artists)
        assertEquals(3, merged.count)
    }
}
