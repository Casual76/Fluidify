// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.ArrowCircleDown
import com.adamglin.phosphoricons.fill.Waveform
import com.adamglin.phosphoricons.regular.Warning
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.lelonio.square.R
import dev.lelonio.square.data.DownloadState
import dev.lelonio.square.ui.library.formatDuration
import dev.lelonio.square.ui.theme.Ink
import dev.lelonio.square.ui.theme.pageWash

/**
 * A song, wherever a list of songs is drawn.
 *
 * The playlist page and the player's queue had a row each, and they were two drawings of the same thing:
 * another cover, another corner, another ink for the title, and only one of the two said how long a song
 * lasts, that it is explicit, that it is on the phone, or which one is playing. This is the playlist's,
 * taken out of its page, with the room for what the others need. The queue is the first to use it (G2-22);
 * the playlist, Cerca, the history and the statistics are meant to follow, a page at a time.
 *
 * **The song that is playing** is told in three ways at once, the same in every list: the title in bold, a
 * light film with a hairline under the whole row, and the wave over its cover while the music goes. Not in
 * the accent: the accent is the playing cover's colour, and on a page that wears that same cover it is the
 * one ink sure to be hard to read.
 *
 * **Two ways into its menu**, and the row has room for both. [actions] is what the long press opens, lifting
 * this very row; [trailing] is handed the same opening, for the «…» at the end of the row. A row with no
 * actions has no menu, and hands over nothing: there is no way to draw a «…» that does not answer.
 *
 * The row is as wide as it is given and has no margins of its own: a page adds [TrackRowDefaults.Margin].
 */
