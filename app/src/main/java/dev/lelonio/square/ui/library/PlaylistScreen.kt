package dev.lelonio.square.ui.library

import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleAction
import dev.antigravity.fluidengine.ui.fluid.FluidLoadingBlock
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeAction
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeActionsContainer
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.LocalFluidIconSize
import dev.antigravity.fluidengine.ui.fluid.fluidReadingWidth
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.glassSurface
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSwipeState
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidEmptyStateDefaults
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import dev.lelonio.square.ui.player.GlassFilm
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import dev.lelonio.square.ui.navigation.PlaylistPageMemory
import dev.lelonio.square.ui.navigation.rememberPlaylistListState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.semantics.stateDescription
import com.adamglin.phosphoricons.regular.Warning
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.BoxScope
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.matchesTrackText
import dev.lelonio.square.data.hasKnownPlaylistAddedAt
import dev.lelonio.square.data.DownloadState
import dev.lelonio.square.data.OwnerState
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.components.Artwork
import dev.antigravity.fluidengine.ui.fluid.FluidFastScroller
import dev.lelonio.square.ui.components.GlassButton
import dev.lelonio.square.ui.components.seeThroughSwipe
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.lelonio.square.ui.theme.InkDim
import dev.lelonio.square.ui.theme.rememberArtworkColor
import dev.lelonio.square.ui.theme.softShadow
import java.util.concurrent.TimeUnit
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.regular.Watch
import com.adamglin.phosphoricons.fill.Watch
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.ArrowCircleDown
import com.adamglin.phosphoricons.fill.Check
import com.adamglin.phosphoricons.fill.MagnifyingGlass
import com.adamglin.phosphoricons.regular.MagnifyingGlass
import com.adamglin.phosphoricons.fill.Pause
import com.adamglin.phosphoricons.fill.Play
import com.adamglin.phosphoricons.fill.Stop
import com.adamglin.phosphoricons.fill.Waveform
import com.adamglin.phosphoricons.regular.ArrowCircleDown
import com.adamglin.phosphoricons.regular.ArrowLeft
import com.adamglin.phosphoricons.regular.ArrowsDownUp
import com.adamglin.phosphoricons.regular.Check
import com.adamglin.phosphoricons.regular.DotsThree
import com.adamglin.phosphoricons.regular.Export
import com.adamglin.phosphoricons.regular.LinkSimple
import com.adamglin.phosphoricons.regular.Plus
import com.adamglin.phosphoricons.regular.Queue
import com.adamglin.phosphoricons.regular.Shuffle
import com.adamglin.phosphoricons.regular.Trash
import com.adamglin.phosphoricons.regular.X

/** How the track list is ordered. */
enum class TrackSort(@StringRes val label: Int) {
    ORIGINAL(R.string.playlist_order),
    TITLE(R.string.title),
    ARTIST(R.string.artist),
    ADDED(R.string.recently_added),
    DURATION(R.string.duration),
}

