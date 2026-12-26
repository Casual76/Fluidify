package dev.pampa.fluidify.wear.downloads

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import dev.lelonio.square.nativecore.NativeBridge
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.protocol.ContextPage
import dev.pampa.fluidify.wear.protocol.PhoneDownloads
import dev.pampa.fluidify.wear.protocol.RpcMethod
import dev.pampa.fluidify.wear.protocol.logic.Transport
import dev.pampa.fluidify.wear.protocol.logic.TransportFacts
import dev.pampa.fluidify.wear.protocol.logic.TransportPlanner
import dev.pampa.fluidify.wear.protocol.logic.DownloadFailure
import dev.pampa.fluidify.wear.standalone.Route
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Works through what the watch should have and does not, one track at a time.
 *
 * For each track it asks the phone what it has (its sidecar: format and key)
 * and lets [TransportPlanner] order the ways to fetch it, then tries them in
 * that order: the watch's own Wi-Fi (with the phone's key when the phone has
 * the same file), the phone's file over Bluetooth, or the phone fetching it at
 * the watch's quality and relaying it. A way that cannot run now (no Wi-Fi came
 * up, the phone is away) falls through to the next.
 *
 * A pass is bounded ([PASS_MS]); what is left is the next pass's, which
 * WorkManager runs after a back-off. Track lists are refreshed from the phone
 * first, so a playlist edited there gains and loses tracks here too.
 */
class WatchDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val app get() = applicationContext as WearApp

    // Work names differ across phone sessions. They still share the same .part files and
    // native cancellation is by track, so join the old writer before starting a new one.
    override suspend fun doWork(): Result = passes.withLock { download() }

    private suspend fun download(): Result {
        val downloads = app.downloads
        val expected = inputData.getString("account") ?: return Result.success()
        val sessions = app.link.accountSessions
        val phoneAccount = sessions.capture()?.takeIf {
            it.namespace == expected && it.session == inputData.getString("phone-session")
        }
        var access = downloads.capture()
        val lineage = inputData.getString("local-lineage")
        if (lineage != null && access?.lineage != lineage) return Result.success()
        // A phone plan can bootstrap a first sign-in, but only through the live auth-grant path.
        if (access == null && phoneAccount != null) {
            if (!downloads.store.phoneEdit(sessions, phoneAccount) { it.owners.value.isNotEmpty() }) return Result.success()
            val engine = app.standalone.engine
            val lease = engine.acquireDownload() ?: return Result.retry()
            try {
                engine.awaitConnected(20_000L)
                access = downloads.capture()
            } finally { engine.releaseDownload(lease) }
        }
        val account = access?.takeIf { it.namespace == expected }
            ?: return if (phoneAccount != null && sessions.isCurrent(phoneAccount)) Result.retry() else Result.success()
        val store = downloads.store.forAccount(account)
        fun current() = downloads.authority.isCurrent(account)
        fun phoneCurrent() = current() && phoneAccount != null && sessions.isCurrent(phoneAccount)
        val started = System.currentTimeMillis()
        val phone = if (phoneCurrent()) app.link.reachablePhone() else null

        // A fresh look at the disk: the engine writes its own downloads, and what the store
        // remembered of the last pass may be old.
        store.invalidateAll()
        if (phone != null && phoneCurrent()) refreshTrackLists(store, phoneAccount!!)
        downloads.store.removeOrphans(account)
        val pending = store.pending()
        if (pending.isEmpty()) return downloads.finishPass(account, pending)
        if (store.bytesFree() < WatchDownloads.RESERVE_BYTES) {
            downloads.changed(schedule = false, paused = WatchDownloads.PAUSED_STORAGE, expected = account)
            downloads.publish(final = true)
            return Result.success()
        }

        val standalone = app.standalone
        val transfer = PhoneFileTransfer(applicationContext, store, downloads.authority, account, phoneAccount)
        var engineLease: String? = null
        var route: Route? = null
        var keysRefused = false
        val phoneFiles = if (phone != null && phoneCurrent()) phoneSidecars(store, pending, phoneAccount!!) else emptyMap()

        try {
            for (track in pending) {
                if (store.owners.value.isEmpty()) break
                if (!current()) return Result.success()
                if (System.currentTimeMillis() - started > PASS_MS || isStopped) break
                if (!store.wants(track) || store.has(track)) continue
                downloads.changed(schedule = false, active = track, expected = account)
                downloads.publish()

                val phoneSidecar = phoneFiles[track]
                val facts = TransportFacts(
                    phoneReachable = phone != null && phoneCurrent(),
                    phoneHasFile = phoneSidecar != null,
                    sameQuality = WatchDownloadStore.formatKbps(formatOf(phoneSidecar)) == downloads.qualityKbps,
                    preference = downloads.preference,
                )
                var done = false
                var attempted = false
                var unavailable = false
                for (attempt in TransportPlanner.plan(facts)) {
                    if (!current()) return Result.success()
                    if (!store.wants(track) || isStopped) break
                    if (attempt != Transport.WATCH_ALONE && !phoneCurrent()) continue
                    if (TransportPlanner.needsWatchNetwork(attempt)) {
                        if (attempt == Transport.WATCH_ALONE && keysRefused) continue
                        // Only after the preferred Bluetooth attempt failed (or Wi-Fi was explicitly selected).
                        val got = route ?: standalone.network.acquire(preferWifi = true).also { route = it }
                        if (got != Route.WIFI && got != Route.CELLULAR) continue
                        if (!store.wants(track)) break
                        if (engineLease == null) engineLease = standalone.engine.acquireDownload()
                        if (engineLease == null) continue
                        if (!store.wants(track)) break
                        if (!standalone.engine.awaitConnected(20_000L) || !current()) continue
                    }
                    val outcome = runCatching {
                        val cancel: (() -> Unit)? = if (TransportPlanner.needsWatchNetwork(attempt)) {
                            { NativeBridge.cancelDownload(track) }
                        } else null
                        store.transferWhileWanted(track, downloads.authority, account, cancel) {
                            attempted = true
                            when (attempt) {
                                Transport.WATCH_WITH_PHONE_KEY -> standalone.engine.download(account) {
                                    if (store.wants(track) && phoneCurrent()) NativeBridge.downloadWithSidecar(phoneSidecar!!)
                                }
                                Transport.WATCH_ALONE -> standalone.engine.download(account) {
                                    if (store.wants(track)) NativeBridge.downloadTrack(track, downloads.qualityKbps)
                                }
                                Transport.PHONE_FILE -> transfer.fetch(phone!!, track).getOrThrow()
                                Transport.PHONE_STAGED -> transfer.fetch(phone!!, track, stageKbps = downloads.qualityKbps).getOrThrow()
                            }
                        }
                    }
                    (outcome.exceptionOrNull() as? CancellationException)?.let { throw it }
                    if (!current()) return Result.success()
                    if (!store.wants(track)) break
                    if (outcome.isSuccess && store.has(track)) {
                        done = true
                        break
                    }
                    val message = outcome.exceptionOrNull()?.message.orEmpty()
                    unavailable = unavailable || DownloadFailure.unavailable(message)
                    Log.i(TAG, "$attempt failed for $track: $message")
                    // Spotify refusing keys is about the pace, not this track: stop asking for the rest of the pass.
                    if (message.contains(KEY_THROTTLED)) keysRefused = true
                }
                if (done) store.clearFailure(track)
                else if (attempted && unavailable && !keysRefused && !isStopped) store.recordFailure(track)
            }
        } finally {
            engineLease?.let { standalone.engine.releaseDownload(it) }
            if (route != null) standalone.network.release(preferWifi = true)
        }

        if (!current()) return Result.success()
        return downloads.finishPass(account, store.pending(), offline = phone == null && route != Route.WIFI)
    }

    /** Each kept owner's tracks as the phone reads them now. */
    private suspend fun refreshTrackLists(store: WatchDownloadFiles, phone: dev.pampa.fluidify.wear.link.PhoneAccountSession.Scope) {
        for (owner in store.owners.value) {
            val complete = CompleteTrackList.read(MAX_TRACKS, PAGE) { offset, limit ->
                if (store.owners.value.none { it === owner }) null
                else app.link.request(RpcMethod.Context(owner.uri, offset, limit), ContextPage.serializer(), expectedAccount = phone).getOrNull()
            } ?: continue
            app.link.accountSessions.use(phone) { store.follow(owner, complete) }
        }
    }

    /** The phone's sidecars for these tracks, where it has them. */
    private suspend fun phoneSidecars(store: WatchDownloadFiles, uris: List<String>, phone: dev.pampa.fluidify.wear.link.PhoneAccountSession.Scope): Map<String, String> =
        uris.chunked(QUERY).flatMap { chunk ->
            val lists = store.owners.value
            val wanted = chunk.filter { uri -> lists.any { uri in it.tracks } }
            if (wanted.isEmpty()) emptyList()
            else app.link.request(RpcMethod.Downloads(wanted), PhoneDownloads.serializer(), expectedAccount = phone).getOrNull()?.tracks.orEmpty()
        }.mapNotNull { download -> download.sidecar?.let { download.uri to it } }.toMap()

    private fun formatOf(sidecar: String?): String? = sidecar?.let {
        runCatching {
            dev.pampa.fluidify.wear.protocol.WearCodec.json.parseToJsonElement(it)
                .let { element -> (element as kotlinx.serialization.json.JsonObject)["format"] }
                ?.let { value -> (value as kotlinx.serialization.json.JsonPrimitive).content }
        }.getOrNull()
    }

    private companion object {
        val passes = Mutex()
        const val TAG = "WatchDownloads"

        /** Under WorkManager's ten minutes, with room to publish and let go. */
        const val PASS_MS = 8 * 60_000L
        const val PAGE = 200
        const val QUERY = 100
        const val MAX_TRACKS = 2_000

        /** native/src/downloads.rs KEY_THROTTLED. */
        const val KEY_THROTTLED = "audio keys are being refused"
    }
}

