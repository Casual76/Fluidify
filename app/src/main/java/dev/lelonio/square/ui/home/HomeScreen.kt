package dev.lelonio.square.ui.home

import dev.antigravity.fluidengine.ui.fluid.FluidAvatarItem
import dev.antigravity.fluidengine.ui.fluid.FluidAvatarStack
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidSkeletonDefaults
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.fluidOverscrollContent
import dev.antigravity.fluidengine.ui.fluid.fluidOverscrollEdge
import dev.antigravity.fluidengine.ui.fluid.rememberFluidEdgeOverscroll
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberCombinedGlassBackdrop
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawOutline
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.SpotifyLogo
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Icon
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.data.sortedByRecentlyOpened
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.loadingSemantics
import dev.lelonio.square.ui.components.AppIcon
import dev.lelonio.square.ui.components.Artwork
import dev.lelonio.square.ui.components.PlaylistCover
import dev.lelonio.square.ui.components.FluidifyWordmark
import dev.lelonio.square.ui.components.accountButton
import androidx.compose.ui.layout.layout
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.lelonio.square.ui.components.menuTile
import dev.lelonio.square.ui.theme.Ink
import dev.lelonio.square.ui.theme.InkDim
import dev.lelonio.square.ui.theme.softShadow
import dev.lelonio.square.ui.components.PageFilters
import dev.lelonio.square.ui.components.PageMargin
import dev.lelonio.square.ui.components.PageMessage
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.adamglin.phosphoricons.regular.CloudSlash
import com.adamglin.phosphoricons.regular.MusicNotes
import com.adamglin.phosphoricons.regular.Plugs
import com.adamglin.phosphoricons.regular.WarningCircle
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.IntSize
import dev.lelonio.square.ui.components.CoverWords
import dev.lelonio.square.ui.components.rememberSoftCover
import dev.lelonio.square.ui.components.PageFailure
import dev.lelonio.square.ui.components.Round
import dev.lelonio.square.ui.components.SectionBottom
import dev.lelonio.square.ui.components.SectionTop
import dev.lelonio.square.ui.components.Shelf
import dev.lelonio.square.ui.components.ShelfSpacing
import dev.lelonio.square.ui.components.ShelfTile
import dev.lelonio.square.ui.components.TileGap
import dev.lelonio.square.ui.components.TileShape
import dev.lelonio.square.ui.components.TileSize
import dev.antigravity.fluidengine.ui.fluid.FluidCollapsingTitle
import dev.antigravity.fluidengine.ui.fluid.FluidCollapsingTopBar
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidTitleCollapse
import dev.antigravity.fluidengine.ui.fluid.fluidTitleCollapseOrigin
import dev.antigravity.fluidengine.ui.fluid.rememberFluidTitleCollapse
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.wrapContentHeight
import dev.lelonio.square.ui.components.AppPlate
import dev.lelonio.square.ui.components.panelRoom
import dev.lelonio.square.ui.components.rememberPanelRoom
import androidx.compose.material3.Typography

/**
 * What the feed is showing.
 *
 * Chips rather than a second tab bar: they sit inside the page, under the name,
 * and "Tutto" is genuinely the whole thing rather than a fourth view. The
 * sections keep their order in every one of them, so switching never rearranges
 * what stays on screen.
 */
private enum class Feed(@StringRes val label: Int) {
    ALL(R.string.feed_all),
    /**
     * The year's Wrapped, as Spotify's app has it under its chip: the door to the stories, then
     * the account's Wrapped playlists and Spotify's hub for the year. Only while there is a
     * Wrapped to show (see `rememberWrappedOffer`), right after "All", where Spotify puts it.
     */
    WRAPPED(R.string.wrapped_chip),
    FOR_YOU(R.string.feed_for_you),
    LIBRARY(R.string.library),
    RELEASES(R.string.feed_releases),
    ARTISTS(R.string.artists),
}

/**
 * The home page.
 *
 * Rewritten from scratch rather than adjusted. The previous version had grown
 * from a plain Material list — filled buttons, section headings, a progress
 * spinner in the middle of the page — and adding glass cards on top of it left
 * two design languages sharing a screen. Everything here is drawn on the same
 * material as the bars and the player: no Material containers, no elevation, no
 * accent-filled buttons.
 */
/**
 * How long the filter dissolve takes.
 *
 * The same number as the library page, deliberately: they are the same gesture
 * on two screens and a listener moving between them should not feel a seam.
 */
private const val FILTER_FADE_MS = 180

