// SPDX-License-Identifier: GPL-3.0-only
// Functional reference: Lelonio/Square MonthlyListeningPage, revision
// 8598e13347b9c20153898f2481083c3ffcd24fb2 (GPL-3.0). Fluid composition is app-owned.
package dev.lelonio.square.ui.library.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretLeft
import com.adamglin.phosphoricons.regular.CaretRight
import com.adamglin.phosphoricons.regular.Info
import com.adamglin.phosphoricons.regular.MusicNotes
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidDisclosureGroup
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidLoadingBlock
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.currentCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassSurface
import dev.antigravity.fluidengine.ui.fluid.rememberEmptyGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDisclosureState
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidToneTile
import dev.lelonio.square.R
import dev.lelonio.square.ui.components.appDisclosureLabels
import dev.lelonio.square.ui.components.Artwork
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.HistoryCoverage
import java.text.NumberFormat
import java.time.Instant
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.lelonio.square.ui.components.CollectionRow
import dev.lelonio.square.ui.components.PageMessage
import dev.lelonio.square.ui.components.SectionTitle
import dev.lelonio.square.ui.components.SongsNow
import dev.lelonio.square.ui.components.TrackRowDefaults
import dev.lelonio.square.ui.components.menuTile
import dev.lelonio.square.ui.components.toTheEdges
import dev.lelonio.square.ui.theme.LocalPageEndInset
import kotlinx.coroutines.delay
import com.adamglin.phosphoricons.regular.ChartBar
import com.adamglin.phosphoricons.regular.WarningCircle
import androidx.compose.foundation.layout.PaddingValues
import dev.lelonio.square.ui.theme.LocalAccentGrounds
import dev.lelonio.square.ui.theme.artworkGroupReference
import dev.lelonio.square.ui.theme.artworkPageReference
import dev.lelonio.square.ui.theme.readableColor
import dev.lelonio.square.ui.components.PageNote
import dev.lelonio.square.ui.components.SectionTop
import dev.lelonio.square.ui.components.TrackMenuButton
import dev.lelonio.square.ui.components.PlayingWave
import dev.lelonio.square.ui.components.UnavailableInk
import dev.lelonio.square.ui.AppNotices
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.layout

// One material for the whole section, and none of it is the app's own.
//
// Every pane here is the Engine's Content glass (`FluidListGroup(glass = true)`): it refracts the
// artwork canvas the app records before any page (`LocalFluidCanvasBackdrop`, SquareApp's
// groundGlass), which is the same picture the page paper carries. That is what the Library's chips
// already stand on, so the entry, the summary and the lists read as one sheet of the same app
// instead of near-black cards beside glass buttons. Controls are the Engine's lenses, and the
// persistent notice is a Floating pane over the artwork canvas. No tint, blur or rim is
// written here: where there is no canvas (a bare test host, API < 31) the Engine draws its
// opaque surface and the layout is unchanged.

/** Inner margin of a pane that is not a list row. */
private val PanePadding = 20.dp

/** Between the cards of the page, and between the month and what the page has to say under it. */
private val CardGap = 14.dp

/** Between the month and the notice under it. */
private val NoticeGap = 10.dp

/** A capsule while the notice is one line; a rounded pane once a large font wraps it. */
private val NoticeShape = ContinuousCornerShape(FluidRadius.Group)

/**
 * What glass standing *inside* a page may refract: the artwork canvas, recorded before any page.
 *
 * Never the chrome recording (`LocalGlassBackdrop`): at the app root that layer contains this
 * page, and a lens sampling a layer it is drawn into recurses on the render thread. Without a
 * canvas the control keeps its rim and its press response and bends nothing.
 */
@Composable
private fun pageCanvas(): GlassBackdropState = currentCanvasBackdrop() ?: rememberEmptyGlassBackdrop()

/** The section's mark: the accent lives on the icon tile, never on the pane behind a row. */
@Composable
private fun StatsTile() {
    FluidToneTile(color = MaterialTheme.colorScheme.primary) {
        Icon(PhosphorIcons.Regular.MusicNotes, contentDescription = null)
    }
}

/**
 * The same entry can be placed in both Library layouts, without moving Home or its AirPods area.
 *
 * One Content pane over the artwork canvas, like the chips above it. It must keep sampling the
 * canvas and never Library's own body recording, which contains this entry.
 */
