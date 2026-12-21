package dev.lelonio.square.ui.search

import dev.antigravity.fluidengine.ui.fluid.FluidButton
import androidx.compose.ui.draw.clipToBounds
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleAction
import dev.antigravity.fluidengine.ui.fluid.FluidLoadingBlock
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeActionsContainer
import dev.antigravity.fluidengine.ui.fluid.fluidOverscrollContent
import dev.antigravity.fluidengine.ui.fluid.fluidReadingWidth
import dev.antigravity.fluidengine.ui.fluid.fluidOverscrollEdge
import dev.antigravity.fluidengine.ui.fluid.rememberFluidEdgeOverscroll
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidEmptyStateDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import com.adamglin.phosphoricons.regular.MagnifyingGlass
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.VerbatimTtsAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withAnnotation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.SearchHistoryEntry
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.data.SearchResultScope
import dev.lelonio.square.data.countOf
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.components.Artwork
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
import dev.lelonio.square.ui.theme.inkOn
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.DotsThree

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
    /** Opens the same track sheet the library rows open. */
    onTrackMenu: (CatalogTrack) -> Unit,
    onOpenContext: (SearchItem) -> Unit,
    onRetrySearch: () -> Unit = {},
    retryOnline: Boolean = false,
    onCancelWebApi: () -> Unit = {},
    /** L10 (Square a08d90bb): the next page, asked for as the list nears its end. */
    onLoadMore: (dev.lelonio.square.data.SearchResultKind) -> Unit = {},
    /** L10 (Square 9d6f7d33): one recent search out, dragged off to the right. */
    onRemoveHistory: (SearchHistoryEntry) -> Unit = {},
    hasPendingHistoryRemoval: Boolean = false,
    /** The menu of a recent song, which can also take it out; the track menu otherwise. */
    onHistoryMenu: ((CatalogTrack) -> Unit)? = null,
) {
    var kind by remember(state.query, state.resultScope) { mutableStateOf(Kind.ALL) }
    // A new search answers a new question, so the page goes back to showing all
    // of the answer rather than staying filtered to what the last one was about.
    // A source change must also release an artist filter before showing downloads.
    val localResults = state.resultScope != SearchResultScope.ONLINE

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
            .fluidReadingWidth()
            .fluidOverscrollEdge(overscroll)
            .fluidOverscrollContent(overscroll),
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
                    Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Message(stringResource(R.string.search_downloads_network_fallback))
                            if (state.retryAvailable && !state.loading && retryOnline) SearchRetry(onRetrySearch)
                        }
                    }
                }
            }
        }

        if (!localResults && !state.results.isEmpty && !state.loading) {
            item(contentType = "chips") {
                KindRow(kind) { kind = it }
            }
        }

        when {
            state.needsSetup -> item(contentType = "setup") {
                WebApiSetup(webApi, onClientIdChange, onConnectWebApi, onCancelWebApi)
            }

            state.loading -> item(contentType = "status") {
                FluidLoadingBlock(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                )
            }

            // The server's sentence, often two lines long: a quiet centred line,
            // as it was, and not a bold heading flush left (which is what
            // `FluidEmptyState` makes of it without an illustration).
            state.error != null -> item(contentType = "status") {
                StatusBox {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Message(state.error)
                        if (state.retryAvailable && retryOnline &&
                            state.resultScope != SearchResultScope.DOWNLOADS_NETWORK_FALLBACK) SearchRetry(onRetrySearch)
                    }
                }
            }

            // The empty search page, which is the engine's empty state with its
            // symbol: the symbol centres it, and the line under the title says
            // what can be looked for rather than being left blank.
            state.query.isBlank() && history.isEmpty() && !hasPendingHistoryRemoval -> item(contentType = "status") {
                FluidEmptyState(
                    title = stringResource(R.string.search_prompt),
                    detail = stringResource(R.string.search_placeholder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp, vertical = 28.dp),
                    illustration = { EmptySymbol() },
                )
            }

            state.query.isBlank() -> {
                item(contentType = "history-title") {
                    HistoryTitle(onClear = onClearHistory)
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
                        ResultRow(
                            title = track.name,
                            subtitle = track.artist,
                            artworkUrl = track.artworkUrl,
                            highlighted = track.uri == nowPlayingUri,
                            round = false,
                            // The list itself is the queue, as a playlist would
                            // be: playing the third song leaves the two after it
                            // to follow.
                            onClick = { onPlayTrack(historyTracks, historyTracks.indexOf(track).coerceAtLeast(0)) },
                            onMenu = { (onHistoryMenu ?: onTrackMenu)(track) },
                            contextActions = { trackActions(track) },
                            explicit = track.explicit,
                            modifier = Modifier
                                .testTag("search-history-row")
                                .seeThroughSwipe(swipe, startAction = removeAction, endAction = queueAction),
                        )
                    } else if (opened != null) {
                        // An artist, album or playlist opened from the results
                        // (Square): it opens again; there is nothing to queue.
                        val kind = historyKindLabel(opened.uri)
                        ResultRow(
                            title = opened.title,
                            subtitle = kind?.let { stringResource(it) } ?: opened.subtitle,
                            artworkUrl = opened.artworkUrl,
                            highlighted = false,
                            round = opened.uri.startsWith(ARTIST_PREFIX),
                            onClick = { onOpenContext(opened.toSearchItem()) },
                            onMenu = null,
                            modifier = Modifier
                                .testTag("search-history-row")
                                .seeThroughSwipe(swipe, startAction = removeAction),
                        )
                    }
                }
                item(contentType = "tail") { Box(Modifier.height(24.dp)) }
            }

            // Nothing found online is a heading and a reason, with the symbol;
            // nothing found among the downloads is already two sentences (what
            // was searched, and where), so it stays the quiet centred line.
            state.results.isEmpty -> item(contentType = "status") {
                if (localResults) {
                    StatusBox { Message(stringResource(R.string.search_downloads_empty, state.query)) }
                } else {
                    FluidEmptyState(
                        title = stringResource(R.string.no_results_for, state.query),
                        detail = stringResource(R.string.wf_i14_no_results_detail),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 32.dp, vertical = 28.dp),
                        illustration = { EmptySymbol() },
                    )
                }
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
                // A sentence with a way out under it: the centred line and the
                // plain button, as before the components pass.
                if (categoryEmpty) item(contentType = "category-empty") {
                    StatusBox {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Message(stringResource(R.string.wf_i10_search_category_empty,
                                stringResource(kind.label), state.query))
                            FluidButton(
                                text = stringResource(R.string.wf_i10_show_all),
                                onClick = { kind = Kind.ALL },
                                style = FluidButtonStyle.Plain,
                                grip = FluidPressGrip.YieldsToScroll,
                            )
                        }
                    }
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
                        ResultRow(
                            title = track.name,
                            subtitle = track.artist,
                            artworkUrl = track.artworkUrl,
                            highlighted = track.uri == nowPlayingUri,
                            round = false,
                            onClick = { onPlayTrack(tracks, index) },
                            // Only tracks have one: an artist row opens a
                            // page, and there is nothing to queue, add or
                            // share about it that the page does not do
                            // better.
                            onMenu = { onTrackMenu(track) },
                            contextActions = { trackActions(track) },
                            badge = stringResource(R.string.lyrics_match)
                                .takeIf { track.uri in state.results.lyricMatches },
                            explicit = track.explicit,
                            modifier = Modifier.seeThroughSwipe(swipe, endAction = queueAction),
                        )
                    }
                }

                if (all || kind == Kind.ARTISTS) {
                    section(R.string.artists, state.results.artists, all, round = true, onOpenContext)
                }
                if (all || kind == Kind.ALBUMS) {
                    section(R.string.albums, state.results.albums, all, round = false, onOpenContext)
                }
                if (all || kind == Kind.PLAYLISTS) {
                    section(R.string.playlists, state.results.playlists, all, round = false, onOpenContext)
                }
                if (state.loadingMore) item(contentType = "more") {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 16.dp).testTag("search-loading-more"),
                        contentAlignment = Alignment.Center,
                    ) { FluidSpinner(size = 24.dp, color = Ink) }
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