/** Backoff holds up the next keep in the chain. Only downloads can ask for it.
 * Files that would not go are tried again on the next pass or on the charger. */
internal suspend fun WatchDownloads.finishPass(
    account: WatchDownloadAuthority.Access,
    pending: List<String>,
    offline: Boolean = false,
): ListenableWorker.Result {
    val paused = WatchDownloads.PAUSED_OFFLINE.takeIf { offline && pending.isNotEmpty() }
    changed(schedule = false, paused = paused, expected = account)
    publish(final = true)
    return if (pending.isEmpty()) ListenableWorker.Result.success() else ListenableWorker.Result.retry()
}

/** Covers all transports, including a failed call which wrote only part of a track. */
internal suspend fun WatchDownloadFiles.transferWhileWanted(
    track: String,
    authority: WatchDownloadAuthority,
    account: WatchDownloadAuthority.Access,
    cancelNative: (() -> Unit)?,
    transfer: suspend () -> Unit,
) = coroutineScope {
    if (!wants(track)) return@coroutineScope
    val stop = if (cancelNative == null) null else launch {
        combine(authority.access, owners) { current, lists ->
            current !== account || lists.none { track in it.tracks }
        }.first { it }
        // Native clears an earlier cancellation on entry. Repeat until the blocking call
        // really returns, including when removal fell between our last check and entry.
        while (isActive) {
            runCatching { cancelNative() }
            delay(250)
        }
    }
    try {
        transfer()
    } finally {
        stop?.cancel()
        if (authority.isCurrent(account)) finishTransfer(track)
    }
}
