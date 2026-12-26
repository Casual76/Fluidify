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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.DownloadState
import dev.lelonio.square.ui.library.formatDuration
import dev.lelonio.square.ui.theme.Ink
import dev.lelonio.square.ui.theme.pageWash
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import dev.lelonio.square.ui.theme.LocalAccentGrounds
import dev.lelonio.square.ui.theme.ShapeContrast
import dev.lelonio.square.ui.theme.readableColor
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.compositeOver

/**
 * A song, wherever a list of songs is drawn: a playlist, Cerca, the history, the statistics, the player's queue.
 *
 * It was drawn five times over, with another cover, another corner and another ink for the title in each, and only
 * one of the five said how long a song lasts, that it is explicit, that it is on the phone, or which one is playing
 * (G2-22, G1-18). The pages take it through [SongRow], which hangs the «…» on it.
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
    /** The place in a chart, before the cover. */
    rank: String? = null,
    /** A third line, for what this list knows of the song: when it was heard, how many times, why it was found. */
    note: String? = null,
    /** Small marks a list adds before the names, after the row's own. */
    marks: (@Composable RowScope.() -> Unit)? = null,
    /** The end of the row: the «…», a cross, a handle. What it is handed is null when there is no menu to open. */
    trailing: (@Composable RowScope.(openMenu: (() -> Unit)?) -> Unit)? = null,
) {
    val nowPlaying = stringResource(R.string.now_playing)
    MediaRow(
        title = title,
        // Artist and length on one line: two stacked grey lines under every title turn the list
        // into a wall of secondary text.
        line = if (durationMs > 0L) "$artist · ${formatDuration(durationMs)}" else artist,
        onClick = onClick,
        modifier = modifier,
        current = isCurrent,
        unavailable = unavailable,
        actions = actions,
        state = listOfNotNull(nowPlaying.takeIf { isCurrent }, state).joinToString(", ").takeIf { it.isNotEmpty() },
        contentPadding = contentPadding,
        rank = rank,
        note = note,
        cover = {
            Artwork(
                url = artworkUrl,
                title = title,
                modifier = Modifier.size(TrackRowDefaults.Cover),
                corner = TrackRowDefaults.CoverCorner,
                decodeSize = TrackRowDefaults.Cover,
            )
            if (isCurrent && playing) PlayingWave(TrackRowDefaults.Cover, TrackRowDefaults.CoverCorner)
        },
        marks = {
            TrackDownloadMark(download, onFilm = isCurrent)
            if (explicit) {
                ExplicitMark(
                    modifier = Modifier.padding(end = 6.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            marks?.invoke(this)
        },
        trailing = trailing,
    )
}

/** Over the cover of the song that is on now, while the music goes. */
@Composable
internal fun PlayingWave(size: Dp, corner: Dp) = Box(
    Modifier.size(size).clip(ContinuousCornerShape(corner)).background(pageWash(0.45f)).testTag("playing-wave"),
    contentAlignment = Alignment.Center,
) {
    // Said by the row's own state, and not a second time by its picture.
    Icon(PhosphorIcons.Fill.Waveform, contentDescription = null, tint = Ink, modifier = Modifier.size(20.dp))
}

/**
 * The «…» row of a page: [TrackRow] for a [track], with the page's margins and the «…» that raises the very list of
 * the long press (S2, F-9).
 *
 * Every page's list of songs is made of these, so there is nothing left for one of them to say differently: what a
 * list knows more than the song (a chart's place, the day it was heard) goes in [rank] and [note].
 */
@Composable
internal fun SongRow(
    track: CatalogTrack,
    onClick: (() -> Unit)?,
    /** The song's menu, for the long press and for the «…»; null, or a page with no menus, leaves both out. */
    actions: (() -> List<FluidContextAction>)?,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    playing: Boolean = false,
    download: DownloadState = DownloadState.None,
    unavailable: Boolean = false,
    rank: String? = null,
    note: String? = null,
    /** The day a song came out, for the card the «…» opens beside; see [TrackMenuButton]. */
    releaseDate: suspend (uri: String) -> String? = { null },
    margin: PaddingValues = TrackRowDefaults.Margin,
    /** What is being done to this very row, for TalkBack: to the eye a wheel in the place of the menu, which waits. */
    busy: String? = null,
) {
    TrackRow(
        title = track.name,
        artist = track.artist,
        artworkUrl = track.artworkUrl,
        onClick = onClick,
        modifier = modifier.padding(margin),
        durationMs = track.durationMs,
        explicit = track.explicit,
        download = download,
        isCurrent = isCurrent,
        playing = playing,
        unavailable = unavailable,
        actions = actions.takeIf { busy == null },
        state = busy,
        contentPadding = if (actions == null) TrackRowDefaults.ContentPadding else TrackRowDefaults.MenuPadding,
        rank = rank,
        note = note,
        trailing = if (busy != null) ({
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                FluidSpinner(size = 18.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }) else actions?.let { menu -> { TrackMenuButton(track, menu, releaseDate = releaseDate) } },
    )
}

/**
 * An artist, an album or a playlist in a list: the song's row, with what the thing is under its name. The same in
 * Cerca, in the library's list and in the sheet that adds to a playlist, which each had a row of their own (G1-18).
 */
@Composable
internal fun CollectionRow(
    title: String,
    /** What it is, or who it is by; nothing leaves the name alone in the middle of the row. */
    line: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actions: (() -> List<FluidContextAction>)? = null,
    margin: PaddingValues = TrackRowDefaults.Margin,
    /** The place in a chart, before the cover. */
    rank: String? = null,
    marks: (@Composable RowScope.() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    /** Drawn at the size and the corner it is handed; null for a name with no picture. */
    cover: (@Composable (size: Dp, corner: Dp) -> Unit)? = null,
) = MediaRow(
    title = title,
    line = line,
    onClick = onClick,
    modifier = modifier.padding(margin),
    actions = actions,
    rank = rank,
    marks = marks,
    trailing = trailing?.let { end -> { end() } },
    cover = cover?.let { draw -> { draw(TrackRowDefaults.Cover, TrackRowDefaults.CoverCorner) } },
)

/** What every row above is: its measures, its film, its gestures and its two quiet lines. */
@Composable
private fun MediaRow(
    title: String,
    line: String,
    onClick: (() -> Unit)?,
    modifier: Modifier,
    current: Boolean = false,
    unavailable: Boolean = false,
    actions: (() -> List<FluidContextAction>)? = null,
    state: String? = null,
    contentPadding: PaddingValues = TrackRowDefaults.ContentPadding,
    rank: String? = null,
    note: String? = null,
    marks: (@Composable RowScope.() -> Unit)? = null,
    trailing: (@Composable RowScope.(openMenu: (() -> Unit)?) -> Unit)? = null,
    cover: (@Composable () -> Unit)?,
) {
    val menu = if (actions == null) null else rememberFluidContextMenu(actions = actions)
    val haptics = LocalFluidHaptics.current
    val openMenu: (() -> Unit)? = menu?.let { raised -> { if (raised.open()) haptics.play(FluidHapticEvent.Open) } }
    // Eased rather than snapped: rows change state on every track advance, and a hard cut in the middle of
    // a list draws the eye more than the change deserves.
    val highlight by animateFloatAsState(
        targetValue = if (current) 1f else 0f,
        animationSpec = FluidMotion.crossFade(260),
        label = "track row",
    )
    val ink = MaterialTheme.colorScheme.onSurface
    // The film of the song that is playing takes the page towards the ink, and the quiet lines on it were at 4.4:1 under
    // a black sleeve on paper and less under a white one by night: there they have a little more of it.
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant.let { if (current && it.alpha < PlayingQuietInk) ink.copy(alpha = PlayingQuietInk) else it }
    // Paler is all the eye is told, and TalkBack read a row that did nothing as any other.
    val offline = stringResource(R.string.lettore_not_offline)
    val context = androidx.compose.ui.platform.LocalContext.current
    val notHere = stringResource(R.string.track_not_on_phone)
    val spoken = listOfNotNull(offline.takeIf { unavailable }, state).joinToString(", ")
    // With letters this large a name on one line is three words and three dots.
    val titleLines = if (LocalDensity.current.fontScale >= LargeLetters) 2 else 1
    Row(
        modifier = modifier
            .fillMaxWidth()
            // One thing to TalkBack, also where there is nothing to press.
            .semantics(mergeDescendants = true) { if (spoken.isNotEmpty()) stateDescription = spoken }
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
            .then(if (menu == null) Modifier else Modifier.fluidContextMenuAnchor(menu))
            .fluidPressable(
                // Says why, as a playlist does (D-4), and is not disabled: `enabled = false` would take the long
                // press with it.
                onClick = onClick?.let { play -> { if (!unavailable) play() else dev.lelonio.square.ui.AppNotices.say(context, notHere) } },
                onLongClick = openMenu,
                pressedScale = if (unavailable) 1f else 0.985f,
                // The menu says Open when it opens; nothing else on the hold.
                longClickHaptic = null,
            )
            .padding(contentPadding)
            // Only when it is actually dimmed: a layer of its own for every row is not free.
            .then(if (unavailable) Modifier.alpha(UnavailableInk) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (rank != null) {
            Text(
                rank,
                style = FluidTextStyles.numeric,
                color = quiet,
                maxLines = 1,
                modifier = Modifier.padding(end = 12.dp).widthIn(min = 16.dp),
            )
        }
        if (cover != null) Box(contentAlignment = Alignment.Center) { cover() }

        Column(Modifier.weight(1f).padding(start = if (cover == null) 0.dp else 14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = ink,
                fontWeight = if (current) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = titleLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (line.isNotEmpty() || marks != null) Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 2.dp),
            ) {
                marks?.invoke(this)
                QuietLine(line, quiet)
            }
            // Two lines where it takes them: it is said nowhere else, and «23 dic 2026, 04:26 · Spotify» lost its end on a
            // narrow phone with larger letters (A9).
            if (note != null) QuietLine(note, quiet, Modifier.padding(top = 1.dp), lines = 2)
        }

        trailing?.invoke(this, openMenu)
    }
}

@Composable
private fun QuietLine(text: String, color: Color, modifier: Modifier = Modifier, lines: Int = 1) = Text(
    text,
    style = MaterialTheme.typography.bodySmall,
    color = color,
    maxLines = lines,
    overflow = TextOverflow.Ellipsis,
    modifier = modifier,
)

/** From here on a name in a list has two lines. */
private const val LargeLetters = 1.5f

/** The measures every list of songs shares. */
internal object TrackRowDefaults {
    /** From the edge of a row's film to its cover. */
    val Inset = 12.dp

    /** A row's margins on a page as wide as the window: with [ContentPadding] its cover stands at [PageMargin]. */
    val Margin = PaddingValues(horizontal = PageMargin - Inset, vertical = 2.dp)

    /** The same on a page of the engine's, whose list has that margin already: with [toTheEdges] by [Inset]. */
    val InPage = PaddingValues(vertical = 2.dp)
    val ContentPadding = PaddingValues(horizontal = Inset, vertical = 11.dp)

    /** With the «…» at the end, whose target brings its own air: the three dots end where the page's words do. */
    val MenuPadding = PaddingValues(start = Inset, end = 0.dp, top = 10.dp, bottom = 10.dp)
    val Corner = 14.dp
    val Shape = ContinuousCornerShape(Corner)
    val Cover = 46.dp
    val CoverCorner = 8.dp
}

/** What is left of a song that cannot be heard now: no connection, and it is not on the phone. */
internal const val UnavailableInk = 0.42f

/** The playing row's film and rim, in the page's ink. */
internal const val PlayingFilm = 0.08f
private const val PlayingRim = 0.10f

/** How much of the page's ink its quiet lines have on that film, where the page's own share is less. */
private const val PlayingQuietInk = 0.8f

/**
 * Whether the song is on the phone, on its way there, or could not get there.
 *
 * Nothing at all for a song nobody has asked for, nor for one that is only waiting its turn: a playlist of
 * four hundred would otherwise sprout four hundred marks the instant the button is pressed.
 */
@Composable
internal fun TrackDownloadMark(
    state: DownloadState,
    modifier: Modifier = Modifier,
    /** In the row of the song that is playing, whose film takes the page a step towards the ink. */
    onFilm: Boolean = false,
) {
    val running = state as? DownloadState.Running
    if (state !is DownloadState.Done && state !is DownloadState.Failed && running == null) return
    val accent = rowSign(dev.lelonio.square.ui.theme.accentShape, onFilm)
    Box(modifier.padding(end = 6.dp).size(14.dp), contentAlignment = Alignment.Center) {
        when {
            state is DownloadState.Failed -> Icon(
                PhosphorIcons.Regular.Warning,
                contentDescription = stringResource(R.string.wf_i09_file_failed),
                tint = rowSign(MaterialTheme.colorScheme.error, onFilm),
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

/**
 * [colour] as a sign of a row has to be to be seen there: on the page and, in the row of the song that is playing, on
 * the film over it as well, where the accent was at 2.75:1 (A8). The theme's red is made for neither.
 */
@Composable
private fun rowSign(colour: Color, onFilm: Boolean): Color {
    val grounds = LocalAccentGrounds.current?.shapes ?: return colour
    val film = MaterialTheme.colorScheme.onSurface.copy(alpha = PlayingFilm)
    return remember(colour, onFilm, grounds, film) {
        readableColor(colour, if (onFilm) grounds.map(film::compositeOver) + grounds else grounds, ShapeContrast)
    }
}
