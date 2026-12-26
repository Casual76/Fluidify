package dev.lelonio.square.nativecore

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.buildJsonArray

/**
 * Events pushed from the librespot engine. Called on a native tokio worker
 * thread, never on the main thread — implementations must marshal themselves.
 */
interface NativeEvents {
    /**
     * @param type one of `loading`, `playing`, `paused`, `position`, `stopped`,
     *   `end_of_track`, `unavailable`, `cluster`, `session`, `connect_volume`, `download_progress`,
     *   `download_done`
     * @param uri the Spotify URI the event refers to, possibly empty
     * @param positionMs playback position, 0 for events that carry no position.
     *   The download events reuse it for their own number: per mille done for
     *   `download_progress`, the size in bytes for `download_done`. `session`
     *   uses it for the outcome of a handshake: [NativeBridge.SESSION_CONNECTED],
     *   [NativeBridge.SESSION_FAILED] or [NativeBridge.SESSION_PREMIUM_REQUIRED].
     *   `unavailable` says with it whether the song can ever play here:
     *   [NativeBridge.SONG_UNPLAYABLE], or 0 when it only did not load.
     */
    fun onEvent(type: String, uri: String, positionMs: Long)
    /** Exact origin revision, retained while the receiver posts onto its own thread. */
    fun onLeasedEvent(type: String, uri: String, positionMs: Long, revision: Long) {
        if (dev.lelonio.square.data.SpotifyNetworkPolicy.isCurrent(revision)) onEvent(type, uri, positionMs)
    }
}

/**
 * Thin JNI surface over the Rust playback core.
 *
 * All methods throw [IllegalStateException] with the native error message on
 * failure. None of them block on network I/O except [start], which completes
 * the Spotify access-point handshake and must not be called from the main
 * thread.
 */
object NativeBridge {

    init {
        System.loadLibrary("squarecore")
    }

    /**
     * Publishes the application [android.content.Context] to the native side so
     * cpal can open an AAudio stream. Call once, before [start].
     */
    fun initContext(context: android.content.Context) =
        nativeInitContext(context.applicationContext)

    /**
     * Registers the object the native sink writes PCM to.
     *
     * Must be called before [start]; the sink has nowhere to send audio without
     * it. The object must expose `start()`, `stop()` and
     * `write(ByteBuffer, Int, Int, Int)` — see `native/src/sink.rs`.
     */
    fun setAudioOutput(output: Any) = nativeSetAudioOutput(output)

    /**
     * What the Connect device says it is in the account's device list, for the
     * next [start]: librespot's own names, "smartphone" (the default) or
     * "smartwatch" for the watch build. Throws on a name librespot does not know.
     */
    fun setDeviceType(kind: String) = nativeSetDeviceType(kind)

    /**
     * Builds the player and starts connecting.
     *
     * Returns as soon as there is a player, which is at once, for a device
     * that has logged in before: the handshake runs in the background and its
     * outcome arrives as a `session` event, while anything downloaded plays in
     * the meantime and anything streamed waits for the session inside the
     * engine. A device that has never logged in has only the token to go on
     * and nothing to play meanwhile, so for it this blocks on the handshake
     * and throws when it fails.
     *
     * @param clientId must match the client id the [accessToken] was issued for,
     *   otherwise login5 rejects the token. Pass an empty string to fall back to
     *   the platform default baked into librespot.
     * @param credentialsDir where librespot persists reusable credentials —
     *   required, not optional: catalogue requests fail without it
     * @param cacheDir writable directory for librespot's temporary audio files
     */
    fun start(
        clientId: String,
        deviceName: String,
        /**
         * This phone's Connect id, the same on every launch.
         *
         * Chosen and kept by the app because librespot's own default is a fresh
         * one per session, which shows the account a brand new device every time
         * the engine starts.
         */
        deviceId: String,
        accessToken: String,
        credentialsDir: String,
        cacheDir: String,
        /** What language Spotify should answer in, as a bare tag: `it`, `en`. */
        language: String,
        /**
         * Which file to ask for: 96, 160 or 320 kbps. The starting value:
         * [setBitrate] and [setQuality] change it in place later.
         */
        bitrateKbps: Int,
        /**
         * How long one track dissolves into the next, in milliseconds; zero is
         * off. Fixed for the life of the engine for the same reason as the
         * bitrate: it belongs to the player's configuration.
         */
        crossfadeMs: Int,
        listener: NativeEvents,
    ) = nativeStart(
        clientId,
        deviceName,
        deviceId,
        accessToken,
        credentialsDir,
        cacheDir,
        language,
        bitrateKbps,
        crossfadeMs,
        listener,
    )

    /** Creates the same native player without token refresh, authentication or Connect. */
    fun startLocal(clientId: String, deviceName: String, deviceId: String,
        credentialsDir: String, cacheDir: String, language: String, bitrateKbps: Int,
        crossfadeMs: Int, sourceJson: String, revision: Long, manual: Boolean,
        listener: NativeEvents): Long = nativeStartLocal(clientId, deviceName, deviceId,
            credentialsDir, cacheDir, language, bitrateKbps, crossfadeMs, sourceJson,
            revision, manual, LeasedEvents(listener))

