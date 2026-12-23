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

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretUpDown
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.lelonio.square.R
import dev.lelonio.square.airpods.*
import dev.lelonio.square.airpods.protocol.*
import androidx.compose.foundation.selection.selectableGroup
import dev.lelonio.square.ui.settings.SectionFrame
import dev.lelonio.square.ui.settings.ToggleRow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import dev.lelonio.square.ui.settings.UnavailableAlpha
import dev.lelonio.square.ui.settings.valueGoesUnder

/** Inner margin of a pane that is not a list row; the same sixteen a row keeps for its text. */
internal val PaneInset = 16.dp

/** Pro 3 reports these switches on opening the channel and can apply changes silently
 * thereafter. Show the last transmitted choice, explicitly labelled, until fresh RX.
 * This is only for rendering the control. It never becomes an observed setting. */
internal fun AirPodsUiState.unreportedAudioSwitch(property: CommandProperty): PropertyValue.Number? {
    if (!controlsReady || property !in setOf(CommandProperty.CONVERSATION, CommandProperty.ADAPTIVE_VOLUME_CONFIG)) return null
    val choice = domain.desired[property] ?: return null
    return (choice.requested as? PropertyValue.Number)?.takeIf {
        choice.wasRequestedIn(domain.generation) && choice.writeAfterRx != null &&
            choice.status in setOf(DesiredStatus.SENT, DesiredStatus.NOT_CONFIRMED)
    }
}

internal fun effectiveNumber(s: AirPodsUiState, property: CommandProperty): Int? =
    s.unreportedAudioSwitch(property)?.value ?: (s.domain.propertyEffective(property)?.value as? PropertyValue.Number)?.value

// ---------------------------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------------------------

/**
 * One group of the page: the Engine's Content glass over the canvas, opaque where there is none, with the
 * settings' own title over it and note under it (Alessio, 21/12: titles and margins as in the settings, and
 * nothing else). The words stay as the resource has them: they are also what the pages are read by.
 *
 * @param choices the rows are one choice, and TalkBack counts them (G3-28).
 */
@Composable internal fun Pane(modifier: Modifier = Modifier, title: Int? = null, footnote: String? = null,
    choices: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    SectionFrame(title?.let { stringResource(it) }, footnote = footnote) {
        FluidListGroup(modifier = modifier.then(if (choices) Modifier.selectableGroup() else Modifier), glass = true,
            content = content)
    }
}

/** The name of what a pane says, inside it: one weight for all, that of the rows it stands among. */
@Composable internal fun PaneTitle(text: Int, modifier: Modifier = Modifier) {
    Text(stringResource(text), style = MaterialTheme.typography.titleMedium, modifier = modifier)
}

/** Content of a pane that is not a list row, on the row's own margins. */
@Composable internal fun PaneBlock(spacing: Dp = 8.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = PaneInset, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(spacing), content = content)
}

/**
 * A row that opens a page: its name, what is currently there, and the chevron.
 *
 * Upstream's `StyledListItem(name, description, onClick)`, as the Engine's row.
 */
@Composable internal fun OpenRow(title: Int, page: AirPodsSettingsPage, onOpen: (AirPodsSettingsPage) -> Unit,
    value: String? = null, tag: String = "airpods-open-$page") {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Trailing content is measured first by ListItem. At large fonts give the value
        // its own line, rather than leaving the title a column only a few letters wide.
        // From the same size as every other value of the settings (G3-35).
        val stacked = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
        val valueWidth = maxWidth * 0.4f
        val badge: (@Composable () -> Unit)? = if (value == null || stacked) null else ({
            // `FluidRowValue`, whose one line here has to end somewhere: a name can be long.
            Text(value, style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = valueWidth))
        })
        FluidListRow(stringResource(title), if (stacked) value.orEmpty() else "",
            modifier = Modifier.testTag(tag),
            badge = badge,
            onClick = { onOpen(page) })
    }
}

