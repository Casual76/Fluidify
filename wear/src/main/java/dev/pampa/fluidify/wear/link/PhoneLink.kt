package dev.pampa.fluidify.wear.link

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import dev.pampa.fluidify.wear.BuildConfig
import dev.pampa.fluidify.wear.protocol.AckErrors
import dev.pampa.fluidify.wear.protocol.Command
import dev.pampa.fluidify.wear.protocol.CommandAck
import dev.pampa.fluidify.wear.protocol.CommandEnvelope
import dev.pampa.fluidify.wear.protocol.Compatibility
import dev.pampa.fluidify.wear.protocol.Hello
import dev.pampa.fluidify.wear.protocol.PlaybackSnapshot
import dev.pampa.fluidify.wear.protocol.Role
import dev.pampa.fluidify.wear.protocol.RpcMethod
import dev.pampa.fluidify.wear.protocol.RpcRequest
import dev.pampa.fluidify.wear.protocol.RpcResponse
import kotlinx.serialization.KSerializer
import dev.pampa.fluidify.wear.protocol.WearCodec
import dev.pampa.fluidify.wear.protocol.WearPaths
import dev.pampa.fluidify.wear.protocol.compatibility
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** Why a request to the phone did not produce an answer. */
class RpcFailure(val reason: String) : Exception(reason)

/** What the controls need from a link: where it stands, and a way to send a command. */
interface CommandChannel {
    val status: StateFlow<LinkStatus>

    /** Sends [command] and returns the phone's acknowledgement, or null when there was none. */
    suspend fun send(command: Command): CommandAck?

    /** [send], waiting up to [timeoutMs] for the answer: for commands the phone takes a while over. */
    suspend fun send(command: Command, timeoutMs: Long): CommandAck? = send(command)

    /** Whose phone it is, by its own last word; null when it has not said. */
    fun account(): PhoneAccountSession.Scope? = null

    /** Captures the destination now, before a UI coroutine can run under another account. */
    fun prepare(command: Command, timeoutMs: Long): I12CommandRequest =
        I12CommandRequest({ send(command, timeoutMs) }, { effect -> effect(); true })
}

/** Where the conversation with the phone stands. */
enum class LinkStatus {
    /** Not looked yet. */
    UNKNOWN,

    /** The phone answered and speaks the same protocol. */
    CONNECTED,

    /** The phone app is installed but out of Bluetooth range, or Bluetooth is off. */
    UNREACHABLE,

    /** No phone with Fluidify was found at all. */
    NOT_FOUND,

    /** The phone is there but never answered: usually two builds signed with different keys. */
    NO_ANSWER,

    /** The two sides were signed with different keys. */
    SIGNATURE_MISMATCH,

    /** The phone app is older than this watch app and must be updated. */
    PHONE_OUTDATED,

    /** This watch app is older than the phone app. */
    WATCH_OUTDATED,
}

/**
 * The watch's end of the Wearable Data Layer.
 *
 * Finds the phone (the node advertising [WearPaths.CAPABILITY_PHONE], nearest
 * first), says hello, sends commands and matches their acknowledgements. No
 * polling and no heartbeat: the phone pushes state when it changes, and this
 * side only speaks when the person wearing the watch does something.
 */