    private class LeasedEvents(private val target: NativeEvents) : NativeEvents {
        override fun onEvent(type: String, uri: String, positionMs: Long) {
            if (!type.startsWith("leased:")) { target.onEvent(type, uri, positionMs); return }
            val fields = type.split(':', limit = 3)
            val revision = fields.getOrNull(1)?.toLongOrNull() ?: return
            if (fields.size == 3) target.onLeasedEvent(fields[2], uri, positionMs, revision)
        }
    }

    fun applyNetworkSnapshot(handle: Long, revision: Long, manual: Boolean): Long =
        nativeApplyNetworkSnapshot(handle, revision, manual)
    fun ensureOnline(handle: Long, revision: Long, accessToken: String) =
        nativeEnsureOnline(handle, revision, accessToken)
    /** Synchronous dispatch scope: JNI cannot silently capture a later ON -> OFF revision. */
    fun enterNetworkScope(handle: Long, revision: Long): AutoCloseable {
        nativePushNetworkScope(handle, revision)
        return AutoCloseable { nativePopNetworkScope() }
    }
    private external fun nativePushNetworkScope(handle: Long, revision: Long)
    private external fun nativePopNetworkScope()
    fun retireNetworkOwner(handle: Long) = nativeRetireNetworkOwner(handle)
    private external fun nativeRetireNetworkOwner(handle: Long)
    fun bindDownloadSource(handle: Long, sourceJson: String) = nativeBindDownloadSource(handle, sourceJson)

    private external fun nativeStartLocal(clientId: String, deviceName: String, deviceId: String,
        credentialsDir: String, cacheDir: String, language: String, bitrateKbps: Int,
        crossfadeMs: Int, sourceJson: String, revision: Long, manual: Boolean,
        listener: NativeEvents): Long
    private external fun nativeApplyNetworkSnapshot(handle: Long, revision: Long, manual: Boolean): Long
    private external fun nativeEnsureOnline(handle: Long, revision: Long, accessToken: String)
    private external fun nativeBindDownloadSource(handle: Long, sourceJson: String)

    /**
     * Hands the whole queue to the Connect device, starting at [index].
     *
     * A list rather than one track: since the engine went through Spirc, the
     * queue belongs to the Connect state — it is what the account and every
     * other device see, and it is Spirc that advances at the end of a track.
     */
    fun loadQueue(
        uris: List<String>, index: Int, startPlaying: Boolean, positionMs: Int = 0,
        contextUri: String = "", playAsContext: Boolean = false,
    ) = nativeLoadQueue(Json.encodeToString(ListSerializer(String.serializer()), uris),
        index, startPlaying, positionMs, contextUri, playAsContext)

    /** Explicit app-owned saved restore; untagged loadQueue/JNI entry remains unchanged. */
    fun loadOwnedQueue(uris: List<String>, index: Int, startPlaying: Boolean, positionMs: Int,
        contextUri: String, playAsContext: Boolean, restoreNonce: String) =
        nativeLoadOwnedQueue(Json.encodeToString(ListSerializer(String.serializer()), uris),
            index, startPlaying, positionMs, contextUri, playAsContext, restoreNonce)

    /**
     * Tells the device a new running order, leaving the current track playing.
     *
     * For a shuffle turned on or off under a song: what comes after changes,
     * the song does not, and a reload would put a gap in the middle of it.
     */
    fun setQueueOrder(uris: List<String>, index: Int) =
        nativeSetQueueOrder(
            Json.encodeToString(ListSerializer(String.serializer()), uris),
            index,
        )

    fun play() = nativePlay()
    fun pause() = nativePause()
    fun stop() = nativeStop()
    fun seek(positionMs: Long) = nativeSeek(positionMs)
    fun next() = nativeNext()
    fun previous() = nativePrevious()
    fun setShuffle(shuffle: Boolean) = nativeSetShuffle(shuffle)

    /**
     * Spotify's Soloist plays the account's music on this phone: librespot
     * reports no listen meanwhile (Soloist reports its own), not even of a song
     * it goes on sounding during a handover. Wrapped: a core built before
     * Soloist has no such function, and that is no reason to crash.
     */
    fun setSoloistOwns(on: Boolean) {
        runCatching { nativeSetSoloistOwns(on) }
    }

    /**
     * While the account moves to Soloist, the song librespot plays goes on
     * (it does not move to the next one, and the device going inactive does
     * not stop it) until the app hears Soloist and clears it. From Square
     * 498ad164.
     */
    fun setKeepSounding(on: Boolean) {
        runCatching { nativeSetKeepSounding(on) }
    }

    /** This phone's librespot device hidden from the account's lists: Soloist is the phone there. From Square d9e9ae8e. */
    fun setConnectHidden(hidden: Boolean) {
        runCatching { nativeSetConnectHidden(hidden) }
    }

    /** Whether librespot has sounded in the last 1.5 s (Square 77de9f63). */
    val isSounding: Boolean get() = runCatching { nativeIsSounding() }.getOrDefault(false)
    fun setRepeat(repeatContext: Boolean, repeatTrack: Boolean) =
        nativeSetRepeat(repeatContext, repeatTrack)

