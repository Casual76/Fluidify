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
import dev.antigravity.fluidengine.ui.fluid.glassSurface
import dev.antigravity.fluidengine.ui.fluid.rememberCombinedGlassBackdrop
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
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
import dev.lelonio.square.ui.components.AppLockup
import dev.lelonio.square.ui.components.Artwork
import dev.lelonio.square.ui.components.PlaylistCover
import dev.lelonio.square.ui.components.FluidifyWordmark
import dev.lelonio.square.ui.components.accountButton
import kotlinx.coroutines.launch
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
 * What the header is seated on: the darkest point of the wash under it.
 *
 * Named because two places have to agree on it — the header's own gradient, and
 * the strip an overscroll opens above the page, which is filled with this so the
 * two meet without a seam.
 */
private val HEADER_SEAT_DARK = Color.Black.copy(alpha = 0.45f)

/** The same seat, on the other side: the page's own veil is white there. */
private val HEADER_SEAT_LIGHT = Color.White.copy(alpha = 0.72f)

private val headerSeat: Color
    @Composable get() =
        if (dev.lelonio.square.ui.theme.LocalLightTheme.current) HEADER_SEAT_LIGHT else HEADER_SEAT_DARK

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

        is MainViewModel.UiState.Failed -> Centered {
            // The error's own sentence, centred and quiet, as it was: not a
            // bold heading flush left (see the signed-out page above).
            Text(
                state.message,
                style = MaterialTheme.typography.bodyMedium,
                color = InkDim,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 40.dp),
            )
            if (signedIn) GlassAction(stringResource(R.string.retry), onRetry)
            else GlassAction(stringResource(R.string.log_in_with_spotify), onLogIn)
            // «Log out» stood here, as large as the retry above it: one wrong tap with the network down, and
            // no way back in. The settings have it, with a question first (F-14, G1-06).
            FluidButton(
                text = stringResource(R.string.settings),
                onClick = onOpenSettings,
                style = FluidButtonStyle.Plain,
            )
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

            // Where the mark rests, and how far it has to go.
            //
            // The header is a list item now, so its position is the scroll's to
            // decide; the only thing measured here is where it starts, and it is
            // only believed while the list is actually at its top. Everything
            // else — the travel, the progress, the docked place — falls out of
            // that one number and the bar's own height.
            val density = LocalDensity.current
            val statusBar = contentPadding.calculateTopPadding()
            val barHeight = statusBar +
                dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults.ControlRowHeight
            var restingTopPx by remember { mutableFloatStateOf(Float.NaN) }
            var lockupHeightPx by remember { mutableFloatStateOf(0f) }
            var airPodsRightPx by remember { mutableFloatStateOf(0f) }
            val dockedCentrePx = with(density) {
                (statusBar + dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
                    .ControlRowHeight / 2).toPx()
            }
            // The distance between the mark's two homes, measured centre to
            // centre. NaN until the header has been laid out once at the top.
            val travelPx = restingTopPx + lockupHeightPx / 2f - dockedCentrePx

            // How far along that travel the scroll has taken it, 0 to 1.
            //
            // Read from the list rather than driven by a nested-scroll
            // connection: the list keeps its own fling untouched. Past the first
            // item the mark is simply docked — asking for the exact offset of
            // something scrolled far off screen means measuring items that no
            // longer exist.
            val collapse by remember(travelPx) {
                derivedStateOf {
                    if (listState.firstVisibleItemIndex > 0) 1f
                    else if (!travelPx.isFinite() || travelPx <= 1f) 0f
                    else (listState.firstVisibleItemScrollOffset / travelPx).coerceIn(0f, 1f)
                }
            }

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

            Box(Modifier.fillMaxSize()) {
                // The strip a pull opens above the page, filled to match it.
                //
                // The header carries its own seating — a wash of black fading
                // down into nothing, so it sits on the page rather than floating
                // over whatever has scrolled under it — and the header is the
                // first item *in* the list. `fluidOverscrollContent` translates
                // the list, so that wash travels with it, and a pull uncovers a
                // strip of unwashed backdrop with a hard edge along the top of
                // the header. Caught by holding the gesture rather than flinging
                // it: `input swipe` lets go, and the strip is only there while
                // the finger is down.
                //
                // Nothing the list draws can reach up there — the translation
                // moves its clip along with everything else — so the strip is
                // filled here, outside the layer that travels, which is exactly
                // where the engine's `fluidOverscrollContent` says an opaque
                // background belongs. Zero-height at rest, so nothing is drawn
                // twice.
                val seat = headerSeat
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    val band = overscroll.offsetPx
                    if (band > 0f) {
                        drawRect(
                            color = seat,
                            size = androidx.compose.ui.geometry.Size(size.width, band),
                        )
                    }
                }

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
                            onLockupPlaced = { top, height ->
                                // Believed only at the top: everywhere else this
                                // is the scroll's answer, not the layout's.
                                // Al netto dell'elastico, sempre.
                                //
                                // The measurement arrives through the layer
                                // `fluidOverscrollContent` translates, so it
                                // carries the bounce inside it. During a pull
                                // the list really is at offset zero, so the
                                // guard below lets it through — and the resting
                                // place was being rewritten with a position
                                // that only existed while the page was stretched.
                                // It stayed there, too: nothing re-positions the
                                // header when the edge springs back, so the mark
                                // sat among the chips until something else moved
                                // it. The resting place is where the mark would
                                // be with the page still.
                                if (listState.firstVisibleItemIndex == 0 &&
                                    listState.firstVisibleItemScrollOffset == 0
                                ) {
                                    restingTopPx = top - overscroll.offsetPx
                                    lockupHeightPx = height
                                }
                            },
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

                // The bar the mark docks into: clear at the top of the page,
                // glass once the page has moved under the status bar.
                val stripGlass = dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop()
                HomeTopBar(
                    backdrop = barBackdrop,
                    strip = stripGlass,
                    height = barHeight,
                    statusBar = statusBar,
                    collapse = { collapse },
                    airPods = airPods,
                    airPodsRightPx = { airPodsRightPx },
                    restingTopPx = { restingTopPx },
                    contentTranslation = { overscroll.offsetPx },
                )

                // The account's picture and the friends, in the bar every page shares: going to
                // the library, that page's own buttons come out of the picture, and coming back
                // they are taken in again (docs/piano-4.0/MORPH-TASTI.md). They used to sit in
                // the header and scroll away with it.
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                val settingsLabel = stringResource(R.string.settings)
                val friendsLabel = stringResource(R.string.friends_listening)
                dev.lelonio.square.ui.components.PageBarButtons(
                    // The page as it looks under the bar, its band of glass included.
                    backdrop = dev.antigravity.fluidengine.ui.fluid
                        .rememberCombinedGlassBackdrop(barBackdrop, stripGlass),
                    onTapTop = { scope.launch { listState.animateScrollToItem(0) } },
                    modifier = Modifier.align(Alignment.TopCenter),
                ) {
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
                }
            }
        }
    }
}

