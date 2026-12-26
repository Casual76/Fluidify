package dev.lelonio.square.ui.library

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.fluidOverscrollContent
import dev.antigravity.fluidengine.ui.fluid.fluidOverscrollEdge
import dev.antigravity.fluidengine.ui.fluid.FluidCollapsingTitle
import dev.antigravity.fluidengine.ui.fluid.FluidCollapsingTopBar
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidTitleCollapse
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.fluidTitleCollapseOrigin
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberCombinedGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidCollapseScroll
import dev.antigravity.fluidengine.ui.fluid.rememberFluidTitleCollapse
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidEdgeOverscroll
import androidx.compose.animation.togetherWith
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidTone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.lelonio.square.ui.theme.artworkGroupColors
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.sortedByRecentlyOpened
import dev.lelonio.square.data.withLocalFilesFirst
import dev.lelonio.square.data.withPinnedFirst
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.loadingSemantics
import dev.lelonio.square.ui.components.Artwork
import dev.lelonio.square.ui.components.PlaylistCover
import dev.lelonio.square.ui.components.menuTile
import dev.lelonio.square.ui.components.accountButton
import dev.lelonio.square.ui.components.panelRoom
import dev.lelonio.square.ui.theme.Ink
import dev.lelonio.square.ui.theme.InkDim
import dev.lelonio.square.ui.theme.softShadow
import androidx.compose.ui.platform.LocalContext
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.fill.PushPin
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.SortAscending
import com.adamglin.phosphoricons.regular.SortDescending
import com.adamglin.phosphoricons.regular.ListBullets
import com.adamglin.phosphoricons.regular.Plugs
import com.adamglin.phosphoricons.regular.Plus
import com.adamglin.phosphoricons.regular.SquaresFour
import dev.lelonio.square.ui.components.CollectionKind
import dev.lelonio.square.ui.components.CollectionRow
import dev.lelonio.square.ui.components.PageFilters
import dev.lelonio.square.ui.components.PageMargin
import dev.lelonio.square.ui.components.PageMessage
import dev.lelonio.square.ui.components.SectionTitle
import dev.lelonio.square.ui.components.TrackRowDefaults
import dev.lelonio.square.ui.components.toTheEdges
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalDensity
import com.adamglin.phosphoricons.regular.ArrowCircleDown
import com.adamglin.phosphoricons.regular.MusicNotes
import com.adamglin.phosphoricons.regular.User
import com.adamglin.phosphoricons.regular.VinylRecord
import dev.lelonio.square.ui.components.PageFailure
import dev.lelonio.square.ui.components.Round
import dev.lelonio.square.ui.components.Shelf
import dev.lelonio.square.ui.components.TileCorner
import dev.lelonio.square.ui.components.TileShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height

/**
 * What the library is asked to show: the filter, and the words in its search. In memory only, as a playlist's are; see
 * PlaylistPageMemory.
 */
class LibraryPageMemory {
    var query by mutableStateOf("")
    internal var filter by mutableStateOf(Filter.ALL)
}

/**
 * That memory for as long as the page is in the stack, on screen or under others, and only for who was in when it was
 * made: somebody else finds it new, even if the library was covered all the while. The network going and coming back is
 * the same sign-in, and changes nothing.
 */
internal class LibraryPageMemories : androidx.lifecycle.ViewModel() {
    private var owner: String? = null
    private var memory = LibraryPageMemory()

    /** [session] is the sign-in (`Binding.lineage`), null with nobody in. */
    fun of(session: String?): LibraryPageMemory {
        if (session != owner) {
            owner = session
            memory = LibraryPageMemory()
        }
        return memory
    }
}

/** How long one filter dissolves into the next. */
private const val FILTER_FADE_MS = 180

/** How the playlists are arranged. */
private enum class Layout { GRID, LIST }

/** What the library is sorted by. */
private enum class Order(val key: String, @StringRes val label: Int) {
    RECENT("recent", R.string.recently_opened),
    NAME("name", R.string.name),
    ADDED("added", R.string.spotify_order),
}

/**
 * Which kind of thing the library is showing.
 *
 * The chips used to be the sort, which put the three least-used controls in the
 * most prominent place on the screen and left no way at all to say "only
 * albums". The sort is a menu now; the chips answer the question a library is
 * actually asked, which is what am I looking at.
 */
internal enum class Filter(@StringRes val label: Int, @PluralsRes val count: Int) {
    ALL(R.string.library_all, R.plurals.item_count),
    PLAYLISTS(R.string.playlists, R.plurals.playlist_count),
    ARTISTS(R.string.artists, R.plurals.artist_count),
    ALBUMS(R.string.albums, R.plurals.album_count),

    /**
     * What can be played with no connection.
     *
     * A filter rather than a page of its own, because it is the same question
     * the other chips ask — what am I looking at — and because a downloaded
     * playlist is still a playlist: it sorts, pins and opens like the rest.
     */
    DOWNLOADS(R.string.downloads, R.plurals.download_count),
}

/**
 * Every playlist on the account.
 *
 * Rewritten alongside the home page and for the same reason: this was a plain
 * Material list with a divider between every row, which is the one thing on
 * screen that cannot be made of glass. It is now the same material as the rest —
 * and, being the screen you come to when you know what you are looking for, it
 * gets the controls the home page has no room for: a grid, and a sort.
 */
