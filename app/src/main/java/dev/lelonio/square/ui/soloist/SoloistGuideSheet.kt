// SPDX-License-Identifier: GPL-3.0-or-later
// The Soloist guide in three steps (S6): Square's guide (1e8b5716, 8e847e28)
// redone with the engine 4.0's first-use sheet (FluidWelcomeSheet, F8.11 and
// the steps to do of F8.72), PR #277's exact name and «could not start».
package dev.lelonio.square.ui.soloist

import android.view.View
import android.view.ViewStructure
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.ArrowUpRight
import com.adamglin.phosphoricons.regular.Devices
import com.adamglin.phosphoricons.regular.DownloadSimple
import com.adamglin.phosphoricons.regular.Key
import com.adamglin.phosphoricons.regular.LockSimple
import com.adamglin.phosphoricons.regular.UserCircle
import com.adamglin.phosphoricons.regular.WifiHigh
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.FluidTextFieldErrorStyle
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeFeature
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomePage
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeSheet
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.FluidDropletActionButton
import dev.antigravity.fluidengine.ui.fluid.fluidSweepOrigin
import dev.lelonio.square.R
import dev.lelonio.square.playback.soloist.Soloist
import dev.lelonio.square.playback.soloist.SoloistGuide
import dev.lelonio.square.playback.soloist.SoloistGuideProblem
import dev.lelonio.square.playback.soloist.SoloistGuideState
import dev.lelonio.square.playback.soloist.SoloistPairPhase
import dev.lelonio.square.playback.soloist.SoloistRenewal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.CompositionLocalProvider
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeContent
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasIsGlass
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeDefaults
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.MutableState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape

/**
 * The guide as a state that follows the engine: read again at every change
 * of Soloist's status, of the guide's own progress, and once a second while a
 * step is under way (the key, read from the vault, has no flow of its own).
 */
@Composable
internal fun rememberSoloistGuideState(active: Boolean): SoloistGuideState? {
    val context = LocalContext.current
    val progress by SoloistSetup.progress.collectAsStateWithLifecycle()
    val state by produceState<SoloistGuideState?>(null, active, progress) {
        if (!active) return@produceState
        val soloist = withContext(Dispatchers.IO) { Soloist.get(context) }
        while (true) {
            value = withContext(Dispatchers.IO) { runCatching { SoloistGuide.state(SoloistSetup.guideFacts(context)) }.getOrNull() }
            // Soloist's status changes many times a second while it plays; a second is plenty here.
            delay(1_000)
            if (!soloist.engine.status.value.running && value?.complete == true) delay(4_000)
        }
    }
    return state
}

/**
 * The three steps: the key, the download, the pairing. Each must be done to
 * go on (the engine's steps to do, F8.72), and until they all are there is
 * «Later» under the guide's button: a step can be impossible (no Premium, no
 * other device).
 */
