package dev.lelonio.square.ui.playlist

import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.collectionQueueTracks
import dev.lelonio.square.ui.requests.RequestOwnership
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

/** Prepared, NOT EXECUTED. Real receipt consumer and UI states, synthetic authority/service only. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class PlaylistEditsTest {
    private val a = CatalogPlaylist("spotify:playlist:a", "Original A")
    private val b = CatalogPlaylist("spotify:playlist:b", "Original B")
    private val c = CatalogPlaylist("spotify:playlist:c", "Created C")
    private val first = CatalogTrack("spotify:track:t", "Track", "Artist", addedAt = "2024-01-01T00:00:00Z")
    private val second = first.copy(addedAt = "2025-01-01T00:00:00Z")

    private data class Call(val operation: String, val uri: String, val name: String = "", val index: Int = -1,
        val copy: SongCopy? = null) {
        val result = CompletableDeferred<CatalogPlaylist?>()
        fun success(playlist: CatalogPlaylist? = null) { result.complete(playlist) }
        fun fail(message: String = "Synthetic unconfirmed write") { result.completeExceptionally(IOException(message)) }
    }
    private class Service : PlaylistEditService {
        val calls = mutableListOf<Call>()
        /** The songs of the playlist a removal finds: those of the page, unless a test has it changed by somebody else. */
        var listed: () -> List<String> = { emptyList() }
        // Deliberately non-cooperative, so cancelling/losing authority must still fence the receipt.
        private suspend fun call(call: Call): CatalogPlaylist? {
            calls += call
            return withContext(NonCancellable) { call.result.await() }
        }
        override suspend fun create(name: String) = checkNotNull(call(Call("create", "", name)))
        override suspend fun rename(uri: String, name: String) { call(Call("rename", uri, name)) }
        override suspend fun delete(uri: String) { call(Call("delete", uri)) }
        override suspend fun remove(uri: String, trackUri: String, copy: SongCopy) =
            listed().also { call(Call("remove", uri, trackUri, copy.number, copy)) }
    }

    private inner class Harness(val account: AccountLocalDataFixture, scope: CoroutineScope) {
        val library = MutableStateFlow<MainViewModel.UiState>(MainViewModel.UiState.Ready("Account", listOf(a, b)))
        val detail = MutableStateFlow(MainViewModel.PlaylistState(
            uri = a.uri, name = a.name, tracks = listOf(first, second), saved = true, mine = true, editable = true,
        ))
        val service = Service().also { it.listed = { detail.value.tracks.map(CatalogTrack::listed) } }
        val invalidated = mutableListOf<String>()
        val readers = RequestOwnership()
        var reloaded = 0
        /** What was left for the library to say, as it does with the connection gone: with no names, and of the open page. */
        val doubts = mutableListOf<String?>()
        var saidElsewhere = false
        val edits = PlaylistEdits(scope, account.accounts, library, detail, { service },
            invalidate = { uri, _ -> invalidated += uri },
            stopDetailRead = { readers.invalidate() }, inDoubt = { _, uri -> doubts += uri; saidElsewhere },
            // The real one opens the page again, which forgets what was being said of the one before.
            reloadDetail = { reloaded++; reopened() },
        )
        private fun reopened() { edits.detailOpened() }
        fun rows() = (library.value as MainViewModel.UiState.Ready).playlists
    }
    private suspend fun TestScope.harness(): Harness =
        Harness(AccountLocalDataFixture().also { it.connect() }, backgroundScope).also { runCurrent() }

    @Test fun failedRenameWithOpenDetailKeepsBothTitlesAndReportsOnce() = runTest {
        val h = harness()
        h.edits.rename(a.uri, "New title")
        runCurrent()
        assertEquals(a.name, h.detail.value.name)
        assertEquals(listOf(a, b), h.rows())
        h.service.calls.single().fail()
        runCurrent()
        assertEquals(a.name, h.detail.value.name)
        assertEquals(listOf(a, b), h.rows())
        assertEquals(PlaylistEditFeedback.Operation.RENAME, h.edits.feedback.value.single().operation)
        assertEquals(PlaylistEditFeedback.Reason.UNCONFIRMED, h.edits.feedback.value.single().reason)
        h.edits.dismiss(h.edits.feedback.value.single().id)
        runCurrent()
        assertTrue(h.edits.feedback.value.isEmpty())
        assertEquals(1, h.service.calls.size)
        assertEquals(listOf(a.uri, a.uri), h.invalidated)
    }

    @Test fun reversedFailuresAndSuccessesOnDifferentPlaylistsPreserveConfirmedEdits() = runTest {
        val h = harness()
        h.edits.rename(a.uri, "Rejected A")
        h.edits.rename(b.uri, "Confirmed B")
        runCurrent()
        h.service.calls[1].success()
        runCurrent()
        h.service.calls[0].fail()
        runCurrent()
        assertEquals(listOf(a, b.copy(name = "Confirmed B")), h.rows())
        assertEquals(a.name, h.detail.value.name)
        assertEquals(a.name, h.edits.feedback.value.single().name)
    }

    @Test fun samePlaylistWritesAreFifoAndSupersededFailureDoesNotCoverNewRequest() = runTest {
        val h = harness()
        h.edits.rename(a.uri, "First")
        runCurrent()
        h.edits.rename(a.uri, "Second")
        runCurrent()
        assertEquals(1, h.service.calls.size)
        h.service.calls[0].fail()
        runCurrent()
        assertEquals(2, h.service.calls.size)
        assertTrue(h.edits.feedback.value.isEmpty())
        h.service.calls[1].success()
        runCurrent()
        assertEquals("Second", h.rows().first().name)
        assertEquals("Second", h.detail.value.name)
    }

    @Test fun secondRenameFailureRetainsFirstConfirmedName() = runTest {
        val h = harness()
        h.edits.rename(a.uri, "Confirmed")
        runCurrent()
        h.edits.rename(a.uri, "Rejected")
        h.service.calls.single().success()
        runCurrent()
        h.service.calls[1].fail()
        runCurrent()
        assertEquals("Confirmed", h.detail.value.name)
        assertEquals("Confirmed", h.rows().first().name)
        assertEquals(1, h.edits.feedback.value.size)
    }

    @Test fun failedDeleteCannotUndoConcurrentCreateOrRename() = runTest {
        val h = harness()
        h.edits.delete(a.uri)
        h.edits.create(c.name)
        h.edits.rename(b.uri, "Changed B")
        runCurrent()
        h.service.calls[1].success(c)
        h.service.calls[2].success()
        runCurrent()
        h.service.calls[0].fail()
        runCurrent()
        assertEquals(listOf(c, a, b.copy(name = "Changed B")), h.rows())
        assertEquals(true, h.detail.value.saved)
        assertEquals(PlaylistEditFeedback.Operation.DELETE, h.edits.feedback.value.single().operation)
    }

    @Test fun failedCreateAndRemovalKeepRowsAndGiveSeparateFeedback() = runTest {
        val h = harness()
        val tracks = h.detail.value.tracks
        h.edits.create("  New  ")
        h.edits.remove(second, 1)
        runCurrent()
        assertEquals("New", h.service.calls[0].name)
        assertSame(tracks, h.detail.value.tracks)
        assertEquals(1, h.service.calls[1].index)
        h.service.calls.forEach { it.fail() }
        runCurrent()
        assertEquals(listOf(a, b), h.rows())
        assertSame(tracks, h.detail.value.tracks)
        assertEquals(setOf(PlaylistEditFeedback.Operation.CREATE, PlaylistEditFeedback.Operation.REMOVE),
            h.edits.feedback.value.map { it.operation }.toSet())
        assertEquals(2, h.service.calls.size)
    }

    @Test fun successfulRemovalDeletesOnlySelectedDuplicateAndFencesEarlierReader() = runTest {
        val h = harness()
        val reader = h.readers.begin()
        h.edits.remove(second, 1)
        runCurrent()
        assertFalse(reader.isCurrent())
        h.service.calls.single().success()
        runCurrent()
        assertEquals(listOf(first), h.detail.value.tracks)
        assertTrue(h.edits.feedback.value.isEmpty())
    }

    @Test fun duplicateWithoutPositionAndWrongPositionNeverFallBackToFirstUri() = runTest {
        val h = harness()
        h.edits.remove(second, -1)
        runCurrent()
        assertTrue(h.service.calls.isEmpty())
        assertEquals(PlaylistEditFeedback.Reason.SELECTION_CHANGED, h.edits.feedback.value.single().reason)
        h.edits.remove(second, 8)
        runCurrent()
        assertTrue(h.service.calls.isEmpty())
        assertEquals(listOf(first, second), h.detail.value.tracks)
    }

    /** Both copies, one tap after the other: by its turn the second one is the only one, and that is what is asked for. */
    @Test fun aRemovalWaitingForAnotherIsOfTheCopyThatIsLeft() = runTest {
        val h = harness()
        h.edits.remove(first, 0)
        h.edits.remove(second, 1)
        runCurrent()
        assertEquals(SongCopy(0, of = 2, FirstAdded, listOf(second.uri to SecondAdded)), h.service.calls.single().copy)
        h.service.calls.single().success()
        runCurrent()
        assertEquals(listOf(second), h.detail.value.tracks)
        assertEquals(2, h.service.calls.size)
        assertEquals(SongCopy(0, of = 1, SecondAdded, emptyList()), h.service.calls[1].copy)
        h.service.calls[1].success()
        runCurrent()
        assertTrue(h.detail.value.tracks.isEmpty())
        assertTrue(h.edits.feedback.value.isEmpty())
        assertEquals(0, h.reloaded)
    }

    /**
     * [A, B, A], where the two As are one object, as a page read from the engine has them. The first is asked out, and
     * asked out again before Spotify answers, its row still being there: the second request took the other A.
     */
    @Test fun theSameRowAskedOutTwiceIsAskedOnce() = runTest {
        val h = harness()
        val b = first.copy(uri = "spotify:track:b")
        h.detail.value = h.detail.value.copy(tracks = listOf(first, b, first))
        h.edits.remove(first, 0)
        runCurrent()
        assertEquals(listOf(0), h.edits.removals.value.map { it.index })
        h.edits.remove(first, 0)
        runCurrent()
        h.service.calls.single().success()
        runCurrent()
        assertEquals("only the one that was touched", 1, h.service.calls.size)
        assertEquals(listOf(b, first), h.detail.value.tracks)
        assertTrue(h.edits.removals.value.isEmpty())
        assertTrue(h.edits.feedback.value.isEmpty())

        // The other one can be asked for by itself, and its row is then the one that waits.
        h.edits.remove(b, 0)
        h.edits.remove(first, 1)
        runCurrent()
        h.service.calls[1].success()
        runCurrent()
        assertEquals(listOf(0), h.edits.removals.value.map { it.index })
        assertEquals(1, h.service.calls[2].copy?.of)
        h.service.calls[2].fail()
        runCurrent()
        assertEquals(listOf(first), h.detail.value.tracks)
        assertTrue("and no row waits for ever", h.edits.removals.value.isEmpty())
    }

    /**
     * The page is a copy of last week, its reading stopped by the removal: a song put in since is not on it, and «Add all»
     * copied what there was as if it were the playlist.
     */
    @Test fun aPageThatIsNotThePlaylistIsReadAgainOnceTheSongIsOut() = runTest {
        val h = harness()
        h.service.listed = { listOf(first.uri, second.uri, "spotify:track:new") }
        h.edits.remove(first, 0)
        runCurrent()
        h.service.calls.single().success()
        runCurrent()
        assertEquals(listOf(second), h.detail.value.tracks)
        assertEquals(1, h.reloaded)
        assertTrue(h.detail.value.incomplete)
        assertNull("not all of it, and nobody copies it as if it were", h.detail.value.collectionQueueTracks())
        assertTrue("the song did come out, and nothing is said", h.edits.feedback.value.isEmpty())

        // That reading is stopped by the next removal: the page is still not the playlist, whatever is known of it.
        h.edits.remove(second, 0)
        runCurrent()
        h.service.calls[1].success()
        runCurrent()
        assertEquals(2, h.reloaded)
    }

    /** Songs that are never on the page, for they are not to be had here, do not have it read again at every removal. */
    @Test fun whatThePageLeavesOutDoesNotMakeItAnOldOne() = runTest {
        val h = harness()
        val third = first.copy(uri = "spotify:track:c", addedAt = null)
        h.detail.value = h.detail.value.copy(tracks = listOf(first, second, third))
        h.edits.leftOut(a.uri, listOf("spotify:track:grey"))
        h.service.listed = { listOf("spotify:track:grey") + h.detail.value.tracks.map { it.uri } }
        h.edits.remove(first, 0)
        runCurrent()
        h.service.calls[0].success()
        runCurrent()
        assertEquals(0, h.reloaded)
        assertNotNull(h.detail.value.collectionQueueTracks())
        // One that nobody had said is looked at once, and then it is known too.
        h.service.listed = { listOf("spotify:track:grey", "spotify:track:untitled") + h.detail.value.tracks.map { it.uri } }
        h.edits.remove(second, 0)
        runCurrent()
        h.service.calls[1].success()
        runCurrent()
        assertEquals(1, h.reloaded)
        h.detail.value = h.detail.value.copy(incomplete = false) // read again, and it still has no name
        h.edits.remove(third, 0)
        runCurrent()
        h.service.calls[2].success()
        runCurrent()
        assertEquals(1, h.reloaded)
    }

    /**
     * A, B and C, where Spotify could not name B: it is on the phone, and on the page. Taken out of the playlist from a
     * PC, it stayed there to be played and copied, for it had been put down among those that are never on the page.
     */
    @Test fun aRowThePlaylistHasNoMoreMakesThePageAnOldOne() = runTest {
        for (saidToBeOut in listOf(false, true)) {
            val h = harness()
            val (one, two, three) = listOf("one", "two", "three").map { first.copy(uri = "spotify:track:$it") }
            h.detail.value = h.detail.value.copy(tracks = listOf(one, two, three))
            // An earlier reading, away from the phone's own copy, did leave it out.
            if (saidToBeOut) h.edits.leftOut(a.uri, listOf(two.uri))
            h.service.listed = { listOf(one.uri, three.uri) }
            h.edits.remove(one, 0)
            runCurrent()
            h.service.calls.single().success()
            runCurrent()
            assertEquals("$saidToBeOut", 1, h.reloaded)
            assertNull("$saidToBeOut", h.detail.value.collectionQueueTracks())
        }
    }

    /** What an earlier reading left out can be had by now: the page that shows it is held to it like any other song. */
    @Test fun whatWasLeftOutIsWhatTheLastReadingSays() = runTest {
        for (whole in listOf(false, true)) {
            val h = harness()
            val (one, two, three) = listOf("one", "two", "three").map { first.copy(uri = "spotify:track:$it") }
            h.detail.value = h.detail.value.copy(tracks = listOf(one, two, three))
            h.edits.leftOut(a.uri, listOf(two.uri))
            h.edits.leftOut(a.uri, emptyList(), shown = h.detail.value.tracks, all = whole)
            // Another copy of it, put in since.
            h.service.listed = { listOf(one.uri, two.uri, three.uri, two.uri) }
            h.edits.remove(one, 0)
            runCurrent()
            h.service.calls.single().success()
            runCurrent()
            assertEquals("whole=$whole", 1, h.reloaded)
        }
    }

    @Test fun aPageAndItsPlaylistAreHeldOneAgainstTheOther() {
        val (x, y, z) = listOf("x", "y", "z").map { first.copy(uri = it) }
        assertEquals(emptySet<String>(), apart(listOf("x", "y", "x"), listOf(x, y, x)))
        assertEquals(setOf("new"), apart(listOf("x", "new", "y"), listOf(x, y)))
        assertEquals("gone since", setOf("z"), apart(listOf("x", "y"), listOf(x, z, y)))
        assertEquals("one more copy of it", setOf("x"), apart(listOf("x", "y", "x"), listOf(x, y)))
        assertNull("the same songs in another order", apart(listOf("y", "x"), listOf(x, y)))
        assertEquals(emptySet<String>(), apart(listOf("original"), listOf(x.copy(listedAs = "original"))))
    }

    /**
     * The playlist has A, and the page plays X, the copy of it licensed here. X was asked out: it was never in the list,
     * or it was another song that somebody had put there meanwhile.
     */
    @Test fun aSongShownUnderAnotherAddressIsAskedOutUnderItsOwn() = runTest {
        val h = harness()
        val shown = first.copy(uri = "spotify:track:licensed", listedAs = "spotify:track:original")
        val real = second.copy(uri = "spotify:track:licensed")
        h.detail.value = h.detail.value.copy(tracks = listOf(real, shown))
        h.edits.remove(shown, 1)
        runCurrent()
        val call = h.service.calls.single()
        assertEquals("spotify:track:original", call.name)
        assertEquals("the only copy of that one", SongCopy(0, of = 1, FirstAdded, listOf(real.uri to SecondAdded)), call.copy)
        call.success()
        runCurrent()
        assertEquals(listOf(real), h.detail.value.tracks)
        assertEquals(0, h.reloaded)
    }

    /**
     * Another playlist is open by the time the answer is lost with the connection. It was said that «the change» would be
     * looked at again when it is back, with no names, and the playlist looked at was the open one.
     */
    @Test fun aDoubtIsSaidByNameAndNotLeftToTheOpenPage() = runTest {
        val h = harness().also { it.saidElsewhere = true }
        h.edits.remove(second, 1)
        runCurrent()
        h.goTo()
        connectionGoes(h)
        h.service.calls.single().fail("the playlist change took longer than 30 s")
        runCurrent()
        val said = h.edits.feedback.value.single()
        assertEquals(PlaylistEditFeedback.Reason.UNCONFIRMED, said.reason)
        assertEquals(second.name to a.name, said.name to said.place)
        assertEquals(emptyList<String?>(), h.doubts)
        assertEquals(0, h.reloaded)
    }

    private fun Harness.goTo(): MainViewModel.PlaylistState {
        edits.detailOpened()
        return MainViewModel.PlaylistState(uri = b.uri, name = b.name, tracks = listOf(first)).also { detail.value = it }
    }

    /** It says of which song and which playlist, since that page is gone; and the one open now is not touched. */
    @Test fun aRemovalThatFailsIsSaidOnAnotherPageToo() = runTest {
        val h = harness()
        h.edits.remove(second, 1)
        runCurrent()
        val newPage = h.goTo()
        h.edits.rename(a.uri, "Asked for next") // and this does not hide it either
        h.service.calls.single().fail()
        runCurrent()
        assertEquals(newPage, h.detail.value)
        assertEquals(0, h.reloaded)
        val said = h.edits.feedback.value.single()
        assertEquals(PlaylistEditFeedback.Operation.REMOVE to PlaylistEditFeedback.Reason.UNCONFIRMED, said.operation to said.reason)
        assertEquals(second.name to a.name, said.name to said.place)
        h.goTo()
        assertEquals("until it is read", listOf(said), h.edits.feedback.value)
        h.edits.dismiss(said.id)
        assertTrue(h.edits.feedback.value.isEmpty())
    }

    /** Asked for while another change of that playlist is on its way, and the page left before its turn. */
    @Test fun leavingThePageDoesNotStopARemoval() = runTest {
        val h = harness()
        h.edits.rename(a.uri, "Slow")
        h.edits.remove(second, 1)
        runCurrent()
        assertEquals(1, h.service.calls.size)
        val newPage = h.goTo()
        h.service.calls.single().success()
        runCurrent()
        assertEquals("remove", h.service.calls[1].operation)
        assertEquals(1, h.service.calls[1].copy?.number)
        h.service.calls[1].success()
        runCurrent()
        assertEquals(newPage, h.detail.value)
        assertTrue(h.edits.feedback.value.isEmpty())
    }

    private fun TestScope.connectionGoes(h: Harness) {
        h.account.nativeReady = false
        h.account.accounts.capture()
        runCurrent()
    }

    /** The engine reads the playlist first: the connection that goes there is a song still in it, and is said. */
    @Test fun theConnectionGoingDuringTheReadingIsSaid() = runTest {
        for (left in listOf(false, true)) {
            val h = harness()
            h.edits.remove(second, 1)
            runCurrent()
            if (left) h.goTo()
            connectionGoes(h)
            h.service.calls.single().fail("unsent: playlist read failed: no network")
            runCurrent()
            assertEquals("left: $left", PlaylistEditFeedback.Reason.UNAVAILABLE, h.edits.feedback.value.single().reason)
            assertEquals("the page's own reading starts again", if (left) 0 else 1, h.reloaded)
        }
    }

    @Test fun theConnectionGoingBeforeItsTurnIsSaidAndNothingIsSent() = runTest {
        val h = harness()
        h.edits.rename(a.uri, "Slow")
        h.edits.remove(second, 1)
        runCurrent()
        connectionGoes(h)
        h.service.calls.single().success()
        runCurrent()
        assertEquals(1, h.service.calls.size)
        assertEquals(PlaylistEditFeedback.Operation.REMOVE, h.edits.feedback.value.single().operation)
        assertEquals(PlaylistEditFeedback.Reason.UNAVAILABLE, h.edits.feedback.value.single().reason)
    }

    @Test fun whoeverSignsInNextIsNotToldOfIt() = runTest {
        val h = harness()
        h.edits.remove(second, 1)
        runCurrent()
        h.account.connect("account-b")
        runCurrent()
        h.service.calls.single().fail()
        runCurrent()
        assertTrue(h.edits.feedback.value.isEmpty())
    }

    /** The removal stops the page's own reading; when it comes to nothing the reading has to start again. */
    @Test fun aRefusedRemovalGivesThePageItsReadingBack() = runTest {
        val h = harness()
        val reader = h.readers.begin()
        h.edits.remove(second, 1)
        runCurrent()
        assertFalse(reader.isCurrent())
        h.service.calls.single().fail("changed: the playlist is not what the page shows")
        runCurrent()
        assertEquals(1, h.reloaded)
    }

    @Test fun lateRenameFailureAfterLeavingDetailDoesNotShowAlert() = runTest {
        val h = harness()
        h.edits.rename(a.uri, "New")
        runCurrent()
        h.edits.destinationChanged()
        h.service.calls.single().fail()
        runCurrent()
        assertEquals(listOf(a, b), h.rows())
        assertEquals(a.name, h.detail.value.name)
        assertTrue(h.edits.feedback.value.isEmpty())
    }

    @Test fun sameUriReopenedCannotInheritOldRemovalMenu() = runTest {
        val h = harness()
        val oldAction = h.edits.removalAction(h.detail.value, second, 1)
        h.edits.detailOpened() // same URI and the very same cached track objects
        oldAction()
        runCurrent()
        assertTrue(h.service.calls.isEmpty())
        assertEquals(listOf(first, second), h.detail.value.tracks)
    }

    @Test fun oldAccountSuccessFailureAndQueuedWritesCannotPublishIntoNewAccount() = runTest {
        val h = harness()
        h.edits.create(c.name)
        h.edits.rename(a.uri, "Old rename")
        runCurrent()
        h.edits.delete(a.uri) // waits for the old rename's mutex
        runCurrent()
        h.account.connect("account-b")
        val newRows = listOf(b.copy(name = "Account B"))
        val newPage = MainViewModel.PlaylistState(uri = a.uri, name = "Account B page")
        h.library.value = MainViewModel.UiState.Ready("B", newRows)
        h.detail.value = newPage
        runCurrent()
        h.service.calls[0].success(c)
        h.service.calls[1].fail()
        runCurrent()
        assertEquals(newRows, h.rows())
        assertEquals(newPage, h.detail.value)
        assertEquals(2, h.service.calls.size)
        assertTrue(h.edits.feedback.value.isEmpty())
    }

    @Test fun returningToSameAccountStillRejectsOldAuthorityReceipt() = runTest {
        val h = harness()
        h.edits.rename(a.uri, "Stale")
        runCurrent()
        h.account.connect("account-b")
        h.account.connect("account-a")
        runCurrent()
        h.service.calls.single().success()
        runCurrent()
        assertEquals(a.name, h.detail.value.name)
        assertEquals(listOf(a, b), h.rows())
        assertTrue(h.edits.feedback.value.isEmpty())
    }

    @Test fun localOnlyAuthorityCannotDispatchAndAlreadyQueuedAlertClearsOnRevocation() = runTest {
        val h = harness()
        h.edits.create(c.name)
        runCurrent()
        h.service.calls.single().fail()
        runCurrent()
        assertEquals(1, h.edits.feedback.value.size)
        h.account.history = h.account.history!!.copy(generation = 99)
        h.account.accounts.historyChanged()
        runCurrent()
        assertTrue(h.edits.feedback.value.isEmpty())
        h.edits.rename(a.uri, "Denied")
        runCurrent()
        assertEquals(1, h.service.calls.size)
        assertEquals(PlaylistEditFeedback.Reason.UNAVAILABLE, h.edits.feedback.value.single().reason)
    }

    @Test fun cancellationOfEveryWriteIsNotAServiceFailureOrAutomaticRetry() = runTest {
        for (operation in PlaylistEditFeedback.Operation.entries) {
            val h = harness()
            val job = when (operation) {
                PlaylistEditFeedback.Operation.CREATE -> h.edits.create(c.name)
                PlaylistEditFeedback.Operation.RENAME -> h.edits.rename(a.uri, "Cancelled")
                PlaylistEditFeedback.Operation.DELETE -> h.edits.delete(a.uri)
                PlaylistEditFeedback.Operation.REMOVE -> h.edits.remove(second, 1)
            }
            runCurrent()
            job.cancel()
            h.service.calls.single().success(c)
            runCurrent()
            assertTrue(job.isCancelled)
            assertTrue(h.edits.feedback.value.isEmpty())
            assertEquals(1, h.service.calls.size)
            assertEquals(listOf(a, b), h.rows())
            assertEquals(listOf(first, second), h.detail.value.tracks)
            assertEquals(a.name, h.detail.value.name)
        }
    }

    @Test fun serviceCancellationExceptionIsPropagatedWithoutFeedback() = runTest {
        val h = harness()
        val job = h.edits.delete(a.uri)
        runCurrent()
        h.service.calls.single().result.completeExceptionally(CancellationException("Synthetic cancellation"))
        runCurrent()
        assertTrue(job.isCancelled)
        assertTrue(h.edits.feedback.value.isEmpty())
        assertEquals(listOf(a, b), h.rows())
    }

    @Test fun cancelledNonCooperativeWriterReturningIoFailureStillHasNoServiceAlert() = runTest {
        val h = harness()
        val job = h.edits.rename(a.uri, "Cancelled")
        runCurrent()
        job.cancel()
        h.service.calls.single().fail()
        runCurrent()
        assertTrue(job.isCancelled)
        assertTrue(h.edits.feedback.value.isEmpty())
        assertEquals(a.name, h.detail.value.name)
        assertEquals(listOf(a, b), h.rows())
    }

    @Test fun earlierLibraryAndDetailReadsCannotEraseNewerConfirmedReceipts() = runTest {
        val h = harness()
        val readVersion = h.edits.readVersion()
        val oldPage = h.detail.value
        h.edits.rename(a.uri, "Confirmed A")
        h.edits.delete(b.uri)
        h.edits.create(c.name)
        runCurrent()
        h.service.calls[2].success(c)
        h.service.calls[1].success()
        h.service.calls[0].success()
        runCurrent()
        assertEquals(listOf(c, a.copy(name = "Confirmed A")), h.edits.mergeLibraryRead(listOf(a, b), readVersion))
        assertEquals("Confirmed A", h.edits.mergeDetailRead(oldPage, readVersion).name)
        assertEquals(listOf(c, a.copy(name = "Confirmed A")), h.rows())
        // A new read can observe later changes made outside the app.
        assertEquals(listOf(a), h.edits.mergeLibraryRead(listOf(a), h.edits.readVersion()))
    }

    @Test fun confirmedDeleteSynchronizesOpenDetailAndOldReadsWithoutClearingTracks() = runTest {
        val h = harness()
        val version = h.edits.readVersion()
        val old = h.detail.value
        h.edits.delete(a.uri)
        runCurrent()
        h.service.calls.single().success()
        runCurrent()
        assertEquals(listOf(b), h.rows())
        assertEquals(false, h.detail.value.saved)
        assertEquals(false, h.edits.mergeDetailRead(old, version).saved)
        assertEquals(old.tracks, h.detail.value.tracks)
    }

    @Test fun createReceiptWhileLibraryIsLoadingIsMergedIntoPendingReadOnlyOnce() = runTest {
        val h = harness()
        val version = h.edits.readVersion()
        h.library.value = MainViewModel.UiState.Loading
        h.edits.create(c.name)
        runCurrent()
        h.service.calls.single().success(c)
        runCurrent()
        assertEquals(listOf(c, a), h.edits.mergeLibraryRead(listOf(a), version))
        assertEquals(listOf(c, a), h.edits.mergeLibraryRead(listOf(c, a), version))
    }

    @Test fun laterLibraryReadKeepsBothTitlesAlignedAndBeatsOldDetailMetadata() = runTest {
        val h = harness()
        val oldVersion = h.edits.readVersion()
        val oldDetail = h.detail.value
        h.edits.rename(a.uri, "Confirmed A")
        runCurrent()
        h.service.calls.single().success()
        runCurrent()
        val readVersion = h.edits.readVersion()
        h.edits.publishLibraryRead(MainViewModel.UiState.Ready("Account", listOf(a.copy(name = "Later remote name"), b)), readVersion)
        assertEquals("Later remote name", h.rows().first().name)
        assertEquals("Later remote name", h.detail.value.name)
        assertEquals("Later remote name", h.edits.mergeDetailRead(oldDetail, oldVersion).name)
    }

    @Test fun explicitReadAfterAmbiguousDeleteUpdatesDetailMembershipWithoutRepeatingWrite() = runTest {
        val h = harness()
        val oldDetail = h.detail.value
        h.edits.delete(a.uri)
        runCurrent()
        h.service.calls.single().fail()
        runCurrent()
        assertEquals(true, h.detail.value.saved)
        val version = h.edits.readVersion()
        h.edits.publishLibraryRead(MainViewModel.UiState.Ready("Account", listOf(b)), version)
        assertEquals(false, h.detail.value.saved)
        assertEquals(false, h.edits.mergeDetailRead(oldDetail, version).saved)
        assertEquals(listOf(b), h.rows())
        assertEquals(1, h.service.calls.size)
    }

    /** The page hides rows, so a place in it is not a place in the playlist: the third of these is its fifth, or its tenth. */
    @Test fun theCopyThatWasTouchedIsSaidAndNeverItsPlaceInThePage() = runTest {
        val h = harness()
        val other = CatalogTrack("spotify:track:other", "Other", "Artist")
        h.detail.value = h.detail.value.copy(tracks = listOf(other, first, other.copy(uri = "spotify:track:third"), second))
        h.edits.remove(second, 3)
        runCurrent()
        assertEquals(SongCopy(1, of = 2, SecondAdded, listOf(first.uri to FirstAdded)), h.service.calls.single().copy)
        h.service.calls.single().success()
        runCurrent()
        assertEquals(listOf(other.uri, first.uri, "spotify:track:third"), h.detail.value.tracks.map { it.uri })
    }

    @Test fun aCopyIsCountedAmongThoseOfItsSongAlone() {
        val b = CatalogTrack("spotify:track:b", "B", "Artist")
        assertEquals(SongCopy(0, of = 1, 0L, listOf(first.uri to FirstAdded, second.uri to SecondAdded)), songCopy(listOf(first, b, second), 1))
        assertEquals(1, songCopy(listOf(first, b, second), 2)?.number)
        assertNull(songCopy(listOf(first), 1))
        assertNull(songCopy(listOf(first), -1))
    }

    /** What the engine did not send is told apart from what nobody confirmed, and either way the page is read again. */
    @Test fun aPlaylistThatIsNotThePageAnyMoreIsSaidAndReadAgain() = runTest {
        for ((message, reason) in listOf(
            "changed: the playlist is not what the page shows" to PlaylistEditFeedback.Reason.SELECTION_CHANGED,
            "missing: the song is not in the playlist" to PlaylistEditFeedback.Reason.NOT_FOUND,
            "unsent: Spotify still gives the playlist as it was" to PlaylistEditFeedback.Reason.UNCHECKED,
            "refused: Response status code: 403 Forbidden" to PlaylistEditFeedback.Reason.REFUSED,
            "the playlist change took longer than 30 s" to PlaylistEditFeedback.Reason.UNCONFIRMED,
        )) {
            val h = harness()
            h.edits.remove(second, 1)
            runCurrent()
            h.service.calls.single().fail(message)
            runCurrent()
            assertEquals(message, reason, h.edits.feedback.value.single().reason)
            assertEquals(message, 1, h.reloaded)
            assertEquals(message, listOf(first, second), h.detail.value.tracks)
            assertEquals("and nothing is sent again", 1, h.service.calls.size)
        }
    }

    /** [A, A]: the first went, and nobody said so. The same menu, still open on the old rows, took the other one out. */
    @Test fun aMenuOnTheOldRowsCannotTryAgainAfterADoubt() = runTest {
        val h = harness()
        val menu = h.edits.removalAction(h.detail.value, first, 0)
        menu()
        runCurrent()
        h.service.calls.single().fail()
        runCurrent()
        menu()
        runCurrent()
        assertEquals(1, h.service.calls.size)
        assertEquals(PlaylistEditFeedback.Reason.SELECTION_CHANGED, h.edits.feedback.value.last().reason)
    }

    /** «New playlist» for a song, another «Viaggio» meanwhile, and the first one not made: the song went into the other. */
    @Test fun whatFollowsACreationIsGivenThatPlaylistAndNoOtherOfTheSameName() = runTest {
        val h = harness()
        val followed = mutableListOf<CatalogPlaylist>()
        val fromTheWeb = CatalogPlaylist("spotify:playlist:web", "Viaggio")
        h.edits.create("Viaggio") { followed += it }
        h.edits.create("Viaggio")
        runCurrent()
        h.service.calls[1].success(fromTheWeb)
        runCurrent()
        h.service.calls[0].fail()
        runCurrent()
        assertTrue(fromTheWeb in h.rows())
        assertEquals(emptyList<CatalogPlaylist>(), followed)
        assertEquals(PlaylistEditFeedback.Operation.CREATE, h.edits.feedback.value.single().operation)

        val made = c.copy(name = "Viaggio")
        h.edits.create("Viaggio") { followed += it }
        runCurrent()
        h.service.calls[2].success(made)
        runCurrent()
        assertEquals(listOf(made), followed)
    }

    @Test fun changingItemEditPermissionAfterOpeningTheMenuBlocksTheWrite() = runTest {
        val h = harness()
        val remove = h.edits.removalAction(h.detail.value, second, 1)
        h.library.value = MainViewModel.UiState.Ready("Account", listOf(a.copy(editable = false)))
        val request = remove()
        runCurrent()
        h.service.calls.forEach { it.success() }
        request.join()
        assertTrue("can_edit_items=false must block removal", h.service.calls.isEmpty())
        assertEquals(listOf(first, second), h.detail.value.tracks)
    }

    private companion object {
        const val FirstAdded = 1_704_067_200_000L
        const val SecondAdded = 1_735_689_600_000L
    }
}
