package dev.pampa.fluidify.wear.ui

import android.net.Uri
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.input.nestedscroll.nestedScroll
import kotlin.math.abs
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.PagerState
import androidx.wear.compose.foundation.pager.VerticalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.AnimatedPage
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.VerticalPagerScaffold
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.currentBackStackEntryAsState
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.playback.PlaybackMode
import dev.pampa.fluidify.wear.protocol.LibrarySection
import dev.pampa.fluidify.wear.standalone.EngineStatus
import dev.pampa.fluidify.wear.standalone.LocalOutput
import dev.pampa.fluidify.wear.system.PlayerIntents
import dev.pampa.fluidify.wear.ui.browse.AddToPlaylistScreen
import dev.pampa.fluidify.wear.ui.browse.ContextScreen
import dev.pampa.fluidify.wear.ui.browse.HomeScreen
import dev.pampa.fluidify.wear.ui.browse.LibraryScreen
import dev.pampa.fluidify.wear.ui.browse.SearchScreen
import dev.pampa.fluidify.wear.ui.browse.SectionScreen
import dev.pampa.fluidify.wear.ui.browse.WatchDownloadsScreen
import dev.pampa.fluidify.wear.ui.common.ErrorMessages
import dev.pampa.fluidify.wear.ui.common.LocalAddToQueue
import dev.pampa.fluidify.wear.ui.common.LocalNotice
import dev.pampa.fluidify.wear.ui.common.rememberAddToQueue
import dev.pampa.fluidify.wear.ui.common.screenStarted
import dev.pampa.fluidify.wear.ui.common.NoticeSink
import dev.pampa.fluidify.wear.ui.common.NoticeWindow
import dev.pampa.fluidify.wear.ui.common.WatchNotice
import dev.pampa.fluidify.wear.ui.debug.FrameLog
import dev.pampa.fluidify.wear.ui.debug.GlassMeter
import dev.pampa.fluidify.wear.ui.more.CellularScreen
import dev.pampa.fluidify.wear.ui.more.MoreScreen
import dev.pampa.fluidify.wear.ui.player.PlayerChrome
import dev.pampa.fluidify.wear.ui.player.rememberPlayerChrome
import dev.pampa.fluidify.wear.ui.player.rememberPlayerChromeDrag
import dev.pampa.fluidify.wear.ui.player.PlayerScreen
import dev.pampa.fluidify.wear.ui.player.AirPodsBatteryScreen
import dev.pampa.fluidify.wear.ui.player.UnlikeDialog
import dev.pampa.fluidify.wear.ui.player.WatchAmbientSurface
import dev.pampa.fluidify.wear.ui.player.WatchLightActivity
import dev.pampa.fluidify.wear.ui.sheets.EssentialsScreen
import dev.pampa.fluidify.wear.ui.sheets.OutputScreen
import dev.pampa.fluidify.wear.ui.sheets.QueueScreen
import dev.pampa.fluidify.wear.ui.sheets.SleepScreen
import dev.pampa.fluidify.wear.ui.sheets.VolumeScreen
import dev.pampa.fluidify.wear.update.shownVersion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * How the watch app is put together, the way Spotify's is:
 *
 * ```
 *              [ cover only ]         swipe down from the player
 *   [ player ] [ more ]               swipe right-to-left for "more"
 *              [ home ]               swipe up from the player
 * ```
 *
 * Everything else (queue, output, timer, volume, library, a playlist, search)
 * opens on top and is swiped away to the right, Wear's back. Pages slide with
 * Wear's own page transition ([AnimatedPage]: the page leaving shrinks a little
 * under a scrim while the next one slides over it), so a swipe reads as moving
 * between layers rather than as a strip of screens being dragged.
 */