@Composable
internal fun SoloistGuideSheet(
    visible: Boolean,
    onClose: () -> Unit,
    state: SoloistGuideState? = rememberSoloistGuideState(visible),
) {
    val keyTitle = stringResource(R.string.soloist_guide_key_title)
    val downloadTitle = stringResource(R.string.soloist_guide_download_title)
    // Once the PC has connected it, the step no longer asks to connect (Alessio, 14/12): its title
    // says so, the how-to rows go, and the reason under the held button is the one left.
    val connected = state?.pairPhase?.connected == true
    val pairTitle = stringResource(if (connected) R.string.soloist_guide_pair_title_connected else R.string.soloist_guide_pair_title)
    val keyCreate = stringResource(R.string.soloist_guide_key_create)
    val keyCreateText = stringResource(R.string.soloist_guide_key_create_text)
    val keyKept = stringResource(R.string.soloist_guide_key_kept)
    val keyKeptText = stringResource(R.string.soloist_guide_key_kept_text)
    val pairWifi = stringResource(R.string.soloist_guide_pair_wifi)
    val pairWifiText = stringResource(R.string.soloist_guide_pair_wifi_text)
    val pairChoose = stringResource(R.string.soloist_guide_pair_choose)
    val pairChooseText = stringResource(R.string.soloist_guide_pair_choose_text)
    val pairAccount = stringResource(R.string.soloist_guide_pair_account)
    val pairAccountText = stringResource(R.string.soloist_guide_pair_account_text)
    val keyBlocked = stringResource(R.string.soloist_guide_key_blocked)
    val downloadBlocked = stringResource(R.string.soloist_guide_download_blocked)
    val pairBlocked = stringResource(if (connected) R.string.soloist_guide_pair_blocked_connected else R.string.soloist_guide_pair_blocked)
    val done = stringResource(R.string.soloist_guide_done)
    val download = stringResource(R.string.soloist_guide_download_message)

    // The key as it is being written. Here and not in the step, because until it is saved the sheet stays where it is:
    // a finger that went down a little took the key with it (M-4). Only «Later» leaves it, and says so.
    val typed = remember { mutableStateOf("") }
    val unsaved = typed.value.isNotBlank()
    LaunchedEffect(visible) { if (!visible) typed.value = "" }

    // The same pages while the sheet leaves (the engine's rule for modal lambdas): what changes
    // is read inside the lambdas and the content, in the composition.
    val current = rememberUpdatedStateOf(state)
    val markActed = rememberSoloistReadyTracker(visible, state?.complete)
    // On a phone on its side the foot and the picture had taken the whole sheet: there the step starts from its title,
    // and «Later» stands in the corner at the top.
    val low = LocalConfiguration.current.screenHeightDp < 480
    val pages = remember(keyTitle, pairTitle, pairBlocked, connected, low) {
        listOf(
            FluidWelcomePage(
                title = keyTitle,
                icon = PhosphorIcons.Regular.Key.takeUnless { low },
                features = listOf(
                    FluidWelcomeFeature(PhosphorIcons.Regular.UserCircle, keyCreate, keyCreateText),
                    FluidWelcomeFeature(PhosphorIcons.Regular.LockSimple, keyKept, keyKeptText),
                ),
                content = { KeyStep(current.value, typed, markActed) },
                canContinue = { current.value?.keyDone == true },
                blockedReason = keyBlocked,
            ),
            FluidWelcomePage(
                title = downloadTitle,
                icon = PhosphorIcons.Regular.DownloadSimple.takeUnless { low },
                message = download,
                content = { DownloadStep(current.value, markActed) },
                canContinue = { current.value?.downloadDone == true },
                blockedReason = downloadBlocked,
            ),
            FluidWelcomePage(
                title = pairTitle,
                icon = PhosphorIcons.Regular.Devices.takeUnless { low },
                features = if (connected) {
                    emptyList()
                } else {
                    listOf(
                        FluidWelcomeFeature(PhosphorIcons.Regular.WifiHigh, pairWifi, pairWifiText),
                        FluidWelcomeFeature(PhosphorIcons.Regular.Devices, pairChoose, pairChooseText),
                        FluidWelcomeFeature(PhosphorIcons.Regular.UserCircle, pairAccount, pairAccountText),
                    )
                },
                content = { PairStep(current.value, markActed) },
                canContinue = { current.value?.pairDone == true },
                blockedReason = pairBlocked,
                actionLabel = done,
            ),
        )
    }
    // `FluidWelcomeSheet` with «Later» in its foot. In the step's own content it was under the fold on a tablet on
    // its side and at the largest sizes (G3b-19), and there the engine holds the sheet: no other way out was in sight.
    // Pulled down, or with Back on the first step, the guide is left for later too, unless a key is being written.
    FluidGlassSheet(
        visible = visible,
        onDismissRequest = { if (!unsaved) onClose() },
        detents = setOf(FluidSheetDetent.Large),
        dragIndicator = false,
        paneTitle = pages.first().title,
    ) {
        // A sheet as tall as the window is opaque: nothing under it to be seen through (engine M-164).
        CompositionLocalProvider(LocalFluidCanvasBackdrop provides null, LocalFluidCanvasIsGlass provides false) {
            val later = current.value?.complete != true
            Box(Modifier.fillMaxWidth().weight(1f).holdsSheet(unsaved)) {
                FluidWelcomeContent(
                    pages = pages,
                    onFinish = onClose,
                    modifier = Modifier.fillMaxSize()
                        .then(if (later && !low) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier),
                )
                // On a ground of its own: what scrolls goes under it, and its big button is of the same colour (B-3).
                if (later && low) Later(onClose, Modifier.align(Alignment.TopEnd).padding(8.dp).background(
                    lerp(dev.lelonio.square.ui.theme.pageFloor, MaterialTheme.colorScheme.onSurface, 0.16f), FluidCapsuleShape))
            }
            // Into the space the engine leaves under its button, which is for the edge of the sheet and not for this.
            if (later && !low) Later(onClose, Modifier.align(Alignment.CenterHorizontally).navigationBarsPadding()
                .layout { measurable, constraints ->
                    val button = measurable.measure(constraints)
                    val up = (FluidWelcomeDefaults.FooterBottomPadding - 4.dp).roundToPx()
                    layout(button.width, button.height - up) { button.place(0, -up) }
                })
        }
    }
}

