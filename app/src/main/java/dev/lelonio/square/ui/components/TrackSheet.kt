package dev.lelonio.square.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidHairline
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.lelonio.square.ui.theme.Ink

/**
 * What can be done with one track, as a modal sheet.
 *
 * It went through a dropdown and then a row of icons first. Both were wrong for
 * the same reason: the actions here are about a *particular* track, and a menu
 * floating beside a list of fifty rows never says which one. The cover and the
 * title at the top of a sheet do, and are the only part of this that is not a
 * button.
 *
 * Uses [FluidGlassSheet] with drag handle and detents, and [FluidListRow] for
 * each action so press feedback, spacing and accessibility match the rest of
 * the Fluid Engine sheets.
 */
@Composable
fun TrackSheet(
    visible: Boolean,
    title: String,
    subtitle: String,
    artworkUrl: String?,
    onDismiss: () -> Unit,
    actions: @Composable ColumnScope.() -> Unit,
) {
    FluidGlassSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        detents = setOf(FluidSheetDetent.Medium, FluidSheetDetent.Large),
        selectedDetent = FluidSheetDetent.Medium,
        dragIndicator = true,
        paneTitle = title,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = 6.dp, bottom = 18.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(
                    url = artworkUrl,
                    title = title,
                    modifier = Modifier.size(58.dp),
                    corner = 12.dp,
                    decodeSize = 58.dp,
                )
                Column(
                    Modifier
                        .weight(1f)
                        .padding(start = 16.dp),
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Ink.copy(alpha = 0.66f),
                        // Two: the artists and, since L8, the release date.
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            FluidHairline(
                modifier = Modifier.padding(top = 14.dp, bottom = 4.dp, start = 22.dp, end = 22.dp),
            )

            actions()
        }
    }
}

@Composable
fun TrackSheetAction(
    label: String,
    icon: ImageVector,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else Ink
    FluidListRow(
        title = if (destructive) {
            AnnotatedString(label, SpanStyle(color = tint))
        } else {
            AnnotatedString(label)
        },
        subtitle = "",
        tone = if (destructive) FluidTone.Danger else FluidTone.Neutral,
        leading = {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        },
        leadingTile = false,
        disclosure = false,
        onClick = onClick,
    )
}

