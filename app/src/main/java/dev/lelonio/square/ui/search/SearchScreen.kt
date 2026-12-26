package dev.lelonio.square.ui.search

import dev.antigravity.fluidengine.ui.fluid.FluidButton
import androidx.compose.ui.draw.clipToBounds
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidLoadingBlock
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeActionsContainer
import dev.antigravity.fluidengine.ui.fluid.fluidOverscrollContent
import dev.antigravity.fluidengine.ui.fluid.fluidOverscrollEdge
import dev.antigravity.fluidengine.ui.fluid.rememberFluidEdgeOverscroll
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import com.adamglin.phosphoricons.regular.MagnifyingGlass
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.SearchHistoryEntry
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.data.SearchResultScope
import dev.lelonio.square.data.countOf
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.components.Artwork
import dev.lelonio.square.ui.components.TrackMenuButton
import dev.lelonio.square.ui.components.seeThroughSwipe
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.testTag
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeAction
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSwipeState
import com.adamglin.phosphoricons.regular.Queue
import com.adamglin.phosphoricons.regular.Trash
import dev.lelonio.square.ui.settings.WebApiSetup
import dev.lelonio.square.ui.theme.Ink
import dev.lelonio.square.ui.theme.InkDim
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import dev.lelonio.square.data.DownloadState
import dev.lelonio.square.ui.components.CollectionRow
import dev.lelonio.square.ui.components.PageFilters
import dev.lelonio.square.ui.components.PageMargin
import dev.lelonio.square.ui.components.PageMessage
import dev.lelonio.square.ui.components.PageNote
import dev.lelonio.square.ui.components.SectionTitle
import dev.lelonio.square.ui.components.SongRow
import dev.lelonio.square.ui.components.trackUnavailable
import com.adamglin.phosphoricons.regular.WarningCircle
import dev.lelonio.square.ui.components.Round
import dev.lelonio.square.ui.components.pageColumn
import dev.lelonio.square.ui.components.rememberWaitingRows
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.rememberSaveable

/** Which kind of result the page is showing. */
private enum class Kind(
    @StringRes val label: Int,
    /** The rows this chip pages through (L10); none for the combined page. */
    val results: dev.lelonio.square.data.SearchResultKind?,
) {
    ALL(R.string.feed_all, null),
    TRACKS(R.string.tracks, dev.lelonio.square.data.SearchResultKind.TRACKS),
    ARTISTS(R.string.artists, dev.lelonio.square.data.SearchResultKind.ARTISTS),
    ALBUMS(R.string.albums, dev.lelonio.square.data.SearchResultKind.ALBUMS),
    PLAYLISTS(R.string.playlists, dev.lelonio.square.data.SearchResultKind.PLAYLISTS),
}

/**
 * Search across tracks, artists, albums and playlists.
 *
 * The page opens on the best of each kind rather than on every track the
 * service returned: a search is answered by the first few rows or not at all,
 * and the twenty below them only ever made the artist you were actually after
 * something to scroll past. The chips are how you ask for the rest, and they
 * are the same control the home page uses for the same purpose.
 */