class PhoneLink(
    private val context: Context,
    private val scope: CoroutineScope,
    private val state: WatchState,
    private val art: ArtStore,
    private val connectedNodes: suspend () -> List<Node> = { Wearable.getNodeClient(context).connectedNodes.await() },
    private val capabilityNodes: suspend (Boolean) -> Set<Node> = { reachableOnly ->
        Wearable.getCapabilityClient(context).getCapability(WearPaths.CAPABILITY_PHONE,
            if (reachableOnly) CapabilityClient.FILTER_REACHABLE else CapabilityClient.FILTER_ALL).await().nodes
    },
    private val sendMessage: suspend (String, String, ByteArray) -> Unit = { node, path, bytes ->
        Wearable.getMessageClient(context).sendMessage(node, path, bytes).await()
    },
) : CommandChannel {
    val accountSessions = PhoneAccountSession.forContext(context)

    /** What the phone's account means to the rest of the app; see WearApp.onPhoneAccount. */
    internal var onAccount: (dev.pampa.fluidify.wear.protocol.AccountState) -> Unit = { accountSessions.accept(it) }
    private val capabilities by lazy { Wearable.getCapabilityClient(context) }
    private val data by lazy { Wearable.getDataClient(context) }

    private val _status = MutableStateFlow(LinkStatus.UNKNOWN)
    override val status: StateFlow<LinkStatus> = _status.asStateFlow()

    private val _phone = MutableStateFlow<Hello?>(null)
    val phone: StateFlow<Hello?> = _phone.asStateFlow()

    private val ids = AtomicLong(System.currentTimeMillis())
    private val commands = I12CommandDelivery(accountSessions, ids,
        resolveNode = {
            (nodeId ?: findPhone()?.id).also { if (it == null) _status.value = LinkStatus.UNREACHABLE }
        },
        transmit = { node, envelope, current ->
            send(node, WearPaths.COMMAND, WearCodec.encode(CommandEnvelope.serializer(), envelope), current).also {
                if (!it && current()) {
                    nodeId = null
                    _status.value = LinkStatus.UNREACHABLE
                }
            }
        },
        hearAccount = ::hearAccount,
    )
    private val rpcPending = ConcurrentHashMap<Long, CompletableDeferred<RpcResponse>>()
    private val authPending = ConcurrentHashMap<Long, CompletableDeferred<dev.pampa.fluidify.wear.protocol.AuthGrant>>()

    @Volatile private var nodeId: String? = null

    /**
     * Whether [node] is still the phone as far as the link knows: what it has heard and what its
     * last sends said, with no lookup. For a loop that only has to notice the phone leaving, which
     * a failed send or a capability change tells it.
     */
    fun stillPhone(node: String): Boolean =
        nodeId == node && _status.value != LinkStatus.UNREACHABLE && _status.value != LinkStatus.NOT_FOUND

    private var answerWatch: Job? = null

    /**
     * The node last seen nearby, and when: a message goes to a node only if the phone is directly
     * reachable (see [send]), and asking Play Services for the list of connected nodes before every
     * message was an IPC round trip in front of each one — a skip, a seek, each volume step. The
     * answer is trusted for [NEARBY_TRUST_MS], and forgotten at once when a send fails or the
     * capability changes.
     */
    @Volatile private var nearbyNode: String? = null
    @Volatile private var nearbyAt = 0L

    private fun trustNearby(node: String) {
        nearbyNode = node
        nearbyAt = android.os.SystemClock.elapsedRealtime()
    }

    private fun forgetNearby() {
        nearbyNode = null
    }

    /**
     * Finds the phone, introduces this watch and catches up on what the Data
     * Layer already holds. Called when a screen comes up.
     */
    fun connect() {
        scope.launch {
            val node = findPhone()
            if (node == null) {
                if (findPhone(reachableOnly = false) != null) _status.value = LinkStatus.UNREACHABLE else onPhoneMissing()
            } else {
                sayHello(node.id)
            }
            catchUp()
        }
    }

    /**
     * [connect] with nobody looking: a phone that is not near leaves nothing on the screen. For the
     * first start after an update, which knows nothing yet of the phone it was updated from.
     */
    fun greet() {
        // A second tap does not say it over the first.
        if (greeting?.isActive == true) return
        greeting = scope.launch {
            val node = findPhone() ?: return@launch
            sayHello(node.id)
            scope.launch { catchUp() }
        }
    }
    @Volatile private var greeting: Job? = null

    /** The account the phone says in answer to a hello, when that may bring one; null when it does not come soon. */
    private suspend fun hearAccount(): PhoneAccountSession.Scope? {
        if (!accountSessions.unheard || findPhone() == null) return null
        greet()
        return withTimeoutOrNull(HEAR_ACCOUNT_MS) { accountSessions.scope.filterNotNull().first() }
    }

    /**
     * The phone said something (a new state, an answer): it is there. Before, the status was only
     * ever set by a hello or a failed send, so "phone unreachable" stayed in the title long after the
     * phone was back and its music was showing underneath, and an ack cleared only some of it.
     * The statuses that say something about the builds (outdated, other keys) are kept.
     */
    fun onPhoneHeard() {
        dev.pampa.fluidify.wear.update.AutoUpdatePrefs.onHeard(context)
        when (_status.value) {
            LinkStatus.UNKNOWN, LinkStatus.UNREACHABLE, LinkStatus.NOT_FOUND, LinkStatus.NO_ANSWER -> _status.value = LinkStatus.CONNECTED
            else -> Unit
        }
    }

    /** Looked for among every device this watch is paired with, and Fluidify is on none. */
    internal fun onPhoneMissing() {
        _status.value = LinkStatus.NOT_FOUND
    }

    private val capabilityListener = CapabilityClient.OnCapabilityChangedListener {
        // The phone came or went: what was known of who is nearby is not to be trusted.
        forgetNearby()
        scope.launch {
            val reachable = findPhone() != null
            when {
                // Back in range: say hello again, which also settles whether the builds agree.
                reachable && _status.value != LinkStatus.CONNECTED -> connect()
                !reachable && _status.value == LinkStatus.CONNECTED -> _status.value = LinkStatus.UNREACHABLE
            }
        }
    }

    /** Follows the phone coming and going while a screen is up; see [onPhoneHeard]. */
    fun watchReachability() {
        runCatching { capabilities.addListener(capabilityListener, WearPaths.CAPABILITY_PHONE) }
    }

    fun unwatchReachability() {
        runCatching { capabilities.removeListener(capabilityListener, WearPaths.CAPABILITY_PHONE) }
    }

    /**
     * The phone's node when it is in reach: for a channel of one's own (the download transfers, the
     * thumbnails) and for what follows the phone's presence (the audio light).
     */
    suspend fun reachablePhone(): String? = findPhone()?.id

    private suspend fun findPhone(reachableOnly: Boolean = true): Node? = withTimeoutOrNull(3_000) {
        try {
            if (!reachableOnly) return@withTimeoutOrNull capabilityNodes(false).firstOrNull()
            val direct = connectedNodes().filter { it.isNearby }
            val known = direct.firstOrNull { it.id == nodeId }
            val found = known ?: run {
                val advertised = capabilityNodes(true).map { it.id }.toSet()
                direct.firstOrNull { it.id in advertised }
            }
            found?.also {
                nodeId = it.id
                trustNearby(it.id)
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (error: Exception) { Log.i(TAG, "phone lookup failed: ${error.javaClass.simpleName}"); null }
    }

    private suspend fun sayHello(node: String) {
        state.beginAirPodsBatteryContact(node)
        val sent = send(node, WearPaths.HELLO, WearCodec.encode(Hello.serializer(), ownHello()))
        if (!sent) {
            _status.value = LinkStatus.UNREACHABLE
            return
        }
        answerWatch?.cancel()
        answerWatch = scope.launch {
            delay(HELLO_ANSWER_MS)
            if (_phone.value == null) _status.value = LinkStatus.NO_ANSWER
        }
    }

    /** What the phone decided for both, found in the Data Layer: it needs no screen open to arrive. */
    fun onSettings(fromNode: String, bytes: ByteArray?) {
        val settings = bytes?.let { WearCodec.decodeOrNull(dev.pampa.fluidify.wear.protocol.PhoneSettings.serializer(), it) } ?: return
        dev.pampa.fluidify.wear.update.AutoUpdatePrefs.onSettings(context, fromNode, settings)
    }

    /** The phone answered a hello (or introduced itself). */
    fun onHello(hello: Hello, fromNode: String) {
        if (hello.role != Role.PHONE) return
        accountSessions.phoneSays(hello.versionCode)
        state.observeClock(hello.sentAtEpochMs)
        if (!hello.wantsReply) state.confirmAirPodsBatteryContact(hello.sentAtEpochMs, fromNode)
        nodeId = fromNode
        _phone.value = hello
        // The phone handles updates while it is around (see WatchSelfUpdateWorker), and says what it
        // decided for that updater's own checks: whether, and on which release line.
        dev.pampa.fluidify.wear.update.AutoUpdatePrefs.onHeard(context)
        dev.pampa.fluidify.wear.update.AutoUpdatePrefs.onHello(context, fromNode, hello)
        answerWatch?.cancel()
        _status.value = when (compatibility(ownHello(), hello)) {
            Compatibility.OK -> LinkStatus.CONNECTED
            Compatibility.PEER_OUTDATED -> LinkStatus.PHONE_OUTDATED
            Compatibility.SELF_OUTDATED -> LinkStatus.WATCH_OUTDATED
            Compatibility.SIGNATURE_MISMATCH -> LinkStatus.SIGNATURE_MISMATCH
        }
        if (hello.wantsReply) {
            scope.launch {
                send(fromNode, WearPaths.HELLO, WearCodec.encode(Hello.serializer(), ownHello(wantsReply = false)))
            }
        }
    }

    /**
     * Sends [command] and waits for the phone's acknowledgement. Null when the
     * phone could not be reached or did not answer in time.
     */
    override suspend fun send(command: Command): CommandAck? = send(command, I12CommandTimeouts.forCommand(command))

    override fun account(): PhoneAccountSession.Scope? = accountSessions.capture()

    override suspend fun send(command: Command, timeoutMs: Long): CommandAck? = prepare(command, timeoutMs).await()

    override fun prepare(command: Command, timeoutMs: Long): I12CommandRequest = commands.prepare(command, timeoutMs)

    /**
     * Asks the phone something and decodes the answer with [serializer].
     *
     * A failure says why: unreachable, no answer in time, or the phone's own error.
     */
    suspend fun <T> request(method: RpcMethod, serializer: KSerializer<T>, timeoutMs: Long = RPC_TIMEOUT_MS,
        expectedAccount: PhoneAccountSession.Scope? = null): Result<T> {
        val account = expectedAccount ?: accountSessions.capture() ?: hearAccount()
            ?: return Result.failure(RpcFailure(accountSessions.absence() ?: ACCOUNT_CHANGED))
        if (!accountSessions.isCurrent(account)) return Result.failure(RpcFailure("account-changed"))
        val node = nodeId ?: findPhone()?.id ?: return Result.failure(RpcFailure(AckErrors.UNREACHABLE))
        val id = ids.incrementAndGet()
        val waiter = CompletableDeferred<RpcResponse>()
        rpcPending[id] = waiter
        val response = try {
            if (!accountSessions.isCurrent(account)) return Result.failure(RpcFailure("account-changed"))
            if (!send(node, WearPaths.RPC, WearCodec.encode(RpcRequest.serializer(), RpcRequest(id, method, account.session)))) {
                nodeId = null
                _status.value = LinkStatus.UNREACHABLE
                return Result.failure(RpcFailure(AckErrors.UNREACHABLE))
            }
            withTimeoutOrNull(timeoutMs) { waiter.await() }
        } finally {
            // Also when the screen that asked has gone (the request cancelled): see [send].
            rpcPending.remove(id)
        }
        if (account.session == null && response?.error == ACCOUNT_CHANGED) accountSessions.phoneKnowsSessions()
        if (!accountSessions.isCurrent(account) || response?.accountSession != account.session)
            return Result.failure(RpcFailure("account-changed"))
        if (response == null) return Result.failure(RpcFailure("timeout"))
        if (!response.ok) return Result.failure(RpcFailure(response.error ?: "error"))
        val payload = response.payload ?: return Result.failure(RpcFailure("empty"))
        return runCatching { WearCodec.json.decodeFromJsonElement(serializer, payload) }
    }

    /**
     * Asks the phone for something to sign the watch's engine in with; see
     * [dev.pampa.fluidify.wear.protocol.AuthRequest]. Null when the phone could
     * not be reached or did not answer.
     */
    suspend fun requestAuth(
        reason: dev.pampa.fluidify.wear.protocol.AuthReason,
        timeoutMs: Long = AUTH_TIMEOUT_MS,
    ): dev.pampa.fluidify.wear.protocol.AuthGrant? {
        val account = accountSessions.capture() ?: return null
        val node = nodeId ?: findPhone()?.id ?: return null
        val id = ids.incrementAndGet()
        val waiter = CompletableDeferred<dev.pampa.fluidify.wear.protocol.AuthGrant>()
        authPending[id] = waiter
        val request = dev.pampa.fluidify.wear.protocol.AuthRequest(id, reason, account.session)
        try {
            if (!send(node, WearPaths.AUTH_REQUEST, WearCodec.encode(dev.pampa.fluidify.wear.protocol.AuthRequest.serializer(), request))) {
                nodeId = null
                return null
            }
            return withTimeoutOrNull(timeoutMs) { waiter.await() }?.takeIf { accountSessions.isCurrent(account) && it.accountSession == account.session }
        } finally {
            authPending.remove(id)
        }
    }

    fun onAuthGrant(grant: dev.pampa.fluidify.wear.protocol.AuthGrant) {
        authPending.remove(grant.id)?.complete(grant)
    }

    fun onRpcReply(response: RpcResponse) {
        rpcPending.remove(response.id)?.complete(response)
    }

    /** A reply too big for a message, arriving gzipped over a channel. */
    suspend fun onRpcStream(channel: com.google.android.gms.wearable.ChannelClient.Channel) {
        val id = channel.path.removePrefix(WearPaths.RPC_STREAM_PREFIX).toLongOrNull() ?: return
        val channels = Wearable.getChannelClient(context)
        val bytes = runCatching {
            channels.getInputStream(channel).await().use { it.readBytes() }
        }.getOrNull()
        // Closed from this side too once read; see the phone's WearRpcHandler.stream.
        runCatching { channels.close(channel).await() }
        bytes ?: return
        onPhoneHeard()
        val response = runCatching { WearCodec.gunzip(bytes) }.getOrNull()
            ?.let { WearCodec.decodeOrNull(RpcResponse.serializer(), it) }
            ?: return
        if (response.id == id) onRpcReply(response)
    }

    fun onAck(ack: CommandAck) {
        state.observeClock(ack.sentAtEpochMs)
        onPhoneHeard()
        commands.onAck(ack)
    }
    internal suspend fun acknowledgeDownload(node: String, ack: dev.pampa.fluidify.wear.protocol.DownloadPlanAck) {
        val account = accountSessions.capture() ?: return
        if (ack.accountSession != account.session || ack.accountNamespace != account.namespace) return
        send(node, WearPaths.DOWNLOAD_PLAN,
            WearCodec.encode(dev.pampa.fluidify.wear.protocol.DownloadPlanAck.serializer(), ack))
    }

    /**
     * Asks the phone to check for an update now, and says whether the request went.
     *
     * It carries this watch's hello, so a phone woken for the request knows the version to compare
     * with. The answer, if there is one, comes back as an [dev.pampa.fluidify.wear.protocol.UpdateCheckReply]
     * on the same path (see WatchListenerService).
     */
    suspend fun requestUpdateCheck(): Boolean {
        val node = nodeId ?: findPhone()?.id ?: return false
        return send(node, WearPaths.UPDATE_REQUEST, WearCodec.encode(Hello.serializer(), ownHello(wantsReply = false)))
    }

    private suspend fun send(node: String, path: String, bytes: ByteArray, isCurrent: () -> Boolean = { true }): Boolean = runCatching {
        if (!isNearby(node) || !isCurrent()) return false
        sendMessage(node, path, bytes)
        true
    }.onFailure {
        if (it is kotlinx.coroutines.CancellationException) throw it
        // A node that did not take the message is looked at again before the next one.
        forgetNearby()
        Log.i(TAG, "send $path failed: ${it.message}")
    }.getOrDefault(false)

    /** Whether [node] is directly connected: from what was seen lately, or from Play Services. */
    private suspend fun isNearby(node: String): Boolean {
        val trusted = nearbyNode == node && android.os.SystemClock.elapsedRealtime() - nearbyAt < NEARBY_TRUST_MS
        if (trusted) return true
        val nearby = connectedNodes().any { it.id == node && it.isNearby }
        if (nearby) trustNearby(node) else forgetNearby()
        return nearby
    }

    /**
     * Reads what the Data Layer already holds: the last state the phone wrote
     * and its cover. Covers a watch that was asleep or out of range when they
     * were delivered, without asking the phone for anything.
     */
    private suspend fun catchUp() {
        // Who is signed in was said to the version before this one, and an old phone says it once.
        if (accountSessions.unheard || accountSessions.neverTold) runCatching {
            val items = data.getDataItems(Uri.Builder().scheme("wear").path(WearPaths.ACCOUNT).build()).await()
            val held = items.mapNotNull { item -> item.data }
            items.release()
            held.forEach(::onHeldAccount)
        }.onFailure { Log.i(TAG, "account catch-up failed: ${it.message}") }
        runCatching {
            val items = data.getDataItems(Uri.Builder().scheme("wear").path(WearPaths.STATE).build()).await()
            items.forEach { item ->
                item.data?.let { bytes ->
                    WearCodec.decodeOrNull(PlaybackSnapshot.serializer(), bytes)?.let { state.accept(it) }
                }
            }
            items.release()
        }.onFailure { Log.i(TAG, "state catch-up failed: ${it.message}") }
        runCatching {
            val items = data.getDataItems(Uri.Builder().scheme("wear").path(WearPaths.PHONE).build()).await()
            items.forEach { item -> onSettings(item.uri.host.orEmpty(), item.data) }
            items.release()
        }.onFailure { Log.i(TAG, "settings catch-up failed: ${it.message}") }
        val key = state.current.value?.snapshot?.track?.artKey ?: return
        if (!art.has(key)) fetchArt(key)
    }

    internal fun onHeldAccount(bytes: ByteArray) {
        if (accountSessions.unheard || accountSessions.neverTold) WearCodec.decodeOrNull(dev.pampa.fluidify.wear.protocol.AccountState.serializer(), bytes)?.let(onAccount)
    }

    /** Pulls the cover [key] from the Data Layer, when the phone put it there. */
    suspend fun fetchArt(key: String) {
        runCatching {
            val items = data.getDataItems(
                Uri.Builder().scheme("wear").path(WearPaths.art(key)).build(),
                DataClient.FILTER_LITERAL,
            ).await()
            val asset = items.firstOrNull()?.let { DataMapItem.fromDataItem(it) }?.dataMap?.getAsset(ASSET_KEY)
                ?: items.firstOrNull()?.assets?.get(ASSET_KEY)?.let { Asset.createFromRef(it.id) }
            items.release()
            if (asset != null) storeAsset(key, asset)
        }.onFailure { Log.i(TAG, "cover catch-up failed: ${it.message}") }
    }

    suspend fun storeAsset(key: String, asset: Asset) {
        val fd = data.getFdForAsset(asset).await()
        val bytes = fd.inputStream.use { it.readBytes() }
        art.store(key, bytes)
    }

    fun ownHello(wantsReply: Boolean = true): Hello = Hello(
        role = Role.WATCH,
        versionName = BuildConfig.VERSION_NAME,
        versionCode = BuildConfig.VERSION_CODE.toLong(),
        features = WATCH_FEATURES,
        buildType = BuildConfig.BUILD_TYPE,
        certSha256 = certificateSha256(context),
        abis = Build.SUPPORTED_ABIS.toList(),
        sdk = Build.VERSION.SDK_INT,
        wantsReply = wantsReply,
        sentAtEpochMs = System.currentTimeMillis(),
    )

    companion object {
        private const val TAG = "PhoneLink"

        /** The preferences that remember when the phone was last heard; see WatchSelfUpdateWorker. */
        const val PREFS = "phone_link"
        const val ASSET_KEY = "img"
        private const val RPC_TIMEOUT_MS = 12_000L

        /** The phone may have to refresh its own session first, over its own network. */
        private const val AUTH_TIMEOUT_MS = 20_000L
        private const val HELLO_ANSWER_MS = 10_000L

        /** How long a tap waits for a phone just greeted to say whose account it has. */
        private const val HEAR_ACCOUNT_MS = 3_000L

        /** How long "this node is nearby" is believed without asking Play Services again. */
        private const val NEARBY_TRUST_MS = 30_000L

        /** What this watch build can do. Grows with each milestone. */
        val WATCH_FEATURES: Set<String> = setOf(
            dev.pampa.fluidify.wear.protocol.Features.AUDIO_LIGHT,
            dev.pampa.fluidify.wear.protocol.Features.AUTH,
            dev.pampa.fluidify.wear.protocol.Features.DOWNLOADS,
            dev.pampa.fluidify.wear.protocol.Features.HANDOFF,
        )

        fun certificateSha256(context: Context): String = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val first = info.signingInfo?.apkContentsSigners?.firstOrNull() ?: return ""
            MessageDigest.getInstance("SHA-256").digest(first.toByteArray()).joinToString(":") { "%02X".format(it) }
        }.getOrDefault("")
    }
}
