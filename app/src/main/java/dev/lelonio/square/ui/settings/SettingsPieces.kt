// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.ArrowUpRight
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidChoiceRow
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidRowValue
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.lelonio.square.R
import dev.lelonio.square.ui.actionAccent
import dev.lelonio.square.ui.components.appDisclosureLabels
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.rememberTextMeasurer
import dev.antigravity.fluidengine.ui.fluid.FluidSwitch
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.ChevronRight
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.fluidReadingWidth

/*
 * What every page of the settings is made of, the AirPods' and Soloist's included: one title, one
 * margin, one distance between groups, and one place for an explanation. About a row, it is the row's
 * second line; about the group, it is the note under it (G3-12).
 */

/** From the page's edge to its groups: the engine's own page margin. */
internal val SettingsMargin = 20.dp

/** Between two groups, whatever they are: with a title in between it is counted from the title. */
internal val SettingsGroupGap = 20.dp

/**
 * The column every one of these pages is in, margins included: its groups stop at the engine's reading width,
 * 760 dp, on the settings, on the AirPods' pages and in the guide alike (G3-07). The margins are the caller's.
 */
internal fun Modifier.settingsColumn(): Modifier = fluidReadingWidth(FluidScreenDefaults.ContentMaxWidth + SettingsMargin * 2)

/**
 * The name over a group: 17 in the page's ink, on the line where the page's own title and the groups start.
 * It is what a section is called by everywhere outside Home (Alessio, 21/12), and in full ink and not in grey
 * by his own choice too (23/12): do not «correct» it. As it is written: in capitals, the engine's way, it was the
 * only page of the app that did.
 *
 * The `SectionTitle` of the other pages without its margins: 20 at the sides and 20 above, which here are the page's
 * and the groups' ([SettingsGroupGap]). The air is the same, 20 above and 8 below.
 */
@Composable
internal fun SettingsTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth().padding(bottom = 8.dp).semantics { heading() },
    )
}

/** The explanation under a group, on the same line as its name. */
@Composable
internal fun SettingsNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().padding(top = 8.dp),
    )
}

/** Something with a name over it and a note under it: [Section] when what it holds is rows. */
@Composable
internal fun SectionFrame(
    title: String?,
    modifier: Modifier = Modifier,
    footnote: String? = null,
    content: @Composable () -> Unit,
) {
    Column(modifier) {
        if (title != null) SettingsTitle(title)
        content()
        if (!footnote.isNullOrBlank()) SettingsNote(footnote)
    }
}

/**
 * A titled group of rows, with an optional note underneath.
 *
 * One content pane per group over the artwork wash. Titles and notes stay on the page. Without a canvas
 * the engine keeps its solid group fill.
 *
 * @param choices the rows are one choice: TalkBack then says «1 of 3» (G3-28).
 */
@Composable
internal fun Section(
    title: String?,
    footnote: String? = null,
    choices: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    SectionFrame(title, modifier.padding(vertical = SettingsGroupGap / 2), footnote) {
        FluidListGroup(if (choices) Modifier.selectableGroup() else Modifier, glass = true, content = content)
    }
}

/** The arrow of what leaves Fluidify, for the browser or for a screen of Android's; a page of ours has the chevron. */
@Composable
internal fun LeavesArrow() {
    Icon(
        PhosphorIcons.Regular.ArrowUpRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(18.dp),
    )
}

/** Whether a value has room beside its label. */
@Composable
internal fun valueGoesUnder(value: String): Boolean = LocalDensity.current.fontScale >= 1.3f || value.length > 24

/**
 * Whether the longest word of [label] is whole beside [value]. The engine gives the value its width first, and on a
 * phone 360 dp wide «Speicher» was cut into «Speiche» and «r» by what stood next to it.
 */
@Composable
private fun wordFitsBeside(label: String, value: String): Boolean {
    val measurer = rememberTextMeasurer(2)
    val type = MaterialTheme.typography
    val density = LocalDensity.current
    val window = LocalConfiguration.current.screenWidthDp
    return remember(label, value, type, density, window) {
        val word = label.split(' ').maxOf { measurer.measure(it, type.titleMedium, maxLines = 1).size.width }
        val beside = measurer.measure(value, type.bodyLarge, maxLines = 1).size.width
        word + beside <= with(density) { (window.dp - RowMargins).toPx() }
    }
}

/** The page's margins, the row's own, and the gap between a label and its value, with a little to spare. */
private val RowMargins = 100.dp

/**
 * A label and its value on the engine's row. Short values stay in [FluidRowValue] on the trailing
 * edge; long values or large font scales move into the subtitle so neither side clips or wraps badly.
 */