@Composable
fun PlaylistScreen(
    state: MainViewModel.PlaylistState,
    contentPadding: PaddingValues,
    nowPlayingUri: String?,
    /** The current track stays highlighted while paused or buffering. Only the meter follows playback. */
    playing: Boolean = false,
    onBack: () -> Unit,
    /**
     * Plays the list. The flag says whether what is being played is the context
     * in its own order — false once the rows are sorted or filtered, when the
     * queue is a selection out of the playlist rather than the playlist.
     */
    onPlay: (List<CatalogTrack>, Int, Boolean) -> Unit,
    onEnqueue: (CatalogTrack) -> Unit,
    /** Primary control can resume/pause without confusing it with row zero. */
    onPlayPrimary: (List<CatalogTrack>, Boolean) -> Unit = { tracks, asContext -> onPlay(tracks, 0, asContext) },
    /**
     * Whether the queue will be shuffled, and the switch for it.
     *
     * A mode rather than an action: the button used to *start* a shuffled
     * playthrough, so there was no way to turn it off from here and pressing it
     * always went back to the first track. Now it only says how [onPlay] will
     * lay the queue out.
     */
    shuffleOn: Boolean,
    onToggleShuffle: () -> Unit,
    /** True while this very page is the one playing; the play button says Pause. */
    playingThis: Boolean = false,
    /** Opens the app-wide "add to playlist" sheet for one track. */
    onAddToPlaylist: (CatalogTrack) -> Unit,
    /**
     * Opens the track menu, which the app draws rather than this screen.
     *
     * It has to be above the tab bar and the now-playing bar, and those are
     * drawn over the whole navigation host — nothing inside a screen can reach
     * that far up.
     */
    onTrackMenu: (CatalogTrack) -> Unit,
    /** What a row's menu offers; the row raises it itself, lifted in place. */
    trackActions: (CatalogTrack) -> List<dev.antigravity.fluidengine.ui.fluid.FluidContextAction> =
        { emptyList() },
    /** Source position, before sorting/filtering; required for an occurrence-specific write. */
    trackActionsAt: ((CatalogTrack, Int) -> List<dev.antigravity.fluidengine.ui.fluid.FluidContextAction>)? = null,
    /**
     * Whether this page is kept offline, and the button for it.
     *
     * [OwnerState.None] hides nothing — the button is always there on a page
     * that can be downloaded, because it is how a download is started. What it
     * hides is the per-row mark: see [trackDownload].
     */
    downloadState: OwnerState = OwnerState.None,
    /** True until the entire source membership has been read successfully. */
    downloadSourceIncomplete: Boolean = false,
    /** Unlike OwnerState.None, this also represents an existing empty owner. */
    downloadOwnerPresent: Boolean = downloadState !is OwnerState.None,
    /** Failed files in this owner, and whether any of their retries are still scheduled. */
    downloadFailures: Int = 0,
    downloadRetryPending: Boolean = false,
    /** Explicit retry of this owner's failed files; never removes/recreates the owner. */
    onRetryDownload: (() -> Unit)? = null,
    /** Explicit online source read, separate from retrying the known missing files. */
    onRetryDownloadSource: (() -> Unit)? = null,
    onToggleDownload: () -> Unit = {},
    /** False where a download makes no sense, such as the local files shelf. */
    canDownload: Boolean = false,
    /**
     * Whether the watch keeps this page; null when there is no watch to keep it
     * on, which hides the button.
     */
    watchKept: Boolean? = null,
    onToggleWatch: () -> Unit = {},
    /**
     * How one row should mark itself.
     *
     * A lambda rather than a map on the state: the answer changes several times
     * a second while a playlist downloads, and threading a new map through the
     * whole screen for each tick would recompose the list rather than the rows
     * that changed.
     */
    trackDownload: (CatalogTrack) -> DownloadState = { DownloadState.None },
    /** True while only what is on the phone can be played. */
    offline: Boolean = false,
    /** Turns the listener's own offline switch back off. */
    onLeaveOffline: () -> Unit = {},
    onOpenItem: (dev.lelonio.square.data.SearchItem) -> Unit = {},
    /** Follows or unfollows the artist this page is about. */
    onToggleFollow: () -> Unit = {},
    /** Hands the page's own link to whoever wants it. */
    onShare: () -> Unit = {},
    /**
     * Asks for the permission to read the music on the phone.
     *
     * Only ever called from the local files shelf; see
     * MainViewModel.openLocalFiles.
     */
    onAskLocalPermission: () -> Unit = {},
    /** Opens the sheet with everything else this page can do. */
    /**
     * Opens the page's own menu from the given root-space bounds: the dots
     * button does not show a sheet any more, it *becomes* the menu, and the
     * travelling surface needs to know where to start from.
     */
    onMenuAt: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    /** True while that menu is on screen; the anchor hides under it. */
    menuShown: () -> Boolean = { false },
    /** Keeps the page in the library, or lets it go. */
    onToggleSaved: () -> Unit = {},
    /** The remembered track order, and where a change to it is stored. */
    storedSort: String? = null,
    onSortChange: (String) -> Unit = {},
    /** And which way round it runs; see the same menu. */
    storedSortDescending: Boolean = false,
    onSortDescendingChange: (Boolean) -> Unit = {},
    /** Entry-owned text; never serialised into Navigation's saved-state Bundle. */
    pageMemory: PlaylistPageMemory = remember(state.uri) { PlaylistPageMemory() },
) {
    val downloadPhase = i09DownloadPhase(downloadState, downloadSourceIncomplete, state.loading || state.loadingMore, downloadOwnerPresent)
    val downloadStatus = i09DownloadStatus(downloadState, downloadPhase, downloadFailures, downloadRetryPending)
    // Existing owners remain removable, including a source that failed before yielding any rows.
    val showDownload = canDownload || downloadOwnerPresent || downloadSourceIncomplete
    val allowDownload = downloadOwnerPresent || downloadSourceIncomplete ||
        (canDownload && state.error == null && state.tracks.isNotEmpty())
    var query by pageMemory::query
    var searching by pageMemory::searching
    var searchReady by pageMemory::searchReady
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    // Each Navigation entry saves its own choice. Stored preferences seed a new entry and
    // update the selected page; changing them on another page must not rewrite a covered one.
    var sort by rememberSaveable(state.uri) {
        mutableStateOf(
            TrackSort.entries.firstOrNull { it.name == storedSort } ?: TrackSort.ORIGINAL,
        )
    }
    var descending by rememberSaveable(state.uri) { mutableStateOf(storedSortDescending) }
    val storedChoice = storedSort to storedSortDescending
    var observedChoice by remember(state.uri) { mutableStateOf(storedChoice) }
    SideEffect {
        if (observedChoice != storedChoice) {
            val previousChoice = observedChoice
            observedChoice = storedChoice
            if (pageMemory.selected) {
                // A direction change must preserve this entry's restored criterion, even if
                // another page previously saved a different criterion as the global seed.
                if (previousChoice.first != storedSort) {
                    sort = TrackSort.entries.firstOrNull { it.name == storedSort } ?: TrackSort.ORIGINAL
                }
                if (previousChoice.second != storedSortDescending) descending = storedSortDescending
            }
        }
    }

    // The sort, as the engine's menu (3.0.1): the button becomes the panel, the
    // choice has its tick and the finger that opened it can choose by sliding.
    // The direction is its own section, and choosing it closes the menu like any
    // other row: the engine's menus have no row that keeps them open, which the
    // app's own menu did here so the two directions could be compared.
    val sortLabels = TrackSort.entries.associateWith { stringResource(it.label) }
    val descendingLabel = stringResource(R.string.sort_descending)
    val directionLabels = when (sort) {
        TrackSort.ADDED -> stringResource(R.string.playlist_added_newest_first) to
            stringResource(R.string.playlist_added_oldest_first)
        TrackSort.TITLE -> stringResource(R.string.playlist_title_a_to_z) to
            stringResource(R.string.playlist_title_z_to_a)
        else -> null
    }
    val sortActions: () -> List<dev.antigravity.fluidengine.ui.fluid.FluidContextAction> = {
        TrackSort.entries.map { option ->
            dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                label = sortLabels.getValue(option),
                selected = option == sort,
            ) {
                sort = option
                onSortChange(option.name)
            }
        } + if (directionLabels != null) listOf(false, true).map { reverse ->
            dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                label = if (reverse) directionLabels.second else directionLabels.first,
                startsSection = !reverse,
                selected = descending == reverse,
            ) {
                descending = reverse
                onSortDescendingChange(reverse)
            }
        } else listOf(dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
            label = descendingLabel,
            startsSection = true,
            selected = descending,
        ) {
            descending = !descending
            onSortDescendingChange(descending)
        })
    }


    // Whether the rows on screen are the playlist itself, in its order. Sorting
    // or searching makes them a selection out of it, and playing that as the
    // context would have Spotify play the playlist's own order instead of the
    // one on screen.
    val asContext = sort == TrackSort.ORIGINAL && !descending && query.isBlank()

    // Derived, not stored: keeping a second list in state would leave the two
    // able to disagree after a reload.
    val visibleRows = remember(state.tracks, query, sort, descending) {
        playlistVisibleOccurrences(state.tracks, query, sort, descending)
    }
    val visible = remember(visibleRows) { visibleRows.map { it.value } }
    val addedDatesUnavailable = remember(state.tracks, sort) {
        sort == TrackSort.ADDED && state.tracks.isNotEmpty() &&
            !hasKnownPlaylistAddedAt(state.tracks)
    }

    // Taken from *this* screen's cover, not from whatever is playing. The two
    // are usually different things, and colouring an album page after an
    // unrelated track makes the page look like it belongs to something else.
    val accent by rememberArtworkColor(state.artworkUrl)
    val floor = PageFloor
    val pageColor = remember(accent, floor) { pageColorFor(accent, floor) }

    /**
     * The sleeve, for the two controls that genuinely float on it.
     *
     * The back arrow and the capsule of actions sit in the top corners, over the cover at full
     * strength, and they fade out as the hero rolls up. Their side is the cover's.
     */
    val coverGround = accent ?: pageColor

    /**
     * And the page colour, for the header's own words, which are not on the cover at all.
     *
     * This is the correction that matters. The header used to take its ink from the *cover*, and
     * its title does not stand on the cover: the hero's gradient has faded to [pageColor] long
     * before the name starts, by construction — the seam has to be uncatchable, so the fade is
     * slow and it is finished by the bottom third. A dark sleeve on a light phone therefore asked
     * for white letters and then put them on a page that is `lerp(accent, floor, 0.78)`, which on
     * paper is a pale lilac. White on pale lilac is a contrast of about one and a half to one, on
     * the title of every record in the app.
     *
     * So a band asks what *it* stands on, and there are two bands.
     */
    val headerGround = pageColor

    /**
     * What the glass on this screen refracts: this page's own ground.
     *
     * Not the app's backdrop: that is the blurred cover of whatever is playing,
     * so the buttons here — back, play, shuffle, the capsule — picked up the
     * colour of an unrelated track while the page around them was tinted from
     * this cover. Handed down as the canvas, which is the one the engine says to
     * use for glass standing *inside* a page: it holds the ground only, recorded
     * before the body, so nothing that samples it can ever be inside it.
     *
     * There used to be a second, vendored copy of the same picture for the
     * app's own glass renderer; that renderer is gone (engine 3.0).
     */
    val pageGlass = dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop()

    val density = LocalDensity.current
    val listState = rememberPlaylistListState(state.uri, contentReady = !state.loading && !state.loadingMore)

    val topPadding = contentPadding.calculateTopPadding()
    val collapsedHeight = topPadding + COLLAPSED_BAR_HEIGHT

    // The header is not in the list. It sits above it and shrinks as the list is
    // dragged upwards, which is the difference between a hero that collapses and
    // a hero that scrolls away with a bar appearing over it.
    //
    // Nested scroll is what makes the two feel like one surface: the drag
    // reaches the header first and only what the header cannot use scrolls the
    // list, so a single gesture closes the cover and then carries on into the
    // tracks.
    val collapseRange = with(density) { (HERO_HEIGHT - collapsedHeight).toPx() }
    var collapsed by rememberSaveable(state.uri) { mutableFloatStateOf(0f) }
    val collapseFraction = { (collapsed / collapseRange).coerceIn(0f, 1f) }

    LaunchedEffect(state.uri, searching, state.tracks.isNotEmpty(), state.kind) {
        if (searching && !searchReady && state.tracks.isNotEmpty()) {
            // The search item is lazy: scroll it into composition before autofocus.
            // Offline notice, optional artist about, section title, then search.
            collapsed = collapseRange
            listState.scrollToItem(if (state.kind == MainViewModel.DetailKind.ARTIST) 3 else 2)
            searchReady = true
        }
    }

    /**
     * Which set of controls owns the touch.
     *
     * The floating capsule and the collapsed bar cross over each other, and
     * `alpha = 0` hides a control without taking its hit target away: an
     * invisible capsule was still catching the taps meant for the bar's play
     * and shuffle, and the invisible bar returns the favour over the open
     * page. Whichever is more than half visible is the one that answers.
     * Derived, so this flips once per collapse instead of once per frame.
     */
    val chromeExpanded by remember(state.uri, collapseRange) { derivedStateOf { collapseFraction() < 0.5f } }

    val headerScroll = remember(state.uri, collapseRange) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y >= 0f) return Offset.Zero
                val take = (-available.y).coerceAtMost(collapseRange - collapsed)
                collapsed += take
                return Offset(0f, -take)
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (available.y <= 0f) return Offset.Zero
                val give = available.y.coerceAtMost(collapsed)
                collapsed -= give
                return Offset(0f, give)
            }
        }
    }

    val heroPx = with(density) { HERO_HEIGHT.roundToPx() }
    val collapsedPx = with(density) { collapsedHeight.roundToPx() }

    // Everything on this screen that is glass refracts *this* page, not the app's.
    //
    // Wrapped around the whole screen rather than around the list: the capsule of actions and the
    // back arrow float over the hero as siblings of the list, so a provider around the list alone
    // left exactly the two controls standing on the cover reading the root canvas — which is the
    // blurred sleeve of whatever happens to be playing.
    androidx.compose.runtime.CompositionLocalProvider(
        dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop provides pageGlass,
    ) {
    Box(Modifier.fillMaxSize()) {
        // The page, without the things that sample it.
        //
        // The layer must hold nothing that draws from it: recording the whole
        // screen put the glass buttons inside the layer those same buttons read,
        // and the render tree recursed until it overflowed the stack.
        //
        // It cannot hold *only* the page colour either, which is what it did
        // until now. A flat fill refracts to a flat fill, so the buttons came
        // out as plain translucent discs — the glass had nothing to bend. The
        // cover behind them is the thing worth bending, so it lives here, below
        // the layer boundary, and the header above draws only the text and the
        // controls over it.
        Box(
            Modifier
                .fillMaxSize()
                .glassBackdropSource(pageGlass),
        ) {
            // A child of the recording rather than a modifier on it, which is how the app's own
            // root does it. A draw modifier sitting before the two capture modifiers is painted by
            // the node above them, so it is not in either recording — and a pane sampling a
            // recording that holds only a transparent hero has nothing to bend and comes out a
            // flat disc.
            Box(
                Modifier
                    .fillMaxSize()
                    // Opaque, so the app-wide blurred artwork of the playing track
                    // does not show through and re-tint the page.
                    .background(
                        Brush.verticalGradient(
                            // Held flat over the top half rather than falling away
                            // immediately: the header has to end on the same colour
                            // the page starts with, and the list scrolls, so the
                            // meeting point moves. A slow gradient makes that seam
                            // impossible to catch.
                            0f to pageColor,
                            0.45f to pageColor,
                            1f to PageFloor,
                        ),
                    ),
            )
            HeroArt(
                uri = state.uri,
                artworkUrl = state.artworkUrl,
                name = state.name,
                pageColor = pageColor,
                heroPx = heroPx,
                collapsedPx = collapsedPx,
                collapse = collapseFraction,
            )
        }

        Column(Modifier.fillMaxSize()) {
        DetailHeader(
            name = state.name,
            kind = state.kind,
            // L8 (Square 0975aabb): an album says the day it came out.
            releaseDate = if (state.kind == MainViewModel.DetailKind.ALBUM) {
                releaseDateLabel(albumReleaseDate(state.tracks))
            } else {
                ""
            },
            // L1 (Square 25b4f31b): an album names its artists, and each name
            // opens that artist's page.
            artists = if (state.kind == MainViewModel.DetailKind.ALBUM) albumArtists(state.tracks) else emptyList(),
            onOpenArtist = { credit ->
                credit.uri?.let { onOpenItem(dev.lelonio.square.data.SearchItem(it, credit.name, "", null)) }
            },
            description = state.description,
            pageColor = pageColor,
            // What the header is written on is the cover, not the page: the
            // title and the buttons sit on the artwork at full strength, while
            // everything below them stands on the veiled page. So the ink up
            // there is decided by the cover and the ink down here by the theme,
            // and a record whose cover is dark keeps white letters on a phone
            // set to light.
            heroGround = headerGround,
            saved = state.saved,
            onToggleSaved = onToggleSaved,
            following = state.following.takeIf {
                state.kind == MainViewModel.DetailKind.ARTIST
            },
            onToggleFollow = onToggleFollow,
            trackCount = state.tracks.size,
            totalMs = state.tracks.sumOf { it.durationMs },
            collapse = collapseFraction,
            collapsedHeight = collapsedHeight,
            topPadding = topPadding,
            barActive = !chromeExpanded,
            onBack = onBack,
            onPlay = {
                visible.takeIf { it.isNotEmpty() }?.let { onPlayPrimary(it, asContext) }
            },
            shuffleOn = shuffleOn,
            onToggleShuffle = onToggleShuffle,
            playing = playingThis,
            onToggleSearch = {
                searching = !searching
                searchReady = false
                if (!searching) {
                    query = ""
                    focusManager.clearFocus()
                    keyboard?.hide()
                }
            },
            searching = searching,
            downloadState = downloadState,
            downloadPhase = downloadPhase,
            downloadStatus = downloadStatus,
            downloadError = downloadFailures > 0,
            onToggleDownload = onToggleDownload,
            canDownload = showDownload,
            downloadEnabled = allowDownload,
            watchKept = watchKept,
            onToggleWatch = onToggleWatch,
        )

        val queueLabel = stringResource(R.string.wf_i06_add_to_queue)
        FluidSwipeActionsContainer {
        LazyColumn(
            state = listState,
            // Recorded so the sort menu has something to blur. It opens over
            // the rows, and the page layer holds only the cover and the page
            // colour — over a flat fill, glass has nothing to bend and comes
            // out as a grey card. Safe to record: the menu is drawn outside the
            // list, so nothing in this layer samples it.
            modifier = Modifier
                .testTag("playlist-track-list")
            // The panel's room, and then a column somebody can read.
            //
            // Two modifiers and one rule between them. The panel is taken off
            // the list, not off the page — the page goes on drawing to the edge
            // of the window, or its veil leaves a bare stripe down one side —
            // and what is left is then held to the family's reading width and
            // centred in it. A track row is a title, an artist and a duration,
            // and on a tablet in landscape the untouched version of it ran a
            // metre wide with the duration alone at the far end. Below the
            // reading width, which is every phone, this measures as before.
                .padding(end = dev.lelonio.square.ui.theme.LocalPageEndInset.current)
                .fluidReadingWidth()
                // The hero takes the gesture first and closes; only what is
                // left over reaches the list.
                .nestedScroll(headerScroll),
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
        ) {
            item(contentType = "offline") {
                dev.lelonio.square.ui.components.OfflineNotice(
                    onTurnOff = onLeaveOffline,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            if (state.kind == MainViewModel.DetailKind.ARTIST) {
                item(contentType = "artistAbout") {
                    ArtistAbout(followers = state.followers, monthlyListeners = state.monthlyListeners,
                        genres = state.genres)
                }
                // L9 (Square f915b407): what they put out last, above the songs,
                // because "what is new from them" is the question an artist
                // page is most often opened with. Not while searching the songs.
                val latest = state.latestRelease
                // Not while searching: the search field is reached by index below.
                if (latest != null && !searching && query.isBlank()) {
                    item(key = "latest-release", contentType = "latestRelease") {
                        LatestReleaseCard(latest) {
                            onOpenItem(
                                dev.lelonio.square.data.SearchItem(
                                    uri = latest.uri, title = latest.title,
                                    subtitle = "", artworkUrl = latest.artworkUrl,
                                ),
                            )
                        }
                    }
                }
            }

            if (state.tracks.isNotEmpty()) {
                item(contentType = "sectionTitle") {
                    SectionHeader(
                        title = stringResource(
                            if (state.kind == MainViewModel.DetailKind.ARTIST) R.string.top_tracks
                            else R.string.tracks,
                        ),
                        sort = sort,
                        sortActions = sortActions,
                    )
                }

                item(key = "playlist-search", contentType = "search") {
                    if (searching && searchReady) {
                        // The engine's expandable search (Salto Estetico, F8.142b): one body of
                        // glass, with its own clear droplet, that opens downwards while there is
                        // something to say about the search — how many of the loaded songs match,
                        // and that only the loaded ones are searched while more arrive. The songs
                        // that match stay the rows below, with their menus, swipes and downloads.
                        val searchLabel = stringResource(R.string.search_in_tracks)
                        dev.antigravity.fluidengine.ui.fluid.FluidExpandableSearch(
                            query = query,
                            onQueryChange = { query = it },
                            expanded = query.isNotBlank() || state.loadingMore,
                            placeholder = searchLabel,
                            labels = dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels.current.search
                                .copy(search = searchLabel),
                            autoFocus = true,
                            modifier = Modifier
                                .testTag("playlist-track-search")
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 6.dp),
                        ) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                I09SearchSummary(
                                    pluralStringResource(
                                        R.plurals.playlist_search_loaded_count, state.tracks.size, visible.size, state.tracks.size,
                                    ),
                                    Modifier.testTag("playlist-search-count"),
                                )
                                if (state.loadingMore) I09SearchSummary(
                                    stringResource(R.string.playlist_search_loading_scope),
                                )
                            }
                        }
                    } else if (searching) {
                        // A zero-height lazy item can be skipped by scrollToItem. Reserve the
                        // field's height until it is in view, then compose it with autofocus.
                        Spacer(Modifier.height(dev.antigravity.fluidengine.ui.fluid.FluidExpandableSearchDefaults.HeaderMinHeight))
                    }
                }
                if (addedDatesUnavailable) item(contentType = "addedDatesUnavailable") {
                    Text(
                        stringResource(R.string.playlist_added_dates_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                    )
                }
            }

            if (showDownload && downloadStatus != null) {
                item(key = "wf_i09_download_status", contentType = "downloadStatus") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
                        Text(downloadStatus, style = MaterialTheme.typography.bodySmall,
                            color = if (downloadFailures > 0) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("wf_i09_download_status"))
                        if (downloadPhase == I09DownloadPhase.INCOMPLETE && !offline && onRetryDownloadSource != null) {
                            dev.antigravity.fluidengine.ui.fluid.FluidButton(
                                stringResource(R.string.wf_i09_retry_source), onRetryDownloadSource,
                                grip = dev.antigravity.fluidengine.ui.fluid.FluidPressGrip.YieldsToScroll,
                                modifier = Modifier.testTag("wf_i09_retry_source"),
                            )
                        }
                        if (downloadFailures > 0 && !offline && onRetryDownload != null) {
                            dev.antigravity.fluidengine.ui.fluid.FluidButton(
                                stringResource(R.string.wf_i09_retry_download), onRetryDownload,
                                grip = dev.antigravity.fluidengine.ui.fluid.FluidPressGrip.YieldsToScroll,
                                modifier = Modifier.testTag("wf_i09_retry_download"),
                            )
                        }
                    }
                }
            }

            when {
                state.loading -> item(contentType = "status") {
                    FluidLoadingBlock(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                    )
                }

                // The one empty list in the app that is a question rather than
                // an answer: there may well be music here, and nobody has been
                // allowed to look.
                //
                // A sentence, not a heading: it stays the quiet centred line it
                // was. `FluidEmptyState` without an illustration would set it as a
                // bold title flush left, with an empty detail line under it.
                state.needsPermission -> item(contentType = "status") {
                    StatusBox {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            StatusMessage(stringResource(R.string.local_files_needs_permission))
                            Spacer(Modifier.height(14.dp))
                            FluidButton(
                                text = stringResource(R.string.local_files_allow),
                                onClick = onAskLocalPermission,
                                style = FluidButtonStyle.Tinted,
                                grip = dev.antigravity.fluidengine.ui.fluid.FluidPressGrip.YieldsToScroll,
                            )
                        }
                    }
                }

                // Errors are whatever the server said, often two lines: centred
                // and quiet, as before.
                state.error != null -> item(contentType = "status") {
                    StatusBox { StatusMessage(state.error) }
                }

                // A search inside the record with nothing to show is the one
                // "nothing here" with a title and a reason, so it takes the
                // engine's empty state with its symbol, which centres it. An
                // empty record says two words and stays a line.
                visible.isEmpty() -> item(contentType = "status") {
                    if (query.isBlank()) {
                        StatusBox { StatusMessage(stringResource(R.string.no_tracks)) }
                    } else {
                        FluidEmptyState(
                            title = stringResource(R.string.no_results_for, query),
                            detail = stringResource(R.string.wf_i14_no_results_detail),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 12.dp),
                            illustration = {
                                dev.antigravity.fluidengine.ui.fluid.FluidIcon(
                                    imageVector = PhosphorIcons.Regular.MagnifyingGlass,
                                    contentDescription = null,
                                    size = FluidEmptyStateDefaults.IconSize,
                                )
                            },
                        )
                    }
                }

                else -> itemsIndexed(
                    items = visible,
                    // Index in the key as well as the URI: a playlist may hold
                    // the same track twice, and duplicate keys crash the list.
                    key = { index, track -> "$index ${track.uri}" },
                    contentType = { _, _ -> "track" },
                ) { index, track ->
                    val swipe = rememberFluidSwipeState()
                    val queueAction = FluidSwipeAction(
                        label = queueLabel,
                        icon = PhosphorIcons.Regular.Queue,
                        color = MaterialTheme.colorScheme.primary,
                    ) { onEnqueue(track) }
                    TrackRow(
                        track = track,
                        position = index + 1,
                        isCurrent = track.uri == nowPlayingUri,
                        playing = playing,
                        onClick = { onPlay(visible, index, asContext) },
                        contextActions = trackActionsAt?.invoke(track, visibleRows[index].index) ?: trackActions(track),
                        download = trackDownload(track),
                        // The phone's own files play offline like anything
                        // else — they were never coming over the network.
                        unavailable = offline &&
                            !track.uri.startsWith("local:") &&
                            trackDownload(track) != DownloadState.Done,
                        modifier = Modifier.seeThroughSwipe(swipe, endAction = queueAction),
                    )
                }
            }

            // Everything the artist is in, under the songs they are known for.
            //
            // The tracks come first because that is what an artist page is
            // opened for: a shelf of covers above them made the reader scroll
            // past the artist to reach the artist. Albums, then singles, then
            // the records that are somebody else's, then what Spotify built
            // around them — the order is how much of the artist is in each.
            if (state.albums.isNotEmpty()) {
                item(contentType = "albums") {
                    AlbumStrip(
                        albums = state.albums,
                        title = stringResource(R.string.albums),
                        onOpen = onOpenItem,
                    )
                }
            }

            if (state.singles.isNotEmpty()) {
                item(contentType = "singles") {
                    AlbumStrip(
                        albums = state.singles,
                        title = stringResource(R.string.singles_and_eps),
                        onOpen = onOpenItem,
                    )
                }
            }

            if (state.appearsOn.isNotEmpty()) {
                item(contentType = "appearsOn") {
                    AlbumStrip(
                        albums = state.appearsOn,
                        title = stringResource(R.string.appears_on),
                        onOpen = onOpenItem,
                    )
                }
            }

            if (state.artistPlaylists.isNotEmpty()) {
                item(contentType = "artistPlaylists") {
                    AlbumStrip(
                        albums = state.artistPlaylists,
                        title = stringResource(R.string.artist_playlists),
                        onOpen = onOpenItem,
                    )
                }
            }

            // L9 (Square f915b407): artists like them, round as artists are
            // everywhere in the app, and then who they are in Spotify's words.
            if (state.kind == MainViewModel.DetailKind.ARTIST && state.relatedArtists.isNotEmpty()) {
                item(contentType = "relatedArtists") {
                    AlbumStrip(
                        albums = state.relatedArtists,
                        title = stringResource(R.string.fans_also_like),
                        onOpen = onOpenItem,
                        round = true,
                    )
                }
            }
            if (state.kind == MainViewModel.DetailKind.ARTIST && state.biography.isNotBlank() && query.isBlank()) {
                item(key = "artist-biography", contentType = "biography") {
                    ArtistBiography(state.biography)
                }
            }

            // A long playlist arrives a batch at a time and this is the tail of
            // it still coming. Deliberately quiet: the list above is already
            // readable and playable, and a spinner in the middle of the screen
            // would say otherwise.
            if (state.loadingMore) {
                item(contentType = "more") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FluidSpinner(size = 16.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            stringResource(R.string.more_tracks_coming),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 10.dp),
                        )
                    }
                }
            }
        }
        }
        }

        // The engine's fast scroller: a glass handle on the edge of a long list, with a bubble that
        // says which track you have reached. The bubble is the track's number, worked out from the
        // rows on screen (their keys start with their index), because the list also holds the
        // header and the albums and an item index is not a track number.
        FluidFastScroller(
            state = listState,
            label = { item ->
                val shown = listState.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.contentType == "track" }
                val number = shown?.let { row ->
                    (row.key as? String)?.substringBefore(' ')?.toIntOrNull()?.let { track ->
                        item - (row.index - track) + 1
                    }
                }
                number?.takeIf { it in 1..visible.size }?.toString()
            },
            minItems = 40,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(
                    top = contentPadding.calculateTopPadding(),
                    bottom = contentPadding.calculateBottomPadding(),
                    // The handle travels 12 dp outward with a built-in inset of 4 dp.
                    end = 8.dp + dev.lelonio.square.ui.theme.LocalPageEndInset.current,
                ),
        )

        // Both of these float over the cover, so the cover decides their side.
        //
        // They were outside the header's scope and therefore on the phone's side, which on a light
        // phone over a dark cover is how a page came out with white letters in the middle and a
        // pale back arrow with a dark glyph in the corner, six inches apart. They fade out as the
        // hero rolls up (see the alphas below), so there is no second case to answer for: while
        // they are visible they are on the picture.
        dev.lelonio.square.ui.theme.SelfPaintedPage(ground = coverGround) {
        // Share and everything else, in one capsule opposite the back button.
        // Two round buttons side by side would have read as two destinations;
        // one pane with a divide down it reads as what it is, a place where the
        // page's own actions live.
        // One pane of glass with a line down it, not two buttons side by side.
        // Two would have read as two destinations; one capsule reads as what it
        // is, the place the page's own actions live.
        var capsuleBounds by remember {
            androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
        }
        // The app's own capsule and back button, not `FluidGlassButtonGroup` and
        // `FluidGlassIconButton`, until FY-67: on a cover they take the photo
        // tints (`floatingTintOnPhoto`, `controlTintOnPhoto` through
        // `LocalOnPicture`), and the engine's buttons cannot be handed a tint.
        // Their contrast on a light or a dark sleeve matters more than the
        // migration (components report, «Ritocchi dopo la revisione»).
        GlassCapsule(
            modifier = Modifier
                .padding(top = contentPadding.calculateTopPadding() + 8.dp, end = 14.dp)
                .align(Alignment.TopEnd)
                .onGloballyPositioned { capsuleBounds = it.boundsInRoot() }
                // The whole capsule is what travels: while the menu is out the
                // pane on this pixel belongs to the host, and a second copy
                // underneath would be a ghost.
                .graphicsLayer {
                    alpha = (1f - collapseFraction()) * (if (menuShown()) 0f else 1f)
                },
        ) {
            CapsuleAction(
                icon = PhosphorIcons.Regular.Export,
                description = stringResource(R.string.copy_link),
                onClick = onShare,
                enabled = chromeExpanded,
            )
            Box(
                Modifier
                    .height(20.dp)
                    .width(1.dp)
                    .background(dev.lelonio.square.ui.theme.glassFilm(0.22f)),
            )
            CapsuleAction(
                icon = PhosphorIcons.Regular.DotsThree,
                description = stringResource(R.string.more),
                onClick = { capsuleBounds?.let(onMenuAt) },
                enabled = chromeExpanded,
            )
        }

        // Floating rather than a top bar: the list scrolls under it, so the
        // picture stays uninterrupted. It gives way to the collapsed bar, which
        // carries a back button of its own.
        GlassButton(
            onClick = onBack,
            modifier = Modifier
                .padding(top = contentPadding.calculateTopPadding() + 8.dp, start = 14.dp)
                .align(Alignment.TopStart)
                .size(42.dp)
                .graphicsLayer { alpha = 1f - collapseFraction() },
            contentHeight = 42.dp,
            contentPadding = 0.dp,
        ) {
            Icon(
                PhosphorIcons.Regular.ArrowLeft,
                contentDescription = stringResource(R.string.back),
                tint = dev.lelonio.square.ui.theme.Ink,
                modifier = Modifier.size(20.dp),
            )
        }
        }

    }
    }
}

