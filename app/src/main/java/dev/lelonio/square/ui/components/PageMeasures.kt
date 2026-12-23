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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration

/**
 * The margin of every page: where a title, a tile, a cover and a filter start, and the engine's own for its
 * pages (`FluidScreenDefaults.HorizontalPadding`).
 *
 * There were six of them, from 16 to 40, one for each page that had been written at a different time (G1, «Griglia»).
 */
internal val PageMargin = 20.dp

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
        trailing?.invoke(this)
    }
}

/** The air of a section: over its name, and between the name and what it names. */
private val SectionTop = 22.dp
private val SectionBottom = 6.dp
