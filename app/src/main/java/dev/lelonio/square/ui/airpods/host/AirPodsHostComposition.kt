// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.airpods.host

import android.Manifest
import android.app.Activity
import android.companion.CompanionDeviceManager
import android.content.Intent
import android.content.IntentSender
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.lelonio.square.R
import dev.lelonio.square.airpods.runtime.android.*
import dev.lelonio.square.ui.airpods.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.Flow
import dev.lelonio.square.airpods.runtime.automation.MediaVolume
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone

// Each source supplies an initial value. A refresh samples the whole host under
// its mutex, so one pending read covers every change during the previous read.
// Only screen invalidations belong here, never a command or a notice.
internal suspend fun observeAirPodsScreen(
    sources: List<Flow<*>>,
    refresh: suspend () -> Unit,
) {
    combine(sources) { Unit }.conflate().collect { refresh() }
}

// Only losing or acquiring the stream changes availability. Its numeric
// level is observed directly and only by the Automations slider.
internal fun StateFlow<MediaVolume?>.volumeAvailable() = map { it != null }.distinctUntilChanged()

// Use the publication time to identify the next deadline. If the screen
// resumes after that deadline, refresh immediately. Unrelated volume and
// diagnostic updates cannot cancel and recreate an unchanged alarm.
internal suspend fun observeBatteryExpiry(
    states: StateFlow<AirPodsUiState>,
    elapsed: () -> Long,
    refresh: suspend () -> Unit,
) {
    states.map { state ->
        var next = Long.MAX_VALUE
        for (sample in state.domain.batteries.values) {
            if (sample.generation != state.domain.generation) continue
            val expires = sample.atMs + 300_000L
            if (expires > state.nowMs && expires < next) next = expires
        }
        next
    }.distinctUntilChanged().collectLatest { next ->
        if (next != Long.MAX_VALUE) {
            delay(next - elapsed())
            refresh()
        }
    }
}

/**
 * The earbuds' host as the app holds it: one object per host, made once.
 *
 * P1 (PRESTAZIONI.md, the cause of the quick pane's stutter on the app side). This used to be a
 * value built again on every composition of [rememberAirPodsHostBinding], with the pane's open flag
 * and origin read there to build it. That function is called from the root of the app and returns a
 * value, so it cannot restart on its own: every read in it was a read of the root. Opening the pane
 * recomposed the whole of `SquareApp`, and the new object it produced every time was unequal to the
 * last, so Home, the player and the capsule could not skip either.
 *
 * Now nothing in here is read when it is made. [quickVisible] and [quickOrigin] are read by the pane
 * ([AirPodsHostQuick]) and nobody else; the state is read through [binding] by whoever draws it.
 */
@Stable
class AirPodsHostBinding internal constructor(
    val binding: AirPodsUiBinding,
    internal val host: AirPodsHost,
    private val quick: State<Boolean>,
    private val origin: State<Rect?>,
    val dismissQuick: () -> Unit,
) {
    /** A fixed snapshot, for the tests that hand in their own state. */
    internal constructor(binding: AirPodsUiBinding, host: AirPodsHost, quickVisible: Boolean,
        quickOrigin: Rect?, dismissQuick: () -> Unit) :
        this(binding, host, mutableStateOf(quickVisible), mutableStateOf(quickOrigin), dismissQuick)

    /** Whether the quick pane is open. Read it only where the pane is drawn. */
    val quickVisible: Boolean get() = quick.value
    val quickOrigin: Rect? get() = origin.value
}

/**
 * The stamp of the state that was last **drawn**, kept for the commands.
 *
 * The stamp is what makes a tap on a stale screen fail instead of acting on a pair or a consent that
 * changed under it (`AirPodsHost.dispatch`). It used to be captured in the root's composition, which
 * was right only because the root recomposed on every change. Now the root does not, so the stamp is
 * committed by this small scope, which recomposes with every published snapshot and commits after the
 * frame is applied: a tap between a refresh and the frame that shows it still carries the stamp of
 * what was on screen, exactly as before.
 *
 * The state and its stamp arrive as one value ([HostSnapshot], revisione, grave 1): the stamp is never
 * read aside, and a new stamp on the same screen is a new snapshot that reaches this scope.
 */
