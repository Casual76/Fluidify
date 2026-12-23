// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.fluidReadingWidth
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember

/**
 * The margin of every page: where a title, a tile, a cover and a filter start, and the engine's own for its
 * pages (`FluidScreenDefaults.HorizontalPadding`).
 *
 * There were six of them, from 16 to 40, one for each page that had been written at a different time (G1, «Griglia»).
 */
internal val PageMargin = 20.dp

/**
 * The column a list of rows is read in, on a window wider than that: 760 dp of rows, and the margins outside them, as
 * on the engine's own pages and in the settings. The margins are the rows'. It was 720 in a playlist and in Cerca, whose
 * margins were counted in, and 760 in the history.
 */
internal fun Modifier.pageColumn(): Modifier = fluidReadingWidth(FluidScreenDefaults.ContentMaxWidth + PageMargin * 2)

/**
 * A phone on its side, or half of a screen: what is made for a page three times as tall gives way here. The header of a
 * record, a sheet that opens at half its height, a notice that floats over the list.
 */
internal val lowWindow: Boolean
    @Composable get() = LocalConfiguration.current.screenHeightDp < 480

/**
 * The name of a section, on every page but Home: 17, in the page's ink, and a heading for TalkBack.
 *
 * One size, which is Alessio's choice (DECISIONI.md): 28 in Home, 17 everywhere else. There were four, and Cerca and
 * the statistics wrote theirs small, grey and in capitals (G1-17).
 *
 * @param trailing what the section can do, at the end of its line: clear, sort.
 */
@Composable
internal fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    margin: Dp = PageMargin,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().padding(start = margin, end = if (trailing == null) margin else 12.dp, top = SectionTop, bottom = SectionBottom),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        // As tall as nothing: a button is taller than the name, and with one beside it the name had twice the air of
        // the section after it.
        if (trailing != null) Row(
            Modifier.layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                layout(placeable.width, 0) { placeable.placeRelative(0, -placeable.height / 2) }
            },
            verticalAlignment = Alignment.CenterVertically,
            content = trailing,
        )
    }
}

/** What a page says of itself in one quiet line, under its field or over its rows. */
@Composable
internal fun PageNote(text: String, modifier: Modifier = Modifier, margin: Dp = PageMargin) = Text(
    text,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier.fillMaxWidth().padding(horizontal = margin),
)

/** The air of a section, the settings' own: over its name, and between the name and what it names. */
internal val SectionTop = 20.dp
internal val SectionBottom = 8.dp

/**
 * What the rows of an answer wear while the next one is on its way: still there to be read, and a step back. In Cerca
 * and in the history alike. Nothing at all the rest of the time, since a layer for every row of a list is not free.
 */
@Composable
internal fun rememberWaitingRows(waiting: Boolean): Modifier {
    val strength = animateFloatAsState(if (waiting) WaitingInk else 1f, FluidMotion.crossFade(180), label = "rows waiting")
    val back by remember(strength) { derivedStateOf { strength.value < 1f } }
    return remember(strength, back) { if (back) Modifier.graphicsLayer { alpha = strength.value } else Modifier }
}

private const val WaitingInk = 0.5f
