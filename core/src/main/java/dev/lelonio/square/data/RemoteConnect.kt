package dev.lelonio.square.data

import dev.lelonio.square.nativecore.NativeBridge
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * What the account is playing on its other devices.
 *
 * Square is a Connect device, so it is already told: Spotify pushes a cluster
 * update to every device of an account whenever anything changes anywhere, and
 * the engine surfaces one as an event. Nothing here polls, and nothing here
 * asks the Web API.
 *
 * An object rather than something injected, for the same reason the engine is
 * one: there is a single session behind it, and the parts that care about this
 * are spread from the service to the player screen.
 */
object RemoteConnect {

    /** This device's own id, read once the engine has a session. */
    private var ownId: String = ""

    /**
     * Soloist's Connect device while it is this phone's player (S5): the phone
     * is one device in the account's lists, Soloist's, and librespot's is
     * hidden (HIDE_DEVICE). Null while librespot is the phone's engine.
     */
    @Volatile
    private var soloistId: String? = null

    private val _soloistActive = MutableStateFlow(false)

    /**
     * Whether the account plays on Soloist's device, i.e. on this phone through
     * Soloist. Not "elsewhere": the phone's own player shows it (S5).
     */
    val soloistActive: StateFlow<Boolean> = _soloistActive.asStateFlow()

    /** Soloist's Connect id while it is this phone's player, null when it is not (SoloistLink). */
    fun setSoloistDevice(deviceId: String?) {
        val id = deviceId?.trim()?.takeIf { it.isNotEmpty() }
        if (id == soloistId) return
        soloistId = id
        // The engine keeps the last one: the account goes on naming it for a while after it has gone.
        if (id != null) runCatching { NativeBridge.setSiblingDevice(id) }
        // The lists already drawn say which device is this phone: told again.
        _devices.value = _devices.value.map { it.copy(isThisPhone = it.id == ownId || (id != null && it.id == id)) }
        if (id == null) _soloistActive.value = false
    }

    /** Whether [deviceId] is Soloist's device, this phone's while Soloist plays here. */
    fun isSoloist(deviceId: String): Boolean = deviceId.isNotEmpty() && deviceId == soloistId

    /** Soloist's Connect id while it is this phone's player. */
    val soloistDevice: String? get() = soloistId

    /**
     * Whether [active], the device the engine names as having the account's
     * playback when it is not this phone's librespot
     * ([NativeBridge.playbackElsewhereDevice]), is another device: not Soloist
     * ([soloist], its id) playing on this phone. Pure, so it is tested without
     * the engine.
     */
    fun isAnotherDevice(active: String?, soloist: String?): Boolean =
        !active.isNullOrEmpty() && active != soloist

    /**
     * Whether another device has the account's music right now: one reading
     * of the engine, compared with Soloist's id. Not [elsewhereActive] or
     * [soloistActive], which follow the cluster a moment late. False in manual
     * offline mode, which has no account to take anything from.
     */
    fun anotherDeviceNow(localSoloist: String? = soloistId): Boolean {
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull() ?: return false
        return runCatching {
            permit.dispatch { isAnotherDevice(NativeBridge.playbackElsewhereDevice, localSoloist) }
        }.getOrDefault(false)
    }

    private val _playback = MutableStateFlow<RemotePlayback?>(null)

    /**
     * The account's playback when it is happening somewhere else, null when it
     * is happening here or not at all.
     *
     * Deliberately null for this device: what plays here is the app's own
     * player, and two sources for one truth is how a seek bar ends up fighting
     * itself.
     */
    val playback: StateFlow<RemotePlayback?> = _playback.asStateFlow()

    private val _elsewhere = MutableStateFlow(false)

    /**
     * Whether the account's playback belongs to another device.
     *
     * The engine's own answer, kept here so the screen can read it without a
     * JNI call on every frame. This is the one fact everything else is decided
     * from, which is how go-librespot is built: one boolean, and no guessing
     * around it.
     */
    val elsewhereActive: StateFlow<Boolean> = _elsewhere.asStateFlow()