@Composable
private fun Later(onClick: () -> Unit, modifier: Modifier) = FluidButton(
    text = stringResource(R.string.soloist_guide_later), onClick = onClick, style = FluidButtonStyle.Plain, modifier = modifier)

/**
 * While [held] the sheet does not follow the finger. The engine has this for its own guide only (`held`, internal),
 * so what it would take is taken here first: the drag, and what a list at its top leaves over.
 */
@Composable
private fun Modifier.holdsSheet(held: Boolean): Modifier {
    val now = rememberUpdatedStateOf(held)
    val rest = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
                if (now.value && available.y > 0f) Offset(0f, available.y) else Offset.Zero
            override suspend fun onPostFling(consumed: Velocity, available: Velocity) =
                if (now.value) available else Velocity.Zero
        }
    }
    return nestedScroll(rest).draggable(rememberDraggableState { }, Orientation.Vertical, enabled = held)
}

/** A holder whose `value` is always the latest [value], read by lambdas made once. */
@Composable
private fun <T> rememberUpdatedStateOf(value: T): androidx.compose.runtime.State<T> {
    val holder = remember { mutableStateOf(value) }
    holder.value = value
    return holder
}

/**
 * Whether a person pressed one of the steps' buttons in this run of the guide, and what follows from
 * it: the confirmation at the end answers a press, never a setup found complete on opening.
 *
 * Every reading of the guide while it is open goes to [SoloistReady.onGuideRead]. Closing the guide
 * («Later», Back, the end) forgets the press, so a setup completed while the guide is shut, or found
 * complete when it opens again, is marked without a show.
 *
 * @param complete the guide's last reading, null until there is one.
 * @return what the steps' buttons call when pressed.
 */
@Composable
internal fun rememberSoloistReadyTracker(visible: Boolean, complete: Boolean?): () -> Unit {
    val acted = rememberSaveable { mutableStateOf(false) }
    val appContext = LocalContext.current.applicationContext
    LaunchedEffect(visible) { if (!visible) acted.value = false }
    LaunchedEffect(visible, complete, acted.value) {
        if (visible && complete != null) SoloistReady.onGuideRead(appContext, complete, acted.value)
    }
    return remember { { acted.value = true } }
}

@Composable
private fun ColumnScope.KeyStep(state: SoloistGuideState?, typedKey: MutableState<String>, onActed: () -> Unit) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val progress by SoloistSetup.progress.collectAsStateWithLifecycle()
    val keyError = when (progress.keySave) {
        SoloistSetup.KeySave.INVALID -> R.string.soloist_guide_key_refused
        SoloistSetup.KeySave.REFUSED -> R.string.soloist_guide_key_account_refused
        SoloistSetup.KeySave.FAILED -> R.string.soloist_guide_key_failed
        else -> null
    }
    var typed by typedKey
    val autofill = LocalAutofillManager.current
    DisposableEffect(autofill) { onDispose { autofill?.cancel() } }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SoloistKeySiteButton(
            prominent = state?.keyDone != true && typed.isBlank(),
            onClick = { runCatching { uri.openUri(SoloistGuide.KEY_URL) } },
        )
        if (state?.keyDone == true && keyError == null && progress.keySave != SoloistSetup.KeySave.SAVING) {
            StatusLine(stringResource(R.string.soloist_guide_key_saved))
        }
        SoloistKeyEntry(value = typed, onValueChange = { typed = it }, error = keyError)
        FluidButton(
            text = stringResource(R.string.soloist_guide_key_save),
            // The wave of the final confirmation leaves from here when the key is what completed it.
            modifier = Modifier.fluidSweepOrigin(key = SoloistReady.SWEEP_KEY),
            onClick = {
                autofill?.cancel()
                val key = typed
                onActed()
                // The field is emptied at once: the key lives only in the vault from here.
                typed = ""
                SoloistSetup.saveKey(context, key)
            },
            enabled = typed.isNotBlank() && progress.keySave != SoloistSetup.KeySave.SAVING,
            // One filled button at a time: the site's until a key is typed, then this one.
            style = if (typed.isNotBlank()) FluidButtonStyle.Filled else FluidButtonStyle.Tinted,
            fillWidth = true,
        )
    }
}