@Composable
fun LibraryScreen(
    state: MainViewModel.UiState,
    contentPadding: PaddingValues,
    /**
     * The artwork wash on its own, for the bar the title docks into.
     *
     * Not the page-wide recording: that one contains this bar, and glass
     * blurring a photograph of itself is the one thing this material cannot do.
     */
    ground: GlassBackdropState,
    onLogIn: () -> Unit,
    onRetry: () -> Unit,
    onOpenPlaylist: (CatalogPlaylist) -> Unit,
    /** The way into the settings when signed out; see the note in the LoggedOut branch. */
    onOpenSettings: () -> Unit = {},
    /** URIs most recently opened first; see PlaylistOrderStore. */
    playlistOrder: List<String>,
    /** URIs the listener pinned to the top; see PinnedPlaylistStore. */
    pinned: List<String> = emptyList(),
    /** False when the source cannot be written to; see MusicBackend. */
    canEdit: Boolean = false,
    onCreatePlaylist: () -> Unit = {},
    /**
     * What a long press on a playlist offers. Built by the caller — it owns
     * the pin store and the rename/delete plumbing — and served here through
     * the engine's context menu, which lifts the pressed row itself.
     */
    playlistActions: (CatalogPlaylist) -> List<dev.antigravity.fluidengine.ui.fluid.FluidContextAction> =
        { emptyList() },
    /** The artists the account follows; empty leaves the shelf out entirely. */
    artists: List<dev.lelonio.square.data.SearchItem> = emptyList(),
    onOpenArtist: (dev.lelonio.square.data.SearchItem) -> Unit = {},
    /** What a long press on one of them offers, as on a playlist. */
    artistActions: (dev.lelonio.square.data.SearchItem) -> List<dev.antigravity.fluidengine.ui.fluid.FluidContextAction> =
        { emptyList() },
    /** The albums the account has saved; see MainViewModel.savedAlbums. */
    albums: List<CatalogPlaylist> = emptyList(),
    /** Which pages are kept offline, for the Downloads chip. */
    downloaded: Set<String> = emptySet(),
    /** False when the listener's own key is not connected: the second road to the two lists below. */
    webApiConnected: Boolean = true,
    /** Asked for and not had: only then would a key help. The account's own sign-in reads them first (CA-7). */
    artistsMissing: Boolean = false,
    albumsMissing: Boolean = false,
    /** False until the answer is in: a list nobody has read yet is not an empty one. */
    artistsRead: Boolean = true,
    albumsRead: Boolean = true,
    onConnectWebApi: () -> Unit = {},
    /**
     * The shelf of songs downloaded on their own, or null when there are none.
     *
     * Only ever shown under the Downloads chip: it is not something the account
     * has, it is something this phone made, and it would be an odd stranger
     * among the playlists everywhere else.
     */
    downloadedSongs: CatalogPlaylist? = null,
    /** Account-scoped download owners, including collections no longer saved/followed. */
    downloadedCollections: List<CatalogPlaylist> = emptyList(),
    /** Optional until the isolated listening-stats design is accepted. */
    onOpenListeningStats: (() -> Unit)? = null,
    /** Retained account listens, independent of the collection filters/search. */
    onOpenListeningHistory: (() -> Unit)? = null,
    /** The listener explicitly forbids Spotify traffic; retry must not imply leaving this mode. */
    manualOffline: Boolean = false,
    /** Signed in, library or not: a failure without an account offers the way in, not «Retry» (CA-1). */
    signedIn: Boolean = true,
    /** What there is to say of the network, above the rows. */
    networkLine: dev.lelonio.square.ui.components.PagesLine? = dev.lelonio.square.ui.components.pagesLine(state,
        dev.lelonio.square.playback.OfflineMode.Reason.MANUAL.takeIf { manualOffline }),
    /** Turns the listener's own offline switch back off. */
    onLeaveOffline: () -> Unit = {},
    /** False when the phone has no network that works: signing in would only fail. */
    network: Boolean = true,
    /** What was being looked for; the page's own entry keeps it, see [LibraryPageMemories]. */
    pageMemory: LibraryPageMemory = remember { LibraryPageMemory() },
) {
    when (state) {
        MainViewModel.UiState.LoggedOut -> Centered {
            // The name large and the line under it centred, as the page around them
            // is. A `FluidEmptyState` with no illustration set both flush left.
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displayLarge)
            Text(
                stringResource(R.string.unofficial_client),
                style = MaterialTheme.typography.bodyMedium,
                color = InkDim,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 40.dp),
            )
            if (!network) Text(
                stringResource(R.string.senza_rete_accesso),
                style = MaterialTheme.typography.bodyMedium,
                color = Ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 40.dp),
            )
            GlassAction(stringResource(R.string.log_in_with_spotify), onLogIn)
            // A way out of this page that is not the one button on it.
            //
            // Signed out there is no header, so there is no way into the settings at all: somebody
            // who picked the wrong account, or skipped the guide, has exactly one door and it leads
            // to a service they may not want. Quieter than the button above it, because it is not
            // what most people came here to do.
            FluidButton(
                text = stringResource(R.string.settings),
                onClick = onOpenSettings,
                style = FluidButtonStyle.Plain,
            )
        }

        MainViewModel.UiState.Connecting,
        MainViewModel.UiState.Loading,
        -> Centered {
            FluidSpinner(
                modifier = Modifier.loadingSemantics(),
                size = 36.dp, color = Ink,
            )
            GlassAction(stringResource(R.string.settings), onOpenSettings)
        }

        // No «Log out» here either: see Home's (F-14, G1-06).
        is MainViewModel.UiState.Failed -> Centered {
            PageFailure(state.message, signedIn, onRetry, onLogIn, onOpenSettings,
                remedy = if (state.leaveOffline) stringResource(R.string.senza_rete_torna_online) to onLeaveOffline else null)
        }

        is MainViewModel.UiState.Ready -> {
            // Both are the listener's own decision about their library rather
            // than a mode of this screen, so they are read from where they were
            // left and written as they change; see LibraryViewStore.
            val appContext = LocalContext.current.applicationContext
            val view = remember(appContext) {
                (appContext as dev.lelonio.square.SquareApplication).libraryView
            }
            var layout by remember { mutableStateOf(if (view.grid) Layout.GRID else Layout.LIST) }
            var order by remember {
                mutableStateOf(Order.entries.firstOrNull { it.key == view.order } ?: Order.RECENT)
            }
            // Kept with the page, like how far it had scrolled: an album opened from an artist takes the library off
            // the composition, and coming back found «All» and nothing in the search.
            var filter by pageMemory::filter
            // The downloads' notification asks for this page of the library; see DownloadsPageRequest.
            val downloadsAsked by dev.lelonio.square.ui.downloads.DownloadsPageRequest.pending.collectAsStateWithLifecycle()
            LaunchedEffect(downloadsAsked) {
                if (!downloadsAsked) return@LaunchedEffect
                filter = Filter.DOWNLOADS
                pageMemory.query = ""
                dev.lelonio.square.ui.downloads.DownloadsPageRequest.consume()
            }
            var query by pageMemory::query
            val matchingArtists = remember(artists, query) {
                // C14 (Square 2993ad55): a followed artist listed twice would
                // give the shelf below two rows with one key, and that crashes.
                artists.distinctBy { it.uri }.filter { i09CollectionNameMatches(it.title, query) }
            }
            var descending by remember { mutableStateOf(view.descending) }
            val onOrderChosen: (Order) -> Unit = {
                order = it
                view.order = it.key
            }
            // The sort is the engine's select (Salto Estetico, F8.145): the button and the list it
            // opens are one body of glass, the list growing out of the button. It holds the one
            // choice a select can hold, the criterion; the direction is a switch beside it, as the
            // two were two sections of the old menu. Both are written where they always were.
            val onToggleDescending: () -> Unit = {
                descending = !descending
                view.descending = descending
            }

            val artistItems = remember(artists) {
                artists.map { artist ->
                    CatalogPlaylist(
                        uri = artist.uri,
                        name = artist.title,
                        artworkUrl = artist.artworkUrl,
                    )
                }
            }

            // What the chips are asking for, before any sorting. Computed per
            // filter *inside* the animated swap below, so the page on its way
            // out keeps showing its own list instead of the new one.
            fun shownFor(which: Filter): List<CatalogPlaylist> = when (which) {
                Filter.ALL -> state.playlists + albums
                Filter.PLAYLISTS -> state.playlists
                Filter.ALBUMS -> albums
                Filter.ARTISTS -> artistItems
                // The index is authoritative for kept collections. It also contains
                // albums/artists/playlists never saved or followed on Spotify.
                Filter.DOWNLOADS -> i09DownloadedCollections(
                    state.playlists + albums + artistItems, downloaded,
                    downloadedCollections, downloadedSongs,
                )
            }

            fun sortedFor(which: Filter): List<CatalogPlaylist> {
                val shown = i09FilterCollectionsByName(shownFor(which), query)
                return when (order) {
                    Order.RECENT -> shown.sortedByRecentlyOpened(playlistOrder)
                    Order.NAME -> shown.sortedWith(
                        compareBy(String.CASE_INSENSITIVE_ORDER) { it.name },
                    )
                    // The order the account added them, which is what the
                    // rootlist arrives in.
                    Order.ADDED -> shown
                }
                    // The direction belongs to the sort rather than beside it:
                    // reversing "recently opened" is "least recently", and a
                    // separate control for that would be a second sort.
                    .let { if (descending) it.reversed() else it }
                    // Pinning outranks the sort: it is the one instruction the
                    // listener gave about this list themselves.
                    .withPinnedFirst(pinned)
                    // And the phone's own music outranks that, because it is
                    // not a playlist competing for a place: it is a fixed shelf
                    // of the library, and one nobody has opened yet would
                    // otherwise sit sixtieth among lists they have.
                    //
                    // Not under the Downloads chip, where the local files shelf
                    // is not shown at all: those are somebody else's files that
                    // happen to be on the phone, which is a different thing
                    // from music this app was told to keep.
                    .let { if (which == Filter.DOWNLOADS) it else it.withLocalFilesFirst() }
                    // C14 (Square 2993ad55, from Hector Zambrano's fix): once
                    // more at the end, because every row below is keyed on its
                    // address and a list that holds one twice does not draw, it
                    // crashes. Spotify can hand the same playlist back twice,
                    // and a paged list can repeat an album or an artist.
                    .libraryRowsOnce()
            }

            // Hoisted out of the swap below, so the heading can read the
            // scroll whichever shape the library is wearing. The copy on its
            // way out shares the position for the length of a fade, which is
            // shorter than it takes to notice.
            val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
            val rowsState = androidx.compose.foundation.lazy.rememberLazyListState()
            val chipsScroll = rememberScrollState()
            // Read once for both backdrops below, and read here so the lambdas
            // they are given stay cheap.
            val scrolling by remember {
                derivedStateOf { gridState.isScrollInProgress || rowsState.isScrollInProgress }
            }

            val gridScroll = rememberFluidCollapseScroll(gridState)
            val rowsScroll = rememberFluidCollapseScroll(rowsState)
            val title = stringResource(R.string.library)
            val collapse = rememberFluidTitleCollapse(
                title = title,
                scroll = if (layout == Layout.GRID) gridScroll else rowsScroll,
            )
            // This page's own body, recorded on its own; with the ground under
            // it that is an opaque image with no chrome in it, which is the one
            // thing the bar is allowed to blur.
            val bodyGlass = rememberGlassBackdrop()
            val barBackdrop = rememberCombinedGlassBackdrop(ground, bodyGlass)

            // The sort's select draws its list here, in the page's own window (Salto Estetico):
            // left to itself it would open a pop-up window, where the list cannot be the same body
            // of glass as the button it grows out of.
            dev.antigravity.fluidengine.ui.fluid.FluidSelectHost(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .fluidTitleCollapseOrigin(collapse),
            ) {
            Column(Modifier.fillMaxSize()) {
                // The bottom edge gives only when the shown list can scroll (AC-V1, as in
                // Settings): a short library, or a search with few results, otherwise pulled its
                // rows up past the end and under the title, which stops below the bar.
                val overscroll = rememberFluidEdgeOverscroll(canScroll = {
                    if (layout == Layout.GRID) gridState.canScrollForward || gridState.canScrollBackward
                    else rowsState.canScrollForward || rowsState.canScrollBackward
                })

            val panel = dev.lelonio.square.ui.theme.LocalPageEndInset.current
            val listPadding = PaddingValues(
                    start = PageMargin,
                    // The panel, when there is one. Content padding, so the page
                    // goes on drawing under it and only what you reach stops
                    // short; see LocalPageEndInset.
                    end = PageMargin + panel,
                    top = FluidScreenDefaults.topBarHeight(),
                    bottom = contentPadding.calculateBottomPadding(),
                )

                // The swap the chips ask for, animated the way the home
                // page's feed already is: the new list rises in as the old one
                // fades, instead of the contents snapping under a chip that
                // did animate.
                androidx.compose.animation.AnimatedContent(
                    // The shape as well as the filter: the grid became the list at a stroke (G1-29).
                    targetState = filter to layout,
                    // A dissolve, and nothing else.
                    //
                    // It used to slide in from a fourteenth of the page below
                    // while the outgoing copy faded twice as fast: the two were
                    // never at the same opacity at the same moment, so the
                    // change read as a jump followed by the new page climbing
                    // into place. Worse, the slide re-laid-out a whole grid of
                    // glass tiles on every frame of it, on top of the outgoing
                    // grid still being drawn — which is where the stutter came
                    // from. Equal, overlapping fades cost one extra layer for a
                    // fifth of a second and move nothing.
                    transitionSpec = {
                        androidx.compose.animation.fadeIn(FluidMotion.fadeIn(FILTER_FADE_MS))
                            .togetherWith(
                                androidx.compose.animation.fadeOut(FluidMotion.fadeOut(FILTER_FADE_MS)),
                            )
                            .using(
                                androidx.compose.animation.SizeTransform(clip = false),
                            )
                    },
                    label = "library filter",
                    modifier = Modifier
                        .fillMaxSize()
                        // Held still while the list is moving.
                        //
                        // Both of these record the whole page into a layer for
                        // the glass to sample, and recording is one full
                        // traversal of the subtree per frame — the dominant
                        // cost of a fling, measured and written up in
                        // LayerBackdropModifier. A list under the finger is
                        // exactly when that is most expensive and least worth
                        // paying: what is lost is a reflection that stops
                        // sliding for the length of the fling, under a blur
                        // heavy enough that it does not read as stopping.
                        .glassBackdropSource(bodyGlass, frozen = { scrolling }),
                ) { (shownFilter, shownLayout) ->
                // Only where it is the answer to what is on screen: a list that is there, or is still
                // being read, has no need of a key, and a standing warning that does not apply is how
                // people learn to stop reading them.
                val needsKey = !webApiConnected && !state.offline && !state.stale && when (shownFilter) {
                    Filter.ARTISTS -> artistsMissing
                    Filter.ALBUMS -> albumsMissing
                    else -> false
                }
                // Whether there is a line to say over the rows: what [LibraryNotices] is handed below, and nothing else.
                val noticed = networkLine != null || needsKey
                // `downloaded` and `downloadedSongs` belong in here as much
                // as in the outer one: without them the Downloads chip went on
                // showing the list it had when it was opened, and a download
                // finishing under it changed nothing.
                val playlists = remember(
                    state.playlists, albums, artistItems, shownFilter,
                    playlistOrder, pinned, order, descending,
                    downloaded, downloadedSongs, downloadedCollections, query,
                ) { sortedFor(shownFilter) }
                // Nothing under this filter, and it is known: said, instead of a count of nothing over a blank page
                // (G1-24). While searching the glass of the search says it.
                val empty = playlists.isEmpty() && query.isBlank() && !needsKey && when (shownFilter) {
                    Filter.ALL -> matchingArtists.isEmpty() && artistsRead && albumsRead
                    Filter.ARTISTS -> artistsRead
                    Filter.ALBUMS -> albumsRead
                    else -> true
                }
                when (shownLayout) {
                    Layout.GRID -> LazyVerticalGrid(
                        // By tile size, not by a count.
                        //
                        // Two was right on a phone and is the whole reason the
                        // library on a tablet was two album covers the size of a
                        // saucer: `Fixed(2)` does not know how wide the window
                        // is, it only knows how to divide it. A minimum width
                        // gives the same two on a phone and as many as fit on
                        // anything larger, which is the answer a grid is supposed
                        // to give.
                        columns = LibraryColumns,
                        state = gridState,
                        contentPadding = listPadding,
                        // Down the page every piece brings its own air, as in the list: with an air of the grid's as
                        // well, the same sections stood further apart here than there.
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .fluidOverscrollEdge(overscroll)
                            .fluidOverscrollContent(overscroll),
                        overscrollEffect = null,
                    ) {
                        // The heading rides in the grid, spanning it, so it
                        // scrolls away with what it names. The grid stays a
                        // grid: only the row above it moved into the page.
                        item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
                            Header(
                                count = playlists.size,
                                layout = layout,
                                order = order,
                                filter = shownFilter,
                                title = title,
                                collapse = collapse,
                                onOrder = onOrderChosen,
                                descending = descending,
                                onToggleDescending = onToggleDescending,
                                onFilter = { filter = it },
                                chipsScroll = chipsScroll,
                                query = query,
                                onQueryChange = { query = it },
                                panel = panel,
                                matches = playlists.size +
                                    if (shownFilter == Filter.ALL) matchingArtists.size else 0,
                            )
                        }

                        // Only when there is one: an item with nothing in it still takes the grid's air twice.
                        if (noticed) item(span = { GridItemSpan(maxLineSpan) }, key = "notice-air") { Spacer(Modifier.height(NoticeAir)) }
                        if (noticed) item(span = { GridItemSpan(maxLineSpan) }, key = "notice") {
                            LibraryNotices(
                                networkLine = networkLine,
                                onRetry = onRetry,
                                onLeaveOffline = onLeaveOffline,
                                needsKey = needsKey,
                                onConnectWebApi = onConnectWebApi,
                            )
                        }

                        onOpenListeningHistory?.let { openHistory ->
                            item(span = { GridItemSpan(maxLineSpan) }, key = "listening-history") {
                                dev.lelonio.square.ui.library.history.ListeningHistoryLibraryEntry(
                                    openHistory, Modifier.padding(top = EntryGap),
                                )
                            }
                        }

                        onOpenListeningStats?.let { openStats ->
                            item(span = { GridItemSpan(maxLineSpan) }, key = "listening-stats") {
                                dev.lelonio.square.ui.library.stats.ListeningStatsLibraryEntry(
                                    openStats, Modifier.padding(top = EntryGap),
                                )
                            }
                        }

                        if (matchingArtists.isNotEmpty() && shownFilter == Filter.ALL) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "artists") {
                                ArtistShelf(matchingArtists, artistActions, onOpenArtist, panel)
                            }
                        }

                        if (empty) item(span = { GridItemSpan(maxLineSpan) }, key = "empty") { NothingHere(shownFilter) }

                        // An empty search says so inside the glass that opened under the bar
                        // (I09CollectionSearch), not in a line of its own among the tiles.

                        if (playlists.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }, key = "air") {
                            Spacer(Modifier.height(CoversGap))
                        }
                        items(playlists, key = { libraryRowKey(it) }) { playlist ->
                            GridTile(
                                playlist,
                                pinned = playlist.uri in pinned,
                                onClick = { open(playlist, artists, onOpenPlaylist, onOpenArtist) },
                                contextActions = { playlistActions(playlist) },
                            )
                        }
                    }

                    Layout.LIST -> LazyColumn(
                        state = rowsState,
                        contentPadding = listPadding,
                        modifier = Modifier
                            .fillMaxSize()
                            .fluidOverscrollEdge(overscroll)
                            .fluidOverscrollContent(overscroll),
                        overscrollEffect = null,
                    ) {
                        item(key = "header") {
                            Header(
                                count = playlists.size,
                                layout = layout,
                                order = order,
                                filter = shownFilter,
                                title = title,
                                collapse = collapse,
                                onOrder = onOrderChosen,
                                descending = descending,
                                onToggleDescending = onToggleDescending,
                                onFilter = { filter = it },
                                chipsScroll = chipsScroll,
                                query = query,
                                onQueryChange = { query = it },
                                panel = panel,
                                matches = playlists.size +
                                    if (shownFilter == Filter.ALL) matchingArtists.size else 0,
                            )
                        }

                        if (noticed) item(key = "notice-air") { Spacer(Modifier.height(NoticeAir)) }
                        if (noticed) item(key = "notice") {
                            LibraryNotices(
                                networkLine = networkLine,
                                onRetry = onRetry,
                                onLeaveOffline = onLeaveOffline,
                                needsKey = needsKey,
                                onConnectWebApi = onConnectWebApi,
                            )
                        }

                        onOpenListeningHistory?.let { openHistory ->
                            item(key = "listening-history") {
                                dev.lelonio.square.ui.library.history.ListeningHistoryLibraryEntry(
                                    openHistory, Modifier.padding(top = EntryGap),
                                )
                            }
                        }

                        onOpenListeningStats?.let { openStats ->
                            item(key = "listening-stats") {
                                dev.lelonio.square.ui.library.stats.ListeningStatsLibraryEntry(
                                    openStats, Modifier.padding(top = EntryGap),
                                )
                            }
                        }

                        if (matchingArtists.isNotEmpty() && shownFilter == Filter.ALL) {
                            item(key = "artists") { ArtistShelf(matchingArtists, artistActions, onOpenArtist, panel) }
                        }

                        if (empty) item(key = "empty") { NothingHere(shownFilter) }

                        // An empty search says so inside the glass that opened under the bar.

                        if (playlists.isNotEmpty()) item(key = "air") {
                            Spacer(Modifier.height(CoversGap - RowAir))
                        }
                        items(playlists, key = { libraryRowKey(it) }) { playlist ->
                            ListRow(
                                playlist,
                                pinned = playlist.uri in pinned,
                                onClick = { open(playlist, artists, onOpenPlaylist, onOpenArtist) },
                                contextActions = { playlistActions(playlist) },
                            )
                        }
                    }
                }
                }
            }

            val newPlaylistLabel = stringResource(R.string.new_playlist)
            val changeLayoutLabel = stringResource(R.string.change_layout)
            val gridLayoutLabel = stringResource(R.string.library_layout_grid)
            val listLayoutLabel = stringResource(R.string.library_layout_list)
            val settingsLabel = stringResource(R.string.settings)
            val panelWidth = dev.lelonio.square.ui.components.rememberPanelRoom()
            val chooseLayout: (Layout) -> Unit = {
                layout = it
                view.grid = it == Layout.GRID
            }

            FluidCollapsingTopBar(
                title = title,
                collapse = collapse,
                backdrop = barBackdrop,
                // A page standing on a blurred cover, so on the dark side the
                // family's own film — which lightens by design — would make the
                // bar the brightest thing on the screen. See pageBarTint, which
                // holds the other side of that argument.
                barTint = dev.lelonio.square.ui.theme.pageBarTint(),
                modifier = Modifier.align(Alignment.TopCenter),
                toolbar = {
                    if (canEdit) {
                        button(
                            id = dev.lelonio.square.ui.components.PageBarIds.NewPlaylist,
                            icon = PhosphorIcons.Regular.Plus,
                            label = newPlaylistLabel,
                            onClick = onCreatePlaylist,
                        )
                    }
                    action(
                        id = dev.lelonio.square.ui.components.PageBarIds.Layout,
                        icon = if (layout == Layout.GRID) PhosphorIcons.Regular.ListBullets
                        else PhosphorIcons.Regular.SquaresFour,
                        label = changeLayoutLabel,
                        onClick = { chooseLayout(if (layout == Layout.GRID) Layout.LIST else Layout.GRID) },
                        menu = {
                            listOf(
                                dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                    label = gridLayoutLabel,
                                    selected = layout == Layout.GRID,
                                ) { chooseLayout(Layout.GRID) },
                                dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                    label = listLayoutLabel,
                                    selected = layout == Layout.LIST,
                                ) { chooseLayout(Layout.LIST) },
                            )
                        },
                    )
                    // The same picture the home has, in the same place: it is what the two
                    // buttons above come out of when this page arrives from there.
                    accountButton(state.displayName, state.avatarUrl, settingsLabel, onOpenSettings)
                    panelRoom(panelWidth)
                },
            )
            }
            }
        }
    }
}