@Composable
fun SearchScreen(
    state: MainViewModel.SearchState,
    webApi: MainViewModel.WebApiState,
    contentPadding: PaddingValues,
    nowPlayingUri: String?,
    /** The music is going, and not only on that song. */
    playing: Boolean = false,
    /** Whether a song is on the phone, for its mark; see `TrackRow`. */
    trackDownload: (CatalogTrack) -> DownloadState = { DownloadState.None },
    /** Only what is on the phone can be played. */
    offline: Boolean = false,
    onClientIdChange: (String) -> Unit,
    onConnectWebApi: () -> Unit,
    onPlayTrack: (List<CatalogTrack>, Int) -> Unit,
    /**
     * Songs found by searching and played before, and artists, albums and
     * playlists opened from the results, newest first.
     *
     * Shown in place of the prompt on an empty box, which is where a list of
     * things somebody already wanted belongs.
     */
    history: List<SearchHistoryEntry>,
    /** Authority session (`Binding.lineage`) owning [history], so row & swipe state reset on switch. */
    historySession: String? = null,
    onClearHistory: () -> Unit,
    onEnqueue: (CatalogTrack) -> Unit,
    /** The long press on a song: the menu of a playlist's rows. */
    trackActions: (CatalogTrack) -> List<FluidContextAction> = { emptyList() },
    /** The same for a recent song, which can also be taken out of the recent searches. */
    historyTrackActions: (CatalogTrack) -> List<FluidContextAction> = trackActions,
    /** The long press on an artist, an album or a playlist, and on a recent one. */
    itemActions: (SearchItem) -> List<FluidContextAction> = { emptyList() },
    historyItemActions: (SearchItem) -> List<FluidContextAction> = itemActions,
    /** The day a song came out, for the card its «…» opens beside; see `TrackMenuButton`. */
    releaseDate: suspend (String) -> String? = { null },
    onOpenContext: (SearchItem) -> Unit,
    onRetrySearch: () -> Unit = {},
    retryOnline: Boolean = false,
    onCancelWebApi: () -> Unit = {},
    /** L10 (Square a08d90bb): the next page, asked for as the list nears its end. */
    onLoadMore: (dev.lelonio.square.data.SearchResultKind) -> Unit = {},
    /** L10 (Square 9d6f7d33): one recent search out, dragged off to the right. */
    onRemoveHistory: (SearchHistoryEntry) -> Unit = {},
    hasPendingHistoryRemoval: Boolean = false,
) {
    // A new search answers a new question, so the page goes back to showing all
    // of the answer rather than staying filtered to what the last one was about.
    // A source change must also release an artist filter before showing downloads.
    //
    // When the answer is there, and not at the letter that asks for it: until then the rows of the answer before stay,
    // and with the filter gone back to «All» over them they were rows nobody had asked for (A7). A filter chosen in the
    // meantime is chosen for the answer on its way.
    val question = "${state.resultScope} ${state.query}"
    var chosen by rememberSaveable { mutableStateOf(Kind.ALL) }
    var chosenFor by rememberSaveable { mutableStateOf(question) }
    val kind = if (state.loading || chosenFor == question) chosen else Kind.ALL
    val choose: (Kind) -> Unit = { chosen = it; chosenFor = question }
    val localResults = state.resultScope != SearchResultScope.ONLINE
    val missing: (CatalogTrack) -> Boolean = { track ->
        trackUnavailable(track.uri, offline, downloaded = trackDownload(track) == DownloadState.Done)
    }

    val overscroll = rememberFluidEdgeOverscroll()

    // L10: more of the same search as the list nears its end. Only under a
    // kind's chip: the combined page shows each kind's best few, so a second
    // page would change nothing on it. Keyed on that kind's rows, so a page
    // that brought some and still leaves the end in view asks for the next,
    // and a kind that has ended (or a page that failed) asks nothing until
    // the list is scrolled to its end again.
    val removeHistoryLabel = stringResource(R.string.remove)
    val queueLabel = stringResource(R.string.add_to_queue)
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && last >= info.totalItemsCount - LOAD_MORE_AHEAD
        }
    }
    val pagedKind = kind.results?.takeIf { !localResults }
    // Not keyed on the page on its way: a page that failed would otherwise
    // ask again the moment it ended, on every frame the end stays in view.
    val paging = pagedKind != null && state.mayPage(pagedKind)
    val pagedRows = pagedKind?.let { state.results.countOf(it) } ?: 0
    LaunchedEffect(nearEnd, pagedKind, pagedRows, paging) {
        if (nearEnd && paging && pagedKind != null && state.canLoadMore(pagedKind)) onLoadMore(pagedKind)
    }

    // Another answer is read from its top: the rows of the one before stay while it is on its way, and the list with
    // them, so it opened half way down (P2). Not at coming back to the page, which finds it where it was left. Before
    // the rows are laid out, or the first frame of the answer would still be of its middle.
    var answeredFor by rememberSaveable { mutableStateOf(question) }
    SideEffect {
        if (state.loading) return@SideEffect
        if (answeredFor != question) {
            answeredFor = question
            listState.requestScrollToItem(0)
        }
        if (chosenFor != question) choose(Kind.ALL)
    }

    // The answer to the words before these, while theirs is on its way: still there to be read, and a step back.
    val waiting = state.loading && !state.results.isEmpty

    FluidSwipeActionsContainer {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            // Keep results inside a real viewport. Lazy content padding alone
            // scrolls away, exposing rows under the clock and between controls.
            .padding(top = contentPadding.calculateTopPadding(), bottom = contentPadding.calculateBottomPadding())
            .clipToBounds()
            // The panel's room first, then the family's reading width — the same
            // pair, for the same reason, as the track list on a playlist page.
            // A result is a cover, two lines and nothing else, and a window a
            // metre wide gives it a metre of white space to the right.
            .padding(end = dev.lelonio.square.ui.theme.LocalPageEndInset.current)
            .pageColumn()
            .fluidOverscrollEdge(overscroll)
            .fluidOverscrollContent(overscroll)
            .then(rememberWaitingRows(waiting)),
        overscrollEffect = null,
    ) {
        // No field, and no title over it. Both are in the bottom bar now: the
        // search button there grows into the box you type in, which is the whole
        // point of that control, and a page that answers it by drawing a second
        // box asks which of the two is listening. What is left here is the
        // answer, which is what the page was ever for.

        if (localResults && state.query.isNotBlank()) {
            item(contentType = "scope") {
                SectionTitle(stringResource(R.string.search_downloads_scope))
            }
            if (state.resultScope == SearchResultScope.DOWNLOADS_NETWORK_FALLBACK) {
                item(contentType = "scope-explanation") {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Under its title and over the rows, not in their place: a line, at the margin of both.
                        Text(
                            stringResource(R.string.search_downloads_network_fallback),
                            style = MaterialTheme.typography.bodySmall,
                            color = InkDim,
                        )
                        if (state.retryAvailable && !state.loading && retryOnline) SearchRetry(onRetrySearch)
                    }
                }
            }
        }

        if (!localResults && !state.results.isEmpty) {
            item(contentType = "chips") {
                PageFilters(Kind.entries, kind, choose, label = { stringResource(it.label) })
            }
        }

        when {
            state.needsSetup -> item(contentType = "setup") {
                // In the settings it stands in a group, and brings that group's margin.
                Box(Modifier.padding(horizontal = PageMargin - 16.dp)) {
                    WebApiSetup(webApi, onClientIdChange, onConnectWebApi, onCancelWebApi)
                }
            }

            state.loading && !waiting -> item(contentType = "status") {
                FluidLoadingBlock(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                )
            }

            state.error != null -> item(contentType = "status") {
                PageMessage(
                    title = state.error,
                    icon = PhosphorIcons.Regular.WarningCircle,
                    action = stringResource(R.string.wf_i07_search_retry).takeIf {
                        state.retryAvailable && retryOnline &&
                            state.resultScope != SearchResultScope.DOWNLOADS_NETWORK_FALLBACK
                    },
                    onAction = onRetrySearch,
                )
            }

            // The line under the title says what can be looked for rather than being left blank.
            state.query.isBlank() && history.isEmpty() && !hasPendingHistoryRemoval -> item(contentType = "status") {
                PageMessage(
                    title = stringResource(R.string.search_prompt),
                    detail = stringResource(R.string.search_placeholder),
                    icon = PhosphorIcons.Regular.MagnifyingGlass,
                )
            }

            state.query.isBlank() -> {
                item(contentType = "history-title") {
                    // The history's own heading, with the way to empty it beside the name.
                    SectionTitle(stringResource(R.string.search_history)) {
                        FluidButton(
                            text = stringResource(R.string.clear),
                            onClick = onClearHistory,
                            style = FluidButtonStyle.Plain,
                            size = FluidButtonSize.Small,
                        )
                    }
                }
                // The songs alone are the queue a recent song plays in.
                val historyTracks = history.mapNotNull { it.track }
                items(
                    count = history.size,
                    key = { "history-${historySession.orEmpty()}-${history[it].uri}" },
                    contentType = { if (history[it].track != null) "track" else "result" },
                ) { index ->
                    val entry = history[index]
                    // L10 (Square 9d6f7d33): to the right takes it out of the
                    // recent searches, to the left still queues a song. The
                    // engine's gesture, so both are TalkBack actions too.
                    val swipe = androidx.compose.runtime.key(historySession, entry.uri) {
                        rememberFluidSwipeState()
                    }
                    val removeAction = FluidSwipeAction(
                        label = removeHistoryLabel,
                        icon = PhosphorIcons.Regular.Trash,
                        color = MaterialTheme.colorScheme.error,
                        removesItem = true,
                    ) { onRemoveHistory(entry) }
                    val track = entry.track
                    val opened = entry.context
                    if (track != null) {
                        val queueAction = FluidSwipeAction(
                            label = queueLabel,
                            icon = PhosphorIcons.Regular.Queue,
                            color = MaterialTheme.colorScheme.primary,
                        ) { onEnqueue(track) }
                        SongRow(
                            track = track,
                            isCurrent = track.uri == nowPlayingUri,
                            playing = playing,
                            download = trackDownload(track),
                            unavailable = missing(track),
                            // The list itself is the queue, as a playlist would
                            // be: playing the third song leaves the two after it
                            // to follow.
                            onClick = { onPlayTrack(historyTracks, historyTracks.indexOf(track).coerceAtLeast(0)) },
                            actions = { historyTrackActions(track) },
                            releaseDate = releaseDate,
                            modifier = Modifier
                                .testTag("search-history-row")
                                .seeThroughSwipe(swipe, startAction = removeAction, endAction = queueAction),
                        )
                    } else if (opened != null) {
                        // An artist, album or playlist opened from the results
                        // (Square): it opens again; there is nothing to queue.
                        val kind = historyKindLabel(opened.uri)
                        ItemRow(
                            title = opened.title,
                            line = kind?.let { stringResource(it) } ?: opened.subtitle,
                            artworkUrl = opened.artworkUrl,
                            round = opened.uri.startsWith(ARTIST_PREFIX),
                            onClick = { onOpenContext(opened.toSearchItem()) },
                            actions = { historyItemActions(opened.toSearchItem()) },
                            modifier = Modifier
                                .testTag("search-history-row")
                                .seeThroughSwipe(swipe, startAction = removeAction),
                        )
                    }
                }
                item(contentType = "tail") { Box(Modifier.height(24.dp)) }
            }

            state.results.isEmpty -> item(contentType = "status") {
                PageMessage(
                    title = if (localResults) stringResource(R.string.search_downloads_empty, state.query)
                        else stringResource(R.string.no_results_for, state.query),
                    detail = if (localResults) null else stringResource(R.string.wf_i14_no_results_detail),
                    icon = PhosphorIcons.Regular.MagnifyingGlass,
                )
            }

            else -> {
                val all = kind == Kind.ALL
                val categoryEmpty = when (kind) {
                    Kind.ALL -> false
                    Kind.TRACKS -> state.results.tracks.isEmpty()
                    Kind.ARTISTS -> state.results.artists.isEmpty()
                    Kind.ALBUMS -> state.results.albums.isEmpty()
                    Kind.PLAYLISTS -> state.results.playlists.isEmpty()
                }
                if (categoryEmpty) item(contentType = "category-empty") {
                    PageMessage(
                        title = stringResource(R.string.wf_i10_search_category_empty, stringResource(kind.label), state.query),
                        icon = PhosphorIcons.Regular.MagnifyingGlass,
                        action = stringResource(R.string.wf_i10_show_all),
                        onAction = { choose(Kind.ALL) },
                    )
                }
                val tracks = state.results.tracks
                    .let { if (all && !localResults) it.take(TOP_RESULTS) else it }

                if ((all || kind == Kind.TRACKS) && tracks.isNotEmpty()) {
                    item(contentType = "section") { SectionTitle(stringResource(R.string.tracks)) }
                    items(
                        count = tracks.size,
                        key = { "track-${tracks[it].uri}-$it" },
                        contentType = { "track" },
                    ) { index ->
                        val track = tracks[index]
                        val swipe = rememberFluidSwipeState()
                        val queueAction = FluidSwipeAction(
                            label = queueLabel,
                            icon = PhosphorIcons.Regular.Queue,
                            color = MaterialTheme.colorScheme.primary,
                        ) { onEnqueue(track) }
                        SongRow(
                            track = track,
                            isCurrent = track.uri == nowPlayingUri,
                            playing = playing,
                            download = trackDownload(track),
                            unavailable = missing(track),
                            onClick = { onPlayTrack(tracks, index) },
                            actions = { trackActions(track) },
                            releaseDate = releaseDate,
                            // Why this row is here, when the title does not say it.
                            note = stringResource(R.string.lyrics_match)
                                .takeIf { track.uri in state.results.lyricMatches },
                            modifier = Modifier.seeThroughSwipe(swipe, endAction = queueAction),
                        )
                    }
                }

                if (all || kind == Kind.ARTISTS) {
                    section(R.string.artists, state.results.artists, all, round = true, itemActions, onOpenContext)
                }
                if (all || kind == Kind.ALBUMS) {
                    section(R.string.albums, state.results.albums, all, round = false, itemActions, onOpenContext)
                }
                if (all || kind == Kind.PLAYLISTS) {
                    section(R.string.playlists, state.results.playlists, all, round = false, itemActions, onOpenContext)
                }
                if (state.loadingMore) item(contentType = "more") {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 16.dp).testTag("search-loading-more"),
                        contentAlignment = Alignment.Center,
                    ) { FluidSpinner(size = 24.dp, color = Ink) }
                }
                // As at the end of the history: the rows stopped there as if there were no others.
                else if (paging && pagedKind != null && state.paging?.moreFailed == true) item(contentType = "more-failed") {
                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PageNote(stringResource(R.string.wf_i07_search_more_error))
                        FluidButton(stringResource(R.string.wf_i07_search_retry), { onLoadMore(pagedKind) },
                            style = FluidButtonStyle.Tinted, grip = FluidPressGrip.YieldsToScroll)
                    }
                }

                item(contentType = "tail") { Box(Modifier.height(24.dp)) }
            }
        }
    }
    }
}

