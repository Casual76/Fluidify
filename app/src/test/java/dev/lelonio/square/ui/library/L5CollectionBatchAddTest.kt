package dev.lelonio.square.ui.library

import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.nativecore.NativeBridge
import kotlinx.coroutines.CancellationException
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
            write = { _, chunk, _, _ ->
                gate?.await()
                chunks += chunk
                if (failOnChunk == chunks.size) throw Partial(failAfter)
                chunk.size
            },
            ended = { failure, _, _ -> ChunkEnd((failure as? Partial)?.added ?: 0) },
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
        fake.controller.watched = songs
        assertTrue(fake.controller.start(target, songs, "s1"))
        fake.controller.watched = null // the sheet is closed: nothing is cancelled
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

    /**
     * A playlist, and the engine's own promises about it (native/src/playlists.rs): a chunk is sent once, one nobody
     * answered for comes back with a mark, and with the mark it is looked for before anything is sent.
     */
    private class Playlist(scope: TestScope) {
        val rows = mutableListOf("spotify:track:before")
        val sends = mutableListOf<List<String>>()
        val marks = mutableListOf<String?>()
        /** What happens to the next chunk; an ordinary one when there is nothing here. */
        val next = ArrayDeque<(List<String>) -> Int>()
        fun put(chunk: List<String>): Int { sends += chunk; rows += chunk; return chunk.size }
        fun lost(added: Int, what: String): Nothing =
            throw checkNotNull(NativeBridge.PartialAdd.from(IllegalStateException("added:$added:$what")))
        val controller = CollectionBatchController(
            scope = scope,
            write = { _, chunk, _, mark ->
                marks += mark
                val here = mark?.substringBefore('-')?.toInt()
                when {
                    next.isNotEmpty() -> next.removeFirst()(chunk)
                    here != null && rows.drop(here).take(chunk.size) == chunk -> chunk.size // already there
                    else -> put(chunk)
                }
            },
            ended = ::chunkEnd,
            confirm = { _, _ -> },
            describe = { _, batch -> "${batch.added} of ${batch.total}" },
        )
    }

    /** 150 songs, the first hundred taken and the answer lost, «Continue»: there were 250. */
    @Test fun continueAfterALostAnswerDoesNotSendTheSameSongsTwice() = runTest {
        val spotify = Playlist(this)
        val album = songs.take(150)
        spotify.next.addLast { chunk -> spotify.put(chunk); spotify.lost(0, "doubt:1-00ff:the playlist change took longer than 30 s") }
        spotify.controller.start(target, album, "s1")
        advanceUntilIdle()
        val stopped = spotify.controller.state.value!!
        assertEquals("nobody knows yet", 0, stopped.added)
        assertTrue(stopped.inDoubt && stopped.resumable)

        // The connection is not back yet: nothing is sent, and the doubt is still the same one.
        spotify.next.addLast { throw CollectionWriteLease.NotSent(IllegalStateException("no network")) }
        assertTrue(spotify.controller.resume())
        advanceUntilIdle()
        assertTrue(spotify.controller.state.value!!.let { it.inDoubt && it.resumable })

        assertTrue(spotify.controller.resume())
        advanceUntilIdle()
        assertEquals(listOf(null, "1-00ff", "1-00ff", null), spotify.marks)
        assertEquals(listOf("spotify:track:before") + album, spotify.rows)
        assertEquals(listOf(100, 50), spotify.sends.map { it.size })
        val end = spotify.controller.state.value!!
        assertTrue(end.finished)
        assertFalse(end.inDoubt)
    }

    /** The same, when the songs never got there: then «Continue» does send them. */
    @Test fun continueAfterARequestThatNeverArrivedSendsIt() = runTest {
        val spotify = Playlist(this)
        spotify.next.addLast { spotify.lost(0, "doubt:1-00ff:connection reset") }
        spotify.controller.start(target, songs.take(3), "s1")
        advanceUntilIdle()
        spotify.controller.resume()
        advanceUntilIdle()
        assertEquals(listOf("spotify:track:before") + songs.take(3), spotify.rows)
    }

    /** The playlist was changed by somebody else meanwhile, and there is no telling: it stops there for good. */
    @Test fun whatCannotBeToldIsNotSentAgain() = runTest {
        val spotify = Playlist(this)
        spotify.next.addLast { spotify.lost(0, "doubt:1-00ff:connection reset") }
        spotify.next.addLast { spotify.lost(0, "the playlist has changed too much to tell whether the songs went in") }
        spotify.controller.start(target, songs.take(3), "s1")
        advanceUntilIdle()
        spotify.controller.resume()
        advanceUntilIdle()
        val end = spotify.controller.state.value!!
        assertTrue(end.inDoubt)
        assertFalse(end.resumable)
        assertFalse(spotify.controller.resume())
        assertTrue(spotify.sends.isEmpty())
    }

    /** A hundred in, fifty in doubt, and the playlist tapped again in place of «Continue»: all of it went out from the start. */
    @Test fun theSameDestinationTappedAgainIsAContinue() = runTest {
        val spotify = Playlist(this)
        val album = songs.take(150)
        spotify.next.addLast { chunk -> spotify.put(chunk) }
        spotify.next.addLast { chunk -> spotify.put(chunk); spotify.lost(0, "doubt:101-00ff:timed out") }
        spotify.controller.start(target, album, "s1")
        advanceUntilIdle()
        assertEquals(100, spotify.controller.state.value!!.added)
        // Closed and opened again in between, it is still that one.
        spotify.controller.dismiss()
        assertTrue(spotify.controller.start(target.copy(name = "Renamed"), album.toList(), "s1"))
        advanceUntilIdle()
        assertEquals("nothing is there twice", listOf("spotify:track:before") + album, spotify.rows)
        assertTrue(spotify.controller.state.value!!.finished)

        // Once it is all in, asked for again it is a new copy, and that is the listener's to choose.
        spotify.controller.start(target, album, "s1")
        advanceUntilIdle()
        assertEquals(1 + 300, spotify.rows.size)
    }

    /** P stopped after a hundred, then Q, then P again: it was the last copy that was remembered, and P got 250. */
    @Test fun aCopyIntoAnotherPlaylistDoesNotMakeTheFirstOneForgotten() = runTest {
        val album = songs.take(150)
        val rows = mutableMapOf<String, List<String>>()
        lateinit var controller: CollectionBatchController
        var stopping = true
        controller = CollectionBatchController(
            scope = this,
            write = { list, chunk, _, _ ->
                rows[list] = rows[list].orEmpty() + chunk
                if (stopping) { stopping = false; controller.stop() }
                chunk.size
            },
            ended = ::chunkEnd, confirm = { _, _ -> }, describe = { _, batch -> "${batch.added} of ${batch.total}" },
        )
        val other = CatalogPlaylist("spotify:playlist:Q", "Q")
        controller.start(target, album, "s1")
        advanceUntilIdle()
        val stopped = controller.state.value!!
        assertTrue(stopped.stopped && stopped.added == 100)
        controller.start(other, album, "s1")
        advanceUntilIdle()
        assertEquals(album, rows[other.uri])
        controller.dismiss()
        assertTrue(controller.start(target, album, "s1"))
        advanceUntilIdle()
        assertEquals(album, rows[target.uri])
        assertTrue(controller.state.value!!.finished)
        // All in by now: a «Try again» left on the screen from before has nothing to carry on with.
        assertFalse(controller.resume(stopped))
        advanceUntilIdle()
        assertEquals(album, rows[target.uri])
    }

    /** «Try again» is of the copy it was said of, whatever was copied since. */
    @Test fun tryingAgainIsForTheCopyThatFailed() = runTest {
        val spotify = Playlist(this)
        val (one, two) = songs.take(3) to songs.drop(3).take(3)
        spotify.next.addLast { spotify.lost(0, "refused: 500 songs") }
        spotify.controller.start(target, one, "s1")
        advanceUntilIdle()
        val failed = spotify.controller.state.value!!
        spotify.controller.watched = two
        assertFalse("the sheet of the other songs does not say it", spotify.controller.seen(failed))
        spotify.controller.start(target, two, "s1")
        advanceUntilIdle()
        assertTrue(spotify.controller.seen(spotify.controller.state.value!!))
        assertTrue(spotify.controller.resume(failed))
        advanceUntilIdle()
        assertEquals(listOf("spotify:track:before") + two + one, spotify.rows)
    }

    /** Where it cannot be told how far it got nothing is sent until the listener asks for all of it again, closed sheet or not. */
    @Test fun aBatchNobodyCanTellAboutDoesNotStartOverByItself() = runTest {
        val spotify = Playlist(this)
        spotify.next.addLast { spotify.lost(0, "the playlist has changed since") }
        spotify.controller.start(target, songs.take(3), "s1")
        advanceUntilIdle()
        assertFalse(spotify.controller.start(target, songs.take(3), "s1"))
        // Other songs, or another playlist, are another matter.
        assertTrue(spotify.controller.start(target, songs.take(2), "s1"))
        advanceUntilIdle()
        assertEquals(listOf(2), spotify.sends.map { it.size })
        assertFalse("that one is all in: there is nothing to start over", spotify.controller.restart())
        spotify.controller.dismiss()

        assertFalse(spotify.controller.start(target, songs.take(3), "s1"))
        assertEquals(1, spotify.sends.size)
        assertTrue("and it says why", spotify.controller.state.value!!.lost)
        assertFalse(spotify.controller.resume())
        assertTrue(spotify.controller.restart())
        advanceUntilIdle()
        assertEquals(songs.take(3), spotify.sends.last())
        assertTrue(spotify.controller.state.value!!.finished)
    }

    /** The account or the connection going away is a cancellation too: «Stopped», with a hundred songs already in. */
    @Test fun onlyTheListenersOwnStopIsAStop() = runTest {
        val spotify = Playlist(this)
        spotify.next.addLast { throw CancellationException("Spotify local account changed or online authority absent") }
        spotify.controller.start(target, songs.take(3), "s1")
        advanceUntilIdle()
        val end = spotify.controller.state.value!!
        assertFalse(end.stopped)
        assertEquals("0 of 3", end.error)

        val stopping = Playlist(this)
        stopping.next.addLast { chunk ->
            stopping.controller.stop()
            stopping.put(chunk)
            stopping.lost(0, "doubt:1-00ff:connection reset")
        }
        stopping.controller.start(target, songs.take(150), "s1")
        advanceUntilIdle()
        val both = stopping.controller.state.value!!
        assertFalse("stopped, and with songs nobody knows about: that is what has to be said", both.stopped)
        assertTrue(both.inDoubt && both.resumable)
    }

    @Test fun whatAFailureSaysOfAChunk() {
        val playlist = target.uri
        fun native(message: String) = checkNotNull(NativeBridge.PartialAdd.from(IllegalStateException(message)))
        assertEquals(ChunkEnd(0), chunkEnd(native("added:0:unsent: no session"), playlist, null))
        assertEquals(ChunkEnd(100), chunkEnd(native("added:100:refused: 403"), playlist, null))
        assertEquals(ChunkEnd(100, inDoubt = true, mark = "600-0a"), chunkEnd(native("added:100:doubt:600-0a:timed out"), playlist, null))
        // Anything the engine does not vouch for: a panic, or a message nobody has thought of.
        assertEquals(ChunkEnd(0, inDoubt = true), chunkEnd(IllegalStateException("AddTracksToPlaylist failed"), playlist, "1-00"))
        // The doubt of before stays until somebody looks, and goes when Spotify has said no after looking.
        assertEquals(ChunkEnd(0, inDoubt = true, mark = "1-00"), chunkEnd(native("added:0:unsent: no session"), playlist, "1-00"))
        assertEquals(ChunkEnd(0), chunkEnd(native("added:0:refused: 403"), playlist, "1-00"))
        // Liked Songs hold a song once, so sending it again is no harm.
        assertEquals(ChunkEnd(100), chunkEnd(native("added:100:the collection took longer than 30 s"), "spotify:user:a:collection", null))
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
        assertFalse(fake.controller.restart())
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