    private val _here = MutableStateFlow<RemotePlayback?>(null)

    /**
     * The account's playback when this phone is the one doing it.
     *
     * The mirror image of [playback], and it exists because being handed
     * playback is something that happens *to* this app: another client presses
     * "Square" in its own device list, Spotify sends the engine a transfer, and
     * the engine starts playing a track the app knows nothing about. This is
     * where it finds out what it is playing and, more importantly, what queue it
     * came from.
     */
    val here: StateFlow<RemotePlayback?> = _here.asStateFlow()

    private val _devices = MutableStateFlow<List<RemoteDevice>>(emptyList())

    /** Everything the account can play on, this phone included. */
    val devices: StateFlow<List<RemoteDevice>> = _devices.asStateFlow()

    private val _queue = MutableStateFlow(RemoteQueue())

    /**
     * The queue around what the account's active device is playing.
     *
     * The account publishes a window of it with every state: some dozens of
     * tracks before and after the current one, in the order they will play,
     * shuffle included. It is the only copy of that queue anyone but the
     * playing device can get, since a context can be one Spotify makes rather
     * than stores. Kept whether the playback is here or elsewhere; the player
     * draws it only for elsewhere, where it has no queue of its own to show.
     */
    val queue: StateFlow<RemoteQueue> = _queue.asStateFlow()

    data class Projection(
        val playback: RemotePlayback?,
        val queue: RemoteQueue,
        val permit: SpotifyNetworkPolicy.Permit?,
        // Ownership and device ID from the same Connect update, even without track metadata.
        val elsewhere: Boolean = false,
        val activeDeviceId: String? = null,
    )
    private val _projection = MutableStateFlow(Projection(null, RemoteQueue(), null))
    val projection = _projection.asStateFlow()

    private val policyBinding = SpotifyNetworkPolicy.observe { manual -> if (manual) clear() }

    /**
     * A handover asked for from outside the app's own screens.
     *
     * The phone's output switcher lists the account's devices through
     * [dev.lelonio.square.playback.ConnectRouteProvider], and a choice made
     * there has to move the music the same way the app's picker does — which
     * needs the player, for where the song is. The provider posts the choice
     * here and the playback service, which has the player, carries it out.
     */
    sealed class TransferRequest {
        /**
         * Send playback to another device. [done], when given, hears whether the device took it,
         * for a caller (the watch) that has to know.
         */
        data class To(
            val deviceId: String,
            val lease: ConnectCommandLease,
            val done: kotlinx.coroutines.CompletableDeferred<Boolean>? = null,
        ) : TransferRequest() {
            fun isLive() = done?.isActive != false
            fun check() {
                lease.check()
                if (!isLive()) throw kotlinx.coroutines.CancellationException("Transfer request ended")
            }
            fun <T> dispatch(block: () -> T): T = lease.dispatch(::isLive, block)
        }

        /** Bring playback back to this phone. Legacy fire-and-forget caller. */
        data object Here : TransferRequest()

        /** Positive completion means the requested track is actually playing on this phone. */
        data class HereConfirmed(
            val done: CompletableDeferred<Boolean>,
            val isCurrent: () -> Boolean,
        ) : TransferRequest()
    }

    private val _requests = MutableSharedFlow<TransferRequest>(extraBufferCapacity = 4)

    /** Handovers asked for from outside; see [TransferRequest]. */
    val requests: SharedFlow<TransferRequest> = _requests.asSharedFlow()

    /** Hands [request] to the playback service. False when there is no service to take it. */
    fun request(request: TransferRequest): Boolean =
        _requests.subscriptionCount.value > 0 && _requests.tryEmit(request)