@Composable
fun ListeningStatsLibraryEntry(onClick: () -> Unit, modifier: Modifier = Modifier) {
    FluidListGroup(modifier, glass = true) {
        FluidListRow(
            title = stringResource(R.string.listening_stats_title),
            subtitle = stringResource(R.string.listening_stats_entry),
            modifier = Modifier.testTag("listening-stats-entry"),
            leading = { StatsTile() },
            leadingTile = false,
            onClick = onClick,
        )
    }
}

/** Read-only listening summary. Artwork uses the same cached cover renderer as the library. */
@Composable
internal fun ListeningStatsPage(
    state: ListeningStatsState,
    currentMonth: YearMonth,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onReload: () -> Unit,
    onSettings: () -> Unit,
    onBack: () -> Unit,
    demo: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(),
    /** Plays one of the songs of the month; null where there is nothing to play it with. */
    onPlay: ((CatalogTrack) -> Unit)? = null,
    songs: SongsNow = SongsNow(),
    /** The history of before was damaged and is put aside: the numbers begin again, and the page says why. */
    historySetAside: Boolean = false,
) {
    // The selector goes to the month that was asked for at once; the rest of the page when it has been read.
    val asked = state.request.period
    val month = rememberShownMonth(state)
    @Suppress("NAME_SHADOWING") val state = month.state
    val period = state.request.period
    var detailsExpanded by rememberSaveable(state.request.session.access, period) { mutableStateOf(false) }
    val locale = LocalConfiguration.current.locales[0]
    val numbers = NumberFormat.getIntegerInstance(locale)
    val date = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withLocale(locale).withZone(period.zone)
    fun time(at: Long) = date.format(Instant.ofEpochMilli(at))
    fun count(value: Long) = numbers.format(value)
    // The page's own words for the two sections that open, in the app's language: they were
    // translated into all eight before the sections became `FluidDisclosureGroup`, whose own
    // words speak only Italian or English.
    val detailLabels = appDisclosureLabels(
        expand = stringResource(R.string.listening_stats_show_details),
        collapse = stringResource(R.string.listening_stats_hide_details),
    )

    val stats = (state.content as? StatsContent.Ready)?.stats
    // A summary with something in it: «partial» over an error, or with nobody signed in, said it of nothing (B-10).
    val summed = stats?.hasActivity == true
    FluidScreen(
        title = stringResource(R.string.listening_stats_title),
        onBack = onBack,
        // The sections bring their own air, as on every other page.
        itemSpacing = 0.dp,
        extraBottomPadding = contentPadding.calculateBottomPadding(),
        modifier = Modifier.fillMaxSize().padding(end = LocalPageEndInset.current).testTag("listening-stats-page"),
    ) {
        if (historySetAside) item("history-set-aside") {
            PageNote(stringResource(R.string.listening_stats_set_aside), margin = 0.dp,
                modifier = Modifier.padding(bottom = CardGap).testTag("listening-stats-set-aside")
                    .semantics { liveRegion = LiveRegionMode.Polite })
        }
        item("month") {
            Column {
                MonthSelector(asked, currentMonth, onPrevious, onNext)
                // Under the month it speaks of, and it goes with it (A2). It stood over the list, at the foot of the
                // page, where at every moment it covered a title or the numbers of a row.
                if (summed) PartialNotice(demo, Modifier.padding(top = NoticeGap).then(month.dissolve))
                // Always composed, so a change of state is announced; empty while the month has data.
                Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }.then(month.dissolve)) {
                    when (val content = state.content) {
                        StatsContent.NoAccount -> PageMessage(
                            title = stringResource(R.string.listening_stats_no_account),
                            detail = stringResource(R.string.listening_stats_no_account_detail),
                            icon = PhosphorIcons.Regular.ChartBar,
                            action = stringResource(R.string.settings),
                            onAction = onSettings,
                            modifier = Modifier.testTag("listening-stats-no-account"),
                        )
                        StatsContent.Loading -> Column(Modifier.padding(top = CardGap).testTag("listening-stats-loading")) {
                            PageNote(stringResource(R.string.listening_stats_loading), margin = 0.dp)
                            FluidLoadingBlock()
                        }
                        StatsContent.Error -> PageMessage(
                            title = stringResource(R.string.listening_stats_error),
                            detail = stringResource(R.string.listening_stats_error_detail),
                            icon = PhosphorIcons.Regular.WarningCircle,
                            action = stringResource(R.string.retry),
                            onAction = onReload,
                            modifier = Modifier.testTag("listening-stats-error"),
                        )
                        is StatsContent.Ready -> {
                            if (!content.stats.hasActivity) PageMessage(
                                title = stringResource(R.string.listening_stats_empty),
                                detail = stringResource(R.string.listening_stats_empty_detail),
                                icon = PhosphorIcons.Regular.ChartBar,
                                modifier = Modifier.testTag("listening-stats-empty"),
                            )
                        }
                    }
                }
            }
        }
        if (stats != null) {
            stats.tracks.firstOrNull()?.let { song ->
                item("song") {
                    Column(month.dissolve) {
                        SectionTitle(stringResource(R.string.listening_stats_song), margin = 0.dp)
                        SongOfTheMonth(
                            track = song.track,
                            plays = pluralStringResource(R.plurals.listening_stats_plays_value, song.plays.quantity(), count(song.plays)),
                            onClick = onPlay?.let { play -> { play(song.track) } },
                            songs = songs,
                        )
                    }
                }
            }
            item("totals") {
                val minutes = stats.measuredLocalMs / 60_000
                val underMinute = stats.measuredLocalMs in 1L..59_999L
                StatsTotals(
                    plays = count(stats.plays),
                    playsLabel = pluralStringResource(R.plurals.listening_stats_plays, stats.plays.quantity()),
                    minutes = if (underMinute) "< 1" else count(minutes),
                    minutesLabel = pluralStringResource(
                        R.plurals.listening_stats_minutes_metric, if (underMinute) 1 else minutes.quantity(),
                    ),
                    modifier = Modifier.padding(top = CardGap).then(month.dissolve),
                )
            }
            // The rows of every other list of songs, with their place before the cover and the count under the names.
            if (stats.tracks.isNotEmpty()) item("tracks") {
                Column(month.dissolve.testTag("listening-stats-tracks")) {
                    SectionTitle(stringResource(R.string.listening_stats_tracks), margin = 0.dp)
                    stats.tracks.forEachIndexed { index, track ->
                        songs.Row(
                            track = track.track,
                            onClick = onPlay?.let { play -> { play(track.track) } },
                            rank = count((index + 1).toLong()),
                            note = pluralStringResource(R.plurals.listening_stats_plays_value, track.plays.quantity(), count(track.plays)),
                            modifier = Modifier.toTheEdges(TrackRowDefaults.Inset, TrackRowDefaults.Inset),
                            margin = TrackRowDefaults.InPage,
                        )
                    }
                }
            }
            if (stats.artists.isNotEmpty()) item("artists") {
                Column(month.dissolve.testTag("listening-stats-artists")) {
                    SectionTitle(stringResource(R.string.listening_stats_artists), margin = 0.dp)
                    stats.artists.forEachIndexed { index, (name, plays) ->
                        CollectionRow(
                            title = name,
                            line = pluralStringResource(R.plurals.listening_stats_plays_value, plays.quantity(), count(plays)),
                            onClick = null,
                            rank = count((index + 1).toLong()),
                            modifier = Modifier.toTheEdges(TrackRowDefaults.Inset, TrackRowDefaults.Inset),
                            margin = TrackRowDefaults.InPage,
                        )
                    }
                }
            }
        }
        item("details") {
            // One section that opens, with everything there is to say about the numbers: its parts were rows of the
            // page that turned up and went at a stroke, next to two that opened with the engine's glass (G1-29).
            key(state.request.session.access, period) {
                val disclosure = rememberFluidDisclosureState(initiallyExpanded = detailsExpanded)
                FluidDisclosureGroup(
                    title = stringResource(R.string.listening_stats_details),
                    state = disclosure,
                    // The same glyph as the notice at the foot of the page: this row is its answer.
                    leading = { Icon(PhosphorIcons.Regular.Info, contentDescription = null, modifier = Modifier.size(20.dp)) },
                    backdrop = currentCanvasBackdrop(),
                    onExpandedChange = { detailsExpanded = it },
                    labels = detailLabels,
                    modifier = Modifier.padding(top = SectionTop).testTag("listening-stats-details-toggle"),
                ) {
                    Column(Modifier.testTag("listening-stats-coverage")) {
                        DetailTitle(R.string.listening_stats_coverage)
                        FluidListRow(
                            title = stringResource(R.string.listening_stats_partial),
                            subtitle = stringResource(R.string.listening_stats_partial_compact),
                            disclosure = false,
                        )
                        if (state.request.session.access != null) {
                            FluidListDivider()
                            FluidListRow(
                                title = stringResource(if (state.request.session.recording) R.string.listening_stats_recording_on
                                    else R.string.listening_stats_recording_off),
                                subtitle = stringResource(R.string.listening_stats_recording_compact),
                                disclosure = false,
                            )
                        }
                        if (stats != null) {
                            FluidListDivider()
                            FluidListRow(
                                title = stringResource(R.string.listening_stats_local_source), subtitle = "",
                                badge = { Text(count(stats.localPlays), style = FluidTextStyles.numeric) },
                                disclosure = false,
                            )
                            FluidListDivider()
                            FluidListRow(
                                title = stringResource(R.string.listening_stats_spotify_source), subtitle = "",
                                badge = { Text(count(stats.spotifyOnlyPlays), style = FluidTextStyles.numeric) },
                                disclosure = false,
                            )
                        }
                    }
                    Column(Modifier.testTag("listening-stats-calculation")) {
                        DetailTitle(R.string.listening_stats_calculation)
                        FluidListRow(title = stringResource(R.string.listening_stats_minutes),
                            subtitle = stringResource(R.string.listening_stats_minutes_detail), disclosure = false)
                        FluidListDivider()
                        FluidListRow(title = stringResource(R.string.listening_stats_artists),
                            subtitle = stringResource(R.string.listening_stats_artist_note), disclosure = false)
                    }
                    if (stats != null) Column(Modifier.testTag("listening-stats-receipts-anchor")) {
                        DetailTitle(R.string.listening_stats_receipts)
                        FluidSectionFootnote(
                            stringResource(R.string.listening_stats_receipts_detail),
                            Modifier.padding(horizontal = 12.dp).padding(bottom = 6.dp),
                        )
                        if (stats.recentReceipts.isEmpty()) FluidListRow(
                            title = stringResource(R.string.listening_stats_no_imports),
                            subtitle = stringResource(R.string.listening_stats_no_imports_detail),
                            disclosure = false,
                        )
                        stats.recentReceipts.forEachIndexed { index, receipt ->
                            if (index > 0) FluidListDivider()
                            val observed = if (receipt.observedFrom != null && receipt.observedUntil != null)
                                stringResource(R.string.listening_stats_observed, time(receipt.observedFrom), time(receipt.observedUntil))
                            else stringResource(R.string.listening_stats_observed_none)
                            FluidListRow(
                                title = stringResource(R.string.listening_stats_receipt_at, time(receipt.importedAt)),
                                subtitle = observed,
                                meta = stringResource(receiptStatus(receipt)),
                                disclosure = false,
                            )
                        }
                    }
                    Column(Modifier.padding(top = 10.dp)) {
                        FluidListRow(
                            title = stringResource(R.string.listening_stats_settings),
                            subtitle = stringResource(R.string.listening_stats_settings_detail),
                            onClick = onSettings,
                        )
                        // A lens like the rest of the page's controls: this is a second-order action, and a
                        // solid accent slab at the foot of a glass page would outweigh the summary itself.
                        if (state.request.session.access != null) FluidButton(
                            text = stringResource(R.string.listening_stats_reload),
                            onClick = onReload,
                            style = FluidButtonStyle.Tinted,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).testTag("listening-stats-reload"),
                            enabled = state.content != StatsContent.Loading,
                            grip = FluidPressGrip.YieldsToScroll,
                        )
                    }
                }
            }
        }
    }
}

