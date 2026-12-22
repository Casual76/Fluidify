// SPDX-License-Identifier: GPL-3.0-or-later

package dev.lelonio.square.ui.airpods



import dev.lelonio.square.airpods.*
import dev.lelonio.square.airpods.runtime.android.ControlChannelRecovery
import dev.lelonio.square.airpods.runtime.android.platform.PlatformResult

import dev.lelonio.square.airpods.protocol.*

import dev.lelonio.square.airpods.runtime.storage.*



/** Host must supply current facts, never infer setup from a Bluetooth display name. */

data class AirPodsUiState(

    val domain: AirPodsState = AirPodsState(),

    val pair: PairSettings = PairSettings(),

    val enabled: Boolean = false,

    val suppressed: Boolean = false,

    val profileConnected: Boolean = false,

    val bluetoothGranted: Boolean = false,

    val productGatePassed: Boolean = false,

    val conformanceMatches: Boolean = false,

    val nowMs: Long = 0,

    val candidates: List<PairCandidate> = emptyList(),
    val candidatesLoaded: Boolean = false,

    val selectedCandidateId: String? = null,

    val availability: Map<String, UiAvailability> = emptyMap(),

    val localVolumePercent: Int? = null,

    val headHistory: List<HeadSample> = emptyList(),

    val gestureAssignments: Map<GestureSide, GestureAction> = emptyMap(),

    /** Sanitized by owner; do not supply addresses, serials, raw packets or notification text. */

    val diagnostics: List<String> = emptyList(),

    val pendingCleanupCount: Int = 0,

    val functionalAuthority: dev.lelonio.square.airpods.runtime.android.AirPodsFunctionalUiAuthority? = null,

    val controlRecovery: ControlChannelRecovery = ControlChannelRecovery.NONE,

    val callAccess: CallGestureAccess = CallGestureAccess(),

    /** An Android request outcome, never proof that the audio profile changed. */
    val audioResult: PlatformResult? = null,

    /** Collected only inside the tracking graph, never by the global host projection. */
    val headSamples: kotlinx.coroutines.flow.StateFlow<Received<HeadSample>?>? = null,

    /** Local transaction/admission failure, never a missing firmware acknowledgement. */
    val mainToggleIssue: AirPodsMainToggleIssue? = null,

    /** Present only while this host has a phone volume. Fixed previews use localVolumePercent. */
    val liveVolume: kotlinx.coroutines.flow.StateFlow<dev.lelonio.square.airpods.runtime.automation.MediaVolume?>? = null,

) {

    // A previous build still identifies this pair. The host withholds controls while
    // the new session waits for fresh verification after an Android update.
    val verified get() = pair.verification != null

    val testAuthorized get() = functionalAuthority?.permits(domain.generation) == true

    val surfaceAuthorized get() = (verified && productGatePassed) || testAuthorized

    // The A2DP profile state never gates AACP surfaces: battery samples and controls
    // live on the control channel, which is independent of the audio profile.
    val homeVisible get() = surfaceAuthorized && enabled && !suppressed && bluetoothGranted

    val playerVisible get() = surfaceAuthorized && enabled && !suppressed && bluetoothGranted

    val controlsReady get() = homeVisible && domain.stage == AacpStage.SUBSCRIBED

    val identity get() = domain.identityReceived?.takeIf { it.generation == domain.generation }?.value

    val modes get() = identity?.modes.orEmpty().filter { mode ->

        mode != ListeningMode.OFF || (domain.propertyEffective(CommandProperty.ALLOW_OFF_OPTION)?.value as? PropertyValue.Number)?.value != 2

    }

    val preferredMode get() = when(pair.secondMode) {

        QuickMode.OFF -> ListeningMode.OFF

        QuickMode.ADAPTIVE -> ListeningMode.ADAPTIVE

        QuickMode.TRANSPARENCY -> ListeningMode.TRANSPARENCY

        else -> if(ListeningMode.ADAPTIVE in modes) ListeningMode.ADAPTIVE else ListeningMode.TRANSPARENCY

    }.takeIf { it in modes }

    val currentMode get() = if (controlsReady) (domain.propertyEffective(CommandProperty.MODE)?.value as? PropertyValue.Number)
        ?.let { value -> ListeningMode.entries.firstOrNull { it.wire == value.value && it in modes } } else null

    val effectiveName get() = (domain.propertyEffective(CommandProperty.NAME)?.value as? PropertyValue.Name)?.value

    /** Last valid reading for this pair; never evidence of current charging. */
    val lastKnownCasePercent get() = domain.cachedValues.casePercent

    val quickTarget get() = (if(currentMode == ListeningMode.ANC) preferredMode else ListeningMode.ANC)

        ?.takeIf { controlsReady && it in modes }

    fun allowed(id: String) = availability[id]?.enabled == true

    fun writeAllowed(property: CommandProperty, value: PropertyValue) = controlsReady &&

        domain.canAttemptWrite(property, value)

}

