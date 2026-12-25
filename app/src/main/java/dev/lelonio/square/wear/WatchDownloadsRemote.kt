package dev.lelonio.square.wear

import android.util.Log
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataCoordinator
import dev.pampa.fluidify.wear.protocol.DownloadRequest
import dev.pampa.fluidify.wear.protocol.WatchDownloads
import dev.pampa.fluidify.wear.protocol.WearCodec
import dev.pampa.fluidify.wear.protocol.WearPaths
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * The phone's view of the watch's downloads, and its way of asking for more.
 *
 * The watch keeps the list and does the work; the phone reads the DataItem the
 * watch keeps current ([status]) and asks with a message ([request]). A request
 * made while the watch is out of reach waits here and goes with the next hello.
 */
class WatchDownloadsRemote(private val app: SquareApplication, private val link: WearLink, sendsReceipts: () -> Boolean,
    private val oldWatch: () -> String?) {

    private val prefs = app.getSharedPreferences("watch_downloads_remote", android.content.Context.MODE_PRIVATE)
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO + dev.lelonio.square.loggedFailures("WatchDownloads"))
    private val receipts = WatchDownloadReceipts(sendsReceipts) { request ->
        app.accountLocalData.captureOnline()?.let {
            it.requestSession == request.accountSession && it.namespace == request.accountNamespace
        } == true
    }
    fun onPlanAck(bytes: ByteArray) {
        WearCodec.decodeOrNull(dev.pampa.fluidify.wear.protocol.DownloadPlanAck.serializer(), bytes)?.let(receipts::onAck)
    }
    private val inventory = WatchDownloadStatusBoundary(
        capture = { capture()?.let { PendingWatchDownloads.Scope(it.namespace, it.requestSession) } },
        use = { scope, block ->
            val access = app.accountLocalData.captureRequest(scope.session)
            if (access != null && access.namespace == scope.namespace) app.accountLocalData.use(access, block)
        },
        read = { prefs.getString("status/$it", null) },
        write = { namespace, value -> check(prefs.edit().putString("status/$namespace", value).commit()) },
    )

    /** The watch's last word; null until a watch with downloads has spoken. */
    val status: StateFlow<WatchDownloads?> = inventory.status

    private val pending = PendingWatchDownloads(
        read = { namespace ->
            takeOldRequests(namespace)
            prefs.getString("$KEY_PENDING/$namespace", null)
        },
        write = { namespace, encoded ->
            if (!prefs.edit().putString("$KEY_PENDING/$namespace", encoded).commit()) {
                throw IOException("watch download requests could not be persisted")
            }
        },
        broadcast = { request ->
            receipts.deliver(request) { link.broadcast(WearPaths.DOWNLOAD_PLAN, WearCodec.encode(DownloadRequest.serializer(), request)) }
        },
        send = { nodeId, request ->
            receipts.deliver(request) { link.send(nodeId, WearPaths.DOWNLOAD_PLAN, WearCodec.encode(DownloadRequest.serializer(), request)) }
        },
        capture = { capture()?.let { PendingWatchDownloads.Scope(it.namespace, it.requestSession) } },
        current = { scope -> capture()?.let { it.namespace == scope.namespace && it.requestSession == scope.session } == true },
        online = { scope -> app.accountLocalData.captureOnline()?.let { it.namespace == scope.namespace && it.requestSession == scope.session } == true },
        use = { scope, block ->
            val access = app.accountLocalData.captureRequest(scope.session)
            if (access != null && access.namespace == scope.namespace) app.accountLocalData.use(access, block)
        },
    )

    init {
        app.accountLocalData.observe {
            inventory.accountChanged()
            pending.accountChanged()
            scope.launch { pending.refresh(); pending.flushBroadcast() }
        }
    }
    fun capture(): AccountLocalDataCoordinator.Access? = app.accountLocalData.capture()
    /**
     * How many requests are waiting for the watch to come back.
     *
     * A request made out of reach is kept and goes with the next hello, which is the right thing
     * and was also invisible: the list changed on screen as if the watch had been told. This is
     * what lets the Watch page say it has not been. Zero until [refresh] has read the preferences,
     * so that building this (with the bridge, in every process) does not touch the disk.
     */
    val waiting: StateFlow<Int> = pending.waiting

    fun keeps(uri: String): Boolean = status.value?.owners?.any { it.uri == uri } == true

    fun onStatus(bytes: ByteArray) = inventory.onStatus(bytes)

    /** By the watch's own word, and not by what was asked of it: it keeps [uri], and knows no song of it. */
    suspend fun hasNothingOf(uri: String): Boolean {
        if (inventory.reported == null) refresh()
        return inventory.reported?.owners?.any { it.uri == uri && it.tracks == 0 } == true
    }

    /** Reads what the Data Layer already holds, for a phone that was away when it changed. */
    suspend fun refresh() {
        pending.refresh()
        // No watch with the companion: nothing to read, and no Data Layer call made.
        if (!link.hasWatch()) return
        catchingNonCancel {
            link.read(WearPaths.DOWNLOAD_STATUS)?.let(::onStatus)
        }.onFailure { Log.i(TAG, "watch downloads not read: ${it.message}") }
    }

    /** Keep (or stop keeping) [uri] on the watch. Shown at once; the watch confirms with its next status. */
    suspend fun request(request: DownloadRequest, access: AccountLocalDataCoordinator.Access) {
        if (!app.accountLocalData.isCurrent(access)) return
        inventory.optimistic(PendingWatchDownloads.Scope(access.namespace, access.requestSession), request)
        pending.request(request, PendingWatchDownloads.Scope(access.namespace, access.requestSession))
    }

    /**
     * The requests 2.0.1 left waiting for the watch, under no name: put before those of [namespace], if they are its own
     * (see [OldWatchRequests]). Under the queue's own lock, and in one write: they are in one place or in the other.
     */
    private fun takeOldRequests(namespace: String) {
        val old = prefs.getString(KEY_PENDING, null)?.takeIf { !prefs.getBoolean(KEY_OLD_TAKEN, false) } ?: return
        val access = capture()?.takeIf { it.namespace == namespace && app.accountLocalData.wasThere(it) == true } ?: return
        val key = "$KEY_PENDING/$namespace"
        val taken = OldWatchRequests.take(old, prefs.getString(key, null), access.account.id) ?: return
        val written = prefs.edit().putString(key, taken.queue).putBoolean(KEY_OLD_TAKEN, true)
            .run { taken.left?.let { putString(KEY_PENDING, it) } ?: remove(KEY_PENDING) }.commit()
        if (!written) Log.w(TAG, "the requests of before stay where they are")
    }

    /**
     * A 2.0.1 watch was given a long list that is believed only when it is read twice alike, and would ask again in the
     * night: in a while it may be told to go through its downloads once more ([startOldWatch] decides, then). The list is
     * not believed any sooner for this.
     */
    fun askAgain(uri: String) {
        if (oldWatch() == null) return
        // A work and not a delay: with no screen on, the process may not be there in a minute.
        runCatching { WatchAskAgainWorker.schedule(app, uri) }.onFailure { Log.i(TAG, "not asked again: ${it.javaClass.simpleName}") }
    }

    /**
     * The start, for [uri]: a request with nothing in it, for which 2.0.1 changes nothing and goes through its downloads
     * (its WatchDownloads.onRequest).
     *
     * Only on the watch's word that it has no song of it: with songs to lose, the night's reading is worth more than this
     * one. A process the watch has just woken has heard nothing yet, so the Data Layer is read first; and when that has
     * nothing to say either, there is no hurry.
     */
    internal suspend fun startOldWatch(uri: String): Boolean {
        val node = oldWatch() ?: return false
        refresh()
        val said = inventory.reported ?: return false
        if (said.owners.any { it.uri == uri && it.tracks > 0 }) return false
        return link.send(node, WearPaths.DOWNLOAD_PLAN, WearCodec.encode(DownloadRequest.serializer(), DownloadRequest()))
    }

    /** What waited for the watch to come back. */
    suspend fun flushPending(nodeId: String) {
        pending.flush(nodeId)
    }

    private companion object {
        const val TAG = "WatchDownloadsRemote"
        const val KEY_PENDING = "pending"
        const val KEY_OLD_TAKEN = "pending_taken"
    }
}