/** One of the parts of the details, inside their glass. */
@Composable
private fun DetailTitle(text: Int) = Text(
    stringResource(text),
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.onSurface,
    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 2.dp).semantics { heading() },
)

/** The month on the page, and how it gives way to the next one. */
private class ShownMonth(val state: ListeningStatsState, val dissolve: Modifier)

/**
 * The month that is on the page, while the one asked for is being read.
 *
 * At every step of the selector the page went empty, a spinner came and went, and the next month was suddenly there
 * (G1-21): it is a read of the phone's own archive, and takes less than the eye does. So the month before stays, and
 * one dissolves into the other; a read that is slow says so after a moment. Another account's page never waits.
 */
@Composable
private fun rememberShownMonth(state: ListeningStatsState): ShownMonth {
    var shown by remember { mutableStateOf(state) }
    val strength = remember { Animatable(1f) }
    LaunchedEffect(state) {
        if (state.request.session.access == shown.request.session.access && state.request.period != shown.request.period) {
            strength.animateTo(0f, FluidMotion.fadeOut(MonthOutMs))
            if (state.content == StatsContent.Loading) delay(SlowReadMs)
        }
        shown = state
        strength.animateTo(1f, FluidMotion.fadeIn(MonthInMs))
    }
    val dissolve = remember(strength) { Modifier.graphicsLayer { alpha = strength.value } }
    // Asked here too, and not only in the effect: no frame of one account under another.
    return if (state.request.session.access != shown.request.session.access) ShownMonth(state, Modifier) else ShownMonth(shown, dissolve)
}