@Composable
private fun CommitRenderedStamp(view: State<HostSnapshot>, rendered: Array<HostStamp?>) {
    val stamp = view.value.stamp
    SideEffect { rendered[0] = stamp }
}

@Composable
fun rememberAirPodsHostBinding(
    /** Where its messages go; the root creates it before this, so it is passed rather than read. */
    notices: dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState? =
        dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState.current,
): AirPodsHostBinding {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Capture this composition's entry: retained callbacks must not read a replacement owner.
    val ingress = AirPodsIngressResolver.presentation.collectAsState(initial = null).value
    val owner = ingress?.owner ?: AirPodsAndroidRuntime.get()
    val host = remember(context.applicationContext, owner, ingress) {
        AirPodsHost(context.applicationContext, owner, functionalAuthority = ingress?.authority,
            ingressCurrent = { if (ingress != null) ingress.current() else
                AirPodsIngressResolver.resolve() === owner })
    }
    DisposableEffect(ingress, lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ ->
            ingress?.hostVisible?.invoke(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
        lifecycle.addObserver(observer)
        ingress?.hostVisible?.invoke(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        onDispose { lifecycle.removeObserver(observer); ingress?.hostVisible?.invoke(false) }
    }
    return rememberAirPodsHostBinding(host, notices)
}

/** The binding for a [host] already made: the app's, or a test's on an owner of its own. */
@Composable
internal fun rememberAirPodsHostBinding(
    host: AirPodsHost,
    notices: dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState?,
): AirPodsHostBinding {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    // Collected into one holder and never read here: see [AirPodsHostBinding]. One value, the state with
    // its stamp (HostSnapshot).
    val view = remember(host) { mutableStateOf(host.snapshot.value) }
    LaunchedEffect(host) { host.snapshot.collect { snapshot -> view.value = snapshot } }
    val rendered = remember(host) { arrayOf(host.snapshot.value.stamp) }
    CommitRenderedStamp(view, rendered)
    val quick = remember(host) { mutableStateOf(false) }
    val origin = remember(host) { mutableStateOf<Rect?>(null) }
    fun result() { scope.launch { host.permissionsChanged() } }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result() }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result() }
    val association = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result() }
    val failureText = stringResource(R.string.airpods_host_platform_failure)
    val tileText = stringResource(R.string.airpods_host_tile)
    // The app's own notices, not the system's toast (COMPONENTI.md, the seven toasts): the same card
    // every other message of the app uses, the sentence said once (no title: revisione, grave 3), and the
    // same message again in place of the one before. Outside the app's tree (no host) the toast is still there.
    fun notify(text: String, tone: FluidNotificationTone = FluidNotificationTone.Warning) {
        if (notices == null) Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        else scope.launch {
            notices.show(dev.lelonio.square.ui.AppNotices.notification(text,
                tone, group = "airpods-host:$text"))
        }
    }
    fun platform(action: SetupAction, pair: dev.lelonio.square.airpods.runtime.storage.PairAddress?) {
        runCatching {
            when(action) {
                SetupAction.NOTIFICATION_PERMISSION -> if(Build.VERSION.SDK_INT >= 33) permissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                SetupAction.CALL_PERMISSION -> permissions.launch(arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS))
                SetupAction.MEDIA_ACCESS -> settings.launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                SetupAction.BLUETOOTH_SETTINGS -> settings.launch(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                SetupAction.COMPANION_ASSOCIATION -> {
                    val owner = requireNotNull(host.owner)
                    val selected = requireNotNull(pair)
                    // At the tap, the stamp of what was drawn: see CommitRenderedStamp.
                    val captured = rendered[0]
                    owner.companionRegistry.associate(selected, object: CompanionDeviceManager.Callback() {
                        @Deprecated("Legacy CDM callback")
                        override fun onDeviceFound(chooserLauncher: IntentSender) { launchChooser(chooserLauncher) }
                        override fun onAssociationPending(intentSender: IntentSender) { launchChooser(intentSender) }
                        private fun launchChooser(sender: IntentSender) {
                            scope.launch {
                                val current = withContext(Dispatchers.IO) { owner.store.snapshot().getOrNull() }
                                if(AirPodsIngressResolver.resolve() === owner && current != null && captured?.matches(current, owner.state.value.generation) == true)
                                    association.launch(IntentSenderRequest.Builder(sender).build())
                            }
                        }
                        override fun onFailure(error: CharSequence?) { notify(failureText); result() }
                        override fun onAssociationCreated(info: android.companion.AssociationInfo) { result() }
                    }, Handler(Looper.getMainLooper()))
                }
                SetupAction.EXPORT_DIAGNOSTICS -> {
                    val owner = requireNotNull(host.owner)
                    settings.launch(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, owner.sanitizedDiagnostics() + "\n" + owner.diagnostics.export()), null))
                }
                // How it is done, not something that went wrong (G3-35).
                SetupAction.TILE_INSTRUCTIONS -> notify(tileText, FluidNotificationTone.Info)
                else -> error("UNAVAILABLE_ACTION")
            }
        }.onFailure { notify(failureText); result() }
    }
    // The commands are made once per host, so they reach this composition's launchers and words
    // through a reference that each composition brings up to date.
    val currentPlatform = rememberUpdatedState<(SetupAction, dev.lelonio.square.airpods.runtime.storage.PairAddress?) -> Unit>(::platform)
    val currentNotify = rememberUpdatedState<(String) -> Unit> { notify(it) }
    val currentFailure = rememberUpdatedState(failureText)
    val currentUnsupported = rememberUpdatedState(stringResource(R.string.airpods_model_unsupported))
    LaunchedEffect(host) { host.notices.collect { currentNotify.value(it) } }
    LaunchedEffect(host, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch {
                val owner = host.owner
                observeAirPodsScreen(listOfNotNull(
                    host.profileReady, owner?.state, owner?.runtime, owner?.audioProfile,
                    owner?.audioResult, owner?.volume?.volumeAvailable(), owner?.diagnostics?.records,
                )) { host.refresh() }
            }
            launch { host.owner?.unsupportedModels?.collect { currentNotify.value(currentUnsupported.value) } }
            // Battery freshness has one exact deadline per current sample. Head samples do not
            // reach this state; there is no global one-second refresh or graph history copy.
            launch {
                observeBatteryExpiry(host.state, android.os.SystemClock::elapsedRealtime) { host.refresh() }
            }
        }
    }
    DisposableEffect(host) { onDispose { host.close() } }
    return remember(host) {
        val binding = AirPodsUiBinding(
            derivedStateOf { view.value.state },
            // Undispatched: a Stop reaches the controller within the tap, even if the page is leaving.
            dispatch = { action -> scope.launch(start = CoroutineStart.UNDISPATCHED) {
                try { host.dispatch(rendered[0], action) { a, p -> currentPlatform.value(a, p) } }
                catch(e: CancellationException) { throw e }
                catch(_: Exception) { currentNotify.value(currentFailure.value); host.refresh() }
            } },
            openQuick = {
                dev.lelonio.square.ui.FluidifyTrace.menuOpening("airpods-quick")
                origin.value = null; quick.value = true
            },
            openQuickFrom = { rect ->
                dev.lelonio.square.ui.FluidifyTrace.menuOpening("airpods-quick")
                origin.value = rect; quick.value = true
            },
        )
        AirPodsHostBinding(binding, host, quick, origin, { quick.value = false })
    }
}