/**
 * The picture-first header: cover full bleed, everything else on top of it.
 *
 * The old header put a 118dp thumbnail beside the title. This is the layout the
 * reference uses, and the reason to prefer it is not decoration — the cover is
 * the fastest thing to recognise, and at thumbnail size it is doing none of that
 * work. The gradient is what makes it usable: without it the title and the
 * controls sit on whatever happens to be in the bottom of the image, which for
 * a light cover means white on white.
 */
@Composable
private fun DetailHeader(
    name: String,
    kind: MainViewModel.DetailKind,
    /** Already written for the listener; empty when there is none to say (L8). */
    releaseDate: String = "",
    /** An album's own artists, each a way to their page (L1). */
    artists: List<dev.lelonio.square.data.CatalogArtist> = emptyList(),
    onOpenArtist: (dev.lelonio.square.data.CatalogArtist) -> Unit = {},
    description: String,
    /** The page's own colour; the solid Play button prints its label in it. */
    pageColor: Color,
    /** What can be read against the cover this header is written on. */
    /** What the header is painted on — the cover's own colour. It decides the side. */
    heroGround: Color,
    /** Whether the page is kept in the library; null hides the button. */
    saved: Boolean?,
    onToggleSaved: () -> Unit,
    /**
     * Whether the artist is followed; null on every page that is not one.
     *
     * Here rather than under the name, where it used to sit: following an
     * artist is the same kind of act as saving an album, and both belong beside
     * the button that starts the music. Under the follower count it read as
     * part of the caption.
     */
    following: Boolean?,
    onToggleFollow: () -> Unit,
    trackCount: Int,
    totalMs: Long,
    /** 0 fully open, 1 collapsed into the bar. A lambda, so reading it costs a
     * re-layout rather than a recomposition of the header on every frame. */
    collapse: () -> Float,
    collapsedHeight: Dp,
    topPadding: Dp,
    /** True once the collapsed bar owns the touch; see `chromeExpanded`. */
    barActive: Boolean,
    searching: Boolean,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    shuffleOn: Boolean,
    onToggleShuffle: () -> Unit,
    /** True while this page is the one playing; Play becomes Pause. */
    playing: Boolean,
    onToggleSearch: () -> Unit,
    downloadState: OwnerState,
    downloadPhase: I09DownloadPhase,
    downloadStatus: String?,
    downloadError: Boolean,
    onToggleDownload: () -> Unit,
    canDownload: Boolean,
    downloadEnabled: Boolean,
    watchKept: Boolean? = null,
    onToggleWatch: () -> Unit = {},
) {
    val density = LocalDensity.current
    val heroPx = with(density) { HERO_HEIGHT.roundToPx() }
    val collapsedPx = with(density) { collapsedHeight.roundToPx() }

    // The cover decides this header's side, for the engine as well as for the app.
    //
    // Providing the ink alone left the two renderers disagreeing: the share capsule took its rim
    // from the page and the back arrow beside it from the phone's setting, and with a dark cover on
    // a light phone one of them was drawing a white line and the other a black one.
    dev.lelonio.square.ui.theme.SelfPaintedPage(ground = heroGround) {
    Box(
        Modifier
            .fillMaxWidth()
            .heroCollapse(heroPx, collapsedPx, collapse),
    ) {
        // No cover here: it is drawn below, inside the layer these controls
        // refract. See the note where that layer is recorded.

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 18.dp)
                // Gone by the time the header is half closed: below that there
                // is no room for a 68dp play button and a two-line title, and
                // watching them be squeezed is worse than watching them leave.
                .graphicsLayer { alpha = (1f - collapse() * 2f).coerceIn(0f, 1f) },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The name first and what it is underneath, which is the order
            // somebody reads them in: the title is the thing, "Album" is a
            // caption on it.
            Text(
                text = name,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = dev.lelonio.square.ui.theme.Ink,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (artists.isNotEmpty()) {
                AlbumArtistLine(artists, onOpenArtist)
            }

            Text(
                text = stringResource(kind.label) +
                    (if (releaseDate.isNotBlank()) " · $releaseDate" else "") + if (trackCount > 0) {
                    pluralStringResource(R.plurals.track_count_and_length, trackCount, trackCount, formatTotal(totalMs))
                } else {
                    ""
                },
                style = MaterialTheme.typography.labelMedium,
                color = dev.lelonio.square.ui.theme.Ink.copy(alpha = 0.72f),
                modifier = Modifier.padding(top = 4.dp),
            )

            // Three controls and two labels do not fit across a phone, so the
            // row tightens once there is more than one thing beside Play.
            // Counted rather than asked of any one control: this used to key
            // off the follow pill alone, and adding a fourth button would have
            // let a playlist overflow while an artist page stayed correct.
            val extras = listOfNotNull(saved, following).size + if (canDownload) 1 else 0
            val tight = extras >= 2

            Row(
                Modifier.padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(if (tight) 10.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleAction(
                    icon = PhosphorIcons.Regular.Shuffle,
                    description = stringResource(R.string.shuffle),
                    size = 52.dp,
                    onClick = onToggleShuffle,
                    active = shuffleOn,
                )
                // The one prominent control on the screen, and the only one that
                // says what it does in words. Everything else here is glass, so
                // weight comes from the filled pill (narrower when extras >= 2).
                FluidButton(
                    text = stringResource(if (playing) R.string.pause else R.string.play),
                    onClick = onPlay,
                    style = FluidButtonStyle.Filled,
                    size = if (tight) FluidButtonSize.Medium else FluidButtonSize.Large,
                    leading = {
                        Icon(
                            if (playing) PhosphorIcons.Fill.Pause else PhosphorIcons.Fill.Play,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                )
                // Keeping the page, which is what the reference puts here.
                // Absent while the answer is unknown and on the pages the
                // question does not apply to: a button that cannot say whether
                // it is on or off is worse than no button.
                if (saved != null) {
                    CircleAction(
                        icon = if (saved) PhosphorIcons.Fill.Check else PhosphorIcons.Regular.Plus,
                        description = stringResource(
                            if (saved) R.string.remove_from_library else R.string.add_to_library,
                        ),
                        size = 52.dp,
                        onClick = onToggleSaved,
                    )
                }

                // Keeping the music itself, next to keeping the page. Always
                // present where a download is possible, unlike the two above:
                // its off state is what starts one, so hiding it until there
                // was something to show would leave no way in.
                if (canDownload) {
                    DownloadAction(
                        state = downloadState,
                        phase = downloadPhase,
                        status = downloadStatus,
                        hasFailure = downloadError,
                        enabled = downloadEnabled,
                        size = 52.dp,
                        onClick = onToggleDownload,
                    )
                }

                // The same music, kept on the watch instead: only with a watch to keep it on.
                if (canDownload && watchKept != null) {
                    CircleAction(
                        icon = if (watchKept) PhosphorIcons.Fill.Watch else PhosphorIcons.Regular.Watch,
                        description = stringResource(if (watchKept) R.string.watch_unkeep else R.string.watch_keep),
                        size = 52.dp,
                        onClick = onToggleWatch,
                    )
                }

                // An artist has no library button — the question does not apply
                // — so this stands where that one would.
                if (following != null) {
                    FollowPill(following = following, onClick = onToggleFollow)
                }
            }

            // What the list is, in its own words. Only the sources that carry
            // one have it, and a page without it simply has one line less.
            if (description.isNotEmpty()) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = dev.lelonio.square.ui.theme.Ink.copy(alpha = 0.62f),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 14.dp, start = 8.dp, end = 8.dp),
                )
            }
        }

        // What the header becomes: the same title and the same three controls,
        // at the size a bar can carry them. It arrives in the second half of the
        // travel, as the full-size version finishes leaving.
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(collapsedHeight)
                .padding(top = topPadding)
                .padding(horizontal = 6.dp)
                .graphicsLayer { alpha = (collapse() * 2f - 1f).coerceIn(0f, 1f) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Composed only while this bar is the half of the header that
            // answers, and free to be: its alpha ramp starts at the same
            // half-collapse that flips `barActive`, so for the whole of the
            // other half it is drawing nothing anyway.
            //
            // What it buys is the hit targets. `enabled = false` does not take
            // an IconButton's target away — it only stops it acting — and a
            // Box hit-tests its children from the top down, so the invisible
            // bar's four icons were swallowing every touch that landed on the
            // right-hand side of the open header. The download button lives
            // exactly there and did nothing at all; so, it turns out, did the
            // add-to-library button on every album page.
            if (!barActive) return@Row

            CompositionLocalProvider(LocalFluidIconSize provides 20.dp) {
                FluidCapsuleAction(
                    icon = PhosphorIcons.Regular.ArrowLeft,
                    contentDescription = stringResource(R.string.back),
                    onClick = onBack,
                    enabled = barActive,
                    tint = dev.lelonio.square.ui.theme.Ink,
                )
            }
            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium,
                    color = dev.lelonio.square.ui.theme.Ink,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (canDownload && downloadStatus != null) {
                    Text(downloadStatus, style = MaterialTheme.typography.labelSmall,
                        color = dev.lelonio.square.ui.theme.InkDim,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            CompositionLocalProvider(LocalFluidIconSize provides 18.dp) {
                FluidCapsuleAction(
                    icon = if (searching) PhosphorIcons.Regular.X else PhosphorIcons.Fill.MagnifyingGlass,
                    contentDescription = stringResource(R.string.search_in_tracks),
                    onClick = onToggleSearch,
                    enabled = barActive,
                    tint = dev.lelonio.square.ui.theme.Ink,
                )
                FluidCapsuleAction(
                    icon = PhosphorIcons.Regular.Shuffle,
                    contentDescription = stringResource(R.string.shuffle),
                    onClick = onToggleShuffle,
                    enabled = barActive,
                    tint = if (shuffleOn) MaterialTheme.colorScheme.primary else dev.lelonio.square.ui.theme.Ink,
                )
            }
            if (canDownload) {
                val downloaded = downloadPhase == I09DownloadPhase.COMPLETE
                val kept = downloadState !is OwnerState.None || downloadPhase != I09DownloadPhase.NONE
                val busy = downloadState is OwnerState.Running
                CompositionLocalProvider(LocalFluidIconSize provides if (busy) 14.dp else 18.dp) {
                    FluidCapsuleAction(
                        icon = when {
                            busy -> PhosphorIcons.Fill.Stop
                            downloaded -> PhosphorIcons.Fill.ArrowCircleDown
                            downloadPhase == I09DownloadPhase.PARTIAL || downloadPhase == I09DownloadPhase.INCOMPLETE ->
                                PhosphorIcons.Regular.Warning
                            else -> PhosphorIcons.Regular.ArrowCircleDown
                        },
                        contentDescription = stringResource(
                            if (kept) R.string.remove_download else R.string.download,
                        ),
                        onClick = onToggleDownload,
                        enabled = barActive && downloadEnabled,
                        tint = if (downloadError) {
                            MaterialTheme.colorScheme.error
                        } else if (downloaded || busy) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            dev.lelonio.square.ui.theme.Ink
                        },
                        modifier = Modifier.semantics { stateDescription = downloadStatus.orEmpty() },
                    )
                }
            }
            CompositionLocalProvider(LocalFluidIconSize provides 22.dp) {
                FluidCapsuleAction(
                    icon = if (playing) PhosphorIcons.Fill.Pause else PhosphorIcons.Fill.Play,
                    contentDescription = stringResource(if (playing) R.string.pause else R.string.play),
                    onClick = onPlay,
                    enabled = barActive,
                    tint = dev.lelonio.square.ui.theme.Ink,
                )
            }
        }
    }
    }
}