@Composable
internal fun TrackRow(
    title: String,
    artist: String,
    artworkUrl: String?,
    /** Null for a row that is a picture of a row. */
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** Zero when the source does not say: then there is no length, rather than «0:00». */
    durationMs: Long = 0L,
    explicit: Boolean = false,
    download: DownloadState = DownloadState.None,
    isCurrent: Boolean = false,
    /** The music is going: the wave is drawn only then. */
    playing: Boolean = false,
    /**
     * Offline, and this one is not on the phone. Dimmed rather than hidden: a tap says why, and the menu still opens.
     */
    unavailable: Boolean = false,
    /** What the long press offers; nothing for a row with no menu. */
    actions: (() -> List<FluidContextAction>)? = null,
    /** What TalkBack says after the names: the place in a queue. The playing song says so by itself. */
    state: String? = null,
    contentPadding: PaddingValues = TrackRowDefaults.ContentPadding,
    /** Small marks a list adds before the names, after the row's own. */
    marks: (@Composable RowScope.() -> Unit)? = null,
    /** The end of the row: the «…», a cross, a handle. What it is handed is null when there is no menu to open. */
    trailing: (@Composable RowScope.(openMenu: (() -> Unit)?) -> Unit)? = null,
) {
    val menu = rememberFluidContextMenu(actions = actions ?: { emptyList() })
    val haptics = LocalFluidHaptics.current
    val openMenu: () -> Unit = {
        if (actions != null && menu.open()) haptics.play(FluidHapticEvent.Open)
    }
    // Eased rather than snapped: rows change state on every track advance, and a hard cut in the middle of
    // a list draws the eye more than the change deserves.
    val highlight by animateFloatAsState(
        targetValue = if (isCurrent) 1f else 0f,
        animationSpec = FluidMotion.crossFade(260),
        label = "track row",
    )
    val ink = MaterialTheme.colorScheme.onSurface
    val nowPlaying = stringResource(R.string.now_playing)
    // Paler is all the eye is told, and TalkBack read a row that did nothing as any other.
    val offline = stringResource(R.string.lettore_not_offline)
    val context = androidx.compose.ui.platform.LocalContext.current
    val notHere = stringResource(R.string.track_not_on_phone)
    val spoken = listOfNotNull(nowPlaying.takeIf { isCurrent }, offline.takeIf { unavailable }, state).joinToString(", ")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics { if (spoken.isNotEmpty()) stateDescription = spoken }
            .clip(TrackRowDefaults.Shape)
            .drawBehind {
                if (highlight <= 0f) return@drawBehind
                val radius = CornerRadius(TrackRowDefaults.Corner.toPx())
                drawRoundRect(ink.copy(alpha = PlayingFilm * highlight), cornerRadius = radius)
                val rim = 0.8.dp.toPx()
                drawRoundRect(
                    ink.copy(alpha = PlayingRim * highlight),
                    topLeft = Offset(rim / 2, rim / 2),
                    size = Size(size.width - rim, size.height - rim),
                    cornerRadius = CornerRadius(radius.x - rim / 2),
                    style = Stroke(rim),
                )
            }
            .then(if (actions == null) Modifier else Modifier.fluidContextMenuAnchor(menu))
            .fluidPressable(
                // Says why, as a playlist does (D-4), and is not disabled: `enabled = false` would take the long
                // press with it.
                onClick = onClick?.let { play -> { if (!unavailable) play() else dev.lelonio.square.ui.AppNotices.say(context, notHere) } },
                onLongClick = openMenu.takeIf { actions != null },
                pressedScale = if (unavailable) 1f else 0.985f,
                // The menu says Open when it opens; nothing else on the hold.
                longClickHaptic = null,
            )
            .padding(contentPadding)
            // Only when it is actually dimmed: a layer of its own for every row is not free.
            .then(if (unavailable) Modifier.alpha(0.42f) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Artwork(
                url = artworkUrl,
                title = title,
                modifier = Modifier.size(TrackRowDefaults.Cover),
                corner = 8.dp,
                decodeSize = TrackRowDefaults.Cover,
            )
            if (isCurrent && playing) {
                Box(
                    Modifier
                        .size(TrackRowDefaults.Cover)
                        .clip(ContinuousCornerShape(8.dp))
                        .background(pageWash(0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    // Said by the row's own state, and not a second time by its picture.
                    Icon(PhosphorIcons.Fill.Waveform, contentDescription = null, tint = Ink, modifier = Modifier.size(20.dp))
                }
            }
        }

        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = ink,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 2.dp),
            ) {
                TrackDownloadMark(download)
                if (explicit) {
                    ExplicitMark(
                        modifier = Modifier.padding(end = 6.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                marks?.invoke(this)
                Text(
                    // Artist and length on one line: two stacked grey lines under every title turn the list
                    // into a wall of secondary text.
                    text = if (durationMs > 0L) "$artist · ${formatDuration(durationMs)}" else artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        trailing?.invoke(this, openMenu.takeIf { actions != null })
    }
}

/** The measures every list of songs shares. */
internal object TrackRowDefaults {
    /** A row's margins on a page as wide as the window. */
    val Margin = PaddingValues(horizontal = 18.dp, vertical = 2.dp)
    val ContentPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp)
    val Corner = 14.dp
    val Shape = ContinuousCornerShape(Corner)
    val Cover = 46.dp
}

/** The playing row's film and rim, in the page's ink. */
private const val PlayingFilm = 0.08f
private const val PlayingRim = 0.10f

/**
 * Whether the song is on the phone, on its way there, or could not get there.
 *
 * Nothing at all for a song nobody has asked for, nor for one that is only waiting its turn: a playlist of
 * four hundred would otherwise sprout four hundred marks the instant the button is pressed.
 */
@Composable
internal fun TrackDownloadMark(state: DownloadState, modifier: Modifier = Modifier) {
    val running = state as? DownloadState.Running
    if (state !is DownloadState.Done && state !is DownloadState.Failed && running == null) return
    val accent = dev.lelonio.square.ui.theme.accentShape
    Box(modifier.padding(end = 6.dp).size(14.dp), contentAlignment = Alignment.Center) {
        when {
            state is DownloadState.Failed -> Icon(
                PhosphorIcons.Regular.Warning,
                contentDescription = stringResource(R.string.wf_i09_file_failed),
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(14.dp),
            )
            state is DownloadState.Done -> Icon(
                PhosphorIcons.Fill.ArrowCircleDown,
                contentDescription = stringResource(R.string.downloaded),
                tint = accent,
                modifier = Modifier.size(14.dp),
            )
            else -> {
                val progress by animateFloatAsState(
                    targetValue = running?.progress ?: 0f,
                    animationSpec = FluidMotion.crossFade(320),
                    label = "row download",
                )
                Canvas(Modifier.size(12.dp)) {
                    val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(accent.copy(alpha = 0.28f), 0f, 360f, useCenter = false, style = stroke)
                    drawArc(accent, -90f, 360f * progress, useCenter = false, style = stroke)
                }
            }
        }
    }
}