    /** Volume in librespot's raw 0..65535 range. */
    var volume: Int
        get() = nativeVolume()
        set(value) = nativeSetVolume(value)

    val isConnected: Boolean get() = nativeIsConnected()

    /**
     * Whether the account has acknowledged this Connect device, so another device can transfer
     * playback to it or command it.
     *
     * Later than [isConnected] by up to the twelve seconds the first state update may take: the
     * session is up as soon as the handshake lands, the device is only known to the account once
     * its first state update has been answered. A transfer aimed at a device in between came back
     * as a 404.
     */
    val isEstablished: Boolean get() = nativeIsEstablished()

    /** The listener chose something to hear on this phone: for a minute that comes before a device that is playing. */
    fun listenerChose() = nativeListenerChose()

    /** Soloist's Connect id on this phone, which the engine never takes for another device. */
    fun setSiblingDevice(id: String) = nativeSetSiblingDevice(id)

    /**
     * How many of this device's state updates the account has answered, ever. Read before a
     * change to the Connect state and waited on after it; see [RemoteConnect.awaitStatePublished].
     */
    val stateAcks: Long get() = nativeStateAcks()

    /**
     * Whether the Connect device is gone and the engine wants rebuilding.
     *
     * Distinct from [isConnected], which asks about the session: a session can
     * be perfectly valid while the Spirc task behind it has died, and that is
     * the state where transport commands stop landing and the player carries on
     * making sound. Computed on every read from the engine's own flags, so it
     * clears itself as soon as a new device has been installed.
     */
    val spircLost: Boolean get() = nativeSpircLost()

    /**
     * Changes the bitrate and the crossfade, in place.
     *
     * Both used to be fixed for the life of the player, so a change meant a
     * new player, a new session, and the queue handed over again. The engine
     * now changes them live: what is playing keeps the file and the fade it
     * started with, and the next track gets the new ones. Nothing to put back.
     */
    fun setQuality(bitrateKbps: Int, crossfadeMs: Int) = nativeSetQuality(bitrateKbps, crossfadeMs)

    /**
     * Changes the quality asked for from the next track on.
     *
     * Unlike [setQuality] this rebuilds nothing: the bitrate is only read while
     * a track loads, so a message is enough. What is playing keeps the file it
     * started with, which is also why there is nothing to hear when this is
     * called — no gap, no restart.
     */
    fun setBitrate(bitrateKbps: Int) = nativeSetBitrate(bitrateKbps)

    /** Changes the crossfade alone, from the next transition on; the quality in use stays as it is. */
    fun setCrossfade(crossfadeMs: Int) = nativeSetCrossfade(crossfadeMs)

    /**
     * Asks for a session and a Connect device, when there is none.
     *
     * The answer to [spircLost]. A dead Connect device cannot be revived on the
     * session it belonged to, because librespot hands out the Spirc builder once
     * per session, so the engine builds another session, underneath the same
     * player, which goes on playing whatever it was on. Returns at once; the
     * outcome arrives as a `session` event. Safe to call at any time: a live
     * device is left alone, an attempt in flight is not doubled, and an
     * attempt nobody forced waits out the backoff the last failure left.
     */
    fun reconnect(force: Boolean = false) = nativeReconnect(force)

    /** Whether a handshake is in flight. */
    val isConnecting: Boolean get() = runCatching { nativeIsConnecting() }.getOrDefault(false)

    /**
     * Whether the Connect device knows the track the player is on.
     *
     * The device advances the queue at the end of a track it loaded or adopted;
     * for anything else the app is the one that has to move on. Read it at the
     * moment the question arises, since the answer changes with every load and
     * every reconnection.
     */
    val isAdopted: Boolean get() = runCatching { nativeIsAdopted() }.getOrDefault(false)

    /**
     * Asks the account what every device is doing, now.
     *
     * The account pushes an update whenever anything changes, and a push can
     * be missed; this asks outright, and the answer arrives as a `cluster`
     * event like any push. Throws when there is no Connect device to ask with.
     */
    fun refreshCluster() = nativeRefreshCluster()

    /**
     * The queue around what the account's active device is playing, as JSON.
     *
     * `{"index", "tracks": [{uri, uid, title, artist, album, coverUri, current}]}`,
     * the window the account publishes with its state: what was played, what
     * is playing, what comes next, in that order.
     */
    fun remoteQueue(): String = runCatching { nativeRemoteQueue() }.getOrDefault("{}")

    /** The Connect revision and original queue rows, only for a set_queue edit. */
    fun queueForEdit(): String? = runCatching { nativeQueueForEdit() }.getOrNull()

    /** What a `session` event's number means. */
    const val SESSION_FAILED = 0L
    const val SESSION_CONNECTED = 1L
    const val SESSION_PREMIUM_REQUIRED = 2L

    /**
     * An `unavailable` event's number: this account cannot play the song, now
     * or later. 0 is a song that did not load, for the network or for want of
     * an answer, and may at the next try.
     */
    const val SONG_UNPLAYABLE = 1L

    /** An `end_of_track` event's number when it is said a crossfade before the end, for the next song to be ready. */
    const val END_EARLY = 1L

