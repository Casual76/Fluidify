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
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.GearSix
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.lelonio.square.R
import dev.lelonio.square.airpods.*
import dev.lelonio.square.airpods.protocol.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

// Quick pane
// ---------------------------------------------------------------------------------------------

/**
 * The pictures with their charge, the mode selector, one switch, and the way to everything else.
 *
 * The quick-mode preference, the automation preferences and the phone's volume are settings, and
 * are on the settings pages; nothing here summarises them.
 */
@Composable
fun AirPodsQuickOverlay(state: AirPodsUiState, visible: Boolean, onDismiss: () -> Unit,
    dispatch: (AirPodsUiAction) -> Unit, onOpenSettings: () -> Unit, origin: () -> Rect? = { null }) {
    FluidGlassModalPortal(visible = visible, onDismissRequest = onDismiss, origin = origin,
        paneTitle = stringResource(R.string.airpods_ui_quick)) {
        // On a phone on its side the charge stands beside the modes, and the two of them need the width there is.
        FluidSheetScaffold(title = deviceTitle(state), maxWidth = if (phoneOnItsSide()) 720.dp else 560.dp,
            contentPadding = if (phoneOnItsSide()) PaddingValues(horizontal = 20.dp, vertical = 6.dp)
                else FluidSheetScaffoldDefaults.ContentPadding,
            insetBottom = true,
            actions = {
                // Tinted, not filled: the accent of this pane belongs to the mode that is on.
                FluidButton(stringResource(R.string.airpods_ui_full), { onDismiss(); onOpenSettings() },
                    style = FluidButtonStyle.Tinted, fillWidth = true,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("airpods-all-settings"),
                    leading = { Icon(PhosphorIcons.Regular.GearSix, contentDescription = null) })
            }) { AirPodsQuickContent(state, dispatch) }
    }
}

@Composable
private fun phoneOnItsSide(): Boolean = LocalConfiguration.current.let { it.screenHeightDp < 480 && it.screenWidthDp > it.screenHeightDp }

/** What the quick pane holds between its title and its one button. */
@Composable
internal fun AirPodsQuickContent(state: AirPodsUiState, dispatch: (AirPodsUiAction) -> Unit) {
    // The modes are what the pane is opened for, and they were under the fold on a phone on its side and with large
    // text (G3-46): there the pictures give up their room, and on its side the charge stands beside the modes.
    val window = LocalConfiguration.current
    val onItsSide = phoneOnItsSide()
    val room = window.screenHeightDp / LocalDensity.current.fontScale
    val large = LocalDensity.current.fontScale >= 1.3f
    val pictures = when {
        // There the words need all there is: the charge stays, in figures (M-2).
        onItsSide && large -> 0.dp
        onItsSide || room < 400 -> 40.dp
        room < 560 -> 56.dp
        room < 720 -> 100.dp
        else -> Dp.Unspecified
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!onItsSide) AirPodsBatteryView(state, pictureMax = pictures)
        AudioRequestOutcome(state, dispatch)
        // Only when there is something to explain: a ready session is already told by the
        // charge and the thumb on the selector.
        val status = @Composable {
            StatusLine(stringResource(state.connectionSummary()), state.connectionKind(),
                style = MaterialTheme.typography.bodyMedium)
        }
        if (!state.controlsReady) {
            // On its side it stands over the pictures: a line of its own pushed the names of the modes out of sight.
            if (!onItsSide) status()
            // Where the capsule can be seen without a connection (the player), asking for one is here.
            if (!state.profileConnected && state.allowed("setup.CONNECT")) FluidListGroup(glass = false) {
                SetupButton(state, SetupAction.CONNECT, R.string.airpods_feature_connect, dispatch)
            }
        }
        if (onItsSide) Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!state.controlsReady) status()
                AirPodsBatteryView(state, pictureMax = pictures)
            }
            if (state.modes.isNotEmpty()) QuickModes(state, dispatch, Modifier.weight(if (large) 2.3f else 1.6f), tight = true)
        } else if (state.modes.isNotEmpty()) QuickModes(state, dispatch)
        val conversation = AirPodsProperties.spec(CommandProperty.CONVERSATION)
        if (conversation != null && state.identity?.let(conversation::candidate) == true) {
            FluidListGroup(glass = false) { MainSwitchRow(state, conversation, dispatch) }
            SettingsPageFailure(state, AirPodsSettingsPage.Main, property = conversation.property)
        }
    }
}

