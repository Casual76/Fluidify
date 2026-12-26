package dev.lelonio.square.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import dev.lelonio.square.data.DownloadSettingsStore
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.data.AccountLocalDataCoordinator
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.nativecore.NativeBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Works through what the downloads store says is owed.
 *
 * There is no list of jobs here. The queue asks [DownloadStore.pending] what is
 * still wanted and has no file, downloads some of it, and asks again — so
 * adding a playlist, removing one, or killing the app mid-way all need no
 * special handling: the next question gets the right answer. [wake] exists only
 * to say "the answer may have changed", never to hand over work.
 *
 * Three reasons to stop are kept apart, because they mean opposite things to the
 * listener:
 *
 * - **The track failed.** Recorded against the track, retried with a growing
 *   wait, and eventually given up on. One unavailable song does not stop a
 *   playlist.
 * - **The way to Spotify failed**, song after song, with a network there (B-3).
 *   The whole queue waits, ever longer; after about a quarter of an hour what
 *   is missing rests and the queue ends, notification and all. It starts again
 *   when the network changes, or when the listener presses «retry».
 * - **We cannot download at all** — no connection, mobile data while the
 *   listener asked for Wi-Fi only, or no engine yet. Nothing is recorded
 *   against any track; the queue waits and carries on where it left off. This
 *   is the distinction that stops a tunnel from burning five attempts on every
 *   remaining track of a playlist.
 */