@Composable
private fun SearchRetry(onRetry: () -> Unit) {
    FluidButton(
        text = stringResource(R.string.wf_i07_search_retry), onClick = onRetry,
        style = FluidButtonStyle.Plain,
        grip = FluidPressGrip.YieldsToScroll,
    )
}

private fun LazyListScope.section(
    @StringRes title: Int,
    items: List<SearchItem>,
    /** True on the combined page, where each kind shows only its best few. */
    trimmed: Boolean,
    round: Boolean,
    actions: (SearchItem) -> List<FluidContextAction>,
    onOpen: (SearchItem) -> Unit,
) {
    if (items.isEmpty()) return
    val shown = if (trimmed) items.take(TOP_RESULTS) else items
    item(contentType = "section") { SectionTitle(stringResource(title)) }
    items(
        count = shown.size,
        key = { "$title-${shown[it].uri}" },
        contentType = { "result" },
    ) { index ->
        val item = shown[index]
        ItemRow(
            title = item.title,
            line = item.subtitle,
            artworkUrl = item.artworkUrl,
            round = round,
            onClick = { onOpen(item) },
            actions = { actions(item) },
        )
    }
}

/** An artist, an album or a playlist among the results: it opens a page, and its menu is the long press. */
@Composable
private fun ItemRow(
    title: String,
    line: String,
    artworkUrl: String?,
    round: Boolean,
    onClick: () -> Unit,
    actions: () -> List<FluidContextAction>,
    modifier: Modifier = Modifier,
) = CollectionRow(title = title, line = line, onClick = onClick, actions = actions, modifier = modifier) { size, corner ->
    Artwork(url = artworkUrl, title = title, modifier = Modifier.size(size), corner = if (round) Round else corner, decodeSize = size)
}

/** What a recent artist, album or playlist is, from its address; null for a kind the app does not name. */
@StringRes
internal fun historyKindLabel(uri: String): Int? = when {
    uri.startsWith(ARTIST_PREFIX) -> R.string.artist
    uri.startsWith("spotify:album:") -> R.string.album
    uri.startsWith("spotify:playlist:") -> R.string.playlist
    else -> null
}

private const val ARTIST_PREFIX = "spotify:artist:"

/** How many of each kind the combined page shows before the chips take over. */
private const val TOP_RESULTS = 4

/** How many rows before the end the next page is asked for (L10). */
private const val LOAD_MORE_AHEAD = 4
