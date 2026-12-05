// SPDX-License-Identifier: GPL-3.0-or-later
// The Soloist guide in three steps (S6): Square's guide (1e8b5716, 8e847e28)
// redone with the engine 4.0's first-use sheet (FluidWelcomeSheet, F8.11 and
// the steps to do of F8.72), PR #277's exact name and «could not start».
package dev.lelonio.square.ui.soloist

import android.view.View
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Devices
import com.adamglin.phosphoricons.regular.DownloadSimple
import com.adamglin.phosphoricons.regular.Key
import com.adamglin.phosphoricons.regular.LockSimple
import com.adamglin.phosphoricons.regular.UserCircle
import com.adamglin.phosphoricons.regular.WifiHigh
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeFeature
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomePage
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeSheet
import dev.lelonio.square.R
import dev.lelonio.square.playback.soloist.Soloist
import dev.lelonio.square.playback.soloist.SoloistGuide
import dev.lelonio.square.playback.soloist.SoloistGuideProblem
import dev.lelonio.square.playback.soloist.SoloistGuideState
import dev.lelonio.square.playback.soloist.SoloistRenewal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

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
 * go on (the engine's steps to do, F8.72), and each has «Later» in its own
 * content: a step can be impossible (no Premium, no other device), and the
 * sheet holds while a step is not done.
 */
@Composable
internal fun SoloistGuideSheet(visible: Boolean, onClose: () -> Unit) {
    val state = rememberSoloistGuideState(visible)
    val keyTitle = stringResource(R.string.soloist_guide_key_title)
    val downloadTitle = stringResource(R.string.soloist_guide_download_title)
    val pairTitle = stringResource(R.string.soloist_guide_pair_title)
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
    val pairBlocked = stringResource(R.string.soloist_guide_pair_blocked)
    val done = stringResource(R.string.soloist_guide_done)
    val download = stringResource(R.string.soloist_guide_download_message)

    // The same pages while the sheet leaves (the engine's rule for modal lambdas): what changes
    // is read inside the lambdas and the content, in the composition.
    val current = rememberUpdatedStateOf(state)
    val pages = remember(keyTitle) {
        listOf(
            FluidWelcomePage(
                title = keyTitle,
                icon = PhosphorIcons.Regular.Key,
                features = listOf(
                    FluidWelcomeFeature(PhosphorIcons.Regular.UserCircle, keyCreate, keyCreateText),
                    FluidWelcomeFeature(PhosphorIcons.Regular.LockSimple, keyKept, keyKeptText),
                ),
                content = { KeyStep(current.value, onClose) },
                canContinue = { current.value?.keyDone == true },
                blockedReason = keyBlocked,
            ),
            FluidWelcomePage(
                title = downloadTitle,
                icon = PhosphorIcons.Regular.DownloadSimple,
                message = download,
                content = { DownloadStep(current.value, onClose) },
                canContinue = { current.value?.downloadDone == true },
                blockedReason = downloadBlocked,
            ),
            FluidWelcomePage(
                title = pairTitle,
                icon = PhosphorIcons.Regular.Devices,
                features = listOf(
                    FluidWelcomeFeature(PhosphorIcons.Regular.WifiHigh, pairWifi, pairWifiText),
                    FluidWelcomeFeature(PhosphorIcons.Regular.Devices, pairChoose, pairChooseText),
                    FluidWelcomeFeature(PhosphorIcons.Regular.UserCircle, pairAccount, pairAccountText),
                ),
                content = { PairStep(current.value, onClose) },
                canContinue = { current.value?.pairDone == true },
                blockedReason = pairBlocked,
                actionLabel = done,
            ),
        )
    }
    FluidWelcomeSheet(visible = visible, onFinish = onClose, pages = pages)
}

/** A holder whose `value` is always the latest [value], read by lambdas made once. */
@Composable
private fun <T> rememberUpdatedStateOf(value: T): androidx.compose.runtime.State<T> {
    val holder = remember { mutableStateOf(value) }
    holder.value = value
    return holder
}

@Composable
private fun ColumnScope.KeyStep(state: SoloistGuideState?, onClose: () -> Unit) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val progress by SoloistSetup.progress.collectAsStateWithLifecycle()
    val keyError = when (progress.keySave) {
        SoloistSetup.KeySave.INVALID -> R.string.soloist_guide_key_refused
        SoloistSetup.KeySave.REFUSED -> R.string.soloist_guide_key_account_refused
        SoloistSetup.KeySave.FAILED -> R.string.soloist_guide_key_failed
        else -> null
    }
    var typed by remember { mutableStateOf("") }
    ExcludeFromAutofill()
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FluidButton(
            text = stringResource(R.string.soloist_guide_key_open_site),
            onClick = { runCatching { uri.openUri(SoloistGuide.KEY_URL) } },
            style = FluidButtonStyle.Tinted,
            fillWidth = true,
        )
        if (state?.keyDone == true && keyError == null && progress.keySave != SoloistSetup.KeySave.SAVING) {
            StatusLine(stringResource(R.string.soloist_guide_key_saved))
        }
        FluidTextField(
            value = typed,
            onValueChange = { typed = it },
            label = stringResource(R.string.soloist_guide_key_field),
            placeholder = stringResource(R.string.soloist_guide_key_placeholder),
            // The engine's secret field: dots, an eye to check it, the password keyboard
            // (no suggestions, nothing learned), a password for TalkBack.
            secret = true,
            isError = keyError != null,
            supportingText = keyError?.let { stringResource(it) },
            modifier = Modifier.fillMaxWidth(),
        )
        FluidButton(
            text = stringResource(R.string.soloist_guide_key_save),
            onClick = {
                val key = typed
                // The field is emptied at once: the key lives only in the vault from here.
                typed = ""
                SoloistSetup.saveKey(context, key)
            },
            enabled = typed.isNotBlank() && progress.keySave != SoloistSetup.KeySave.SAVING,
            fillWidth = true,
        )
        LaterButton(onClose)
    }
}