private const val MonthOutMs = 110
private const val MonthInMs = 180
private const val SlowReadMs = 350L

/** What is always there with a summary: that it is one. A pane of the page, and it takes no touch. */
@Composable
private fun PartialNotice(demo: Boolean, modifier: Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .glassSurface(state = pageCanvas(), tint = GlassDefaults.floatingTint(), shape = NoticeShape,
                    role = GlassRole.Floating)
                .padding(horizontal = 16.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(PhosphorIcons.Regular.Info, contentDescription = null, modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.listening_stats_partial_short), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.testTag("listening-stats-partial"))
            }
            if (demo) Text(stringResource(R.string.listening_stats_demo), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                modifier = Modifier.testTag("listening-stats-demo"))
        }
    }
}

@Composable
private fun MonthSelector(period: ListeningMonth, currentMonth: YearMonth, onPrevious: () -> Unit, onNext: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val scale = LocalDensity.current.fontScale
    // Standing alone as a heading, so it takes a capital where the language has one.
    val month = period.month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
        .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    if (maxWidth / scale < 260.dp) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(month, style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.testTag("listening-stats-month").semantics { heading() })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            MonthStep(false, true, onPrevious)
            MonthStep(true, period.month < currentMonth, onNext)
        }
    } else {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MonthStep(false, true, onPrevious)
        Text(month,
            style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).testTag("listening-stats-month").semantics { heading() })
        MonthStep(true, period.month < currentMonth, onNext)
    }
    }
    }
}