/**
 * The cover at the top of the page, and the fade that ends it.
 *
 * Drawn below the header rather than in it, because the header holds the glass
 * controls and glass cannot sample a layer it is part of. Both use
 * [heroCollapse], so the picture and the title it sits under close together.
 */
@Composable
private fun HeroArt(
    uri: String?,
    artworkUrl: String?,
    name: String,
    pageColor: Color,
    heroPx: Int,
    collapsedPx: Int,
    collapse: () -> Float,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .heroCollapse(heroPx, collapsedPx, collapse),
    ) {
        if (uri != null) {
            dev.lelonio.square.ui.components.PlaylistCover(
                playlist = dev.lelonio.square.data.CatalogPlaylist(
                    uri = uri,
                    name = name,
                    artworkUrl = artworkUrl,
                ),
                modifier = Modifier.fillMaxSize(),
                corner = 0.dp,
            )
        } else {
            Artwork(
                url = artworkUrl,
                title = name,
                modifier = Modifier.fillMaxSize(),
                corner = 0.dp,
            )
        }

        // The bottom stops fade to the page colour itself, not to black. That is
        // what makes the cover run into the page instead of ending on an edge:
        // the last row of the image and the first row of the background are the
        // same colour. Fading to black over a page that is not black just moves
        // the seam and adds a dark band.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        // Turns over with the page, because what it is protecting turns over
                        // too. This darkens the top of the sleeve so that what sits on it stays
                        // legible — and on a light phone what sits on it is the system clock in
                        // near-black glyphs, which a black wash was making harder to read rather
                        // than easier. `pageWash` is the helper for exactly this and it was the
                        // one stop of this gradient not going through it.
                        0f to dev.lelonio.square.ui.theme.pageWash(0.35f),
                        0.28f to Color.Transparent,
                        0.58f to pageColor.copy(alpha = 0.55f),
                        0.82f to pageColor.copy(alpha = 0.94f),
                        1f to pageColor,
                    ),
                ),
        )
    }
}

