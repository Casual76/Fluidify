// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.airpods.host

import android.Manifest
import android.bluetooth.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationManagerCompat
import dev.lelonio.square.R
import dev.lelonio.square.airpods.*
import dev.lelonio.square.airpods.protocol.*
import dev.lelonio.square.airpods.runtime.android.platform.*
import dev.lelonio.square.airpods.runtime.android.*
import dev.lelonio.square.airpods.runtime.storage.*
import dev.lelonio.square.ui.airpods.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Read-only profile observer; never opens AACP, starts services or changes Bluetooth policies. */
@Suppress("MissingPermission")
internal class HostBluetooth(
    private val context: Context,
    private val requestProfile: (BluetoothProfile.ServiceListener) -> Boolean = { listener ->
        context.getSystemService(BluetoothManager::class.java)?.adapter
            ?.getProfileProxy(context, listener, BluetoothProfile.A2DP) == true
    },
    private val releaseProfile: (Int, BluetoothProfile) -> Unit = { profile, proxy ->
        context.getSystemService(BluetoothManager::class.java)?.adapter?.closeProfileProxy(profile, proxy)
    },
) {
    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter
    @Volatile private var profile: BluetoothProfile? = null
    val ready = MutableStateFlow(false)
    private var requested = false
    private var closed = false
    private var requestId = 0L
    fun granted() = Build.VERSION.SDK_INT < 31 || context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    @Synchronized fun prepare() {
        if (closed || requested || !granted()) return
        requested = true
        val id = ++requestId
        val accepted = runCatching { requestProfile(object: BluetoothProfile.ServiceListener {
            override fun onServiceConnected(p: Int, proxy: BluetoothProfile) {
                synchronized(this@HostBluetooth) {
                    if (closed || id != requestId || p != BluetoothProfile.A2DP) {
                        runCatching { releaseProfile(p, proxy) }
                        return
                    }
                    profile?.takeUnless { it === proxy }?.let { runCatching { releaseProfile(p, it) } }
                    profile = proxy
                    ready.value = true
                }
            }
            override fun onServiceDisconnected(p: Int) {
                synchronized(this@HostBluetooth) {
                    if (id != requestId || p != BluetoothProfile.A2DP) return
                    requestId++
                    profile?.let { runCatching { releaseProfile(p, it) } }
                    profile = null
                    requested = false
                    ready.value = false
                }
            }
        }) }.getOrDefault(false)
        if (!accepted) requested = false
    }
    fun enabled() = granted() && runCatching { adapter?.isEnabled == true }.getOrDefault(false)
    fun connected(pair: PairAddress?) = pair != null && granted() && runCatching {
        adapter?.isEnabled == true && profile?.connectedDevices?.any { it.address.equals(pair.value, true) } == true
    }.getOrDefault(false)
    fun label(pair: PairAddress): String? = if (!granted()) null else runCatching { adapter?.getRemoteDevice(pair.value)?.name }.getOrNull()
    @Synchronized fun close() {
        closed = true
        requestId++
        profile?.let { runCatching { releaseProfile(BluetoothProfile.A2DP, it) } }
        profile = null
        ready.value = false
    }
}

/**
 * What the host published: the state the screen draws and the stamp it was made with, **as one value**
 * (PRESTAZIONI, revisione, grave 1).
 *
 * The stamp is what makes a tap on a stale screen fail instead of acting on a pair or a consent that changed
 * under it. Until the review the state and the stamp were two fields, written one after the other, and the
 * binding read the stamp aside whenever the state flow spoke. A state flow does not speak for an equal
 * value: a new consent or a new generation with the same screen (two refreshes in the same millisecond, or
 * a change nothing on screen shows) moved the stamp and said nothing, the screen kept the old one, and from
 * then on every command of the earbuds was refused as stale. As one value, a new stamp is a new snapshot
 * even on the same screen, and the state is never drawn with another one's stamp.
 */
internal data class HostSnapshot(val state: AirPodsUiState, val stamp: HostStamp?)