/** Both effective Android grants are required by AndroidOrdinaryCallPort. */
data class CallGestureAccess(val readPhoneState: Boolean = false, val answerPhoneCalls: Boolean = false) {
    val granted get() = readPhoneState && answerPhoneCalls
}

data class PairCandidate(val id: String, val displayName: String, val identityHint: String)

data class UiAvailability(val enabled: Boolean, val reason: String? = null)

/**
 * What the screens are handed to draw the earbuds and act on them.
 *
 * P1 (PRESTAZIONI.md): one object for the life of the host, with the state read **where it is drawn**.
 * It used to be a data class made again on every composition of the app's root, holding the state
 * itself: the root had to read the state to build it, so every refresh of the earbuds and every
 * opening of the quick pane recomposed the whole app, and a new object every time meant that
 * nothing it was handed to (Home, the player, the capsule) could skip. Now [state] is read through
 * [stateSource] by whoever reads [state] — the capsule, the pane, a settings page — and only they
 * wake when it changes.
 */
@androidx.compose.runtime.Stable
class AirPodsUiBinding(
    private val stateSource: androidx.compose.runtime.State<AirPodsUiState>,
    val dispatch: (AirPodsUiAction) -> Unit,
    val openQuick: () -> Unit,
    val openQuickFrom: ((androidx.compose.ui.geometry.Rect) -> Unit)? = null,
) {
    /** A fixed state: for the tests and the screenshots, which hand in one snapshot. */
    constructor(
        state: AirPodsUiState,
        dispatch: (AirPodsUiAction) -> Unit,
        openQuick: () -> Unit,
        openQuickFrom: ((androidx.compose.ui.geometry.Rect) -> Unit)? = null,
    ) : this(androidx.compose.runtime.mutableStateOf(state), dispatch, openQuick, openQuickFrom)

    /** Read in the caller's scope: the reader, not the holder, recomposes when it changes. */
    val state: AirPodsUiState get() = stateSource.value

    // The title bars only choose a slot. Volume, diagnostic and charge changes
    // must not rebuild them. The capsule also has its own, narrower read.
    private val home = androidx.compose.runtime.derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy()) {
        state.homeVisible
    }
    private val player = androidx.compose.runtime.derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy()) {
        state.playerVisible
    }
    // A temporary test permit has a clock and can expire without a snapshot write.
    private val testSession = androidx.compose.runtime.derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy()) {
        state.functionalAuthority != null
    }
    internal val homeVisible get() = if (testSession.value) state.homeVisible else home.value
    internal val playerVisible get() = if (testSession.value) state.playerVisible else player.value
    private val charge = androidx.compose.runtime.derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy()) {
        state.capsuleState()
    }
    internal val capsule get() = if (testSession.value) state.capsuleState() else charge.value
}

private fun AirPodsUiState.capsuleState(): AirPodsCapsuleState {
    val case = capsuleCase()
    return AirPodsCapsuleState(artworkChoice(), homeVisible, testAuthorized, capsuleBatteryReading(),
        case?.percent, case?.live != false)
}
/** The pane's own reading of the case, which also knows the saved one. Only of connected earbuds. */
private fun AirPodsUiState.capsuleCase(): CaseBatteryReading? = caseBatteryReading()?.takeIf { homeVisible }

internal data class AirPodsCapsuleState(
    val choice: AirPodsArtworkChoice,
    val homeVisible: Boolean,
    val testAuthorized: Boolean,
    val reading: CapsuleBatteryReading?,
    val casePercent: Int?,
    val caseLive: Boolean = true,
)