    /**
     * The volume the account shows for this phone, raw 0..65535. From the first
     * call on, the one another device asks for arrives as a `connect_volume`
     * event and is for the app to apply (R-11).
     */
    fun setConnectVolume(volume: Int) = nativeSetConnectVolume(volume)

    // --- The account's other devices ---
    //
    // Square is a Connect device, and this is the other half of the same
    // protocol: what the official client does when it shows you a speaker
    // playing in another room and lets you press pause on it.
    //
    // Nothing here is polled. Spotify pushes a cluster update to every device
    // whenever anything changes, and the engine reports one as an event named
    // "cluster"; these read what that update left behind.

    /**
     * Whether the account's playback belongs to another device right now.
     *
     * The one question that decides whether this app may touch the engine at
     * all. go-librespot keeps the same answer as a single boolean it owns, and
     * everything it does is gated on it; here it comes from the cluster, which
     * is the same source by another road.
     */
    val playbackElsewhere: Boolean
        get() = runCatching { nativePlaybackElsewhere() }.getOrDefault(false)

    /**
     * The device [playbackElsewhere] is about, by its Connect id, or null when
     * the playback is not elsewhere: the same reading of the cluster, so the two
     * cannot disagree. Soloist on this phone is another device to the engine;
     * the caller tells it from a PC by its id ([dev.lelonio.square.data.RemoteConnect.soloistDevice]).
     */
    val playbackElsewhereDevice: String?
        get() = runCatching { nativePlaybackElsewhereDevice() }.getOrNull()?.takeIf { it.isNotEmpty() }

    /**
     * Whether music is coming out of the device [playbackElsewhere] is about.
     * Spotify goes on naming one that was paused long ago. True when it cannot
     * be known, so that nobody's music is taken away by mistake.
     */
    val playbackElsewherePlays: Boolean
        get() = runCatching { nativePlaybackElsewherePlays() }.getOrDefault(true)

    /**
     * Republishes the queue as the playlist it came from.
     *
     * For the moment before playback is handed to another device: a queue sent
     * as a bare list of URIs carries a context nobody else can resolve, and the
     * device receiving it ends up with a queue that does not play. Blocking.
     */
    fun publishContext(positionMs: Int) = nativePublishContext(positionMs)

    /**
     * Starts playing here what another device was playing, at its position.
     *
     * One call, so the music moves before the queue behind it has been read:
     * resolving a long playlist first is a second of silence in which the only
     * honest thing the screen can say is nothing. Blocking.
     */
    fun resumeHere(contextUri: String, trackUri: String, positionMs: Int) =
        nativeResumeHere(contextUri, trackUri, positionMs)

    /**
     * Takes the account's playback for this device.
     *
     * The picker's own row. A transfer is addressed from one device to another
     * through the server, and this phone cannot address itself that way: the
     * request goes out and comes back refused. Activating does it directly.
     */
    fun takeOver() = nativeTakeOver()

    /**
     * Brings the account's playback here, queue and position with it: the transfer a device makes
     * when it asks for the music itself. [takeOver] only marks this device active.
     */
    fun pullPlayback() = nativePullPlayback()

    /**
     * Moves the account's playback to [deviceId] with Spotify's own transfer call. Throws when the
     * access point refuses it (an unknown device is a 404).
     */
    fun transferTo(deviceId: String) = nativeTransferTo(deviceId)

    /**
     * The account's personalised home, as raw JSON from Spotify's gateway.
     *
     * A different service from everything else here, and a more fragile one:
     * the query is sent as a hash of one Spotify already knows, and those
     * hashes change when its web client is rebuilt. Callers must be able to
     * carry on with nothing. Blocking.
     */
    fun homeFeed(
        timeZone: String,
        language: String,
        /**
         * The persisted query's hash and the web client version to claim.
         *
         * Passed in rather than built in: Spotify retires both on its own
         * schedule, and a string that ages should not need a release of this
         * app to replace. See PathfinderKeys.
         */
        hash: String,
        appVersion: String,
    ): String = nativeHomeFeed(timeZone, language, hash, appVersion)

    /**
     * Any of the gateway's persisted queries, named and addressed by hash.
     *
     * The same endpoint and the same fragility as [homeFeed]: the hash is of a
     * query Spotify already knows, and it retires them when its web client is
     * rebuilt. Callers must be able to carry on with nothing. Blocking.
     */
    fun gatewayQuery(
        operation: String,
        hash: String,
        variables: String,
        language: String,
        appVersion: String,
    ): String = nativeGatewayQuery(operation, hash, variables, language, appVersion)

    /**
     * The account's saved tracks, as raw JSON from Spotify's gateway.
     *
     * The same gateway and the same fragility as [homeFeed]. Here for the one
     * list that has nowhere else to come from: the Web API can only be asked
     * for it by a listener who has registered an application of their own, and
     * the access point refuses it as a context. Blocking.
     */
    fun likedSongs(
        variables: String,
        language: String,
        hash: String,
        appVersion: String,
    ): String = nativeLikedSongs(variables, language, hash, appVersion)

    /** This device's own Connect id, which is what says "here" rather than "there". */
    fun deviceId(): String = runCatching { nativeDeviceId() }.getOrDefault("")

