// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.android

import android.app.Application
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.*
import android.os.*
import android.media.AudioManager
import dev.lelonio.square.airpods.runtime.android.platform.*
import dev.lelonio.square.airpods.*
import dev.lelonio.square.airpods.protocol.*
import dev.lelonio.square.airpods.runtime.*
import dev.lelonio.square.airpods.runtime.automation.AutomationSession
import dev.lelonio.square.airpods.runtime.automation.MediaVolume
import dev.lelonio.square.airpods.runtime.lifecycle.*
import dev.lelonio.square.airpods.runtime.storage.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

object AirPodsAndroidRuntime {
    @Volatile private var installed: AirPodsAndroidController? = null
    @Synchronized fun install(context: Context, visibility: StateFlow<Boolean>,
        conformance: () -> Boolean = { false }, mediaFactory: (() -> AirPodsMediaPort)? = null): AirPodsAndroidController {
        return installed ?: AirPodsAndroidController(context.applicationContext, visibility, conformance, mediaFactory).also { installed = it }
    }
    fun get(): AirPodsAndroidController? = installed
}

/** Observable independently of optional diagnostics. WAITING needs a real reconnect or a new
 * user opening; RECONNECTING is only an admitted attempt, never a hardware success receipt. */
enum class ControlChannelRecovery { NONE, WAITING, RECONNECTING }

private const val AUDIO_MOVED = "AUDIO_MOVED_OTHER_DEVICE"
private const val UNSUPPORTED_NOTICE_MS = 10 * 60_000L
private const val TRACK_GAP_MS = 2_000L
private const val PLAY_PAUSE_GRACE_MS = 120_000L
/** After a failed control channel, while its audio link lives. */
private val CONTROL_RETRY_DELAYS_MS = listOf(2_000L, 10_000L)

data class AndroidRuntimeState(
    val active: Boolean = false,
    val verifying: Boolean = false,
    val setupVerified: Boolean = false,
    val productConformance: Boolean = false,
    val mediaAvailable: Boolean = false,
    val failure: String? = null, // fixed symbolic codes only; never exception text
    val controlRecovery: ControlChannelRecovery = ControlChannelRecovery.NONE,
)

/** All UI functions are process-local; no binder or exported command surface. Call suspending
 * operations from UI coroutines. Platform I/O, preferences and admission execute off main. */