/**
 * While the key's step is on screen, the window is kept out of autofill: no
 * password manager offers or saves the Soloist key (the probe did the same
 * with `importantForAutofill` on its field). Given back when the step leaves.
 */
@Composable
private fun ExcludeFromAutofill() {
    val view = LocalView.current
    DisposableEffect(view) {
        val before = view.importantForAutofill
        view.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        onDispose { view.importantForAutofill = before }
    }
}

@Composable
private fun ColumnScope.DownloadStep(state: SoloistGuideState?, onClose: () -> Unit) {
    val context = LocalContext.current
    val progress by SoloistSetup.progress.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            state?.downloadDone == true -> {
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
            progress.downloading -> Busy(stringResource(R.string.soloist_guide_downloading))
            else -> {
                if (state?.problem == SoloistGuideProblem.DOWNLOAD_FAILED) {
                    ProblemLine(stringResource(R.string.soloist_problem_download))
                }
                FluidButton(
                    text = stringResource(
                        if (progress.downloadFailed) R.string.soloist_retry else R.string.soloist_guide_download_button,
                    ),
                    onClick = { SoloistSetup.download(context) },
                    fillWidth = true,
                )
            }
        }
        LaterButton(onClose)
    }
}

@Composable
private fun ColumnScope.PairStep(state: SoloistGuideState?, onClose: () -> Unit) {
    val context = LocalContext.current
    val status by remember { Soloist.get(context).engine.status }.collectAsStateWithLifecycle()
    val name = remember { Soloist.get(context).connectName() }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
        when {
            state?.pairDone == true -> StatusLine(stringResource(R.string.soloist_guide_paired))
            state?.problem == SoloistGuideProblem.OTHER_ACCOUNT -> {
                ProblemLine(stringResource(R.string.soloist_problem_other_account))
                FluidButton(
                    text = stringResource(R.string.soloist_forget_and_pair),
                    onClick = {
                        SoloistSetup.forget(context)
                        SoloistSetup.pair(context)
                    },
                    fillWidth = true,
                )
            }
            state?.problem == SoloistGuideProblem.NOT_STARTING -> {
                ProblemLine(stringResource(R.string.soloist_problem_not_starting))
                status.lastError?.let { ProblemDetail(it) }
                FluidButton(text = stringResource(R.string.soloist_retry), onClick = { SoloistSetup.pair(context) }, fillWidth = true)
            }
            status.pairing -> {
                Busy(stringResource(R.string.soloist_guide_pairing))
                FluidButton(
                    text = stringResource(R.string.soloist_guide_pair_cancel),
                    onClick = { SoloistSetup.cancelPairing(context) },
                    style = FluidButtonStyle.Plain,
                    fillWidth = true,
                )
            }
            else -> {
                if (state?.problem == SoloistGuideProblem.PAIRING_TIMED_OUT) {
                    ProblemLine(stringResource(R.string.soloist_problem_pairing_timed_out))
                }
                FluidButton(
                    text = stringResource(
                        if (state?.problem == SoloistGuideProblem.PAIRING_TIMED_OUT) R.string.soloist_retry
                        else R.string.soloist_guide_pair_start,
                    ),
                    onClick = { SoloistSetup.pair(context) },
                    fillWidth = true,
                )
            }
        }
        if (state?.pairDone != true) LaterButton(onClose)
    }
}

@Composable
private fun LaterButton(onClose: () -> Unit) {
    FluidButton(
        text = stringResource(R.string.soloist_guide_later),
        onClick = onClose,
        style = FluidButtonStyle.Plain,
        fillWidth = true,
    )
}

@Composable
private fun Busy(text: String) {
    Row(
        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FluidSpinner(size = 20.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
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