/** The same chips the home page filters with; see the note there. */
@Composable
private fun KindRow(selected: Kind, onSelect: (Kind) -> Unit) {

    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
    ) {
        items(Kind.entries.toList(), key = { it.name }) { entry ->
            dev.antigravity.fluidengine.ui.fluid.FluidChip(
                label = stringResource(entry.label),
                selected = entry == selected,
                onClick = { onSelect(entry) },
            )
        }
    }
}

private fun LazyListScope.section(
    @StringRes title: Int,
    items: List<SearchItem>,
    /** True on the combined page, where each kind shows only its best few. */
    trimmed: Boolean,
    round: Boolean,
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
        ResultRow(
            title = item.title,
            subtitle = item.subtitle,
            artworkUrl = item.artworkUrl,
            highlighted = false,
            round = round,
            onClick = { onOpen(item) },
            onMenu = null,
        )
    }
}

/** The history's own heading, with the way to empty it beside the name. */
@Composable
private fun HistoryTitle(onClear: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FluidSectionHeader(
            // The reader's locale, not Locale.ROOT's: a Turkish "i" capitalises to "İ".
            title = stringResource(R.string.search_history).uppercase(LocalConfiguration.current.locales[0]),
            modifier = Modifier.weight(1f),
        )
        FluidButton(
            text = stringResource(R.string.clear),
            onClick = onClear,
            style = FluidButtonStyle.Plain,
            size = FluidButtonSize.Small,
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    FluidSectionHeader(
        title = text.uppercase(LocalConfiguration.current.locales[0]),
        modifier = Modifier.padding(start = 20.dp, end = 24.dp, top = 14.dp, bottom = 4.dp),
    )
}

@OptIn(ExperimentalTextApi::class)
@Composable
private fun ResultRow(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    highlighted: Boolean,
    round: Boolean,
    onClick: () -> Unit,
    onMenu: (() -> Unit)?,
    contextActions: (() -> List<FluidContextAction>)? = null,
    /**
     * Why this row is here, when the title does not say it.
     *
     * Shown with the row labels rather than adding a tall card: a list stays compact and scannable.
     */
    badge: String? = null,
    /** The explicit rating belongs to the artist line, as in a playlist. */
    explicit: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val artwork: @Composable () -> Unit = {
        Artwork(url = artworkUrl, title = title, modifier = Modifier.size(48.dp),
            corner = if (round) 24.dp else 8.dp, decodeSize = 48.dp)
    }
    val menu: (@Composable () -> Unit)? = onMenu?.let { open ->
        {
            FluidCapsuleAction(
                icon = PhosphorIcons.Regular.DotsThree,
                contentDescription = stringResource(R.string.more),
                onClick = open,
                tint = InkDim,
                size = 48.dp,
                grip = FluidPressGrip.YieldsToScroll,
            )
        }
    }
    val row = modifier.padding(horizontal = 8.dp)
    val heading = if (highlighted) AnnotatedString(title, SpanStyle(color = accent)) else AnnotatedString(title)
    // R38 accepts styled subtitles. Keep the rating on the artist's line
    // and reserve the row's label slot for lyric matches on every result.
    val artist = if (explicit) {
        val rating = stringResource(R.string.explicit_content)
        val background = MaterialTheme.colorScheme.onSurfaceVariant
        buildAnnotatedString {
            withStyle(SpanStyle(color = inkOn(background), background = background, fontWeight = FontWeight.Bold)) {
                withAnnotation(VerbatimTtsAnnotation(rating)) { append("\u2009E\u2009") }
            }
            append("\u00a0")
            append(subtitle)
        }
    } else AnnotatedString(subtitle)
    FluidListRow(
        title = heading,
        subtitle = artist,
        titleMaxLines = 1,
        subtitleMaxLines = 1,
        leading = artwork,
        leadingTile = false,
        labels = if (badge == null) null else ({ FluidStatusBadge(label = badge, tone = FluidTone.Neutral) }),
        badge = menu,
        disclosure = false,
        onClick = onClick,
        contextActions = contextActions,
        modifier = row,
    )
}

@Composable
private fun Message(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = InkDim,
        textAlign = TextAlign.Center,
    )
}

/** The room a status takes in the list, with what it says in the middle. */
@Composable
private fun StatusBox(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 220.dp)
            .padding(horizontal = 32.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** The symbol over the search page's empty states, at the engine's size for one. */
@Composable
private fun EmptySymbol() {
    FluidIcon(
        imageVector = PhosphorIcons.Regular.MagnifyingGlass,
        contentDescription = null,
        size = FluidEmptyStateDefaults.IconSize,
    )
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