/**
 * The mark, drawn once, on its way between its two homes.
 *
 * The copy in the header only reserves the room; this is the one that is seen,
 * transformed onto the resting place while the page is at its top and onto the
 * middle of the bar once it has scrolled away. One piece travelling, never two
 * taking turns — the same handover the engine gives a title, for a mark that is
 * drawn rather than typed and therefore has no baseline to hang it on.
 */
@Composable
private fun HomeTopBar(
    backdrop: dev.antigravity.fluidengine.ui.fluid.GlassBackdropState,
    /** Where the band is recorded, for the buttons that stand on it. */
    strip: dev.antigravity.fluidengine.ui.fluid.GlassBackdropState,
    height: Dp,
    statusBar: Dp,
    collapse: () -> Float,
    restingTopPx: () -> Float,
    contentTranslation: () -> Float,
    airPods: dev.lelonio.square.ui.airpods.AirPodsUiBinding? = null,
    airPodsRightPx: () -> Float = { 0f },
) {
    val density = LocalDensity.current
    var barLeftPx by remember { mutableFloatStateOf(0f) }
    val restingLeftPx = with(density) { HeaderSidePadding.toPx() }
    val dockedTopPx = with(density) {
        (statusBar + (dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults.ControlRowHeight -
            LockupHeight * DockedLockupScale) / 2).toPx()
    }

    Box(
        Modifier
            .fillMaxWidth()
            .height(height + dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults.GlassFadeTail)
            .onGloballyPositioned { barLeftPx = it.positionInWindow().x },
    ) {
        Box(Modifier.fillMaxSize().glassBackdropSource(strip)) {
        Box(
            Modifier
                .fillMaxSize()
                .glassSurface(
                    state = backdrop,
                    // The page tint and not the family's, like the other two collapsing
                    // bars. This was the one that still named `barTint()` by hand, and it is
                    // the bar with the strongest case for not doing that: it sits at the top
                    // of the home page, which is where the backdrop's veil is thinnest and the
                    // cover behind it brightest.
                    tint = dev.lelonio.square.ui.theme.pageBarTint(),
                    edge = dev.antigravity.fluidengine.ui.fluid.GlassEdge.None,
                    falloff = dev.antigravity.fluidengine.ui.fluid.GlassFalloff.FadeDown,
                    // A dead zone first: a bar that frosts on the first pixel of
                    // a scroll frosts on a touch that was going nowhere.
                    intensity = {
                        val p = ((collapse() - 0.16f) / 0.84f).coerceIn(0f, 1f)
                        p * p * (3f - 2f * p)
                    },
                ),
        )
        // A collapsed title needs a clear strip even on the most transparent
        // glass setting. Keep the page colours and fade out below the title.
        val floor = dev.lelonio.square.ui.theme.pageFloor
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val strength = ((collapse() - 0.45f) / 0.55f).coerceIn(0f, 1f)
            if (strength > 0f) drawRect(
                brush = Brush.verticalGradient(
                    0f to floor, 0.76f to floor.copy(alpha = 0.94f), 1f to Color.Transparent,
                ),
                alpha = strength,
            )
        }
        }
        // Measured so the docked pose can be centred on the page rather than on
        // a guess at how wide the mark is.
        var lockupWidthPx by remember { mutableFloatStateOf(0f) }
        // The page's width and not the window's: the mark docks in the middle
        // of what it is the heading of, and on a window carrying the now-playing
        // panel those are two different middles. Centred on the window it sat
        // visibly to the left of the page it belongs to.
        val fullWidthPx = with(density) {
            (
                LocalConfiguration.current.screenWidthDp.dp -
                    dev.lelonio.square.ui.theme.LocalPageEndInset.current
                ).toPx()
        }
        // The trailing measurement is the end of the header's row, including page inset.
        // Centre in the remaining interval rather than attaching to the brand.
        val preferredGapPx = with(density) { 8.dp.toPx() }
        val markRightPx = restingLeftPx + lockupWidthPx
        // A tab transition moves both window coordinates together. Only the
        // gap matters here, and Home itself need not observe either coordinate.
        val trailingLeftPx by remember(airPodsRightPx) {
            derivedStateOf { airPodsRightPx() - barLeftPx }
        }
        val rawRoomPx = trailingLeftPx - markRightPx
        val gapPx = ((rawRoomPx - with(density) { 96.dp.toPx() }) / 2f).coerceIn(0f, preferredGapPx)
        val roomPx = rawRoomPx - 2 * gapPx
        val capsuleWidthPx = minOf(with(density) { 120.dp.toPx() }, roomPx)
        val capsuleStartPx = (markRightPx + trailingLeftPx - capsuleWidthPx) / 2f
        if (lockupWidthPx > 0f && airPods?.homeVisible == true &&
            capsuleWidthPx >= with(density) { 96.dp.toPx() } &&
            remember(trailingLeftPx, markRightPx, capsuleWidthPx, collapse, gapPx) {
                derivedStateOf {
                    dev.lelonio.square.ui.airpods.airPodsHeaderFits(
                        trailingLeftPx, markRightPx, 0f, capsuleWidthPx, collapse(), 2 * gapPx)
                }
            }.value) {
            dev.lelonio.square.ui.airpods.AirPodsCapsule(airPods,
                Modifier.width(with(density) { capsuleWidthPx.toDp() })
                    .then(Modifier.offset {
                        androidx.compose.ui.unit.IntOffset(capsuleStartPx.toInt(),
                            ((restingTopPx().takeIf { it.isFinite() } ?: dockedTopPx) + contentTranslation()).toInt())
                    }), backdrop = backdrop)
        }
        AppLockup(
            iconSize = 44.dp,
            nameHeight = 22.dp,
            onPlate = true,
            modifier = Modifier
                .onSizeChanged { lockupWidthPx = it.width.toFloat() }
                .graphicsLayer {
                    val p = collapse().coerceIn(0f, 1f)
                    val eased = p * p * (3f - 2f * p)
                    val scale = 1f - (1f - DockedLockupScale) * eased
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                    val centred = (fullWidthPx - lockupWidthPx * scale) / 2f
                    translationX = restingLeftPx + (centred - restingLeftPx) * eased
                    val resting = restingTopPx()
                    val from = if (resting.isFinite()) resting else dockedTopPx
                    // Never above the docked place: the mark is content while it
                    // is in the page, and content may ride the elastic edge, but
                    // nothing rides it into the status bar.
                    translationY = (
                        dockedTopPx + (from - dockedTopPx) * (1f - p) +
                            contentTranslation() * (1f - eased)
                        ).coerceAtLeast(dockedTopPx)
                }.testTag("home-brand"),
        )
    }
}