/**
 * Opens whatever the tile stands for.
 *
 * The grid holds playlists, albums and, under the artists chip, artists. The
 * first two are track lists and open the same way; an artist is a page of its
 * own, and the only thing that knows which is which is the URI.
 */
private fun open(
    item: CatalogPlaylist,
    artists: List<dev.lelonio.square.data.SearchItem>,
    onOpenPlaylist: (CatalogPlaylist) -> Unit,
    onOpenArtist: (dev.lelonio.square.data.SearchItem) -> Unit,
) {
    val artist = artists.firstOrNull { it.uri == item.uri }
    if (artist != null) onOpenArtist(artist) else onOpenPlaylist(item)
}

@Composable
private fun Header(
    count: Int,
    layout: Layout,
    order: Order,
    /** The direction of [order], and the switch beside the select that turns it round. */
    descending: Boolean,
    onToggleDescending: () -> Unit,
    filter: Filter,
    title: String,
    /** The heading's handover; the type itself is the engine's to draw. */
    collapse: FluidTitleCollapse,
    onOrder: (Order) -> Unit,
    onFilter: (Filter) -> Unit,
    /** Where the row of chips is, for both copies of this header while one list dissolves into the next. */
    chipsScroll: androidx.compose.foundation.ScrollState,
    query: String,
    onQueryChange: (String) -> Unit,
    /** What the search leaves on the page, said inside the glass that opens under it. */
    matches: Int,
    /** The room of the now-playing panel, which the filters run under. */
    panel: Dp,
) {
    // Counting whatever the chips are showing, and saying so: the same number labelled
    // "playlists" under the albums chip is a line that contradicts the screen it sits on. While
    // searching it is the number the search's glass says, artists included under «All»: two
    // different numbers one above the other was the same kind of contradiction (Salto review).
    val shownCount = libraryHeaderCount(count, matches, query)
    val countLabel = pluralStringResource(filter.count, shownCount, shownCount)
    Column(Modifier.fillMaxWidth()) {
        FluidCollapsingTitle(title, collapse)

        // The count and the sort share a line: the count says how many, the select in what
        // order, and the switch at the end which way round. Where they do not fit, with a narrow window or large
        // letters, the count has a line of its own: the order read «Aperte di rec…», and «A…» at 320 (B-05).
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 2.dp)) {
            val apart = maxWidth / LocalDensity.current.fontScale < SortRoom
            val countLine: @Composable () -> Unit = {
                Text(
                    countLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = InkDim,
                    modifier = Modifier.testTag("library-count"),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (apart) countLine()
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!apart) countLine()
                    // On the ground, not on the page: these controls live inside the recording the
                    // page's own glass is made from, and glass that samples a layer it is drawn into
                    // recurses until the process dies.
                    androidx.compose.runtime.CompositionLocalProvider(
                        dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop provides
                            (dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop.current
                                ?: dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop()),
                    ) {
                        LibrarySortSelect(
                            order = order,
                            onOrder = onOrder,
                            modifier = Modifier.weight(1f).testTag("library-sort-select"),
                        )
                        LibraryDirectionSwitch(descending, onToggleDescending)
                    }
                }
            }
        }

        val matchesLabel = pluralStringResource(filter.count, matches, matches)
        I09CollectionSearch(
            query = query, onQueryChange = onQueryChange,
            matches = matches, matchesLabel = matchesLabel,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                .testTag("wf_i09_library_search"),
        )

        // The chips say what is being shown, out of the list's margins to the edges of the page.
        PageFilters(
            options = Filter.entries,
            selected = filter,
            onSelect = onFilter,
            label = { stringResource(it.label) },
            end = panel,
            modifier = Modifier.toTheEdges(end = PageMargin + panel),
            scroll = chipsScroll,
        )
    }
}

