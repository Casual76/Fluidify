package dev.lelonio.square.download

import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import dev.lelonio.square.data.*
import dev.lelonio.square.playback.OfflineMode
import dev.lelonio.square.playback.PlaybackService
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Real store, settings and queue; only link, JNI and Android service-start sinks are synthetic. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ManualOfflineDownloadQueueTest {
    private val track = CatalogTrack("spotify:track:synthetic", "Kept", "Synthetic")
    private val sidecar = """{"trackId":"synthetic","format":"OGG_320","bytes":42,"downloadedAt":123}"""

    @After fun reset() {
        SpotifyNetworkPolicy.setManual(false)
        OfflineMode.setManual(false)
        OfflineMode.setNoSession(false)
        OfflineMode.setSlow(false)
    }

    @Test fun manualBlockSurvivesALostDownloadsFileAndOnlyAnExplicitOffLiftsIt() = runTest {
        val context = accountDataTestContext()
        val accounts = testAccountAuthority()
        val prefs = context.getSharedPreferences("square_downloads", Context.MODE_PRIVATE)
        assertFalse(DownloadSettingsStore(context, accounts).offlineMode.value)
        prefs.edit().putBoolean("offline_mode", true).commit() // before the upgrade
        assertTrue(DownloadSettingsStore(context, accounts).offlineMode.value)
        prefs.edit().clear().commit()
        val reopened = DownloadSettingsStore(context, accounts)
        assertTrue(reopened.offlineMode.value)
        assertTrue(SpotifyNetworkPolicy.manual.value)
        reopened.setOfflineMode(false)
        assertFalse(DownloadSettingsStore(context, accounts).offlineMode.value)
    }

    @Test fun persistedColdStartNeedsNoCollectorAndBlocksWifiMobileAndSessionStarts() = runTest {
        val context = accountDataTestContext()
        context.getSharedPreferences("square_downloads", Context.MODE_PRIVATE).edit()
            .putBoolean("offline_mode", true).commit()
        val fixture = AccountLocalDataFixture()
        val access = fixture.connect()
        val settings = DownloadSettingsStore(context, fixture.accounts)
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = DownloadStore(context, dispatcher, { f, s -> f.parentFile?.mkdirs(); f.writeText(s) }, fixture.accounts)
        store.addSingle(access, track)
        var requests = 0
        var link = DownloadQueue.Link.UNMETERED
        val queue = DownloadQueue(context, store, settings, backgroundScope,
            { _, _ -> requests++; sidecar }, {}, { true }, { link }, extrasOverride = { _, _ -> }, transferDispatcher = StandardTestDispatcher(testScheduler))
        try {
            queue.wake(); runCurrent()
            link = DownloadQueue.Link.METERED
            settings.setWifiOnly(false)
            queue.wake(); runCurrent()
            assertEquals(0, requests)
            assertEquals(listOf(track.uri), store.pending())
            assertEquals(listOf(track), store.tracksForOwner(DownloadStore.SINGLES))
            assertTrue(OfflineMode.active.value)
            var starts = 0
            val serviceSink = object : ContextWrapper(context) {
                override fun startService(intent: Intent): ComponentName {
                    starts++
                    return ComponentName(this, PlaybackService::class.java)
                }
            }
            PlaybackService.connect(serviceSink)
            assertEquals(1, starts) // Dispatch local boot even while Spotify networking is denied.
            settings.setOfflineMode(false)
            OfflineMode.setNoSession(true)
            fixture.nativeReady = false
            PlaybackService.connect(serviceSink)
            assertEquals(2, starts) // NO_SESSION is allowed to recover with manual OFF.
            queue.wake(); runCurrent()
            assertEquals(0, requests)
            fixture.nativeReady = true
            assertTrue(fixture.accounts.verifyNativeAccount())
            queue.wake(); runCurrent()
            assertEquals(1, requests)
            assertTrue(store.isDownloaded(track.uri))
        } finally { queue.stop() }
    }

    @Test fun queuedPumpIsInvalidatedAcrossOnOffAndFreshWakeCanResume() = runTest {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val access = fixture.connect()
        val settings = DownloadSettingsStore(context, fixture.accounts)
        val store = DownloadStore(context, StandardTestDispatcher(testScheduler),
            { f, s -> f.parentFile?.mkdirs(); f.writeText(s) }, fixture.accounts)
        store.addSingle(access, track)
        var requests = 0
        val queue = DownloadQueue(context, store, settings, backgroundScope,
            { _, _ -> requests++; sidecar }, {}, { true }, { DownloadQueue.Link.UNMETERED }, extrasOverride = { _, _ -> }, transferDispatcher = StandardTestDispatcher(testScheduler))
        try {
            queue.wake() // Pump has not been scheduled yet.
            settings.setOfflineMode(true)
            settings.setOfflineMode(false)
            runCurrent()
            assertEquals(0, requests)
            assertEquals(listOf(track.uri), store.pending())
            queue.wake(); runCurrent()
            assertEquals(1, requests)
        } finally { queue.stop() }
    }

    @Test fun manualOffKeepsWifiAdmissionAndAutomaticSlowFallbackCanStillDownload() = runTest {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val access = fixture.connect()
        val settings = DownloadSettingsStore(context, fixture.accounts)
        val store = DownloadStore(context, StandardTestDispatcher(testScheduler),
            { f, s -> f.parentFile?.mkdirs(); f.writeText(s) }, fixture.accounts)
        store.addSingle(access, track)
        var requests = 0
        val queue = DownloadQueue(context, store, settings, backgroundScope,
            { _, _ -> requests++; sidecar }, {}, { true }, { DownloadQueue.Link.METERED }, extrasOverride = { _, _ -> }, transferDispatcher = StandardTestDispatcher(testScheduler))
        try {
            OfflineMode.setSlow(true)
            queue.wake(); runCurrent()
            assertEquals(0, requests)
            assertEquals(DownloadQueue.Waiting.WIFI, queue.status.value.waiting)
            settings.setWifiOnly(false)
            advanceTimeBy(1_500); runCurrent()
            assertEquals(1, requests)
        } finally { queue.stop() }
    }

    @Test fun activeTransferIsCancelledUntilJniReturnsWithoutDeletingCompletedFilesOrOwners() = runBlocking {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val access = fixture.connect()
        val settings = DownloadSettingsStore(context, fixture.accounts)
        val store = DownloadStore(context, fixture.accounts)
        val completed = track.copy(uri = "spotify:track:already-kept")
        store.addSingle(access, completed)
        store.onCompleted(access, completed.uri, DownloadStore.FileRecord("kept", "OGG_320", 42, 320, 123))
        val physical = store.root.resolve("synthetic-completed.ogg").apply { writeText("completed") }
        store.addSingle(access, track)
        val entered = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val requests = AtomicInteger()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val queue = DownloadQueue(context, store, settings, scope,
            { _, _ ->
                if (requests.incrementAndGet() == 1) {
                    entered.complete(Unit)
                    check(release.await(3, TimeUnit.SECONDS))
                }
                sidecar
            }, { cancelled.complete(Unit) }, { true }, { DownloadQueue.Link.UNMETERED }, extrasOverride = { _, _ -> })
        try {
            queue.wake()
            withTimeout(2_000) { entered.await() }
            settings.setOfflineMode(true)
            withTimeout(2_000) { cancelled.await() }
            val stopping = async { queue.stopAndJoin() }
            yield()
            assertFalse(stopping.isCompleted)
            assertTrue(physical.exists())
            assertTrue(store.isDownloaded(completed.uri))
            assertEquals(setOf(completed.uri, track.uri), store.owners.value[DownloadStore.SINGLES]!!.toSet())
            release.countDown()
            withTimeout(2_000) { stopping.await() }
            assertEquals(1, requests.get())
            assertTrue(store.failures.value.isEmpty())
            settings.setOfflineMode(false)
            queue.wake()
            withTimeout(2_000) { while (!store.isDownloaded(track.uri)) delay(10) }
            assertEquals(2, requests.get())
            assertEquals("completed", physical.readText())
        } finally {
            release.countDown()
            queue.stopAndJoin()
            scope.cancel()
        }
    }

    /** A playlist of [songs], an engine that answers as [download] says, and one clock for the store, the queue and the test. */
    private inner class Bench(scope: TestScope, songs: Int, fixture: AccountLocalDataFixture,
        val access: AccountLocalDataCoordinator.Access, private val download: (uri: String, request: Int) -> String) {
        val songs = List(songs) { track.copy(uri = "spotify:track:song$it") }
        val requests = mutableListOf<Pair<String, Long>>()
        var restarts = 0
        private val context = accountDataTestContext()
        private val clock = { scope.testScheduler.currentTime }
        /** What Android does with a start asked for from behind other apps. */
        var refuses: (() -> Boolean)? = null
        private val again = { restarts++; refuses?.invoke() ?: run { wake(); true } }
        val store = DownloadStore(context, StandardTestDispatcher(scope.testScheduler),
            { f, s -> f.parentFile?.mkdirs(); f.writeText(s) }, fixture.accounts, clock)
        val queue: DownloadQueue = DownloadQueue(context, store, DownloadSettingsStore(context, fixture.accounts), scope.backgroundScope,
            { uri, _ -> requests += uri to clock(); download(uri, requests.size) }, {}, { true }, { DownloadQueue.Link.UNMETERED },
            extrasOverride = { _, _ -> }, transferDispatcher = StandardTestDispatcher(scope.testScheduler),
            clock = clock, restart = again)
        private fun wake() { queue.wake() }
        suspend fun ask() { songs.forEach { store.addSingle(access, it) }; queue.wake() }
    }

    private suspend fun bench(scope: TestScope, songs: Int, download: (uri: String, request: Int) -> String): Bench {
        val fixture = AccountLocalDataFixture()
        return Bench(scope, songs, fixture, fixture.connect(), download)
    }

    private val badNetwork = "CDN request failed: connection reset"

    /** R-12 (21/12): Spotify's servers not answering says nothing of the song. It is asked for ever less often, and comes. */
    @Test fun aBadNetworkIsNotTheSongsFault() = runTest {
        val bench = bench(this, 1) { _, request -> if (request < 8) error(badNetwork) else sidecar }
        bench.ask()
        advanceTimeBy(10 * 60_000L)
        assertTrue(bench.store.files.value.containsKey(bench.songs[0].uri))
        val waits = bench.requests.map { it.second }.zipWithNext { a, b -> b - a }
        assertEquals("$waits", waits.sorted(), waits)
        assertTrue("$waits", waits.first() < 5_000 && waits.last() > 60_000)
        assertFalse(bench.queue.status.value.running)
        bench.queue.stop()
    }

    /** B-3: the wait really grows, to minutes. It was sixteen seconds for ever. */
    @Test fun aSongTheNetworkKeepsRefusingIsAskedForEveryFewMinutes() = runTest {
        val fixture = AccountLocalDataFixture()
        val access = fixture.connect()
        val store = DownloadStore(accountDataTestContext(), StandardTestDispatcher(testScheduler),
            { f, s -> f.parentFile?.mkdirs(); f.writeText(s) }, fixture.accounts)
        store.addSingle(access, track)
        repeat(9) { store.onFailed(access, track.uri, badNetwork, networks = true) }
        val wait = store.retryAt()!! - System.currentTimeMillis()
        assertTrue("$wait ms", wait > 4 * 60_000L)
    }

    /** B-3: a network that brings nothing ends the queue, notification and all, after few requests, until it changes or somebody asks. */
    @Test fun aNetworkThatBringsNothingEndsTheQueueUntilItChanges() = runTest {
        var works = false
        val bench = bench(this, 50) { _, _ -> if (works) sidecar else error(badNetwork) }
        bench.ask()
        advanceTimeBy(60 * 60_000L)
        assertFalse("the notification never goes away", bench.queue.status.value.running)
        assertTrue("${bench.requests.size} requests", bench.requests.size <= DownloadStore.MAX_NETWORK_ATTEMPTS)
        assertEquals("they can be asked for again", 50, bench.store.givenUp().size)
        // Asked for nothing else, however long it takes.
        val before = bench.requests.size
        advanceTimeBy(60 * 60_000L)
        assertEquals(before, bench.requests.size)
        works = true
        bench.queue.networkChanged()
        advanceTimeBy(5 * 60_000L)
        assertEquals(1, bench.restarts)
        assertEquals(50, bench.store.files.value.size)
        assertFalse(bench.queue.status.value.running)
        bench.queue.stop()
    }

    /** C-2: the network changes with the app behind, and Android does not let the queue start. Nothing is lost by it. */
    @Test fun aQueueThatMayNotStartKeepsRetryAndStartsWithTheAppInFront() = runTest {
        for (refusal in listOf<() -> Boolean>({ false }, { throw IllegalStateException("not allowed from the background") })) {
            var works = false
            val bench = bench(this, 5) { _, _ -> if (works) sidecar else error(badNetwork) }
            bench.ask()
            advanceTimeBy(60 * 60_000L)
            assertEquals(5, bench.store.givenUp().size)
            works = true
            bench.refuses = refusal
            repeat(2) {
                bench.queue.networkChanged()
                advanceTimeBy(60_000L)
                assertEquals("«Retry» is still there", 5, bench.store.givenUp().size)
                assertFalse(bench.queue.status.value.running)
            }
            assertEquals("asked at each change", 2, bench.restarts)
            bench.refuses = null
            bench.queue.appInFront()
            advanceTimeBy(5 * 60_000L)
            assertEquals(5, bench.store.files.value.size)
            // Done: the app may come and go.
            bench.queue.appInFront()
            advanceTimeBy(60_000L)
            assertEquals(3, bench.restarts)
            bench.queue.stop()
        }
    }

    /** C-2: the service starts and is not let into the foreground: the same. */
    @Test fun aServiceThatMayNotComeToTheForegroundLosesNothing() = runTest {
        var works = false
        val bench = bench(this, 3) { _, _ -> if (works) sidecar else error(badNetwork) }
        bench.ask()
        advanceTimeBy(60 * 60_000L)
        works = true
        bench.refuses = { bench.queue.startRefused(); true }
        bench.queue.networkChanged()
        advanceTimeBy(60_000L)
        assertEquals(3, bench.store.givenUp().size)
        bench.refuses = null
        bench.queue.appInFront()
        advanceTimeBy(5 * 60_000L)
        assertEquals(3, bench.store.files.value.size)
        bench.queue.stop()
    }

    /** Nothing waits for a network: the app coming back in front starts nothing. */
    @Test fun theAppInFrontStartsNothingByItself() = runTest {
        val bench = bench(this, 2) { _, _ -> sidecar }
        bench.queue.appInFront()
        advanceTimeBy(60_000L)
        assertEquals(0, bench.restarts)
        bench.queue.stop()
    }

    @Test fun retryAsksAgainForWhatTheNetworkDidNotBring() = runTest {
        var works = false
        val bench = bench(this, 3) { _, _ -> if (works) sidecar else error(badNetwork) }
        bench.ask()
        advanceTimeBy(60 * 60_000L)
        assertFalse(bench.queue.status.value.running)
        works = true
        bench.store.retryFailed(bench.access)
        bench.queue.wake()
        advanceTimeBy(60_000L)
        assertEquals(3, bench.store.files.value.size)
        bench.queue.stop()
    }

    /** B-3: an answer that refuses the song is not a network that fails, although both are «metadata failed». */
    @Test fun anExplicitSongTheAccountFiltersIsGivenUpLikeAnyRefusal() = runTest {
        val bench = bench(this, 3) { uri, _ ->
            if (uri.endsWith("song1")) error("metadata failed: Service unavailable { track is marked as explicit, which client setting forbids }")
            sidecar
        }
        bench.ask()
        advanceTimeBy(5 * 60_000L)
        assertEquals(2, bench.store.files.value.size)
        assertEquals(DownloadStore.MAX_ATTEMPTS, bench.requests.count { it.first.endsWith("song1") })
        assertEquals(listOf("spotify:track:song1"), bench.store.givenUp())
        assertFalse(bench.queue.status.value.running)
        assertFalse(bench.store.restsOnNetwork())
        bench.queue.stop()
    }

    /** One song the servers will not give does not keep the others waiting. */
    @Test fun aSongThatWillNotComeLetsTheOthersThrough() = runTest {
        val bench = bench(this, 5) { uri, _ -> if (uri.endsWith("song0")) error("CDN answered 503") else sidecar }
        bench.ask()
        advanceTimeBy(60_000L)
        assertEquals(4, bench.store.files.value.size)
        advanceTimeBy(20 * 60_000L)
        assertFalse(bench.queue.status.value.running)
        bench.queue.stop()
    }
}
