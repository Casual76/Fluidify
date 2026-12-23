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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Info
import com.adamglin.phosphoricons.regular.Warning
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.lelonio.square.R
import dev.lelonio.square.airpods.*
import dev.lelonio.square.airpods.protocol.*
import dev.lelonio.square.ui.settings.SectionFrame
import dev.lelonio.square.ui.settings.ToggleRow

// ---------------------------------------------------------------------------------------------
// Main page
// ---------------------------------------------------------------------------------------------

/** Whether a control belongs on this device's pages at all. An unknown model hides nothing. */
internal fun AirPodsUiState.applies(spec: PropertySpec): Boolean = identity?.let(spec::candidate) != false

@Composable
internal fun ColumnScope.MainPage(state: AirPodsUiState, dispatch: (AirPodsUiAction) -> Unit,
    onOpen: (AirPodsSettingsPage) -> Unit) {
    val identity = state.identity
    // The device's own settings are shown while a recognised device is answering, as upstream
    // shows them only while connected. Fluidify's side of the feature is always below.
    // Groups stay composed (disabled, with their reasons) whenever the surface is
    // authorized: an unrecognized or not-yet-identified model hides nothing a priori.
    val device = identity?.takeIf { state.controlsReady }

    DeviceHeader(state)
    if (state.allowed("setup.BLUETOOTH_PERMISSION")) {
        Pane { SetupButton(state, SetupAction.BLUETOOTH_PERMISSION, R.string.airpods_feature_bluetooth_access, dispatch) }
    }
    if (state.suppressed && state.allowed("setup.RESUME")) {
        Pane { SetupButton(state, SetupAction.RESUME, R.string.airpods_ui_resume, dispatch) }
    }
    if (state.allowed("setup.RETRY_CONTROLS")) {
        Pane { SetupButton(state, SetupAction.RETRY_CONTROLS, R.string.retry, dispatch) }
    }
    AudioRequestOutcome(state, dispatch)
    if (state.surfaceAuthorized && state.domain.audioMovedElsewhere?.generation == state.domain.generation) FluidInlineMessage(
        message = stringResource(R.string.airpods_audio_moved_other_device),
        tone = FluidTone.Info,
        leading = { Icon(PhosphorIcons.Regular.Info, contentDescription = null) },
        glass = true,
        modifier = Modifier.testTag("airpods-audio-moved"),
    )
    // The gate is said once, at the top, in the tone of a warning.
    if (!state.productGatePassed) FluidInlineMessage(
        message = stringResource(R.string.airpods_ui_gate),
        title = stringResource(R.string.airpods_reason_gate),
        tone = FluidTone.Warning,
        leading = { Icon(PhosphorIcons.Regular.Warning, contentDescription = null) },
        glass = true,
        // Not a way to the setup: it is about this version of the app, and choosing a pair changes nothing (CA-12).
        modifier = Modifier.testTag("airpods-gate"),
    ) else if (state.controlsReady && identity == null) FluidInlineMessage(
        message = stringResource(R.string.airpods_reason_information),
        tone = FluidTone.Info,
        leading = { Icon(PhosphorIcons.Regular.Info, contentDescription = null) },
        glass = true,
        onClick = { onOpen(AirPodsSettingsPage.Setup) },
        modifier = Modifier.testTag("airpods-information-needed"),
    )

    MainSettingsFailure(state)
    if (state.surfaceAuthorized) DeviceGroups(state, device, dispatch, onOpen)

    // Fluidify's half: what the phone does, and what the pair needs before anything above exists.
    Pane {
        OpenRow(R.string.airpods_feature_automations_group, AirPodsSettingsPage.Automations, onOpen)
        FluidListDivider()
        // No "On"/"Off" beside this row: the bare word of an alternative between two editors
        // would be read as one of theirs.
        OpenRow(R.string.airpods_feature_setting_host_head_gestures, AirPodsSettingsPage.HeadGestures, onOpen)
        FluidListDivider()
        // Where a pair is chosen and verified, while nothing is answering: only Diagnostics led to it (F-21).
        if (!state.controlsReady) {
            OpenRow(R.string.airpods_ui_connect_setup, AirPodsSettingsPage.Setup, onOpen)
            FluidListDivider()
        }
        OpenRow(R.string.airpods_feature_diagnostics_group, AirPodsSettingsPage.Diagnostics, onOpen)
    }
    if (identity != null) {
        Pane(title = R.string.airpods_feature_device_group) {
            // Explicit information page may display identity; never include it in diagnostics.
            IdentityLine(identity)
            FluidListDivider()
            SetupButton(state, SetupAction.INFORMATION, R.string.airpods_ui_information, dispatch)
        }
    }

    var forget by remember { mutableStateOf(false) }
    FluidButton(stringResource(R.string.airpods_disconnect),
        { dispatch(AirPodsUiAction.Setup(SetupAction.DISCONNECT)) }, enabled = state.allowed("setup.DISCONNECT"),
        style = FluidButtonStyle.Tinted, fillWidth = true, modifier = Modifier.padding(top = 8.dp))
    FluidButton(stringResource(R.string.airpods_feature_forget), { forget = true }, enabled = state.allowed("setup.FORGET"),
        style = FluidButtonStyle.Destructive, fillWidth = true, modifier = Modifier.padding(top = 8.dp))
    if (forget) FluidAlert(onDismissRequest = { forget = false }, title = stringResource(R.string.airpods_feature_forget),
        message = stringResource(R.string.airpods_ui_forget_confirm), actions = listOf(
            FluidAlertAction(stringResource(R.string.airpods_ui_cancel), { forget = false }),
            FluidAlertAction(stringResource(R.string.airpods_feature_forget), { forget = false; dispatch(AirPodsUiAction.Setup(SetupAction.FORGET)) },
                FluidAlertAction.Emphasis.Destructive)))
}