/** Host preferences of one group, as switches. A blocked switch says why in its second line. */
@Composable internal fun LocalToggleRows(state: AirPodsUiState, dispatch: (AirPodsUiAction) -> Unit,
    toggles: List<LocalToggle>, parentEnabled: Boolean = true, parentReason: Int? = null) {
    toggles.forEachIndexed { index, toggle ->
        if (index > 0) FluidListDivider()
        val saved = state.pair.localToggleValue(toggle)
        val masterOff = !state.pair.host.automationsEnabled
        val childInactive = masterOff && toggle != LocalToggle.AUTOMATIONS &&
            (toggle in automationToggles || toggle == LocalToggle.HEAD_GESTURES)
        // Stored consents must remain revocable without first enabling automation.
        val revokeConsent = saved && toggle in setOf(LocalToggle.OTHER_APPS, LocalToggle.BACKGROUND)
        val enabled = parentEnabled && state.allowed("local.$toggle") && (!childInactive || revokeConsent)
        val reason = state.availability["local.$toggle"]?.reason
            ?: parentReason?.takeUnless { parentEnabled }?.let { stringResource(it) }
            ?: if (childInactive) stringResource(R.string.airpods_reason_automations_off) else null
        ToggleRow(stringResource(toggleLabels.getValue(toggle)), saved,
            { dispatch(AirPodsUiAction.Toggle(toggle, it)) }, enabled = enabled,
            subtitle = if (toggle == LocalToggle.OTHER_APPS) listOfNotNull(
                stringResource(R.string.airpods_ui_other_apps_consent), reason).joinToString("\n")
            // The switch itself said «turn on automations first», that is, itself: it says what it is for (F-25).
            else if (toggle == LocalToggle.AUTOMATIONS) listOfNotNull(
                stringResource(R.string.airpods_automations_what), reason).joinToString("\n")
            else reason.orEmpty())
    }
}

/**
 * A row that opens a menu of alternatives: what it is, what is saved, and where it is saved.
 *
 * The choice is on the right like every value of the settings, and under the name with large text. For whoever
 * listens they are one text on purpose ("Nod · Play / pause"): the saved choice is never a second node
 * carrying the bare word of an alternative, which is what the menu's own entries are.
 */
@Composable internal fun MenuRow(label: String, value: String, enabled: Boolean, onClick: () -> Unit,
    modifier: Modifier = Modifier, note: String? = null, inset: Boolean = true) {
    val scheme = MaterialTheme.colorScheme
    val shape = ContinuousCornerShape(FluidRadius.Control)
    val off = if (enabled) 1f else UnavailableAlpha
    val under = valueGoesUnder(value)
    val choice = @Composable { place: Modifier ->
        Text(value, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant,
            textAlign = if (under) null else TextAlign.End, modifier = place.alpha(off))
    }
    Row(
        modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                text = AnnotatedString(listOfNotNull("$label · $value", note).joinToString("\n"))
                if (!enabled) disabled()
            }
            .fluidRowPressable(onClick = if (enabled) onClick else null, shape = if (inset) null else shape,
                role = Role.Button)
            // In a pane the row is the pane's; alone on a sheet it brings its own well.
            .then(if (inset) Modifier else Modifier.clip(shape).background(scheme.onSurface.copy(alpha = 0.06f)))
            // As tall as the rows it stands among.
            .heightIn(min = 56.dp)
            .padding(horizontal = if (inset) PaneInset else 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.weight(1f).clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.alpha(off))
                if (under) choice(Modifier)
                // It stays readable when the row is off: at half strength it was at 2:1.
                if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            if (!under) choice(Modifier.widthIn(max = 160.dp))
        }
        Icon(PhosphorIcons.Regular.CaretUpDown, contentDescription = null, modifier = Modifier.size(18.dp).alpha(off),
            tint = scheme.onSurfaceVariant)
    }
}

@Composable internal fun AvailabilityReason(s: AirPodsUiState, key: String, modifier: Modifier = Modifier) {
    s.availability[key]?.takeIf { !it.enabled }?.reason?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.testTag("airpods-reason-$key"))
    }
}