enum class LocalToggle { AUTOMATIONS, OTHER_APPS, BACKGROUND, EAR_PAUSE, EAR_RESUME, CA_DUCK, CA_PAUSE, CA_RELATIVE, HEAD_GESTURES, ALTERNATE_PACKETS, DISCONNECT_UNWORN }

internal fun PairSettings.localToggleValue(toggle: LocalToggle): Boolean = when (toggle) {
    LocalToggle.AUTOMATIONS -> host.automationsEnabled
    LocalToggle.OTHER_APPS -> host.otherAppsEnabled
    LocalToggle.BACKGROUND -> host.fluidifyBackgroundEnabled
    LocalToggle.EAR_PAUSE -> host.earPause
    LocalToggle.EAR_RESUME -> host.earResume
    LocalToggle.CA_DUCK -> host.conversationDuck
    LocalToggle.CA_PAUSE -> host.conversationPause
    LocalToggle.CA_RELATIVE -> host.conversationRelative
    LocalToggle.HEAD_GESTURES -> host.headGestures
    LocalToggle.ALTERNATE_PACKETS -> headPacketAlternate
    LocalToggle.DISCONNECT_UNWORN -> host.disconnectUnworn
}

enum class GestureSide { LEFT, RIGHT, NOD, SHAKE }

enum class GestureAction { NONE, PLAY_PAUSE, NEXT, PREVIOUS, NOISE_CONTROL, DIGITAL_ASSISTANT }

enum class SetupAction { CALL_PERMISSION, BLUETOOTH_PERMISSION, NOTIFICATION_PERMISSION, MEDIA_ACCESS, COMPANION_ASSOCIATION, VERIFY_SELECTED, ENABLE, DISABLE, STOP, RESUME, RETRY_CONTROLS, FORGET, RETRY_CLEANUP, CONNECT, DISCONNECT, BLUETOOTH_SETTINGS, TILE_INSTRUCTIONS, INFORMATION, EXPORT_DIAGNOSTICS, DELETE_DIAGNOSTICS, START_DIAGNOSTICS, STOP_DIAGNOSTICS }

sealed interface AirPodsUiAction {

    data class Write(val generation: Long, val property: CommandProperty, val value: PropertyValue): AirPodsUiAction

    data class SelectPair(val candidateId: String): AirPodsUiAction

    data class Setup(val action: SetupAction): AirPodsUiAction

    data class Toggle(val toggle: LocalToggle, val enabled: Boolean): AirPodsUiAction

    data class ConversationVolume(val percent: Int): AirPodsUiAction

    data class LocalVolume(val percent: Int): AirPodsUiAction

    data class PreferredMode(val mode: ListeningMode): AirPodsUiAction

    data class AssignGesture(val side: GestureSide, val action: GestureAction): AirPodsUiAction

    data class Tracking(val enabled: Boolean): AirPodsUiAction

}

fun mapAirPodsUiState(domain: AirPodsState, data: AirPodsRuntimeData, profileConnected: Boolean,

    bluetoothGranted: Boolean, productGatePassed: Boolean, conformanceBuild: String, nowMs: Long,
    selectedPairValues: AirPodsPairValues? = null): AirPodsUiState {

    val pair = data.pairs[data.selectedPair] ?: PairSettings()

    // An old transport can remain the repository's last state after selection changes.
    val scoped = if (domain.sessionPair == data.selectedPair) domain else {
        val cached = selectedPairValues ?: AirPodsPairValues()
        AirPodsState(generation = domain.generation, cachedValues = cached,
            desired = cached.restoredChoices(domain.generation))
    }

    return AirPodsUiState(scoped, pair, data.start.enabled, data.start.suppressUntilExplicitResume,

        profileConnected, bluetoothGranted, productGatePassed,

        pair.verification?.conformanceBuild == conformanceBuild, nowMs)

}

/** Deterministic fit policy: preserve mark, avatar and friends; capsule disappears before overlap. */