    /** What the account is playing and where, as JSON; `{}` when nothing is. */
    fun remoteState(): String = nativeRemoteState()

    /**
     * What this device is playing, as `{"contextUri": …, "trackUri": …}`.
     *
     * Not the same question as [remoteState], which reads the account's own
     * picture: that picture is not sent to the device it describes, so while
     * another client drives this one this is the only current answer.
     */
    fun playingHere(): String = runCatching { nativePlayingHere() }.getOrDefault("{}")

    /**
     * The music video for a track, as `{trackUri, fileId}`, or null.
     *
     * Null is the ordinary answer: almost no track has one.
     */
    /**
     * A token good for spclient, taken from the engine rather than the app's
     * own sign-in, which lapses while playback goes on working.
     */
    fun accessToken(): String? = runCatching { nativeAccessToken() }.getOrNull()

    fun trackVideo(uri: String): String? =
        runCatching { nativeTrackVideo(uri) }.getOrNull()?.takeIf { it != "null" }

    /** Every device the account can see, this one included, as a JSON array. */
    fun remoteDevices(): String = nativeRemoteDevices()

    /**
     * Sends one command to another device.
     *
     * [body] is the JSON Spotify's own clients send, so the caller names the
     * endpoint. Accepted for delivery is not obeyed: the device is what acts,
     * and the cluster update that follows is what says it did.
     *
     * Blocking. Never call it from the main thread.
     */
    fun remoteCommand(deviceId: String, body: String) = nativeRemoteCommand(deviceId, body)

    /**
     * Takes a track out of another device's queue, or moves it within it.
     *
     * Not a body the caller writes, unlike [remoteCommand], and that is the
     * point: the protocol's only queue edit is `set_queue`, which replaces the
     * whole of what comes before and after the current track. The lists it
     * needs are the ones the other device published, so they are read and
     * rewritten on the native side, where they already are.
     *
     * [uid] is the track's own id in that queue, not its uri: a song can be in
     * a queue twice. [before] is the uid it should end up in front of, empty
     * for the end, and unread when [op] is `remove`.
     *
     * Blocking. Never call it from the main thread.
     */
    fun remoteQueueEdit(deviceId: String, op: String, uid: String, before: String = "") =
        nativeRemoteQueueEdit(deviceId, op, uid, before)

    /** Volume in librespot's raw 0..65535 range, on another device. */
    fun remoteVolume(deviceId: String, volume: Int) = nativeRemoteVolume(deviceId, volume)

    fun shutdown() = nativeShutdown()

    // --- Catalogue, served by the access point rather than api.spotify.com ---

    /** Logged-in account name. */
    fun username(): String = nativeUsername()