    /**
     * Sends once, then awaits playback acquisition, never just an emission receipt.
     * Closing the completion on every exit fences queued or suspended consumers after timeout/cancellation.
     */
    suspend fun requestHere(isCurrent: () -> Boolean, timeoutMs: Long = 7_000): Boolean {
        val done = CompletableDeferred<Boolean>()
        try {
            return withTimeoutOrNull(timeoutMs) {
                currentCoroutineContext().ensureActive()
                if (!isCurrent()) return@withTimeoutOrNull false
                _requests.subscriptionCount.first { it > 0 }
                if (!isCurrent()) return@withTimeoutOrNull false
                if (!request(TransferRequest.HereConfirmed(done, isCurrent))) return@withTimeoutOrNull false
                done.await() && isCurrent()
            } ?: false
        } finally { done.complete(false) }
    }

    /** Whether an id is this phone's own: librespot's, or Soloist's while it plays here (S5). */
    fun isThisPhone(deviceId: String): Boolean {
        if (isSoloist(deviceId)) return true
        if (ownId.isEmpty()) ownId = NativeBridge.deviceId()
        return deviceId.isNotEmpty() && deviceId == ownId
    }

    /** Reads the cluster of the current native account scope for Soloist's identity check. */
    fun readDeviceIds(): List<String> = parseDevices(NativeBridge.remoteDevices()).map { it.id }

    /** Called on every `cluster` event from the engine. */
    fun refresh() {
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull() ?: return
        runCatching { permit.dispatch { refreshAdmitted(permit) } }
    }

    private fun refreshAdmitted(permit: SpotifyNetworkPolicy.Permit) {
        if (ownId.isEmpty()) {
            ownId = NativeBridge.deviceId()
        }

        permit.check()
        val devices = runCatching { parseDevices(NativeBridge.remoteDevices()) }
            .getOrDefault(emptyList())

        val state = runCatching { JSONObject(NativeBridge.remoteState()) }.getOrNull()
        val active = state?.optString("activeDevice").orEmpty()
        val playback = state?.let { read(it, active) }?.filled()

        // Asked of the engine, not worked out from the id in the update.
        //
        // The two disagree exactly when it matters: after playback is handed to
        // this phone it starts playing at once, while the account goes on naming
        // the device it came from until that device lets go. Comparing ids meant
        // the app believed the account and not its own ears.
        val place = placement(NativeBridge.playbackElsewhere, active, soloistId)
        val queue = runCatching { parseQueue(NativeBridge.remoteQueue()) }.getOrDefault(RemoteQueue())
        permit.admit {
            _devices.value = devices
            _elsewhere.value = place.elsewhere
            _soloistActive.value = place.onSoloist
            _playback.value = playback?.takeIf { place.elsewhere }
            _here.value = playback?.takeIf { place.here }
            _queue.value = queue
            _projection.value = Projection(_playback.value, queue, permit, place.elsewhere, active.ifEmpty { null })
        }
    }

    /** Where the account's music is, as the app sees it; see [placement]. */
    internal data class Placement(val elsewhere: Boolean, val onSoloist: Boolean, val here: Boolean)

    /**
     * Soloist playing on this phone is another device to librespot's session, but not to the
     * listener (S5): not elsewhere, and not "here" either, which would make librespot adopt
     * the queue that Soloist plays. Soloist's player shows it. Pure: the engine's word
     * ([nativeElsewhere]) and the ids, so it is tested without the engine.
     */
    internal fun placement(nativeElsewhere: Boolean, active: String, soloistId: String?): Placement {
        val onSoloist = soloistId != null && active.isNotEmpty() && active == soloistId
        val elsewhere = nativeElsewhere && !onSoloist
        return Placement(elsewhere, onSoloist, here = !elsewhere && active.isNotEmpty() && !onSoloist)
    }

    private fun parseQueue(json: String): RemoteQueue {
        val root = JSONObject(json)
        val array = root.optJSONArray("tracks") ?: return RemoteQueue()
        val items = (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            RemoteQueueItem(
                uri = item.optString("uri"),
                uid = item.optString("uid"),
                title = item.optString("title"),
                artist = item.optString("artist"),
                album = item.optString("album"),
                coverUri = item.optString("coverUri"),
            ).filled()
        }
        return RemoteQueue(items, root.optInt("index").coerceIn(0, maxOf(0, items.lastIndex)))
    }

