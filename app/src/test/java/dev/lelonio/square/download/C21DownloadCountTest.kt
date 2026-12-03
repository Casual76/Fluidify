package dev.lelonio.square.download

import dev.lelonio.square.data.*
import dev.lelonio.square.playback.OfflineMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * C21 (from Square 81538f0d): the count in the downloads notification is what
 * this run set out to fetch, not every song every kept playlist holds.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class C21DownloadCountTest {
    private val track = CatalogTrack("spotify:track:synthetic", "New", "Synthetic")
    private val kept = CatalogTrack("spotify:track:already-kept", "Kept", "Synthetic")
    private val sidecar = """{"trackId":"synthetic","format":"OGG_320","bytes":42,"downloadedAt":123}"""

    @After fun reset() {
        SpotifyNetworkPolicy.setManual(false)
        OfflineMode.setManual(false)
        OfflineMode.setNoSession(false)
        OfflineMode.setSlow(false)
    }

    @Test fun aSongAlreadyOnThePhoneIsNotCountedInTheNextRun() = runTest {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val access = fixture.connect()
        val settings = DownloadSettingsStore(context, fixture.accounts)
        val store = DownloadStore(context, StandardTestDispatcher(testScheduler),
            { f, s -> f.parentFile?.mkdirs(); f.writeText(s) }, fixture.accounts)
        store.addSingle(access, kept)
        store.onCompleted(access, kept.uri, DownloadStore.FileRecord("kept", "OGG_320", 42, 320, 123))
        store.addSingle(access, track)

        val seen = mutableListOf<DownloadQueue.Status>()
        lateinit var queue: DownloadQueue
        queue = DownloadQueue(context, store, settings, backgroundScope,
            { _, _ -> seen += queue.status.value; sidecar }, {}, { true }, { DownloadQueue.Link.UNMETERED },
            extrasOverride = { _, _ -> }, transferDispatcher = StandardTestDispatcher(testScheduler))
        try {
            queue.wake(); runCurrent()
            assertEquals(1, seen.size)
            // Was "1 of 2": the song kept from before counted as part of this wait.
            assertEquals(1, seen.single().total)
            assertEquals(0, seen.single().done)
            assertTrue(store.isDownloaded(track.uri))
        } finally { queue.stop() }
    }

    // A song taken off the downloads during the run leaves the count too.
    @Test fun aSongRemovedDuringTheRunLeavesTheCount() = runTest {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val access = fixture.connect()
        val settings = DownloadSettingsStore(context, fixture.accounts)
        val store = DownloadStore(context, StandardTestDispatcher(testScheduler),
            { f, s -> f.parentFile?.mkdirs(); f.writeText(s) }, fixture.accounts)
        val songs = (1..3).map { CatalogTrack("spotify:track:run$it", "Song $it", "Synthetic") }
        songs.forEach { store.addSingle(access, it) }

        val seen = mutableListOf<Pair<String, DownloadQueue.Status>>()
        lateinit var queue: DownloadQueue
        queue = DownloadQueue(context, store, settings, backgroundScope,
            { uri, _ -> seen += uri to queue.status.value; sidecar }, {}, { true }, { DownloadQueue.Link.UNMETERED },
            extrasOverride = { _, _ -> }, transferDispatcher = StandardTestDispatcher(testScheduler))
        try {
            queue.wake(); runCurrent()
            assertEquals(1, seen.size)
            assertEquals(3, seen.single().second.total)
            // Between two songs: the queue is in its pause before the next one.
            val removed = songs.first { it.uri != seen.single().first }
            store.removeSingle(access, removed.uri)
            advanceTimeBy(5_000); runCurrent()
            val last = seen.last()
            assertNotEquals(removed.uri, last.first)
            assertEquals("${seen.map { it.first }}", 2, last.second.total)
            assertEquals(1, last.second.done)
        } finally { queue.stop() }
    }
}