    /** A separate, cancellable AP handshake, including when there is no active player. */
    suspend fun identifyGrant(token: String, permit: dev.lelonio.square.data.SpotifyNetworkPolicy.Permit): String =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            permit.check()
            val id = nativeOpenIdentityCheck(permit.revision)
            try {
                dev.lelonio.square.data.SpotifyNetworkPolicy.bindNative { state ->
                    if (state.manual || state.revision != permit.revision) nativeCloseIdentityCheck(id)
                }.use {
                    kotlinx.coroutines.suspendCancellableCoroutine<String> { reply ->
                        reply.invokeOnCancellation { nativeCloseIdentityCheck(id) }
                        reply.resumeWith(runCatching {
                            permit.check()
                            nativeIdentifyGrant(id, token).also { permit.check() }
                        })
                    }
                }
            } finally { nativeCloseIdentityCheck(id) }
        }

    private external fun nativeOpenIdentityCheck(revision: Long): Long
    private external fun nativeCloseIdentityCheck(id: Long)
    private external fun nativeIdentifyGrant(id: Long, token: String): String

    /**
     * A Web API access token belonging to the session that is playing.
     *
     * For the writes the listener's own dashboard application is not allowed to
     * make; see `engine::web_token` for what was measured and why. [scopes] is
     * comma-separated, not space-separated.
     *
     * Null rather than throwing when the engine is not up: a caller asking for
     * this always has somewhere else to go, and a missing engine is an ordinary
     * moment rather than a fault.
     */
    fun webToken(scopes: String): String? =
        runCatching { nativeWebToken(scopes) }
            .onFailure { android.util.Log.w("SquareNative", "session token unavailable: ${it.message}") }
            .getOrNull()

    /**
     * Appends a track to one of the account's playlists, at the end.
     *
     * Over the access point rather than `api.spotify.com`, which cannot do this
     * at all; `native/src/playlists.rs` records what was measured and why.
     * Throws; [WriteFailure] tells a song that is not in from one nobody knows
     * about, which must not be sent again without looking.
     */
    fun addToPlaylist(playlistUri: String, trackUri: String) =
        nativeAddToPlaylist(playlistUri, trackUri)

    /**
     * Appends many tracks at once (L5): a hundred to a change, each checked,
     * none sent twice blind; into Liked Songs when [playlistUri] is the
     * account's collection. Returns how many went in. On failure throws
     * [PartialAdd] with the count already confirmed, so the caller can say
     * "40 of 120" and carry on from there.
     *
     * [mark]: what such a failure said of the first of [uris], when nobody knew
     * whether they went in. They are looked for first, and not sent if they are
     * there or if there is no telling.
     */
    fun addTracksToPlaylist(playlistUri: String, uris: List<String>, mark: String?): Int = try {
        nativeAddTracksToPlaylist(playlistUri, Json.encodeToString(ListSerializer(String.serializer()), uris), mark.orEmpty())
    } catch (failure: RuntimeException) {
        throw PartialAdd.from(failure) ?: failure
    }

    /**
     * An append that stopped part-way: [added] tracks are confirmed in. What is known of the next ones is what
     * [WriteFailure] reads here; when that is nothing, [mark] lets the engine look for them later, if it still can.
     */
    class PartialAdd(val added: Int, message: String, cause: Throwable, val mark: String? = null) : RuntimeException(message, cause) {
        companion object {
            private val PREFIX = Regex("""added:(\d+):""")
            private val DOUBT = Regex("""^doubt:([^:]+):""")

            /** The count the native side put in front of its message, if any. */
            fun from(failure: Throwable): PartialAdd? {
                val text = failure.message ?: return null
                val match = PREFIX.find(text) ?: return null
                val reason = text.substring(match.range.last + 1).trim()
                val doubt = DOUBT.find(reason)
                return PartialAdd(match.groupValues[1].toInt(), doubt?.let { reason.substring(it.range.last + 1).trim() } ?: reason,
                    failure, mark = doubt?.groupValues?.get(1))
            }
        }
    }

    /**
     * Removes one copy of a track from a playlist: number [copy], from zero, [of]
     * those the page shows, put in at [added] (milliseconds, 0 unknown). [others]
     * are some of the page's other rows, by song and date: whether the list
     * writes dates as the page does is seen from them.
     *
     * Not a position: a page leaves rows out, and can be older than the list.
     * The copy is found in the list as it is now, and when it is not there as
     * the page says, nothing is sent. Throws; [WriteFailure] reads why. Blocking.
     *
     * Answers the songs of that list, by address and in order, the one taken out
     * included: with others in it than the page has, the page is an old one.
     */
    fun removeFromPlaylist(playlistUri: String, trackUri: String, copy: Int, of: Int, added: Long, others: List<Pair<String, Long>>): List<String> =
        nativeRemoveCopyFromPlaylist(playlistUri, trackUri, buildJsonArray {
            add(copy)
            add(of)
            add(added)
            addJsonArray { others.forEach { (uri, date) -> addJsonArray { add(uri); add(date) } } }
        }.toString()).split('\n')

    /**
     * Puts a track in Liked Songs, or takes it out.
     *
     * Over the access point, like everything else that writes to the account:
     * `PUT /v1/me/tracks` is refused to this app by every credential it can
     * obtain. See `native/src/collection.rs`.
     */
    fun setLiked(trackUri: String, liked: Boolean) = nativeSetLiked(trackUri, liked)

    /**
     * Puts a playlist in the account's library or takes it out, as a change to
     * the rootlist, the way Spotify's own clients keep one. Over the access
     * point: the Web API's follow endpoints are gone for registered
     * applications since March 2026. Blocking; throws when it is refused.
     * See `native/src/playlists.rs`.
     */
    fun setInRootlist(playlistUri: String, keep: Boolean) = nativeSetInRootlist(playlistUri, keep)

    /**
     * Makes a new playlist with the playlist service, as Spotify's own clients
     * do, and answers its URI; it is not yet in the library ([keepNewPlaylist])
     * and is named by [setPlaylistName]. Sent once. Throws; a message starting
     * with `unsent:` means nothing left the phone, and only then may another
     * road make the playlist. Blocking.
     */
    fun createPlaylist(name: String): String = nativeCreatePlaylist(name)

    /** Puts a playlist just made into the library, public or not; never twice. Blocking. */
    fun keepNewPlaylist(playlistUri: String, public: Boolean) = nativeKeepNewPlaylist(playlistUri, public)

    /** Renames a playlist through the playlist service; the description stays. Blocking. */
    fun setPlaylistName(playlistUri: String, name: String) = nativeSetPlaylistName(playlistUri, name)

    /** URI of the account's "Liked Songs" pseudo-playlist. */
    fun collectionUri(): String = nativeCollectionUri()

    /** The account's own playlists, as raw JSON from the access point. */
    fun rootlist(): String = nativeRootlist()

    /** JSON array of track URIs contained in a playlist, album or collection. */
    fun contextTracks(contextUri: String): String = nativeContextTracks(contextUri)

    /**
     * Display metadata for the given tracks.
     *
     * @param urisJson JSON array of Spotify track URIs
     * @return JSON array of objects; tracks that cannot be resolved are omitted,
     *   so the result may be shorter than the input
     */
    fun tracksMetadata(urisJson: String): String = nativeTracksMetadata(urisJson)

    /**
     * Whether there is no Connect device right now.
     *
     * True while the first handshake is being made, after a session has died
     * and until the next one lands, and with no network at all. The player is
     * there in every one of those states and plays what is on the phone; what
     * this changes is who advances the queue. See [isAdopted].
     */
    val isOffline: Boolean get() = nativeIsOffline()

    /**
     * Where downloaded tracks are kept.
     *
     * Call before downloading anything, and again if the listener moves the
     * store to a memory card. Until it is called the engine simply has no
     * downloads, so playback is unaffected by the order this happens in.
     */
    fun setDownloadRoot(path: String) = nativeSetDownloadRoot(path)

    /**
     * Downloads one track and returns the sidecar JSON that was written.
     *
     * **Blocks for the length of the download.** Call it from the download
     * queue's worker, never from the main thread or from anything holding the
     * player. Throws with `cancelled` if [cancelDownload] was called for this
     * track, and with a message worth showing for anything else.
     *
     * Doing nothing is a valid outcome: a track already downloaded at this
     * quality or better returns its existing sidecar immediately, which is what
     * lets two playlists share a track without fetching it twice.
     *
     * @param bitrateKbps the quality to ask for; 96, 160 or 320
     */
    fun downloadTrack(trackUri: String, bitrateKbps: Int): String =
        nativeDownloadTrack(trackUri, bitrateKbps)

    /**
     * [downloadTrack] into [root] instead of the store's own directory: the
     * phone fetching a track at the watch's quality, into a scratch area it
     * empties after sending. Blocking, like [downloadTrack].
     */
    fun downloadTrackInto(trackUri: String, bitrateKbps: Int, root: String): String =
        nativeDownloadTrackInto(trackUri, bitrateKbps, root)

    /**
     * Fetches the file another device downloaded, with the key in its sidecar,
     * into the store; answers with the sidecar written. No audio-key request
     * is made, which is the point: see native/src/downloads.rs. Blocking.
     */
    fun downloadWithSidecar(sidecarJson: String): String = nativeDownloadWithSidecar(sidecarJson)

    /**
     * The sidecar of a downloaded track as JSON, or the string `null` when the
     * track is not downloaded.
     */
    fun downloadState(trackUri: String): String = nativeDownloadState(trackUri)

    /** Deletes a download. Not being there is not an error. */
    fun removeDownload(trackUri: String) = nativeRemoveDownload(trackUri)

    /**
     * Asks a download in progress to stop at the end of its current chunk.
     *
     * What has already been fetched is kept, so resuming later costs only the
     * remainder — cancelling a queue because it started on mobile data should
     * not throw away what it already paid for.
     */
    fun cancelDownload(trackUri: String) = nativeCancelDownload(trackUri)

    /** Lyrics JSON for a track, or the string `null` when Spotify has none. */
    fun lyrics(trackUri: String): String = nativeLyrics(trackUri)

    /**
     * The other Spotify ids for the same recording, and its ISRC.
     *
     * `{"isrc":"…","alternatives":["spotify:track:…"]}`. Used to find a track in
     * a database that is addressed by id when the listener is playing a
     * different pressing of the same song; see the Amll lyrics source.
     */
    fun trackRelatives(trackUri: String): String? =
        runCatching { nativeTrackRelatives(trackUri) }.getOrNull()

    /**
     * Canvas JSON for a track — the short looping clip shown behind the player —
     * or the string `null` when the track has none, which is the common case.
     */
    fun canvas(trackUri: String): String = nativeCanvas(trackUri)

    /**
     * What the access point knows about an artist: name, portrait, biography.
     *
     * The same metadata the player itself reads, which is why it is asked for
     * here rather than of the GraphQL gateway. The gateway would add a monthly
     * listener count and would want a persisted-query hash for it — one that
     * Spotify retires whenever it rebuilds its web client, taking the page with
     * it. Throws when the lookup fails; see Catalog.artist.
     */
    fun artist(artistUri: String): String = nativeArtist(artistUri)

    /**
     * A playlist's cover URL as a JSON string, or the string `null`.
     *
     * The account's index of its playlists carries a picture only for the ones
     * the user made; Spotify's own keep theirs on the playlist itself.
     */
    fun playlistCover(uri: String): String = nativePlaylistCover(uri)

    /**
     * A playlist's title, for one arriving by link rather than from the account.
     */
    fun playlistName(uri: String): String = nativePlaylistName(uri)

    /** What the people this account follows are listening to. */
    fun friendActivity(): String = nativeFriendActivity()

    private external fun nativeFriendActivity(): String
    private external fun nativePlaylistCover(uri: String): String
    private external fun nativePlaylistName(uri: String): String
    private external fun nativeInitContext(context: android.content.Context)
    private external fun nativeSetAudioOutput(output: Any)
    private external fun nativeSetDeviceType(kind: String)
    private external fun nativeDownloadTrackInto(trackUri: String, bitrateKbps: Int, root: String): String
    private external fun nativeDownloadWithSidecar(sidecarJson: String): String
    private external fun nativeStart(
        clientId: String,
        deviceName: String,
        deviceId: String,
        accessToken: String,
        credentialsDir: String,
        cacheDir: String,
        language: String,
        bitrateKbps: Int,
        crossfadeMs: Int,
        listener: NativeEvents,
    )

    private external fun nativeLoadOwnedQueue(
        urisJson: String, index: Int, startPlaying: Boolean, positionMs: Int,
        contextUri: String, playAsContext: Boolean, restoreNonce: String,
    )
    private external fun nativeLoadQueue(
        urisJson: String,
        index: Int,
        startPlaying: Boolean,
        positionMs: Int,
        contextUri: String,
        playAsContext: Boolean,
    )
    private external fun nativeNext()
    private external fun nativePrevious()
    private external fun nativeSetShuffle(shuffle: Boolean)
    private external fun nativeSetSoloistOwns(on: Boolean)
    private external fun nativeSetKeepSounding(on: Boolean)
    private external fun nativeSetConnectHidden(hidden: Boolean)
    private external fun nativeIsSounding(): Boolean
    private external fun nativeSetRepeat(repeatContext: Boolean, repeatTrack: Boolean)
    private external fun nativePlay()
    private external fun nativePause()
    private external fun nativeStop()
    private external fun nativeSeek(positionMs: Long)
    private external fun nativeSetVolume(volume: Int)
    private external fun nativeSetConnectVolume(volume: Int)
    private external fun nativeVolume(): Int
    private external fun nativeIsConnected(): Boolean
    private external fun nativeIsEstablished(): Boolean
    private external fun nativeStateAcks(): Long
    private external fun nativeListenerChose()
    private external fun nativeSetSiblingDevice(id: String)
    private external fun nativeSpircLost(): Boolean
    private external fun nativeSetQuality(bitrateKbps: Int, crossfadeMs: Int)

    private external fun nativeSetBitrate(bitrateKbps: Int)
    private external fun nativeSetCrossfade(crossfadeMs: Int)
    private external fun nativeReconnect(force: Boolean)
    private external fun nativeIsConnecting(): Boolean
    private external fun nativeIsAdopted(): Boolean
    private external fun nativeRefreshCluster()
    private external fun nativeRemoteQueue(): String
    private external fun nativeQueueForEdit(): String
    private external fun nativePlaybackElsewhere(): Boolean
    private external fun nativePlaybackElsewhereDevice(): String
    private external fun nativePlaybackElsewherePlays(): Boolean
    private external fun nativePublishContext(positionMs: Int): Boolean
    private external fun nativeResumeHere(contextUri: String, trackUri: String, positionMs: Int)
    private external fun nativeTakeOver()
    private external fun nativePullPlayback()
    private external fun nativeTransferTo(deviceId: String)
    private external fun nativeHomeFeed(
        timeZone: String,
        language: String,
        hash: String,
        appVersion: String,
    ): String
    private external fun nativeGatewayQuery(
        operation: String,
        hash: String,
        variables: String,
        language: String,
        appVersion: String,
    ): String
    private external fun nativeLikedSongs(
        variables: String,
        language: String,
        hash: String,
        appVersion: String,
    ): String
    private external fun nativeDeviceId(): String
    private external fun nativeSetQueueOrder(urisJson: String, index: Int)
    private external fun nativePlayingHere(): String

    /** A token from the engine's own session; see catalog.rs. */
    private external fun nativeAccessToken(): String

    /** The music video a track has, as JSON, or "null"; see catalog.rs. */
    private external fun nativeTrackVideo(uri: String): String
    private external fun nativeRemoteState(): String
    private external fun nativeRemoteDevices(): String
    private external fun nativeRemoteCommand(deviceId: String, body: String)
    private external fun nativeRemoteQueueEdit(
        deviceId: String,
        op: String,
        uid: String,
        before: String,
    )
    private external fun nativeRemoteVolume(deviceId: String, volume: Int)
    private external fun nativeShutdown()
    private external fun nativeUsername(): String
    private external fun nativeWebToken(scopes: String): String
    private external fun nativeAddToPlaylist(playlistUri: String, trackUri: String)
    private external fun nativeAddTracksToPlaylist(playlistUri: String, urisJson: String, mark: String): Int
    private external fun nativeSetLiked(trackUri: String, liked: Boolean)
    private external fun nativeSetInRootlist(playlistUri: String, keep: Boolean)
    private external fun nativeCreatePlaylist(name: String): String
    private external fun nativeKeepNewPlaylist(playlistUri: String, public: Boolean)
    private external fun nativeSetPlaylistName(playlistUri: String, name: String)
    private external fun nativeRemoveCopyFromPlaylist(
        playlistUri: String,
        trackUri: String,
        copyJson: String,
    ): String
    private external fun nativeCollectionUri(): String
    private external fun nativeRootlist(): String
    private external fun nativeContextTracks(contextUri: String): String
    private external fun nativeTracksMetadata(urisJson: String): String
    private external fun nativeLyrics(trackUri: String): String
    private external fun nativeTrackRelatives(trackUri: String): String
    private external fun nativeCanvas(trackUri: String): String
    private external fun nativeArtist(artistUri: String): String
    private external fun nativeIsOffline(): Boolean
    private external fun nativeSetDownloadRoot(path: String)
    private external fun nativeDownloadTrack(trackUri: String, bitrateKbps: Int): String
    private external fun nativeDownloadState(trackUri: String): String
    private external fun nativeRemoveDownload(trackUri: String)
    private external fun nativeCancelDownload(trackUri: String)
}