@Composable
fun AirPodsHostPage(host: AirPodsHostBinding, padding: PaddingValues, backdrop: GlassBackdropState,
    active: Boolean, onBack: () -> Unit) {
    DisposableEffect(host.host, active) {
        host.host.owner?.setSetupVisible(active)
        onDispose { host.host.owner?.setSetupVisible(false) }
    }
    // The main page and the page behind one of its rows; the back closes the inner one first.
    val requestNotice = AirPodsAccess(host, automatic = false)
    val state = host.binding.state
    val page = if (requestNotice == null) state else state.copy(
        availability = state.availability + ("setup.BLUETOOTH_PERMISSION" to UiAvailability(true)))
    AirPodsSettingsPages(page, { action ->
        // The main and diagnostic rows share the same warning, including after a denial.
        if (action == AirPodsUiAction.Setup(SetupAction.BLUETOOTH_PERMISSION))
            requestNotice?.invoke()
        else host.binding.dispatch(action)
    }, padding, backdrop, onBack,
        loadManualCandidates = host.host::refreshCandidates,
        notice = if(host.host.owner == null) stringResource(R.string.airpods_host_absent) else null)
}

/**
 * One portal in SquareApp's existing modal host; no new backdrop recorder.
 *
 * The only reader of the pane's open flag (P1): opening it recomposes this and the pane, not the app.
 */