/** What the count, the order and its direction take on one line, with letters of the usual size. */
private val SortRoom = 340.dp

/**
 * The number under the title: the collections shown, or, while searching, everything the search
 * leaves on the page ([matches], artists included under «All»), which is the number its glass says.
 */
internal fun libraryHeaderCount(collections: Int, matches: Int, query: String): Int =
    if (query.isBlank()) collections else matches

/**
 * The library's sort as the engine's select (F8.145): the button shows the criterion in use, and
 * the list it opens grows out of the same glass. Its name for TalkBack is «Sort» (the select reads
 * the placeholder when it has no label), followed by the criterion and whether it is open.
 */
@Composable
private fun LibrarySortSelect(order: Order, onOrder: (Order) -> Unit, modifier: Modifier = Modifier) {
    val options = Order.entries.map {
        dev.antigravity.fluidengine.ui.fluid.FluidSelectOption(value = it, label = stringResource(it.label))
    }
    dev.antigravity.fluidengine.ui.fluid.FluidSelect(
        options = options,
        selected = order,
        onSelect = onOrder,
        placeholder = stringResource(R.string.sort),
        modifier = modifier,
    )
}

/**
 * Which way round the sort runs: a switch of its own, because a select holds one choice and the
 * direction is a second one. Lit while the order is reversed, and said as on or off.
 */