class AirPodsAndroidController internal constructor(
    private val context: Context,
    private val visibility: StateFlow<Boolean>,
    private val conformance: () -> Boolean,
    private val mediaFactory: (() -> AirPodsMediaPort)?,
    private val testPermit: AirPodsFunctionalTestPermit? = null,
    private val scratchStore: AirPodsRuntimeStore? = null,
    private val onTestStopped: (() -> Unit)? = null,
    private val audioProfileFactory: () -> AudioProfilePort = { AndroidOrdinaryAudioProfile(context) },
    private val assistantLaunch: AssistantLaunchPort = AndroidAssistantLaunchPort(context),
    callPort: OrdinaryCallPort = AndroidOrdinaryCallPort(context),
    factsOverride: BluetoothRuntimeFacts? = null,
    registryOverride: CompanionRegistryFacade? = null,
    exitHistoryOverride: ExitHistoryProvider? = null,
    runtimeDispatcher: CoroutineDispatcher = Dispatchers.IO,
    persistenceOverride: RuntimePersistence? = null,
    private val qualificationAuthority: AirPodsQualificationLifecycleAuthority? = null,
    private val observer: AirPodsQualificationObserver = AirPodsQualificationObserver.NONE,
    private val verificationWindowMs: Long = 30_000L,
    private val debugInformationIngress: ((Long, ByteArray) -> Unit)? = null,
) : AirPodsHeadSampleSource {
    private fun productConformance(): Boolean = testPermit == null && conformance()
    internal val isFunctionalTest get() = testPermit != null
    // Main-thread UI state. The installed controller outlives activities, never the process.
    internal var accessNoticeHandled = false
    private val processScope = CoroutineScope(SupervisorJob() + runtimeDispatcher + CoroutineExceptionHandler { _, _ ->
        // Never log a framework message, address, packet or device name.
        android.util.Log.e("AirPods", "PROCESS_WORKER_FAILED")
        fail("PROCESS_WORKER_FAILED")
    })
    // Stop, Disable and Forget outlive the service, the page and the channel being closed.
    private val userChoices = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ ->
        android.util.Log.e("AirPods", "PROCESS_WORKER_FAILED")
        fail("PROCESS_WORKER_FAILED")
    })
    val store = scratchStore ?: AirPodsRuntimeStore(persistenceOverride ?: SharedPreferencesRuntimePersistence(
        context.getSharedPreferences("airpods_runtime_v1", Context.MODE_PRIVATE))) { reason ->
        android.util.Log.i("AirPods", "Control stopped reason=$reason")
    }
    private val repository = AirPodsRepository(processScope, AirPodsClock { SystemClock.elapsedRealtime() }, observer = observer,
        valueStore = if (testPermit != null || scratchStore != null || persistenceOverride != null) AirPodsPairValueStore()
        else AirPodsPairValueStore(SharedPreferencesPairValuePersistence(
            context.getSharedPreferences("airpods_pair_values_v1", Context.MODE_PRIVATE)))).also {
        it.ourMusicPlays = ::ourMusicPlays
    }
    private fun ourMusicPlays() = media?.playing?.value == true
    override val headSamples = repository.headSamples
    val state: StateFlow<AirPodsState> = repository.state
    internal suspend fun cachedPairValues(pair: PairAddress) = repository.cachedPairValues(pair)
    private val mutableRuntime = MutableStateFlow(AndroidRuntimeState(
        productConformance = runCatching { productConformance() }.getOrDefault(false),
    ))
    val runtime = mutableRuntime.asStateFlow()
    private val mutableVolume = MutableStateFlow<MediaVolume?>(null)
    val volume = mutableVolume.asStateFlow()
    val diagnostics = AirPodsSanitizedDiagnostics()
    private val facts = factsOverride ?: AirPodsProcessBluetoothFacts.get(context)
    val companionRegistry = AndroidCompanionRegistry(context, facts)
    private val presenceRegistry = registryOverride ?: companionRegistry
    private val companion = CompanionObservationPolicy(Build.VERSION.SDK_INT, context.packageName, presenceRegistry)
    private val unsupported = kotlinx.coroutines.channels.Channel<Long>(kotlinx.coroutines.channels.Channel.CONFLATED)
    /** A model that nobody here knows has just answered. Said once, by the app on screen or opened
     * shortly after; kept in memory only, never a state of the pair. */
    internal val unsupportedModels: Flow<Unit> = unsupported.receiveAsFlow()
        .filter { SystemClock.elapsedRealtime() - it in 0 until UNSUPPORTED_NOTICE_MS }.map { }
    private val lifetimes = ConnectionLifetimes()
    private var lastProbe: PairAddress? = null
    private val gate = AirPodsStartGate(store, exitHistoryOverride ?: AndroidExitHistoryProvider(context), RuntimeClock { System.currentTimeMillis() },
        UUID.randomUUID().toString(), Process.myPid(), if (Build.VERSION.SDK_INT >= 28) Application.getProcessName() else context.packageName, Build.VERSION.SDK_INT, object : RuntimeOwnerFacade {
            override fun start(admission: ConnectionAdmission, generation: Long) = startOwner(admission)
            override fun stop() = stopOwner()
            override fun cleanup(): OwnerCleanup = ownerCleanup()
        }, testEntitled = { a -> functionalStartAuthorized(a) },
        qualificationEntitled = { a -> dev.lelonio.square.BuildConfig.DEBUG && testPermit?.allowed(visibility.value) == true &&
            qualificationAuthority?.valid(a.address, a.expectedConsentGeneration) == true })
    private val lock = Any()
    @Volatile private var setupVisible = false
    @Volatile private var ticket: ConnectionAdmission? = null
    private var sessionScope: CoroutineScope? = null
    private var serviceBinding: ControlServiceBinding? = null
    /** A Stop tapped in the notification and not yet written. Nothing may start meanwhile. */
    @Volatile private var stopRequested = false
    /** Stop actions of the notifications this process has shown, the last few. Nothing else can send them. */
    private val shownStops = LinkedHashSet<String>()
    private var service: AirPodsControlService? = null
    private var transport: GuardedTransport? = null
    private var transportLease: AirPodsTransportOwnership.Lease? = null
    @Volatile private var media: AirPodsMediaPort? = null
    private var observation: ObservationRegistration? = null
    private data class PendingPresence(val registration: ObservationRegistration, val pair: PairAddress,
        val associationId: Int?, val consent: Long, val epoch: Long)
    private var presenceEpoch = 0L
    private var pendingPresence: PendingPresence? = null
    private var readiness: AutoCloseable? = null
    private data class PendingAutomaticStart(val pair: PairAddress, val consent: Long,
        val epoch: Long, val ingress: StartIngress, val recovered: Boolean = false)
    private var pendingAutomaticStart: PendingAutomaticStart? = null
    private data class PendingDiscovery(val pair: PairAddress, val selected: PairAddress?,
        val consent: Long, val system: Boolean, val opening: Long?,
        val viaA2dp: Boolean = false, val sticky: AirPodsControlService? = null,
        /** Its one new attempt after a failed close is spent. Only a new event may try again. */
        val recovered: Boolean = false) {
        val systemConnection get() = system && viaA2dp
    }
    private var pendingDiscovery: PendingDiscovery? = null
    // A connected broadcast can overtake EOF on the previous socket. Retain at most one
    // event for that owner, never an unlimited retry permission for a later failure.
    private data class Reconnect(val owner: ConnectionAdmission, val request: PendingDiscovery)
    private var reconnect: Reconnect? = null
    private var failedAudio: PairAddress? = null
    private var startingSticky: AirPodsControlService? = null
    private val receiverLock = Any()
    private var automaticReadiness: AutoCloseable? = null
    private fun invalidateAutomaticStart() {
        pendingAutomaticStart = null; automaticReadiness?.close(); automaticReadiness = null
    }
    private class PendingFunctionalStart(val pair: PairAddress, val consent: Long, val actionCurrent: () -> Boolean) {
        val ready = CompletableDeferred<Boolean>()
    }
    private var pendingFunctionalStart: PendingFunctionalStart? = null
    private var functionalReadiness: AutoCloseable? = null
    private class PendingAppOpening(val pair: PairAddress, val consent: Long,
        val foreground: AirPodsForegroundState, val epoch: Long) {
        val ready = CompletableDeferred<Boolean>()
    }
    private var pendingAppOpening: PendingAppOpening? = null
    private var openingReadiness: AutoCloseable? = null
    // Set only around gate.attempt(APP_OPEN), never retained by an established session.
    private var startingAppOpening: PendingAppOpening? = null
    // A failure while this foreground epoch was already visible cannot turn another callback
    // from that same opening into a retry. Boolean visibility itself never acquires an owner.
    private var controlFailureForegroundEpoch: Long? = null
    private fun invalidateAppOpening() = synchronized(gate) {
        pendingAppOpening?.ready?.complete(false); pendingAppOpening = null
        openingReadiness?.close(); openingReadiness = null
    }
    private fun appOpeningCurrent(p: PendingAppOpening): Boolean {
        val data = store.snapshot().getOrNull() ?: return false
        return pendingAppOpening === p && !disposed && testPermit == null &&
            p.foreground.isCurrentForeground(p.epoch) && data.selectedPair == p.pair &&
            data.start.enabled && !data.start.blocked &&
            data.start.consentGeneration == p.consent
    }
    private fun functionalStartAuthorized(a: ConnectionAdmission): Boolean {
        val pending = pendingFunctionalStart ?: return false
        return !disposed && setupVisible && testPermit?.allowed(visibility.value) == true &&
            pending.pair == a.address && pending.consent == a.expectedConsentGeneration && pending.actionCurrent()
    }
    private class PendingExplicitStart(val pair: PairAddress, val consent: Long,
        val presence: Long, val purpose: ConnectionPurpose, val visibleActionCurrent: () -> Boolean) {
        val ready = CompletableDeferred<Boolean>()
    }
    private var pendingExplicitStart: PendingExplicitStart? = null
    private var explicitReadiness: AutoCloseable? = null
    // Exists only across the synchronous gate attempt, including its durable marker I/O.
    private var startingExplicitStart: PendingExplicitStart? = null
    private fun invalidateExplicitStart() {
        pendingExplicitStart?.ready?.complete(false); pendingExplicitStart = null
        explicitReadiness?.close(); explicitReadiness = null
    }
    private fun explicitStartCurrent(p: PendingExplicitStart): Boolean {
        val data = store.snapshot().getOrNull() ?: return false
        return pendingExplicitStart === p && !disposed && presenceEpoch == p.presence &&
            p.visibleActionCurrent() && (p.purpose != ConnectionPurpose.VERIFICATION_ONLY || setupVisible) &&
            (p.purpose != ConnectionPurpose.PRODUCT || productConformance()) &&
            data.selectedPair == p.pair && data.start.enabled && !data.start.blocked &&
            data.start.consentGeneration == p.consent
    }
    private fun invalidatePresence(preserveLink: Boolean = false) = synchronized(gate) {
        val keep = preserveLink && facts.permitted()
        val waitingForCleanup = pendingAutomaticStart?.takeIf {
            keep && automaticReadiness == null && gate.cleanupUnconfirmed
        }
        if (keep) {
            // Neither editing preferences nor another permission ends an audio link.
            // During retirement the event can already belong to pendingDiscovery. An opening
            // waiting there is checked against its own foreground when it is used.
            reconnect = reconnect?.takeIf { sessionCurrent(it.owner) }
        } else {
            pendingDiscovery = null
            reconnect = null
            failedAudio = null
            cancelControlRetry()
            finishWaitingService()
        }
        invalidateExplicitStart()
        invalidateAppOpening()
        invalidateAutomaticStart()
        presenceEpoch++; pendingPresence = null; readiness?.close(); readiness = null
        pendingAutomaticStart = waitingForCleanup?.copy(epoch = presenceEpoch)
        pendingFunctionalStart?.ready?.complete(false); pendingFunctionalStart = null
        functionalReadiness?.close(); functionalReadiness = null
    }
    /** What this audio link has already spent of [CONTROL_RETRY_DELAYS_MS]. */
    private class ControlRetries(val pair: PairAddress, val ordinal: Long?) { var spent = 0 }
    private var controlRetries: ControlRetries? = null
    private var controlRetry: Job? = null
    private fun cancelControlRetry() { controlRetry?.cancel(); controlRetry = null }
    /** The service of the failed channel, still in the foreground during the two waits: from the
     * background Android would refuse a new one. The rest of its session is closed as always. */
    private var waitingService: AirPodsControlService? = null
    private var keepServiceWaiting = false
    private var resumedService: AirPodsControlService? = null
    private fun finishWaitingService() { waitingService?.finishFromOwner(); waitingService = null }
    private fun retryWait(pair: PairAddress, ordinal: Long?): Long? =
        CONTROL_RETRY_DELAYS_MS.getOrNull(controlRetries?.takeIf { it.pair == pair && it.ordinal == ordinal }?.spent ?: 0)
            ?.takeIf { !disposed && testPermit == null && facts.connected(pair) }
    /** Under the gate, once the failed channel is retired. Two attempts for each audio link, however
     * many times its channel fails; then it waits, as before, for a new link, an opening or the user.
     * Stop, a lost link or permission and a new choice cancel it through [invalidatePresence]. */
    private fun scheduleControlRetry(pair: PairAddress, ordinal: Long?) {
        cancelControlRetry()
        if (ticket != null) return
        val wait = retryWait(pair, ordinal)?.takeIf { mutableRuntime.value.controlRecovery == ControlChannelRecovery.WAITING }
            ?: return finishWaitingService()
        val link = controlRetries?.takeIf { it.pair == pair && it.ordinal == ordinal }
            ?: ControlRetries(pair, ordinal).also { controlRetries = it }
        link.spent++
        waitingService?.showWaiting(this)
        controlRetry = processScope.launch {
            delay(wait)
            val self = coroutineContext[Job]
            synchronized(gate) {
                if (controlRetry !== self) return@launch
                controlRetry = null
                // The audio of a new link has its own first attempt.
                if (ticket != null) return@launch
                if (disposed || !facts.permitted() || !facts.connected(pair) ||
                    lifetimes.ordinal(pair) != ordinal || store.snapshot().getOrNull()?.selectedPair != pair) {
                    finishWaitingService()
                    return@launch
                }
                val result = admit(StartIngress.CONTROL_RETRY, ConnectionPurpose.PRODUCT)
                if (result == GateResult.Denied(GateReason.CLEANUP_PENDING) || result == GateResult.Denied(GateReason.START_FAILED))
                    scheduleControlRetry(pair, ordinal)
                else if (result is GateResult.Denied) finishWaitingService()
            }
            updateConnectionReceiver()
        }
    }
    /** The page's own button, while the audio is connected and the controls are not. One attempt. */
    internal suspend fun retryControls(drawn: Long? = null): GateResult = withContext(Dispatchers.IO) {
        if (!migrate()) return@withContext GateResult.Denied(GateReason.PERSISTENCE_FAILED)
        if (!visibility.value || !productConformance()) return@withContext GateResult.Denied(GateReason.SETUP_REQUIRED)
        if (gate.cleanupUnconfirmed) settleMediaRetirement()
        synchronized(gate) {
            val data = store.snapshot().getOrNull() ?: return@withContext GateResult.Denied(GateReason.PERSISTENCE_FAILED)
            if (drawn != null && data.start.consentGeneration != drawn) return@withContext GateResult.Denied(GateReason.STALE_GENERATION)
            // An attempt of ours may have started between the drawing and the tap: that is what was asked.
            ticket?.takeIf(::sessionCurrent)?.let { return@withContext GateResult.Started(it.expectedConsentGeneration) }
            cancelControlRetry()
            // It takes the place of the attempt in waiting: refused, nothing is left to wait for.
            admit(StartIngress.USER_RETRY, ConnectionPurpose.PRODUCT).also { if (it is GateResult.Denied) finishWaitingService() }
        }.also { updateConnectionReceiver() }
    }
    private var detector = PinnedHeadGestureDetector()
    private val calls = OrdinaryCallOperations(callPort)
    private var gestureContext: Any? = null
    private val headInputLock = Any()
    private var lastHeadAt = 0L
    /** When a gesture was last accepted. */
    @Volatile private var gestureTakenAt: Long? = null
    private data class HeadContextKey(val host: HostSettings, val nod: HeadAction, val shake: HeadAction,
        val call: OrdinaryCallState, val callEpoch: Long, val generation: Long, val target: Any?,
        val format: HeadPacketFormat?, val visible: Boolean, val platformEpoch: Long)
    private data class HeadContext(val key: HeadContextKey, val settingsRevision: Long,
        val port: AirPodsMediaPort?, val mediaRevision: Long)
    private val headContexts = HeadGestureContextCache<HeadContext?>({ SystemClock.elapsedRealtime() })
    private fun resetHeadInput() = synchronized(headInputLock) {
        detector = detector.fresh(); gestureContext = null; lastHeadAt = 0
    }
    /** Called by the independent session worker, at most 10Hz, never by a sensor sample. */
    internal suspend fun refreshHeadContext() {
        val a = ticket
        if (a == null || !sessionCurrent(a)) { headContexts.invalidate(); return }
        headContexts.refresh {
            val revision = store.revision
            val p = store.snapshot().getOrNull()?.pairs?.get(a.address)
            val s = state.value
            val visible = visibility.value
            val epoch = platformEpoch.get()
            if (p == null || !p.host.headGestures || !p.host.automationsEnabled ||
                (!visible && !p.host.fluidifyBackgroundEnabled && calls.observe().state != OrdinaryCallState.RINGING) || s.activePacketFormat == null) null
            else {
                val call = calls.observe()
                val callEpoch = calls.epoch
                val port = media
                val mediaRevision = port?.gestureContextRevision ?: 0
                val target = if (call.state == OrdinaryCallState.RINGING || port == null) null
                    else withContext(Dispatchers.Main.immediate) { port.gestureContext() }
                if (store.revision != revision || platformEpoch.get() != epoch || !sessionCurrent(a) ||
                    media !== port || (port?.gestureContextRevision ?: 0) != mediaRevision) null
                else HeadContext(HeadContextKey(p.host, p.nodAction, p.shakeAction, call, callEpoch,
                    s.generation, target, s.activePacketFormat, visible, epoch), revision, port, mediaRevision)
            }
        }
    }
    internal suspend fun runHeadContextLoop(sessionCurrent: () -> Boolean) {
        // No timer or platform reads without tracking. State changes restart this worker.
        state.map { it.activePacketFormat != null }.distinctUntilChanged().collectLatest { tracking ->
            if (!tracking) { headContexts.invalidate(); resetHeadInput(); return@collectLatest }
            var revision = Long.MIN_VALUE
            var host: HostSettings? = null
            while (currentCoroutineContext().isActive && sessionCurrent()) {
                val currentRevision = store.revision
                if (revision != currentRevision) {
                    host = ticket?.address?.let { store.snapshot().getOrNull()?.pairs?.get(it)?.host }
                    revision = currentRevision
                }
                val settings = host
                if (settings?.headGestures == true && settings.automationsEnabled &&
                    (visibility.value || settings.fluidifyBackgroundEnabled || calls.observe().state == OrdinaryCallState.RINGING)) refreshHeadContext()
                else { headContexts.invalidate(); resetHeadInput() }
                delay(100)
            }
        }
    }
    private fun currentHeadContext(): HeadContext? = headContexts.current()?.takeIf {
        // While ringing, media-port/visibility churn must not invalidate the context
        // mid-gesture: call dispatch re-checks the live call epoch itself.
        it.settingsRevision == store.revision &&
            (it.key.call.state == OrdinaryCallState.RINGING || it.port === media) &&
            (it.key.call.state == OrdinaryCallState.RINGING || it.mediaRevision == (media?.gestureContextRevision ?: 0)) &&
            it.key.platformEpoch == platformEpoch.get() &&
            (it.key.call.state == OrdinaryCallState.RINGING || it.key.visible == visibility.value) &&
            it.key.generation == state.value.generation && it.key.format == state.value.activePacketFormat
    }
    /** Ordered sensor input: volatile cache reads and the unchanged pinned detector only.
     * A partial gesture can survive a brief context invalidation. A full recognition consumes
     * its extrema even when dispatch is suppressed. Effects still require fresh live checks. */
    internal suspend fun consumeHead(event: Received<AacpEvent>) {
        val h = (event.value as? AacpEvent.Head)?.sample ?: return
        val a = ticket ?: return
        if (disposed || ticket !== a || event.generation != state.value.generation) return
        val input = currentHeadContext()?.takeIf { SystemClock.elapsedRealtime() - event.atMs in 0..1_000 }
        val key = input?.key
        // Any context change (assignments, settings, target, call epoch, visibility)
        // restarts the detector: a partial gesture never crosses a context boundary.
        val epochKey = key
        val yes = synchronized(headInputLock) {
            if ((epochKey != null && gestureContext != epochKey) || event.atMs - lastHeadAt !in 0..1_000) {
                detector = detector.fresh()
            }
            if (epochKey != null) gestureContext = epochKey
            lastHeadAt = event.atMs
            detector.processHeadOrientation(h.horizontal, h.vertical)
            val detected = detector.detect()
            // A recognition formed without a live context is consumed: it must never
            // fire later on neutral input under a different call/media context.
            if (detected != null && input == null) detector = detector.fresh()
            detected.takeIf { input != null }
        } ?: return
        key ?: return
        // Whoever nods goes on moving the head for a moment. A call is answered in any case.
        if (key.call.state != OrdinaryCallState.RINGING &&
            gestureTakenAt?.let { SystemClock.elapsedRealtime() - it < GESTURE_PAUSE_MS } == true) return resetHeadInput()
        if (key.call.state == OrdinaryCallState.RINGING) {
            val result = synchronized(platformLock) { calls.request(yes, key.callEpoch) {
                sessionCurrent(a) && writable() &&
                    gate.platformAuthorization(a.address, a.expectedConsentGeneration) == null
            } }
            if (result == PlatformResult.RequestAccepted) gestureTaken(yes)
            synchronized(platformLock) { if (platformEpoch.get() == key.platformEpoch && sessionCurrent(a)) fail("CALL_${platformCode(result)}") }
        } else if (noCallOrMix()) {
            val action = if (yes) key.nod else key.shake
            val gesture = when (action) {
                HeadAction.TOGGLE_PLAYBACK -> AirPodsMediaGesture.TOGGLE_PLAYBACK
                HeadAction.NEXT -> AirPodsMediaGesture.NEXT
                HeadAction.PREVIOUS -> AirPodsMediaGesture.PREVIOUS
                else -> null
            }
            if (gesture != null && withContext(Dispatchers.Main.immediate) {
                val port = media ?: return@withContext false
                val target = key.target ?: return@withContext false
                // Fresh expensive checks only for a detected action, immediately before effects.
                sessionCurrent(a) && currentHeadContext()?.key == key && noCallOrMix() &&
                    port.gestureContext() == target && port.gesture(gesture, target)
            }) gestureTaken(yes)
        }
        resetHeadInput()
    }
    private val platformEpoch = java.util.concurrent.atomic.AtomicLong()
    private var audioDeadline: Job? = null
    @Volatile private var audioReceipt: AirPodsAudioSetupReceipt? = null
    @Volatile private var observedSetupReceipt: AirPodsAudioSetupReceipt? = null
    @Volatile private var observedSetupAt: Long? = null
    private val mutableAudioResult = MutableStateFlow<PlatformResult?>(null)
    val audioResult = mutableAudioResult.asStateFlow()
    private val mutableAudioProfile = MutableStateFlow(ProfileConnection.UNRESOLVED)
    val audioProfile = mutableAudioProfile.asStateFlow()
    private fun observeAudioProfile(pair: PairAddress?) {
        val observed = if (pair != null && facts.permitted() && facts.bonded(pair)) facts.connection(pair) else ProfileConnection.UNRESOLVED
        if (mutableAudioProfile.value != observed) {
            mutableAudioProfile.value = observed
            observer.observe(QualificationEvent(QualificationStep.AUDIO, QualificationPhase.OBSERVED,
                state.value.generation, value = observed.ordinal, flags = 10))
        }
    }
    @Volatile private var latestAudio: PlatformAction? = null
    private fun createAudio() = OrdinaryAudioOperations(audioProfileFactory(), SystemClock::elapsedRealtime) { action ->
        val p = store.snapshot().getOrNull()?.pairs?.get(action.pair)
        AudioAuthorization(facts.bonded(action.pair), facts.permitted(), platformCurrent(action), noCallOrMix(),
            p?.host?.let { it.automationsEnabled && it.disconnectUnworn && (visibility.value || it.fluidifyBackgroundEnabled) } == true,
            state.value.ears?.let { it.generation == state.value.generation && SystemClock.elapsedRealtime() - it.atMs in 0..5_000 && it.value.normalized == EarState.NONE } == true,
            p?.host?.let { it.automationsEnabled && it.earResume && (visibility.value || it.fluidifyBackgroundEnabled) } == true,
            state.value.ears?.let { it.generation == state.value.generation && SystemClock.elapsedRealtime() - it.atMs in 0..5_000 &&
                it.value.normalized != EarState.NONE && it.value.normalized != EarState.UNKNOWN } == true)
    }
    /** Lock order: gate -> platformLock -> audio monitor, never the reverse. OrdinaryAudioOperations
     * delivers completions (record) only after releasing its monitor, so record may take platformLock. */
    private val platformLock = Any()
    private var audio = createAudio()
    private fun cancelPlatform() = synchronized(platformLock) {
        // Lock-free revocation first: a cold callback already inside its live checks holds the audio
        // monitor; it must not reach the platform after this point, and close() then waits for it.
        audio.revoke()
        headContexts.invalidate()
        platformEpoch.incrementAndGet(); latestAudio = null; mutableAudioResult.value = null
        audioDeadline?.cancel(); audioDeadline = null; audio.close(); audio = createAudio()
        resetHeadInput()
    }
    private fun platformCurrent(action: PlatformAction): Boolean {
        val d = store.snapshot().getOrNull() ?: return false
        val verified = d.pairs[action.pair]?.verification?.conformanceBuild == buildFingerprint
        return !disposed && gate.platformAuthorization(action.pair, action.consentGeneration) == null && d.selectedPair == action.pair && d.start.enabled && !d.start.blocked &&
            d.start.consentGeneration == action.consentGeneration && state.value.generation == action.sessionGeneration &&
            facts.permitted() && facts.bonded(action.pair) &&
            (if (testPermit != null) testPermit.allowed(visibility.value) && (qualificationAuthority == null || qualificationAuthority.valid(action.pair, action.consentGeneration)) && (runtime.value.setupVerified || airPodsQualificationBuild(context)?.let { audioReceipt?.valid(action.pair, it) } == true) else productConformance() && verified)
    }
    @Suppress("DEPRECATION")
    private fun noCallOrMix(): Boolean = runCatching {
        val manager = context.getSystemService(AudioManager::class.java)
        val c = calls.observe()
        manager != null && manager.mode == AudioManager.MODE_NORMAL && !manager.isBluetoothScoOn &&
            manager.activePlaybackConfigurations.size <= 1 &&
            c.state in setOf(OrdinaryCallState.UNKNOWN, OrdinaryCallState.IDLE) && !c.ambiguous
    }.getOrDefault(false)
    suspend fun requestAudio(operation: AudioOperation, origin: AudioOrigin = AudioOrigin.MANUAL): PlatformResult = withContext(Dispatchers.IO) {
        val d = store.snapshot().getOrNull() ?: return@withContext PlatformResult.Denied(PlatformFailure.NOT_ENTITLED)
        val pair = d.selectedPair ?: return@withContext PlatformResult.Denied(PlatformFailure.NOT_SELECTED_BONDED)
        // The ears ask on every insertion. Nothing to ask for when the audio is already here.
        if (origin == AudioOrigin.INSERTED && operation == AudioOperation.CONNECT && facts.connected(pair))
            return@withContext PlatformResult.RequestAccepted
        // The page tells the outcome of what the user asked, never of what the app tried by itself.
        val shown = origin == AudioOrigin.MANUAL
        val action = PlatformAction(pair, state.value.generation, d.start.consentGeneration, SystemClock.elapsedRealtime())
        val epoch = platformEpoch.get()
        val foreground = visibility as? AirPodsForegroundState
        val foregroundEpoch = if (origin == AudioOrigin.MANUAL) foreground?.captureForeground() else null
        val guard = { (origin != AudioOrigin.MANUAL || (if (foreground != null) foregroundEpoch != null && foreground.isCurrentForeground(foregroundEpoch) else testPermit == null && visibility.value)) && platformEpoch.get() == epoch && platformCurrent(action) && (if (origin == AudioOrigin.MANUAL) visibility.value else writable()) }
        // Called from the audio completion outside its monitor, or from here; never under the audio monitor.
        fun record(result: PlatformResult) { processScope.launch { synchronized(platformLock) {
            if (latestAudio === action && guard()) {
                if (shown) {
                    if (result == PlatformResult.Queued && mutableAudioResult.value != null && mutableAudioResult.value != PlatformResult.Queued) return@synchronized
                    mutableAudioResult.value = result
                }
                observer.observe(QualificationEvent(QualificationStep.AUDIO, QualificationPhase.UNCONFIRMED,
                    action.sessionGeneration, token = action.consentGeneration, value = operation.ordinal, flags = when(result) {
                        PlatformResult.Queued -> 1; PlatformResult.RequestAccepted -> 2
                        is PlatformResult.SettingsRequired -> 3; is PlatformResult.Denied -> 4
                    }))
                if (shown) mutableRuntime.value = mutableRuntime.value.copy(failure = "AUDIO_${operation}_${platformCode(result)}")
            }
        } } }
        val result = synchronized(platformLock) {
            val previous = latestAudio
            val previousResult = mutableAudioResult.value
            latestAudio = action
            if (shown) mutableAudioResult.value = null
            audio.request(action, operation, origin, guard) { record(it) }.also {
                if (it == PlatformResult.Denied(PlatformFailure.BUSY)) { latestAudio = previous; mutableAudioResult.value = previousResult }
            }
        }
        record(result)
        if (result == PlatformResult.Queued) synchronized(platformLock) {
            // Armed only while this action is still current; a Stop/revocation in between already won.
            if (platformEpoch.get() == epoch && latestAudio === action) {
                audioDeadline?.cancel()
                audioDeadline = processScope.launch { delay(5_001); synchronized(platformLock) { if (platformEpoch.get() == epoch && latestAudio === action) audio.cancelPending() } }
            }
        }
        result
    }
    private fun platformCode(result: PlatformResult): String = when (result) {
        PlatformResult.RequestAccepted -> "REQUEST_SUBMITTED_UNCONFIRMED"
        PlatformResult.Queued -> "QUEUED_UNCONFIRMED"
        is PlatformResult.Denied -> "DENIED_${result.reason}"
        is PlatformResult.SettingsRequired -> "SETTINGS_REQUIRED_${result.reason}"
    }
    /** Confirmation cue, only for an action that was accepted: a gesture with nothing assigned, or
     * refused, is silent. Upstream plays bundled wav sounds; a short system tone says the same
     * without ~800KB of assets. */
    private fun gestureTaken(yes: Boolean) {
        gestureTakenAt = SystemClock.elapsedRealtime()
        runCatching {
            val tone = android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 80)
            tone.startTone(if (yes) android.media.ToneGenerator.TONE_PROP_ACK else android.media.ToneGenerator.TONE_PROP_NACK, 150)
            processScope.launch { delay(300); runCatching { tone.release() } }
        }
    }
    /** The user is looking at the sensor in Diagnostics: it stays on for them while the app is open. */
    @Volatile private var watchedTracking = false
    /** When the music on the pair fell silent, if it did in this session. */
    @Volatile private var silentSince: Long? = null
    /** Music on, or only just silent. A gesture that plays as well as pauses keeps its other half
     * for two minutes; for the rest the gap between two tracks is not worth a stop and a start. */
    private fun musicForGestures(p: PairSettings): Boolean {
        val port = media ?: return false
        if (port.playing.value) return true
        val grace = if (HeadAction.TOGGLE_PLAYBACK in listOf(p.nodAction, p.shakeAction)) PLAY_PAUSE_GRACE_MS else TRACK_GAP_MS
        return silentSince?.let { SystemClock.elapsedRealtime() - it < grace } == true
    }
    /** Three decisions after the music stops, no polling: now, past a track gap, past the two minutes. */
    internal suspend fun followMusic(port: AirPodsMediaPort) {
        var played = false
        port.playing.collectLatest { playing ->
            if (media !== port) return@collectLatest
            silentSince = if (!playing && played) SystemClock.elapsedRealtime() else null
            played = playing || played
            armTracking()
            if (silentSince == null) return@collectLatest
            delay(TRACK_GAP_MS); armTracking()
            delay(PLAY_PAUSE_GRACE_MS - TRACK_GAP_MS); armTracking()
        }
    }
    /** The sensor streams over the radio: only while a gesture could do something. A ringing call can
     * be answered with the screen off; anything else needs the buds in, music on and an action. */
    private fun headSensorNeeded(p: PairSettings): Boolean {
        if (!p.host.headGestures || !p.host.automationsEnabled) return false
        if (calls.observe().state == OrdinaryCallState.RINGING) return true
        if (!visibility.value && !p.host.fluidifyBackgroundEnabled) return false
        if (p.nodAction == HeadAction.NONE && p.shakeAction == HeadAction.NONE) return false
        val ears = state.value.let { s -> s.ears?.takeIf { it.generation == s.generation } }?.value ?: return false
        return (ears.firstRaw == 0 || ears.secondRaw == 0) && musicForGestures(p)
    }
    /** Ears, music, calls and settings decide from their own workers. Decided and requested in one
     * step, the last decision is always made on the latest facts. Nothing in here takes the gate. */
    private val trackingDecision = Any()
    private fun armTracking() = synchronized(trackingDecision) {
        val p = ticket?.address?.let { store.snapshot().getOrNull()?.pairs?.get(it) } ?: return@synchronized
        if (writable()) repository.setHeadTracking(if (p.headPacketAlternate) HeadPacketFormat.ALTERNATE else HeadPacketFormat.STANDARD,
            headSensorNeeded(p) || (watchedTracking && trackingAvailability(true).reason == null))
    }
    fun tileUnavailableReason(): String? {
        if (!writable()) return "NO_ADMITTED_SESSION"
        val s = state.value
        return if (s.nextTileListeningMode() != null) null else "MODE_UNAVAILABLE_OR_PENDING"
    }
    fun cycleTile(): Boolean {
        if (tileUnavailableReason() != null) return false
        val next = state.value.nextTileListeningMode() ?: return false
        return setProperty(CommandProperty.MODE, PropertyValue.Number(next.wire))
    }
    private val tileClicks = Dispatchers.IO.limitedParallelism(1)
    /** The tile's click. Bond and permission are read off the main thread, in the order of the taps. */
    internal fun cycleTileFromMain(done: () -> Unit) {
        processScope.launch(tileClicks) {
            cycleTile()
            withContext(Dispatchers.Main) { done() }
        }
    }
    private var retainObservationForDisconnect = false
    private val failedTransports = mutableListOf<GuardedTransport>()
    private val failedMedia = mutableListOf<AirPodsMediaPort>()
    // Stop/lifecycle. Revoked ports whose serial stop() is queued on main: guarded by lock, the
    // count mirrored for waiters that hold neither lock nor gate. Declared before init on purpose.
    private val retiringMedia = mutableListOf<AirPodsMediaPort>()
    private val retiringCount = MutableStateFlow(0)
    // A stopped foreground service must finish before its replacement can claim the registry.
    // Otherwise its queued stopSelf()/onDestroy can tear down the newly admitted owner.
    private val retiringServices = mutableSetOf<AirPodsControlService>()
    private val retiringServiceCount = MutableStateFlow(0)
    private val retiringLease = MutableStateFlow<AirPodsTransportOwnership.Lease?>(null)
    private val migrationLock = Mutex()
    @Volatile private var migrationReady = false
    private suspend fun migrate(): Boolean = migrationLock.withLock {
        if (!migrationReady) migrationReady = if (testPermit != null) true else AirPodsPreferences(context).migrateInto(store).isSuccess
        migrationReady
    }
    private val buildFingerprint get() = Build.FINGERPRINT

    @Volatile private var disposed = false
    private val receiver: BroadcastReceiver
    init {
        require((testPermit == null) == (scratchStore == null))
        require(qualificationAuthority == null || (dev.lelonio.square.BuildConfig.DEBUG && testPermit != null))
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_UUID)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED); addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(android.bluetooth.BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(android.telephony.TelephonyManager.ACTION_PHONE_STATE_CHANGED)
        }
        receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { headContexts.invalidate(); processScope.launch {
                if (i?.action == android.telephony.TelephonyManager.ACTION_PHONE_STATE_CHANGED) {
                    calls.observe(); resetHeadInput(); armTracking()
                } else {
                    val connected = i?.action == BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED &&
                        i.getIntExtra(BluetoothProfile.EXTRA_STATE, -1) == BluetoothProfile.STATE_CONNECTED
                    refresh(StartIngress.RECEIVER, allowAcquisition = !connected || testPermit != null)
                    if (testPermit == null && i?.action in setOf(BluetoothDevice.ACTION_BOND_STATE_CHANGED,
                            BluetoothDevice.ACTION_UUID, android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED,
                            android.bluetooth.BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)) {
                        updateConnectionReceiver()
                        if (visibility.value && ticket == null) {
                            // Only the privileged manifest receiver can signal a new link.
                            if (connected) i.connectedAudioDevice()?.let { discover(eventDevice = it) }
                            else discover()
                        }
                    }
                }
            } }
        }
        // Bluetooth broadcasts originate from the privileged Bluetooth process, not necessarily system UID.
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        else context.registerReceiver(receiver, filter)
        processScope.launch { visibility.collect { visible -> withContext(Dispatchers.Main.immediate) { media?.setUiVisible(visible) }
            if (visible && ticket != null) refresh(StartIngress.APP_OPEN, allowAcquisition = false)
            if (!visible && !visibility.value) { invalidateAppOpening(); watchedTracking = false }
            armTracking()
            if (!visible && !visibility.value) {
                ticket?.takeIf { it.purpose == ConnectionPurpose.VERIFICATION_ONLY }?.let { finishVerification(it, left = true) }
                if (testPermit != null && !testPermit.allowed(false)) stopControls(SuppressReason.REVOKED)
            }
        } }
    }

    private fun restoreProductAccess() {
        if (testPermit != null || !facts.permitted() ||
            store.snapshot().getOrNull()?.start?.interruption == null) return
        val accepted = context.getSharedPreferences("airpods_access", Context.MODE_PRIVATE)
            .getBoolean("noticeAccepted", false)
        val reason = gate.restoreProductAccess(accepted) ?: return
        android.util.Log.i("AirPods", "Control access restored reason=$reason")
    }

    /**
     * A2DP can be cold at boot, at the end of the permission dialog and even at the
     * Bluetooth broadcast. Hold the receiver only for this bounded query. The intent's
     * address, name and state have no authority over the choice or over verification.
     * [only]: the row the user has just chosen; nothing else may start in its place.
     */
    internal suspend fun discover(fromSystem: Boolean = false, opening: Long? = null,
        eventDevice: PairAddress? = null, newLink: Boolean = false, sticky: AirPodsControlService? = null,
        handoverFrom: PairAddress? = null, only: PairAddress? = null) = withContext(Dispatchers.IO) {
        if (disposed || testPermit != null || !productConformance() || !migrate()) return@withContext
        if (!facts.permitted()) {
            refresh(StartIngress.RESTORE, allowAcquisition = false)
            updateConnectionReceiver()
            return@withContext
        }
        restoreProductAccess()
        var before = store.snapshot().getOrNull() ?: return@withContext
        before.selectedPair?.let { selected ->
            if (facts.bond(selected) == BondFact.NONE) {
                synchronized(gate) { androidBondRemoved(selected) }
                before = store.snapshot().getOrNull() ?: return@withContext
            }
        }
        if (before.start == StartState() || before.legacyMissingGrant()) {
            // Neither a receiver nor a passive opening can supply the first acknowledgement.
            if (fromSystem || opening != null || !visibility.value ||
                !context.getSharedPreferences("airpods_access", Context.MODE_PRIVATE).getBoolean("noticeAccepted", false) ||
                !gate.firstDiscoveryConsent(before.start)) return@withContext
            before = store.snapshot().getOrNull() ?: return@withContext
        }
        updateConnectionReceiver()
        // The visible receiver can start the first probe. Only a privileged
        // transition can signal another link without a disconnected snapshot.
        val viaA2dp = eventDevice != null && (!fromSystem || newLink)
        if (before.start.blocked || before.start.consentGeneration == 0L ||
            (ticket != null && !(fromSystem && viaA2dp))) return@withContext
        val connected = facts.connectedAudio() ?: run {
            val ready = CompletableDeferred<Unit>()
            val registration = facts.whenProfileReady { ready.complete(Unit) }
            try {
                if (registration != null && withTimeoutOrNull(5_000) { ready.await() } != null)
                    facts.connectedAudio() else null
            } finally { registration?.close() }
        }
        // On revocation Android can return an empty list, refuse the profile or never
        // complete the callback. None of those paths may skip the durable revocation.
        if (!facts.permitted()) {
            refresh(StartIngress.RESTORE, allowAcquisition = false)
            updateConnectionReceiver()
            return@withContext
        }
        val pair = automaticPair(before, connected ?: return@withContext) ?: return@withContext
        if (only != null && pair != only) return@withContext
        // The only compatible pair left may never have been verified: its first check is automatic too.
        if (handoverFrom != null && (pair == handoverFrom ||
                facts.connection(handoverFrom) != ProfileConnection.DISCONNECTED)) return@withContext
        // The broadcast can veto a mismatch, never select one of several devices.
        if (eventDevice != null && eventDevice != pair) return@withContext
        val request = PendingDiscovery(pair, before.selectedPair, before.start.consentGeneration, fromSystem,
            opening, viaA2dp, sticky)
        synchronized(gate) { tryDiscovery(request) }
        updateConnectionReceiver()
    }

    /** Called under the gate, including once more after a retiring service confirms shutdown. */
    private fun tryDiscovery(waiting: PendingDiscovery) {
        val request = waiting.copy(opening = waiting.opening?.takeIf { !waiting.system || openingCurrent(it) })
        val pair = request.pair
        val data = store.snapshot().getOrNull() ?: return
        if (!facts.permitted()) {
            if (data.start.consentGeneration == request.consent && !data.start.blocked) {
                gate.stop(SuppressReason.REVOKED)
            }
            return
        }
        if (disposed || stopRequested || pendingExplicitStart != null || gate.locallySuppressed ||
            !request.current() || !productConformance() || !facts.bonded(pair) ||
            !facts.connected(pair) || data.start.consentGeneration != request.consent ||
            data.selectedPair != request.selected || automaticPair(data, facts.connectedAudio() ?: return) != pair) return
        if (data.selectedPair != null && data.selectedPair != pair && data.selectedPair !in data.excludedFromDiscovery) {
            if (facts.connection(data.selectedPair) != ProfileConnection.DISCONNECTED) return
            // The profile snapshot is also evidence that the old pair's link ended.
            // If it returns during this probe, it needs a fresh connection ordinal.
            lifetimes.observe(data.selectedPair, false)
        }
        if (request.viaA2dp && lifetimes.admitted(pair)) return
        ticket?.let { active ->
            if (request.systemConnection && active.purpose == ConnectionPurpose.PRODUCT)
                reconnect = Reconnect(active, request)
            return
        }
        if (gate.cleanupUnconfirmed) {
            if (request.sticky != null) return // no callback may attach a destroyed service
            keepWaiting(request)
            return
        }
        val probe = data.pairs[pair]?.verification == null
        // Off with no Stop: an earlier selection, or a lost bond. Verified pairs start by themselves.
        if (!probe && (data.selectedPair != pair || !data.start.enabled)) {
            if (data.selectedPair != pair && !retireSelection()) return
            if (store.transaction { current ->
                    check(!current.start.blocked && current.start.consentGeneration == request.consent &&
                        current.selectedPair == request.selected && current.pairs[pair]?.verification != null)
                    current.copy(selectedPair = pair, start = current.start.copy(enabled = true)) to Unit
                }.isFailure) return
        }
        if (probe) lastProbe = pair
        // EOF can be observed first, with Android already reporting CONNECTED again.
        if (request.systemConnection && failedAudio == pair) {
            lifetimes.observe(pair, false)
            failedAudio = null
        }
        observeAudioProfile(pair)
        val ingress = when {
            probe -> StartIngress.DISCOVERY
            request.systemConnection -> StartIngress.SYSTEM_CONNECTION
            request.opening != null -> StartIngress.APP_OPEN
            request.system -> StartIngress.SYSTEM_CONNECTION
            else -> StartIngress.RECEIVER
        }
        startingSticky = request.sticky
        try {
            admit(ingress, ConnectionPurpose.PRODUCT, prepareProfile = false, discovery = request)
        } finally { startingSticky = null }
    }

    /** Resumes a real connection once the channel before it was retired. A close that threw has
     * just written a technical interruption: this connection is the ingress that may recover it. */
    private fun resumeLink(request: PendingDiscovery) {
        var current = request
        if (store.snapshot().getOrNull()?.start?.interruption == SuppressReason.START_FAILED) {
            // That close also forgot that this connection is new. It must not count as the old link.
            if (request.systemConnection) lifetimes.observe(request.pair, false)
            if (request.recovered) return // a close that always throws must not keep this link spinning
            restoreProductAccess()
            val start = store.snapshot().getOrNull()?.start ?: return
            if (start.blocked) return
            current = request.copy(consent = start.consentGeneration, recovered = true)
        }
        if (gate.cleanupUnconfirmed) pendingDiscovery = current else tryDiscovery(current)
    }

    /** One request waits for the closing channel and a new connection replaces it. The opening it
     * carries stays: opening the app also starts an ordinary search, which alone is a duplicate. */
    private fun keepWaiting(request: PendingDiscovery) {
        val waiting = pendingDiscovery
        val next = if (waiting == null || request.systemConnection || !waiting.system) request else waiting
        pendingDiscovery = next.copy(opening = request.opening ?: waiting?.opening?.takeIf(::openingCurrent))
    }

    private fun openingCurrent(opening: Long) =
        visibility.value && (visibility as? AirPodsForegroundState)?.isCurrentForeground(opening) == true

    private fun PendingDiscovery.current(): Boolean =
        system || (visibility.value && (opening == null || openingCurrent(opening)))

    private fun retireSelection(): Boolean {
        if (companion.stop() is CompanionResult.Denied) return false
        observation = null
        invalidatePresence()
        cancelPlatform()
        calls.reset()
        return true
    }

    /** Pair selection, evidence and control enablement become visible in one durable write. */
    private fun recordVerification(a: ConnectionAdmission, evidence: PairVerification): Boolean {
        if (!sessionCurrent(a)) return false
        if (!a.provisional) return store.recordSetup(a.address, evidence).isSuccess
        val current = store.snapshot().getOrNull() ?: return false
        val preferred = automaticPair(current, facts.connectedAudio() ?: return false)
        if (preferred != a.address) {
            val event = reconnect?.takeIf { it.owner === a && it.request.pair == preferred }?.request
            gate.disconnected(a.connectionId, a.expectedConsentGeneration)
            if (preferred != null) tryDiscovery(event ?: PendingDiscovery(preferred, current.selectedPair,
                a.expectedConsentGeneration, system = false, opening = null))
            return false
        }
        if (!retireSelection()) return false
        return store.transaction { data ->
            check(data.selectedPair == a.previousSelection && !data.start.blocked &&
                data.start.consentGeneration == a.expectedConsentGeneration)
            val pair = (data.pairs[a.address] ?: PairSettings()).copy(verification = evidence)
            data.copy(selectedPair = a.address, pairs = data.pairs + (a.address to pair),
                start = data.start.copy(enabled = true)) to Unit
        }.isSuccess
    }

    /** Unknown preserves the receiver subscription, but cannot justify a cold-start dialog. */
    private fun compatibleBond(data: AirPodsRuntimeData): Boolean? {
        val excluded = data.excludedFromDiscovery + data.pendingCleanup.map { it.address }
        val bonded = data.pairs.filter { (pair, settings) ->
            pair !in excluded && settings.verification != null
        }.keys.map(facts::bond)
        if (BondFact.BONDED in bonded) return true
        val aacp = facts.hasBondedAacp(excluded)
        return when {
            aacp == true -> true
            BondFact.UNKNOWN in bonded || aacp == null -> null
            else -> false
        }
    }

    internal suspend fun hasCompatibleBond(): Boolean? = withContext(Dispatchers.IO) {
        if (facts.permitted()) store.snapshot().getOrNull()?.let(::compatibleBond) else null
    }

    /** Bluetooth broadcasts can start a dead process. Subscribe only after consent and
     * only for a verified pair or an AACP service in the bonded-device UUID cache. */
    internal fun updateConnectionReceiver() {
        if (testPermit != null || disposed) return
        // Serialize decisions and writes independently of admission. In particular, a slow
        // PackageManager call must not hold up the main thread entering the start gate.
        synchronized(receiverLock) {
            val data = store.snapshot().getOrNull() ?: return
            // Revocation cannot unsubscribe the only cold ingress that can observe a grant
            // in Settings. A known pair also needs this ingress while Android re-pairs it.
            val eligible = when {
                data.start.userStop != null || data.start.consentGeneration == 0L || data.legacyMissingGrant() -> false
                !facts.permitted() -> {
                    // An older version may have disabled the component on revocation.
                    // A stored opt-in can repair it at package replacement without radio IO.
                    if (data.start.interruption != null || data.pairs.values.any { it.verification != null }) true
                    else return
                }
                data.selectedPair == null && data.pairs.any { (address, settings) ->
                    settings.verification != null && address !in data.excludedFromDiscovery &&
                        data.pendingCleanup.none { it.address == address }
                } -> true
                else -> compatibleBond(data) ?: return
            }
            setConnectionReceiverEnabled(context, eligible)
        }
    }

    suspend fun bondedPairs(): List<PairAddress> = withContext(Dispatchers.IO) {
        if (!facts.permitted()) return@withContext emptyList()
        try {
            facts.adapter?.bondedDevices.orEmpty().map { PairAddress(it.address) }
        } catch (_: SecurityException) {
            // Permission can be revoked after permitted(); never expose a partial bonded list.
            emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }
    suspend fun selectPair(address: PairAddress): Result<Unit> = selectRow(address).onSuccess {
        // Connected headphones start at once. No other event would come for them.
        if (testPermit == null) processScope.launch { discover(only = address) }
    }
    private suspend fun selectRow(address: PairAddress): Result<Unit> = withContext(Dispatchers.IO) {
        if (!migrate()) return@withContext Result.failure(IllegalStateException("MIGRATION_FAILED"))
        // Selecting the current row is confirmation, including during a pending acquisition.
        // Do this before invalidating presence, platform work, observation or any consent.
        synchronized(gate) {
            val data = store.snapshot().getOrElse { return@withContext Result.failure(it) }
            if (data.selectedPair == address) {
                if (address in data.excludedFromDiscovery) return@withContext store.select(address)
                if (!data.start.enabled) store.select(address).getOrElse { return@withContext Result.failure(it) }
                companion.explicitReselectionConfirmed()
                return@withContext Result.success(Unit)
            }
        }
        // Stop/lifecycle: a live owner is stopped as its own step, so its queued media teardown is
        // confirmed off-gate. The selection below then finds no ticket and never waits for main.
        val retiring = synchronized(gate) {
            ticket?.let { gate.disconnected(it.connectionId, it.expectedConsentGeneration) }
        }
        if (retiring != null && settled(retiring) is GateResult.Denied)
            return@withContext Result.failure(IllegalStateException("CLEANUP_FAILED"))
        synchronized(gate) {
            val data = store.snapshot().getOrElse { return@synchronized Result.failure(it) }
            if (data.selectedPair == address) { companion.explicitReselectionConfirmed(); return@synchronized Result.success(Unit) }
            invalidatePresence()
            if (ticket != null || gate.cleanupUnconfirmed)
                return@synchronized Result.failure<Unit>(IllegalStateException("CLEANUP_FAILED"))
            if (companion.stop() is CompanionResult.Denied)
                return@synchronized Result.failure<Unit>(IllegalStateException("CLEANUP_FAILED"))
            observation = null
            cancelPlatform(); calls.reset()
            store.select(address).onSuccess {
                // This pair may have been running on this very link before: choosing it is a new attempt.
                lifetimes.observe(address, false)
                controlFailureForegroundEpoch = null
                mutableRuntime.value = AndroidRuntimeState(productConformance = productConformance())
                companion.explicitSetupSelected()
            }
        }
    }
    fun setSetupVisible(visible: Boolean) {
        setupVisible = visible
        if (!visible) synchronized(gate) {
            if (pendingExplicitStart?.purpose == ConnectionPurpose.VERIFICATION_ONLY) invalidateExplicitStart()
        }
        if (!visible) ticket?.takeIf { it.purpose == ConnectionPurpose.VERIFICATION_ONLY }?.let { current ->
            processScope.launch { finishVerification(current, left = true) }
        }
    }
    private fun finishVerification(a: ConnectionAdmission, left: Boolean) {
        synchronized(gate) {
            if (ticket !== a || a.purpose != ConnectionPurpose.VERIFICATION_ONLY) return
            gate.disconnected(a.connectionId, a.expectedConsentGeneration)
            resumeAfterVerification(a.address, left)
        }
    }
    /** A manual check never consumed the product attempt on this link, and an interrupted
     * re-check leaves the previous verification usable. However it ended, the session returns by
     * itself: Home included, where Android alone decides whether the app may still start it.
     * [left]: the user went away before the first evidence, so the automatic check takes over. */
    private fun resumeAfterVerification(pair: PairAddress, left: Boolean = false) {
        if (testPermit != null || ticket != null) return
        val data = store.snapshot().getOrNull() ?: return
        if (data.selectedPair != pair || data.start.blocked) return
        if (data.pairs[pair]?.verification != null) automaticAdmission(StartIngress.VERIFICATION_ENDED)
        else if (left) tryDiscovery(PendingDiscovery(pair, pair, data.start.consentGeneration, system = true, opening = null))
    }
    /** An explicit action retires the running session first. If it then cannot start its own,
     * because the page was left or the old channel is still closing, the session returns. */
    private fun GateResult.orReturnTo(running: PairAddress?): GateResult = also {
        if (it is GateResult.Denied && running != null) synchronized(gate) {
            if (ticket == null) {
                // The link was given up for this action, not lost. One action, one new attempt.
                lifetimes.observe(running, false)
                resumeAfterVerification(running)
            }
        }
    }
    private fun runningProduct() = ticket?.takeIf { it.purpose == ConnectionPurpose.PRODUCT && !it.provisional }?.address

    internal suspend fun beginFunctionalTest(): GateResult = withContext(Dispatchers.IO) {
        val foreground = visibility as? AirPodsForegroundState
        val foregroundEpoch = foreground?.captureForeground()
        fun visibleActionCurrent() = if (foreground != null)
            foregroundEpoch != null && foreground.isCurrentForeground(foregroundEpoch) else visibility.value
        if (testPermit == null || !testPermit.allowed(visibility.value) || disposed || !visibleActionCurrent())
            return@withContext GateResult.Denied(GateReason.SETUP_REQUIRED)
        if (!migrate()) return@withContext GateResult.Denied(GateReason.PERSISTENCE_FAILED)
        val actionContext = currentCoroutineContext()
        val pending = synchronized(gate) {
            actionContext.ensureActive()
            if (disposed || !visibleActionCurrent() || !testPermit.allowed(visibility.value))
                return@withContext GateResult.Denied(GateReason.SETUP_REQUIRED)
            invalidatePresence()
            setupVisible = true
            // Consent belongs to this explicit action, never to the readiness callback.
            val consent = gate.explicitConsent(StartIngress.EXPLICIT_ENABLE)
            if (consent is GateResult.Denied) return@withContext consent
            val data = store.snapshot().getOrNull()
                ?: return@withContext GateResult.Denied(GateReason.PERSISTENCE_FAILED)
            val pair = data.selectedPair ?: return@withContext GateResult.Denied(GateReason.SETUP_REQUIRED)
            PendingFunctionalStart(pair, data.start.consentGeneration) {
                actionContext.isActive && visibleActionCurrent()
            }.also { pendingFunctionalStart = it }
        }
        fun stillCurrent(): Boolean {
            val data = store.snapshot().getOrNull() ?: return false
            return pendingFunctionalStart === pending && !disposed && setupVisible && visibleActionCurrent() &&
                testPermit.allowed(visibility.value) && data.selectedPair == pending.pair &&
                data.start.consentGeneration == pending.consent && data.start.enabled && !data.start.blocked
        }
        try {
            val accepted = synchronized(gate) {
                actionContext.ensureActive()
                if (!stillCurrent()) false
                else if (facts.permitted() && facts.bonded(pending.pair) && facts.connection(pending.pair) == ProfileConnection.UNRESOLVED) {
                    // Completion is only a wake-up. Duplicate/late callbacks cannot admit or consent.
                    functionalReadiness = facts.whenProfileReady { pending.ready.complete(true) }
                    functionalReadiness != null // refusal wins even if a faulty request called back inline
                } else { pending.ready.complete(true); true }
            }
            if (!accepted || withTimeoutOrNull(5_000) { pending.ready.await() } != true)
                return@withContext GateResult.Denied(GateReason.NOT_CONNECTED)
            synchronized(gate) {
                actionContext.ensureActive()
                if (!stillCurrent()) GateResult.Denied(GateReason.STALE_GENERATION)
                // Re-read all facts and run C4. A terminal unresolved callback must not request again.
                else admit(StartIngress.EXPLICIT_ENABLE, ConnectionPurpose.FUNCTIONAL_TEST, prepareProfile = false)
            }
        } finally {
            synchronized(gate) {
                if (pendingFunctionalStart === pending) {
                    pendingFunctionalStart = null
                    functionalReadiness?.close(); functionalReadiness = null
                }
            }
        }
    }
    internal fun functionalIngressCurrent(): Boolean = isFunctionalTest && current(ticket) &&
        synchronized(lock) { transportLease?.released == false && AirPodsServiceOwnerRegistry.resolve() === this }
    internal fun functionalUiAuthorized(): Boolean = functionalIngressCurrent() && runtime.value.setupVerified &&
        state.value.stage == AacpStage.SUBSCRIBED && state.value.identityReceived?.let {
            it.generation == state.value.generation && it.value.recognized
        } == true
    internal fun audioSetupReceipt(): AirPodsAudioSetupReceipt? {
        if (!functionalUiAuthorized()) return null
        val a = ticket ?: return null
        val build = airPodsQualificationBuild(context) ?: return null
        val observed = observedSetupReceipt
        if (observed != null && observed.observedGeneration == state.value.generation) return observed
        val observedAt = observedSetupAt ?: return null
        return AirPodsAudioSetupReceipt(a.address, build, state.value.generation,
            observedAt, SystemClock::elapsedRealtime).also { observedSetupReceipt = it }
    }
    /** Explicit manual platform-only grant. No socket, FGS, setupVerified or product verification. */
    internal suspend fun beginFunctionalAudio(receipt: AirPodsAudioSetupReceipt): GateResult = withContext(Dispatchers.IO) {
        if (testPermit == null || disposed || !visibility.value || !testPermit.allowed(true) || !migrate())
            return@withContext GateResult.Denied(GateReason.SETUP_REQUIRED)
        val pair = store.snapshot().getOrNull()?.selectedPair
            ?: return@withContext GateResult.Denied(GateReason.SETUP_REQUIRED)
        val build = airPodsQualificationBuild(context) ?: return@withContext GateResult.Denied(GateReason.SETUP_REQUIRED)
        if (!receipt.valid(pair, build) || !facts.permitted() || !facts.bonded(pair))
            return@withContext GateResult.Denied(GateReason.SETUP_REQUIRED)
        val result = gate.explicitConsent(StartIngress.EXPLICIT_RESUME)
        if (result is GateResult.Resumed) {
            audioReceipt = receipt
            observer.observe(QualificationEvent(QualificationStep.OWNER, QualificationPhase.OBSERVED,
                receipt.observedGeneration, sequence = result.generation, token = receipt.observedAt, flags = 2))
            facts.prepare()
            observeAudioProfile(pair)
        }
        result
    }
    /** Initial explicit action seals a separate finite grant. Restore only reconciles/registers;
     * it never clears suppression or acquires. A fresh C3/receiver event must pass C4 again. */
    internal suspend fun beginQualificationTest(explicit: Boolean): GateResult = withContext(Dispatchers.IO) {
        val q = qualificationAuthority ?: return@withContext GateResult.Denied(GateReason.SETUP_REQUIRED)
        if (testPermit?.allowed(visibility.value) != true || disposed || !migrate() || (explicit && !visibility.value))
            return@withContext GateResult.Denied(GateReason.SETUP_REQUIRED)
        synchronized(gate) {
            if (explicit) {
                val result = gate.explicitConsent(StartIngress.EXPLICIT_RESUME)
                if (result !is GateResult.Resumed) return@synchronized result
                val pair = store.snapshot().getOrNull()?.selectedPair ?: return@synchronized GateResult.Denied(GateReason.SETUP_REQUIRED)
                if (!q.sealExplicitConsent(pair, result.generation)) { gate.stop(SuppressReason.REVOKED); return@synchronized GateResult.Denied(GateReason.PERSISTENCE_FAILED) }
            }
            val d = store.snapshot().getOrNull() ?: return@synchronized GateResult.Denied(GateReason.PERSISTENCE_FAILED)
            val pair = d.selectedPair ?: return@synchronized GateResult.Denied(GateReason.SETUP_REQUIRED)
            val denied = gate.platformAuthorization(pair, d.start.consentGeneration)
            if (denied != null || !q.valid(pair, d.start.consentGeneration)) {
                gate.stop(store.snapshot().getOrNull()?.start?.suppressReason ?: SuppressReason.REVOKED)
                return@synchronized GateResult.Denied(denied ?: GateReason.SETUP_REQUIRED)
            }
            registerObservation()
            if (explicit) admit(StartIngress.EXPLICIT_RESUME, ConnectionPurpose.QUALIFICATION_TEST)
            else GateResult.Resumed(d.start.consentGeneration) // registration only, not an acquisition receipt
        }
    }
    internal suspend fun disposeFunctionalTest() {
        check(testPermit != null)
        testPermit.revoke()
        audioReceipt = null
        try { withContext(NonCancellable) { stopControls() } }
        finally {
            disposed = true
            runCatching { context.unregisterReceiver(receiver) }
            diagnostics.stopCollection()
            synchronized(platformLock) { audio.close() }
            processScope.cancel()
        }
    }
    /** [drawn]: the consent on the screen where the action was tapped. A later Stop has changed it. */
    suspend fun beginVerification(drawn: Long? = null): GateResult = withContext(Dispatchers.IO) {
        if (!migrate()) return@withContext GateResult.Denied(GateReason.PERSISTENCE_FAILED)
        if (!setupVisible || !visibility.value) return@withContext GateResult.Denied(GateReason.SETUP_REQUIRED)
        val running = runningProduct()
        explicitProfileAdmission(StartIngress.EXPLICIT_ENABLE, ConnectionPurpose.VERIFICATION_ONLY, drawn)
            .orReturnTo(running).also { updateConnectionReceiver() }
    }
    internal fun mayResumeDiscovery(data: AirPodsRuntimeData): Boolean =
        data.start.userStop != null && (data.pairs.values.any { it.verification != null } ||
            context.getSharedPreferences("airpods_access", Context.MODE_PRIVATE).getBoolean("noticeAccepted", false))

    suspend fun enableOrResume(drawn: Long? = null): GateResult = withContext(Dispatchers.IO) {
        if (!migrate()) return@withContext GateResult.Denied(GateReason.PERSISTENCE_FAILED)
        if (!visibility.value || !productConformance()) return@withContext GateResult.Denied(GateReason.SETUP_REQUIRED)
        val before = store.snapshot().getOrNull() ?: return@withContext GateResult.Denied(GateReason.PERSISTENCE_FAILED)
        if (drawn != null && before.start.consentGeneration != drawn) return@withContext GateResult.Denied(GateReason.STALE_GENERATION)
        // Stop can arrive during the first manual check, before there is evidence.
        // Resume discovery without treating that selection as verified.
        if (before.pairs[before.selectedPair]?.verification == null && mayResumeDiscovery(before)) {
            if (!facts.permitted()) return@withContext GateResult.Denied(GateReason.PERMISSION_DENIED)
            val resumed = synchronized(gate) {
                val current = store.snapshot().getOrNull()
                if (!visibility.value || current == null || current.start != before.start || current.selectedPair != before.selectedPair)
                    return@withContext GateResult.Denied(GateReason.STALE_GENERATION)
                invalidatePresence()
                gate.explicitConsent(StartIngress.EXPLICIT_RESUME)
            }
            if (resumed is GateResult.Resumed) discover()
            return@withContext resumed
        }
        if (before.selectedPair == null) return@withContext GateResult.Denied(GateReason.SETUP_REQUIRED)
        val running = runningProduct()
        explicitProfileAdmission(StartIngress.EXPLICIT_RESUME, ConnectionPurpose.PRODUCT, drawn)
            .orReturnTo(running).also { updateConnectionReceiver() }
    }
    /** One explicit action may await the Android profile once. Its callback grants nothing:
     * foreground, pair, consent, permissions and connection are checked again at admission.
     * No poll, automatic retry, extra consent or background acquisition is introduced. */
    private suspend fun explicitProfileAdmission(ingress: StartIngress, purpose: ConnectionPurpose, drawn: Long?): GateResult {
        val foreground = visibility as? AirPodsForegroundState
        val foregroundEpoch = foreground?.captureForeground()
        val actionContext = currentCoroutineContext()
        fun visibleActionCurrent() = actionContext.isActive &&
            (if (foreground != null) foregroundEpoch != null && foreground.isCurrentForeground(foregroundEpoch)
             else visibility.value)
        val initial = store.snapshot().getOrNull() ?: return GateResult.Denied(GateReason.PERSISTENCE_FAILED)
        if (drawn != null && initial.start.consentGeneration != drawn) return GateResult.Denied(GateReason.STALE_GENERATION)
        if (purpose == ConnectionPurpose.VERIFICATION_ONLY &&
            initial.start.userStop in setOf(SuppressReason.USER_STOP, SuppressReason.DISABLED))
            return GateResult.Denied(GateReason.SUPPRESSED)
        val pair = initial.selectedPair ?: return GateResult.Denied(GateReason.SETUP_REQUIRED)
        invalidatePresence()
        val consent = explicitConsentSettled(ingress) {
            visibleActionCurrent() && store.snapshot().getOrNull()?.let {
                it.selectedPair == pair && it.start.consentGeneration == initial.start.consentGeneration
            } == true &&
                (purpose != ConnectionPurpose.VERIFICATION_ONLY || setupVisible) &&
                (purpose != ConnectionPurpose.PRODUCT || productConformance())
        }
        if (consent !is GateResult.Resumed) return consent
        val pending = synchronized(gate) {
            val data = store.snapshot().getOrNull() ?: return GateResult.Denied(GateReason.PERSISTENCE_FAILED)
            if (!visibleActionCurrent() || data.selectedPair != pair || !data.start.enabled ||
                data.start.blocked || data.start.consentGeneration != consent.generation)
                return GateResult.Denied(GateReason.STALE_GENERATION)
            PendingExplicitStart(pair, consent.generation, presenceEpoch, purpose, ::visibleActionCurrent)
                .also { invalidateExplicitStart(); pendingExplicitStart = it }
        }
        try {
            val early = synchronized(gate) {
                when {
                    !explicitStartCurrent(pending) -> GateReason.STALE_GENERATION
                    !facts.permitted() -> GateReason.PERMISSION_DENIED
                    !facts.bonded(pair) -> GateReason.NOT_BONDED
                    facts.connection(pair) == ProfileConnection.UNRESOLVED -> {
                        explicitReadiness = facts.whenProfileReady { pending.ready.complete(true) }
                        if (explicitReadiness == null) GateReason.NOT_CONNECTED else null
                    }
                    else -> { pending.ready.complete(true); null }
                }
            }
            val result = if (early != null) GateResult.Denied(early)
            else if (withTimeoutOrNull(5_000) { pending.ready.await() } != true)
                GateResult.Denied(GateReason.NOT_CONNECTED)
            else synchronized(gate) {
                actionContext.ensureActive()
                if (!explicitStartCurrent(pending)) GateResult.Denied(GateReason.STALE_GENERATION)
                else {
                    if (purpose == ConnectionPurpose.PRODUCT) registerObservation()
                    startingExplicitStart = pending
                    try { admit(ingress, purpose, prepareProfile = false) }
                    finally { startingExplicitStart = null }
                }
            }
            synchronized(gate) {
                // A stale completion must not replace a later Stop or another action's diagnosis.
                if (pendingExplicitStart === pending) {
                    if (result is GateResult.Denied) fail("ADMISSION_${result.reason}")
                    else if (result is GateResult.Started && mutableRuntime.value.controlRecovery == ControlChannelRecovery.NONE &&
                        mutableRuntime.value.failure?.let { it.startsWith("ADMISSION_") || it.startsWith("COMPANION_") } == true)
                        mutableRuntime.value = mutableRuntime.value.copy(failure = null)
                }
            }
            return result
        } finally {
            synchronized(gate) { if (pendingExplicitStart === pending) invalidateExplicitStart() }
        }
    }
    suspend fun connect(): GateResult = withContext(Dispatchers.IO) {
        admit(StartIngress.TILE_USER_ACTION, ConnectionPurpose.PRODUCT)
    }
    /** A real MainActivity opening may recover a failed link once, including a provisional probe.
     * Does not grant initial consent, register presence or restore media state.
     * Activity-result returns use permissionsChanged(), and Boolean visibility stays passive. */
    suspend fun appOpened() {
        val foreground = visibility as? AirPodsForegroundState ?: return
        val epoch = foreground.captureForeground() ?: return
        withContext(Dispatchers.IO) {
            if (disposed || testPermit != null || !migrate() || !foreground.isCurrentForeground(epoch)) return@withContext
            refresh(StartIngress.APP_OPEN, allowAcquisition = false)
            val snapshot = store.snapshot().getOrNull() ?: return@withContext
            updateConnectionReceiver()
            if (!facts.permitted() || snapshot.start.blocked) return@withContext
            val selected = snapshot.selectedPair
            if (selected == null || snapshot.pairs[selected]?.verification == null || !snapshot.start.enabled ||
                facts.connection(selected) == ProfileConnection.DISCONNECTED) {
                discover(opening = epoch)
                return@withContext
            }
            val pending = synchronized(gate) {
                invalidateAppOpening()
                if (ticket != null || disposed || !foreground.isCurrentForeground(epoch)) return@withContext
                val data = store.snapshot().getOrNull() ?: return@withContext
                val pair = data.selectedPair ?: return@withContext
                PendingAppOpening(pair, data.start.consentGeneration, foreground, epoch).also { pendingAppOpening = it }
            }
            val actionContext = currentCoroutineContext()
            try {
                val accepted = synchronized(gate) {
                    if (!appOpeningCurrent(pending) || !productConformance() ||
                        // While the old channel closes, admission below repeats every check and says so.
                        (!gate.cleanupUnconfirmed && gate.platformAuthorization(pending.pair, pending.consent) != null) ||
                        store.snapshot().getOrNull()?.pairs?.get(pending.pair)?.verification == null ||
                        !facts.permitted() || !facts.bonded(pending.pair)) false
                    else if (facts.connection(pending.pair) == ProfileConnection.UNRESOLVED) {
                        // One profile completion belongs to this opening. Refusal/timeout consumes
                        // it; late callbacks cannot become a receiver or a new user action.
                        openingReadiness = facts.whenProfileReady { pending.ready.complete(true) }
                        openingReadiness != null
                    } else { pending.ready.complete(true); true }
                }
                if (accepted && withTimeoutOrNull(5_000) { pending.ready.await() } == true) synchronized(gate) {
                    actionContext.ensureActive()
                    if (ticket == null && appOpeningCurrent(pending)) {
                        startingAppOpening = pending
                        val result = try { admit(StartIngress.APP_OPEN, ConnectionPurpose.PRODUCT, prepareProfile = false) }
                            finally { startingAppOpening = null }
                        // The previous channel is still closing. Keep this opening, like a system
                        // event, but only while the user stays in the app.
                        if (result == GateResult.Denied(GateReason.CLEANUP_PENDING))
                            keepWaiting(PendingDiscovery(pending.pair, pending.pair, pending.consent,
                                system = false, opening = epoch))
                    }
                }
            } finally {
                synchronized(gate) { if (pendingAppOpening === pending) invalidateAppOpening() }
                if (!facts.permitted()) refresh(StartIngress.RESTORE, allowAcquisition = false)
                updateConnectionReceiver()
            }
        }
    }
    /** Stop, Disable and Forget belong to the user from the tap. The choice is saved before any
     * wait, compared with the pair on screen at most, never with the channel, and not cancelled
     * with the page. [inOrder] finishes it after the commands tapped before it.
     * Null: Forget no longer has that pair to act on, and nothing was done. If another pair has
     * taken over, Forget still drops the one on screen and leaves the other alone. */
    internal suspend fun stopByUser(reason: SuppressReason, drawn: PairAddress?,
        inOrder: suspend (suspend () -> Unit) -> Unit): GateResult? = userChoices.async {
        val target = if (reason == SuppressReason.UNPAIRED) forgettable(drawn) ?: return@async null else null
        if (target?.other != true) gate.recordUserStop(reason)
        var result: GateResult = GateResult.Denied(GateReason.PERSISTENCE_FAILED)
        inOrder { result = if (target != null) forget(target) else stopControls(reason) }
        result
    }.await()

    suspend fun stopControls(reason: SuppressReason = SuppressReason.USER_STOP): GateResult = withContext(Dispatchers.IO) {
        if (reason.userInitiated) gate.recordUserStop(reason)
        settled(synchronized(gate) {
        if (reason in setOf(SuppressReason.REVOKED, SuppressReason.UNPAIRED)) { observedSetupReceipt?.revoke(); audioReceipt?.revoke() }
        invalidatePresence(); cancelPlatform(); gate.stop(reason)
    }).also { updateConnectionReceiver() } }

    /** What Forget acts on, as it was at the tap: the channel can close before its turn comes. */
    private class ForgetTarget(val pair: PairAddress?, val probe: PairAddress?, val other: Boolean = false)
    private fun forgettable(drawn: PairAddress?): ForgetTarget? {
        val data = store.snapshot().getOrNull() ?: return null
        val probe = ticket?.takeIf { it.provisional }?.address ?: lastProbe
        return when {
            drawn != null -> ForgetTarget(drawn, null, other = data.selectedPair != null && data.selectedPair != drawn)
                .takeIf { data.selectedPair == drawn || drawn in data.pairs }
            data.selectedPair == null -> ForgetTarget(null, probe)
            // The first automatic check on screen may just have succeeded.
            data.selectedPair == probe -> ForgetTarget(probe, null)
            else -> null
        }
    }
    suspend fun forget(): GateResult = withContext(Dispatchers.IO) {
        forget(forgettable(store.snapshot().getOrNull()?.selectedPair)
            ?: return@withContext GateResult.Denied(GateReason.PERSISTENCE_FAILED))
    }
    private suspend fun forget(target: ForgetTarget): GateResult {
        if (!target.other) gate.recordUserStop(SuppressReason.UNPAIRED)
        return settled(synchronized(gate) { unpairSelected(target) }).also { updateConnectionReceiver() }
    }
    /** Losing the Android bond ends this selection, not the user's opt-in. Keep prior
     * verification for recognition after re-pairing, even before SDP is available.
     * Only Forget may exclude an address or authorize removal of an association. */
    private fun androidBondRemoved(selected: PairAddress) {
        if (!facts.permitted() || facts.bond(selected) != BondFact.NONE ||
            store.snapshot().getOrNull()?.selectedPair != selected) return
        observedSetupReceipt?.revoke()
        audioReceipt?.revoke()
        lifetimes.observe(selected, false)
        invalidatePresence()
        cancelPlatform()
        // A second pair still being checked loses its ticket with this consent. Its link was not
        // the one Android removed, so the search that follows may take it again.
        ticket?.address?.takeIf { it != selected }?.let { lifetimes.observe(it, false) }
        val cleared = store.transaction { data ->
            check(data.selectedPair == selected)
            data.copy(selectedPair = null, start = data.start.copy(enabled = false,
                consentGeneration = Math.addExact(data.start.consentGeneration, 1))) to Unit
        }
        ticket?.let { gate.disconnected(it.connectionId, it.expectedConsentGeneration) }
        if (companion.stop() is CompanionResult.Denied) fail("COMPANION_CLEANUP_FAILED")
        else observation = null
        if (cleared.isFailure) fail("PERSISTENCE_FAILED")
    }

    private fun unpairSelected(target: ForgetTarget): GateResult {
        val data = store.snapshot().getOrNull() ?: return GateResult.Denied(GateReason.PERSISTENCE_FAILED)
        val address = target.pair ?: run {
            val probe = target.probe
            if (probe != null && store.transaction {
                    it.copy(excludedFromDiscovery = it.excludedFromDiscovery + probe) to Unit
                }.isFailure) {
                gate.stop(SuppressReason.USER_STOP)
                return GateResult.Denied(GateReason.PERSISTENCE_FAILED)
            }
            lastProbe = null
            return gate.stop(SuppressReason.UNPAIRED)
        }
        val other = data.selectedPair != null && data.selectedPair != address
        if (!other) { invalidatePresence(); cancelPlatform() }
        val association = companion.captureCleanup(address)
        if (store.forgetWithCleanup(address, association).isFailure) {
            if (other) return GateResult.Denied(GateReason.PERSISTENCE_FAILED)
            // Stop locally even if disk is unavailable, retaining the original destination.
            gate.stop(SuppressReason.USER_STOP)
            return GateResult.Denied(GateReason.PERSISTENCE_FAILED)
        }
        val stopped = if (other) GateResult.Stopped(data.start.consentGeneration) else gate.stop(SuppressReason.UNPAIRED)
        // Gate excludes a new admission of this pair until deletion is durable. Repository IO
        // takes neither gate nor main, and its writer mutex fences a delayed cache flush.
        val valuesRemoved = runBlocking(Dispatchers.IO) { repository.forgetPairValues(address) }.isSuccess
        dev.lelonio.square.airpods.runtime.media.LoweredVolumeMemory.of(context).remember(address, null)
        val cleanup = performCleanup(association)
        if (cleanup !is CompanionCleanupResult.Removed && cleanup !is CompanionCleanupResult.AlreadyAbsent) {
            fail("COMPANION_CLEANUP_FAILED")
            return GateResult.Denied(GateReason.CLEANUP_FAILED)
        }
        if (!other) observation = null
        if (!valuesRemoved) {
            fail("PAIR_VALUES_REMOVE_FAILED")
            return GateResult.Denied(GateReason.PERSISTENCE_FAILED)
        }
        return stopped
    }

    /** Explicit UI action, independent from forget(). Never stop/admit the current selection. */
    suspend fun retryPendingCleanup(): CompanionCleanupResult = withContext(Dispatchers.IO) {
        synchronized(gate) {
            val targets = store.snapshot().getOrNull()?.pendingCleanup
                ?: return@synchronized CompanionCleanupResult.PersistenceFailed
            if (targets.isEmpty()) return@synchronized CompanionCleanupResult.NoPending
            CompanionCleanupResult.Batch(targets.associate { it.key to performCleanup(it) })
        }
    }
    private fun performCleanup(target: PendingCompanionCleanup): CompanionCleanupResult {
        return synchronized(store) {
            val data = store.snapshot().getOrNull() ?: return CompanionCleanupResult.PersistenceFailed
            if (target !in data.pendingCleanup || data.selectedPair == target.address) return CompanionCleanupResult.IdentityUnresolved
            val result = companion.cleanupPending(target) {
                store.snapshot().getOrNull()?.let { target in it.pendingCleanup && it.selectedPair != target.address } == true
            }
            if (result is CompanionCleanupResult.Removed || result is CompanionCleanupResult.AlreadyAbsent) {
                if (store.completeCleanup(target).isFailure) return CompanionCleanupResult.PersistenceFailed
            }
            result
        }
    }
    suspend fun configure(update: (PairSettings) -> PairSettings): Result<Unit> = withContext(Dispatchers.IO) {
        val address = store.snapshot().getOrThrow().selectedPair ?: return@withContext Result.failure(IllegalStateException("NO_PAIR"))
        invalidatePresence(preserveLink = true)
        cancelPlatform()
        store.configure(address, update).onSuccess {
            val pair = store.snapshot().getOrThrow().pairs.getValue(address)
            media?.let { currentMedia ->
                withContext(Dispatchers.Main.immediate) {
                    if (media === currentMedia) currentMedia.updateSettings(pair.host)
                }
            }
            resetHeadInput()
            armTracking()
        }
    }
    fun setProperty(property: CommandProperty, value: PropertyValue): Boolean {
        if (property == CommandProperty.STEM_CONFIG || !writable()) return false
        if (property != CommandProperty.CONVERSATION) return repository.setProperty(property, value)
        val requested = (value as? PropertyValue.Number)?.value ?: return false
        val admitted = ticket ?: return false
        val generation = state.value.generation
        val requestedAt = SystemClock.elapsedRealtime()
        if (ticket !== admitted || state.value.generation != generation || !writable() ||
            !repository.setProperty(property, value)) return false
        processScope.launch(Dispatchers.Main.immediate) {
            val current = state.value
            if (sessionCurrent(admitted) && current.generation == generation &&
                current.desired[property]?.requested == value)
                media?.onConversationSettingRequested(requested == 1, requestedAt)
        }
        return true
    }
    fun rename(name: String): Boolean = writable() && repository.rename(name)
    /** Reissues the verified bootstrap subscription; receipt of information is not guaranteed. */
    fun requestInformation(): Boolean {
        if (!writable() || state.value.stage != AacpStage.SUBSCRIBED) return false
        repository.requestInformation()
        return true
    }
    fun setEq(value: PropertyValue.Eq): Boolean = writable() && repository.setEq(value)
    /** Paired hearing-aid write (0x2C+0x33) owned by the repository; never a lone toggle. */
    fun setHearingAid(enabled: Boolean): Boolean = writable() && repository.setHearingAid(enabled)
    fun setVolume(value: Int): Boolean {
        // Capture the original action before mainCall; a fresh writable ticket cannot replace it.
        // Boolean StateFlow collection can conflate hide/show, so only a source-side fence is valid.
        val admitted = ticket ?: return false
        val generation = state.value.generation
        val epoch = platformEpoch.get()
        val port = media ?: return false
        val foreground = visibility as? AirPodsForegroundState ?: return false
        val foregroundEpoch = foreground.captureForeground() ?: return false
        val stillCurrent = {
            foreground.isCurrentForeground(foregroundEpoch) && platformEpoch.get() == epoch &&
                ticket === admitted && state.value.generation == generation && media === port &&
                current(admitted) && writable()
        }
        if (!stillCurrent()) return false
        return mainCall { stillCurrent() && port.setUserVolume(value, stillCurrent) }
    }
    private data class TrackingAvailability(val pair: PairSettings?, val reason: TrackingBlockReason?)

    /** Observes authorization only; repository capability, live session and format checks remain final. */
    fun trackingUnavailableReason(enabled: Boolean): TrackingBlockReason? = synchronized(gate) {
        trackingAvailability(enabled).reason
    }

    private fun trackingAvailability(enabled: Boolean): TrackingAvailability {
        val p = ticket?.address?.let { store.snapshot().getOrNull()?.pairs?.get(it) }
        val reason = when {
            p == null || !writable() -> TrackingBlockReason.NO_ADMITTED_SESSION
            !enabled -> null // Stop remains authorized when preferences have been revoked.
            !p.host.headGestures -> TrackingBlockReason.HEAD_GESTURES_DISABLED
            !p.host.automationsEnabled -> TrackingBlockReason.AUTOMATIONS_DISABLED
            !visibility.value && !p.host.fluidifyBackgroundEnabled -> TrackingBlockReason.BACKGROUND_DISABLED
            else -> null
        }
        return TrackingAvailability(p, reason)
    }

    fun setTracking(enabled: Boolean): Boolean = synchronized(gate) {
        val availability = trackingAvailability(enabled)
        if (availability.reason != null) return@synchronized false
        val p = availability.pair ?: return@synchronized false
        synchronized(trackingDecision) {
            watchedTracking = enabled && visibility.value
            repository.setHeadTracking(if (p.headPacketAlternate) HeadPacketFormat.ALTERNATE else HeadPacketFormat.STANDARD, enabled)
        }
    }
    /** Explicit local intent; one shared STEM command, no replay on reconnect.
     * Null leaves that side unchanged, read under the same admission lock as persistence. */
    suspend fun setLongPress(left: LongPressAction? = null, right: LongPressAction? = null): Boolean {
        val admitted = ticket
        val generation = state.value.generation
        return withContext(Dispatchers.IO) { synchronized(gate) {
            if (admitted == null || ticket !== admitted || state.value.generation != generation ||
                !writable() || (left == null && right == null)) return@synchronized false
            val before = state.value
            // 0x39 replaces the whole mask, including the other stem presses. The base is
            // this session's reading, else an in-flight intent of this generation, else 0
            // like upstream — but a merely cached reading from an earlier session cannot
            // authorize overwriting bits another host may have changed since.
            val inflight = before.desired[CommandProperty.STEM_CONFIG]
                ?.takeIf { it.generation == generation && it.sequence > 0 }
            val mask = (before.propertyObserved(CommandProperty.STEM_CONFIG)?.value as? PropertyValue.Number)?.value
                ?: (inflight?.requested as? PropertyValue.Number)?.value
                ?: if (before.cachedValues.observed.containsKey(CommandProperty.STEM_CONFIG)) return@synchronized false else 0
            val address = admitted.address
            val previous = store.snapshot().getOrNull()?.pairs?.get(address) ?: return@synchronized false
            val newLeft = left ?: previous.leftLongPress
            val newRight = right ?: previous.rightLongPress
            val custom = newLeft != LongPressAction.CYCLE_NOISE_CONTROL_MODES ||
                newRight != LongPressAction.CYCLE_NOISE_CONTROL_MODES
            val wanted = PropertyValue.Number((mask and 7) or (if (custom) 8 else 0))
            if (!before.canAttemptWrite(CommandProperty.STEM_CONFIG, wanted)) return@synchronized false
            if (store.configure(address) { it.copy(leftLongPress = newLeft, rightLongPress = newRight) }.isFailure)
                return@synchronized false
            if (ticket !== admitted || state.value.generation != generation || !writable() ||
                !repository.setProperty(CommandProperty.STEM_CONFIG, wanted)) {
                // Only immediate rejection rolls back. Async failure keeps explicitly labelled intent.
                store.configure(address) { it.copy(leftLongPress = previous.leftLongPress, rightLongPress = previous.rightLongPress) }
                return@synchronized false
            }
            true
        } }
    }
    private fun handleLongPress(sample: StemSample) {
        if (!writable() || sample.press != 8 || sample.bud !in 1..2) return
        val mask = (state.value.propertyEffective(CommandProperty.STEM_CONFIG)?.value as? PropertyValue.Number)?.value ?: return
        if ((mask and 8) == 0) return // hardware default already handled it
        val a = ticket ?: return
        val pair = store.snapshot().getOrNull()?.pairs?.get(a.address) ?: return
        val action = if (sample.bud == 1) pair.leftLongPress else pair.rightLongPress
        if (action == LongPressAction.DIGITAL_ASSISTANT) {
            val d = store.snapshot().getOrNull() ?: return
            val request = PlatformAction(a.address, state.value.generation, d.start.consentGeneration, SystemClock.elapsedRealtime())
            val epoch = platformEpoch.get()
            val operation = OrdinaryAssistantOperation(assistantLaunch, SystemClock::elapsedRealtime) {
                AssistantAuthorization(facts.bonded(a.address), facts.permitted(), writable(), noCallOrMix(), visibility.value,
                    pair.host.automationsEnabled && pair.host.fluidifyBackgroundEnabled,
                    hasOwnCompanionAssociation(context, a.address), true)
            }
            processScope.launch(Dispatchers.Main) {
                val guard = { platformEpoch.get() == epoch && current(a) && platformCurrent(request) }
                synchronized(platformLock) {
                    val result = operation.request(request, guard)
                    if (guard()) fail("ASSISTANT_${platformCode(result)}")
                }
            }
        } else {
            val cycle = (state.value.propertyObserved(CommandProperty.LISTENING_MODE_CONFIGS)?.value as? PropertyValue.Number)?.value ?: return
            val observedOffDisabled = (state.value.propertyObserved(CommandProperty.ALLOW_OFF_OPTION)?.value as? PropertyValue.Number)?.value == 2
            // One shared cycle order with the tile (ListeningModeCycle): OFF, TRANSPARENCY, ADAPTIVE, ANC.
            val modes = listOf(ListeningMode.OFF, ListeningMode.TRANSPARENCY, ListeningMode.ADAPTIVE, ListeningMode.ANC).filter {
                (cycle and (1 shl (it.wire - 1))) != 0 && !(it == ListeningMode.OFF && observedOffDisabled)
            }
            val current = state.value.mode?.takeIf { it.generation == state.value.generation }?.value ?: return
            val next = modes.getOrNull(modes.indexOf(current) + 1) ?: modes.firstOrNull() ?: return
            if (next == current) return
            repository.setProperty(CommandProperty.MODE, PropertyValue.Number(next.wire))
        }
    }
    fun requestAudioConnection(): Intent = facts.audioSettingsIntent() // UI launches explicitly
    fun sanitizedDiagnostics(): String = "stage=${state.value.stage};active=${runtime.value.active};verification=${runtime.value.setupVerified};media=${runtime.value.mediaAvailable};failure=${runtime.value.failure ?: "NONE"}"
    /** Stable admission facts only: explicit stop/suppression, consent generation and the
     * selected pair, plus bond and permission (stable facts whose loss must fence at
     * once). Only the instantaneous A2DP proxy state and the product conformance
     * re-read are admission-time checks in admit()/current(); they
     * writes on the connected socket alone. */
    private fun AirPodsRuntimeData.authorizes(a: ConnectionAdmission) =
        !start.blocked && start.consentGeneration == a.expectedConsentGeneration &&
            ((start.enabled && selectedPair == a.address) || (a.provisional && selectedPair == a.previousSelection &&
                pairs[a.address]?.verification == null))

    private fun sessionCurrent(a: ConnectionAdmission?): Boolean {
        if (disposed || a == null || ticket !== a || stopRequested) return false
        val s = store.snapshot().getOrNull() ?: return false
        return s.authorizes(a) &&
            // Bond and permission are stable facts: losing either must still fence the
            // session at once. Only the instantaneous A2DP proxy state and the product
            // conformance re-read are excluded (admission-time checks, see FIX-01).
            facts.permitted() && facts.bonded(a.address) &&
            (when (a.purpose) {
                ConnectionPurpose.VERIFICATION_ONLY -> setupVisible && visibility.value
                ConnectionPurpose.FUNCTIONAL_TEST -> testPermit?.allowed(visibility.value) == true
                ConnectionPurpose.QUALIFICATION_TEST -> testPermit?.allowed(visibility.value) == true &&
                    qualificationAuthority?.valid(a.address, a.expectedConsentGeneration) == true
                ConnectionPurpose.PRODUCT -> true
            })
    }
    private fun writable(): Boolean = sessionCurrent(ticket) && when (ticket?.purpose) {
        ConnectionPurpose.PRODUCT -> runtime.value.setupVerified ||
            ticket?.let { store.snapshot().getOrNull()?.pairs?.get(it.address)?.verification?.conformanceBuild } == buildFingerprint
        ConnectionPurpose.FUNCTIONAL_TEST, ConnectionPurpose.QUALIFICATION_TEST -> runtime.value.setupVerified && testPermit?.allowed(visibility.value) == true
        else -> false
    }
    private fun current(a: ConnectionAdmission?): Boolean {
        if (disposed || a == null || ticket !== a) return false
        val s = store.snapshot().getOrNull() ?: return false
        return s.authorizes(a) && facts.permitted() && facts.bonded(a.address) && facts.connected(a.address) &&
            (when (a.purpose) {
                ConnectionPurpose.VERIFICATION_ONLY -> setupVisible && visibility.value
                ConnectionPurpose.FUNCTIONAL_TEST -> testPermit?.allowed(visibility.value) == true
                ConnectionPurpose.QUALIFICATION_TEST -> testPermit?.allowed(visibility.value) == true &&
                    qualificationAuthority?.valid(a.address, a.expectedConsentGeneration) == true
                ConnectionPurpose.PRODUCT -> productConformance()
            })
    }
    private fun admit(ingress: StartIngress, purpose: ConnectionPurpose, prepareProfile: Boolean = true,
        discovery: PendingDiscovery? = null): GateResult { synchronized(gate) {
        if (!migrationReady) return GateResult.Denied(GateReason.PERSISTENCE_FAILED)
        if (stopRequested) return GateResult.Denied(GateReason.SUPPRESSED)
        val data = store.snapshot().getOrElse { return GateResult.Denied(GateReason.PERSISTENCE_FAILED) }
        val address = discovery?.pair ?: data.selectedPair ?: return GateResult.Denied(GateReason.SETUP_REQUIRED)
        if (address in data.excludedFromDiscovery) return GateResult.Denied(GateReason.SETUP_REQUIRED)
        if (prepareProfile) facts.prepare()
        val connected = facts.connected(address)
        val id = lifetimes.observe(address, connected) ?: "disconnected"
        // Only a live manifest event may use Android's temporary foreground-service
        // allowance. The OS can still refuse; startOwner then releases the lease.
        val backgroundAllowed = discovery?.system == true || backgroundStartAllowed(ingress, data, address)
        val foregroundAtStart = (visibility as? AirPodsForegroundState)?.captureForeground()
        val result = gate.attempt(ingress, ConnectionAdmission(address, id, facts.bonded(address), facts.permitted(), connected,
            visibility.value || backgroundAllowed, buildFingerprint, data.start.consentGeneration, purpose,
            setupVisible && visibility.value, if (testPermit != null) false else productConformance(),
            connectionOrdinal = lifetimes.ordinal(address), provisional = ingress == StartIngress.DISCOVERY,
            previousSelection = if (ingress == StartIngress.DISCOVERY) data.selectedPair else null),
            recoveryOpening = (startingAppOpening?.epoch ?: discovery?.opening)?.takeIf { it != controlFailureForegroundEpoch },
            acquisitionCurrent = { discovery?.current() != false && startingAppOpening?.let(::appOpeningCurrent) != false &&
                startingExplicitStart?.let(::explicitStartCurrent) != false })
        val resumed = resumedService
        resumedService = null
        if (result == GateResult.Denied(GateReason.START_FAILED)) recordControlFailure("CONTROL_START_FAILED", foregroundAtStart)
        else if (result is GateResult.Started) {
            if (purpose == ConnectionPurpose.PRODUCT) lifetimes.setAdmitted(address, true)
            if (testPermit == null) android.util.Log.i("AirPods", "Control started reason=$ingress")
            if (mutableRuntime.value.controlRecovery == ControlChannelRecovery.WAITING)
                mutableRuntime.value = mutableRuntime.value.copy(controlRecovery = ControlChannelRecovery.RECONNECTING)
            resumed?.attachAgain(this)
        }
        return result
    } }
    private fun backgroundStartAllowed(ingress: StartIngress, data: AirPodsRuntimeData, address: PairAddress): Boolean {
        // The app was on screen a moment ago, with its own service running. Ask Android.
        if (ingress == StartIngress.VERIFICATION_ENDED || ingress == StartIngress.CONTROL_RETRY) return true
        if (ingress !in setOf(StartIngress.COMPANION, StartIngress.RECEIVER) ||
            data.pairs[address]?.host?.fluidifyBackgroundEnabled != true || Build.VERSION.SDK_INT < 31 ||
            context.checkSelfPermission(android.Manifest.permission.REQUEST_COMPANION_START_FOREGROUND_SERVICES_FROM_BACKGROUND) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false
        val registered = observation ?: return false
        // A Bluetooth receiver can arrive after Companion's appearance callback. The exemption
        // belongs to this current own association, rather than to the name of the last callback.
        return companion.validateCallback(registered.callbackGeneration, address, registered.association.id) is CompanionResult.Trigger
    }
    private fun automaticStartCurrent(pending: PendingAutomaticStart): Boolean {
        val data = store.snapshot().getOrNull() ?: return false
        return !disposed && pendingAutomaticStart == pending && pending.epoch == presenceEpoch &&
            data.selectedPair == pending.pair && data.start.enabled && !data.start.blocked &&
            data.start.consentGeneration == pending.consent
    }
    /** One real Bluetooth/Companion event may await a profile proxy or an old owner's cleanup.
     * Neither condition consumes a connection attempt. There is no timer or retry of a start. */
    private fun automaticAdmission(ingress: StartIngress, prepareProfile: Boolean = true,
        recovered: Boolean = false): GateResult? {
        val data = store.snapshot().getOrNull() ?: return GateResult.Denied(GateReason.PERSISTENCE_FAILED)
        val pair = data.selectedPair ?: return GateResult.Denied(GateReason.SETUP_REQUIRED)
        if (ingress in setOf(StartIngress.RECEIVER, StartIngress.VERIFICATION_ENDED) && observation == null && data.start.enabled &&
            !data.start.blocked && data.pairs[pair]?.host?.fluidifyBackgroundEnabled == true &&
            productConformance() && data.pairs[pair]?.verification != null &&
            facts.permitted() && facts.bonded(pair) && gate.platformAuthorization(pair, data.start.consentGeneration) == null) {
            registerObservation() // restore the opted-in own association after process recreation
        }
        if (prepareProfile) facts.prepare()
        val connection = facts.connection(pair)
        if (connection == ProfileConnection.DISCONNECTED) {
            lifetimes.observe(pair, false)
            invalidateAutomaticStart()
            return GateResult.Denied(GateReason.NOT_CONNECTED)
        }
        val pending = PendingAutomaticStart(pair, data.start.consentGeneration, presenceEpoch, ingress, recovered)
        if (connection == ProfileConnection.UNRESOLVED) {
            if (!visibility.value && !backgroundStartAllowed(ingress, data, pair)) return GateResult.Denied(GateReason.FGS_DENIED)
            if (pendingAutomaticStart == pending && automaticReadiness != null) return null
            invalidateAutomaticStart(); pendingAutomaticStart = pending
            val registration = facts.whenProfileReady { processScope.launch { synchronized(gate) {
                if (!automaticStartCurrent(pending)) return@synchronized
                invalidateAutomaticStart()
                // A terminal unresolved callback consumes this event; a later real event may try.
                if (facts.connection(pair) != ProfileConnection.UNRESOLVED) automaticAdmission(ingress, prepareProfile = false, recovered = recovered)
            } } }
            if (pendingAutomaticStart == pending) {
                automaticReadiness = registration
                if (registration == null) pendingAutomaticStart = null
            } else registration?.close()
            return null
        }
        val result = admit(ingress, if (qualificationAuthority != null) ConnectionPurpose.QUALIFICATION_TEST else ConnectionPurpose.PRODUCT, prepareProfile = false)
        invalidateAutomaticStart()
        if (result == GateResult.Denied(GateReason.CLEANUP_PENDING)) pendingAutomaticStart = pending
        return result
    }
    private fun cleanupSettled(): GateResult = synchronized(gate) {
        val waiting = pendingDiscovery
        val waitingStart = pendingAutomaticStart
        val result = gate.settleCleanup()
        // The last confirmation came back as a failure and cleared both. Neither was used.
        if (result == GateResult.Denied(GateReason.CLEANUP_FAILED)) {
            if (waiting != null) resumeLink(waiting)
            else if (waitingStart != null && !waitingStart.recovered) {
                restoreProductAccess()
                if (store.snapshot().getOrNull()?.let { it.selectedPair == waitingStart.pair && it.start.enabled && !it.start.blocked } == true)
                    automaticAdmission(waitingStart.ingress, recovered = true)
            }
            return@synchronized result
        }
        if (result !is GateResult.Denied) {
            val discovery = pendingDiscovery
            pendingDiscovery = null
            if (discovery != null) tryDiscovery(discovery)
        }
        val pending = pendingAutomaticStart
        if (result !is GateResult.Denied && pending != null && automaticStartCurrent(pending)) {
            invalidateAutomaticStart()
            automaticAdmission(pending.ingress, recovered = pending.recovered)
        }
        result
    }.also { updateConnectionReceiver() }
    internal suspend fun refresh(ingress: StartIngress, allowAcquisition: Boolean = true) {
        if (disposed || !migrate()) return
        var bondLost = false
        synchronized(gate) {
        if (disposed) return@synchronized
        val data = store.snapshot().getOrNull() ?: return@synchronized
        val selected = data.selectedPair
        if (!facts.permitted()) {
            observedSetupReceipt?.revoke(); audioReceipt?.revoke()
            if (ticket == null && (data.start.blocked || data.start.consentGeneration == 0L)) return@synchronized
            // No audio lifetime can be inferred across the permission dialog.
            (ticket?.address ?: selected ?: lastProbe)?.let { lifetimes.observe(it, false) }
            invalidatePresence(); gate.stop(SuppressReason.REVOKED); return@synchronized
        }
        restoreProductAccess()
        if (ticket == null && selected == null && lastProbe == null) return@synchronized
        if (ticket == null && data.start.consentGeneration == 0L && data.pairs[selected]?.verification == null)
            return@synchronized
        observeAudioProfile(selected)
        // An unsuccessful first probe has no selectedPair, but its audio link still
        // has an ordinal. Retire that ordinal on a real disconnect as well.
        lastProbe?.let { probe ->
            if (facts.connection(probe) == ProfileConnection.DISCONNECTED) {
                lifetimes.observe(probe, false)
                lastProbe = null
            }
        }
        // The headphones left during a wait: nothing to try again, no notification to keep.
        if (ticket == null) controlRetries?.takeIf { facts.connection(it.pair) == ProfileConnection.DISCONNECTED }?.let {
            cancelControlRetry()
            finishWaitingService()
        }
        // Observe a real disconnection even when there was no admitted control owner.
        if (selected != null && facts.connection(selected) == ProfileConnection.DISCONNECTED) {
            lifetimes.observe(selected, false); invalidateAutomaticStart()
        }
        if (selected != null && facts.bond(selected) == BondFact.NONE) {
            androidBondRemoved(selected)
            bondLost = true
            return@synchronized
        }
        val a = ticket
        // A receiver/companion-observed profile disconnect is a real link loss and ends
        // the session; an app-open refresh never tears down on profile state alone —
        // the AACP socket outlives A2DP reroutes (its own EOF ends the session then).
        if (a != null && (!sessionCurrent(a) ||
            ((ingress == StartIngress.RECEIVER || ingress == StartIngress.COMPANION) &&
                facts.connection(a.address) == ProfileConnection.DISCONNECTED))) {
                val pending = reconnectFor(a)
                lifetimes.observe(a.address, false)
                retainObservationForDisconnect = a.purpose in setOf(ConnectionPurpose.PRODUCT, ConnectionPurpose.QUALIFICATION_TEST)
                try { gate.disconnected(a.connectionId, a.expectedConsentGeneration) } finally { retainObservationForDisconnect = false }
                // A late disconnect may be a snapshot of the old link. Re-read all facts
                // after the old service ends, even if the current snapshot was empty.
                if (pending != null) resumeLink(pending)
                // A broadcast can find an expired check before the page's own cleanup does.
                else if (a.purpose == ConnectionPurpose.VERIFICATION_ONLY) resumeAfterVerification(a.address, left = true)
            return@synchronized
        }
        if (allowAcquisition && a == null && (testPermit == null || qualificationAuthority != null) &&
            store.snapshot().getOrNull()?.start?.let { it.enabled && !it.blocked } == true) {
            val result = if (ingress in setOf(StartIngress.RECEIVER, StartIngress.COMPANION)) automaticAdmission(ingress)
                else admit(ingress, if (qualificationAuthority != null) ConnectionPurpose.QUALIFICATION_TEST else ConnectionPurpose.PRODUCT)
            if (result is GateResult.Denied && result.reason in setOf(GateReason.SUPPRESSED, GateReason.HISTORY_FAILED, GateReason.PERSISTENCE_FAILED, GateReason.DISABLED)) {
                if (companion.stop() !is CompanionResult.Denied) observation = null
            }
        }
        Unit
    }
        // Stop/lifecycle: a disconnect/revocation above only queued the media teardown on main.
        // The worker concludes it here, outside the gate; never from the main thread itself.
        if (gate.cleanupUnconfirmed && Looper.myLooper() != Looper.getMainLooper()) settleMediaRetirement()
        // Android removed the selected pair. Another one may already be connected, and no further
        // event will announce it.
        if (bondLost) discover(fromSystem = true)
    }
    private fun registerObservation() { synchronized(gate) {
        val d = store.snapshot().getOrNull() ?: return
        val a = d.selectedPair ?: return
        if (qualificationAuthority != null && (testPermit?.allowed(visibility.value) != true || gate.platformAuthorization(a, d.start.consentGeneration) != null ||
                !qualificationAuthority.valid(a, d.start.consentGeneration))) return
        observer.observe(QualificationEvent(QualificationStep.PRESENCE, QualificationPhase.REQUESTED, token = d.start.consentGeneration))
        val result = companion.register(CompanionAdmission(a, d.start.consentGeneration, d.start.enabled && !d.start.blocked))
        observation = (result as? CompanionResult.Registered)?.registration
        observer.observe(QualificationEvent(QualificationStep.PRESENCE,
            if (observation != null) QualificationPhase.COMPLETED else QualificationPhase.REJECTED, token = d.start.consentGeneration))
        if (observation != null && qualificationAuthority?.sealObservation(observation) == false) {
            gate.stop(SuppressReason.REVOKED); fail("QUALIFICATION_OBSERVATION_PERSIST_FAILED"); return
        }
        if (result is CompanionResult.Denied) fail("COMPANION_${result.reason}")
    } }
    internal fun presence(address: String?, associationId: Int?) { processScope.launch {
        observer.observe(QualificationEvent(QualificationStep.PRESENCE, QualificationPhase.UNCONFIRMED, flags = 20))
        if (!migrate()) return@launch
        synchronized(gate) {
            if (disposed) return@synchronized
            restoreProductAccess()
            if (observation == null) {
                val selected = store.snapshot().getOrNull()?.selectedPair ?: return@synchronized
                val own = runCatching { presenceRegistry.ownAssociations() }.getOrDefault(emptyList())
                    .singleOrNull { it.packageName == context.packageName && it.address == selected && (associationId == null || associationId == it.id) } ?: return@synchronized
                if (address != null && !own.address.value.equals(address, true)) return@synchronized
                registerObservation()
            }
            val r = observation ?: return@synchronized
            val pair = address?.let { runCatching { PairAddress(it) }.getOrNull() } ?: r.association.address
            val data = store.snapshot().getOrNull() ?: return@synchronized
            if (data.selectedPair != pair || !data.start.enabled || data.start.blocked) return@synchronized
            // Validate the original C3 callback even while the profile is unresolved.
            if (companion.validateCallback(r.callbackGeneration, pair, associationId ?: r.association.id) !is CompanionResult.Trigger) return@synchronized
            observer.observe(QualificationEvent(QualificationStep.PRESENCE, QualificationPhase.OBSERVED,
                state.value.generation, token = data.start.consentGeneration, flags = 21))
            val p = PendingPresence(r, pair, associationId ?: r.association.id, data.start.consentGeneration, presenceEpoch)
            if (facts.connection(pair) == ProfileConnection.UNRESOLVED) {
                if (pendingPresence == p) return@synchronized
                readiness?.close(); pendingPresence = p
                readiness = facts.whenProfileReady { processScope.launch { synchronized(gate) readyCallback@ {
                    if (pendingPresence != p) return@readyCallback
                    pendingPresence = null; readiness?.close(); readiness = null
                    resumePresence(p)
                } } }
                if (readiness == null) pendingPresence = null
            } else resumePresence(p)
        }
    } }
    private fun resumePresence(p: PendingPresence) {
        val d = store.snapshot().getOrNull() ?: return
        if (disposed || p.epoch != presenceEpoch || observation != p.registration || d.selectedPair != p.pair ||
            d.start.consentGeneration != p.consent || !d.start.enabled || d.start.blocked) return
        if (companion.appeared(p.registration.callbackGeneration, p.pair, p.associationId, facts.connected(p.pair)) !is CompanionResult.Trigger) return
        // admit rechecks current connection, permission, eligibility and C4 before FGS/factory.
        automaticAdmission(StartIngress.COMPANION)
    }
    private fun startOwner(admission: ConnectionAdmission): Boolean {
        synchronized(lock) {
            if (startingAppOpening?.let { !appOpeningCurrent(it) } == true) return false
            if (startingExplicitStart?.let { !explicitStartCurrent(it) } == true) return false
            if (admission.purpose == ConnectionPurpose.FUNCTIONAL_TEST && !functionalStartAuthorized(admission)) return false
            if (ticket != null || stopRequested) return false
            val reserved = AirPodsTransportOwnership.process.reserve(if (testPermit == null) AirPodsTransportOwnership.Owner.PRODUCTION else AirPodsTransportOwnership.Owner.DIAGNOSTIC)
                ?: run { fail("TRANSPORT_OWNER_BUSY"); return false }
            transportLease = reserved
            ticket = admission
            serviceBinding = ControlServiceBinding(this, admission, reserved)
            check(AirPodsServiceOwnerRegistry.claim(this, reserved))
            observer.observe(QualificationEvent(QualificationStep.OWNER, QualificationPhase.REQUESTED,
                state.value.generation, sequence = admission.expectedConsentGeneration, token = reserved.generation))
        }
        return try {
            if (startingAppOpening?.let { !appOpeningCurrent(it) } == true) return false
            if (startingExplicitStart?.let { !explicitStartCurrent(it) } == true) return false
            if (admission.purpose == ConnectionPurpose.FUNCTIONAL_TEST && !functionalStartAuthorized(admission)) return false
            // A sticky restart already has a service. Register it before the gate
            // lets a disconnect retire this reservation, even if discovery is cancelled.
            startingSticky?.let { return it.bind(this) != null }
            waitingService?.let { waiting ->
                waitingService = null
                if (waiting.bind(this) != null) { resumedService = waiting; return true }
            }
            val action = synchronized(lock) { serviceBinding?.startAction } ?: return false
            context.startForegroundService(Intent(context, AirPodsControlService::class.java).setAction(action)); true
        }
        catch (_: Exception) { fail("FGS_START_DENIED"); false }
    }
    internal val serviceStopAction get() = synchronized(lock) { serviceBinding?.stopAction }

    internal fun bindService(host: AirPodsControlService, action: String?): ControlServiceBinding? = synchronized(lock) {
        val current = serviceBinding ?: return null
        if (service != null && service !== host) return null
        if (action != null && action != current.startAction && action != current.stopAction) return null
        if (current.lease.released || current.ticket !== ticket) return null
        service = host
        // From here its notification, with this Stop, is on screen.
        shownStops.remove(current.stopAction); shownStops.add(current.stopAction)
        if (shownStops.size > 8) shownStops.remove(shownStops.first())
        current
    }

    internal fun ownsService(host: AirPodsControlService, binding: ControlServiceBinding?) = synchronized(lock) {
        binding != null && service === host && serviceBinding === binding
    }

    /** [action] comes from a notification shown by this process, whose session may be running,
     * closing or just gone. In every case the user has asked for Stop. */
    internal fun stopFromNotification(action: String?): Boolean {
        synchronized(lock) {
            if (action == null || action !in shownStops) return false
            if (stopRequested) return true
            stopRequested = true
        }
        // Independent of the service worker: its cancellation cannot cancel a valid Stop.
        userChoices.launch {
            try {
                gate.recordUserStop(SuppressReason.USER_STOP, keepEarlier = true)
                synchronized(gate) {
                    val chosen = store.snapshot().getOrNull()?.start?.userStop
                    if (chosen == null || chosen == SuppressReason.USER_STOP) gate.stop()
                }
                updateConnectionReceiver()
            } finally { stopRequested = false }
        }
        return true
    }

    internal fun hasAdmission(): Boolean = sessionCurrent(ticket)
    internal fun admittedTicket(): ConnectionAdmission? = ticket?.takeIf(::sessionCurrent)
    internal fun foregroundDenied(admission: ConnectionAdmission) {
        processScope.launch { controlChannelFailed(admission, "FGS_START_DENIED") }
    }
    // The privileged receiver can see the transition even when both profile
    // queries still return CONNECTED. This alone never retires a live session.
    internal fun onAudioLinkChanging(device: PairAddress) {
        lifetimes.setAdmitted(device, false)
    }
    internal fun onSystemRestart(device: PairAddress?, newLink: Boolean, disconnected: Boolean, finish: () -> Unit) {
        processScope.launch {
            if (!disconnected) {
                discover(fromSystem = true, eventDevice = device, newLink = newLink)
                return@launch
            }
            // B may have connected while A still had priority. Android will not send
            // a second CONNECTED for B. Recheck the whole profile once when A leaves.
            if (device == null || testPermit != null || !productConformance() || !facts.permitted() ||
                store.snapshot().getOrNull()?.selectedPair.let { it != null && it != device }) return@launch
            refresh(StartIngress.RECEIVER, allowAcquisition = false)
            if (facts.permitted() && facts.connection(device) != ProfileConnection.CONNECTED) {
                discover(fromSystem = true, handoverFrom = device)
            }
        }.invokeOnCompletion { finish() }
    }
    /** The production collector and host regression use the same bootstrap decisions.
     * A stage notification cannot acquire an owner or bypass the current admission. */
    internal fun advanceBootstrap(stage: AacpStage) {
        val admitted = ticket ?: return
        if (!sessionCurrent(admitted) || state.value.stage != stage) return
        when (stage) {
            AacpStage.CONSTRUCTED -> repository.connect()
            AacpStage.CONNECTED -> repository.bootstrap()
            AacpStage.ERROR -> processScope.launch { controlChannelFailed(admitted) }
            else -> Unit
        }
    }
    suspend fun permissionsChanged() = withContext(Dispatchers.IO) {
        val restored = testPermit == null && facts.permitted() &&
            store.snapshot().getOrNull()?.start?.interruption == SuppressReason.REVOKED
        invalidatePresence(preserveLink = true)
        cancelPlatform()
        calls.observe()
        refresh(StartIngress.APP_OPEN, allowAcquisition = false)
        if (restored && visibility.value) discover()
        updateConnectionReceiver()
        if (qualificationAuthority != null) registerObservation()
        armTracking()
    }
    internal fun attach(host: AirPodsControlService, binding: ControlServiceBinding): Boolean {
        val a = binding.ticket
        if (!sessionCurrent(a)) return false
        val discovering = a.purpose == ConnectionPurpose.PRODUCT &&
            store.snapshot().getOrNull()?.pairs?.get(a.address)?.verification?.conformanceBuild != buildFingerprint
        synchronized(lock) {
            if (service !== host || serviceBinding !== binding || ticket !== a || stopRequested) return false
            if (sessionScope != null) return true
            val lease = binding.lease
            if (lease.released) return false
            val handler = CoroutineExceptionHandler { _, _ -> processScope.launch { controlChannelFailed(a, "OWNER_WORKER_FAILED") } }
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + handler); sessionScope = scope
            // Same connection's latest live ear observation, confined to main. Bootstrap may
            // receive it before the media port exists; it seeds a baseline, never an action.
            var bootstrapEar: Received<AacpEvent>? = null
            runCatching { AirPodsRxCaptureSession.open(context, scope) } // Optional capture cannot fail admission.
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                var previousEar: EarState? = null
                var chargeDisconnectSent = false
                var earEpoch = platformEpoch.get()
                repository.events.collect { event ->
                    if (discovering && !mutableRuntime.value.setupVerified) return@collect
                    if (event.value is AacpEvent.Head) {
                        if (a.purpose != ConnectionPurpose.VERIFICATION_ONLY) consumeHead(event)
                        return@collect
                    }
                    if (sessionCurrent(a) && event.generation == state.value.generation && a.purpose != ConnectionPurpose.VERIFICATION_ONLY) {
                        if (event.value.isMediaRuntimeEvent()) {
                            withContext(Dispatchers.Main.immediate) { if (sessionCurrent(a)) {
                                if (event.value is AacpEvent.Ear) bootstrapEar = event
                                media?.onEvent(event)
                            } }
                        }
                        if (event.value is AacpEvent.Ear) armTracking()
                        if (event.value is AacpEvent.Stem && SystemClock.elapsedRealtime() - event.atMs in 0..1_000) handleLongPress((event.value as AacpEvent.Stem).sample)
                        if (event.value is AacpEvent.Ear) {
                            // Insertion: ask the platform to (re)connect A2DP, like upstream's
                            // connectAudio. The coordinator's PLAY follows on the same packet;
                            // Android reroutes mid-playback when the profile lands.
                            val wornNow = (event.value as AacpEvent.Ear).sample.normalized
                            val prevForInsert = if (earEpoch == platformEpoch.get()) previousEar else null
                            val cfgInsert = store.snapshot().getOrNull()?.pairs?.get(a.address)?.host
                            if (prevForInsert == EarState.NONE && wornNow != EarState.NONE && wornNow != EarState.UNKNOWN &&
                                SystemClock.elapsedRealtime() - event.atMs in 0..5_000 &&
                                cfgInsert?.automationsEnabled == true && cfgInsert.earResume &&
                                (visibility.value || cfgInsert.fluidifyBackgroundEnabled)) {
                                requestAudio(AudioOperation.CONNECT, AudioOrigin.INSERTED)
                            }
                        }
                        if (event.value is AacpEvent.Battery) {
                            // Both buds charging in the case: release the audio route like
                            // upstream's disconnectAudio, under the disconnect toggle family.
                            val comps = (event.value as AacpEvent.Battery).components
                            val bothCharging = listOf(2, 4).all { comps[it]?.status in setOf(1, 5) }
                            if (!bothCharging) chargeDisconnectSent = false
                            val cfgCharge = store.snapshot().getOrNull()?.pairs?.get(a.address)?.host
                            if (bothCharging && !chargeDisconnectSent &&
                                SystemClock.elapsedRealtime() - event.atMs in 0..5_000 &&
                                cfgCharge?.automationsEnabled == true && cfgCharge.disconnectUnworn &&
                                (visibility.value || cfgCharge.fluidifyBackgroundEnabled)) {
                                chargeDisconnectSent = true
                                requestAudio(AudioOperation.DISCONNECT, AudioOrigin.UNWORN)
                            }
                        }
                        if (event.value is AacpEvent.AudioMovedToOtherDevice) {
                            mutableRuntime.value = mutableRuntime.value.copy(failure = AUDIO_MOVED)
                        }
                        if (event.value == AacpEvent.AudioBackOnThisDevice) clearAudioMoved()
                        if (event.value is AacpEvent.Ear) {
                            if (earEpoch != platformEpoch.get()) { previousEar = null; earEpoch = platformEpoch.get() }
                            val normalized = (event.value as AacpEvent.Ear).sample.normalized
                            val removal = previousEar != null && previousEar != EarState.NONE && previousEar != EarState.UNKNOWN && normalized == EarState.NONE
                            previousEar = normalized
                            val cfg = store.snapshot().getOrNull()?.pairs?.get(a.address)?.host
                            if (removal && SystemClock.elapsedRealtime() - event.atMs in 0..5_000 && cfg?.automationsEnabled == true && cfg.disconnectUnworn && (visibility.value || cfg.fluidifyBackgroundEnabled) &&
                                (event.value as AacpEvent.Ear).sample.normalized == dev.lelonio.square.airpods.protocol.EarState.NONE) {
                                requestAudio(AudioOperation.DISCONNECT, AudioOrigin.UNWORN)
                            }
                        }

                    }
                }
            }
            scope.launch {
                runHeadContextLoop { ticket === a }
            }
            scope.launch {
                var mediaStarted = false
                var verifiedSetup = false
                var unsupportedTold = false
                repository.state.collect { s ->
                    diagnostics.record(DiagnosticKind.STAGE, s.stage)
                    if (!sessionCurrent(a)) return@collect
                    advanceBootstrap(s.stage)
                    val identity = s.identityReceived?.takeIf { it.generation == s.generation }?.value
                    if (identity?.recognized == false && !unsupportedTold &&
                        (discovering && !verifiedSetup || a.purpose == ConnectionPurpose.VERIFICATION_ONLY)) {
                        unsupportedTold = true
                        unsupported.trySend(SystemClock.elapsedRealtime())
                    }
                    if (discovering && !verifiedSetup && identity?.recognized == false) {
                        synchronized(gate) {
                            if (ticket !== a) return@collect
                            val excluded = store.transaction { data ->
                                data.copy(excludedFromDiscovery = data.excludedFromDiscovery + a.address) to Unit
                            }
                            if (excluded.isSuccess) gate.disconnected(a.connectionId, a.expectedConsentGeneration)
                            else gate.stop(SuppressReason.START_FAILED)
                        }
                        updateConnectionReceiver()
                        return@collect
                    }
                    // NAME is projected from INFORMATION itself; it is not an independent basic RX.
                    val basic = s.batteries.values.any { it.generation == s.generation } ||
                        s.properties.any { (property, value) -> property != CommandProperty.NAME && value.generation == s.generation }
                    if (s.stage == AacpStage.SUBSCRIBED && identity?.recognized == true && basic && transport?.connected == true) {
                        val verified = verifiedSetup || testPermit != null || synchronized(gate) {
                            recordVerification(a, PairVerification(identity.modelNumber, buildFingerprint, System.currentTimeMillis()))
                        }
                        if (verified && !verifiedSetup) {
                            repository.confirmPair(a.address, s.generation)
                            updateConnectionReceiver()
                        }
                        if (testPermit != null && verified && !verifiedSetup) observedSetupAt = SystemClock.elapsedRealtime()
                        verifiedSetup = verified
                        synchronized(gate) {
                            if (ticket !== a) return@collect
                            val recovering = mutableRuntime.value.controlRecovery != ControlChannelRecovery.NONE
                            mutableRuntime.value = mutableRuntime.value.copy(setupVerified = verified,
                                verifying = a.purpose == ConnectionPurpose.VERIFICATION_ONLY || (discovering && !verified),
                                controlRecovery = if (verified) ControlChannelRecovery.NONE else mutableRuntime.value.controlRecovery,
                                failure = if (verified && recovering) null else mutableRuntime.value.failure)
                        }
                        if (verified && !mediaStarted && a.purpose != ConnectionPurpose.VERIFICATION_ONLY) {
                            mediaStarted = true
                            armTracking()
                            val p = store.snapshot().getOrThrow().pairs.getValue(a.address)
                            // Only setLongPress may write the stem mask, following a user action.
                            val published = withContext(Dispatchers.Main.immediate) { publishMedia(a, s.generation, p.host, scope, bootstrapEar) }
                            // A Stop that already cleared the ticket owns the runtime state: no late adapter verdict.
                            if (ticket === a) mutableRuntime.value = mutableRuntime.value.copy(mediaAvailable = published,
                                failure = if (!published) "MEDIA_ADAPTER_UNAVAILABLE" else mutableRuntime.value.failure.takeIf {
                                    mutableRuntime.value.controlRecovery != ControlChannelRecovery.NONE })
                        }
                    }
                }
            }
            if (discovering) scope.launch {
                delay(verificationWindowMs)
                synchronized(gate) {
                    if (ticket === a && !mutableRuntime.value.setupVerified) controlChannelFailed(a)
                }
            }
            if (a.purpose == ConnectionPurpose.VERIFICATION_ONLY) scope.launch {
                delay(verificationWindowMs)
                finishVerification(a, left = false)
            }
            repository.construct(a.address, provisional = discovering || a.purpose == ConnectionPurpose.VERIFICATION_ONLY) {
                check(sessionCurrent(a))
                observer.observe(QualificationEvent(QualificationStep.OWNER, QualificationPhase.REQUESTED,
                    state.value.generation, token = lease.generation))
                val raw = lease.construct {
                    check(sessionCurrent(a))
                    AirPodsSocket.create(requireNotNull(facts.adapter), requireNotNull(facts.device(a.address)))
                }
                val socketGeneration = state.value.generation
                val socketObserver = if (observer === AirPodsQualificationObserver.NONE) observer else AirPodsQualificationObserver { event ->
                    observer.observe(event.copy(generation = socketGeneration, token = event.token ?: lease.generation))
                }
                val ingress = debugInformationIngress?.takeIf {
                    dev.lelonio.square.BuildConfig.DEBUG && testPermit != null &&
                        qualificationAuthority == null && a.purpose == ConnectionPurpose.FUNCTIONAL_TEST
                }
                val guarded = GuardedTransport(raw, socketObserver, onSdu = ingress?.let { capture ->
                    { sdu: ByteArray ->
                        if (current(a) && testPermit?.allowed(visibility.value) == true)
                            capture(socketGeneration, sdu)
                    }
                }) { sessionCurrent(a) }
                synchronized(lock) { if (!sessionCurrent(a)) { guarded.close(); error("STALE_OWNER") }; transport = guarded }
                guarded
            }
            val recovery = mutableRuntime.value
            mutableRuntime.value = AndroidRuntimeState(active = true,
                verifying = discovering || a.purpose == ConnectionPurpose.VERIFICATION_ONLY,
                productConformance = productConformance(), controlRecovery = recovery.controlRecovery,
                failure = recovery.failure.takeIf { recovery.controlRecovery != ControlChannelRecovery.NONE })
        }
        return true
    }
    private fun stopOwner() {
        invalidatePresence()
        cancelPlatform()
        watchedTracking = false; silentSince = null
        calls.reset()
        val oldTransport: GuardedTransport?; val oldScope: CoroutineScope?; val oldMedia: AirPodsMediaPort?; val oldService: AirPodsControlService?
        val oldLease: AirPodsTransportOwnership.Lease?
        val waiting = keepServiceWaiting
        synchronized(lock) {
            oldLease = transportLease; transportLease = null; serviceBinding = null
            ticket = null; oldTransport = transport; transport = null; oldScope = sessionScope; sessionScope = null
            oldMedia = media; media = null; oldService = service; service = null
            if (oldService != null && !waiting) { retiringServices.add(oldService); retiringServiceCount.value = retiringServices.size }
        }
        diagnostics.record(DiagnosticKind.STOP, state.value.stage)
        val began = SystemClock.elapsedRealtime()
        // Stop/lifecycle: the old media authority ends here, on this thread, before any blocking
        // close. Its serial teardown is only queued on main: the caller holds the gate, and
        // main-thread readers (trackingUnavailableReason, setTracking) take that same gate.
        val mediaClose = runCatching {
            check(retireMedia(synchronized(lock) { (failedMedia + listOfNotNull(oldMedia)).distinct().also { failedMedia.clear() } }))
        }
        val leaseClose = runCatching { oldLease?.close() }
        val close = runCatching {
            val resources = synchronized(lock) { (failedTransports + listOfNotNull(oldTransport)).distinct().also { failedTransports.clear() } }
            var failed = false
            resources.forEach { t -> if (runCatching { t.close() }.isFailure) { synchronized(lock) { failedTransports.add(t) }; failed = true } }
            check(!failed)
        }
        repository.close() // closes before cancellation; blocked Bluetooth I/O must be interrupted
        oldScope?.cancel()
        if (oldLease != null) retireLease(oldLease, oldService != null && !waiting)
        mutableVolume.value = null
        observedSetupAt = null
        val observationStop = if (retainObservationForDisconnect) CompanionResult.Stopped else companion.stop()
        val observationPersisted = if (!retainObservationForDisconnect && observationStop !is CompanionResult.Denied) {
            val persisted = observation == null || qualificationAuthority?.sealObservation(null) != false
            observation = null
            persisted
        } else true
        if (waiting) waitingService = oldService else oldService?.finishFromOwner()
        if (testPermit != null && !(qualificationAuthority != null && retainObservationForDisconnect)) {
            testPermit.revoke(); audioReceipt = null; onTestStopped?.invoke()
        }
        val recovery = mutableRuntime.value.takeIf {
            retainObservationForDisconnect && it.controlRecovery != ControlChannelRecovery.NONE
        }
        mutableRuntime.value = AndroidRuntimeState(productConformance = productConformance(),
            failure = recovery?.failure, controlRecovery = if (recovery != null) ControlChannelRecovery.WAITING else ControlChannelRecovery.NONE)
        if (SystemClock.elapsedRealtime() - began >= 2_000) android.util.Log.w("AirPods", "CLEANUP_SLOW")
        check(observationPersisted && leaseClose.isSuccess && close.isSuccess && mediaClose.isSuccess && observationStop !is CompanionResult.Denied) {
            fail("CLEANUP_FAILED"); "AirPods cleanup failed"
        }
        // Stop/lifecycle: a teardown that main already ran and failed must survive the state reset above.
        check(ownerCleanup() != OwnerCleanup.FAILED) { fail("CLEANUP_FAILED"); "AirPods media teardown failed" }
    }

    // Closing the socket interrupts a read. Its worker can still own the lease
    // when close() returns. Never wait for that worker under the admission gate.
    private fun retireLease(lease: AirPodsTransportOwnership.Lease, hadService: Boolean) {
        if (lease.released) {
            AirPodsServiceOwnerRegistry.release(this, lease, hadService)
            return
        }
        retiringLease.value = lease
        lease.whenReleased(Dispatchers.IO.asExecutor()) {
            AirPodsServiceOwnerRegistry.release(this, lease, hadService)
            if (retiringLease.compareAndSet(lease, null)) cleanupSettled()
        }
    }

    // ---- Stop/lifecycle: media retirement ------------------------------------------------------
    // Lock order: gate -> lock. The main thread may take either, so nothing waits for the main
    // thread while holding one of them, and main never waits for a worker. A waiter suspends
    // holding nothing; the gate is concluded off main.

    /** Revokes [ports] now, on the calling thread, and queues their serial teardown on main
     * without waiting for it. False only when a teardown already failed here: a main-thread
     * caller runs it inline, exactly as before, or the main looper refused the task. */
    private fun retireMedia(ports: List<AirPodsMediaPort>): Boolean {
        if (ports.isEmpty()) return true
        ports.forEach { port -> runCatching { port.revoke() } }
        if (Looper.myLooper() == Looper.getMainLooper()) return stopRetired(ports)
        synchronized(lock) { retiringMedia.addAll(ports); retiringCount.value = retiringMedia.size }
        // Never removed: a busy main delays the teardown, it cannot skip it.
        val queued = runCatching { Handler(Looper.getMainLooper()).post {
            val stopped = stopRetired(ports) // a failed port is recorded before it leaves retiringMedia
            synchronized(lock) { retiringMedia.removeAll(ports); retiringCount.value = retiringMedia.size }
            if (!stopped) fail("CLEANUP_FAILED")
            // No durable write and no gate wait on the UI thread.
            Dispatchers.IO.asExecutor().execute { cleanupSettled() }
        } }.getOrDefault(false)
        if (!queued) synchronized(lock) {
            retiringMedia.removeAll(ports); failedMedia.addAll(ports); retiringCount.value = retiringMedia.size
        }
        return queued
    }
    /** Main thread only. A port that fails stays in failedMedia for the next explicit stop. */
    private fun stopRetired(ports: List<AirPodsMediaPort>): Boolean {
        var stopped = true
        ports.forEach { port -> if (runCatching { port.stop() }.isFailure) { synchronized(lock) { failedMedia.add(port) }; stopped = false } }
        return stopped
    }
    /** Main thread only; the bootstrap collector and the host regressions use this same step.
     * The port is created outside every lock and becomes the session's port only under lock and
     * only while [a] is still the ticket. Stop clears the ticket and captures `media` in one lock
     * section, so it either captures this port or this publication is refused: no port is ever
     * live outside a Stop's reach. A refused port is revoked here and never started.
     * The queued teardown of a Stop that wins later runs on main, hence after this call returns.
     * Not asserted here: the port enforces its own serial domain. */
    internal fun publishMedia(a: ConnectionAdmission, generation: Long, settings: HostSettings, scope: CoroutineScope,
        baselineEar: Received<AacpEvent>? = null): Boolean {
        val port = (if (sessionCurrent(a)) mediaFactory?.invoke() else null) ?: return false
        val published = synchronized(lock) { if (ticket === a) { media = port; true } else false }
        if (!published) {
            runCatching { port.revoke() }
            return false
        }
        // From here a Stop may capture and revoke the port at any time: every step asks again.
        if (media === port) port.start(AutomationSession(a.connectionId, generation), a.address, settings)
        if (media === port) port.setUiVisible(visibility.value)
        if (media === port && sessionCurrent(a) && baselineEar?.generation == generation && baselineEar.value is AacpEvent.Ear)
            port.onEvent(baselineEar)
        if (media === port && sessionCurrent(a)) {
            val snapshot = state.value
            snapshot.conversation?.takeIf { it.generation == generation }?.let {
                port.onEvent(Received(AacpEvent.ConversationSetting(it.value), it.atMs, generation))
            }
            // A setting may be requested during bootstrap, before there was a media port.
            snapshot.desired[CommandProperty.CONVERSATION]?.takeIf {
                it.generation == generation && it.sequence > 0 && it.status in setOf(
                    DesiredStatus.QUEUED, DesiredStatus.WRITING, DesiredStatus.SENT, DesiredStatus.NOT_CONFIRMED)
            }?.let {
                (it.requested as? PropertyValue.Number)?.let { number ->
                    port.onConversationSettingRequested(number.value == 1, it.startedMs)
                }
            }
        }
        if (media === port) scope.launch(Dispatchers.Main) { followResumes(port, generation) }
        if (media === port) scope.launch { followMusic(port) }
        if (media === port) scope.launch(Dispatchers.Main) {
            port.volume.collect { value ->
                // On main, like the teardown and the next publication: a callback that outlived
                // its port cannot leave a value behind, and its retraction cannot touch a newer port.
                if (media === port) {
                    mutableVolume.value = value
                    if (media !== port) mutableVolume.compareAndSet(value, null)
                }
            }
        }
        return true
    }
    /** The code stands only as long as it is true. */
    private fun clearAudioMoved() {
        mutableRuntime.update { if (it.failure == AUDIO_MOVED) it.copy(failure = null) else it }
    }
    /** Paused music that starts again here, on the pair, has brought the audio back. A track that
     * merely follows another says nothing about who is listening. */
    private suspend fun followResumes(port: AirPodsMediaPort, generation: Long) {
        port.resumes.drop(1).collect {
            if (media === port && state.value.let { it.generation == generation && it.audioMovedElsewhere != null }) {
                repository.audioTakenBack(generation)
                clearAudioMoved()
            }
        }
    }
    private fun ownerCleanup(): OwnerCleanup = synchronized(lock) {
        when {
            failedMedia.isNotEmpty() || failedTransports.isNotEmpty() -> OwnerCleanup.FAILED
            retiringLease.value != null || retiringMedia.isNotEmpty() || retiringServices.isNotEmpty() -> OwnerCleanup.OUTSTANDING
            else -> OwnerCleanup.COMPLETE
        }
    }
    /** Off the gate and off the main thread: suspends, bounded, until main ran the queued
     * teardown, then asks the gate for its final answer. The teardown and the gate conclude on
     * their own if this gives up first. */
    private suspend fun settleMediaRetirement(): GateResult {
        withTimeoutOrNull(2_000) {
            combine(retiringCount, retiringServiceCount, retiringLease) { media, services, lease ->
                media == 0 && services == 0 && lease == null
            }.first { it }
        }
        return cleanupSettled()
    }
    private suspend fun settled(result: GateResult): GateResult =
        if (result == GateResult.Denied(GateReason.CLEANUP_PENDING)) settleMediaRetirement() else result
    /** explicitConsent for the explicit entries that are not under the gate. When it had to stop
     * a live owner whose media teardown is still queued it grants nothing; this waits off-gate
     * and asks once more, provided the action is still the visible explicit one. */
    private suspend fun explicitConsentSettled(ingress: StartIngress, stillExplicit: () -> Boolean): GateResult {
        fun grantIfCurrent() = synchronized(gate) {
            if (stillExplicit()) gate.explicitConsent(ingress) else GateResult.Denied(GateReason.STALE_GENERATION)
        }
        val first = grantIfCurrent()
        if (first != GateResult.Denied(GateReason.CLEANUP_PENDING)) return first
        val cleanup = settleMediaRetirement()
        if (cleanup is GateResult.Denied) return cleanup
        return grantIfCurrent()
    }

    // Slow EOF does not invalidate a real reconnect. stopOwner clears this one
    // request and tryDiscovery checks the current profile, permission and consent again.
    private fun reconnectFor(a: ConnectionAdmission) = reconnect?.takeIf { it.owner === a }?.request

    /** Called by the real repository error collector/worker handler, also the regression seam.
     * Under the same gate as Stop: a late fault cannot replace the user's newer intention. */
    internal fun controlChannelFailed(admission: ConnectionAdmission, code: String = "TRANSPORT_FAILED"): Unit = synchronized(gate) {
        require(code == "TRANSPORT_FAILED" || code == "OWNER_WORKER_FAILED" || code == "FGS_START_DENIED")
        if (ticket !== admission) return@synchronized
        val pending = reconnectFor(admission)
        val foregroundAtFailure = (visibility as? AirPodsForegroundState)?.captureForeground()
        retainObservationForDisconnect = admission.purpose in setOf(ConnectionPurpose.PRODUCT, ConnectionPurpose.QUALIFICATION_TEST)
        // A service that Android refused would be refused again; a channel may just have been busy.
        val retry = code != "FGS_START_DENIED" && admission.purpose == ConnectionPurpose.PRODUCT && !admission.provisional
        keepServiceWaiting = retry && pending == null && retryWait(admission.address, admission.connectionOrdinal) != null
        try { gate.connectionFailed(admission) }
        finally { retainObservationForDisconnect = false; keepServiceWaiting = false }
        recordControlFailure(code, foregroundAtFailure)
        if (code == "TRANSPORT_FAILED" && admission.purpose == ConnectionPurpose.PRODUCT) {
            failedAudio = admission.address
            if (pending != null) resumeLink(pending)
        }
        if (retry) scheduleControlRetry(admission.address, admission.connectionOrdinal)
        // The check is over, not the link that the ordinary session was using.
        if (admission.purpose == ConnectionPurpose.VERIFICATION_ONLY) resumeAfterVerification(admission.address)
    }
    private fun recordControlFailure(code: String, foregroundAtFailure: Long?) {
        controlFailureForegroundEpoch = foregroundAtFailure
        val start = store.snapshot().getOrNull()?.start
        val recoverable = start?.enabled == true && !start.blocked && !gate.locallySuppressed
        val failure = when {
            start == null -> "PERSISTENCE_FAILED"
            mutableRuntime.value.failure == "CLEANUP_FAILED" -> "CLEANUP_FAILED"
            gate.locallySuppressed && !start.blocked -> "PERSISTENCE_FAILED"
            else -> code
        }
        fail(failure)
        mutableRuntime.value = mutableRuntime.value.copy(controlRecovery =
            if (recoverable) ControlChannelRecovery.WAITING else ControlChannelRecovery.NONE)
    }
    internal fun serviceDestroyed(host: AirPodsControlService, binding: ControlServiceBinding) {
        // Detach and acknowledge under one lock so retirement cannot land between
        // the two checks and wait for an onDestroy that has already happened.
        val retiring = synchronized(lock) {
            if (retiringServices.remove(host)) {
                retiringServiceCount.value = retiringServices.size
                true
            } else {
                if (service !== host || serviceBinding !== binding) return
                service = null
                false
            }
        }
        processScope.launch {
            if (retiring) cleanupSettled() else controlChannelFailed(binding.ticket)
        }
    }

    /** Bounded wait for main. Never call it while holding the gate: main-thread readers take it. */
    private fun <T> mainCall(block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        val latch = java.util.concurrent.CountDownLatch(1)
        var outcome: Result<T>? = null
        val handler = Handler(Looper.getMainLooper())
        val task = Runnable { outcome = runCatching(block); latch.countDown() }
        handler.post(task)
        if (!latch.await(750, java.util.concurrent.TimeUnit.MILLISECONDS)) { handler.removeCallbacks(task); error("MEDIA_MAIN_TIMEOUT") }
        return requireNotNull(outcome).getOrThrow()
    }
    private fun fail(code: String) { diagnostics.record(DiagnosticKind.ERROR, state.value.stage); mutableRuntime.value = mutableRuntime.value.copy(failure = code) }
}

