// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.lelonio.square.ui.theme.InkDim
import dev.lelonio.square.ui.theme.softShadow

/** The measures of a shelf's tile, in Home and on an artist's page alike. */
internal val TileSize = 152.dp
internal val TileCorner = 20.dp
internal val TileShape = ContinuousCornerShape(TileCorner)
internal val TileGap = 10.dp
internal val ShelfSpacing = 12.dp

/**
 * A row of covers that goes on sideways, under the name of its section: full-bleed, with the page's margin and the room
 * of the now-playing panel ([end]) handed to its contents.
 *
 * A margin on the row stopped it short of the panel, which left the glass at the side with the page colour to bend and
 * the last tile of every shelf parked under it. As content padding the row runs to the edge of the window, so the panel
 * has a shelf to refract, and the end of it can still be scrolled out from under the panel.
 */
@Composable
internal fun Shelf(modifier: Modifier = Modifier, end: Dp = 0.dp, content: LazyListScope.() -> Unit) = LazyRow(
    contentPadding = PaddingValues(start = PageMargin, end = PageMargin + end),
    horizontalArrangement = Arrangement.spacedBy(ShelfSpacing),
    modifier = modifier,
    content = content,
)

/**
 * A tile of a shelf: a cover, a name and who it is by. One size for all of them (S5, Alessio's choice): in Home a song
 * was 128 and a playlist 152, a shelf apart on the same page, and a record on its artist's page was 132, with another
 * corner and a lighter name.
 */
@Composable
internal fun ShelfTile(
    title: String,
    /** Who it is by; null for a name that has the two lines to itself. */
    line: String?,
    onClick: () -> Unit,
    actions: () -> List<FluidContextAction>,
    /** An artist: a circle, with its name in the middle under it. */
    round: Boolean = false,
    /** Handed its size and shadow, and the corner it is to be cut with. */
    cover: @Composable (Modifier, corner: Dp) -> Unit,
) {
    val large = LocalDensity.current.fontScale >= 1.5f
    val align = if (round) TextAlign.Center else TextAlign.Start
    Column(
        // No clip on the column: it would cut off the artwork's drop shadow,
        // which spreads wider than the tile itself.
        Modifier
            .width(TileSize)
            .menuTile(onClick, actions = actions),
        horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        cover(Modifier.size(TileSize).softShadow(if (round) CircleShape else TileShape, elevation = 18.dp), if (round) Round else TileCorner)
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = if (line == null || large) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = align,
            modifier = Modifier.padding(top = TileGap, start = 2.dp, end = 2.dp),
        )
        if (line != null) Text(
            line,
            style = MaterialTheme.typography.bodySmall,
            color = InkDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = align,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp),
        )
    }
}
