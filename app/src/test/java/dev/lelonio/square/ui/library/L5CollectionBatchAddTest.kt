package dev.lelonio.square.ui.library

import dev.lelonio.square.data.CatalogTrack
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/** L5 (Square 08efc670): a whole album or playlist into another playlist. No network. */
@OptIn(ExperimentalCoroutinesApi::class)
class L5CollectionBatchAddTest {
    private fun t(uri: String) = CatalogTrack(uri, uri, "Artist")

    @Test fun onlySpotifySongsEachOnceInOrder() {
        val tracks = listOf(
            t("spotify:track:b"), t("local:1"), t("spotify:track:a"),
            t("spotify:episode:e"), t("spotify:track:b"),
        )
        assertEquals(listOf("spotify:track:b", "spotify:track:a"), batchTrackUris(tracks))
    }

    @Test fun addsInOrderAndStopsAtTheFirstRefusal() = runTest {
        val written = mutableListOf<String>()
        try {
            addEachInOrder(listOf("1", "2", "3")) { uri ->
                if (uri == "2") error("refused")
                written += uri
            }
            fail("The refusal must reach the sheet")
        } catch (expected: IllegalStateException) {
            assertEquals("refused", expected.message)
        }
        assertEquals(listOf("1"), written)
    }

    @Test fun aClosedSheetStopsBetweenTwoSongs() = runTest {
        val written = mutableListOf<String>()
        val job = launch {
            addEachInOrder(listOf("1", "2", "3")) { uri -> written += uri; yield() }
        }
        yield()
        job.cancel()
        advanceUntilIdle()
        assertEquals(listOf("1"), written)
    }
}