@Composable
private fun LibraryDirectionSwitch(descending: Boolean, onToggle: () -> Unit) {
    val label = stringResource(R.string.sort_descending)
    FluidGlassIconButton(
        onClick = onToggle,
        size = 48.dp,
        selected = descending,
        backdrop = LocalFluidCanvasBackdrop.current ?: currentGlassBackdrop(),
        modifier = Modifier
            .testTag("library-sort-direction")
            .semantics(mergeDescendants = true) {
                role = androidx.compose.ui.semantics.Role.Switch
                toggleableState = androidx.compose.ui.state.ToggleableState(descending)
            },
    ) {
        Icon(
            if (descending) PhosphorIcons.Regular.SortDescending else PhosphorIcons.Regular.SortAscending,
            contentDescription = label,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun GridTile(
    playlist: CatalogPlaylist,
    pinned: Boolean,
    onClick: () -> Unit,
    contextActions: () -> List<dev.antigravity.fluidengine.ui.fluid.FluidContextAction>,
) {
    // An artist is a face, and round as in every other list of them: here they were the squares of an album (G1-26).
    val round = playlist.isArtist
    val shape = if (round) CircleShape else TileShape
    // The engine's context menu: a long press lifts this very tile in place
    // and grows the actions from its nearest corner. The anchor form, because
    // the tile already answers taps of its own.
    Column(
        Modifier.padding(bottom = 18.dp).menuTile(onClick = onClick, actions = contextActions),
        horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        PlaylistCover(
            playlist = playlist,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .softShadow(shape, elevation = 18.dp),
            corner = if (round) Round else TileCorner,
            decodeSize = 220.dp,
        )
        Row(
            Modifier.padding(top = 10.dp, start = 2.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (pinned) PinMark(Modifier.padding(end = 6.dp))
            Text(
                playlist.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (round) TextAlign.Center else TextAlign.Start,
            )
        }
        kindOf(playlist)?.let { kind ->
            Text(
                kind,
                style = MaterialTheme.typography.bodySmall,
                color = InkDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

private val CatalogPlaylist.isArtist: Boolean get() = CollectionKind.of(uri) == CollectionKind.ARTIST

/** What a thing of the library is, under its name (M5); nothing for the app's own shelves, whose name says it. */
@Composable
private fun kindOf(item: CatalogPlaylist): String? = when (CollectionKind.of(item.uri)) {
    CollectionKind.PLAYLIST -> R.string.playlist
    CollectionKind.ALBUM -> R.string.album
    CollectionKind.ARTIST -> R.string.artist
    CollectionKind.FIXTURE, CollectionKind.OTHER -> null
}?.let { stringResource(it) }

/** Between the filters and the two doors under them, and between the doors. */
private val EntryGap = 18.dp

/** Over a notice, with the little the filters leave under them. */
private val NoticeAir = 8.dp

/** From whatever is over them to the first covers, tiles or rows as they may be. */
private val CoversGap = 20.dp

/** What a row has of that already, over its cover. */
private val RowAir = 13.dp

/** As many tiles as fit, and never one alone: two is what a phone has, also the narrowest. */
private val LibraryColumns = object : GridCells {
    private val fits = GridCells.Adaptive(minSize = 168.dp)
    private val two = GridCells.Fixed(2)
    override fun androidx.compose.ui.unit.Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> =
        with(fits) { calculateCrossAxisCellSizes(availableSize, spacing) }.takeIf { it.size >= 2 }
            ?: with(two) { calculateCrossAxisCellSizes(availableSize, spacing) }
}

/** Why there is nothing under a filter, and how something gets there. */
@Composable
private fun NothingHere(filter: Filter) = PageMessage(
    title = stringResource(when (filter) {
        Filter.ALL -> R.string.pagine_empty_library
        Filter.PLAYLISTS -> R.string.pagine_empty_playlists
        Filter.ARTISTS -> R.string.pagine_empty_artists
        Filter.ALBUMS -> R.string.pagine_empty_albums
        Filter.DOWNLOADS -> R.string.pagine_empty_downloads
    }),
    detail = stringResource(when (filter) {
        Filter.ALL -> R.string.pagine_empty_library_detail
        Filter.PLAYLISTS -> R.string.pagine_empty_playlists_detail
        Filter.ARTISTS -> R.string.pagine_empty_artists_detail
        Filter.ALBUMS -> R.string.pagine_empty_albums_detail
        Filter.DOWNLOADS -> R.string.pagine_empty_downloads_detail
    }),
    icon = when (filter) {
        Filter.ALL, Filter.PLAYLISTS -> PhosphorIcons.Regular.MusicNotes
        Filter.ARTISTS -> PhosphorIcons.Regular.User
        Filter.ALBUMS -> PhosphorIcons.Regular.VinylRecord
        Filter.DOWNLOADS -> PhosphorIcons.Regular.ArrowCircleDown
    },
)

@Composable
private fun ListRow(
    playlist: CatalogPlaylist,
    pinned: Boolean,
    onClick: () -> Unit,
    contextActions: () -> List<dev.antigravity.fluidengine.ui.fluid.FluidContextAction>,
) = CollectionRow(
    title = playlist.name,
    line = kindOf(playlist).orEmpty(),
    onClick = onClick,
    actions = contextActions,
    // The list has the page's margin already, and the row's film goes past it.
    modifier = Modifier.toTheEdges(TrackRowDefaults.Inset, TrackRowDefaults.Inset),
    margin = TrackRowDefaults.InPage,
    trailing = if (pinned) ({ PinMark(Modifier.padding(start = 8.dp)) }) else null,
) { size, corner ->
    PlaylistCover(playlist = playlist, modifier = Modifier.size(size), corner = if (playlist.isArtist) Round else corner, decodeSize = size)
}

/** The quiet mark on a pinned row. Small: the position is the message. */
@Composable
private fun PinMark(modifier: Modifier = Modifier) {
    Icon(
        PhosphorIcons.Fill.PushPin,
        contentDescription = stringResource(R.string.pinned),
        tint = InkDim,
        modifier = modifier.size(14.dp),
    )
}

/**
 * Why the library is shorter than the account is.
 *
 * Two different shortfalls, and the page used to show neither. One is the
 * download index standing in because the session never answered; the other is
 * two chips that cannot be filled without the listener's own Spotify
 * application. Both looked, from the outside, like playlists going missing.
 *
 * A line rather than a dialog: the library still works, and what is on screen
 * is real — it is just not all of it.
 */
@Composable
private fun LibraryNotices(
    networkLine: dev.lelonio.square.ui.components.PagesLine?,
    onRetry: () -> Unit,
    onLeaveOffline: () -> Unit,
    needsKey: Boolean,
    onConnectWebApi: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        MaterialTheme(colorScheme = artworkGroupColors()) {
            dev.lelonio.square.ui.components.PagesNotice(networkLine, onRetry, onLeaveOffline)
        }
        if (needsKey) {
            Notice(
                icon = PhosphorIcons.Regular.Plugs,
                text = stringResource(R.string.library_needs_app),
                action = stringResource(R.string.library_needs_app_action),
                onAction = onConnectWebApi,
            )
        }
    }
}

@Composable
private fun Notice(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    action: String?,
    onAction: () -> Unit,
) {
    MaterialTheme(colorScheme = artworkGroupColors()) {
        FluidInlineMessage(
            glass = true,
            message = text,
            action = action,
            onClick = if (action != null) onAction else null,
            tone = FluidTone.Neutral,
            leading = {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
        )
    }
}

/** A glass pill, for the handful of places that need a button at all. */
@Composable
private fun GlassAction(label: String, onClick: () -> Unit) {
    FluidGlassButton(
        text = label,
        onClick = onClick,
        backdrop = LocalFluidCanvasBackdrop.current ?: currentGlassBackdrop(),
        size = FluidGlassSize.Large,
    )
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    // In the middle while there is room, and scrolling where there is not: see Home's (G1-43).
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) { content() }
    }
}

/**
 * The artists the account follows, along the top of the library.
 *
 * Round, and in a row that scrolls sideways: it is the shape Spotify made mean
 * "a person" and the one that keeps a long list from pushing the playlists off
 * the screen. Part of the list rather than pinned above it, so it scrolls away
 * with everything else — a shelf that will not leave is a shelf in the way.
 */
@Composable
private fun ArtistShelf(
    artists: List<dev.lelonio.square.data.SearchItem>,
    actions: (dev.lelonio.square.data.SearchItem) -> List<dev.antigravity.fluidengine.ui.fluid.FluidContextAction>,
    onOpen: (dev.lelonio.square.data.SearchItem) -> Unit,
    /** The room of the now-playing panel, which the shelf runs under. */
    panel: Dp,
) {
    Column {
        SectionTitle(stringResource(R.string.artists_you_follow), margin = 0.dp)
        // To the edges of the page, as every shelf in Home: it ended at the margin, in the middle of a face (G1-30).
        Shelf(Modifier.toTheEdges(end = PageMargin + panel), end = panel) {
            items(artists.distinctBy { it.uri }, key = { it.uri }) { artist ->
                Column(
                    Modifier
                        .width(76.dp)
                        .menuTile(onClick = { onOpen(artist) }) { actions(artist) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Artwork(
                        url = artist.artworkUrl,
                        title = artist.title,
                        // The cover clips itself: clipped out here too, its own shadow was cut away with it.
                        modifier = Modifier.size(72.dp).softShadow(CircleShape, elevation = 10.dp),
                        corner = Round,
                        decodeSize = 72.dp,
                    )
                    Text(
                        artist.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}