internal class AirPodsHost(private val context: Context, val owner: AirPodsAndroidController?,
    private val associationRegistry: dev.lelonio.square.airpods.runtime.lifecycle.CompanionRegistryFacade? = owner?.companionRegistry,
    private val functionalAuthority: AirPodsFunctionalUiAuthority? = null,
    private val ingressCurrent: () -> Boolean = { true },
    /** The clock the screen's freshness is read against; a test holds it still. */
    private val now: () -> Long = SystemClock::elapsedRealtime,
) {
    private val published = MutableStateFlow(HostSnapshot(AirPodsUiState(), null))
    /** The state with its stamp ([HostSnapshot]): what the binding collects, and the only source of the stamp. */
    val snapshot: StateFlow<HostSnapshot> = published.asStateFlow()
    private val stateOnly = MutableStateFlow(AirPodsUiState())
    /** The state alone, for whoever only draws or inspects it (the battery's deadline, the tests). */
    val state: StateFlow<AirPodsUiState> = stateOnly.asStateFlow()
    /** The stamp published with the current state. */
    val stamp: HostStamp? get() = published.value.stamp
    @Synchronized private fun publish(next: AirPodsUiState, nextStamp: HostStamp?) {
        if (closed) return
        published.value = HostSnapshot(next, nextStamp)
        stateOnly.value = next
    }
    private val dropped = kotlinx.coroutines.channels.Channel<String>(kotlinx.coroutines.channels.Channel.CONFLATED)
    /** Why a command the user tapped was not carried out, for the page itself and not only Diagnostics. */
    val notices: Flow<String> = dropped.receiveAsFlow()
    private val ids = CandidateIds()
    private val bluetooth = HostBluetooth(context)
    val profileReady = bluetooth.ready.asStateFlow()
    private val commands = Mutex()
    private val refreshes = Mutex()
    private var candidates = emptyList<PairAddress>()
    private var candidateRows: List<PairCandidate>? = null
    @Volatile private var failure: String? = null
    @Volatile private var mainToggleIssue: Pair<HostStamp, AirPodsMainToggleIssue>? = null
    @Volatile private var closed = false
    private fun text(id: Int) = context.getString(id)
    @Synchronized fun close() { closed = true; published.value = published.value.copy(stamp = null); bluetooth.close() }

    private fun consented(data: AirPodsRuntimeData) = owner?.isFunctionalTest == true ||
        (!data.legacyMissingGrant() && data.start.consentGeneration > 0) ||
        data.selectedPair?.let { data.pairs[it]?.verification } != null ||
        context.getSharedPreferences("airpods_access", Context.MODE_PRIVATE).getBoolean("noticeAccepted", false)

    suspend fun refreshCandidates() {
        val pairs = withContext(Dispatchers.IO) {
            if (owner != null && owner.store.snapshot().getOrNull()?.let(::consented) == true)
                owner.bondedPairs() else emptyList()
        }
        val labels = withContext(Dispatchers.IO) { pairs.map(bluetooth::label) }
        refreshes.withLock {
            candidates = pairs
            ids.retain(pairs.toSet())
            candidateRows = pairs.mapIndexed { index, address ->
                PairCandidate(ids.id(address), labels[index] ?: context.getString(R.string.airpods_host_candidate, index + 1), "")
            }
        }
        refresh()
    }
    suspend fun permissionsChanged() {
        // Results refresh facts only: never grant consent, select, verify or enable here.
        owner?.permissionsChanged()
        refresh()
    }
    suspend fun refresh() = withContext(Dispatchers.IO) {
        // Keep the mutex entirely off main. Dispatch, lifecycle and the flow
        // collectors can all request a refresh concurrently.
        refreshes.withLock {
            while (isActive && !closed && !refreshOnce()) yield()
        }
    }

    private suspend fun refreshOnce(): Boolean {
        val o = owner
        val revision = o?.store?.revision
        val data = o?.store?.snapshot()?.getOrNull()
        if (closed || !ingressCurrent() || o == null || data == null) {
            publish(AirPodsUiState(diagnostics = listOf(text(if(o == null) R.string.airpods_host_absent else R.string.airpods_host_storage))), null)
            return true
        }
        val consent = consented(data)
        val granted = bluetooth.granted()
        if (consent && granted) bluetooth.prepare()
        val bluetoothOn = consent && granted && bluetooth.enabled()
        val connected = bluetoothOn && bluetooth.connected(data.selectedPair)
        val associations = if (consent) runCatching { associationRegistry?.ownAssociations() }.getOrNull() else null
        val companionFeature = consent && runCatching { associationRegistry?.hasFeature() == true }.getOrDefault(false)
        val trackingStartBlock = o.trackingUnavailableReason(true)
        // Stop has only the admission gate. Use the same observation for both
        // buttons. setTracking still checks the live gate on every command.
        val trackingStopBlock = trackingStartBlock?.takeIf { it == TrackingBlockReason.NO_ADMITTED_SESSION }
        val cached = data.selectedPair?.takeUnless { it == o.state.value.sessionPair }?.let { o.cachedPairValues(it) }
        // Read live state after the suspending queries, including the association
        // lookup. A failed write withdraws its optimistic value before close().
        val domain = o.state.value
        val runtime = o.runtime.value
        val mapped = mapAirPodsUiState(domain, data, connected, granted,
            runtime.productConformance, Build.FINGERPRINT, now(), cached)
        val callAccess = CallGestureAccess(
            readPhoneState = context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED,
            answerPhoneCalls = context.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED,
        )
        val base = mapped.copy(
            enabled = mapped.enabled && runtime.active && !runtime.verifying,
            functionalAuthority = functionalAuthority,
            controlRecovery = runtime.controlRecovery,
            callAccess = callAccess,
            audioResult = o.audioResult.value,
        )
        val nls = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
        val notifications = Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val selected = data.selectedPair != null
        val alreadyAssociated = associations?.any { it.address == data.selectedPair && it.packageName == context.packageName } == true
        val verificationStopped = data.start.userStop in setOf(SuppressReason.USER_STOP, SuppressReason.DISABLED)
        val ready = base.controlsReady && runtime.active
        val configured = base.surfaceAuthorized && base.bluetoothGranted && bluetoothOn && selected
        val commonReason = when {
            !selected -> R.string.airpods_reason_selection
            !base.bluetoothGranted -> R.string.airpods_reason_bluetooth_permission
            !consent -> R.string.airpods_reason_setup
            !bluetoothOn -> R.string.airpods_reason_bluetooth_off
            !base.verified && !base.testAuthorized -> R.string.airpods_reason_setup
            !base.productGatePassed && !base.testAuthorized -> R.string.airpods_reason_gate
            else -> null
        }
        val liveReason = commonReason ?: when {
            base.suppressed -> R.string.airpods_reason_resume
            !data.start.enabled -> R.string.airpods_reason_enable
            // POST_NOTIFICATIONS and the A2DP profile state never gate device actions:
            // the foreground service runs without the grant, and writes ride the AACP socket.
            !ready -> R.string.airpods_reason_session
            else -> null
        }
        fun trackingReason(block: TrackingBlockReason?): Int = when (block) {
            TrackingBlockReason.NO_ADMITTED_SESSION -> R.string.airpods_reason_session
            TrackingBlockReason.HEAD_GESTURES_DISABLED -> R.string.airpods_reason_head_preference
            TrackingBlockReason.AUTOMATIONS_DISABLED -> R.string.airpods_reason_automations_off
            TrackingBlockReason.BACKGROUND_DISABLED -> R.string.airpods_reason_tracking_background
            null -> R.string.airpods_reason_capability
        }
        fun reasonFor(key: String): Int {
            val specific = when (key) {
                "host.select" -> R.string.airpods_reason_bluetooth_permission
                "setup.CALL_PERMISSION" -> R.string.wf_i03_call_access_granted
                "setup.BLUETOOTH_PERMISSION" -> R.string.airpods_reason_access_granted
                "setup.NOTIFICATION_PERMISSION" -> R.string.airpods_reason_access_granted
                "setup.MEDIA_ACCESS" -> R.string.airpods_reason_access_granted
                "setup.COMPANION_ASSOCIATION" -> when {
                    !selected -> R.string.airpods_reason_selection
                    !base.bluetoothGranted -> R.string.airpods_reason_bluetooth_permission
                    !companionFeature -> R.string.airpods_reason_companion_feature
                    associations == null -> R.string.airpods_reason_companion_query
                    alreadyAssociated -> R.string.airpods_reason_companion_present
                    else -> null
                }
                "setup.VERIFY_SELECTED" -> when {
                    !selected -> R.string.airpods_reason_selection
                    !base.bluetoothGranted -> R.string.airpods_reason_bluetooth_permission
                    verificationStopped -> R.string.airpods_reason_resume
                    !base.profileConnected -> R.string.airpods_reason_connection
                    !notifications -> R.string.airpods_reason_notifications
                    runtime.verifying -> R.string.airpods_reason_verifying
                    else -> null
                }
                "setup.DISABLE", "setup.STOP", "setup.FORGET" -> R.string.airpods_reason_selection
                "setup.RETRY_CLEANUP" -> R.string.airpods_cleanup_none
                "setup.ENABLE", "setup.RESUME" -> commonReason ?: when {
                    !base.profileConnected -> R.string.airpods_reason_connection
                    !notifications -> R.string.airpods_reason_notifications
                    else -> null
                }
                "setup.CONNECT" -> commonReason ?: when {
                    base.suppressed -> R.string.airpods_reason_resume
                    !data.start.enabled -> R.string.airpods_reason_enable
                    else -> R.string.airpods_reason_connected
                }
                "setup.DISCONNECT" -> liveReason
                "local.OTHER_APPS", "local.OTHER_APPS.enable", "status.OTHER_APPS" -> when {
                    !nls -> R.string.airpods_reason_nls
                    !runtime.mediaAvailable -> R.string.airpods_reason_media
                    else -> commonReason
                }
                "setup.START_DIAGNOSTICS" -> R.string.airpods_reason_collecting
                "setup.STOP_DIAGNOSTICS" -> R.string.airpods_reason_not_collecting
                "host.volume" -> liveReason ?: R.string.airpods_reason_volume
                "local.preferredMode" -> commonReason ?: R.string.airpods_reason_modes
                "tracking.start" -> liveReason ?: trackingReason(trackingStartBlock)
                "tracking.stop" -> liveReason ?: trackingStopBlock?.let(::trackingReason) ?: R.string.airpods_reason_tracking
                else -> when {
                    key.endsWith(".disable") -> R.string.airpods_reason_selection
                    key.contains("HEAD_GESTURES") || key.contains("ALTERNATE_PACKETS") || key.startsWith("gesture.") ->
                        commonReason ?: R.string.airpods_reason_capability
                    key.startsWith("local.") || key == "host.ca_volume" -> commonReason
                    else -> liveReason
                }
            }
            return specific ?: R.string.airpods_reason_session
        }
        val volume = o.volume.value
        val availability = buildMap {
            // Many rows share one blocker. Resolve only disabled rows and
            // reuse their text within this refresh, never across locale changes.
            val enabledRow = UiAvailability(true)
            val blocked = mutableMapOf<Int, UiAvailability>()
            fun putAllowed(key: String, enabled: Boolean, reason: Int? = null) {
                put(key, if (enabled) enabledRow else {
                    val id = reason ?: reasonFor(key)
                    blocked.getOrPut(id) { UiAvailability(false, text(id)) }
                })
            }
            putAllowed("host.select", base.bluetoothGranted && !o.isFunctionalTest)
            SetupAction.entries.forEach { action ->
                val allowed = when(action) {
                    SetupAction.BLUETOOTH_PERMISSION -> !base.bluetoothGranted
                    SetupAction.NOTIFICATION_PERMISSION -> Build.VERSION.SDK_INT >= 33 && !notifications
                    SetupAction.CALL_PERMISSION -> !callAccess.granted
                    SetupAction.MEDIA_ACCESS -> !nls
                    SetupAction.COMPANION_ASSOCIATION -> selected && base.bluetoothGranted && companionFeature && associations != null && !alreadyAssociated
                    SetupAction.VERIFY_SELECTED -> !o.isFunctionalTest && selected && !verificationStopped &&
                        base.bluetoothGranted && base.profileConnected && !runtime.verifying
                    SetupAction.ENABLE -> !o.isFunctionalTest && configured && base.profileConnected
                    SetupAction.RESUME -> !o.isFunctionalTest && if (base.verified) configured && base.profileConnected
                        else base.productGatePassed && base.bluetoothGranted && o.mayResumeDiscovery(data)
                    SetupAction.RETRY_CONTROLS -> !o.isFunctionalTest && configured && !base.suppressed &&
                        data.start.enabled && base.profileConnected && runtime.controlRecovery ==
                            dev.lelonio.square.airpods.runtime.android.ControlChannelRecovery.WAITING
                    SetupAction.CONNECT -> configured && !base.suppressed && data.start.enabled && !base.profileConnected
                    SetupAction.DISCONNECT -> configured && !base.suppressed && data.start.enabled && base.profileConnected
                    SetupAction.DISABLE, SetupAction.STOP -> selected
                    SetupAction.FORGET -> selected || (!o.isFunctionalTest && runtime.active && runtime.verifying)
                    SetupAction.RETRY_CLEANUP -> data.pendingCleanup.isNotEmpty()
                    SetupAction.BLUETOOTH_SETTINGS, SetupAction.TILE_INSTRUCTIONS -> true
                    SetupAction.INFORMATION -> base.controlsReady
                    SetupAction.EXPORT_DIAGNOSTICS, SetupAction.DELETE_DIAGNOSTICS -> true
                    SetupAction.START_DIAGNOSTICS -> !o.diagnostics.collecting.value
                    SetupAction.STOP_DIAGNOSTICS -> o.diagnostics.collecting.value
                }
                putAllowed("setup.$action", allowed)
            }
            val identity = base.identity
            val supportsHead = identity?.modelDeclared?.contains(Capability.HEAD_GESTURES) == true
            LocalToggle.entries.forEach { toggle ->
                // Local preferences can be preconfigured while disconnected; they take
                // effect at the next connection. Readiness stays reported via status.*.
                val canEnable = selected && when(toggle) {
                LocalToggle.OTHER_APPS -> true
                    LocalToggle.HEAD_GESTURES, LocalToggle.ALTERNATE_PACKETS -> identity == null || supportsHead
                LocalToggle.DISCONNECT_UNWORN -> true
                else -> true
                }
                putAllowed("local.$toggle.enable", canEnable)
                putAllowed("local.$toggle.disable", selected)
                // Activation prerequisites must never trap an existing consent ON.
                putAllowed("local.$toggle", if (base.pair.localToggleValue(toggle)) selected else canEnable)
            }
            // Readiness is observational, never a receipt of an external media action or route.
            for (toggle in listOf(LocalToggle.AUTOMATIONS, LocalToggle.BACKGROUND, LocalToggle.OTHER_APPS)) {
                // Family-specific blockers first: a missing listener grant is what the
                // user can fix, and must not hide behind a generic session reason.
                val reason = when {
                    !base.pair.host.automationsEnabled -> R.string.airpods_reason_automations_off
                    toggle == LocalToggle.OTHER_APPS && !nls -> R.string.airpods_reason_nls
                    toggle == LocalToggle.OTHER_APPS && !runtime.mediaAvailable -> R.string.airpods_reason_media
                    else -> liveReason
                }
                putAllowed("status.$toggle", reason == null, reason)
            }
            putAllowed("host.ca_volume", selected)
            putAllowed("host.volume", ready && volume != null)
            putAllowed("local.preferredMode", configured && base.modes.isNotEmpty())
            val stemReason = liveReason ?: base.stemPresentation().blockReason
            GestureSide.entries.forEach { side ->
                when (side) {
                    GestureSide.LEFT, GestureSide.RIGHT ->
                        putAllowed("gesture.$side", configured && ready && stemReason == null, stemReason)
                    GestureSide.NOD, GestureSide.SHAKE -> putAllowed("gesture.$side", configured && supportsHead)
                }
            }
            putAllowed("tracking.start", ready && trackingStartBlock == null && supportsHead)
            putAllowed("tracking.stop", ready && trackingStopBlock == null && domain.activePacketFormat != null)
            AirPodsProperties.controls.forEach { spec ->
                // Capability is a visibility rule (pages filter candidates), never a
                // write refusal: an unknown model still gets its packets sent.
                putAllowed("property.${spec.property}", liveReason == null, liveReason)
            }
        }
        val p = base.pair
        val hardwareStemCycle = base.domain.usesHardwareStemCycle()
        fun stemName(action: LongPressAction) = gestureName(
            if (hardwareStemCycle) LongPressAction.CYCLE_NOISE_CONTROL_MODES else action)
        val assignments = mapOf(GestureSide.LEFT to stemName(p.leftLongPress), GestureSide.RIGHT to stemName(p.rightLongPress),
            GestureSide.NOD to gestureName(p.nodAction), GestureSide.SHAKE to gestureName(p.shakeAction))
            .mapNotNull { (side, name) -> GestureAction.entries.firstOrNull { it.name == name }?.let { side to it } }.toMap()
        val next = base.copy(pendingCleanupCount = data.pendingCleanup.size,
            mainToggleIssue = mainToggleIssue?.takeIf { it.first.matches(data, domain.generation) }?.second,
            candidates = if (base.bluetoothGranted) candidateRows.orEmpty() else emptyList(),
            candidatesLoaded = base.bluetoothGranted && candidateRows != null,
            selectedCandidateId = data.selectedPair?.takeIf { it in candidates }?.let(ids::id), availability = availability,
            gestureAssignments = assignments, headSamples = (o as? AirPodsHeadSampleSource)?.headSamples,
            liveVolume = if (volume != null) o.volume else null,
            diagnostics = listOfNotNull(failure, runtime.failure, o.sanitizedDiagnostics()) + o.diagnostics.records.value.map { "${it.id} ${it.atMillis} ${it.kind} ${it.stage}" })
        val nextStamp = HostStamp.capture(data, domain.generation)
        // P5: a refresh that found nothing to show publishes nothing. The stamp is compared too: it travels
        // with the state (HostSnapshot), so a new stamp is a new snapshot even on the same screen.
        if (closed || !ingressCurrent()) return true
        if (o.store.revision != revision || o.state.value !== domain || o.runtime.value !== runtime ||
            (volume == null) != (o.volume.value == null)) return false
        val current = published.value
        if (nextStamp != current.stamp || !current.state.sameScreenAs(next)) publish(next, nextStamp)
        return true
    }

    /** The stamp must not stand between the user and Stop: a closing channel changes it by itself. */
    private suspend fun stopByUser(o: AirPodsAndroidController, captured: HostStamp?, reason: SuppressReason) {
        val result = o.stopByUser(reason, captured?.pair) { finish -> commands.withLock { finish() } }
        val denied = (result as? dev.lelonio.square.airpods.runtime.lifecycle.GateResult.Denied)?.reason
        failure = when {
            result == null || denied == dev.lelonio.square.airpods.runtime.lifecycle.GateReason.STALE_GENERATION ->
                text(R.string.airpods_host_stale)
            // Saved and in force; only the old channel is still closing.
            denied == null || denied == dev.lelonio.square.airpods.runtime.lifecycle.GateReason.CLEANUP_PENDING -> null
            else -> text(R.string.airpods_host_platform_failure)
        }
        // Diagnostics still names a close that threw, but the choice itself is saved and in force.
        val saved = denied == dev.lelonio.square.airpods.runtime.lifecycle.GateReason.CLEANUP_FAILED &&
            withContext(Dispatchers.IO) { o.store.snapshot().getOrNull()?.start?.userStop != null }
        failure?.takeUnless { saved }?.let { dropped.trySend(it) }
        refresh()
    }

    suspend fun dispatch(captured: HostStamp?, action: AirPodsUiAction, platform: (SetupAction, PairAddress?) -> Unit) {
        val o = owner ?: return
        val stop = (action as? AirPodsUiAction.Setup)?.action?.userStop
        if (stop != null && !closed && ingressCurrent()) return stopByUser(o, captured, stop)
        val refused = execute(o, captured, action, platform)
        // Switches and sliders return to the real value under the finger. A command has only this.
        if (refused != null && (action is AirPodsUiAction.Setup || action is AirPodsUiAction.SelectPair)) dropped.trySend(refused)
    }

    /** Returns why the command was not carried out, or null. */
    private suspend fun execute(o: AirPodsAndroidController, captured: HostStamp?, action: AirPodsUiAction,
        platform: (SetupAction, PairAddress?) -> Unit): String? = commands.withLock {
        suspend fun refused(reason: String): String { failure = reason; refresh(); return reason }
        if (closed || !ingressCurrent()) return@withLock null
        val data = withContext(Dispatchers.IO) { o.store.snapshot().getOrNull() }
            ?: return@withLock refused(text(R.string.airpods_host_platform_failure))
        if(captured == null || !captured.matches(data, o.state.value.generation)) return@withLock refused(text(R.string.airpods_host_stale))
        refresh() // Recheck platform, persisted gates and pending before execution.
        val latest = withContext(Dispatchers.IO) { o.store.snapshot().getOrNull() }
        if(closed || !ingressCurrent() || latest == null || !captured.matches(latest, o.state.value.generation)) {
            return@withLock refused(text(R.string.airpods_host_stale))
        }
        val s = published.value.state
        val key = if (action is AirPodsUiAction.Toggle)
            "local.${action.toggle}.${if (action.enabled) "enable" else "disable"}" else actionKey(action)
        if(key?.let { !s.allowed(it) } == true) return@withLock refused(s.availability[key]?.reason ?: text(R.string.airpods_host_requirements))
        if ((action is AirPodsUiAction.ConversationVolume ||
                action is AirPodsUiAction.Toggle && action.toggle in conversationToggles) && !s.conversationControlsEnabled()) {
            return@withLock refused(text(R.string.airpods_host_requirements))
        }
        var actionFailure: String? = null
        val accepted = when(action) {
            is AirPodsUiAction.SelectPair -> refreshes.withLock {
                ids.resolve(action.candidateId)?.takeIf { it in candidates }
            }?.let { o.selectPair(it).isSuccess } == true
            is AirPodsUiAction.Write -> if (action.property in coordinatedMainProperties) {
                val number = (action.value as? PropertyValue.Number)?.value
                val enabled = number == 1
                val problem = if ((number != 1 && number != 2) ||
                    action.generation != o.state.value.generation ||
                    !s.mainToggleAllowed(action.property, enabled)) AirPodsMainToggleFailure.UNAVAILABLE
                else coordinateMainToggle(action.property, enabled,
                    alreadyThere = o.state.value.alreadyReads(action.property, action.value),
                    saveLocal = { update ->
                        if (closed || !ingressCurrent()) false else o.configure { pair ->
                            // configure runs on IO: selection/consent can change after host admission.
                            // The store holds its transaction lock while invoking this transform.
                            val current = o.store.snapshot().getOrThrow()
                            // Avoid taking controller/ingress locks while holding the store lock.
                            check(!closed && captured.matches(current, o.state.value.generation))
                            update(pair)
                        }.isSuccess
                    },
                    send = { value ->
                        val current = o.store.snapshot().getOrNull()
                        !closed && ingressCurrent() && current != null &&
                            captured.matches(current, o.state.value.generation) &&
                            o.setProperty(action.property, value)
                    })
                mainToggleIssue = problem?.let { captured to AirPodsMainToggleIssue(action.property, it) }
                problem == null
            } else {
                val admitted = action.generation == o.state.value.generation && s.writeAllowed(action.property, action.value) && when(action.property) {
                    CommandProperty.NAME -> (action.value as? PropertyValue.Name)?.let { o.rename(it.value) } == true
                    CommandProperty.EQ -> (action.value as? PropertyValue.Eq)?.let(o::setEq) == true
                    // Hearing aid is a paired write (0x2C+0x33) owned by the repository.
                    CommandProperty.HEARING_AID -> (action.value as? PropertyValue.Number)?.let { o.setHearingAid(it.value == 1) } == true
                    else -> o.setProperty(action.property, action.value)
                }
                if (airPodsSettingsPageOf(action.property) == AirPodsSettingsPage.Main) {
                    mainToggleIssue = if (admitted) null else captured to
                        AirPodsMainToggleIssue(action.property, AirPodsMainToggleFailure.UNAVAILABLE)
                }
                admitted
            }
            is AirPodsUiAction.Toggle -> o.configure { toggleSettings(it, action.toggle, action.enabled) }.isSuccess
            is AirPodsUiAction.ConversationVolume -> action.percent in 10..85 && o.configure { it.copy(host = it.host.copy(conversationVolumePercent = action.percent)) }.isSuccess
            is AirPodsUiAction.LocalVolume -> action.percent in 0..100 && o.volume.value?.let { o.setVolume(it.maximum * action.percent / 100) } == true
            is AirPodsUiAction.PreferredMode -> action.mode in s.modes && action.mode != ListeningMode.ANC && o.configure {
                it.copy(secondMode = QuickMode.valueOf(action.mode.name)) }.isSuccess
            is AirPodsUiAction.AssignGesture -> when(action.side) {
                GestureSide.LEFT -> longAction(action.action)?.let { o.setLongPress(left = it) } == true
                GestureSide.RIGHT -> longAction(action.action)?.let { o.setLongPress(right = it) } == true
                GestureSide.NOD -> headAction(action.action)?.let { mapped -> o.configure { it.copy(nodAction = mapped) }.isSuccess } == true
                GestureSide.SHAKE -> headAction(action.action)?.let { mapped -> o.configure { it.copy(shakeAction = mapped) }.isSuccess } == true
            }
            is AirPodsUiAction.Tracking -> o.setTracking(action.enabled)
            is AirPodsUiAction.Setup -> when(action.action) {
                SetupAction.VERIFY_SELECTED -> o.beginVerification(captured.consent).let {
                    if (it is dev.lelonio.square.airpods.runtime.lifecycle.GateResult.Denied) {
                        actionFailure = admissionFailureMessage(it.reason); false
                    } else true
                }
                SetupAction.ENABLE, SetupAction.RESUME -> o.enableOrResume(captured.consent).let {
                    if (it is dev.lelonio.square.airpods.runtime.lifecycle.GateResult.Denied) {
                        actionFailure = admissionFailureMessage(it.reason); false
                    } else true
                }
                SetupAction.RETRY_CONTROLS -> o.retryControls(captured.consent).let {
                    if (it is dev.lelonio.square.airpods.runtime.lifecycle.GateResult.Denied) {
                        actionFailure = admissionFailureMessage(it.reason); false
                    } else true
                }
                // SettingsRequired is handled by the visible audioResult recovery, including the
                // deferred profile callback. It is never a receipt of a connected audio profile.
                SetupAction.CONNECT -> o.requestAudio(AudioOperation.CONNECT).let { it !is PlatformResult.Denied }
                SetupAction.DISCONNECT -> o.requestAudio(AudioOperation.DISCONNECT).let { it !is PlatformResult.Denied }
                SetupAction.DISABLE, SetupAction.STOP, SetupAction.FORGET -> false // stopByUser
                SetupAction.RETRY_CLEANUP -> {
                    val result = o.retryPendingCleanup()
                    actionFailure = cleanupFailureMessage(result)
                    actionFailure == null
                }
                SetupAction.DELETE_DIAGNOSTICS -> { o.diagnostics.clear(); true }
                SetupAction.INFORMATION -> o.requestInformation()
                SetupAction.START_DIAGNOSTICS -> {
                    if (o.diagnostics.startCollection()) o.diagnostics.record(
                        dev.lelonio.square.airpods.runtime.android.DiagnosticKind.SNAPSHOT,
                        o.state.value.stage,
                    )
                    true
                }
                SetupAction.STOP_DIAGNOSTICS -> { o.diagnostics.stopCollection(); true }
                else -> { platform(action.action, data.selectedPair); true }
            }
        }
        if (!accepted) return@withLock refused(actionFailure ?: text(R.string.airpods_host_rejected))
        failure = null
        refresh()
        null
    }

    private fun admissionFailureMessage(reason: dev.lelonio.square.airpods.runtime.lifecycle.GateReason): String {
        val label = when (reason) {
            dev.lelonio.square.airpods.runtime.lifecycle.GateReason.NOT_CONNECTED -> R.string.airpods_reason_connection
            dev.lelonio.square.airpods.runtime.lifecycle.GateReason.PERMISSION_DENIED -> R.string.airpods_reason_bluetooth_permission
            dev.lelonio.square.airpods.runtime.lifecycle.GateReason.NOT_BONDED,
            dev.lelonio.square.airpods.runtime.lifecycle.GateReason.SETUP_REQUIRED -> R.string.airpods_reason_setup
            dev.lelonio.square.airpods.runtime.lifecycle.GateReason.DISABLED -> R.string.airpods_reason_enable
            dev.lelonio.square.airpods.runtime.lifecycle.GateReason.SUPPRESSED -> R.string.airpods_reason_resume
            dev.lelonio.square.airpods.runtime.lifecycle.GateReason.STALE_GENERATION -> R.string.airpods_host_stale
            else -> R.string.airpods_host_platform_failure
        }
        return text(label)
    }

    private fun cleanupFailureMessage(result: dev.lelonio.square.airpods.runtime.lifecycle.CompanionCleanupResult): String? {
        val cause = if (result is dev.lelonio.square.airpods.runtime.lifecycle.CompanionCleanupResult.Batch)
            result.outcomes.values.firstOrNull { cleanupFailureMessage(it) != null } ?: return null
        else result
        val resource = when (cause) {
            dev.lelonio.square.airpods.runtime.lifecycle.CompanionCleanupResult.Removed,
            dev.lelonio.square.airpods.runtime.lifecycle.CompanionCleanupResult.AlreadyAbsent,
            dev.lelonio.square.airpods.runtime.lifecycle.CompanionCleanupResult.NoPending -> return null
            dev.lelonio.square.airpods.runtime.lifecycle.CompanionCleanupResult.IdentityUnresolved -> R.string.airpods_cleanup_identity
            dev.lelonio.square.airpods.runtime.lifecycle.CompanionCleanupResult.PermissionDenied -> R.string.airpods_cleanup_permission
            dev.lelonio.square.airpods.runtime.lifecycle.CompanionCleanupResult.PersistenceFailed -> R.string.airpods_cleanup_storage
            dev.lelonio.square.airpods.runtime.lifecycle.CompanionCleanupResult.StopFailed -> R.string.airpods_cleanup_stop
            else -> R.string.airpods_cleanup_platform
        }
        return text(resource)
    }
}