/**
 * The key's own button to Spotify's site (Alessio, 14/12: he had not seen the
 * one before). The engine's button, filled while it is the step's next thing
 * to do (no key yet, nothing typed), with the arrow the app gives every link
 * that leaves it and the address under it, so where it goes is said before
 * the tap.
 */
@Composable
internal fun SoloistKeySiteButton(prominent: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FluidButton(
            text = stringResource(R.string.soloist_guide_key_open_site),
            onClick = onClick,
            style = if (prominent) FluidButtonStyle.Filled else FluidButtonStyle.Tinted,
            fillWidth = true,
            leading = { Icon(PhosphorIcons.Regular.ArrowUpRight, contentDescription = null, modifier = Modifier.size(16.dp)) },
            modifier = Modifier.testTag(SOLOIST_KEY_SITE_TAG),
        )
        Text(
            SoloistGuide.KEY_URL.removePrefix("https://"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * AndroidComposeView always reports IMPORTANT_FOR_AUTOFILL_YES. Give only the key its own
 * host, outside the guide's virtual form. Even a service requesting unimportant views gets
 * no structure for this subtree. The engine's field still handles selection, paste and masking.
 */
@Composable
internal fun SoloistKeyEntry(value: String, onValueChange: (String) -> Unit, @StringRes error: Int?) {
    val parent = rememberCompositionContext()
    val field by rememberUpdatedStateOf<@Composable () -> Unit> {
        SoloistKeyField(value, onValueChange, error)
    }
    AndroidView(
        modifier = Modifier.fillMaxWidth(),
        factory = { context ->
            object : AbstractComposeView(context) {
                init {
                    setParentCompositionContext(parent)
                    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                    isSaveEnabled = false
                }

                override fun dispatchProvideAutofillStructure(structure: ViewStructure, flags: Int) = Unit

                @Composable
                override fun Content() = field()
            }
        },
    )
}

@Composable
private fun ColumnScope.DownloadStep(state: SoloistGuideState?, onActed: () -> Unit) {
    val context = LocalContext.current
    val progress by SoloistSetup.progress.collectAsStateWithLifecycle()
    // Seen at work while this step was on screen: the droplet then stays, to show how it ended.
    // A download found already done on arriving at the step is said in words only, as before.
    var sawWorking by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(progress.downloading) { if (progress.downloading) sawWorking = true }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val done = state?.downloadDone == true
        if (!done && !progress.downloading && state?.problem == SoloistGuideProblem.DOWNLOAD_FAILED) {
            ProblemLine(stringResource(R.string.soloist_problem_download))
        }
        if (!done || sawWorking) {
            SoloistDownloadAction(
                done = done,
                downloading = progress.downloading,
                failed = progress.downloadFailed,
                share = progress.downloaded,
                onClick = {
                    onActed()
                    SoloistSetup.download(context)
                },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
        if (done) {
            val build = remember(state) { runCatching { Soloist.get(context).store.read().current }.getOrNull() }
            val days = build?.let { SoloistRenewal.daysLeft(System.currentTimeMillis(), it.expiry()) }
            StatusLine(
                if (days != null) {
                    pluralStringResource(R.plurals.soloist_guide_downloaded_days, days, build.sha256.take(12), days)
                } else {
                    stringResource(R.string.soloist_guide_downloaded)
                },
            )
        }
    }
}

/**
 * The key's field: the engine's secret field (dots, an eye to check it, the password keyboard with
 * no suggestions and nothing learned, a password for TalkBack), with the exact reason the key was
 * not taken under it, there until the next key is saved, in the engine's error pill. Since engine
 * R38 (FY-64) the pill wraps as far as the sentence needs, so the whole instruction is read even at
 * 200% on a phone (`SaltoNarrowPhoneTest`).
 */
@Composable
internal fun SoloistKeyField(
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes error: Int?,
    modifier: Modifier = Modifier,
) {
    FluidTextField(
        value = value,
        onValueChange = onValueChange,
        label = stringResource(R.string.soloist_guide_key_field),
        placeholder = stringResource(R.string.soloist_guide_key_placeholder),
        secret = true,
        isError = error != null,
        supportingText = error?.let { stringResource(it) },
        errorStyle = FluidTextFieldErrorStyle.Pill,
        modifier = modifier.fillMaxWidth().testTag(SOLOIST_KEY_FIELD_TAG),
    )
}

/**
 * One button through the whole download (Salto Estetico, F8.143): «Download» at rest, the droplet
 * melting into the capsule with a ring while it works, the tick once done, and «Retry», the droplet
 * apart again, after a failure. While it works and once done it takes no tap, and TalkBack says so.
 */
@Composable
internal fun SoloistDownloadAction(
    done: Boolean,
    downloading: Boolean,
    failed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** How much has arrived, 0 to 1; null while it is not known: the ring then only turns. */
    share: Float? = null,
) {
    // One state for the whole download: the ring reads the share while it draws.
    val arrived = rememberUpdatedStateOf(share)
    val known = share != null
    val action = remember(done, downloading, failed, known) {
        soloistDownloadAction(done, downloading, failed, if (known) ({ arrived.value ?: 0f }) else null)
    }
    val accent = dev.lelonio.square.ui.actionAccent(word = false)
    FluidDropletActionButton(
        // The guide's own words: since engine R38 (FY-61) the droplet's label wraps and the capsule
        // grows, so at 200% on a phone nothing is cut (SaltoNarrowPhoneTest).
        label = stringResource(R.string.soloist_guide_download_button),
        state = action,
        onClick = onClick,
        // By fives: a new word every quarter of a megabyte would never stand still.
        pendingLabel = stringResource(R.string.salto_soloist_downloading) +
            if (share != null) " " + stringResource(R.string.airpods_feature_percent, (share * 20).toInt() * 5) else "",
        successLabel = stringResource(R.string.salto_soloist_downloaded),
        errorLabel = stringResource(R.string.soloist_retry),
        icon = PhosphorIcons.Regular.DownloadSimple,
        // Filled, as the pairing's: the main button of two steps one after the other (G3-24).
        style = dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle.Filled(
            accent, dev.lelonio.square.ui.settings.settingsInk(accent)),
        modifier = modifier
            .fluidSweepOrigin(key = SoloistReady.SWEEP_DOWNLOAD)
            .testTag(SOLOIST_DOWNLOAD_ACTION_TAG),
    )
}

/**
 * One button through the whole pairing (Salto Estetico, F8.143): «Connect», the droplet melted in
 * while Soloist waits for the Spotify app, the tick once connected, «Retry» after «does not start»
 * or a timeout. The wave of the final confirmation leaves from here.
 */
@Composable
internal fun SoloistPairAction(
    done: Boolean,
    pairing: Boolean,
    problem: SoloistGuideProblem?,
    phase: SoloistPairPhase = SoloistPairPhase.NOT_CONNECTED,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = dev.lelonio.square.ui.actionAccent(word = false)
    FluidDropletActionButton(
        // The guide's own words (R38, FY-61); «connect» only at rest, which is only
        // before any connection (14/12).
        label = stringResource(R.string.soloist_guide_pair_start),
        state = soloistPairAction(done, pairing, problem, phase),
        onClick = onClick,
        pendingLabel = stringResource(soloistPairPendingLabel(phase)),
        successLabel = stringResource(R.string.salto_soloist_connected),
        errorLabel = stringResource(R.string.soloist_retry),
        // The droplet and the label share one click action. The arrow belongs
        // to the main action and carries no separate device-picker affordance.
        style = dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle.Filled(
            accent, dev.lelonio.square.ui.settings.settingsInk(accent)),
        modifier = modifier
            .fluidSweepOrigin(key = SoloistReady.SWEEP_PAIR)
            .testTag(SOLOIST_PAIR_ACTION_TAG),
    )
}

/** The download as the droplet's state, from the facts the guide already has. Pure. */
internal fun soloistDownloadAction(done: Boolean, downloading: Boolean, failed: Boolean,
    share: (() -> Float)? = null): FluidActionState = when {
    done -> FluidActionState.Succeeded
    downloading -> FluidActionState.Working(share)
    failed -> FluidActionState.Failed
    else -> FluidActionState.Idle
}

/**
 * The pairing as the droplet's state. «Does not start» wins over a pairing still said to be under
 * way, as it did in the guide's branches before; a timed-out pairing is a failure to retry. Pure.
 */
internal fun soloistPairAction(
    done: Boolean,
    pairing: Boolean,
    problem: SoloistGuideProblem?,
    phase: SoloistPairPhase = SoloistPairPhase.NOT_CONNECTED,
): FluidActionState = when {
    // A connected step is never at rest: at rest the droplet says «Connect» (14/12).
    done || phase == SoloistPairPhase.READY -> FluidActionState.Succeeded
    problem == SoloistGuideProblem.NOT_STARTING || problem == SoloistGuideProblem.NO_CONTROL ||
        phase == SoloistPairPhase.CONNECTED_UNREACHABLE -> FluidActionState.Failed
    pairing || phase == SoloistPairPhase.CONNECTED_NO_CHANNEL -> FluidActionState.Working()
    problem == SoloistGuideProblem.PAIRING_TIMED_OUT -> FluidActionState.Failed
    else -> FluidActionState.Idle
}

/**
 * Whether the droplet was seen at work, so that it stays to show the tick: a pairing under way,
 * or (connected) Fluidify starting Soloist, as after the guide opened again (review of 14/12). Pure.
 */
internal fun soloistPairSawWorking(pairing: Boolean, phase: SoloistPairPhase): Boolean =
    pairing || phase == SoloistPairPhase.CONNECTED_NO_CHANNEL

/**
 * Whether the step offers «Forget and connect again» under the droplet: connected but not reached,
 * or connected and Soloist does not start (review of 14/12: there it had only «Retry»). Another
 * account has its own, filled button. Pure.
 */
internal fun soloistPairOffersForget(done: Boolean, problem: SoloistGuideProblem?, phase: SoloistPairPhase): Boolean =
    !done && (problem == SoloistGuideProblem.NO_CONTROL || problem == SoloistGuideProblem.NOT_STARTING && phase.connected)

/** What the droplet says while it works: waiting for the PC, or (connected) starting Soloist. Pure. */
@StringRes
internal fun soloistPairPendingLabel(phase: SoloistPairPhase): Int =
    if (phase.connected) R.string.salto_soloist_starting else R.string.salto_soloist_waiting_pc

/** What the step says under the droplet, as things are (14/12); null when the droplet or a problem says it. Pure. */
@StringRes
internal fun soloistPairStatusText(phase: SoloistPairPhase, problem: SoloistGuideProblem?): Int? = when {
    problem != null && problem != SoloistGuideProblem.PAIRING_TIMED_OUT -> null
    phase == SoloistPairPhase.READY -> R.string.soloist_guide_paired
    phase == SoloistPairPhase.WAITING_FOR_PC -> R.string.soloist_guide_pairing
    phase == SoloistPairPhase.CONNECTED_NO_CHANNEL -> R.string.soloist_guide_pair_channel
    else -> null
}

@Composable
private fun ColumnScope.PairStep(state: SoloistGuideState?, onActed: () -> Unit) {
    val context = LocalContext.current
    val status by remember { Soloist.get(context).engine.status }.collectAsStateWithLifecycle()
    val name = remember { Soloist.get(context).connectName() }
    // Seen at work while this step was on screen: the droplet then stays, to show the tick.
    var sawWorking by rememberSaveable { mutableStateOf(false) }
    val phase = state?.pairPhase ?: SoloistPairPhase.NOT_CONNECTED
    LaunchedEffect(status.pairing, phase) { if (soloistPairSawWorking(status.pairing, phase)) sawWorking = true }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!phase.connected) {
            // The name, exactly: the one to pick among the devices in the Spotify app (#261).
            Text(
                stringResource(R.string.soloist_guide_pair_name_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        val done = state?.pairDone == true
        val problem = state?.problem
        if (!done && problem == SoloistGuideProblem.OTHER_ACCOUNT) {
            // Not a retry but another action (forget, then pair): it keeps its own button.
            ProblemLine(stringResource(R.string.soloist_problem_other_account))
            ForgetAndPairButton(onActed, FluidButtonStyle.Filled)
        } else {
            val notStarting = !done && problem == SoloistGuideProblem.NOT_STARTING
            val noControl = !done && problem == SoloistGuideProblem.NO_CONTROL
            val timedOut = !done && !status.pairing && problem == SoloistGuideProblem.PAIRING_TIMED_OUT
            if (noControl) {
                // Connected, and kept: «Retry» starts Soloist again; only «Forget» drops the session.
                ProblemLine(stringResource(R.string.soloist_problem_no_control))
                status.lastError?.let { ProblemDetail(it) }
            }
            if (notStarting) {
                ProblemLine(stringResource(R.string.soloist_problem_not_starting))
                status.lastError?.let { ProblemDetail(it) }
            }
            if (timedOut) ProblemLine(stringResource(R.string.soloist_problem_pairing_timed_out))
            val onLocalNetwork by rememberSoloistLocalNetwork()
            val noNetwork = !done && !phase.connected && !onLocalNetwork
            if (noNetwork) {
                // Nothing on another network can find Soloist: first the Wi-Fi, then the pairing (G3-13). Also when it
                // goes away with the pairing under way, which then waited for nothing; it goes on when it is back.
                StatusText(stringResource(R.string.settings_soloist_no_wifi))
                FluidButton(
                    text = stringResource(R.string.settings_soloist_open_wifi),
                    onClick = { SoloistLocalNetwork.openWifi(context) },
                    style = FluidButtonStyle.Filled,
                    fillWidth = true,
                    leading = { Icon(PhosphorIcons.Regular.WifiHigh, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
            } else if (!done || sawWorking) {
                SoloistPairAction(
                    done = done,
                    pairing = status.pairing,
                    problem = problem,
                    phase = phase,
                    onClick = {
                        onActed()
                        // Connected already: Soloist again, never a new pairing (that would forget the session).
                        if (phase.connected) SoloistSetup.retry(context) else SoloistSetup.pair(context)
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
            if (!noNetwork) soloistPairStatusText(phase, problem.takeIf { notStarting || noControl })?.let { StatusText(stringResource(it)) }
            if (phase == SoloistPairPhase.WAITING_FOR_PC && status.pairing && !notStarting && !done) {
                FluidButton(
                    text = stringResource(R.string.soloist_guide_pair_cancel),
                    onClick = { SoloistSetup.cancelPairing(context) },
                    style = FluidButtonStyle.Plain,
                    fillWidth = true,
                )
            }
            if (soloistPairOffersForget(done, problem, phase)) ForgetAndPairButton(onActed, FluidButtonStyle.Plain)
        }
    }
}

/** «Forget and connect again»: the session goes, and a new pairing starts. */
@Composable
private fun ForgetAndPairButton(onActed: () -> Unit, style: FluidButtonStyle) {
    val context = LocalContext.current
    FluidButton(
        text = stringResource(R.string.soloist_forget_and_pair),
        modifier = Modifier.fluidSweepOrigin(key = SoloistReady.SWEEP_FORGET),
        onClick = {
            onActed()
            SoloistSetup.forgetAndPair(context)
        },
        style = style,
        fillWidth = true,
    )
}

@Composable
private fun StatusText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun StatusLine(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
internal fun ProblemLine(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
    )
}

@Composable
internal fun ProblemDetail(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3)
}

/**
 * Where the guide lives: over the settings, opened when Soloist is switched on
 * in the Lab with something left to do, and by the Soloist page.
 */
@Composable
internal fun SoloistGuideHost() {
    val context = LocalContext.current
    val requested by SoloistSetup.guideRequested.collectAsStateWithLifecycle()
    val choice by dev.lelonio.square.playback.soloist.SoloistSwitch.state.collectAsStateWithLifecycle()
    var wasWanted by remember { mutableStateOf(choice.wanted) }
    LaunchedEffect(choice.wanted) {
        val wanted = choice.wanted
        val before = wasWanted
        wasWanted = wanted
        if (!before && wanted && dev.lelonio.square.playback.soloist.SoloistRuntime.packaged) {
            val state = withContext(Dispatchers.IO) {
                runCatching { SoloistGuide.state(SoloistSetup.guideFacts(context)) }.getOrNull()
            }
            if (state != null && SoloistGuide.opensOnSwitch(before, wanted, state)) SoloistSetup.openGuide()
        }
        if (!wanted) SoloistSetup.closeGuide()
    }
    SoloistGuideSheet(visible = requested && choice.wanted, onClose = SoloistSetup::closeGuide)
}

internal const val SOLOIST_KEY_FIELD_TAG = "soloist-key-field"
internal const val SOLOIST_DOWNLOAD_ACTION_TAG = "soloist-download-action"
internal const val SOLOIST_PAIR_ACTION_TAG = "soloist-pair-action"
internal const val SOLOIST_KEY_SITE_TAG = "soloist-key-site"
