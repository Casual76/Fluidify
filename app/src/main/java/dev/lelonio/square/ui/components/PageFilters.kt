// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.key
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import dev.antigravity.fluidengine.ui.fluid.FluidMotion

/**
 * What a page is showing, chosen from a row of the engine's chips: the same row in Home, in Cerca and in the library,
 * with the same air around it and running to the same edges (M4). They were three, and of the library's the first
 * chip stood at 40 where the title over it stood at 20 (G1-16).
 *
 * As wide as the window it stands in: the chips that do not fit are scrolled to, past the very edge of the glass, and
 * the one that is chosen comes out whole.
 */
@Composable
internal fun <T : Any> PageFilters(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    /** The room of the now-playing panel, where the row runs under it. */
    end: Dp = 0.dp,
    /** A mark of its own, for a chip that is an occasion and not one more filter. */
    leading: (T) -> (@Composable () -> Unit)? = { null },
    /**
     * Where the row is. A page that dissolves into the next one at every choice draws this row twice, and holds this
     * itself: the new copy went back to its start, with the chip that had just been pressed out of sight.
     */
    scroll: ScrollState = rememberScrollState(),
) {
    val places = remember { mutableMapOf<T, IntRange>() }
    val density = LocalDensity.current
    LaunchedEffect(selected) {
        // Laid out first, when the row has only just turned up.
        withFrameNanos { }
        val chip = places[selected] ?: return@LaunchedEffect
        val (before, after) = with(density) { PageMargin.roundToPx() to (PageMargin + end).roundToPx() }
        val from = chip.first
        // In the row's own pixels, which start after its margin.
        val to = before + chip.last + after - scroll.viewportSize
        if (scroll.value > from) scroll.animateScrollTo(from, FluidMotion.standard())
        else if (scroll.value < to) scroll.animateScrollTo(to, FluidMotion.standard())
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth().horizontalScroll(scroll)
            .padding(start = PageMargin, end = PageMargin + end, top = 12.dp, bottom = 6.dp),
    ) {
        options.forEach { entry ->
            key(entry) {
                FluidChip(
                    label = label(entry),
                    selected = entry == selected,
                    onClick = { onSelect(entry) },
                    leading = leading(entry),
                    modifier = Modifier.onPlaced {
                        val x = it.positionInParent().x.toInt()
                        places[entry] = x..x + it.size.width
                    },
                )
            }
        }
    }
}

/**
 * Out of the margins of the list it is an item of, to the edges of the page: for a row that scrolls sideways, which
 * cut off at the margin says that it ends there.
 */
internal fun Modifier.toTheEdges(start: Dp = PageMargin, end: Dp = PageMargin): Modifier = layout { measurable, constraints ->
    val before = start.roundToPx()
    val placeable = measurable.measure(constraints.offset(horizontal = before + end.roundToPx()))
    layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(-before, 0) }
}