/**
 * The header genuinely shrinks: the content keeps its full size and is clipped
 * by the box around it, which is what makes the cover look like it is being
 * rolled up rather than moved off.
 */
private fun Modifier.heroCollapse(
    heroPx: Int,
    collapsedPx: Int,
    collapse: () -> Float,
): Modifier = layout { measurable, constraints ->
    val height = androidx.compose.ui.util.lerp(heroPx, collapsedPx, collapse())
    val placeable = measurable.measure(
        constraints.copy(minHeight = heroPx, maxHeight = heroPx),
    )
    layout(constraints.maxWidth, height) {
        // Anchored to the bottom of the picture, so what stays visible as it
        // closes is the part the title sits on.
        placeable.place(0, height - heroPx)
    }
}.clipToBounds()

/**
 * A pane of glass shaped like a capsule, for actions that belong together.
 *
 * Refraction alone is invisible here. The page under these controls is a flat
 * colour taken from the cover, and bending a flat colour gives the same flat
 * colour back: the buttons came out as plain discs, which is the note in the
 * layer above about glass having nothing to bend. What makes glass read against
 * a flat field is its edge, so this adds the two things an edge has — a film so
 * the pane is a shade lighter than what it lies on, and a bright rim where the
 * light would catch it.
 */
/**
 * What the page's capsule looks like, with no glass and no gestures.
 *
 * The morph menu's travelling surface carries this while the menu is out: the
 * anchor hides itself, and what stands on its pixel has to be the same picture
 * or the hand-over shows. Inert by contract — icons and a divider, nothing that
 * reads state — because it is held in a state object rather than composed here.
 */