    /**
     * Replaces what is known about the tracks in the queue, with more of it.
     *
     * The window carries whatever the playing device put beside each uri, and
     * that is often only the uri. What was looked up is remembered by uri, so
     * the next state update — which rebuilds the whole window — does not
     * forget it again.
     */
    fun describeQueue(described: List<RemoteQueueItem>) {
        for (item in described) {
            if (item.title.isNotEmpty()) knownItems[item.uri] = item
        }
        val current = _queue.value
        _queue.value = current.copy(items = current.items.map { it.filled() })
        _projection.value = _projection.value.copy(queue = _queue.value)
    }

    /** Titles, artists and covers looked up for tracks in the window, by uri. */
    private val knownItems = mutableMapOf<String, RemoteQueueItem>()

    private fun RemoteQueueItem.filled(): RemoteQueueItem {
        val earlier = knownItems[uri] ?: return this
        return copy(
            title = title.ifEmpty { earlier.title },
            artist = artist.ifEmpty { earlier.artist },
            album = album.ifEmpty { earlier.album },
            coverUri = coverUri.ifEmpty { earlier.coverUri },
            durationMs = if (durationMs > 0L) durationMs else earlier.durationMs,
            explicit = explicit || earlier.explicit,
        )
    }

    private fun read(state: JSONObject, active: String): RemotePlayback? {
        if (active.isEmpty()) return null
        return RemotePlayback(
            deviceId = active,
            deviceName = state.optString("deviceName"),
            uri = state.optString("uri"),
            title = state.optString("title"),
            artist = state.optString("artist"),
            album = state.optString("album"),
            coverUri = state.optString("coverUri"),
            contextUri = state.optString("contextUri"),
            positionMs = state.optLong("positionMs"),
            durationMs = state.optLong("durationMs"),
            playing = state.optBoolean("playing"),
            shuffle = state.optBoolean("shuffle"),
            repeatContext = state.optBoolean("repeatContext"),
            repeatTrack = state.optBoolean("repeatTrack"),
        )
    }

    /**
     * Replaces what is known about the playback elsewhere, with more of it.
     *
     * The cluster carries a track's title and artist as metadata beside the
     * uri, and whether it carries them at all is up to whichever client is
     * playing: some publish everything, some publish the uri and little else.
     * The uri is always there, so the rest can be looked up; this is where the
     * answer comes back.
     */
    fun describe(playback: RemotePlayback) {
        known[playback.uri] = playback
        if (_playback.value?.uri != playback.uri) return
        _playback.value = playback
        _projection.value = _projection.value.copy(playback = playback)
    }

    /**
     * Titles, artists and covers looked up for tracks the cluster named without
     * describing, kept by uri.
     *
     * Remembered here rather than only where the answer was needed, because
     * every cluster update rebuilds the state from what the other device
     * published: without this the notification kept the filled-in version while
     * the screen, reading the same flow a moment later, went back to a song
     * with no artist.
     */
    private val known = mutableMapOf<String, RemotePlayback>()

    /** What was learned about this track earlier, over what arrived now. */
    private fun RemotePlayback.filled(): RemotePlayback {
        val earlier = known[uri] ?: return this
        return copy(
            title = title.ifEmpty { earlier.title },
            artist = artist.ifEmpty { earlier.artist },
            album = album.ifEmpty { earlier.album },
            coverUri = coverUri.ifEmpty { earlier.coverUri },
        )
    }

    /** Forgets everything. For a session ending, where none of it is true any more. */
    fun clear() {
        failedRemoval = null
        _elsewhere.value = false
        _soloistActive.value = false
        // A session ending: Soloist's device is nobody's phone until it is told again.
        soloistId = null
        _playback.value = null
        _here.value = null
        _devices.value = emptyList()
        _queue.value = RemoteQueue()
        _projection.value = Projection(null, RemoteQueue(), null)
    }