@Composable
fun AirPodsHostQuick(host: AirPodsHostBinding, openSettings: () -> Unit) {
    dev.lelonio.square.ui.RecompositionMark("airpods-quick")
    val visible = host.quickVisible
    dev.lelonio.square.ui.MenuFirstFrame("airpods-quick", visible)
    // Keep the portal alive through its exit. A closed portal observes no headset
    // events. While open it has no volume, diagnostic log or device picker.
    val pane by remember(host) {
        derivedStateOf(object : SnapshotMutationPolicy<AirPodsUiState> {
            override fun equivalent(a: AirPodsUiState, b: AirPodsUiState) = a.sameScreenAs(b)
        }) {
            val state = if (host.quickVisible) host.binding.state else
                androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { host.binding.state }
            state.copy(localVolumePercent = null, liveVolume = null, diagnostics = emptyList(), candidates = emptyList())
        }
    }
    AirPodsQuickOverlay(pane, visible, host.dismissQuick,
        host.binding.dispatch, { host.dismissQuick(); openSettings() }, origin = { host.quickOrigin })
}

/** Only offer access automatically for a known compatible bond. Without permission
 * to read bonds, the Bluetooth access row remains the user's way in. */
@Composable
internal fun AirPodsAccess(binding: AirPodsHostBinding, automatic: Boolean = true): (() -> Unit)? {
    val host = binding.host
    val owner = host.owner ?: return null
    if (automatic && owner.isFunctionalTest) return null
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { context.getSharedPreferences("airpods_access", android.content.Context.MODE_PRIVATE) }
    var notice by remember(host) { mutableStateOf(false) }
    fun granted() = Build.VERSION.SDK_INT < 31 ||
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == android.content.pm.PackageManager.PERMISSION_GRANTED
    suspend fun refreshGranted() {
        // Results can arrive at STARTED. Onboarding has no automatic effect to
        // recover a missed grant. Wait in this host's scope and recheck access.
        lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
        if (!granted() || owner.isFunctionalTest) return host.permissionsChanged()
        owner.discover()
        host.refresh()
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) scope.launch { refreshGranted() }
    }
    if (automatic) LaunchedEffect(host, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            when {
                !prefs.getBoolean("noticeAccepted", false) -> {
                    if (!owner.accessNoticeHandled) {
                        // Unknown (Bluetooth off, permission missing or query failed)
                        // leaves the decision open for the next resume.
                        val compatible = if (granted()) owner.hasCompatibleBond() else null
                        if (compatible != null && !owner.accessNoticeHandled && granted() &&
                            !prefs.getBoolean("noticeAccepted", false)) {
                            owner.accessNoticeHandled = true
                            notice = compatible
                        }
                    }
                }
                granted() -> refreshGranted()
                prefs.getBoolean("asked", false) -> host.permissionsChanged()
            }
        }
    }
    fun dismiss() {
        notice = false
    }
    val title = stringResource(R.string.airpods_feature_title)
    val message = stringResource(R.string.airpods_feature_exclusive_summary)
    val cancel = stringResource(R.string.cancel)
    val proceed = stringResource(R.string.batch_continue)
    FluidAlert(item = Unit.takeIf { notice }, onDismissRequest = ::dismiss, title = { title },
        message = { message }, actions = {
            listOf(FluidAlertAction(cancel, ::dismiss), FluidAlertAction(proceed, {
                if (notice && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    notice = false
                    if (!owner.isFunctionalTest) {
                        prefs.edit().remove("dismissed").putBoolean("noticeAccepted", true).putBoolean("asked", true).apply()
                    }
                    if (!granted()) launcher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                    else scope.launch { refreshGranted() }
                }
            }, FluidAlertAction.Emphasis.Preferred))
        })
    if (automatic || (owner.isFunctionalTest && granted())) return null
    return {
        owner.accessNoticeHandled = true
        notice = true
    }
}