/**
 * The same lens as the page's back button and the Library's bar actions, drawn the same way.
 * The tag sits on the 48 dp target; the click, its label and its disabled state are on the lens
 * inside it, which is the node a test or TalkBack acts on.
 */
@Composable
private fun MonthStep(next: Boolean, enabled: Boolean, onClick: () -> Unit) {
    FluidGlassIconButton(
        onClick = onClick,
        modifier = Modifier.testTag(if (next) "listening-stats-next" else "listening-stats-previous"),
        backdrop = pageCanvas(),
        enabled = enabled,
        grip = FluidPressGrip.YieldsToScroll,
    ) {
        Icon(
            imageVector = if (next) PhosphorIcons.Regular.CaretRight else PhosphorIcons.Regular.CaretLeft,
            contentDescription = stringResource(if (next) R.string.listening_stats_next else R.string.listening_stats_previous),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * A real cover leads the month, with the title and count readable beside it or below it. The card is a row of songs
 * made large: it plays, has the «…» and the long press of the rows under it, and says as they do that it is the song
 * on now, or that it is not on the phone when there is no connection (A6).
 */
@Composable
private fun SongOfTheMonth(track: CatalogTrack, plays: String, onClick: (() -> Unit)?, songs: SongsNow) {
    val scale = LocalDensity.current.fontScale
    val actions = songs.menu(track)
    val current = songs.isCurrent(track)
    val missing = songs.missing(track)
    val context = LocalContext.current
    val nowPlaying = stringResource(R.string.now_playing)
    val offline = stringResource(R.string.lettore_not_offline)
    val notHere = stringResource(R.string.track_not_on_phone)
    val spoken = listOfNotNull(offline.takeIf { missing }, nowPlaying.takeIf { current }).joinToString(", ")
    FluidListGroup(
        Modifier.testTag("listening-stats-song")
            .semantics(mergeDescendants = onClick != null) { if (spoken.isNotEmpty()) stateDescription = spoken }
            .then(if (onClick == null) Modifier else Modifier.menuTile(
                { if (missing) AppNotices.say(context, notHere) else onClick() }, actions = actions)),
        glass = true,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(PanePadding).then(if (missing) Modifier.alpha(UnavailableInk) else Modifier)) {
            val stacked = maxWidth / scale < 280.dp
            val coverSize = if (stacked) 136.dp else 112.dp
            val cover: @Composable () -> Unit = {
                Box(contentAlignment = Alignment.Center) {
                    Artwork(track.artworkUrl, track.name,
                        Modifier.size(coverSize).testTag("listening-stats-song-cover"),
                        corner = FluidRadius.Card, decodeSize = coverSize)
                    if (current && songs.isPlaying()) PlayingWave(coverSize, FluidRadius.Card)
                }
            }
            val words: @Composable (Modifier) -> Unit = { place ->
                Row(place, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(track.name, style = MaterialTheme.typography.headlineSmall)
                        Text(track.artist, style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(plays, style = FluidTextStyles.numeric, color = MaterialTheme.colorScheme.primary)
                    }
                    if (actions != null) TrackMenuButton(track, actions, Modifier.dotsAtTheEdge(), releaseDate = songs.releaseDate)
                }
            }
            if (stacked) Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                cover()
                words(Modifier.fillMaxWidth())
            } else Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                cover()
                words(Modifier.weight(1f))
            }
        }
    }
}