    private fun parseDevices(json: String): List<RemoteDevice> {
        val array = JSONArray(json)
        return (0 until array.length()).map { index ->
            val device = array.getJSONObject(index)
            val id = device.optString("id")
            RemoteDevice(
                id = id,
                name = device.optString("name"),
                type = device.optString("type"),
                volume = device.optInt("volume", -1).takeIf { it in 0..65_535 } ?: -1,
                active = device.optBoolean("active"),
                isThisPhone = id == ownId || isSoloist(id),
            )
        }
    }

    // --- Commands ---
    //
    // Worded the way Spotify's own clients word them, because that is what the
    // device on the other end is written to obey. Each one blocks on a request
    // to the access point, so none of them may be called from the main thread.

    fun play(deviceId: String) = command(deviceId, "resume")

    fun pause(deviceId: String) = command(deviceId, "pause")

    /** Use the account and network of the tap, without opening a second scope on the worker. */
    fun setPlaying(deviceId: String, playing: Boolean, lease: ConnectCommandLease, stillCurrent: () -> Boolean): Boolean =
        send(deviceId, commandBody(if (playing) "resume" else "pause")) { request ->
            // A handover after the HTTP receipt cannot turn an accepted command into a refusal.
            var accepted = false
            try {
                lease.dispatch(stillCurrent) { request(); accepted = true }
            } catch (failure: Exception) {
                if (!accepted) throw failure
            }
        }

    fun next(deviceId: String) = command(deviceId, "skip_next")

    fun previous(deviceId: String) = command(deviceId, "skip_prev")

    fun seek(deviceId: String, positionMs: Long) =
        send(deviceId, """{"command":{"endpoint":"seek_to","value":$positionMs}}""")

    /**
     * Jumps the other device to a track later in its queue.
     *
     * The same word as a skip, with the track named: the device steps forward
     * until that one is current, which is how the official clients play a
     * queued song out of order. Only forward, because that is what the
     * protocol offers; see [playFrom] for the other direction.
     */
    fun skipToNext(deviceId: String, item: RemoteQueueItem) {
        val track = org.json.JSONObject()
            .put("uri", item.uri)
            .apply { if (item.uid.isNotEmpty()) put("uid", item.uid) }
        send(deviceId, """{"command":{"endpoint":"skip_next","track":$track}}""")
    }

    /**
     * Starts the other device's context again at one of its tracks.
     *
     * For a track earlier in the window, which a skip cannot reach. The same
     * command the web player sends when a row of the playing playlist is
     * tapped: the context, and where in it to begin. A queue with no context
     * behind it — a search result, a bare list — cannot be restarted this
     * way, and the caller falls back to a plain previous.
     */
    fun playFrom(deviceId: String, contextUri: String, item: RemoteQueueItem) {
        val context = org.json.JSONObject()
            .put("uri", contextUri)
            .put("url", "context://$contextUri")
            .put("metadata", org.json.JSONObject())
        val skipTo = org.json.JSONObject()
            .put("track_uri", item.uri)
            .apply { if (item.uid.isNotEmpty()) put("track_uid", item.uid) }
        val options = org.json.JSONObject()
            .put("license", "premium")
            .put("skip_to", skipTo)
            .put("player_options_override", org.json.JSONObject())
        val origin = org.json.JSONObject()
            .put("feature_identifier", "playlist")
            .put("feature_version", "1.0")
        send(
            deviceId,
            """{"command":{"endpoint":"play","context":$context,"options":$options,""" +
                """"play_origin":$origin}}""",
        )
    }

    /**
     * Puts a track at the end of the other device's queue, or next after this one.
     *
     * The protocol's own word for it, and the one command in this family that
     * needs nothing of what the device already holds: a queued track is handed
     * over on its own, marked as queued, and the device inserts it where a
     * queued track goes. `provider` and the `is_queued` flag are both said,
     * because that pair is what every other client reads to draw the row as
     * something put there by hand rather than as part of the playlist.
     */
    fun addToQueue(deviceId: String, uri: String) {
        send(deviceId, queueAddition(uri))
    }

