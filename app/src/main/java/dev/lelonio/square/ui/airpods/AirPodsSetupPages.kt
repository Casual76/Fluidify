// SPDX-License-Identifier: GPL-3.0-or-later
//
// The three AirPods surfaces, in LibrePods' shape and on Fluidify's facts.
//
// Structure taken from LibrePods, Copyright (C) 2025 LibrePods contributors, GPL-3.0-or-later,
// pinned at 89356c08cea3db0b6b54792d9329d09a87cc85fa
// (android/app/src/main/java/me/kavishdevar/librepods/presentation/):
//   screens/AirPodsSettingsScreen.kt     the main page: pictures and charge, name, listening mode,
//                                        press and hold, calls, audio, connection, the lone
//                                        switches, about, and what closes the page
//   screens/PressAndHoldSettingsScreen.kt  the page behind Left and Right
//   components/PressAndHoldSettings.kt, AudioSettings.kt, ConnectionSettings.kt  the groups
// The pictures, the charge rings and the mode selector are ported in AirPodsBattery.kt and
// AirPodsNoiseControl.kt, which say line by line what was kept.
//
// What is Fluidify's: the theme, the Engine's rows, switches, sheet and page host, and the binding.
// Nothing here reads a socket or decides an authority; a surface only turns the host's state into
// rows and turns a touch into an AirPodsUiAction. Selection uses the repository's effective
// value; observation, local intent and display defaults remain separate in that model.
package dev.lelonio.square.ui.airpods

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.lelonio.square.R
import dev.lelonio.square.airpods.*
import dev.lelonio.square.airpods.protocol.*
import dev.lelonio.square.ui.settings.AskFirst
import dev.lelonio.square.ui.settings.LeavesArrow
import dev.lelonio.square.ui.settings.SettingsNote
import dev.lelonio.square.ui.settings.UnavailableAlpha

@Composable internal fun ColumnScope.SetupPage(state: AirPodsUiState, dispatch: (AirPodsUiAction) -> Unit) {
    StatusLine(stringResource(state.connectionSummary()), state.connectionKind(),
        style = MaterialTheme.typography.bodyMedium)
    if (state.allowed("setup.RETRY_CONTROLS")) {
        Pane { SetupButton(state, SetupAction.RETRY_CONTROLS, R.string.retry, dispatch) }
    }
    // Before the pair is chosen, not under it: it is what choosing one means.
    SettingsNote(stringResource(R.string.airpods_feature_exclusive_summary),
        modifier = Modifier.testTag("airpods-exclusive-notice"))
    Pane {
        PaneTitle(R.string.wf_i03_choose_pair,
            Modifier.padding(start = PaneInset, top = 12.dp, end = PaneInset, bottom = 2.dp))
        Text(stringResource(R.string.wf_i03_verify_pair_note), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = PaneInset, end = PaneInset, bottom = 8.dp)
                .testTag("airpods-identity-note"))
        // Only with the permission is an empty list a fact about the phone.
        if (state.candidatesLoaded && state.candidates.isEmpty() && state.bluetoothGranted) Text(
            stringResource(R.string.airpods_feature_no_candidates), style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = PaneInset, end = PaneInset, bottom = 12.dp))
        state.candidates.forEach { candidate ->
            FluidListDivider()
            FluidChoiceRow(candidate.displayName, selected = candidate.id == state.selectedCandidateId,
                onSelect = { dispatch(AirPodsUiAction.SelectPair(candidate.id)) },
                modifier = Modifier.testTag("airpods-candidate-${candidate.id}"))
        }
        SetupRows(state, dispatch,
            SetupAction.BLUETOOTH_PERMISSION to R.string.airpods_feature_bluetooth_access,
            SetupAction.VERIFY_SELECTED to R.string.airpods_ui_verify,
            SetupAction.ENABLE to R.string.airpods_ui_enable,
            SetupAction.DISABLE to R.string.airpods_ui_disable,
            SetupAction.STOP to R.string.airpods_ui_stop,
            SetupAction.RESUME to R.string.airpods_ui_resume)
        if (state.pendingCleanupCount > 0) {
            FluidListDivider()
            Text(stringResource(R.string.airpods_cleanup_pending, state.pendingCleanupCount),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = PaneInset, top = 12.dp, end = PaneInset))
            SetupButton(state, SetupAction.RETRY_CLEANUP, R.string.airpods_cleanup_retry, dispatch)
        }
    }

    Pane(title = R.string.airpods_feature_service_group) {
        SetupRows(state, dispatch,
            SetupAction.NOTIFICATION_PERMISSION to R.string.airpods_ui_notifications,
            SetupAction.MEDIA_ACCESS to R.string.airpods_feature_media_access,
            SetupAction.COMPANION_ASSOCIATION to R.string.airpods_feature_companion_setup,
            leadingDivider = false)
        if (state.audioResult?.presentation()?.offerSettings != true) {
            FluidListDivider()
            SetupButton(state, SetupAction.BLUETOOTH_SETTINGS, R.string.airpods_feature_open_bluetooth, dispatch)
        }
    }
    AudioRequestOutcome(state, dispatch)
    Pane(footnote = stringResource(R.string.airpods_audio_explanation) + "\n\n" + stringResource(R.string.airpods_ui_tile)) {
        SetupRows(state, dispatch,
            SetupAction.CONNECT to R.string.airpods_audio_connect,
            SetupAction.DISCONNECT to R.string.airpods_audio_disconnect,
            SetupAction.TILE_INSTRUCTIONS to R.string.airpods_feature_setting_extra_qs,
            leadingDivider = false)
    }
}

