// SPDX-License-Identifier: GPL-3.0-only
package dev.lelonio.square.ui.library.history

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.ClockCounterClockwise
import androidx.compose.material3.Icon
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidLoadingBlock
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.lelonio.square.R
import dev.lelonio.square.data.HistoryArchiveEntry
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Alignment
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.lelonio.square.ui.components.PageMessage
import dev.lelonio.square.ui.components.SongsNow
import dev.lelonio.square.ui.components.TrackRowDefaults
import dev.lelonio.square.ui.components.toTheEdges
import dev.lelonio.square.ui.theme.LocalPageEndInset
import com.adamglin.phosphoricons.regular.MagnifyingGlass
import com.adamglin.phosphoricons.regular.WarningCircle
import androidx.compose.material3.MaterialTheme
import dev.antigravity.fluidengine.ui.theme.FluidToneTile
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import dev.lelonio.square.ui.components.PageNote
import dev.lelonio.square.ui.components.rememberWaitingRows

/** I09 can place this same entry in Library's grid and list; the callback belongs to the host. */
@Composable
fun ListeningHistoryLibraryEntry(onClick: () -> Unit, modifier: Modifier = Modifier) {
    FluidListGroup(modifier, glass = true) {
        FluidListRow(
            title = stringResource(R.string.wf_i14_title),
            subtitle = "",
            // The tile of the statistics, right under this row: one was grey and the other of the accent.
            leading = {
                FluidToneTile(color = MaterialTheme.colorScheme.primary) {
                    Icon(PhosphorIcons.Regular.ClockCounterClockwise, contentDescription = null)
                }
            },
            leadingTile = false,
            onClick = onClick,
            modifier = Modifier.testTag("wf_i14_library_entry"),
        )
    }
}

@Composable
internal fun ListeningHistoryPage(
    state: ListeningHistoryState,
    onSearch: (String) -> Unit,
    onLoadMore: () -> Unit,
    onReload: () -> Unit,
    onBack: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    onPlay: ((HistoryArchiveEntry) -> Unit)? = null,
    /** To the page with the account, for somebody who has none here. */
    onSettings: (() -> Unit)? = null,
    songs: SongsNow = SongsNow(),
) {
    val locale = LocalConfiguration.current.locales[0]
    val zone = ZoneId.systemDefault()
    val dates = remember(locale, zone) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale).withZone(zone)
    }
    val labels = LocalFluidLabels.current.search.copy(
        search = stringResource(R.string.wf_i14_search),
        clear = stringResource(R.string.wf_i14_clear),
        close = stringResource(R.string.wf_i14_close_search),
    )
    // Keep the input/focus mounted while typing. Only the list position resets for a new query.
    key(state.request.session.access) {
        val list = rememberLazyListState()
        // Not at a song heard in the meantime, which is a row more and not another list (G1-07); nor at coming back from
        // the page of an album, which its rows can open now (A4).
        val asked = "${state.request.reload} ${state.request.query}"
        var shownFor by rememberSaveable { mutableStateOf(asked) }
        LaunchedEffect(asked) {
            if (shownFor == asked) return@LaunchedEffect
            shownFor = asked
            list.scrollToItem(0)
        }
        // Other words, and not a song heard in the meantime: that comes among the rows as they are.
        var answered by remember { mutableStateOf(asked) }
        SideEffect { if (!state.refreshing) answered = asked }
        val waiting = rememberWaitingRows(state.refreshing && answered != asked)
        FluidScreen(
            title = stringResource(R.string.wf_i14_title),
            onBack = onBack,
            listState = list,
            itemSpacing = 0.dp,
            extraBottomPadding = contentPadding.calculateBottomPadding(),
            modifier = Modifier.testTag("wf_i14_history_page").padding(end = LocalPageEndInset.current),
        ) {
            if (state.request.session.access != null) {
                item("wf_i14_search") {
                    FluidSearchField(
                        query = state.request.query, onQueryChange = onSearch,
                        placeholder = stringResource(R.string.wf_i14_search), labels = labels,
                        autoFocus = false,
                        modifier = Modifier.fillMaxWidth().testTag("wf_i14_history_search"),
                    )
                }
                item("wf_i14_scope") {
                    PageNote(stringResource(
                        if (state.request.session.recording) R.string.wf_i14_scope else R.string.wf_i14_recording_paused,
                    ), Modifier.padding(top = 10.dp, bottom = 8.dp), margin = 0.dp)
                }
            }
            when (state.phase) {
                ListeningHistoryPhase.NO_ACCOUNT -> item("wf_i14_no_account") {
                    PageMessage(
                        title = stringResource(R.string.wf_i14_no_account),
                        detail = stringResource(R.string.wf_i14_no_account_detail),
                        icon = PhosphorIcons.Regular.ClockCounterClockwise,
                        action = stringResource(R.string.settings).takeIf { onSettings != null },
                        onAction = { onSettings?.invoke() },
                    )
                }
                ListeningHistoryPhase.LOADING -> item("wf_i14_loading") { FluidLoadingBlock() }
                ListeningHistoryPhase.ERROR -> item("wf_i14_error") {
                    PageMessage(
                        title = stringResource(R.string.wf_i14_error),
                        detail = stringResource(R.string.wf_i14_error_detail),
                        icon = PhosphorIcons.Regular.WarningCircle,
                        action = stringResource(R.string.wf_i14_retry),
                        onAction = onReload,
                    )
                }
                ListeningHistoryPhase.READY -> {
                    if (state.entries.isEmpty()) item("wf_i14_empty") {
                        // Nothing for the words before these says nothing about these.
                        if (state.refreshing) FluidLoadingBlock() else {
                            val blank = state.request.query.isBlank()
                            PageMessage(
                                title = stringResource(if (blank) R.string.wf_i14_empty else R.string.wf_i14_no_results),
                                detail = stringResource(if (blank) R.string.wf_i14_empty_detail else R.string.wf_i14_no_results_detail),
                                icon = if (blank) PhosphorIcons.Regular.ClockCounterClockwise else PhosphorIcons.Regular.MagnifyingGlass,
                            )
                        }
                    }
                    items(
                        state.entries,
                        key = { "wf_i14_event:${it.event.id}" },
                        contentType = { "wf_i14_event" },
                    ) { entry ->
                        val track = entry.event.track
                        val time = remember(dates, entry.playedAt) { dates.format(Instant.ofEpochMilli(entry.playedAt)) }
                        songs.Row(
                            track = track,
                            onClick = onPlay?.let { play -> { play(entry) } },
                            note = if (entry.event.listenedMs == null)
                                stringResource(R.string.wf_i14_imported_time, time) else time,
                            modifier = waiting.toTheEdges(TrackRowDefaults.Inset, TrackRowDefaults.Inset),
                            margin = TrackRowDefaults.InPage,
                        )
                    }
                    state.next?.let { next ->
                        item("wf_i14_more") {
                            if (state.moreFailed) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PageNote(stringResource(R.string.wf_i14_more_error), margin = 0.dp)
                                    FluidButton(stringResource(R.string.wf_i14_retry), onLoadMore,
                                        style = FluidButtonStyle.Tinted, grip = FluidPressGrip.YieldsToScroll)
                                }
                            } else {
                                LaunchedEffect(state.request, next, state.refreshing) { onLoadMore() }
                                FluidLoadingBlock(minHeight = 64.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}