class DownloadQueue internal constructor(
    context: Context,
    private val store: DownloadStore,
    private val settings: DownloadSettingsStore,
    private val scope: CoroutineScope,
    private val nativeDownload: (String, Int) -> String,
    nativeCancel: (String) -> Unit,
    private val accountAllowsDownloads: () -> Boolean,
    private val linkOverride: (() -> Link)? = null,
    private val extrasOverride: (suspend (String, String) -> Unit)? = null,
    private val transferDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    /**
     * The queue has something to do again and nobody running it: through the service, which owns the foreground.
     * False when Android does not let it start, as it does not from behind other apps.
     */
    private val restart: () -> Boolean = { DownloadService.start(context) },
) {
    constructor(context: Context, store: DownloadStore, settings: DownloadSettingsStore) : this(
        context, store, settings, CoroutineScope(SupervisorJob() + Dispatchers.IO + dev.lelonio.square.loggedFailures("DownloadQueue")),
        NativeBridge::downloadTrack, NativeBridge::cancelDownload,
        { dev.lelonio.square.playback.PlaybackService.accountAllowsDownloads },
    )

    data class Status(
        val running: Boolean = false,
        val done: Int = 0,
        val total: Int = 0,
        /** Why nothing is happening, when nothing is happening. */
        val waiting: Waiting? = null,
    )

    enum class Waiting { NETWORK, WIFI, ENGINE }

    private val appContext = context.applicationContext
    private val connectivity = appContext.getSystemService(ConnectivityManager::class.java)

    @Volatile private var runningAccess: AccountLocalDataCoordinator.Access? = null
    @Volatile private var runningPermit: SpotifyNetworkPolicy.Permit? = null
    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _link = MutableStateFlow(link())
    private val pump = DownloadPump(
        scope = scope,
        cancelNative = nativeCancel,
        canStart = { !settings.offlineMode.value && !SpotifyNetworkPolicy.manual.value &&
            accountAllowsDownloads() && store.captureOnlineAccess() != null },
        onStarting = { _status.value = Status(running = true) },
        onFinished = {
            // What rests waits for another network: somebody has to see it come.
            if (!restsOnNetwork) releaseWatch()
            _status.value = Status()
        },
        drain = { drain() },
    )
    private var watching = false

    /** The queue has ended with songs that only wait for another network. */
    @Volatile private var restsOnNetwork = false

    /**
     * That network has come, and the queue has not run on it yet. What failed is forgotten when it does, and not
     * before: forgotten first, with the start then refused by Android, the songs were neither failed nor being
     * fetched, with no «Retry» and nobody to try (C-2, 22/12).
     */
    @Volatile private var owesNetwork = false

    /** The network last seen working; null when there was none. */
    private var workingNetwork: Network? = null

    /** Goes up when the network has changed, so a long wait does not outlast its reason. */
    private val changes = MutableStateFlow(0)

    /** What failed under an earlier process failed on a network nobody can compare with this one. */
    private var firstRun = true

    /** Tries in a row, of whatever songs, that found no way to Spotify. */
    private var noWay = 0

    /** Set when the last attempt was turned away by the key limiter. */
    private var throttled = false

    /**
     * The tracks this run is fetching, which is what its progress is of (C21,
     * from Square 81538f0d). Only touched from [drain] and [publish], which
     * run one after the other on the pump.
     */
    private val run = mutableSetOf<String>()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = seen(network)

        override fun onLost(network: Network) {
            _link.value = link()
            workingNetwork = null
        }

        override fun onCapabilitiesChanged(
            network: Network,
            capabilities: NetworkCapabilities,
        ) = seen(network)
    }

    private fun seen(network: Network) {
        val now = link()
        _link.value = now
        val before = workingNetwork
        workingNetwork = network.takeIf { now != Link.NONE }
        if (workingNetwork != null && workingNetwork != before) networkChanged()
    }

    /** Another network, or the same one working again: whatever only the old one had failed is tried anew (B-3). */
    internal fun networkChanged() {
        val access = runningAccess ?: store.captureOnlineAccess() ?: return
        if ((restsOnNetwork || owesNetwork) && !_status.value.running) {
            owesNetwork = true
            return startOwed()
        }
        scope.launch {
            store.networkChanged(access)
            changes.value++
        }
    }

    /** The app is on screen again: from here Android lets the queue start. */
    fun appInFront() {
        if (owesNetwork) startOwed()
    }

    private fun startOwed() {
        if (_status.value.running) return
        if (!runCatching(restart).getOrDefault(false)) android.util.Log.i("DownloadQueue", "a network has come, and the queue may not start now")
    }

    /**
     * Reconsiders what there is to do.
     *
     * Cheap and idempotent: a pump already running is left alone, because it
     * will ask the store again the moment it finishes what it is on.
     */
    fun wake() {
        // Published before the coroutine is scheduled, not inside it. The
        // foreground service watches this flow and stops itself the moment it
        // reads "not running" — which, with the pump still queued on a
        // dispatcher, is the very first thing it read.
        pump.wake()
    }

    fun stop() {
        restsOnNetwork = false
        owesNetwork = false
        halt()
    }

    /** The service was let start and not come to the foreground: nothing may run, and what waits for a network still does. */
    fun startRefused() = halt()

    private fun halt() {
        pump.stop()
        if (!_status.value.running && !restsOnNetwork) releaseWatch()
        _status.value = Status()
    }

    /** Waits for actual JNI return; use before NativeBridge.shutdown on logout. */
    suspend fun stopAndJoin() = pump.stopAndJoin()

    // ----------------------------------------------------------------- the pump

    private suspend fun drain() = coroutineScope {
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull() ?: return@coroutineScope
        val access = store.captureOnlineAccess() ?: return@coroutineScope
        runningPermit = permit
        if (!store.ready()) return@coroutineScope
        ensureCurrent(access)
        extrasTried.clear()
        coversTried.clear()
        runningAccess = access
        run.clear()
        restsOnNetwork = false
        noWay = 0
        if (firstRun || owesNetwork) store.networkChanged(access)
        firstRun = false
        owesNetwork = false
        holdWatch()
        // Progress ticks come off the engine's event channel; see DownloadEvents.
        val ticks = launch {
            DownloadEvents.progress.collect { store.onProgress(access, it.uri, it.fraction) }
        }
        try {
            while (isActive) {
                ensureCurrent(access)
                val blocked = allowed()
                if (blocked != null) {
                    publish(access, waiting = blocked)
                    awaitAllowed()
                    continue
                }

                val pending = store.read(access) { pending() }
                // Covers before everything else, including before the rest of
                // the extras: they are the one thing whose absence is visible
                // the moment it happens.
                if (pending.isEmpty() && backfillCovers(access)) continue
                if (pending.isEmpty() && backfillExtras(access)) continue
                if (pending.isEmpty()) {
                    // Nothing to do now, but something may be waiting out a
                    // failure. Sleeping until then rather than spinning is the
                    // difference between a queue that idles and one that keeps
                    // the phone awake for a track it cannot have.
                    val retryAt = store.read(access) { retryAt() }
                    if (retryAt == null) {
                        restsOnNetwork = store.read(access) { restsOnNetwork() }
                        break
                    }
                    val wait = retryAt - clock()
                    if (wait <= 0) continue
                    publish(access, waiting = null)
                    pause(wait.coerceAtMost(MAX_SLEEP_MS))
                    continue
                }

                publish(access, waiting = null)
                val batch = pending.take(PARALLEL)
                val outcomes = batch
                    .map { uri -> async { attempt(access, uri) } }
                    .awaitAll()

                // Nothing was wrong with these tracks — the engine was not
                // there to fetch them, or Spotify asked us to slow down.
                // Without this the pump would find them pending again
                // immediately and spin at full speed against whatever said no.
                if (outcomes.all { it == Outcome.NO_WAY }) {
                    // The next song would find the same network: the queue waits, not each song of it.
                    if (++noWay >= DownloadStore.MAX_NETWORK_ATTEMPTS) store.restOnNetwork(access, "no way to Spotify")
                    else pause(DownloadStore.backoff(noWay))
                } else if (outcomes.all { it == Outcome.NOT_NOW }) {
                    publish(access, waiting = Waiting.ENGINE)
                    delay(if (throttled) THROTTLED_WAIT_MS else ENGINE_POLL_MS)
                    throttled = false
                } else {
                    // A breath between songs. The limiter counts requests, not
                    // bytes, so this costs a third of a second per track and
                    // buys not being made to wait half a minute.
                    noWay = 0
                    delay(TRACK_GAP_MS)
                }
            }
        } finally {
            ticks.cancel()
            if (runningAccess === access) runningAccess = null
            if (runningPermit === permit) runningPermit = null
        }
    }

    /** Waits [ms], or until the network is another one. */
    private suspend fun pause(ms: Long) {
        val seen = changes.value
        if (kotlinx.coroutines.withTimeoutOrNull(ms) { changes.first { it != seen } } != null) noWay = 0
    }

    /** Tracks whose extras were attempted this run, successfully or not. */
    private val extrasTried = mutableSetOf<String>()

    private val coversTried = mutableSetOf<String>()

    /**
     * Catches up the album covers of songs that were downloaded without them.
     *
     * Its own pass, ahead of the rest. A cover is a few tens of kilobytes and a
     * Canvas is a few megabytes of video, so a single loop that fetched both
     * per track delivered covers at about one a minute — while the thing the
     * listener actually sees missing is the blank tile in the notification.
     *
     * @return true when it did something, so the caller comes back for more.
     */
    private suspend fun backfillCovers(access: AccountLocalDataCoordinator.Access): Boolean {
        val missing = store.filesForExtras().asSequence()
            .filterNot(coversTried::contains)
            .filter { needsExtras(it) }
            .take(COVER_BATCH)
            .toList()
        if (missing.isEmpty()) return false

        for (uri in missing) {
            ensureCurrent(access)
            coversTried += uri
            val cover = runCatching { NativeBridge.downloadState(uri) }
                .getOrNull()
                ?.let { runCatching { JSONObject(it).optString("coverUrl") }.getOrNull() }
                ?.takeIf { it.isNotBlank() }
                ?: continue
            DownloadExtras.keep(cover, "art")
            // No audio key is asked for here, so the pace that keeps the key
            // limiter happy does not apply: this is an ordinary CDN image.
            delay(COVER_GAP_MS)
        }
        return true
    }

    /**
     * Fetches the words, cover and Canvas of songs that were downloaded without
     * them.
     *
     * Extras are normally taken as each track lands, which covers everything
     * downloaded from now on and nothing downloaded before — including every
     * track fetched by a build of this app that had no extras yet. Offline that
     * shows up as the one thing a listener notices immediately: a song playing
     * fine with a blank cover in the notification.
     *
     * Runs only once the queue has nothing left to fetch, so the music always
     * comes first, and a few at a time so a large library does not turn into a
     * burst of requests. A track is tried once per run whatever the outcome:
     * some songs simply have no Canvas and no lyrics, and asking about them
     * again on every turn of the loop would be a loop.
     *
     * @return true when it did something, so the caller comes back for more.
     */
    private suspend fun backfillExtras(access: AccountLocalDataCoordinator.Access): Boolean {
        val missing = store.filesForExtras().asSequence()
            .filterNot(extrasTried::contains)
            .filter { needsExtras(it) }
            .take(EXTRAS_BATCH)
            .toList()
        if (missing.isEmpty()) return false

        for (uri in missing) {
            ensureCurrent(access)
            extrasTried += uri
            val sidecar = runCatching { NativeBridge.downloadState(uri) }.getOrNull() ?: continue
            keepExtras(access, uri, sidecar)
            delay(TRACK_GAP_MS)
        }
        return true
    }

    /** Whether the cover of a downloaded track is missing from the phone. */
    private fun needsExtras(trackUri: String): Boolean {
        val cover = store.trackOf(trackUri)?.artworkUrl ?: return false
        return DownloadExtras.fileOf(cover, "art") == null
    }

    private enum class Outcome { DONE, FAILED, NO_WAY, NOT_NOW }

    private suspend fun attempt(access: AccountLocalDataCoordinator.Access, trackUri: String): Outcome {
        ensureCurrent(access)
        if (allowed() != null) return Outcome.NOT_NOW
        val kbps = settings.quality.value.kbps
        val outcome = runCatching {
            withContext(transferDispatcher) {
                try {
                    pump.transfer(trackUri) {
                        ensureCurrent(access)
                        if (allowed() != null) throw DownloadNotAllowed()
                        val permit = runningPermit ?: throw DownloadNotAllowed()
                        permit.dispatch { nativeDownload(trackUri, kbps) }
                    }
                } finally {
                    store.clearProgress(access, trackUri)
                }
            }
        }

        outcome.exceptionOrNull()?.let { if (it is CancellationException) throw it }

        ensureCurrent(access)
        if (outcome.exceptionOrNull() is DownloadNotAllowed) return Outcome.NOT_NOW
        outcome.onSuccess { sidecar ->
            store.onCompleted(access, trackUri, recordOf(sidecar, kbps))
            keepExtras(access, trackUri, sidecar)
            return Outcome.DONE
        }

        val reason = outcome.exceptionOrNull()?.message.orEmpty()
        // Not the track's fault, so nothing is held against it: the pump will
        // find the same track pending on its next turn, once whatever went
        // missing is back.
        if (reason.isTransport()) {
            if (reason.isThrottled()) throttled = true
            store.clearProgress(access, trackUri)
            return Outcome.NOT_NOW
        }
        val noWay = reason.isNetwork()
        store.onFailed(access, trackUri, reason.ifEmpty { "download failed" }, networks = noWay)
        return if (noWay) Outcome.NO_WAY else Outcome.FAILED
    }

    /**
     * The words, the Canvas, the cover and the artist behind the song.
     *
     * Everything here fails quietly. A track with no lyrics is the ordinary
     * case, a Canvas that will not fetch is a still cover, and neither is worth
     * failing a download that has already succeeded — the music is on the
     * phone, which is what was asked for.
     *
     * Calling the catalogue is the whole of the caching: `Catalog` writes every
     * answer down on the way past for a track that is downloaded, which this
     * one now is. Only the two binaries have to be fetched by name.
     */
    private suspend fun keepExtras(access: AccountLocalDataCoordinator.Access, trackUri: String, sidecar: String) {
        ensureCurrent(access)
        extrasOverride?.let { it(trackUri, sidecar); return }
        runCatching {
            ensureCurrent(access)
            // The cover first, and deliberately. It is a few tens of kilobytes
            // and it is the one extra that is missed the moment it is absent —
            // a song playing with a blank tile in the notification. The Canvas
            // below is megabytes of video; behind it, covers arrived at about
            // one a minute.
            //
            // The size the engine recorded is the large one, which is what the
            // player screen wants. The row thumbnail finds it too: covers are
            // keyed on the picture rather than the size. See DownloadExtras.
            runCatching { JSONObject(sidecar).optString("coverUrl") }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { DownloadExtras.keep(it, "art") }

            ensureCurrent(access)
            dev.lelonio.square.data.Catalog.lyrics(trackUri)
            ensureCurrent(access)

            store.trackOf(trackUri)?.artistUri?.let {
                dev.lelonio.square.data.Catalog.artist(it)
            }

            ensureCurrent(access)
            dev.lelonio.square.data.Catalog.canvas(trackUri).getOrNull()?.let { clip ->
                ensureCurrent(access)
                DownloadExtras.keep(clip.url, if (clip.isVideo) "video" else "art")
            }
        }.onFailure {
            if (it is CancellationException) throw it
            android.util.Log.i("SquareDownloads", "download extras unavailable")
        }
    }

    /**
     * Whether a failure was about the app's own footing rather than the track.
     *
     * Matched on the engine's own words, which are stable strings on the Rust
     * side for exactly this reason.
     */
    private fun String.isTransport(): Boolean =
        contains("engine not started") ||
            contains("engine is reconnecting") ||
            contains("cancelled") ||
            isThrottled()

    /**
     * Whether the way to Spotify failed, rather than the song (R-12): the
     * request, the answer cut short, the server's own trouble. An answer that
     * refuses the song itself (not on this account, no file, not found, an
     * explicit one the account filters out) is not among these, although it
     * comes under the same «metadata failed» (B-3).
     */
    private fun String.isNetwork(): Boolean =
        NETWORK_FAILURES.any { it in this } && !REFUSED.containsMatchIn(this)

    /**
     * Whether Spotify is refusing to hand out keys.
     *
     * Says nothing about the track — the same song downloads fine a minute
     * later — so it must never count against it. The string is the engine's
     * own; see `KEY_THROTTLED` in downloads.rs.
     */
    private fun String.isThrottled(): Boolean = contains("audio keys are being refused")

    private fun recordOf(sidecar: String, requestedKbps: Int): DownloadStore.FileRecord {
        val json = runCatching { JSONObject(sidecar) }.getOrNull()
        val format = json?.optString("format").orEmpty()
        return DownloadStore.FileRecord(
            trackId = json?.optString("trackId").orEmpty(),
            format = format,
            bytes = json?.optLong("bytes") ?: 0L,
            // What was actually stored, not what was asked for. A track that
            // only exists at 160 must not look like a 320 download, or asking
            // for 320 again would never re-fetch anything.
            kbps = kbpsOf(format) ?: requestedKbps,
            downloadedAt = json?.optLong("downloadedAt") ?: System.currentTimeMillis(),
        )
    }

    private fun kbpsOf(format: String): Int? = when {
        format.endsWith("_96") -> 96
        format.endsWith("_160") || format.endsWith("_160_ENC") -> 160
        format.endsWith("_256") -> 256
        format.endsWith("_320") -> 320
        else -> null
    }

    // -------------------------------------------------------------- the link

    internal enum class Link { NONE, METERED, UNMETERED }
    private class DownloadNotAllowed : Exception()

    private fun link(): Link {
        linkOverride?.let { return it() }
        val manager = connectivity ?: return Link.NONE
        val capabilities = manager.activeNetwork
            ?.let(manager::getNetworkCapabilities)
            ?: return Link.NONE
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            return Link.NONE
        }
        // Not validated means a captive portal or a network that is up but goes
        // nowhere. Treated as no network, because that is what it is for us.
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
            return Link.NONE
        }
        return if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) {
            Link.UNMETERED
        } else {
            Link.METERED
        }
    }

    /** Null when downloading may go ahead, otherwise what it is waiting for. */
    private fun allowed(): Waiting? = when (linkOverride?.invoke() ?: _link.value) {
        Link.NONE -> Waiting.NETWORK
        Link.METERED -> if (settings.wifiOnly.value) Waiting.WIFI else null
        Link.UNMETERED -> null
    }

    private suspend fun awaitAllowed() {
        // The setting can change as well as the link, and a StateFlow of one
        // will not report the other. Combining them would mean building a flow
        // for a wait that ends either way, so this simply waits on whichever
        // moves and re-asks.
        val before = _link.value
        val wifiBefore = settings.wifiOnly.value
        while (_link.value == before && settings.wifiOnly.value == wifiBefore) {
            delay(NETWORK_POLL_MS)
        }
    }

    private fun holdWatch() {
        if (watching) return
        watching = true
        runCatching { connectivity?.registerDefaultNetworkCallback(networkCallback) }
        _link.value = link()
    }

    private fun releaseWatch() {
        if (!watching) return
        watching = false
        runCatching { connectivity?.unregisterNetworkCallback(networkCallback) }
    }

    private fun ensureCurrent(access: AccountLocalDataCoordinator.Access) {
        if (!store.isOnlineCurrent(access)) throw CancellationException("Spotify download account changed")
        try {
            SpotifyNetworkPolicy.checkAllowed()
            runningPermit?.check()
        } catch (_: SpotifyNetworkPolicy.Offline) {
            throw CancellationException("Manual offline revoked this download run")
        }
    }

    private fun publish(access: AccountLocalDataCoordinator.Access, waiting: Waiting?) = store.read(access) {
        // What this run set out to fetch, not everything the phone holds.
        //
        // The count used to be every track claimed by every playlist kept
        // offline, downloaded or not, so someone with five hundred songs on
        // the phone who added one playlist watched "500 of 530": a bar that
        // begins nearly full and a number that says nothing about the wait
        // they are actually in. What is added while the run is going is added
        // to it, so a second playlist asked for halfway through lengthens the
        // same count rather than starting another one.
        run.addAll(store.pending())
        // A playlist or song taken off the downloads during the run leaves the
        // count too, or "3 of 30" waited for ever on tracks nobody wants.
        run.retainAll(store.owners.value.values.flatten().toSet())
        val files = store.files.value
        _status.value = Status(
            running = true,
            done = run.count(files::containsKey),
            total = run.size,
            waiting = waiting,
        )
    }

    init {
        SpotifyNetworkPolicy.observe { offline ->
            // Synchronous stop cancels queued children and repeatedly signals active JNI calls.
            // OFF is resumed through DownloadService, which owns foreground admission.
            if (offline) stop()
        }
        store.observeAccess { current ->
            val original = runningAccess
            if (original != null && original !== current) {
                _status.value = Status()
                scope.launch {
                    // Outside the authority monitor: pump wake owns its own lock before admission.
                    if (!store.isOnlineCurrent(original)) pump.stopIf { runningAccess === original }
                }
            }
        }
    }

    private companion object {
        /**
         * One at a time, with a pause between tracks.
         *
         * Not a throughput decision — two were comfortably faster. Spotify
         * hands out one decryption key per file and refuses them when a session
         * asks too quickly, and a playlist fetched two at a time with no pause
         * tripped that within a dozen songs: librespot then sat out hold-offs
         * of twenty and thirty seconds, and the whole queue was slower than if
         * it had never hurried. This pace stays under it.
         */
        const val PARALLEL = 1

        /** Between one track and the next, to stay under the key limiter. */
        const val TRACK_GAP_MS = 350L

        /** How many songs' extras are caught up on in one turn of the loop. */
        const val EXTRAS_BATCH = 5

        /** Covers are small, so more of them fit in a turn. */
        const val COVER_BATCH = 12
        const val COVER_GAP_MS = 80L

        /**
         * How long to sit out a refusal that has already arrived.
         *
         * Longer than the gap because by this point Spotify has said no, and
         * librespot's own hold-off is already counting; asking again inside it
         * only confirms the pace it objected to.
         */
        const val THROTTLED_WAIT_MS = 20_000L

        const val NETWORK_POLL_MS = 1_500L

        /** How long to leave the engine alone before asking it again. */
        const val ENGINE_POLL_MS = 3_000L

        /** So a queue asleep on a long backoff still notices a new playlist. */
        const val MAX_SLEEP_MS = 30_000L

        /** The engine's own words, in downloads.rs. */
        val NETWORK_FAILURES = listOf(
            "CDN request failed", "CDN body failed", "the CDN did not answer in time", "metadata failed", "no CDN url",
            "could not find the file", "the download stopped short", "CDN answered 5", "CDN answered 408", "CDN answered 429",
        )
        /** Answers, not silences: the status codes that refuse, and librespot's words for a song it will not give (MetadataError). */
        val REFUSED = Regex("\\b(401|403|404|410|451)\\b|not ?found|marked as explicit|non-playable|duration can not be|empty response",
            RegexOption.IGNORE_CASE)
    }
}
