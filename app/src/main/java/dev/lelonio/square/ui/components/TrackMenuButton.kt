// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.DotsThree
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.ui.library.releaseDateLabel
import dev.lelonio.square.ui.theme.InkDim

/**
 * The «…» of a song's row: the engine's context menu with the very list the row's long press raises
 * (`trackContextActions`), so the two ways in can never differ again (F-9, G1-20).
 *
 * It took the place of a pane of the app's own, whose rows did not scroll: with three artists, or with
 * the phone on its side, the last ones had no height at all (G1-01). The engine's menu scrolls.
 *
 * What that pane said about the song stays, as the card the menu opens beside: cover, name, artists and
 * the day the record came out (L8), asked for with [releaseDate] when the song came without it.
 */
@Composable
internal fun TrackMenuButton(
    track: CatalogTrack,
    actions: () -> List<FluidContextAction>,
    modifier: Modifier = Modifier,
    releaseDate: suspend (uri: String) -> String? = { null },
) {
    // The menu is made at the first tap and not with the row: it takes a layer and a place in the list of the
    // app's modals, and every row of a long list has a «…» that nearly nobody touches.
    var asked by remember(track.uri) { mutableStateOf(false) }
    val menu = if (!asked) null else rememberFluidContextMenu(
        actions = actions,
        preview = remember(track, releaseDate) { { TrackMenuCard(track, releaseDate) } },
    )
    if (menu != null) LaunchedEffect(menu) {
        // It opens beside the button, which has to have been laid out as its anchor.
        withFrameNanos { }
        menu.open()
    }
    FluidCapsuleAction(
        icon = PhosphorIcons.Regular.DotsThree,
        // With its song: TalkBack stops here once for every row, and heard «More» and nothing else (A10).
        contentDescription = stringResource(R.string.pagine_more_for, track.name),
        onClick = { if (menu == null) asked = true else menu.open() },
        tint = InkDim,
        size = 48.dp,
        grip = FluidPressGrip.YieldsToScroll,
        modifier = if (menu == null) modifier else modifier.fluidContextMenuAnchor(menu),
    )
}

@Composable
private fun TrackMenuCard(track: CatalogTrack, releaseDate: suspend (uri: String) -> String?) {
    var asked by remember(track.uri) { mutableStateOf("") }
    LaunchedEffect(track.uri) {
        if (track.releaseDate.isBlank() && track.uri.startsWith("spotify:track:")) {
            releaseDate(track.uri)?.let { asked = it }
        }
    }
    Row(Modifier.width(288.dp).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(url = track.artworkUrl, title = track.name, modifier = Modifier.size(58.dp), corner = 12.dp, decodeSize = 58.dp)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(
                track.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                trackMenuSubtitle(track.artist, releaseDateLabel(track.releaseDate.ifBlank { asked })),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