@Composable
fun WatchRoot(
    app: WearApp,
    modifier: Modifier = Modifier,
    requests: StateFlow<PlayerIntents.Request?> = MutableStateFlow(null),
    onRequestHandled: () -> Unit = {},
) {
    val nav = rememberSwipeDismissableNavController()
    val scope = rememberCoroutineScope()
    val vertical = rememberPagerState(initialPage = PAGE_MAIN) { 2 }
    val horizontal = rememberPagerState(initialPage = 0) { 2 }
    val phoneVersion = remember {
        app.link.phone.map { it?.shownVersion }.stateIn(scope, SharingStarted.Eagerly, app.link.phone.value?.shownVersion)
    }
    // Whether the player's controls are on screen: hidden by pulling down on it, not by a page.
    val chrome = rememberPlayerChrome()
    val toPlayer: () -> Unit = { backToPlayer(nav, scope, vertical, horizontal, chrome) }
    val navigator = remember(nav) { Navigator(nav) }
    val go: (String) -> Unit = navigator::go
    val open: (String, String) -> Unit = { uri, title -> go(contextRoute(uri, title)) }
    val context = LocalContext.current
    val haptics = LocalFluidHaptics.current

    // What is playing is read here only as far as the root itself needs it: whether music is
    // moving, and which song. Every screen below reads the rest for itself; a snapshot a second
    // used to recompose this whole function, the pager and the navigation host with it.
    val nowState = app.controls.nowPlaying.collectAsStateWithLifecycle()
    val playing by remember { derivedStateOf { nowState.value.snapshot?.let { it.isPlaying && !it.buffering } == true } }
    val trackUri by remember { derivedStateOf { nowState.value.snapshot?.track?.uri.orEmpty() } }

    // The one toast of the app: the failures of commands say themselves here, and so does any
    // screen that has something short to tell (see LocalNotice).
    var notice by remember { mutableStateOf<String?>(null) }
    val noticeWindow = remember { NoticeWindow(NOTICE_MS) }
    var hideNotice by remember { mutableStateOf<Job?>(null) }
    val showNotice = remember(haptics) {
        NoticeSink { message, failure ->
            if (noticeWindow.accept(message, SystemClock.uptimeMillis())) {
                hideNotice?.cancel()
                notice = message
                if (failure) haptics.play(FluidHapticEvent.Reject)
                hideNotice = scope.launch {
                    delay(NOTICE_MS)
                    notice = null
                }
            }
        }
    }
    // The resources the composition answers to, so a language change is followed.
    val resources = androidx.compose.ui.platform.LocalResources.current
    LaunchedEffect(app) {
        app.controls.errors.collect { code -> showNotice.show(resources.getString(ErrorMessages.textFor(code)), failure = true) }
    }
    val volumeFixed = stringResource(R.string.orologio_no_volume)
    LaunchedEffect(app, volumeFixed) { app.volume.refused.collect { showNotice.show(volumeFixed, failure = false) } }
    val addToQueue = rememberAddToQueue(app.controls, showNotice)
    val noHeadphonePicker = stringResource(R.string.headphone_picker_unavailable)

    // Taking a like back asks first, from the player, the cover page and the tile alike.
    var confirmUnlike by remember { mutableStateOf(false) }
    var unlikeUri by remember { mutableStateOf<String?>(null) }
    var unlikeTitle by remember { mutableStateOf<String?>(null) }
    val askUnlike: () -> Unit = {
        val track = app.controls.nowPlaying.value.snapshot?.track
        unlikeUri = track?.uri
        unlikeTitle = track?.title
        confirmUnlike = unlikeUri != null
    }
    val addToPlaylist: () -> Unit = {
        app.controls.nowPlaying.value.snapshot?.track?.let { track -> go(addToPlaylistRoute(track.uri, track.title)) }
    }
    // The watch face icon, the tile and the complication all land on the player; the tile's
    // filled heart lands on it with the question.
    val request by requests.collectAsStateWithLifecycle()
    LaunchedEffect(request) {
        val asked = request ?: return@LaunchedEffect
        // The updates live on the "more" page: the reset names its page, rather than a second
        // scroll started after it, which the reset (running on its own) could overtake.
        backToPlayer(nav, scope, vertical, horizontal, chrome, horizontalPage = if (asked == PlayerIntents.Request.UPDATES) 1 else 0)
        if (asked == PlayerIntents.Request.CONFIRM_UNLIKE && app.controls.nowPlaying.value.snapshot?.liked == true) askUnlike()
        onRequestHandled()
    }
    val playerActive by remember {
        derivedStateOf {
            (vertical.currentPage == PAGE_MAIN || vertical.isScrollInProgress) &&
                (horizontal.currentPage == 0 || horizontal.isScrollInProgress)
        }
    }
    // The pull that hides and shows the player's controls: only on the player, and only while it
    // is the page at rest. Anywhere else every scroll is the pagers' or a list's.
    val chromeDrag = rememberPlayerChromeDrag(chrome) {
        vertical.currentPage == PAGE_MAIN &&
            abs(vertical.currentPageOffsetFraction) < AT_REST &&
            horizontal.currentPage == 0 &&
            abs(horizontal.currentPageOffsetFraction) < AT_REST
    }
    // The Home is composed at launch (the pager keeps its neighbours ready) but asks the phone for
    // nothing until the first time it is swiped towards, and keeps what it has after that.
    // Each return to it, from the player or from the watch face, asks again: at once with what it
    // has, and of the phone only when that is more than a couple of minutes old (PhoneLibrary.home).
    var homeVisits by remember { mutableIntStateOf(0) }
    val inFront by rememberUpdatedState(screenStarted())
    LaunchedEffect(vertical) {
        snapshotFlow { vertical.currentPage == PAGE_HOME && inFront }.collect { if (it) homeVisits++ }
    }
    // What the frame log (dev builds) says was on screen when a frame ran late.
    val backStack by nav.currentBackStackEntryAsState()
    val scene by remember {
        derivedStateOf {
            val page = when (vertical.targetPage) {
                PAGE_MAIN -> if (horizontal.targetPage == 0) "player" else "more"
                else -> "home"
            }
            val moving = if (vertical.isScrollInProgress || horizontal.isScrollInProgress) "swipe " else ""
            moving + page
        }
    }
    LaunchedEffect(scene, backStack) {
        val route = backStack?.destination?.route?.substringBefore('?')
        FrameLog.scene = if (route == null || route == HOME) scene else route
    }

    val onHome = backStack?.destination?.route.let { it == null || it == HOME }
    WatchLightActivity(
        app,
        visible = playerActive && onHome,
        playing = playing,
        track = trackUri,
    )
    // On the player, always-on is the player dimming in place; anywhere else, the dimmed player
    // fades in over the screen.
    val onPlayer by remember {
        derivedStateOf { vertical.currentPage == PAGE_MAIN && horizontal.currentPage == 0 }
    }
    WatchAmbientSurface(
        selfDrawn = onHome && onPlayer,
        modifier = modifier,
        ambientPlayer = {
            PlayerScreen(
                controls = app.controls,
                art = app.art,
                status = standaloneStatus(app),
                active = false,
                onQueue = {},
                onOutput = {},
                onEssentials = {},
            )
        },
    ) {
        AppScaffold {
            Box(Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalNotice provides showNotice, LocalAddToQueue provides addToQueue) {
                    SwipeDismissableNavHost(navController = nav, startDestination = HOME) {
                        composable(HOME) {
                            // No page dots: the player is a full-bleed cover with things on every edge, and
                            // Spotify's watch app (whose shape this is) goes without them too. The pages are
                            // told whether they are on screen, because the pager keeps the neighbours composed
                            // so the Home is ready before the swipe reaches it — and a ring ticking on a page
                            // nobody can see is battery spent on nothing.
                            Box(Modifier.fillMaxSize().nestedScroll(chromeDrag)) {
                            VerticalPagerScaffold(pagerState = vertical, pageIndicator = null) {
                                VerticalPager(
                                    state = vertical,
                                    beyondViewportPageCount = 1,
                                    // The bezel belongs to the volume on the player, not to paging.
                                    rotaryScrollableBehavior = null,
                                ) { page ->
                                    AnimatedPage(pageIndex = page, pagerState = vertical) {
                                        when (page) {
                                            PAGE_MAIN -> HorizontalPagerScaffold(pagerState = horizontal, pageIndicator = null) {
                                                HorizontalPager(
                                                    state = horizontal,
                                                    // The same bezel, on the same page: the player's volume. "More" scrolls
                                                    // its own list with it, which that list asks for itself.
                                                    rotaryScrollableBehavior = null,
                                                ) { inner ->
                                                    AnimatedPage(pageIndex = inner, pagerState = horizontal) {
                                                        when (inner) {
                                                            0 -> ScreenScaffold(timeText = {}) { _ ->
                                                                PlayerScreen(
                                                                    controls = app.controls,
                                                                    art = app.art,
                                                                    volume = app.volume,
                                                                    status = standaloneStatus(app),
                                                                    active = playerActive,
                                                                    onQueue = { go(QUEUE) },
                                                                    onOutput = { go(OUTPUT) },
                                                                    onEssentials = { go(ESSENTIALS) },
                                                                    onUnlike = askUnlike,
                                                                    onAddToPlaylist = addToPlaylist,
                                                                    chrome = chrome,
                                                                    onAirPodsBattery = { go(AIRPODS_BATTERY) },
                                                                )
                                                            }
                                                            else -> MoreScreen(
                                                                controls = app.controls,
                                                                onOutput = { go(OUTPUT) },
                                                                onVolume = { go(VOLUME) },
                                                                onSleep = { go(SLEEP) },
                                                                updater = if (dev.pampa.fluidify.wear.BuildConfig.SELF_DELIVERY) app.updater else null,
                                                                phoneVersion = phoneVersion,
                                                                surfaces = app.surfacePrefs,
                                                                onSurfacesChanged = app.surfaces::onPrefsChanged,
                                                                onMirrorChanged = {
                                                                    app.surfaces.onPrefsChanged()
                                                                    app.scope.launch { app.surfaces.publishWatchSurfaces() }
                                                                },
                                                                glassMeter = app.glassMeter,
                                                                standalone = app.standalone,
                                                                onDownloads = { go(WATCH_DOWNLOADS) },
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            else -> HomeScreen(
                                                app = app,
                                                load = homeVisits > 0,
                                                visit = homeVisits,
                                                onSearch = { go(SEARCH) },
                                                onLibrary = { go(LIBRARY) },
                                                onOpen = open,
                                            )
                                        }
                                    }
                                }
                            }
                            }
                        }
                        composable(ESSENTIALS) {
                            EssentialsScreen(
                                controls = app.controls,
                                onQueue = { go(QUEUE) },
                                onSleep = { go(SLEEP) },
                                onOpenContext = open,
                                onRadio = toPlayer,
                                onAddToPlaylist = addToPlaylist,
                                onAirPodsBattery = { go(AIRPODS_BATTERY) },
                                status = standaloneStatus(app),
                            )
                        }
                        composable(AIRPODS_BATTERY) { AirPodsBatteryScreen(app.controls) }
                        composable("$ADD_TO_PLAYLIST?track={track}&title={title}") { entry ->
                            AddToPlaylistScreen(
                                app = app,
                                trackUri = entry.arguments?.getString("track").orEmpty(),
                                trackTitle = entry.arguments?.getString("title").orEmpty(),
                                onDone = toPlayer,
                            )
                        }
                        composable(QUEUE) { QueueScreen(app.controls, app.art, load = app::queue, onPlayed = toPlayer) }
                        composable(OUTPUT) {
                            // The router listens for headphones only while this list is on screen (and
                            // while the watch plays, which the service takes care of).
                            DisposableEffect(Unit) {
                                app.standalone.router.acquire()
                                onDispose { app.standalone.router.release() }
                            }
                            val outputs by app.standalone.router.outputs.collectAsStateWithLifecycle()
                            // Collected so the mark moves when the pick does; the router says which one sounds.
                            val chosen by app.standalone.router.chosen.collectAsStateWithLifecycle()
                            val inUse = remember(outputs, chosen) { app.standalone.router.best }
                            val mode by app.playback.mode.collectAsStateWithLifecycle()
                            // Read once for the screen's stay, not on every pass of its composition: it is a
                            // preference on the disk, and nothing changes it while this screen is open.
                            val speakerAllowed = remember { app.standalone.prefs.speakerAllowed }
                            val watchConnectId = remember { app.standalone.prefs.deviceId }
                            // Headphones first, then the speaker if the listener allows it.
                            val watchOutputs = remember(outputs, speakerAllowed) {
                                outputs
                                    .filter { it.kind == LocalOutput.Kind.HEADPHONES || speakerAllowed }
                                    .sortedBy { it.kind != LocalOutput.Kind.HEADPHONES }
                            }
                            OutputScreen(
                                app.controls,
                                load = app.library::devices,
                                onChosen = { nav.popBackStack() },
                                watchOutputs = watchOutputs,
                                watchActive = mode == PlaybackMode.WATCH,
                                activeOutput = inUse,
                                watchConnectId = watchConnectId,
                                onWatchOutput = { output ->
                                    app.playback.moveToWatch(output)
                                    // Asked once, on a watch that has a radio at all; see CellularScreen.
                                    val prefs = app.standalone.prefs
                                    if (app.standalone.network.hasCellular && !prefs.cellularOffered) go(CELLULAR)
                                },
                                onConnectHeadphones = {
                                    if (!app.standalone.router.openHeadphonePicker()) showNotice.show(noHeadphonePicker, failure = true)
                                },
                            )
                        }
                        composable(SLEEP) { SleepScreen(app.controls, onSet = { nav.popBackStack() }) }
                        composable(VOLUME) { VolumeScreen(app.controls, app.volume) }
                        composable(LIBRARY) {
                            LibraryScreen(
                                onSection = { section, title -> go(sectionRoute(section, title)) },
                                onWatchDownloads = { go(WATCH_DOWNLOADS) },
                            )
                        }
                        composable("$SECTION/{section}?title={title}") { entry ->
                            val section = entry.arguments?.getString("section")?.let { runCatching { LibrarySection.valueOf(it) }.getOrNull() }
                                ?: LibrarySection.PLAYLISTS
                            SectionScreen(
                                app = app,
                                section = section,
                                title = entry.arguments?.getString("title").orEmpty(),
                                onOpen = open,
                                onPlayTrack = { uri ->
                                    app.controls.playContext(uri)
                                    toPlayer()
                                },
                            )
                        }
                        composable("$CONTEXT?uri={uri}&title={title}") { entry ->
                            ContextScreen(
                                app = app,
                                uri = entry.arguments?.getString("uri").orEmpty(),
                                title = entry.arguments?.getString("title").orEmpty(),
                                onPlaying = toPlayer,
                            )
                        }
                        composable(SEARCH) { SearchScreen(app, onOpen = open, onPlaying = toPlayer, onNothingAsked = { nav.popBackStack() }) }
                        composable(WATCH_DOWNLOADS) {
                            WatchDownloadsScreen(app.downloads, app.art, onOpen = open)
                        }
                        composable(CELLULAR) {
                            CellularScreen { yes ->
                                app.standalone.prefs.allowCellular = yes
                                app.standalone.prefs.cellularOffered = true
                                nav.popBackStack()
                            }
                        }
                    }
                }
                WatchNotice(message = notice)
                LaunchedEffect(trackUri) {
                    if (trackUri != unlikeUri) confirmUnlike = false
                }
                UnlikeDialog(
                    visible = confirmUnlike,
                    title = unlikeTitle,
                    onConfirm = {
                        confirmUnlike = false
                        haptics.play(FluidHapticEvent.ToggleOff)
                        if (app.controls.nowPlaying.value.snapshot?.track?.uri == unlikeUri) app.controls.setLiked(false)
                    },
                    onDismiss = { confirmUnlike = false },
                )
                val meter by app.glassMeter.visible.collectAsStateWithLifecycle()
                if (meter) GlassMeter()
            }
        }
    }
}

/** What the watch's own engine is doing, while the watch is the one playing and it is not simply playing. */
@Composable
private fun standaloneStatus(app: WearApp): String? {
    val mode by app.playback.mode.collectAsStateWithLifecycle()
    if (mode != PlaybackMode.WATCH) return null
    val moving by app.playback.moving.collectAsStateWithLifecycle()
    if (moving) return stringResource(R.string.moving_to_watch)
    val status by app.standalone.engine.status.collectAsStateWithLifecycle()
    val waiting by app.standalone.wait.words.collectAsStateWithLifecycle()
    val id = when (status) {
        EngineStatus.STARTING -> R.string.engine_starting
        EngineStatus.NEEDS_PHONE -> R.string.engine_needs_phone
        EngineStatus.SIGNED_OUT -> R.string.engine_signed_out
        EngineStatus.PREMIUM_REQUIRED -> R.string.engine_premium
        EngineStatus.FAILED -> R.string.engine_failed
        else -> waiting ?: return null
    }
    return stringResource(id)
}

/**
 * Opens screens, once per tap: a quick second tap on a row (the transition still running) opened
 * the same screen twice, and it then had to be swiped away twice, each fetching its data again.
 * The same route asked for again within [DOUBLE_TAP_MS] is the same tap. Screens without
 * arguments are also single-top; a playlist opened from a playlist is a new screen.
 */
private class Navigator(private val nav: NavHostController) {
    private var last: String? = null
    private var lastAt = 0L

    fun go(route: String) {
        val now = SystemClock.uptimeMillis()
        if (route == last && now - lastAt < DOUBLE_TAP_MS) return
        last = route
        lastAt = now
        nav.navigate(route) { launchSingleTop = true }
    }
}

/**
 * Back to the player, wherever the person was: the stack emptied and the pagers reset, the
 * horizontal one to [horizontalPage] (0 is the player, 1 is "more"). One sequence, in one
 * coroutine, so the last scroll is always the one asked for last.
 */
private fun backToPlayer(
    nav: NavHostController,
    scope: CoroutineScope,
    vertical: PagerState,
    horizontal: PagerState,
    chrome: PlayerChrome,
    horizontalPage: Int = 0,
) {
    nav.popBackStack(HOME, inclusive = false)
    // Sent back to the player by something just done (a playlist started, a song picked): it
    // comes back with its controls, whatever it was left as.
    chrome.show()
    scope.launch {
        vertical.scrollToPage(PAGE_MAIN)
        horizontal.scrollToPage(horizontalPage)
    }
}

private fun contextRoute(uri: String, title: String) = "$CONTEXT?uri=${Uri.encode(uri)}&title=${Uri.encode(title)}"
private fun sectionRoute(section: LibrarySection, title: String) = "$SECTION/${section.name}?title=${Uri.encode(title)}"
private fun addToPlaylistRoute(track: String, title: String) = "$ADD_TO_PLAYLIST?track=${Uri.encode(track)}&title=${Uri.encode(title)}"

private const val HOME = "home"
private const val ESSENTIALS = "essentials"
private const val AIRPODS_BATTERY = "airpods-battery"
private const val QUEUE = "queue"
private const val OUTPUT = "output"
private const val SLEEP = "sleep"
private const val VOLUME = "volume"
private const val LIBRARY = "library"
private const val SECTION = "section"
private const val CONTEXT = "context"
private const val SEARCH = "search"
private const val CELLULAR = "cellular"
private const val WATCH_DOWNLOADS = "watch-downloads"
private const val ADD_TO_PLAYLIST = "add-to-playlist"

/** Two taps on the same thing closer than this are one. */
private const val DOUBLE_TAP_MS = 700L

/** How long a notice stays up. */
private const val NOTICE_MS = 2_600L

private const val PAGE_MAIN = 0
private const val PAGE_HOME = 1

/** A pager within this fraction of a page of its page is at rest on it. */
private const val AT_REST = 0.01f