    internal fun addToQueueWithReceipt(
        deviceId: String,
        uri: String,
        permit: SpotifyNetworkPolicy.Permit,
        admission: (() -> Unit) -> Unit,
        send: (String, String) -> Unit,
    ): Boolean {
        var accepted = false
        try {
            permit.dispatchWithAdmission(admission, requireNativeScope = true) {
                send(deviceId, queueAddition(uri))
                accepted = true
            }
        } catch (failure: Exception) {
            // A revocation after Connect accepted the write cannot undo it.
            if (!accepted) throw failure
        }
        return accepted
    }

    private fun queueAddition(uri: String): String {
        val track = org.json.JSONObject()
            .put("uri", uri)
            .put("provider", "queue")
            .put("metadata", org.json.JSONObject().put("is_queued", "true"))
        return """{"command":{"endpoint":"add_to_queue","track":$track}}"""
    }

    private data class FailedRemoval(val device: String, val uid: String, val uri: String, val started: Long)
    @Volatile private var failedRemoval: FailedRemoval? = null

    fun removalFailed(device: String, uid: String?, uri: String, since: Long): Boolean =
        failedRemoval?.let { it.device == device && it.uid == uid && it.uri == uri && it.started >= since } == true

    /**
     * Takes a track out of the other device's queue.
     *
     * Unlike everything else here the body is not written at this end: the only
     * queue edit the protocol has is `set_queue`, which replaces the whole list
     * on the other device, and the list it has to be given is the one that
     * device published. That lives on the native side with the cluster, so the
     * command is built there; see [NativeBridge.remoteQueueEdit].
     */
    fun removeFromQueue(deviceId: String, item: RemoteQueueItem, started: Long = System.nanoTime()) {
        if (item.uid.isEmpty()) {
            android.util.Log.w(TAG, "cannot edit a queue row without a uid")
            return
        }
        var accepted = false
        runCatching { SpotifyNetworkPolicy.capture().dispatch {
            NativeBridge.remoteQueueEdit(deviceId, "remove", item.uid)
            accepted = true
        } }.onFailure {
            if (!accepted) failedRemoval = FailedRemoval(deviceId, item.uid, item.uri, started)
            android.util.Log.w(TAG, "could not remove queued item: ${it.javaClass.simpleName}")
        }
    }

    /**
     * Moves a track within the other device's queue.
     *
     * [before] is the track it should end up in front of; null puts it last.
     * Stated as a neighbour rather than as a position because that is what
     * survives the round trip: by the time the command lands the device may
     * have moved on a track, and a number would then mean somewhere else.
     */
    fun moveInQueue(deviceId: String, item: RemoteQueueItem, before: RemoteQueueItem?) {
        if (item.uid.isEmpty() || before?.uid?.isEmpty() == true) {
            android.util.Log.w(TAG, "cannot edit a queue row without a uid")
            return
        }
        runCatching {
            SpotifyNetworkPolicy.capture().dispatch { NativeBridge.remoteQueueEdit(deviceId, "move", item.uid, before?.uid.orEmpty()) }
        }.onFailure { android.util.Log.w(TAG, "could not move queued item: ${it.javaClass.simpleName}") }
    }

    fun setShuffle(deviceId: String, shuffle: Boolean) =
        send(deviceId, """{"command":{"endpoint":"set_shuffling_context","value":$shuffle}}""")

    fun setRepeat(deviceId: String, context: Boolean, track: Boolean) {
        send(
            deviceId,
            """{"command":{"endpoint":"set_options","repeating_context":$context,""" +
                """"repeating_track":$track}}""",
        )
    }

    /** False is observable by every caller; the device list remains the last confirmed cluster. */
    fun setVolume(deviceId: String, volume: Int): Boolean =
        i11RemoteVolume(deviceId, volume, NativeBridge::remoteVolume).also { applied ->
            if (!applied) android.util.Log.w(TAG, "remote volume was refused")
        }

    /** Account admission covers session pinning, never the blocking HTTP round trip. */
    fun setVolume(deviceId: String, volume: Int, admission: (() -> Unit) -> Unit): Boolean =
        i11AdmittedRemoteVolume(deviceId, volume, admission, NativeBridge::remoteVolume)