/** Upstream's groups, top to bottom, for a device that is answering. */
@Composable
private fun ColumnScope.DeviceGroups(state: AirPodsUiState, identity: AirPodsIdentity?,
    dispatch: (AirPodsUiAction) -> Unit, onOpen: (AirPodsSettingsPage) -> Unit) {
    val main = remember { airPodsPageSpecs(AirPodsSettingsPage.Main) }
    // The hearing-assist companion value is written only as part of the hearing-aid pair.
    val shown = main.filter { (identity == null || it.candidate(identity)) &&
        it.property != CommandProperty.HEARING_ASSIST_CONFIG }
    fun group(properties: List<CommandProperty>) = shown.filter { it.property in properties }

    Pane {
        OpenRow(R.string.airpods_p1_name, AirPodsSettingsPage.Rename, onOpen,
            value = state.headerName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.airpods_ui_missing))
    }

    if (shown.any { it.property == CommandProperty.MODE }) {
        SectionFrame(stringResource(R.string.airpods_feature_setting_aacp_listening_mode)) {
            ModeControl(state, dispatch, "airpods-mode")
        }
    }

    if (identity?.let { AirPodsProperties.spec(CommandProperty.STEM_CONFIG)?.candidate(it) } != false) {
        Pane(title = R.string.airpods_feature_accessibility_group) {
            LongPressRow(state, GestureSide.LEFT, AirPodsSettingsPage.LongPressLeft, onOpen)
            FluidListDivider()
            LongPressRow(state, GestureSide.RIGHT, AirPodsSettingsPage.LongPressRight, onOpen)
        }
    }

    val calls = remember { airPodsPageSpecs(AirPodsSettingsPage.Calls) }.filter { identity == null || it.candidate(identity) }
    if (calls.isNotEmpty()) Pane {
        OpenRow(R.string.airpods_feature_calls_group, AirPodsSettingsPage.Calls, onOpen,
            value = effectiveNumber(state, CommandProperty.MIC_MODE)?.let {
                stringResource(when (it) {
                    1 -> R.string.airpods_c3_always_right
                    2 -> R.string.airpods_c3_always_left
                    else -> R.string.airpods_ui_automatic
                })
            })
    }

    val audio = group(airPodsMainGroups[0])
    val strength = shown.filter { it.property == CommandProperty.AUTO_ANC_STRENGTH }
    Pane(title = R.string.airpods_feature_audio_group) {
        audio.forEach { spec ->
            MainSwitchRow(state, spec, dispatch)
            FluidListDivider()
            if (spec.property == CommandProperty.CONVERSATION) {
                ConversationOptions(state, dispatch)
                FluidListDivider()
            }
        }
        strength.forEach { spec ->
            AdaptiveStrengthSlider(state, spec, dispatch)
            FluidListDivider()
        }
        OpenRow(R.string.airpods_feature_setting_device_eq, AirPodsSettingsPage.Equalizer, onOpen)
    }

    // The lone switches, in upstream's order, each group in its own pane.
    airPodsMainGroups.drop(1).forEach { properties ->
        val specs = group(properties)
        SwitchPane(specs, state, dispatch)
    }

    if (remember { airPodsPageSpecs(AirPodsSettingsPage.Controls) }.any { identity == null || it.candidate(identity) }) Pane {
        OpenRow(R.string.airpods_feature_controls_group, AirPodsSettingsPage.Controls, onOpen)
    }

    // A main-page control this page does not place by name yet is still here, after the others.
    val placed = airPodsMainGroups.flatten().toSet() + setOf(CommandProperty.MODE, CommandProperty.AUTO_ANC_STRENGTH)
    SwitchPane(shown.filterNot { it.property in placed }, state, dispatch)
}