/** The three dots, and not the air of their target, end where the card's words may. */
private fun Modifier.dotsAtTheEdge(): Modifier = layout { measurable, constraints ->
    val button = measurable.measure(constraints)
    layout(button.width - DotsAir.roundToPx(), button.height) { button.placeRelative(0, 0) }
}

private val DotsAir = 14.dp

@Composable
private fun StatsTotals(plays: String, playsLabel: String, minutes: String, minutesLabel: String, modifier: Modifier = Modifier) {
    val scale = LocalDensity.current.fontScale
    val playsColor = MaterialTheme.colorScheme.primary
    // The theme's second colour comes out of the cover as the first does, and only the first is made to be read:
    // under a blue sleeve the minutes were a dark blue on the dark. So it goes by the same rule, on the same places.
    val second = MaterialTheme.colorScheme.tertiary
    val grounds = LocalAccentGrounds.current?.words ?: listOf(artworkPageReference(), artworkGroupReference())
    val minutesColor = remember(second, grounds) { readableColor(second, grounds) }
    BoxWithConstraints(modifier.fillMaxWidth().testTag("listening-stats-totals")) {
        // The large text decides whether two metrics fit; narrow phones and large fonts stack.
        // Side by side the two panes share the taller one's height, whatever its label wraps to.
        if (maxWidth / scale >= 300.dp) Row(Modifier.height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Metric(plays, playsLabel, playsColor,
                Modifier.weight(1f).fillMaxHeight().testTag("listening-stats-plays"))
            Metric(minutes, minutesLabel, minutesColor,
                Modifier.weight(1f).fillMaxHeight().testTag("listening-stats-minutes"))
        } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Metric(plays, playsLabel, playsColor, Modifier.testTag("listening-stats-plays"))
            Metric(minutes, minutesLabel, minutesColor, Modifier.testTag("listening-stats-minutes"))
        }
    }
}

/**
 * One total: the number large, what it counts under it, on a pane of the page's glass.
 *
 * Built here rather than with `FluidMetricTile`, which draws its `detail` line even when there is
 * none (an empty line under the number) and capitalises the label with `uppercase()` in no
 * language, so a Turkish label loses its dotted capital I. Both are asked of the engine in the
 * components report («Ritocchi dopo la revisione»).
 */
@Composable
private fun Metric(value: String, label: String, color: Color, modifier: Modifier = Modifier) {
    FluidListGroup(modifier, glass = true) {
        Column(Modifier.padding(PanePadding), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(value, style = FluidTextStyles.largeNumeric, color = color)
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun Long.quantity(): Int = coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

private fun receiptStatus(receipt: HistoryCoverage): Int = when {
    receipt.status == "error" || receipt.error != null -> R.string.listening_stats_receipt_error
    receipt.missingPages -> R.string.listening_stats_receipt_missing
    receipt.truncated -> R.string.listening_stats_receipt_truncated
    receipt.observedFrom == null -> R.string.listening_stats_receipt_empty
    else -> R.string.listening_stats_receipt_partial
}