    fun setVolume(deviceId: String, volume: Int, permit: SpotifyNetworkPolicy.Permit,
        admission: (() -> Unit) -> Unit): Boolean =
        i11AdmittedRemoteVolume(deviceId, volume, permit, admission, NativeBridge::remoteVolume)

    /**
     * Moves playback to another device, this phone included.
     *
     * The command goes *to* the device that should take over, which is how the
     * protocol reads: a device is told to take the account's playback, not told
     * to give it away.
     */
    fun transferTo(deviceId: String): Boolean {
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull() ?: return false
        return transferTo(deviceId, ConnectCommandLease(permit, { true }, { it() }, requireNativeScope = false))
    }

    fun transferTo(deviceId: String, lease: ConnectCommandLease, stillCurrent: () -> Boolean = { true }): Boolean {
        // Soloist's device is this phone too, but another device to the account: a real transfer.
        if (isThisPhone(deviceId) && !isSoloist(deviceId)) {
            // Coming back here is not a request to the server. A device cannot
            // address a command to itself: it goes out to the access point and
            // comes back refused, which is why choosing Square in the list did
            // nothing at all.
            return runCatching { lease.dispatch(stillCurrent) { NativeBridge.takeOver() } }
                .onFailure { android.util.Log.w(TAG, "could not take playback back", it) }
                .isSuccess
        }
        // Spotify's transfer call: it carries the state over. Tried again once after a pause,
        // because the one failure seen in practice is a device the account has not finished
        // listing — a watch whose engine came up a moment ago answers 404 for a few seconds.
        var failure: Throwable? = null
        repeat(TRANSFER_ATTEMPTS) { attempt ->
            if (!lease.isCurrent() || !stillCurrent()) return false
            if (attempt > 0) Thread.sleep(TRANSFER_RETRY_MS)
            val outcome = runCatching { lease.dispatch(stillCurrent) { NativeBridge.transferTo(deviceId) } }
            if (outcome.isSuccess) return true
            failure = outcome.exceptionOrNull()
        }
        android.util.Log.w(TAG, "transfer refused: ${failure?.javaClass?.simpleName}")
        // The "transfer" player command, as a last resort for a device the transfer call does not
        // reach. It carries no state: a librespot device (the watch) refuses it with a 400, which
        // used to be the error reported, hiding the real one above.
        return runCatching { lease.dispatch(stillCurrent) {
            NativeBridge.remoteCommand(deviceId,
                """{"command":{"endpoint":"transfer","transfer_options":{"restore_paused":"restore"}}}""")
        } }.isSuccess
    }

    /**
     * Waits until the account has answered a state update newer than [before] (a value of
     * [NativeBridge.stateAcks] read before the change), or [timeoutMs] has passed.
     *
     * For a handover right after the queue was republished: the change is batched and can take
     * over a second to land on a slow network, and a transfer that overtakes it carries the state
     * from before. A fixed sleep was a guess that was either too long or not long enough.
     */
    suspend fun awaitStatePublished(before: Long, timeoutMs: Long = STATE_WAIT_MS) {
        kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
            while (NativeBridge.stateAcks <= before) kotlinx.coroutines.delay(STATE_POLL_MS)
        }
    }

    private fun commandBody(endpoint: String) = """{"command":{"endpoint":"$endpoint"}}"""

    private fun command(deviceId: String, endpoint: String) = send(deviceId, commandBody(endpoint))

    private fun send(deviceId: String, body: String,
        dispatch: (() -> Unit) -> Unit = { SpotifyNetworkPolicy.capture().dispatch(it) },
    ): Boolean =
        runCatching { dispatch { NativeBridge.remoteCommand(deviceId, body) } }
            // Not the body: it can carry what is being played, and logs are no place for that.
            .onFailure { android.util.Log.w(TAG, "command failed: ${it.javaClass.simpleName}") }
            .isSuccess

    private const val TAG = "RemoteConnect"
    private const val TRANSFER_ATTEMPTS = 2
    private const val TRANSFER_RETRY_MS = 1_500L
    private const val STATE_WAIT_MS = 2_000L
    private const val STATE_POLL_MS = 40L
}