@Composable
fun CapsuleFace() {
    Row(
        Modifier.height(42.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            PhosphorIcons.Regular.Export,
            contentDescription = null,
            tint = dev.lelonio.square.ui.theme.Ink,
            modifier = Modifier.padding(horizontal = 13.dp).size(19.dp),
        )
        Box(
            Modifier
                .height(20.dp)
                .width(1.dp)
                .background(dev.lelonio.square.ui.theme.glassFilm(0.22f)),
        )
        Icon(
            PhosphorIcons.Regular.DotsThree,
            contentDescription = null,
            tint = dev.lelonio.square.ui.theme.Ink,
            modifier = Modifier.padding(horizontal = 13.dp).size(19.dp),
        )
    }
}

@Composable
private fun GlassCapsule(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    // The engine's floating glass, on a photograph: the same family as the bar
    // and the pill, with the film the engine keeps for pictures. It was the
    // app's own renderer until 3.0, with a hand-drawn edge on top; the engine's
    // rim is the edge now, and there is one.
    Row(
        modifier
            .height(42.dp)
            .glassSurface(
                state = dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop.current
                    ?: dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop(),
                tint = dev.antigravity.fluidengine.ui.fluid.GlassDefaults.floatingTintOnPhoto(),
                shape = dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape,
                role = dev.antigravity.fluidengine.ui.fluid.GlassRole.Floating,
            ),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** One half of [GlassCapsule], sized so the two halves are the same target. */
@Composable
private fun CapsuleAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    /** False while the collapsed bar owns the touch; see `chromeExpanded`. */
    enabled: Boolean = true,
) {
    Box(
        Modifier
            .size(width = 46.dp, height = 42.dp)
            .fluidPressable(onClick = onClick, enabled = enabled, pressedScale = 0.92f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = dev.lelonio.square.ui.theme.Ink,
            modifier = Modifier.size(19.dp),
        )
    }
}

/** On the cover, so the app's [GlassButton] with the photo tint until FY-67; see [GlassCapsule]. */
@Composable
private fun CircleAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    size: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    /** Lit in the accent when the thing it switches is on. */
    active: Boolean = false,
) {
    // Animated, because this one is now a switch: a state that changes under
    // the finger has to be seen changing.
    val tint by androidx.compose.animation.animateColorAsState(
        if (active) MaterialTheme.colorScheme.primary else dev.lelonio.square.ui.theme.Ink,
        label = "circle action",
    )
    GlassButton(
        onClick = onClick,
        // See GlassCapsule: over the page's flat colour the refraction has
        // nothing to bend, and only the film and the rim say this is glass.
        modifier = Modifier
            .size(size)
            .border(0.6.dp, dev.lelonio.square.ui.theme.glassEdge(0.30f), CircleShape),
        contentHeight = size,
        contentPadding = 0.dp,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(size * 0.44f),
        )
    }
}

/**
 * The little mark in a row that says this song is here.
 *
 * Nothing at all until a download exists for the track. That is the whole rule:
 * an ordinary playlist reads exactly as it did before this feature, and the
 * mark appearing is itself the news. There is no "not downloaded" state to draw
 * because a row full of empty placeholders would be worse than no marks.
 *
 * Not clickable. A single track is downloaded from its menu, and a tiny target
 * that started hundreds of kilobytes on a mis-tap has no business inside a list
 * whose whole job is to be scrolled.
 */