@Composable
internal fun InfoRow(label: String, value: String) {
    val under = valueGoesUnder(value) || !wordFitsBeside(label, value)
    FluidListRow(
        title = label,
        subtitle = if (under) value else "",
        badge = if (under) null else ({ FluidRowValue(value) }),
        disclosure = false,
    )
}

/**
 * A row that does something: in the accent, as on the AirPods' pages, where it used to be read as one more
 * line of text (G3-10). What cannot be put back is in the error colour. No chevron, which is for pages.
 *
 * @param leaves it takes out of Fluidify, and has the arrow that says so.
 */
@Composable
internal fun ActionRow(
    label: String,
    destructive: Boolean = false,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    leaves: Boolean = false,
    onClick: () -> Unit,
) {
    val ink = if (destructive) MaterialTheme.colorScheme.error else actionAccent(word = true)
    FluidListRow(
        title = AnnotatedString(label, SpanStyle(color = ink)),
        subtitle = subtitle,
        modifier = modifier,
        badge = if (leaves) ({ LeavesArrow() }) else null,
        onClick = onClick,
        disclosure = false,
    )
}

/** A row in red that asks first, and says [what] is lost and what stays: for what cannot be put back (F-14). */
@Composable
internal fun AskedActionRow(label: String, question: String, what: String, onConfirm: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    ActionRow(label, destructive = true) { asking = true }
    AskFirst(asking, { asking = false }, question, what, label, onConfirm)
}

/** The question itself, for whoever has a row of its own. */
@Composable
internal fun AskFirst(asking: Boolean, onClose: () -> Unit, question: String, what: String, label: String,
    onConfirm: () -> Unit) {
    val cancel = stringResource(R.string.cancel)
    FluidAlert(
        item = if (asking) Unit else null,
        onDismissRequest = onClose,
        title = { question },
        message = { what },
        actions = {
            listOf(
                FluidAlertAction(cancel, onClose),
                FluidAlertAction(
                    label,
                    // Once: the alert is still there on its way out.
                    { if (asking) { onClose(); onConfirm() } },
                    FluidAlertAction.Emphasis.Destructive,
                ),
            )
        },
    )
}

/** How far back the name of what is not available steps: as the engine's own rows that are off do. */
internal const val UnavailableAlpha = 0.5f

/**
 * The engine's switch row, except when it is not available and its second line says why. The engine dims the
 * whole row, the reason with it, and the one thing to read there was at about 2:1. Here the name and the switch
 * step back and the reason stays: the way every action that is not available already looked.
 */
@Composable
internal fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    enabled: Boolean = true,
) {
    if (enabled || subtitle.isBlank()) {
        FluidToggleRow(title, checked, onCheckedChange, modifier = modifier, subtitle = subtitle, enabled = enabled)
        return
    }
    FluidListRow(
        title = AnnotatedString(title, SpanStyle(color = MaterialTheme.colorScheme.onSurface.copy(alpha = UnavailableAlpha))),
        subtitle = AnnotatedString(subtitle),
        modifier = modifier.clearAndSetSemantics {
            text = AnnotatedString(title)
            contentDescription = "$title, $subtitle"
            role = Role.Switch
            toggleableState = ToggleableState(checked)
            disabled()
        },
        badge = { FluidSwitch(checked = checked, onCheckedChange = {}, enabled = false) },
        disclosure = false,
    )
}

/** One of a list where one is picked: the engine's choice row, a tick on the one that is. */
@Composable
internal fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    FluidChoiceRow(title = label, selected = selected, onSelect = onClick)
}

/**
 * A row that opens what is under it, in the same group: as tall and as bold as the rows it stands among.
 * The engine's `FluidDisclosureGroup` is 44 dp and in the lighter weight, and read as another family (G3b-17).
 */
@Composable
internal fun ExpandingGroup(title: String, summary: String? = null, modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val words = appDisclosureLabels()
    val turn by animateFloatAsState(if (open) 90f else 0f, FluidMotion.standard(), label = "expanding group")
    FluidListGroup(modifier, glass = true) {
        FluidListRow(
            title = title,
            subtitle = "",
            modifier = Modifier.semantics {
                stateDescription = if (open) words.expanded else words.collapsed
                if (open) collapse(words.collapse) { open = false; true } else expand(words.expand) { open = true; true }
            },
            badge = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (summary != null && !open) FluidRowValue(summary)
                    // The engine's own point, as on every row that opens something.
                    FluidIcon(
                        FluidIcons.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = turn },
                    )
                }
            },
            disclosure = false,
            onClick = { open = !open },
        )
        AnimatedVisibility(open, enter = expandVertically(FluidMotion.fluid()), exit = shrinkVertically(FluidMotion.fluid())) {
            Column(content = content)
        }
    }
}