@Composable
private fun QuickModes(state: AirPodsUiState, dispatch: (AirPodsUiAction) -> Unit, modifier: Modifier = Modifier,
    tight: Boolean = false) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ModeControl(state, dispatch, "airpods-quick-MODE", tight = tight)
        SettingsPageFailure(state, AirPodsSettingsPage.Main, property = CommandProperty.MODE)
    }
}

/** Both selectors share the current RX or local write queue. */
@Composable internal fun ModeControl(s: AirPodsUiState, dispatch: (AirPodsUiAction) -> Unit, tagPrefix: String,
    modifier: Modifier = Modifier, tight: Boolean = false) {
    // Selection follows an admitted request like upstream (the device corrects it
    // by RX, and NOT_CONFIRMED expiry rolls it back); a request the device has not
    // yet reported back is ringed as awaiting instead of posing as settled fact.
    val known = s.domain.requestedOrObserved(CommandProperty.MODE) as? PropertyValue.Number
    val effective = s.modes.firstOrNull { s.controlsReady && it.wire == known?.value }
    val request = s.domain.desired[CommandProperty.MODE]?.takeIf {
        it.wasRequestedIn(s.domain.generation) &&
            it.status in setOf(DesiredStatus.QUEUED, DesiredStatus.WRITING, DesiredStatus.SENT)
    }
    // A retry can match the previous RX, which still cannot confirm this request.
    val awaiting = effective?.takeIf { (request?.requested as? PropertyValue.Number)?.value == it.wire }
    key(s.domain.generation) {
        AirPodsNoiseControl(
            modes = s.modes,
            effective = effective,
            onRequest = { mode ->
                val value = PropertyValue.Number(mode.wire)
                // Re-tapping the current mode re-sends it, like upstream: it is the
                // user's manual retry when a previous write went nowhere.
                if (s.writeAllowed(CommandProperty.MODE, value)) ({
                    dispatch(AirPodsUiAction.Write(s.domain.generation, CommandProperty.MODE, value))
                }) else null
            },
            tagPrefix = tagPrefix,
            modifier = modifier,
            awaiting = awaiting,
            tight = tight,
        )
    }
}

@Composable internal fun PreferredModePicker(s: AirPodsUiState, dispatch: (AirPodsUiAction) -> Unit, inset: Boolean) {
    val options = s.modes.filter { it != ListeningMode.ANC }.map { mode ->
        FluidContextAction(modeLabel(mode.wire), selected = s.preferredMode == mode) { dispatch(AirPodsUiAction.PreferredMode(mode)) }
    }
    val menu = rememberFluidContextMenu(actions = { options })
    MenuRow(
        label = stringResource(R.string.airpods_ui_quick_preference),
        value = s.preferredMode?.let { modeLabel(it.wire) } ?: stringResource(R.string.airpods_ui_missing),
        enabled = s.allowed("local.preferredMode") && options.isNotEmpty(),
        onClick = { menu.open() },
        modifier = Modifier.testTag("airpods-preferred-mode").fluidContextMenuAnchor(menu),
        note = if (inset) stringResource(R.string.airpods_ui_local_note) else null,
        inset = inset,
    )
    AvailabilityReason(s, "local.preferredMode",
        if (inset) Modifier.padding(start = PaneInset, end = PaneInset, bottom = 12.dp) else Modifier)
}

@Composable internal fun modeLabel(wire: Int) = stringResource(when(wire) {1->R.string.airpods_feature_mode_off;2->R.string.airpods_feature_mode_anc;3->R.string.airpods_feature_mode_transparency;else->R.string.airpods_feature_mode_adaptive})