@Composable
private fun DownloadMark(state: DownloadState) {
    val running = state as? DownloadState.Running
    // Queued deliberately draws nothing. A playlist of four hundred songs would
    // otherwise sprout four hundred marks the instant the button is pressed,
    // which says "all downloaded" a good ten minutes before it is true.
    if (state !is DownloadState.Done && state !is DownloadState.Failed && running == null) return

    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .padding(end = 6.dp)
            .size(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            state is DownloadState.Failed -> Icon(
                PhosphorIcons.Regular.Warning,
                contentDescription = stringResource(R.string.wf_i09_file_failed),
                tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp),
            )
            state is DownloadState.Done -> Icon(
                PhosphorIcons.Fill.ArrowCircleDown,
                contentDescription = stringResource(R.string.downloaded),
                tint = accent,
                modifier = Modifier.size(14.dp),
            )

            // A thin ring rather than the app's spinner: at fourteen density
            // pixels inside a scrolling list, anything with a label or a fill
            // is a smudge.
            else -> {
                val progress by animateFloatAsState(
                    targetValue = running?.progress ?: 0f,
                    animationSpec = FluidMotion.crossFade(320),
                    label = "row download",
                )
                androidx.compose.foundation.Canvas(Modifier.size(12.dp)) {
                    val stroke = 1.6.dp.toPx()
                    drawArc(
                        color = accent.copy(alpha = 0.28f),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = androidx.compose.ui.geometry.Offset(stroke / 2f, stroke / 2f),
                        size = androidx.compose.ui.geometry.Size(
                            this.size.width - stroke,
                            this.size.height - stroke,
                        ),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
                    )
                    drawArc(
                        color = accent,
                        startAngle = -90f,
                        // A stub of ring even at zero, so a track that has
                        // only just started still reads as busy.
                        sweepAngle = (360f * progress).coerceAtLeast(24f),
                        useCenter = false,
                        topLeft = androidx.compose.ui.geometry.Offset(stroke / 2f, stroke / 2f),
                        size = androidx.compose.ui.geometry.Size(
                            this.size.width - stroke,
                            this.size.height - stroke,
                        ),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = stroke,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun i09DownloadStatus(
    state: OwnerState, phase: I09DownloadPhase, failures: Int, retryPending: Boolean,
): String? {
    val count = when (state) {
        is OwnerState.Partial -> pluralStringResource(R.plurals.wf_i09_download_count, state.total, state.done, state.total)
        is OwnerState.Running -> pluralStringResource(R.plurals.wf_i09_download_count, state.total, state.done, state.total)
        else -> null
    }
    val scope = when (phase) {
        I09DownloadPhase.READING -> stringResource(R.string.wf_i08_download_reading)
        I09DownloadPhase.INCOMPLETE -> stringResource(R.string.wf_i08_download_incomplete)
        I09DownloadPhase.COMPLETE -> stringResource(R.string.downloaded)
        I09DownloadPhase.PARTIAL -> stringResource(R.string.wf_i09_partial)
        else -> null
    }
    val failure = if (failures > 0) pluralStringResource(
        if (retryPending) R.plurals.wf_i09_retry_pending else R.plurals.wf_i09_download_failed, failures, failures,
    ) else null
    return listOfNotNull(count, scope, failure).takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

@Composable
private fun DownloadAction(
    state: OwnerState,
    phase: I09DownloadPhase,
    status: String?,
    hasFailure: Boolean,
    enabled: Boolean,
    size: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val running = state as? OwnerState.Running
    val complete = phase == I09DownloadPhase.COMPLETE
    val incomplete = phase == I09DownloadPhase.PARTIAL || phase == I09DownloadPhase.INCOMPLETE
    val kept = state !is OwnerState.None || phase != I09DownloadPhase.NONE
    val lit = kept || running != null

    val tint by androidx.compose.animation.animateColorAsState(
        if (hasFailure) MaterialTheme.colorScheme.error else if (complete || running != null) accent
            else dev.lelonio.square.ui.theme.Ink,
        label = "download action",
    )
    // Eased, so a ring that jumps a track at a time still reads as travel.
    val progress by animateFloatAsState(
        targetValue = running?.progress ?: 0f,
        animationSpec = FluidMotion.crossFade(320),
        label = "download progress",
    )

    Box(contentAlignment = Alignment.Center) {
        GlassButton(
            onClick = onClick,
            isInteractive = enabled,
            modifier = Modifier
                .semantics { stateDescription = status.orEmpty() }
                .size(size)
                .border(0.6.dp, dev.lelonio.square.ui.theme.glassEdge(0.30f), CircleShape),
            contentHeight = size,
            contentPadding = 0.dp,
        ) {
            Icon(
                when {
                    running != null -> PhosphorIcons.Fill.Stop
                    complete -> PhosphorIcons.Fill.ArrowCircleDown
                    incomplete -> PhosphorIcons.Regular.Warning
                    else -> PhosphorIcons.Regular.ArrowCircleDown
                },
                contentDescription = stringResource(
                    if (lit) R.string.remove_download else R.string.download,
                ),
                tint = tint,
                modifier = Modifier.size(size * if (running != null) 0.30f else 0.44f),
            )
        }
        if (running != null) {
            // Read out here: a draw block is not a composition, and the page's
            // ink is a composition local.
            val ink = dev.lelonio.square.ui.theme.Ink
            // Drawn over the button, never inside it: the glass samples the
            // page's backdrop, and anything painted into that layer would be
            // sampled by the very surface drawing it.
            androidx.compose.foundation.Canvas(Modifier.size(size)) {
                val stroke = 2.5.dp.toPx()
                val inset = androidx.compose.ui.geometry.Offset(stroke / 2f, stroke / 2f)
                val ring = androidx.compose.ui.geometry.Size(
                    this.size.width - stroke,
                    this.size.height - stroke,
                )
                // A track under the arc. Without it the ring is only legible
                // where it has already travelled, and on a page whose accent
                // comes from a dark cover that is nearly nowhere: the button
                // read as an ordinary circle that had stopped doing anything.
                drawArc(
                    color = ink.copy(alpha = 0.22f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = inset,
                    size = ring,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
                )
                drawArc(
                    // White, not the page accent. The accent here is taken from
                    // the cover, and on a dark one it is a grey barely brighter
                    // than the track behind it: the ring was there and could not
                    // be seen filling, which is the only thing it exists to do.
                    color = ink,
                    startAngle = -90f,
                    // Never quite nothing: a queue that has just been told to
                    // start has no bytes to show for it yet, and an empty ring
                    // beside a stop button says the tap did not take.
                    sweepAngle = (360f * progress).coerceAtLeast(10f),
                    useCenter = false,
                    topLeft = inset,
                    size = ring,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = stroke,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    ),
                )
            }
        }
    }
}

@Composable
private fun AlbumStrip(
    albums: List<dev.lelonio.square.data.SearchItem>,
    title: String,
    onOpen: (dev.lelonio.square.data.SearchItem) -> Unit,
    /** Artists are circles everywhere in the app; records stay square. */
    round: Boolean = false,
) {
    val tileShape = if (round) CircleShape else ContinuousCornerShape(14.dp)
    Column(Modifier.padding(top = 18.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 24.dp, bottom = 10.dp),
        )
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Once per address: a list read in pages can repeat one (C14).
            items(items = albums.distinctBy { it.uri }, key = { it.uri }) { album ->
                Column(
                    Modifier
                        .width(132.dp)
                        .fluidPressable(onClick = { onOpen(album) }),
                    horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start,
                ) {
                    Artwork(
                        url = album.artworkUrl,
                        title = album.title,
                        modifier = Modifier
                            .size(132.dp)
                            .softShadow(tileShape, elevation = 14.dp),
                        corner = if (round) 66.dp else 14.dp,
                        decodeSize = 132.dp,
                    )
                    Text(
                        album.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = if (LocalDensity.current.fontScale >= 1.5f) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = if (round) TextAlign.Center else TextAlign.Start,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    if (album.subtitle.isNotBlank()) {
                        Text(
                            album.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    sort: TrackSort,
    /** The sort, as the rows of the menu the sort button becomes. */
    sortActions: () -> List<dev.antigravity.fluidengine.ui.fluid.FluidContextAction>,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 14.dp, top = 22.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))

        // The engine's menu, from a button that becomes it (3.0.1). On the
        // ground and not on the page: the button lives inside the recording the
        // page's glass is made from, and glass sampling a layer it is drawn
        // into recurses until the process dies.
        androidx.compose.runtime.CompositionLocalProvider(
            dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop provides
                (dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop.current
                    ?: dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop()),
        ) {
            dev.antigravity.fluidengine.ui.fluid.FluidBarAction(
                icon = PhosphorIcons.Regular.ArrowsDownUp,
                contentDescription = stringResource(R.string.sort),
                onClick = {},
                actions = sortActions,
                opensOn = dev.antigravity.fluidengine.ui.fluid.FluidMenuOpensOn.Tap,
            )
        }

    }
}

/** What the hero shrinks to: a bar, under the status bar's own inset. */
private val COLLAPSED_BAR_HEIGHT = 56.dp

/** Tall enough to be the top of the screen rather than a banner above a list. */
private val HERO_HEIGHT = 420.dp

/** Where the page ends up once the cover's colour has faded out of it. */
/**
 * The colour a record's page ends on.
 *
 * Follows the app, not the record: the cover's own colour is at the top and this
 * is what it fades into, so it has to be the page under it rather than a second
 * opinion about the record.
 */
private val PageFloor: Color
    @androidx.compose.runtime.Composable get() = dev.lelonio.square.ui.theme.pageFloor

/**
 * The page tone for a cover.
 *
 * The dominant colour arrives at full saturation — it has to, it is picked to
 * identify the artwork — and using it as a background would put text on a
 * fluorescent field. Most of the way to black keeps the hue recognisable and
 * nothing else. A null cover falls back to the floor rather than to grey.
 */
private fun pageColorFor(accent: Color?, floor: Color): Color =
    accent?.let { lerp(it, floor, 0.78f) } ?: floor

/** The playing row's film and rim, in the page's ink. */
private const val PLAYING_FILM = 0.08f
private const val PLAYING_RIM = 0.10f

@Composable
private fun TrackRow(
    track: CatalogTrack,
    position: Int,
    isCurrent: Boolean,
    playing: Boolean,
    onClick: () -> Unit,
    contextActions: List<dev.antigravity.fluidengine.ui.fluid.FluidContextAction>,
    /** Nothing is drawn until a download for this track exists; see below. */
    download: DownloadState = DownloadState.None,
    /**
     * Offline, and this one is not on the phone.
     *
     * Dimmed and inert rather than hidden: a playlist that quietly loses two
     * thirds of its rows is a playlist the listener no longer recognises, and
     * the songs come back the moment there is a connection. The menu still
     * opens — copying a link or queueing for later are things worth doing
     * about a song you cannot play right now.
     */
    unavailable: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val shape = ContinuousCornerShape(14.dp)
    // One menu, two ways in: the long press the hand expects, and the dots the
    // eye does. Both lift this very row; see the library's tiles.
    val contextMenu = dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu(
        actions = { contextActions },
    )
    // The menu's own word, the engine's Open, and only if it opens: the
    // platform LongPress that was here came on top of it, outside the 70 ms
    // net, and read as a knock-knock.
    val haptics = dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics.current
    val raiseMenu = {
        if (contextMenu.open()) {
            haptics.play(dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent.Open)
        }
    }
    // Eased rather than snapped: rows change state on every track advance, and
    // a hard cut in the middle of a list draws the eye more than the change
    // deserves.
    val highlight by animateFloatAsState(
        targetValue = if (isCurrent) 1f else 0f,
        animationSpec = FluidMotion.crossFade(260),
        label = "row",
    )
    val rowInk = MaterialTheme.colorScheme.onSurface
    Row(
        modifier = modifier
            .fillMaxWidth()
            // The panel's room is the list's now; see the note on it.
            .padding(start = 18.dp, end = 18.dp, top = 2.dp, bottom = 2.dp)
            // The playing row lifts onto its own card. With covers gone from the
            // list, a tint alone was too quiet to find while scrolling.
            .clip(shape)
            // Made of the page's own ink, as the app's flat panes are: a film
            // and a hairline rim. It was the theme's surface, which follows the
            // phone rather than the record, so a dark record in the light
            // setting got the light setting's half-white film and the playing
            // row turned into a milky slab over the page.
            .drawBehind {
                if (highlight <= 0f) return@drawBehind
                val radius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx())
                drawRoundRect(rowInk.copy(alpha = PLAYING_FILM * highlight), cornerRadius = radius)
                val rim = 0.8.dp.toPx()
                drawRoundRect(
                    rowInk.copy(alpha = PLAYING_RIM * highlight),
                    topLeft = androidx.compose.ui.geometry.Offset(rim / 2, rim / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - rim, size.height - rim),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius.x - rim / 2),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(rim),
                )
            }
            .fluidContextMenuAnchor(contextMenu)
            .fluidPressable(
                // Inert rather than disabled: `enabled = false` would take the
                // long press with it, and copying a link or queueing a song for
                // when there is a connection again are still worth doing.
                onClick = { if (!unavailable) onClick() },
                onLongClick = { raiseMenu() },
                pressedScale = if (unavailable) 1f else 0.985f,
                // The menu says Open when it opens; nothing else on the hold.
                longClickHaptic = null,
            )
            .padding(horizontal = 12.dp, vertical = 11.dp)
            // Only when it is actually dimmed. `graphicsLayer` gives every row
            // it is applied to a render layer of its own, whatever the alpha —
            // so a plain `alpha = 1f` on a scrolling list of glass rows is a
            // few dozen offscreen buffers bought for nothing.
            .then(if (unavailable) Modifier.alpha(0.42f) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The record, not the row number. A list of covers is scanned by
        // recognition rather than by reading, and the position of a song in a
        // playlist is the least interesting thing about it. The playing row
        // still says so, with the meter drawn over its own cover.
        Box(contentAlignment = Alignment.Center) {
            Artwork(
                url = track.artworkUrl,
                title = track.name,
                modifier = Modifier.size(46.dp),
                corner = 8.dp,
                decodeSize = 46.dp,
            )
            if (isCurrent && playing) {
                Box(
                    Modifier
                        .size(46.dp)
                        .clip(ContinuousCornerShape(8.dp))
                        .background(dev.lelonio.square.ui.theme.pageWash(0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        PhosphorIcons.Fill.Waveform,
                        contentDescription = stringResource(R.string.now_playing),
                        tint = dev.lelonio.square.ui.theme.Ink,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        Column(
            Modifier
                .weight(1f)
                .padding(start = 14.dp),
        ) {
            Text(
                text = track.name,
                style = MaterialTheme.typography.titleMedium,
                // The page's ink, bolder, rather than the accent: the accent is
                // taken from whatever is playing, and on a record's own page it
                // was the record's colour written on the record's colour.
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 2.dp),
            ) {
                // The mark, and only once there is something to mark. A row for
                // a track nobody has asked for looks exactly as it did before
                // downloads existed — no greyed-out placeholder, nothing to
                // read past. Starting a download is the row menu's job, so this
                // never needs to be a target.
                DownloadMark(download)
                // L7 (Square 8a2cb31b): the rating before the names, where
                // every other client puts it, and only on the rows that carry one.
                if (track.explicit) {
                    dev.lelonio.square.ui.components.ExplicitMark(
                        modifier = Modifier.padding(end = 6.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    // Artist and length on one line, as the reference has it:
                    // two stacked grey lines under every title turn the list
                    // into a wall of secondary text.
                    text = "${track.artist} · ${formatDuration(track.durationMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // No dots at the end of the row any more: the long press is the way
        // in, and it lifts the row itself — a tap-sized gesture cannot record
        // the picture the lift needs, and rows read cleaner without the
        // furniture.
    }
}

/**
 * What can be done with one track, without leaving the list.
 *
 * Only actions this app can actually carry out: the queue and the playlists,
 * plus the link, since sharing a track is the one thing people leave a music
 * app to do. No "go to album" — the track model carries the album's name for
 * display and not its URI, so the entry would be there and not work.
 */
/**
 * The web address for a track URI, which is what a share expects.
 *
 * Whichever service the track came from: sharing a YouTube track as a Spotify
 * link would point at something that is not the same recording, or at nothing.
 */
fun CatalogTrack.openLink(): String {
    val id = uri.substringAfterLast(':')
    return if (uri.startsWith("ytmusic:")) {
        "https://music.youtube.com/watch?v=$id"
    } else {
        "https://open.spotify.com/track/$id"
    }
}

/**
 * The web address for a page: a playlist, an album, an artist.
 *
 * The same shape as a track's, and told apart the same way — a `ytmusic:` uri
 * belongs to one service and a `spotify:` one to the other, and a link handed to
 * the wrong service points at nothing.
 */
fun openLinkOf(uri: String): String {
    val id = uri.substringAfterLast(':')
    if (uri.startsWith("ytmusic:")) {
        return "https://music.youtube.com/playlist?list=$id"
    }
    val kind = uri.split(':').getOrNull(1) ?: "playlist"
    return "https://open.spotify.com/$kind/$id"
}

/** The room a status takes in the list, with what it says in the middle. */
@Composable
private fun StatusBox(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 180.dp)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** A status in a sentence: quiet and centred, never a heading. */
@Composable
private fun StatusMessage(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

private fun TrackSort.comparator(): Comparator<CatalogTrack> = when (this) {
    // Stable no-op: the list is already in playlist order.
    TrackSort.ORIGINAL -> Comparator { _, _ -> 0 }
    TrackSort.TITLE -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
    TrackSort.ARTIST -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.artist }
    // ADDED is handled by orderPlaylistTracksByAddedAt before this comparator.
    TrackSort.ADDED -> Comparator { _, _ -> 0 }
    TrackSort.DURATION -> compareBy { it.durationMs }
}

fun formatDuration(ms: Long): String {
    if (ms <= 0) return "--:--"
    val minutes = TimeUnit.MILLISECONDS.toMinutes(ms)
    val seconds = TimeUnit.MILLISECONDS.toSeconds(ms) % 60
    return "%d:%02d".format(minutes, seconds)
}

/** Total playlist length, in hours and minutes rather than a running clock. */
@Composable
private fun formatTotal(ms: Long): String {
    val hours = TimeUnit.MILLISECONDS.toHours(ms)
    val minutes = TimeUnit.MILLISECONDS.toMinutes(ms) % 60
    return if (hours > 0) stringResource(R.string.hours_minutes, hours, minutes)
    else stringResource(R.string.minutes_only, minutes)
}

/**
 * Who the artist is, in the two facts Spotify itself leads with, and the one
 * thing there is to do about them.
 *
 * The follower count is the only number on the page that says how big somebody
 * is, and the genres are the only words: without them an artist page is a list
 * of records that could belong to anyone. Both are quiet — this is a caption
 * under a name, not a dashboard.
 */
@Composable
private fun ArtistAbout(
    followers: Int,
    monthlyListeners: Int?,
    genres: List<String>,
) {
    Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp)) {
        // Last month's listeners when Spotify says (C22), as the player's Info
        // panel already reads; the followers otherwise. Same caption, same look.
        val line = listOfNotNull(
            monthlyListeners?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.monthly_listeners, it, compact(it)) }
                ?: followers.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.followers_count, it, compact(it)) },
            genres.take(2).joinToString(" · ") { it.replaceFirstChar(Char::uppercase) }
                .takeIf { it.isNotEmpty() },
        ).joinToString(" · ")

        if (line.isNotEmpty()) {
            Text(
                line,
                style = MaterialTheme.typography.bodySmall,
                color = InkDim,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

    }
}

/**
 * The names under an album's title, each its own way in (L1, from Square
 * 25b4f31b by Lelonio). Written as one line, as before; a name that has a page
 * is a button for TalkBack, with the artist's name as what it says.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AlbumArtistLine(
    artists: List<dev.lelonio.square.data.CatalogArtist>,
    onOpen: (dev.lelonio.square.data.CatalogArtist) -> Unit,
) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier.padding(top = 2.dp),
    ) {
        artists.forEachIndexed { index, credit ->
            // A 48 dp target for each name, as the platform asks of anything
            // pressed; the name itself stays the size of the line.
            Text(
                text = credit.name,
                style = MaterialTheme.typography.titleSmall,
                color = dev.lelonio.square.ui.theme.Ink.copy(alpha = 0.86f),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .widthIn(min = 48.dp)
                    .wrapContentHeight(Alignment.CenterVertically)
                    .then(
                        if (credit.uri != null) {
                            Modifier.fluidPressable(onClick = { onOpen(credit) }, pressedScale = 0.97f)
                                .semantics { role = androidx.compose.ui.semantics.Role.Button }
                        } else {
                            Modifier
                        },
                    ),
                textAlign = TextAlign.Center,
            )
            // The comma is for the eye: TalkBack moves from name to name.
            if (index < artists.lastIndex) {
                Text(
                    ", ",
                    style = MaterialTheme.typography.titleSmall,
                    color = dev.lelonio.square.ui.theme.Ink.copy(alpha = 0.86f),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .wrapContentHeight(Alignment.CenterVertically)
                        .clearAndSetSemantics { },
                )
            }
        }
    }
}

/**
 * The record they put out last (L9, from Square f915b407 by Lelonio).
 *
 * One row of the engine's grouped list rather than a card of the app's own:
 * the cover, the kind of record over its name, and the day and the songs
 * under it. The whole row opens the record.
 */
@Composable
private fun LatestReleaseCard(
    release: dev.lelonio.square.data.ArtistRelease,
    onOpen: () -> Unit,
) {
    val songs = release.trackCount.takeIf { it > 0 }
        ?.let { pluralStringResource(R.plurals.release_song_count, it, it) }
    val subtitle = listOfNotNull(
        releaseDateLabel(release.releaseDate).takeIf { it.isNotBlank() },
        songs,
    ).joinToString(" · ")
    dev.antigravity.fluidengine.ui.theme.FluidListGroup(
        glass = true,
        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp),
    ) {
        dev.antigravity.fluidengine.ui.theme.FluidListRow(
            title = release.title,
            subtitle = subtitle,
            eyebrow = stringResource(R.string.latest_release),
            titleMaxLines = 2,
            leading = {
                Artwork(
                    url = release.artworkUrl,
                    title = release.title,
                    modifier = Modifier.size(56.dp),
                    corner = 8.dp,
                    decodeSize = 56.dp,
                )
            },
            leadingTile = false,
            onClick = onOpen,
            modifier = Modifier.testTag("artist-latest-release"),
        )
    }
}

/**
 * Who they are, in Spotify's words (L9). A few lines and the engine's "more"
 * to open the rest in place: worth reading, not worth a screenful.
 */
@Composable
private fun ArtistBiography(biography: String) {
    Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 8.dp)) {
        Text(
            stringResource(R.string.artist_about),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 8.dp).semantics { heading() },
        )
        dev.antigravity.fluidengine.ui.fluid.FluidExpandableText(
            text = biography,
            collapsedMaxLines = 4,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            moreColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("artist-biography"),
        )
    }
}

/**
 * Follow, and the same button saying it is already done.
 *
 * Outlined once followed rather than filled: it is then a state to read and
 * occasionally undo, not something to press, and two solid buttons side by side
 * both ask to be the one you tap.
 */
@Composable
private fun FollowPill(following: Boolean, onClick: () -> Unit) {
    FluidButton(
        text = stringResource(if (following) R.string.following else R.string.follow),
        onClick = onClick,
        style = if (following) FluidButtonStyle.Tinted else FluidButtonStyle.Filled,
        size = FluidButtonSize.Medium,
    )
}

/**
 * A follower count as somebody would say it out loud: 1,2 Mln, 340 mila.
 *
 * Spotify shows the exact number and nobody reads it; what the digits are for
 * is the order of magnitude, and seven of them take a line to say what two do.
 */
private fun compact(count: Int): String = when {
    count >= 1_000_000 -> String.format("%.1fM", count / 1_000_000f)
    count >= 1_000 -> "${count / 1_000}K"
    else -> count.toString()
}

/** The list and its menus share this projection; indices always name source occurrences. */
internal fun playlistVisibleOccurrences(
    tracks: List<CatalogTrack>, query: String, sort: TrackSort, descending: Boolean,
): List<IndexedValue<CatalogTrack>> {
    val filtered = tracks.withIndex().filter { matchesTrackText(it.value, query) }
    return if (sort == TrackSort.ADDED) {
        dev.lelonio.square.data.orderPlaylistOccurrencesByAddedAt(filtered, oldestFirst = descending)
    } else {
        val comparator = sort.comparator()
        filtered.sortedWith { a, b -> comparator.compare(a.value, b.value) }
            .let { if (descending) it.reversed() else it }
    }
}