fun airPodsHeaderFits(availablePx: Float, markPx: Float, trailingPx: Float, capsulePx: Float, collapse: Float, gapPx: Float = 16f): Boolean =

    availablePx.isFinite() && markPx.isFinite() && trailingPx.isFinite() &&
        capsulePx.isFinite() && collapse.isFinite() && gapPx.isFinite() &&
        capsulePx > 0f && gapPx >= 0f && collapse >= 0f && collapse < 0.08f &&
        availablePx >= markPx + trailingPx + capsulePx + gapPx



/** UI policy mirrors only actions supported by the active upstream Android paths. */

internal fun gestureOptions(side: GestureSide): List<GestureAction> = when (side) {

    GestureSide.LEFT, GestureSide.RIGHT -> listOf(GestureAction.NOISE_CONTROL, GestureAction.DIGITAL_ASSISTANT)

    GestureSide.NOD, GestureSide.SHAKE -> listOf(GestureAction.NONE, GestureAction.PLAY_PAUSE, GestureAction.NEXT, GestureAction.PREVIOUS)

}

internal fun AirPodsUiState.freshBattery(component: Int): BatteryValue? =

    domain.liveBattery(component, nowMs)?.takeIf { homeVisible }?.let { value ->
        // The last battery packet may still describe the case after insertion.
        // Ear packets identify primary/secondary, not physical sides. Only a
        // newer BOTH reading rules out charging for either individual earbud.
        val ears = domain.ears?.takeIf { it.generation == domain.generation }
        val battery = domain.batteries[component]
        if (component != BatteryCase && (value.status == 1 || value.status == 5) &&
            ears?.value?.normalized == EarState.BOTH && battery != null && ears.atMs > battery.atMs)
            value.copy(status = 2) else value
    }

/** A reading as the phone shows it: past five minutes without news the last percentage stays,
 * marked as not updated and with no charging state (Alessio, 21/12). */
internal data class BatteryReading(val value: BatteryValue, val live: Boolean)

internal fun AirPodsUiState.batteryReading(component: Int): BatteryReading? {
    freshBattery(component)?.let { return BatteryReading(it, live = true) }
    return domain.staleBattery(component, nowMs)?.takeIf { homeVisible }
        ?.let { BatteryReading(BatteryValue(it, status = 2), live = false) }
}

/**
 * P5 (PRESTAZIONI.md): [next] draws exactly what this state draws.
 *
 * Every refresh stamps the state with the time ([AirPodsUiState.nowMs]), so two refreshes that found
 * nothing new still made two unequal states, and each one woke whatever reads the earbuds — at a
 * random moment, an opening pane's animation included. The clock is read by one thing only, the
 * freshness of a battery reading ([freshBattery]), so a new state that differs only in the time and
 * leaves every reading as fresh or as stale as it was is the same screen.
 */
internal fun AirPodsUiState.sameScreenAs(next: AirPodsUiState): Boolean {
    if (next.nowMs != nowMs && next.copy(nowMs = nowMs) != this) return false
    if (next.nowMs == nowMs) return next == this
    return domain.batteries.keys.all { component ->
        (domain.liveBattery(component, nowMs) == null) == (domain.liveBattery(component, next.nowMs) == null)
    }
}


/** Generic charge represents the earbuds only: what they say now, else what they last said. Case
 * charge always has an explicit label. */
internal data class CapsuleBatteryReading(val percent: Int, val component: Int? = null, val live: Boolean = true)
internal fun AirPodsUiState.capsuleBatteryReading(): CapsuleBatteryReading? {
    val left = batteryReading(BatteryLeft)
    val right = batteryReading(BatteryRight)
    fun earbuds(live: Boolean): CapsuleBatteryReading? {
        val l = left?.takeIf { it.live == live }?.value?.percent
        val r = right?.takeIf { it.live == live }?.value?.percent
        return when {
            l != null && r != null -> CapsuleBatteryReading(minOf(l, r), live = live)
            l != null -> CapsuleBatteryReading(l, BatteryLeft, live)
            r != null -> CapsuleBatteryReading(r, BatteryRight, live)
            else -> null
        }
    }
    return earbuds(live = true) ?: earbuds(live = false)
        ?: capsuleCase()?.let { CapsuleBatteryReading(it.percent, BatteryCase, it.live) }
}