internal class GuardedTransport(private val delegate: AacpTransport, private val observer: AirPodsQualificationObserver = AirPodsQualificationObserver.NONE,
    private val onSdu: ((ByteArray) -> Unit)? = null,
    private val authorized: () -> Boolean = { true }) : AacpTransport {
    @Volatile var connected = false; private set
    @Volatile var closeFailed = false; private set
    @Volatile private var closed = false
    override fun connect() {
        check(!closed && authorized())
        try { delegate.connect(); check(!closed && authorized()); connected = true }
        finally { observer.observe(QualificationEvent(QualificationStep.CONNECT, QualificationPhase.UNCONFIRMED, flags = 1)) }
    }
    override fun readSdu(): ByteArray? {
        if (observer !== AirPodsQualificationObserver.NONE)
            observer.observe(QualificationEvent(QualificationStep.RX_SDU, QualificationPhase.REQUESTED, flags = 1))
        try {
            return delegate.readSdu()?.also { sdu ->
                onSdu?.let { capture ->
                    runCatching { if (!closed && authorized()) capture(sdu) }.onFailure {
                        runCatching {
                            observer.observe(QualificationEvent(QualificationStep.RX, QualificationPhase.FAILED,
                                flags = 34, values = listOf(1, 1)))
                        }
                    }
                }
            }
        }
        finally {
            if (observer !== AirPodsQualificationObserver.NONE)
                observer.observe(QualificationEvent(QualificationStep.RX_SDU, QualificationPhase.UNCONFIRMED, flags = 1))
        }
    }
    override fun write(packet: ByteArray) {
        check(!closed && authorized())
        observer.observe(QualificationEvent(QualificationStep.TX, QualificationPhase.REQUESTED, flags = 1))
        try { delegate.write(packet) }
        finally { observer.observe(QualificationEvent(QualificationStep.TX, QualificationPhase.UNCONFIRMED, flags = 1)) }
    }
    override fun close() { closed = true; connected = false; try { delegate.close() } catch (e: Exception) { closeFailed = true; throw e } }
}