@Composable private fun SwitchPane(specs: List<PropertySpec>, state: AirPodsUiState, dispatch: (AirPodsUiAction) -> Unit) {
    if (specs.isEmpty()) return
    Pane {
        specs.forEachIndexed { index, spec ->
            if (index > 0) FluidListDivider()
            MainSwitchRow(state, spec, dispatch)
        }
    }
}

/** The phone's side of the automations, and the two phone-side preferences the quick pane used to carry. */
@Composable internal fun ColumnScope.AutomationsPage(state: AirPodsUiState, dispatch: (AirPodsUiAction) -> Unit) {
    Pane { LocalToggleRows(state, dispatch, automationToggles - conversationToggles.toSet()) }
    Pane { PaneBlock { HostAutomationSummary(state) } }

    Pane {
        PreferredModePicker(state, dispatch, inset = true)
        FluidListDivider()
        key(state.domain.generation) {
            PhoneVolumeSlider(state, dispatch)
        }
    }
}

@Composable private fun PhoneVolumeSlider(state: AirPodsUiState, dispatch: (AirPodsUiAction) -> Unit) {
    val live = state.liveVolume
    val percent = if (live == null) state.localVolumePercent else
        live.collectAsStateWithLifecycle().value?.let { it.current * 100 / it.maximum }
    if (percent != null) {
        AirPodsLiveSlider(percent, { dispatch(AirPodsUiAction.LocalVolume(it)) },
            title = stringResource(R.string.airpods_feature_setting_host_volume),
            enabled = state.allowed("host.volume"))
    }
}

internal val conversationToggles = listOf(LocalToggle.CA_PAUSE, LocalToggle.CA_DUCK, LocalToggle.CA_RELATIVE)

internal fun AirPodsUiState.conversationControlsEnabled(): Boolean = controlsReady &&
    effectiveNumber(this, CommandProperty.CONVERSATION) == 1 && pair.host.automationsEnabled

@Composable private fun ConversationOptions(state: AirPodsUiState, dispatch: (AirPodsUiAction) -> Unit) {
    val enabled = state.conversationControlsEnabled()
    val reason = if (effectiveNumber(state, CommandProperty.CONVERSATION) == 1 && state.controlsReady) {
        R.string.airpods_reason_automations_off
    } else R.string.airpods_reason_conversation_off
    LocalToggleRows(state, dispatch, conversationToggles.take(2), parentEnabled = enabled, parentReason = reason)
    if (state.pair.host.conversationDuck) {
        FluidListDivider()
        LocalToggleRows(state, dispatch, listOf(LocalToggle.CA_RELATIVE), parentEnabled = enabled, parentReason = reason)
        FluidListDivider()
        key(state.domain.generation) {
            AirPodsLiveSlider(state.pair.host.conversationVolumePercent,
                { dispatch(AirPodsUiAction.ConversationVolume(it)) }, range = 10..85,
                title = stringResource(R.string.airpods_feature_setting_host_ca_volume),
                enabled = enabled && state.allowed("host.ca_volume"))
        }
    }
}

/** Saved choices and host prerequisites only; C6 cannot certify another app's route/effect. */
@Composable internal fun HostAutomationSummary(state: AirPodsUiState) {
    Column(Modifier.fillMaxWidth().testTag("airpods-host-summary"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.airpods_ui_host_summary), style = MaterialTheme.typography.titleSmall)
        for (toggle in listOf(LocalToggle.AUTOMATIONS, LocalToggle.BACKGROUND, LocalToggle.OTHER_APPS)) {
            val saved = state.pair.localToggleValue(toggle)
            val status = state.availability["status.$toggle"]
            val description = when {
                !saved -> stringResource(R.string.airpods_ui_saved_off)
                status?.enabled == true -> stringResource(R.string.airpods_ui_saved_ready)
                else -> stringResource(R.string.airpods_ui_saved_blocked,
                    status?.reason ?: stringResource(R.string.airpods_ui_unavailable))
            }
            val label = when (toggle) {
                LocalToggle.AUTOMATIONS -> R.string.airpods_ui_summary_media
                LocalToggle.BACKGROUND -> R.string.airpods_ui_summary_background
                else -> R.string.airpods_ui_summary_other_apps
            }
            // The mark says what is saved and whether its prerequisites hold, like the words beside
            // it. It is not a reading of an effect, and a blocked preference is not an error of the device.
            val kind = when {
                !saved -> StatusKind.Neutral
                status?.enabled == true -> StatusKind.Confirmed
                else -> StatusKind.Problem
            }
            StatusLine(stringResource(label) + ": " + description, kind,
                Modifier.testTag("airpods-host-summary-$toggle"))
        }
    }
}

/** Show the most recent write problem for this session and scope. */
@Composable internal fun MainSettingsFailure(state: AirPodsUiState) =
    SettingsPageFailure(state, AirPodsSettingsPage.Main)