/** An Android request outcome, shown beside the controls that asked for it. */
@Composable internal fun AudioRequestOutcome(state: AirPodsUiState, dispatch: (AirPodsUiAction) -> Unit) {
    val outcome = state.audioResult?.presentation() ?: return
    Pane {
        PaneBlock {
            StatusLine(stringResource(outcome.message), outcome.kind,
                modifier = Modifier.testTag("airpods-audio-outcome"))
        }
        if (outcome.offerSettings) {
            FluidListDivider()
            // The same words and the same arrow as in the group above (M-5).
            SetupButton(state, SetupAction.BLUETOOTH_SETTINGS, R.string.airpods_feature_open_bluetooth, dispatch,
                tag = "airpods-audio-settings")
        }
    }
}

@Composable internal fun ColumnScope.DiagnosticsPage(state: AirPodsUiState, dispatch: (AirPodsUiAction) -> Unit,
    onOpen: (AirPodsSettingsPage) -> Unit) {
    Pane {
        if (state.diagnostics.isNotEmpty()) {
            PaneBlock(spacing = 2.dp) {
                state.diagnostics.forEach {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            FluidListDivider()
        }
        SetupRows(state, dispatch,
            SetupAction.START_DIAGNOSTICS to R.string.airpods_ui_collect,
            SetupAction.STOP_DIAGNOSTICS to R.string.airpods_ui_collect_stop,
            SetupAction.EXPORT_DIAGNOSTICS to R.string.airpods_ui_export,
            SetupAction.DELETE_DIAGNOSTICS to R.string.airpods_ui_delete,
            leadingDivider = false, onOpenSetup = { onOpen(AirPodsSettingsPage.Setup) })
    }
    HeadTrackingDiagnostics(state, dispatch)
    Pane { OpenRow(R.string.airpods_ui_connect_setup, AirPodsSettingsPage.Setup, onOpen) }
}
@Composable private fun SetupRows(s: AirPodsUiState, dispatch: (AirPodsUiAction) -> Unit,
    vararg rows: Pair<SetupAction, Int>, leadingDivider: Boolean = true, onOpenSetup: (() -> Unit)? = null) {
    rows.forEachIndexed { index, row ->
        if (leadingDivider || index > 0) FluidListDivider()
        SetupButton(s, row.first, row.second, dispatch, onOpenSetup)
    }
}

/** Actions that leave for a system screen have the arrow that says so; the others act where they stand. */
private val leavingActions = setOf(SetupAction.BLUETOOTH_PERMISSION, SetupAction.NOTIFICATION_PERMISSION,
    SetupAction.CALL_PERMISSION, SetupAction.MEDIA_ACCESS, SetupAction.COMPANION_ASSOCIATION,
    SetupAction.BLUETOOTH_SETTINGS, SetupAction.EXPORT_DIAGNOSTICS)

/**
 * [onOpenSetup] is the way to the page where a pair is chosen and verified, on the pages that are not it: a
 * row that asks for one of the two takes there, instead of leaving it to be found (F-21).
 */
@Composable internal fun SetupButton(s: AirPodsUiState, action: SetupAction, label: Int, dispatch: (AirPodsUiAction) -> Unit,
    onOpenSetup: (() -> Unit)? = null, tag: String = "airpods-setup-$action") {
    val allowed = s.allowed("setup.$action")
    val scheme = MaterialTheme.colorScheme
    // What is lost and what stays, for the two that cannot be put back.
    val question = when (action) {
        SetupAction.DELETE_DIAGNOSTICS -> R.string.settings_airpods_delete_question to R.string.settings_airpods_delete_what
        SetupAction.FORGET -> R.string.airpods_feature_forget to R.string.airpods_ui_forget_confirm
        else -> null
    }
    // An available action is written in the accent, like every action of the settings, and in red when it cannot
    // be put back; a blocked one steps back as every row that is off does, and leaves the row to its reason.
    val ink = when {
        !allowed -> scheme.onSurface.copy(alpha = UnavailableAlpha)
        question != null -> scheme.error
        else -> dev.lelonio.square.ui.actionAccent(word = true)
    }
    var asking by remember { mutableStateOf(false) }
    val leaves = action in leavingActions
    val toSetup = onOpenSetup?.takeIf { !allowed && s.availability["setup.$action"]?.reason in listOf(
        stringResource(R.string.airpods_reason_selection), stringResource(R.string.airpods_reason_setup)) }
    FluidListRow(AnnotatedString(stringResource(label), SpanStyle(color = ink,
        fontWeight = if (allowed) androidx.compose.ui.text.font.FontWeight.SemiBold else null)), if (allowed) ""
        else s.availability["setup.$action"]?.reason ?: stringResource(R.string.airpods_ui_unavailable),
        modifier = Modifier.testTag(tag),
        badge = if (allowed && leaves) ({ LeavesArrow() }) else null,
        disclosure = toSetup != null,
        onClick = if (allowed) ({ if (question != null) asking = true else dispatch(AirPodsUiAction.Setup(action)) }) else toSetup)
    // What cannot be had again asks first, like every other row in red (G3-22).
    if (question != null) AskFirst(asking, { asking = false }, stringResource(question.first), stringResource(question.second),
        stringResource(label)) { dispatch(AirPodsUiAction.Setup(action)) }
}