@Composable
fun HomeScreen(
    state: MainViewModel.UiState,
    contentPadding: PaddingValues,
    /**
     * The artwork wash on its own, for the bar that takes the mark over.
     *
     * Not the page-wide recording: that one contains this bar, and glass
     * blurring a photograph of itself is the one thing this material cannot do.
     */
    ground: dev.antigravity.fluidengine.ui.fluid.GlassBackdropState,
    onLogIn: () -> Unit,
    onRetry: () -> Unit,
    onOpenPlaylist: (CatalogPlaylist) -> Unit,
    /** URIs most recently opened first; see PlaylistOrderStore. */
    playlistOrder: List<String>,
    recent: List<CatalogTrack>,
    onPlayRecent: (List<CatalogTrack>, Int) -> Unit,
    /** Plays a row of the feed, told which row it was so the player can say so. */
    onPlayFeed: (List<CatalogTrack>, Int, String) -> Unit,
    feed: MainViewModel.FeedState,
    onOpenItem: (SearchItem) -> Unit,
    /** What a long press on a song, or on a playlist, an album or an artist, offers: the lists of the Library. */
    trackActions: (CatalogTrack) -> List<FluidContextAction> = { emptyList() },
    collectionActions: (CatalogPlaylist) -> List<FluidContextAction> = { emptyList() },
    onOpenSettings: () -> Unit,
    /** Friend activity, for the faces beside the account picture. */
    friends: List<dev.lelonio.square.data.FriendListen> = emptyList(),
    onOpenFriends: () -> Unit = {},
    onPlayTrending: (List<CatalogTrack>, Int) -> Unit = { _, _ -> },
    /**
     * Spotify's own personalised shelves, empty when the gateway said nothing.
     *
     * Shown above the rows this app builds itself. They are what the listener
     * recognises as their home page, and unlike everything below them they
     * cannot be reconstructed from the account's playlists.
     */
    shelves: List<dev.lelonio.square.data.HomeShelf> = emptyList(),
    airPods: dev.lelonio.square.ui.airpods.AirPodsUiBinding? = null,
    /** Adds a track to the queue; the Wrapped's song pill uses it when told to (see below). */
    onEnqueueWrapped: (CatalogTrack, (Boolean) -> Unit) -> Unit = { _, complete -> complete(false) },
    onSaveWrappedFile: (dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem) -> Boolean = { false },
    /** Signed in, library or not: a failure without an account offers the way in, not «Retry» (CA-1). */
    signedIn: Boolean = true,
    /** What there is to say of the network, above the rows. */
    networkLine: dev.lelonio.square.ui.components.PagesLine? = null,
    /** Turns the listener's own offline switch back off. */
    onLeaveOffline: () -> Unit = {},
    /** False when the phone has no network that works: signing in would only fail. */
    network: Boolean = true,
) {
    val itemActions: (SearchItem) -> List<FluidContextAction> = { item ->
        collectionActions(CatalogPlaylist(item.uri, item.title, item.artworkUrl))
    }
    when (state) {
        MainViewModel.UiState.LoggedOut -> Centered {
            AppIcon(84.dp)
            FluidifyWordmark(height = 28.dp)
            // A line under the mark, centred like everything around it. As a
            // `FluidEmptyState` with no illustration it became a bold heading
            // flush left under a centred logo and button.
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

        // «Log out» stood here, as large as the retry above it: one wrong tap with the network down, and no way back in.
        // The settings have it, with a question first (F-14, G1-06).
        is MainViewModel.UiState.Failed -> Centered {
            PageFailure(state.message, signedIn, onRetry, onLogIn, onOpenSettings,
                remedy = if (state.leaveOffline) stringResource(R.string.senza_rete_torna_online) to onLeaveOffline else null)
        }

        is MainViewModel.UiState.Ready -> {
            // Saved rather than remembered, like the scroll position below it:
            // both are undone by leaving for a playlist and coming back, and a
            // page that forgets which shelf you were reading is the same
            // complaint as one that forgets where you were in it.
            var filterName by rememberSaveable { mutableStateOf(Feed.ALL.name) }
            // The year's Wrapped, read once from Spotify in its season; its chip shows only
            // while there is one, and a chip that goes (the season closes) leaves "All" lit.
            val wrapped by dev.lelonio.square.ui.wrapped.rememberWrappedOffer()
            val chips = remember(wrapped != null) {
                Feed.entries.filter { it != Feed.WRAPPED || wrapped != null }
            }
            val filter = chips.firstOrNull { it.name == filterName } ?: Feed.ALL
            var wrappedOpen by rememberSaveable { mutableStateOf(false) }
            // A Wrapped that goes (the season closes, another account) takes its stories and its
            // chip with it, rather than leaving them to come back by themselves the next time
            // there is one.
            LaunchedEffect(wrapped == null) {
                if (wrapped == null) {
                    wrappedOpen = false
                    if (filterName == Feed.WRAPPED.name) filterName = Feed.ALL.name
                }
            }
            val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
            LaunchedEffect(filter) {
                if (filter == Feed.WRAPPED) {
                    dev.lelonio.square.data.wrapped.SpotifyWrapped.loadHub(
                        (appContext as dev.lelonio.square.SquareApplication).gateway,
                    )
                }
            }
            val wrappedLabel = stringResource(R.string.wrapped_chip)
            wrapped?.let { offer ->
                // The engine's story viewer stays composed and opens with `visible` (F8.99).
                dev.lelonio.square.ui.wrapped.WrappedStories(
                    visible = wrappedOpen,
                    stories = offer.stories,
                    year = offer.year,
                    songAddsToQueue = dev.lelonio.square.ui.wrapped.WRAPPED_SONG_ADDS_TO_QUEUE,
                    onPlaySong = { song ->
                        val track = CatalogTrack(uri = song.uri, name = song.name, artist = song.artist, artworkUrl = song.cover)
                        onPlayFeed(listOf(track), 0, wrappedLabel)
                    },
                    onQueueSong = { song, complete ->
                        val track = CatalogTrack(uri = song.uri, name = song.name, artist = song.artist, artworkUrl = song.cover)
                        onEnqueueWrapped(track, complete)
                    },
                    onSaveFile = onSaveWrappedFile,
                    onDismiss = { wrappedOpen = false },
                )
            }
            // Read once here rather than inside the rows: the label travels
            // with the play so the player can say where the song came from,
            // and that is a plain string by the time it leaves this screen.
            val onRepeatLabel = stringResource(R.string.on_repeat)
            val classicsLabel = stringResource(R.string.all_time_favourites)
            // Spotify's rootlist arrives in the order the account added them,
            // which for an old account is close to arbitrary — the playlist
            // opened every day can sit thirtieth.
            val playlists = remember(state.playlists, playlistOrder) {
                // The phone's own music belongs to the library rather than to
                // this page: home is what the service put together for the
                // listener, and a folder of files is not that.
                state.playlists
                    .filterNot { dev.lelonio.square.data.LocalLibrary.isLocalContext(it.uri) }
                    .sortedByRecentlyOpened(playlistOrder)
            }
            val listState = rememberLazyListState()
            val chipsScroll = rememberScrollState()

            // The app's name is the title of this page, as «Library» is of that one: the engine's, large among the rows and
            // small in the bar, and there in the ink that is read on whatever goes by under it (D1). Its disc is of the
            // page, and goes with it.
            val barHeight = contentPadding.calculateTopPadding() + FluidScreenDefaults.ControlRowHeight
            val brand = rememberBrand()
            val brandTop = barHeight + HeaderAir + brand.line + HeaderAir
            val collapse = rememberFluidTitleCollapse(
                title = brand.name,
                listState = listState,
                horizontalPadding = PageMargin + DiscSize + DiscGap,
                topBarHeight = brandTop + brand.nameTop,
            )
            var airPodsRightPx by remember { mutableFloatStateOf(0f) }

            // What this page's own body looks like, on its own. With the ground
            // under it that is an opaque image containing no chrome, which is
            // the only thing the bar above is allowed to blur.
            val bodyGlass = dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop()
            val barBackdrop = dev.antigravity.fluidengine.ui.fluid.rememberCombinedGlassBackdrop(
                ground,
                bodyGlass,
            )

            // Back to the top when the view changes. The lists have nothing in
            // common, so keeping the old offset drops the new one in the middle
            // of itself.
            //
            // The first run is skipped, and that is the whole point: an effect
            // keyed on the filter also runs when this screen is composed, which
            // is every time the listener comes back from a playlist. The page
            // they left halfway down was being scrolled to the top under them
            // for a filter that had not changed at all.
            var scrolledFor by rememberSaveable { mutableStateOf(filter.name) }
            LaunchedEffect(filter) {
                if (scrolledFor != filter.name) {
                    scrolledFor = filter.name
                    listState.scrollToItem(0)
                }
            }

            val overscroll = rememberFluidEdgeOverscroll()

            Box(Modifier.fillMaxSize().fluidTitleCollapseOrigin(collapse)) {
                AnimatedContent(
                    targetState = filter,
                    transitionSpec = {
                        // A dissolve, and nothing else. The same fix the library
                        // page already carries, for the same reason — this one
                        // was simply missed.
                        //
                        // The header and its filter chips are the first item
                        // *inside* this list, and the list is what is being
                        // animated, so a slide draws the whole header twice at
                        // two heights at once: caught on video, "Fluidify" and
                        // the chip row visibly doubled and offset for a fifth of
                        // a second. Fading two copies that sit exactly on top of
                        // each other is invisible, because the header is the
                        // same in both; only the shelves underneath, which
                        // genuinely differ, are seen to change.
                        fadeIn(FluidMotion.fadeIn(FILTER_FADE_MS))
                            .togetherWith(fadeOut(FluidMotion.fadeOut(FILTER_FADE_MS)))
                            .using(SizeTransform(clip = false))
                    },
                    label = "feed",
                ) { current ->
                // "Everything" means Spotify's own home when there is one.
                //
                // The sections below it are this app standing in for a home
                // page it could not read: what the account plays most, what it
                // came back to, new releases. Once the real one arrives they
                // are a second, worse answer to the same question, printed
                // underneath the first. They keep their own chips, so nothing
                // is lost — only the pile on the front page.
                // Only the Wrapped page needs to join the three catalogues. Use
                // the animated page's own filter so its exit keeps its content.
                val wrappedHub = if (current == Feed.WRAPPED)
                    dev.lelonio.square.data.wrapped.SpotifyWrapped.hub.collectAsState().value else null
                val wrappedHubLoading = current == Feed.WRAPPED &&
                    dev.lelonio.square.data.wrapped.SpotifyWrapped.hubLoading.collectAsState().value
                val offer = wrapped
                val wrappedShelves = if (current == Feed.WRAPPED && offer != null) {
                    val title = stringResource(R.string.wrapped_for_you)
                    val first = stringResource(R.string.wrapped_playlist, offer.year)
                    val other = stringResource(R.string.wrapped_playlist_n)
                    remember(offer, wrappedHub, state.playlists, shelves, title, first, other) {
                        val own = dev.lelonio.square.data.wrapped.WrappedHub.ownPlaylists(
                            found = offer.playlists,
                            known = buildList {
                                addAll(state.playlists)
                                shelves.forEach { addAll(it.items) }
                                wrappedHub.orEmpty().forEach { addAll(it.items) }
                            },
                            neutralName = { n -> if (n == 1) first else String.format(other, offer.year, n) },
                        )
                        dev.lelonio.square.data.wrapped.WrappedHub.shelves(own, title, wrappedHub.orEmpty())
                    }
                } else emptyList()
                val visibleShelves = remember(shelves) { shelves.filter { it.items.isNotEmpty() } }
                val ownFeed = visibleShelves.isEmpty()
                val showReleases = (current == Feed.ALL && ownFeed) || current == Feed.RELEASES
                val showArtists = (current == Feed.ALL && ownFeed) || current == Feed.ARTISTS
                val showLibrary = (current == Feed.ALL && ownFeed) || current == Feed.LIBRARY
                // Read out here: a LazyListScope is not a composition.
                val columns = artistColumns
                val showForYou = (current == Feed.ALL && ownFeed) || current == Feed.FOR_YOU
                val filter = current
                val notice = if (current == Feed.WRAPPED) null else i10HomeNotice(I10HomeFilter.valueOf(current.name), feed,
                    visibleShelves.isNotEmpty(), playlists.isNotEmpty(), recent.isNotEmpty())
                // One breath for every placeholder on the page; see SkeletonBreath.
                val skeletonBreath = rememberSkeletonBreath()

                LazyColumn(
                    Modifier
                        .fillMaxSize()
                        .fluidOverscrollEdge(overscroll)
                        // Held still while the feed is moving: recording the
                        // page for the glass to sample is a full traversal of
                        // it per frame, and a fling is when that costs most and
                        // is worth least. See the engine's layerBackdrop.
                        .glassBackdropSource(bodyGlass, frozen = { listState.isScrollInProgress })
                        .fluidOverscrollContent(overscroll),
                    state = listState,
                    // The bar over this list is glass, not a lid: it has to have
                    // the page's own top under it to refract, so the list starts
                    // at the top of the screen and the header inside it makes
                    // the room instead.
                    contentPadding = PaddingValues(
                        bottom = contentPadding.calculateBottomPadding(),
                    ),
                    overscrollEffect = null,
                ) {
                    // The header, as the first thing IN the page rather than
                    // chrome bolted over it. It used to shrink in place and stay
                    // — which meant the filters were always reachable and the
                    // top of the page was never the top of the page. Now it goes
                    // where the page goes, and the mark it carries is picked up
                    // by the bar on the way past.
                    item(key = "header", contentType = "header") {
                        Header(
                            name = state.displayName,
                            service = R.string.backend_spotify,
                            serviceIcon = PhosphorIcons.Regular.SpotifyLogo,
                            // The chip that is lit is the one that was tapped.
                            // It used to follow whichever section the scroll had
                            // reached, which read as a control changing itself:
                            // the chips look like a filter, so a lit one has to
                            // mean "this is what you are looking at because you
                            // asked for it".
                            highlighted = filter,
                            chips = chips,
                            topPadding = barHeight,
                            chipsScroll = chipsScroll,
                            onFilter = { filterName = it.name },
                            onAirPodsRight = { airPodsRightPx = it },
                            brand = brand,
                            collapse = collapse,
                        )
                    }
                    // Always there, and nothing tall while there is nothing to say: the rows keep their places.
                    item(key = "network", contentType = "network") {
                        dev.lelonio.square.ui.components.PagesNotice(
                            networkLine, onRetry, onLeaveOffline,
                            Modifier.padding(start = 20.dp, end = 20.dp + dev.lelonio.square.ui.theme.LocalPageEndInset.current),
                        )
                    }
                // Spotify's own shelves come first, because they are what the
                // listener recognises as their home and the only rows here that
                // this app could not have built itself. What the account has
                // been playing follows: it is worth having, and it is also the
                // same answer for weeks at a time.
                //
                // Every feed section keeps its place while it is still being
                // fetched. The account's playlists and its recent tracks are
                // held on the device and draw at once; everything else is a Web
                // API round trip a second or two behind, and without a
                // placeholder the page arrived in two halves and shifted under
                // whatever was being read.
                if (filter == Feed.WRAPPED) {
                    wrapped?.let { offer ->
                        item(key = "wrapped-hero", contentType = "wrapped-hero") {
                            dev.lelonio.square.ui.wrapped.WrappedHero(
                                year = offer.year,
                                onOpen = { wrappedOpen = true },
                                modifier = Modifier.padding(
                                    start = PageMargin,
                                    end = PageMargin + dev.lelonio.square.ui.theme.LocalPageEndInset.current,
                                    top = 12.dp,
                                ),
                            )
                        }
                    }
                    wrappedShelves.forEach { shelf ->
                        item(contentType = "shelf") { Heading(shelf.title) }
                        item(contentType = "shelf") {
                            Carousel(shelf.items, key = { it.uri }) { entry ->
                                PlaylistTile(entry, collectionActions) { onOpenPlaylist(entry) }
                            }
                        }
                    }
                    if (wrappedHub == null && wrappedHubLoading) {
                        item(contentType = "skeleton") {
                            SkeletonSection(skeletonBreath, SkeletonKind.TILES)
                        }
                    }
                }

                if (filter == Feed.ALL || filter == Feed.FOR_YOU) {
                    visibleShelves.forEach { shelf ->
                        item(contentType = "shelf") { Heading(shelf.title) }
                        item(contentType = "shelf") {
                            Carousel(shelf.items, key = { it.uri }) { entry ->
                                PlaylistTile(entry, collectionActions) { onOpenPlaylist(entry) }
                            }
                        }
                    }
                }

                if (showForYou && feed.topTracks.isEmpty() &&
                    feed.sections[dev.lelonio.square.ui.requests.I07FeedSection.TOP_TRACKS] == dev.lelonio.square.ui.requests.I07FeedStatus.LOADING) {
                    item(contentType = "skeleton") {
                        SkeletonSection(skeletonBreath, SkeletonKind.TILES)
                    }
                }

                if (showForYou && feed.topTracks.isNotEmpty()) {
                    item(contentType = Feed.FOR_YOU.name) { Heading(stringResource(R.string.on_repeat)) }
                    item(contentType = Feed.FOR_YOU.name) {
                        TrackRow(feed.topTracks, trackActions) { index ->
                            onPlayFeed(feed.topTracks, index, onRepeatLabel)
                        }
                    }
                }

                if (showForYou && feed.jumpBackIn.isEmpty() &&
                    feed.sections[dev.lelonio.square.ui.requests.I07FeedSection.RECENT_CONTEXTS] == dev.lelonio.square.ui.requests.I07FeedStatus.LOADING) {
                    item(contentType = "skeleton") {
                        SkeletonSection(skeletonBreath, SkeletonKind.TILES)
                    }
                }

                if (showForYou && feed.jumpBackIn.isNotEmpty()) {
                    item(contentType = Feed.FOR_YOU.name) { Heading(stringResource(R.string.jump_back_in)) }
                    item(contentType = Feed.FOR_YOU.name) {
                        Carousel(feed.jumpBackIn, key = { it.uri }) { item ->
                            FeedTile(item, itemActions) { onOpenItem(item) }
                        }
                    }
                }

                // Not the name alone over nothing, for an account with no playlist yet (G1-43).
                if (playlists.isNotEmpty() && (showLibrary || (filter == Feed.ALL && shelves.isEmpty()))) {
                    item(contentType = Feed.LIBRARY.name) { Heading(stringResource(R.string.your_playlists)) }
                    item(contentType = Feed.LIBRARY.name) {
                        Carousel(
                            playlists.take(if (showLibrary) LIBRARY_SIZE else CAROUSEL_SIZE),
                            key = { it.uri },
                        ) { playlist ->
                            PlaylistTile(playlist, collectionActions) { onOpenPlaylist(playlist) }
                        }
                    }
                }

                if (showReleases && feed.newReleases.isEmpty() &&
                    feed.sections[dev.lelonio.square.ui.requests.I07FeedSection.RELEASES] == dev.lelonio.square.ui.requests.I07FeedStatus.LOADING) {
                    item(contentType = "skeleton") {
                        SkeletonSection(skeletonBreath, SkeletonKind.CARD)
                    }
                }

                if (showReleases && feed.newReleases.isNotEmpty()) {
                    item(contentType = Feed.RELEASES.name) { Heading(stringResource(R.string.feed_releases)) }
                    // Cards rather than another row of thumbnails. A carousel
                    // says "here is a list, pick one"; this is meant to be
                    // looked at, so each release gets the width of the page and
                    // the cover carries it.
                    items(
                        feed.newReleases.take(FEED_SIZE),
                        key = { it.uri },
                        contentType = { Feed.RELEASES.name },
                    ) { item ->
                        FeedCard(item, itemActions) { onOpenItem(item) }
                    }
                }

                // Novità, but only from artists the account listens to. Sits
                // under the catalogue-wide releases on purpose: it is the
                // narrower of the two and the one worth reaching first.
                if ((showReleases || showForYou) && feed.fromYourArtists.isNotEmpty()) {
                    item(contentType = Feed.FOR_YOU.name) { Heading(stringResource(R.string.new_from_your_artists)) }
                    item(contentType = Feed.FOR_YOU.name) {
                        Carousel(feed.fromYourArtists, key = { it.uri }) { item ->
                            FeedTile(item, itemActions) { onOpenItem(item) }
                        }
                    }
                }

                if (showArtists && feed.topArtists.isEmpty() &&
                    feed.sections[dev.lelonio.square.ui.requests.I07FeedSection.ARTISTS] == dev.lelonio.square.ui.requests.I07FeedStatus.LOADING) {
                    item(contentType = "skeleton") {
                        SkeletonSection(skeletonBreath, SkeletonKind.ARTISTS)
                    }
                }

                if (showArtists && feed.topArtists.isNotEmpty()) {
                    item(contentType = Feed.ARTISTS.name) { Heading(stringResource(R.string.listening_artists)) }
                    // A grid rather than a carousel. A row shows three artists
                    // and hides the rest behind a sideways scroll nobody makes
                    // twice; the same list down the page is read at a glance.
                    // Rows of a list rather than a nested grid, which cannot go
                    // inside a scrolling column without being given a height.
                    items(
                        feed.topArtists.chunked(columns),
                        key = { row -> row.first().uri },
                        contentType = { Feed.ARTISTS.name },
                    ) { row ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = PageMargin, end = PageMargin + dev.lelonio.square.ui.theme.LocalPageEndInset.current, top = 8.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            row.forEach { artist ->
                                ArtistCell(artist, itemActions, Modifier.weight(1f)) { onOpenItem(artist) }
                            }
                            // The last row keeps the others\' spacing instead of
                            // stretching two artists across the page.
                            repeat(columns - row.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                // Not under the releases either: what was played again is nothing that came out (G1-43).
                if (recent.isNotEmpty() && filter != Feed.ARTISTS && filter != Feed.WRAPPED && filter != Feed.RELEASES) {
                    item(contentType = Feed.LIBRARY.name) { Heading(stringResource(R.string.play_again)) }
                    item(contentType = Feed.LIBRARY.name) {
                        TrackRow(recent, trackActions) { index -> onPlayRecent(recent, index) }
                    }
                }

                // Last, because it is the least of a surprise: everything above
                // changes month to month, this is the account's own constants.
                if (showForYou && feed.allTimeTracks.isNotEmpty()) {
                    item(contentType = Feed.FOR_YOU.name) { Heading(stringResource(R.string.all_time_favourites)) }
                    item(contentType = Feed.FOR_YOU.name) {
                        TrackRow(feed.allTimeTracks, trackActions) { index ->
                            onPlayFeed(feed.allTimeTracks, index, classicsLabel)
                        }
                    }
                }

                // Spotify's DJ, one discreet row, only while Soloist plays (S7; ui/soloist/SoloistDj.kt).
                item(key = "soloist-dj", contentType = "soloist-dj") { dev.lelonio.square.ui.soloist.SoloistDjRow() }

                if (notice != null) item(key = "filter-status", contentType = "status") {
                    val again = notice == I10HomeNotice.FAILED || notice == I10HomeNotice.PENDING
                    PageMessage(
                        title = stringResource(when (notice) {
                            I10HomeNotice.LOADING -> R.string.wf_i10_home_loading
                            I10HomeNotice.SETUP -> R.string.wf_i10_home_setup
                            I10HomeNotice.OFFLINE -> R.string.wf_i10_home_offline
                            I10HomeNotice.FAILED -> R.string.wf_i10_home_failed
                            I10HomeNotice.PENDING -> R.string.wf_i10_home_pending
                            I10HomeNotice.EMPTY -> R.string.wf_i10_home_empty
                        }),
                        icon = when (notice) {
                            I10HomeNotice.OFFLINE -> PhosphorIcons.Regular.CloudSlash
                            I10HomeNotice.FAILED -> PhosphorIcons.Regular.WarningCircle
                            I10HomeNotice.SETUP -> PhosphorIcons.Regular.Plugs
                            else -> PhosphorIcons.Regular.MusicNotes
                        },
                        // What would bring the rows, and the page that has some.
                        action = when {
                            notice == I10HomeNotice.SETUP -> stringResource(R.string.log_in_with_spotify)
                            again -> stringResource(R.string.retry)
                            else -> null
                        },
                        onAction = if (notice == I10HomeNotice.SETUP) onLogIn else onRetry,
                        other = if (filter != Feed.ALL) stringResource(R.string.wf_i10_show_all) else null,
                        onOther = { filterName = Feed.ALL.name },
                    )
                }
                item(contentType = "tail") { Box(Modifier.height(24.dp)) }
                }
                }

                HomeAirPods(
                    airPods = airPods,
                    backdrop = barBackdrop,
                    top = brandTop,
                    brandRight = PageMargin + brand.width,
                    rowRightPx = { airPodsRightPx },
                    collapse = { collapse.collapseProgress },
                    contentTranslation = { overscroll.offsetPx },
                )

                // The account's picture and the friends, in the bar every page shares: going to
                // the library, that page's own buttons come out of the picture, and coming back
                // they are taken in again (docs/piano-4.0/MORPH-TASTI.md). They used to sit in
                // the header and scroll away with it.
                val settingsLabel = stringResource(R.string.settings)
                val friendsLabel = stringResource(R.string.friends_listening)
                val panelRoom = rememberPanelRoom()
                MaterialTheme(typography = brand.type) { FluidCollapsingTopBar(
                    title = brand.name,
                    collapse = collapse,
                    backdrop = barBackdrop,
                    barTint = dev.lelonio.square.ui.theme.pageBarTint(),
                    contentTranslation = { overscroll.offsetPx },
                    modifier = Modifier.align(Alignment.TopCenter),
                    toolbar = {
                    // Absent rather than empty when nobody is playing: a control that opens onto
                    // nothing is worse than no control. When somebody starts, it comes out of the
                    // picture beside it.
                    if (friends.isNotEmpty()) {
                        item(
                            id = dev.lelonio.square.ui.components.PageBarIds.Friends,
                            label = friendsLabel,
                            onClick = onOpenFriends,
                        ) { FriendFaces(friends) }
                    }
                    accountButton(state.displayName, state.avatarUrl, settingsLabel, onOpenSettings)
                    panelRoom(panelRoom)
                    },
                ) }
            }
        }
    }
}

/** The app's name and its disc at the top of Home: what they measure, which the title in the bar has to know beforehand. */
private class Brand(
    val name: String,
    /**
     * The theme's letters, with the largest at a size that does not follow the reader's: the engine writes its title in
     * it, here and in the bar, and this one is a name beside its mark, as it always was.
     */
    val type: Typography,
    /** From the disc to the end of the name. */
    val width: Dp,
    /** How far under the top of the disc the engine's title starts, for the name to stand in the middle of it. */
    val nameTop: Dp,
    /** How tall the line over it is: whose account this is. */
    val line: Dp,
)

@Composable
private fun rememberBrand(): Brand {
    val density = LocalDensity.current
    val type = MaterialTheme.typography
    val measurer = rememberTextMeasurer(2)
    return remember(density, type, measurer) {
        with(density) {
            val style = type.displayLarge.let { it.copy(fontSize = it.fontSize.value.dp.toSp(), lineHeight = it.lineHeight.value.dp.toSp()) }
            val name = measurer.measure(BrandName, style, maxLines = 1).size
            Brand(
                BrandName, type.copy(displayLarge = style),
                // A hair more than it measures, or a rounding would send its last letter to a second line.
                width = DiscSize + DiscGap + name.width.toDp() + 2.dp,
                nameTop = (DiscSize - name.height.toDp()) / 2 - FluidScreenDefaults.TitleTopSpacing,
                line = maxOf(measurer.measure(BrandName, type.labelLarge, maxLines = 1).size.height.toDp(), ServiceMark),
            )
        }
    }
}

/** Not a word to translate. */
private const val BrandName = "Fluidify"

/**
 * The capsule of the AirPods, in the middle of what is left between the name and the end of the header's row, while the
 * page is at its top. Over the page and not in it, because it refracts it.
 */
@Composable
private fun HomeAirPods(
    airPods: dev.lelonio.square.ui.airpods.AirPodsUiBinding?,
    backdrop: dev.antigravity.fluidengine.ui.fluid.GlassBackdropState,
    top: Dp,
    brandRight: Dp,
    /** The end of the header's row, page inset included, in the window's pixels. */
    rowRightPx: () -> Float,
    collapse: () -> Float,
    contentTranslation: () -> Float,
) {
    if (airPods?.homeVisible != true) return
    val density = LocalDensity.current
    var leftPx by remember { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxWidth().onGloballyPositioned { leftPx = it.positionInWindow().x }) {
        val markRightPx = with(density) { brandRight.toPx() }
        // A tab transition moves both window coordinates together. Only the
        // gap matters here, and Home itself need not observe either coordinate.
        val trailingLeftPx by remember(rowRightPx) {
            derivedStateOf { rowRightPx() - leftPx }
        }
        val rawRoomPx = trailingLeftPx - markRightPx
        val gapPx = ((rawRoomPx - with(density) { 96.dp.toPx() }) / 2f).coerceIn(0f, with(density) { 8.dp.toPx() })
        val capsuleWidthPx = minOf(with(density) { 120.dp.toPx() }, rawRoomPx - 2 * gapPx)
        val capsuleStartPx = (markRightPx + trailingLeftPx - capsuleWidthPx) / 2f
        if (capsuleWidthPx >= with(density) { 96.dp.toPx() } &&
            remember(trailingLeftPx, markRightPx, capsuleWidthPx, collapse, gapPx) {
                derivedStateOf {
                    dev.lelonio.square.ui.airpods.airPodsHeaderFits(
                        trailingLeftPx, markRightPx, 0f, capsuleWidthPx, collapse(), 2 * gapPx)
                }
            }.value) {
            dev.lelonio.square.ui.airpods.AirPodsCapsule(airPods,
                Modifier.width(with(density) { capsuleWidthPx.toDp() })
                    .then(Modifier.offset {
                        androidx.compose.ui.unit.IntOffset(capsuleStartPx.toInt(), (top.toPx() + contentTranslation()).toInt())
                    }), backdrop = backdrop)
        }
    }
}

/** The disc beside the name, and what is between them. */
private val DiscSize = 44.dp
private val DiscGap = 14.dp

/** Over the line of the account, because the bar's own row is right above, and between that and the name. */
private val HeaderAir = 4.dp

/** The mark of the service, before the name of the account. */
private val ServiceMark = 15.dp

/**
 * Name, picture and filters, at the top of the page.
 *
 * It used to shrink in place and stay, on the argument that the filter chips are
 * a control and a control you have to scroll back to may as well not be there.
 * The cost was that the top of the page was never the top of the page: three
 * rows of chrome sat over every list, permanently. It scrolls away now, and the
 * way back is a flick — the bar below unfolds on the first upward scroll rather
 * than only at the top, so the chips are one gesture from anywhere.
 *
 * What the bar takes up is the name, as on every other page. The disc beside it
 * is of the page, and leaves with it.
 */
@Composable
private fun Header(
    modifier: Modifier = Modifier,
    name: String,
    /** Which service the page is showing: see the note on the line it draws. */
    @StringRes service: Int,
    /** Its mark, so the source is recognisable before the line is read. */
    serviceIcon: androidx.compose.ui.graphics.vector.ImageVector,
    brand: Brand,
    /** The name's way into the bar. */
    collapse: FluidTitleCollapse,
    /** The chip drawn as active: the one that was tapped. */
    highlighted: Feed,
    /** The chips there are today: the Wrapped's only in its season. */
    chips: List<Feed>,
    /** Where the row of chips is, for both copies of this header while one page dissolves into the next. */
    chipsScroll: androidx.compose.foundation.ScrollState,
    topPadding: Dp,
    onFilter: (Feed) -> Unit,
    onAirPodsRight: (Float) -> Unit = {},
    /**
     * False on a page with no feed to filter.
     *
     * The chips are the one part of this header that is Spotify's: they pick
     * between sections built out of that account's data, and YouTube's page is
     * whatever shelves the service itself sent.
     */
    showFilters: Boolean = true,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(top = topPadding),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                // The panel's room: without it the end of this row sat underneath
                // the now-playing panel on every tablet where something was playing.
                .padding(
                    start = PageMargin,
                    end = PageMargin + dev.lelonio.square.ui.theme.LocalPageEndInset.current,
                )
                .padding(top = HeaderAir),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                // The account, and which service it is an account for.
                //
                // Small and above rather than large and below, which is where
                // the name used to be: whose account it is changes nothing about
                // the page, while *which service* changes everything on it — the
                // catalogue, the playlists, what the player can do — and that
                // was nowhere on screen. Together they read as one line of
                // provenance over the app's own name.
                Row(Modifier.height(brand.line), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        serviceIcon,
                        contentDescription = stringResource(service),
                        tint = InkDim,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(ServiceMark),
                    )
                    Text(
                        listOfNotNull(
                            stringResource(service),
                            name.takeIf { it.isNotBlank() },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelLarge,
                        color = InkDim,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // The app's own name, which is what the page is. The engine's title has its own air over it and under it:
                // here the disc decides how much of it there is.
                Box(Modifier.padding(top = HeaderAir).size(brand.width, DiscSize).testTag("home-brand")) {
                    AppPlate(DiscSize)
                    Box(Modifier.padding(start = DiscSize + DiscGap).offset(y = brand.nameTop).wrapContentHeight(Alignment.Top, unbounded = true)) {
                        MaterialTheme(typography = brand.type) { FluidCollapsingTitle(brand.name, collapse) }
                    }
                }
            }

            // Where this row ends, for the AirPods' capsule that centres itself between here and the
            // mark. The account's picture and the friends used to close the row; they stand in the
            // bar above it now (see the page).
            Spacer(
                Modifier
                    .size(1.dp)
                    .testTag("home-airpods-trailing-boundary")
                    .onGloballyPositioned { onAirPodsRight(it.positionInWindow().x) },
            )
        }

        // The chips carry the header's bottom margin with them; without them
        // the list would start against the app's own name.
        if (showFilters) FilterRow(highlighted, chips, chipsScroll, onFilter) else Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun FilterRow(
    selected: Feed,
    chips: List<Feed>,
    scroll: androidx.compose.foundation.ScrollState,
    onSelect: (Feed) -> Unit,
) = PageFilters(
    options = chips,
    selected = selected,
    onSelect = onSelect,
    label = { stringResource(it.label) },
    end = dev.lelonio.square.ui.theme.LocalPageEndInset.current,
    // The Wrapped's chip carries a mark of its own: an occasion, not one more filter.
    leading = { if (it == Feed.WRAPPED) { { dev.lelonio.square.ui.wrapped.WrappedChipMark() } } else null },
    scroll = scroll,
)

/**
 * One release, the full width of the page, on its own cover out of focus.
 *
 * The words stand on the cover itself and not on a veil: dark on a light one and light on the rest, by what there is
 * under them and nowhere else (Alessio, 23/12). See [dev.lelonio.square.ui.components.CoverWords].
 */
@Composable
internal fun FeedCard(item: SearchItem, actions: (SearchItem) -> List<FluidContextAction>, onClick: () -> Unit) {
    val shape = ContinuousCornerShape(28.dp)
    val cover by rememberSoftCover(item.artworkUrl)
    val place = remember { WordsPlace() }
    // Read as the words are drawn, which is after they are laid out: the first frame with the cover has its ink, and
    // none of it is composed again for that. Of the cover this card is composed with, and not of the newest there is: a
    // draw that comes between the two had the ink of a cover that was not under it yet.
    val behind = cover
    val words = remember(behind) {
        derivedStateOf { behind?.wordsAt(place.card, place.top, place.bottom) ?: CoverWords.Waiting }
    }
    val air = 20.dp
    val edge = with(LocalDensity.current) { air.toPx() }
    Box(
        Modifier
            .padding(start = PageMargin, end = PageMargin + dev.lelonio.square.ui.theme.LocalPageEndInset.current, top = 8.dp, bottom = 8.dp)
            .fillMaxWidth()
            .softShadow(shape, elevation = 26.dp, spot = 0.55f)
            .clip(shape)
            .menuTile(onClick, pressedScale = 0.98f) { actions(item) }
            .onSizeChanged { place.card = it },
    ) {
        // The same cover twice, and that is the point.
        //
        // Spotify serves album art at 640px and no larger, so a cover stretched
        // across a 1080px-wide card is upscaled by nearly two and looks soft —
        // which is exactly the "low quality covers" this replaced. The
        // background is allowed to be soft, so it takes the full width; the copy
        // that has to be sharp is drawn well under its native size.
        //
        // Really soft: read at 24 dp and enlarged fifteen times, as it was, it was no blur
        // but a small picture made large, with the drawing and even the name on it still
        // there behind the words.
        when (behind) {
            null -> Artwork(url = null, title = item.title, modifier = Modifier.matchParentSize(), corner = 0.dp)
            else -> Image(
                bitmap = behind.image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().drawWithContent {
                    drawContent()
                    val laid = words.value
                    if (laid.calm.alpha > 0f) drawRect(laid.calm)
                    if (laid.film.alpha > 0f) drawRect(laid.film)
                },
            )
        }

        Column(
            Modifier
                .fillMaxWidth()
                .padding(air),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Artwork(
                url = item.artworkUrl,
                title = item.title,
                modifier = Modifier
                    .size(COVER_SIZE)
                    .softShadow(ContinuousCornerShape(18.dp), elevation = 24.dp, spot = 0.5f),
                corner = 18.dp,
                decodeSize = COVER_SIZE,
            )
            Column(
                Modifier.padding(top = 18.dp).onPlaced {
                    place.top = edge + it.positionInParent().y
                    place.bottom = place.top + it.size.height
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BasicText(
                    item.title,
                    style = MaterialTheme.typography.headlineLarge.copy(textAlign = TextAlign.Center),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = { words.value.ink },
                )
                if (item.subtitle.isNotBlank()) {
                    BasicText(
                        item.subtitle,
                        style = MaterialTheme.typography.bodyMedium.copy(textAlign = TextAlign.Center),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = { words.value.ink },
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
        }
    }
}

/** Where the words of a card stand in it. Written as they are laid out and read as they are drawn, in the same frame. */
@androidx.compose.runtime.Stable
private class WordsPlace {
    var card by mutableStateOf(IntSize.Zero)
    var top by mutableFloatStateOf(0f)
    var bottom by mutableFloatStateOf(0f)
}

/**
 * How many artists fit across the page without the names going to three lines.
 *
 * Three on a phone, and more as the window grows: the row is laid out by hand
 * (a grid cannot go inside a scrolling column without being given a height), so
 * the count is worked out here rather than by a `GridCells.Adaptive`. Same rule
 * though — a minimum cell, and as many as fit.
 */
private val artistColumns: Int
    @Composable get() {
        // The page's width, which on a window carrying the now-playing panel is
        // not the window's. Counted on the whole window the row fitted two more
        // artists than the space it is actually laid out in, and every name in
        // it went to a second line.
        val window = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
        val width = window - dev.lelonio.square.ui.theme.LocalPageEndInset.current.value.toInt()
        return ((width - 40) / ARTIST_CELL_MIN).coerceIn(3, 8)
    }

/** The narrowest an artist's portrait and name can be and still be read. */
private const val ARTIST_CELL_MIN = 132

/**
 * One cell of the artist grid: the same round portrait, sized by its column.
 */
@Composable
private fun ArtistCell(
    artist: SearchItem,
    actions: (SearchItem) -> List<FluidContextAction>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier.menuTile(onClick) { actions(artist) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Artwork(
            url = artist.artworkUrl,
            title = artist.title,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .softShadow(CircleShape, elevation = 14.dp),
            corner = Round,
            decodeSize = 160.dp,
        )
        Text(
            artist.title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
private fun PlaylistTile(playlist: CatalogPlaylist, actions: (CatalogPlaylist) -> List<FluidContextAction>, onClick: () -> Unit) =
    ShelfTile(playlist.name, line = null, onClick, { actions(playlist) }) { size, corner ->
        PlaylistCover(playlist = playlist, modifier = size, corner = corner, decodeSize = TileSize)
    }

@Composable
private fun TrackTile(track: CatalogTrack, actions: (CatalogTrack) -> List<FluidContextAction>, onClick: () -> Unit) =
    ShelfTile(track.name, line = track.artist, onClick, { actions(track) }) { size, corner ->
        Artwork(url = track.artworkUrl, title = track.name, modifier = size, corner = corner, decodeSize = TileSize)
    }

/** What a section will be made of. */
internal enum class SkeletonKind { TILES, CARD, ARTISTS }

/**
 * A section's shape, before the section has arrived.
 *
 * What it is for is the layout: holding the space means the rows that land
 * later land in the place they already occupied. So its blocks are as tall as what they
 * stand for, the names under a tile and the letters' own size included: they were not, and
 * the page moved down under the finger when the rows came (G1-27). It breathes, as the engine's
 * placeholders do (Alessio's call, 14/12/2026) — an opacity that comes and goes,
 * never a sweep of light across the page — and every block on the page breathes
 * with the same breath ([SkeletonBreath]); with animations off it holds still.
 */
@Composable
internal fun SkeletonSection(breath: SkeletonBreath, kind: SkeletonKind) {
    // Counted while it is on screen, so the breath runs only while there is a
    // placeholder to draw: an animation left going keeps the render thread awake.
    DisposableEffect(breath) {
        breath.users++
        onDispose { breath.users-- }
    }
    val type = MaterialTheme.typography
    val density = LocalDensity.current
    fun line(style: androidx.compose.ui.text.TextStyle): Dp = with(density) { style.lineHeight.toDp() }
    // The letters of a line, in the room of the line: a block as tall as that is a slab.
    @Composable
    fun Words(style: androidx.compose.ui.text.TextStyle, modifier: Modifier) =
        SkeletonBlock(breath, modifier.padding(vertical = line(style) * 0.18f), line(style) * 0.64f, ContinuousCornerShape(6.dp))

    val end = dev.lelonio.square.ui.theme.LocalPageEndInset.current
    Column(Modifier.testTag("home-skeleton")) {
        // Stands in for the heading.
        Words(type.headlineLarge, Modifier.padding(start = PageMargin, top = SectionTop).width(170.dp))
        when (kind) {
            SkeletonKind.CARD -> SkeletonBlock(
                breath = breath,
                modifier = Modifier
                    .padding(start = PageMargin, end = PageMargin + end, top = 8.dp, bottom = 8.dp)
                    .fillMaxWidth(),
                height = COVER_SIZE + 61.dp + line(type.headlineLarge) + line(type.bodyMedium),
                shape = ContinuousCornerShape(28.dp),
            )
            SkeletonKind.ARTISTS -> Row(
                Modifier.fillMaxWidth().padding(start = PageMargin, end = PageMargin + end, top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                repeat(artistColumns) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        SkeletonBlock(breath, Modifier.fillMaxWidth().aspectRatio(1f), height = null, CircleShape)
                        Words(type.bodyMedium, Modifier.padding(top = TileGap).fillMaxWidth(0.7f))
                    }
                }
            }
            SkeletonKind.TILES -> Row(
                // As many as it takes to reach the edge, and cut by it as the shelf itself is.
                Modifier.fillMaxWidth().clipToBounds().horizontalScroll(rememberScrollState(), enabled = false)
                    .padding(start = PageMargin, top = SectionBottom),
                horizontalArrangement = Arrangement.spacedBy(ShelfSpacing),
            ) {
                repeat(SKELETON_TILES) {
                    Column(Modifier.width(TileSize)) {
                        SkeletonBlock(breath, Modifier.fillMaxWidth(), TileSize, TileShape)
                        Words(type.titleMedium, Modifier.padding(top = TileGap).fillMaxWidth(0.8f))
                        Words(type.bodySmall, Modifier.fillMaxWidth(0.55f))
                    }
                }
            }
        }
    }
}

/** Enough to reach the edge of the screen, which is all a placeholder row is. */
private const val SKELETON_TILES = 3

/**
 * The one breath every placeholder on the home page shares.
 *
 * `FluidSkeleton` on its own makes a breath per block, and the page's sections
 * are a dozen blocks or more; the engine shares one only inside its ready-made
 * rows, tiles and paragraphs, whose group is not public (asked of the engine in
 * the components report, «Ritocchi dopo la revisione»). So the page keeps one
 * here: a frame loop that runs while at least one section is on screen and the
 * motion policy allows decoration, and a level the blocks read when they draw,
 * never in composition. The level comes off the clock, as the engine's pulse
 * does, so it beats with every other breath on screen.
 */
@androidx.compose.runtime.Stable
internal class SkeletonBreath {
    /** Sections on screen now; the loop runs while there is one. */
    var users by androidx.compose.runtime.mutableIntStateOf(0)

    /** Where the breath is, 0 (low) to 1 (high); negative while it holds still. */
    var level by mutableFloatStateOf(-1f)
}

@Composable
internal fun rememberSkeletonBreath(): SkeletonBreath {
    val breath = remember { SkeletonBreath() }
    val moving = dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy.current.allowDecorativeMotion
    LaunchedEffect(breath, moving) {
        breath.level = -1f
        if (!moving) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow { breath.users > 0 }.collectLatest { shown ->
            if (!shown) return@collectLatest
            while (true) {
                androidx.compose.runtime.withFrameMillis {
                    breath.level = skeletonBreathAt(System.currentTimeMillis())
                }
            }
        }
    }
    return breath
}

/**
 * The breath at [nowMillis]: up for [FluidMotion.PulseMillis], down as long, eased, counted from
 * the clock — the engine's `FluidMotion.pulse` started at the clock's phase, which is how its
 * own placeholders and live dots stay in step with each other.
 */
internal fun skeletonBreathAt(nowMillis: Long): Float {
    val half = FluidMotion.PulseMillis
    val phase = Math.floorMod(nowMillis, (half * 2).toLong()).toInt()
    val rising = if (phase < half) phase.toFloat() / half else (half * 2 - phase).toFloat() / half
    return androidx.compose.animation.core.EaseInOut.transform(rising)
}

/** A placeholder's opacity at [level] of the breath: the engine's resting one while the breath holds still. */
internal fun skeletonAlphaAt(level: Float): Float = if (level < 0f) {
    FluidSkeletonDefaults.RestAlpha
} else {
    androidx.compose.ui.util.lerp(FluidSkeletonDefaults.LowAlpha, FluidSkeletonDefaults.HighAlpha, level)
}

/** One placeholder block, at the engine's skeleton opacities, breathing with [breath]. */
@Composable
private fun SkeletonBlock(
    breath: SkeletonBreath,
    modifier: Modifier,
    /** Null for a block whose [modifier] says how tall it is. */
    height: Dp?,
    shape: androidx.compose.ui.graphics.Shape,
) {
    val ink = MaterialTheme.colorScheme.onSurface
    Box(
        modifier
            .then(if (height == null) Modifier else Modifier.height(height))
            .drawWithCache {
                val outline = shape.createOutline(size, layoutDirection, this)
                onDrawBehind {
                    drawOutline(outline = outline, color = ink, alpha = skeletonAlphaAt(breath.level))
                }
            },
    )
}

/** A row of tracks that play where they are tapped. */
@Composable
private fun TrackRow(
    tracks: List<CatalogTrack>,
    actions: (CatalogTrack) -> List<FluidContextAction>,
    onPlay: (Int) -> Unit,
) {
    Shelf(Modifier.padding(top = SectionBottom), end = dev.lelonio.square.ui.theme.LocalPageEndInset.current) {
        itemsIndexed(tracks, key = { _, track -> track.uri }) { index, track ->
            TrackTile(track, actions) { onPlay(index) }
        }
    }
}

/** An album or a playlist in a carousel: square art, name, who it is by. */
@Composable
private fun FeedTile(item: SearchItem, actions: (SearchItem) -> List<FluidContextAction>, onClick: () -> Unit) =
    ShelfTile(item.title, line = item.subtitle, onClick, { actions(item) }) { size, corner ->
        Artwork(url = item.artworkUrl, title = item.title, modifier = size, corner = corner, decodeSize = TileSize)
    }

@Composable
private fun <T> Carousel(
    items: List<T>,
    key: (T) -> Any,
    item: @Composable (T) -> Unit,
) {
    Shelf(Modifier.padding(top = SectionBottom), end = dev.lelonio.square.ui.theme.LocalPageEndInset.current) {
        items(items, key = key) { item(it) }
    }
}

@Composable
private fun Heading(text: String) {
    // 28, as Alessio chose for this page (DECISIONI.md); 17 on every other, see `SectionTitle`.
    Text(
        text,
        style = MaterialTheme.typography.headlineLarge,
        modifier = Modifier
            // Out from under the now-playing panel, as the row it names (B-08).
            .padding(start = PageMargin, end = PageMargin + dev.lelonio.square.ui.theme.LocalPageEndInset.current, top = SectionTop)
            .semantics { heading() },
    )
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
    // In the middle while there is room, and scrolling where there is not: a phone on its side, letters of twice
    // the size (G1-43).
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) { content() }
    }
}

/** Comfortably under the 640px Spotify serves, so it is never upscaled. */
private val COVER_SIZE = 210.dp

private const val FEED_SIZE = 6
private const val CAROUSEL_SIZE = 8

/** With the library filter on, the carousel is the whole point of the page. */
private const val LIBRARY_SIZE = 30

/**
 * The friends, as one control: the engine's mosaic of faces.
 *
 * Stacked rather than listed: the header has room for a gesture, not for a row
 * of names, and faces together are the one shape everybody already reads as
 * "these people, together".
 *
 * Ricontrollo dei componenti (minore):
 * - **The whole list goes to the mosaic.** It was cut to four first, so the
 *   engine's last cell could never say how many more there are («+N»).
 * - **A photo only where there is one.** Without a picture the cell is the
 *   engine's initial on the friend's own colour; `Artwork` was passed for every
 *   friend and painted its generated cover over that initial.
 */
@Composable
private fun FriendFaces(
    friends: List<dev.lelonio.square.data.FriendListen>,
) {
    val items = remember(friends) {
        friends.map { friend ->
            FluidAvatarItem(
                name = friend.userName,
                key = friend.userUri,
                image = friend.avatarUrl?.takeIf { it.isNotBlank() }?.let { url ->
                    @Composable {
                        Artwork(
                            url = url,
                            title = friend.userName,
                            modifier = Modifier.fillMaxSize(),
                            corner = 0.dp,
                            decodeSize = FACE,
                        )
                    }
                },
            )
        }
    }
    FluidAvatarStack(
        items = items,
        size = FACE,
    )
}

/** One face decode size for the friend mosaic. */
private val FACE = 36.dp
