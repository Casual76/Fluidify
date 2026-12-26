package dev.lelonio.square.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RootLikedAccountCacheTest {
    private val uri = "spotify:track:shared"
    private fun gateway() = Gateway(PathfinderKeys(ApplicationProvider.getApplicationContext<Context>()))

    @Test fun anOldListKeepsBothNewWritesAndOnlyReplacesUnchangedHearts() = runTest {
        val fixture = AccountLocalDataFixture()
        val owner = fixture.connect()
        var now = 0L
        val cache = LikedTracks(gateway(), fixture.accounts, now = { now }) { error("No lookup") }
        val added = "spotify:track:added"
        val gone = "spotify:track:gone"
        val other = "spotify:track:other"
        cache.recordConfirmed(gone, true)
        now += 120_000L
        val read = cache.beginRead(owner)
        cache.recordConfirmed(added, true)
        cache.recordConfirmed(uri, false)
        val list = TrackList(listOf(TrackRow(uri, null), TrackRow(other, null)), whole = true)
        now += 120_000L // Even after the grace period the read still predates both writes.
        cache.remember(read, list)
        assertEquals(setOf(added, other), cache.state.value)
        assertEquals(false, cache.isLiked(uri))
        assertEquals(false, cache.isLiked(gone))
        cache.remember(cache.beginRead(owner), list)
        assertEquals(setOf(uri, other), cache.state.value)
    }

    @Test fun aReadStartedJustAfterATapStillGivesBothWritesTwoMinutes() = runTest {
        val fixture = AccountLocalDataFixture()
        val owner = fixture.connect()
        var now = 0L
        val cache = LikedTracks(gateway(), fixture.accounts, now = { now })
        val removed = "spotify:track:removed"
        cache.recordConfirmed(uri, true)
        cache.recordConfirmed(removed, false)
        val stale = TrackList(listOf(TrackRow(removed, null)), whole = true)
        now = 119_999
        val pending = cache.beginRead(owner)
        now = 120_001
        cache.remember(pending, stale)
        assertEquals(setOf(uri), cache.state.value)
        cache.remember(cache.beginRead(owner), stale)
        assertEquals(setOf(removed), cache.state.value)
    }

    @Test fun onlyTwoMatchingPagedReadsCanRemoveAndANegativeExpiresAfterSixHours() = runTest {
        SpotifyNetworkPolicy.setManual(false)
        val fixture = AccountLocalDataFixture()
        val owner = fixture.connect()
        var now = 0L
        val cache = LikedTracks(gateway(), fixture.accounts, now = { now }) { listOf(true) }
        cache.rememberCopy(owner, listOf(CatalogTrack(uri, "Title", "Artist")))
        fun read(id: String) = cache.remember(cache.beginRead(owner),
            TrackList(listOf(TrackRow(id, null)), whole = true, atOnce = false))
        read("spotify:track:a")
        read("spotify:track:b")
        assertEquals(true, cache.isLiked(uri))
        read("spotify:track:b")
        now = LikedTracks.TRUSTED_MS - 1
        assertEquals(false, cache.isLiked(uri))
        now++
        assertEquals(true, cache.isLiked(uri))
    }

    @Test fun partialEmptyAndCachedListsCannotEraseOrContradictConfirmedAnswers() = runTest {
        val fixture = AccountLocalDataFixture()
        val owner = fixture.connect()
        val cache = LikedTracks(gateway(), fixture.accounts)
        val kept = "spotify:track:kept"
        val extra = "spotify:track:extra"
        cache.recordConfirmed(kept, true)
        cache.recordConfirmed(uri, false)
        cache.rememberCopy(owner, listOf(CatalogTrack(uri, "Title", "Artist")))
        cache.remember(cache.beginRead(owner), TrackList(listOf(TrackRow(uri, null), TrackRow(extra, null)), whole = false))
        cache.remember(cache.beginRead(owner), TrackList(emptyList(), whole = true))
        assertEquals(setOf(kept, extra), cache.state.value)
        assertEquals(false, cache.isLiked(uri))
    }

    @Test fun aBatchInFlightCannotUndoOneWriteOrLoseTheOtherAnswers() = runTest {
        SpotifyNetworkPolicy.setManual(false)
        val fixture = AccountLocalDataFixture()
        fixture.connect()
        val answer = CompletableDeferred<List<Boolean>>()
        val cache = LikedTracks(gateway(), fixture.accounts) { answer.await() }
        val other = "spotify:track:other"
        val batch = async { cache.ask(listOf(uri, other)) }
        runCurrent()
        cache.recordConfirmed(uri, false)
        answer.complete(listOf(true, true))
        batch.await()
        assertEquals(setOf(other), cache.state.value)
        assertEquals(false, cache.isLiked(uri))
    }

    @Test fun aNegativeFromACannotMaskBsPositiveOrANewLoginOfA() = runTest {
        SpotifyNetworkPolicy.setManual(false)
        val fixture = AccountLocalDataFixture()
        fixture.connect("a")
        var reads = 0
        val cache = LikedTracks(gateway(), fixture.accounts) { reads++; listOf(true) }
        cache.recordConfirmed(uri, false)
        assertEquals(false, cache.isLiked(uri))
        assertEquals(0, reads)
        fixture.nativeReady = false
        fixture.accounts.capture()
        assertEquals("the same durable account keeps its cache while offline", false, cache.isLiked(uri))
        assertEquals(0, reads)
        fixture.connect("b")
        assertEquals(true, cache.isLiked(uri))
        assertEquals(1, reads)
        cache.recordConfirmed(uri, false)
        fixture.connect("b") // Same canonical ID, new login lineage.
        assertEquals(true, cache.isLiked(uri))
        assertEquals(2, reads)
    }

    @Test fun anOldPendingReadCannotPublishOrRemoveTheNewAccountsQuestion() = runTest {
        SpotifyNetworkPolicy.setManual(false)
        val fixture = AccountLocalDataFixture()
        fixture.connect("a")
        val oldAnswer = CompletableDeferred<List<Boolean>>()
        var reads = 0
        val cache = LikedTracks(gateway(), fixture.accounts) {
            reads++
            if (reads == 1) oldAnswer.await() else listOf(true)
        }
        val old = async { cache.isLiked(uri) }
        runCurrent()
        fixture.connect("b")
        assertEquals(true, cache.isLiked(uri))
        oldAnswer.complete(listOf(false))
        runCurrent()
        assertTrue(old.isCancelled)
        assertEquals(true, cache.isLiked(uri))
        assertEquals(2, reads)
    }

    /** B-15: the watch asks, the heart is pressed, and the answer about before comes after the one about now. */
    @Test fun anAnswerAboutBeforeDoesNotEmptyAHeartJustTaken() = runTest {
        SpotifyNetworkPolicy.setManual(false)
        val fixture = AccountLocalDataFixture()
        fixture.connect("a")
        val answer = CompletableDeferred<List<Boolean>>()
        val cache = LikedTracks(gateway(), fixture.accounts) { answer.await() }
        val asked = async { cache.isLiked(uri) }
        runCurrent()
        cache.recordConfirmed(uri, true)
        answer.complete(listOf(false))
        runCurrent()
        assertNull("an answer to nobody's question any more", asked.await())
        assertTrue(uri in cache.known.value)
        assertEquals(true, cache.isLiked(uri))
    }
}
