package dev.lelonio.square.ui.library

import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * L5 (Square 08efc670): a whole album or playlist into another playlist, as the
 * view model runs it (CollectionBatchController, held by the application so it
 * outlives the sheet). No network: the writer is a fake that records chunks.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class L5CollectionBatchAddTest {
    private fun t(uri: String) = CatalogTrack(uri, uri, "Artist")
    private val target = CatalogPlaylist("spotify:playlist:P", "P")
    private val songs = (1..250).map { "spotify:track:$it" }

    /** How far through a failed chunk the native side got, as NativeBridge.PartialAdd carries it. */
    private class Partial(val added: Int) : RuntimeException("added:$added:refused")

    private class Fake(val scope: TestScope) {
        val chunks = mutableListOf<List<String>>()
        val confirmed = mutableListOf<String>()
        val finished = mutableListOf<BatchAdd>()
        var gate: CompletableDeferred<Unit>? = null
        var failOnChunk: Int? = null
        var failAfter = 0
        val controller = CollectionBatchController(
            scope = scope,
            write = { _, chunk, _ ->
                gate?.await()
                chunks += chunk
                if (failOnChunk == chunks.size) throw Partial(failAfter)
                chunk.size
            },
            partial = { (it as? Partial)?.added },
            confirm = { _, uris -> confirmed += uris },
            describe = { _, batch -> "${batch.added} of ${batch.total}" },
            onFinished = { finished += it },
            chunkSize = 100,
        )
    }

    @Test fun onlySpotifySongsEachOnceInOrder() {
        val tracks = listOf(t("spotify:track:b"), t("local:1"), t("spotify:track:a"), t("spotify:episode:e"), t("spotify:track:b"))
        assertEquals(listOf("spotify:track:b", "spotify:track:a"), batchTrackUris(tracks))
    }

    @Test fun closingTheSheetLetsItFinishAndSaySo() = runTest {
        val fake = Fake(this)
        fake.controller.watched = true
        assertTrue(fake.controller.start(target, songs, "s1"))
        fake.controller.watched = false // the sheet is closed: nothing is cancelled
        advanceUntilIdle()
        assertEquals(listOf(100, 100, 50), fake.chunks.map { it.size })
        assertEquals(songs, fake.confirmed)
        val end = fake.controller.state.value!!
        assertTrue(end.finished)
        assertEquals(250, end.added)
        assertEquals(listOf(end), fake.finished)
    }

    @Test fun aSecondBatchWaitsForTheFirst() = runTest {
        val fake = Fake(this)
        fake.gate = CompletableDeferred()
        assertTrue(fake.controller.start(target, songs, "s1"))
        runCurrent()
        // The same tap again, or another album: refused while one runs.
        assertFalse(fake.controller.start(target, songs, "s1"))
        assertFalse(fake.controller.start(CatalogPlaylist("spotify:playlist:Q", "Q"), listOf("spotify:track:x"), "s1"))
        fake.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(songs, fake.chunks.flatten())
    }

    @Test fun stopFinishesTheChunkOnItsWayAndSendsNoMore() = runTest {
        val fake = Fake(this)
        fake.gate = CompletableDeferred()
        fake.controller.start(target, songs, "s1")
        runCurrent()
        fake.controller.stop()
        fake.gate!!.complete(Unit)
        advanceUntilIdle()
        val end = fake.controller.state.value!!
        assertEquals(listOf(100), fake.chunks.map { it.size })
        assertEquals(100, end.added)
        assertTrue(end.stopped)
        assertTrue(end.resumable)
        assertEquals(songs.take(100), fake.confirmed)
        assertTrue(fake.finished.isEmpty())
    }

    @Test fun aFailurePartWayKeepsTheCountAndContinueCarriesOnFromThere() = runTest {
        val fake = Fake(this)
        fake.failOnChunk = 2
        fake.failAfter = 40
        fake.controller.start(target, songs, "s1")
        advanceUntilIdle()
        val failed = fake.controller.state.value!!
        assertEquals(140, failed.added)
        assertEquals("140 of 250", failed.error)
        assertTrue(failed.resumable)
        // Only what is confirmed is recorded as in the playlist.
        assertEquals(songs.take(140), fake.confirmed)

        fake.failOnChunk = null
        assertTrue(fake.controller.resume())
        advanceUntilIdle()
        // From song 141, not from the start: nothing is sent twice.
        assertEquals(songs.drop(140), fake.chunks.drop(2).flatten())
        assertEquals(songs, fake.confirmed)
        assertTrue(fake.controller.state.value!!.finished)
    }

    @Test fun anotherAccountStopsAndForgetsTheBatch() = runTest {
        val fake = Fake(this)
        fake.gate = CompletableDeferred()
        fake.controller.start(target, songs, "s1")
        runCurrent()
        fake.controller.revoke("s1") // the same account: nothing changes
        assertTrue(fake.controller.running)
        fake.controller.revoke("s2")
        assertNull(fake.controller.state.value)
        fake.gate!!.complete(Unit)
        advanceUntilIdle()
        assertNull(fake.controller.state.value)
        assertEquals(listOf(100), fake.chunks.map { it.size })
        // The chunk on its way when the account went is not recorded for the new one.
        assertTrue(fake.confirmed.isEmpty())
        assertFalse(fake.controller.resume())
    }

    @Test fun dismissForgetsOnlyABatchThatIsOver() = runTest {
        val fake = Fake(this)
        fake.gate = CompletableDeferred()
        fake.controller.start(target, songs, "s1")
        runCurrent()
        fake.controller.dismiss()
        assertTrue(fake.controller.running)
        fake.gate!!.complete(Unit)
        advanceUntilIdle()
        fake.controller.dismiss()
        assertNull(fake.controller.state.value)
    }
}