/** How much smaller the mark is once it has docked in the bar. */
private const val DockedLockupScale = 0.62f

/** The mark's own height in the header, icon included. */
private val LockupHeight = 44.dp

/** Where the header's row starts, which is where the mark rests: at the margin of the tiles under it. */
private val HeaderSidePadding = PageMargin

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
 * What it keeps is the mark's resting place, reported through [onLockupPlaced]:
 * the copy here only holds the room, and the one that is seen is drawn by the
 * bar. See [HomeTopBar].
 */
@Composable
private fun Header(
    modifier: Modifier = Modifier,
    name: String,
    /** Which service the page is showing: see the note on the line it draws. */
    @StringRes service: Int,
    /** Its mark, so the source is recognisable before the line is read. */
    serviceIcon: androidx.compose.ui.graphics.vector.ImageVector,
    /**
     * Where the mark ended up, in the window's own pixels, and how tall it is.
     *
     * Reported rather than computed: the row above it is a line of type whose
     * height is the font's business, not this file's, and a resting place
     * guessed from paddings is a resting place that drifts with the text size.
     */
    onLockupPlaced: (top: Float, height: Float) -> Unit,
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
            // Seats the header on the page instead of leaving it floating over
            // whatever the list has scrolled underneath it.
            .background(
                Brush.verticalGradient(
                    0f to headerSeat,
                    1f to Color.Transparent,
                ),
            )
            .padding(top = topPadding),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                // The panel's room: without it the end of this row sat underneath
                // the now-playing panel on every tablet where something was playing.
                .padding(
                    start = HeaderSidePadding,
                    end = HeaderSidePadding + dev.lelonio.square.ui.theme.LocalPageEndInset.current,
                )
                // Little, because the bar's own row is right above, with the account's picture in it.
                .padding(top = 4.dp),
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
                //
                // Height goes with the alpha, so the collapsed header is a bar
                // rather than a bar with a blank line in it.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        serviceIcon,
                        contentDescription = stringResource(service),
                        tint = InkDim,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(15.dp),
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
                // The app's own name, at the size the account name used to be.
                // It is what the page is, and unlike the account it is worth
                // reading at a glance; it shrinks a little as the header
                // collapses rather than leaving, because a bar with nothing in
                // it says nothing about where you are.
                // The room the mark needs, and nothing else: the visible copy
                // is the bar's, transformed onto exactly this place while the
                // page is at its top. Two copies drawn at once is the flicker
                // this arrangement exists to avoid.
                AppLockup(
                    // Larger than the bare mark was: the glass around it is
                    // part of the shape now, and the drawing inside has to stay
                    // the size it was to read at a glance.
                    iconSize = 44.dp,
                    nameHeight = 22.dp,
                    onPlate = true,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .onGloballyPositioned {
                            onLockupPlaced(
                                it.positionInWindow().y,
                                it.size.height.toFloat(),
                            )
                        }
                        .graphicsLayer { alpha = 0f },
                )
            }

            // Where this row ends, for the AirPods' capsule that centres itself between here and the
            // mark. The account's picture and the friends used to close the row; they stand in the
            // bar above it now (see PageBarButtons in the page).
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
    // none of it is composed again for that.
    val words = remember(cover) {
        derivedStateOf { cover?.wordsAt(place.card, place.top, place.bottom) ?: CoverWords.Waiting }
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
        when (val behind = cover) {
            null -> Artwork(url = null, title = item.title, modifier = Modifier.matchParentSize(), corner = 0.dp)
            else -> Image(
                bitmap = behind.image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().drawWithContent {
                    drawContent()
                    drawRect(words.value.film)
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
            corner = 200.dp,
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

/**
 * A tile of a shelf: a cover, a name and who it is by. One size for all of them (S5, Alessio's choice): a song was
 * 128 and a playlist 152, a shelf apart on the same page, with another corner and another shadow.
 */
@Composable
private fun ShelfTile(
    title: String,
    /** Who it is by; null for a name that has the two lines to itself. */
    line: String?,
    onClick: () -> Unit,
    actions: () -> List<FluidContextAction>,
    cover: @Composable (Modifier) -> Unit,
) {
    val large = LocalDensity.current.fontScale >= 1.5f
    Column(
        // No clip on the column: it would cut off the artwork's drop shadow,
        // which spreads wider than the tile itself.
        Modifier
            .width(TileSize)
            .menuTile(onClick, actions = actions),
    ) {
        cover(Modifier.size(TileSize).softShadow(TileShape, elevation = 18.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = if (line == null || large) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = TileGap, start = 2.dp, end = 2.dp),
        )
        if (line != null) Text(
            line,
            style = MaterialTheme.typography.bodySmall,
            color = InkDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp),
        )
    }
}

private val TileSize = 152.dp
private val TileCorner = 20.dp
private val TileShape = ContinuousCornerShape(TileCorner)
private val TileGap = 10.dp

@Composable
private fun PlaylistTile(playlist: CatalogPlaylist, actions: (CatalogPlaylist) -> List<FluidContextAction>, onClick: () -> Unit) =
    ShelfTile(playlist.name, line = null, onClick, { actions(playlist) }) { size ->
        PlaylistCover(playlist = playlist, modifier = size, corner = TileCorner, decodeSize = TileSize)
    }

@Composable
private fun TrackTile(track: CatalogTrack, actions: (CatalogTrack) -> List<FluidContextAction>, onClick: () -> Unit) =
    ShelfTile(track.name, line = track.artist, onClick, { actions(track) }) { size ->
        Artwork(url = track.artworkUrl, title = track.name, modifier = size, corner = TileCorner, decodeSize = TileSize)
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
        Words(type.headlineLarge, Modifier.padding(start = PageMargin, top = HeadingTop).width(170.dp))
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
                    .padding(start = PageMargin, top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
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
    LazyRow(
        // The panel's room to the contents, not to the row; see Carousel.
        contentPadding = PaddingValues(
            start = PageMargin,
            end = PageMargin + dev.lelonio.square.ui.theme.LocalPageEndInset.current,
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(top = 14.dp),
    ) {
        itemsIndexed(tracks, key = { _, track -> track.uri }) { index, track ->
            TrackTile(track, actions) { onPlay(index) }
        }
    }
}

/** An album or a playlist in a carousel: square art, name, who it is by. */
@Composable
private fun FeedTile(item: SearchItem, actions: (SearchItem) -> List<FluidContextAction>, onClick: () -> Unit) =
    ShelfTile(item.title, line = item.subtitle, onClick, { actions(item) }) { size ->
        Artwork(url = item.artworkUrl, title = item.title, modifier = size, corner = TileCorner, decodeSize = TileSize)
    }

@Composable
private fun <T> Carousel(
    items: List<T>,
    key: (T) -> Any,
    item: @Composable (T) -> Unit,
) {
    LazyRow(
        // Full-bleed, and the panel's room handed to the contents instead.
        // A margin on the row stopped it short of the panel, which left the
        // glass at the side with the page colour to bend and the last tile of
        // every shelf parked under it. As content padding the row runs to the
        // edge of the window, so the panel has a carousel to refract, and the
        // end of it can still be scrolled out from under the panel.
        contentPadding = PaddingValues(
            start = PageMargin,
            end = PageMargin + dev.lelonio.square.ui.theme.LocalPageEndInset.current,
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(top = 14.dp),
    ) {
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
            .padding(start = PageMargin, end = PageMargin + dev.lelonio.square.ui.theme.LocalPageEndInset.current, top = HeadingTop)
            .semantics { heading() },
    )
}

/** The air over a section of this page. */
private val HeadingTop = 30.dp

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