@Composable internal fun SettingsPageFailure(
    state: AirPodsUiState,
    page: AirPodsSettingsPage,
    property: CommandProperty? = null,
) {
    val failedWrite = state.domain.desired.entries.filter { (candidate, desired) ->
        airPodsSettingsPageOf(candidate) == page && (property == null || candidate == property) &&
            desired.wasRequestedIn(state.domain.generation) && state.unreportedAudioSwitch(candidate) == null &&
            desired.status in setOf(DesiredStatus.FAILED, DesiredStatus.NOT_CONFIRMED, DesiredStatus.CONTRADICTED)
    }.maxByOrNull { it.value.sequence }
    val issue = state.mainToggleIssue?.takeIf {
        page == AirPodsSettingsPage.Main && (property == null || it.property == property)
    }
    val message = when (issue?.failure) {
        AirPodsMainToggleFailure.UNAVAILABLE -> R.string.airpods_ui_unavailable
        AirPodsMainToggleFailure.LOCAL_SAVE_FAILED -> R.string.airpods_c4_save_failed
        AirPodsMainToggleFailure.DEVICE_NOT_SENT -> R.string.airpods_c4_partial_save
        null -> when (failedWrite?.value?.status) {
            DesiredStatus.NOT_CONFIRMED -> R.string.airpods_state_not_confirmed
            DesiredStatus.CONTRADICTED -> R.string.airpods_state_contradicted
            DesiredStatus.FAILED -> R.string.airpods_c4_send_failed
            else -> return
        }
    }
    val failedProperty = issue?.property ?: failedWrite?.key
    val title = failedProperty?.let { AirPodsProperties.spec(it)?.catalogId }?.let(featureTitles::get)
    val tag = when {
        property != null -> "airpods-failure-$property"
        page == AirPodsSettingsPage.Main -> "airpods-main-failure"
        else -> "airpods-failure-$page"
    }
    FluidInlineMessage(
        message = stringResource(message), title = title?.let { stringResource(it) },
        tone = FluidTone.Warning, glass = true,
        modifier = Modifier.testTag(tag),
    )
}

@Composable internal fun MainSwitchRow(state: AirPodsUiState, spec: PropertySpec, dispatch: (AirPodsUiAction) -> Unit) {
    val checked = state.mainSwitchOn(spec.property)
    val canToggle = state.mainToggleAllowed(spec.property, !checked)
    val desired = state.domain.desired[spec.property]?.takeIf { it.wasRequestedIn(state.domain.generation) }
    // The current request gets priority, followed by availability and then the feature description.
    val subtitle = when {
        spec.property == CommandProperty.CONVERSATION && !state.pair.host.automationsEnabled ->
            stringResource(R.string.airpods_reason_automations_off)
        state.unreportedAudioSwitch(spec.property) != null -> stringResource(R.string.airpods_state_last_sent)
        desired?.status in setOf(DesiredStatus.QUEUED, DesiredStatus.WRITING, DesiredStatus.SENT) ->
            stringResource(R.string.airpods_state_awaiting_confirmation)
        !canToggle -> state.availability["property.${spec.property}"]?.reason ?: ""
        checked && spec.property == CommandProperty.EAR_DETECTION_CONFIG && !state.pair.host.earResume ->
            stringResource(R.string.airpods_ear_detection_pause_only)
        else -> featureDescriptions[spec.catalogId]?.let { stringResource(it) } ?: ""
    }
    ToggleRow(
        title = stringResource(featureTitles.getValue(spec.catalogId)), checked = checked,
        subtitle = subtitle,
        enabled = canToggle,
        modifier = Modifier.testTag("airpods-switch-${spec.property}"),
        onCheckedChange = { enabled ->
            if (state.mainToggleAllowed(spec.property, enabled)) dispatch(AirPodsUiAction.Write(
                state.domain.generation, spec.property, PropertyValue.Number(if (enabled) 1 else 2)))
        },
    )
}

@Composable private fun AdaptiveStrengthSlider(state: AirPodsUiState, spec: PropertySpec,
    dispatch: (AirPodsUiAction) -> Unit) {
    val value = effectiveNumber(state, spec.property) ?: return
    key(state.domain.generation) {
        AirPodsLiveSlider(
            value = value,
            title = stringResource(featureTitles.getValue(spec.catalogId)),
            modifier = Modifier.testTag("airpods-property-${spec.property}"),
            range = spec.range, debounceMs = 150L,
            enabled = state.controlsReady && state.allowed("property.${spec.property}"),
            // PropertySpec/codec own 100-x on TX and RX; the UI is always the natural 0..100.
            onSend = { value ->
                val request = PropertyValue.Number(value)
                if (state.writeAllowed(spec.property, request)) dispatch(AirPodsUiAction.Write(
                    state.domain.generation, spec.property, request))
            },
        )
    }
}