/** Playback happening on another of the account's devices. */
data class RemotePlayback(
    val deviceId: String,
    val deviceName: String,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    /**
     * The cover as the cluster carries it, which is a plain https URL to
     * i.scdn.co and not the `spotify:image:` form the rest of the protocol uses.
     */
    val coverUri: String,
    /** The playlist or album the other device is playing from, if any. */
    val contextUri: String,
    val positionMs: Long,
    val durationMs: Long,
    val playing: Boolean,
    val shuffle: Boolean,
    val repeatContext: Boolean,
    val repeatTrack: Boolean,
) {
    /**
     * The cover as something that can actually be fetched.
     *
     * The cluster sends a URL already. It was being treated as a
     * `spotify:image:` uri and cut at the last colon, which turned
     * `https://i.scdn.co/…` into `//i.scdn.co/…` and fetched nothing: the
     * artwork went missing everywhere the moment another device took over.
     * Both forms are accepted, since only one of them is documented anywhere
     * and neither is promised.
     */
    val coverUrl: String
        get() = when {
            coverUri.isEmpty() -> ""
            coverUri.startsWith("http") -> coverUri
            else -> "https://i.scdn.co/image/${coverUri.substringAfterLast(':')}"
        }

    /**
     * The playlist or album behind this playback, or null when there is none.
     *
     * `spotify:web-api` is not one. It is the placeholder librespot publishes
     * for a queue handed over as a bare list of track URIs, and asking Spotify
     * to resolve it answers 400: it was taken for a playlist twice, once when
     * bringing playback back to this phone and once when filling in a queue
     * handed to it, and both simply failed. `spotify:internal:` is the same
     * kind of name, as the official player gives it.
     */
    val realContext: String?
        get() = playableContext(contextUri)
}

/** What librespot publishes in place of a context it does not have. */
const val WEB_API_CONTEXT = "spotify:web-api"

/**
 * [uri] if Spotify may know it, null for a name a player made up: librespot's for a bare list of songs or for a
 * transfer that names no context, the official player's own. Not a list of the kinds that are real: stations,
 * collections and searches are as well.
 */
fun playableContext(uri: String?): String? = uri?.takeIf {
    it.startsWith("spotify:") && !it.startsWith(WEB_API_CONTEXT) &&
        !it.startsWith("spotify:internal:") && it != "spotify:unknown"
}

/** One track in the window the account publishes around its playback. */
data class RemoteQueueItem(
    val uri: String,
    /** The account's own id for this occurrence, which tells two copies apart. */
    val uid: String,
    val title: String,
    val artist: String,
    val album: String,
    /** As the cluster carries it: a plain URL, or a `spotify:image:` uri. */
    val coverUri: String,
    /** Zero until it is looked up: the cluster never says it. */
    val durationMs: Long = 0L,
    /** Rated explicit, as far as it has been looked up. */
    val explicit: Boolean = false,
) {
    val coverUrl: String
        get() = when {
            coverUri.isEmpty() -> ""
            coverUri.startsWith("http") -> coverUri
            else -> "https://i.scdn.co/image/${coverUri.substringAfterLast(':')}"
        }
}

/** The window itself, with the current track's place in it. */
data class RemoteQueue(
    val items: List<RemoteQueueItem> = emptyList(),
    val index: Int = 0,
) {
    val current: RemoteQueueItem? get() = items.getOrNull(index)
}

/** One device the account can play on. */
data class RemoteDevice(
    val id: String,
    val name: String,
    /** librespot's own spelling of the device type: `Smartphone`, `Computer`. */
    val type: String,
    /** Raw 0..65535, or -1 if the device does not publish a volume. */
    val volume: Int,
    val active: Boolean,
    val isThisPhone: Boolean,
)
