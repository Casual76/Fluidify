package dev.lelonio.square.ui

import dev.lelonio.square.ui.library.CapsuleFace
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.luminance
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.foundation.interaction.MutableInteractionSource
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.glassSurface
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarGlass
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import dev.lelonio.square.ui.components.FriendsPanel
import dev.lelonio.square.ui.components.SharedTrackCard
import dev.lelonio.square.ui.search.rememberHistoryRemoval
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import com.adamglin.phosphoricons.fill.XCircle
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavBackStackEntry
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.lelonio.square.ui.navigation.PlaylistDestination
import dev.lelonio.square.ui.navigation.PlaylistNavigationBinding
import dev.lelonio.square.ui.navigation.pushPlaylist
import dev.lelonio.square.ui.navigation.retainPlaylistEntry
import dev.lelonio.square.ui.navigation.FluidifyAmbientSource
import dev.lelonio.square.ui.navigation.LocalFluidifyPageAmbient
import dev.lelonio.square.ui.navigation.fluidifyComposable
import dev.lelonio.square.ui.navigation.rememberFluidifyPageAmbient
import dev.antigravity.fluidengine.ui.navigation.navigateToPeer
import dev.antigravity.fluidengine.ui.page.FluidPageTransition
import dev.antigravity.fluidengine.ui.page.FluidPeerMove
import dev.antigravity.fluidengine.ui.page.rememberFluidPageHostState
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.lelonio.square.ui.components.BlurTransformation
import dev.lelonio.square.R
import dev.lelonio.square.data.CanvasClip
import dev.lelonio.square.data.Catalog
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.Lyrics
import dev.lelonio.square.playback.AudioEffects
import dev.lelonio.square.ui.home.HomeScreen
import dev.lelonio.square.ui.library.LibraryScreen
import dev.lelonio.square.ui.library.PlaylistScreen
import dev.lelonio.square.ui.player.AddToPlaylistSheet
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.IntOffset
import dev.lelonio.square.ui.components.TrackSheet
import dev.lelonio.square.ui.components.TrackSheetAction
import dev.lelonio.square.update.FluidifyUpdates
import dev.lelonio.square.update.LocalUpdateController
import dev.lelonio.square.update.UpdatePrompt
import dev.lelonio.square.ui.library.openLink
import com.adamglin.phosphoricons.fill.ArrowCircleDown
import com.adamglin.phosphoricons.regular.ArrowCircleDown
import com.adamglin.phosphoricons.regular.LinkSimple
import com.adamglin.phosphoricons.regular.PencilSimple
import com.adamglin.phosphoricons.regular.PushPin
import com.adamglin.phosphoricons.regular.DotsThree
import com.adamglin.phosphoricons.regular.Export
import com.adamglin.phosphoricons.regular.Plus
import com.adamglin.phosphoricons.regular.Queue
import com.adamglin.phosphoricons.regular.SpotifyLogo
import com.adamglin.phosphoricons.regular.YoutubeLogo
import com.adamglin.phosphoricons.regular.Trash
import com.adamglin.phosphoricons.regular.User
import com.adamglin.phosphoricons.regular.VinylRecord
import dev.lelonio.square.data.RemoteConnect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import dev.lelonio.square.ui.player.MorphEpsilon
import dev.lelonio.square.ui.player.PlayerMorphSpec
import dev.lelonio.square.ui.player.dragPlayerMorph
import dev.lelonio.square.ui.player.dragPanelBy
import dev.lelonio.square.ui.player.settlePlayerMorph
import dev.lelonio.square.ui.player.settlePanel
import dev.lelonio.square.ui.player.rememberPillMorphTint
import androidx.compose.runtime.State
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import dev.lelonio.square.ui.player.asPlaybackState
import dev.lelonio.square.ui.player.rememberRemotePositionMs
import kotlinx.coroutines.Dispatchers
import dev.lelonio.square.ui.player.FloatingMiniPlayer
import dev.lelonio.square.ui.player.PlaybackState
import dev.lelonio.square.ui.player.MiniPlayerHeight
import dev.lelonio.square.ui.player.NowPlayingSheet
import dev.lelonio.square.ui.player.PlayerScreen
import dev.lelonio.square.ui.player.progressOf
import dev.lelonio.square.ui.player.rememberPlaybackState
import dev.lelonio.square.ui.player.rememberPositionMs
import dev.lelonio.square.ui.player.seekToPreviousOrRestart
import dev.lelonio.square.playback.rememberDisplayedPlaybackQueue
import dev.lelonio.square.ui.library.PlaylistPlaybackActions
import dev.lelonio.square.ui.search.SearchScreen
import dev.lelonio.square.ui.onboarding.OnboardingScreen
import dev.lelonio.square.ui.settings.SettingsScreen
import dev.lelonio.square.ui.theme.Ink
import dev.lelonio.square.ui.theme.SquareTheme
import dev.lelonio.square.ui.theme.rememberArtworkColor
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.fill.Play
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.House
import com.adamglin.phosphoricons.fill.MagnifyingGlass
import com.adamglin.phosphoricons.fill.MusicNotes
import com.adamglin.phosphoricons.regular.House
import com.adamglin.phosphoricons.regular.MagnifyingGlass
import com.adamglin.phosphoricons.regular.MusicNotes

/** A name being asked for: null playlist means one that does not exist yet. */
private data class NamingRequest(val playlist: CatalogPlaylist?)

/** A track menu waiting to be drawn: what it is about, and where it points. */
private data class TrackMenuRequest(
    val track: dev.lelonio.square.data.CatalogTrack,
    val removable: Boolean,
    val removeOccurrence: (() -> Unit)? = null,
    /** A recent search: the menu can take it out of the list too (L10). */
    val removeFromHistory: (() -> Unit)? = null,
)

/**
 * The tabs, in the order the bar puts them.
 *
 * A step between two of these is sideways and the direction is which way along
 * this row it went. Anything involving a route that is not here is a page
 * opening on top of another, which moves differently.
 */
private val PeerRoutes = listOf(Routes.HOME, Routes.SEARCH, Routes.LIBRARY)

/**
 * Which way a step between two tabs goes: positive towards the end of the row,
 * negative towards its start, zero when the two are not both tabs.
 *
 * Zero is what makes everything else a page. The host asks this about every
 * change at the top of the stack; a playlist or the settings opening over a tab
 * is not a step along the row, and the answer zero hands it back to the page
 * rules -- opaque, from the side, the one underneath backing off a third.
 */
private val TabOrder = FluidPeerMove<NavBackStackEntry> { from, to ->
    tabStep(from.destination.route, to.destination.route)
}

/** [TabOrder] on the routes themselves, so it can be checked without a stack. */
internal fun tabStep(from: String?, to: String?): Int {
    val a = PeerRoutes.indexOf(from)
    val b = PeerRoutes.indexOf(to)
    return if (a < 0 || b < 0 || a == b) 0 else b - a
}

object Routes {
    const val HOME = "home"
    const val SEARCH = "search"
    const val LIBRARY = "library"
    const val LISTENING_STATS = "listening-stats"
    const val LISTENING_HISTORY = "listening-history"
    const val PLAYLIST = PlaylistDestination.route
    const val SETTINGS = "settings"
    const val DIAGNOSTICS = "diagnostics"
    const val AIRPODS = "airpods"
}

/**
 * What the lists leave free at the bottom until the bar has been measured.
 *
 * A first guess only — [SquareApp] replaces it with the real height on the first
 * layout — but it has to be a guess on the generous side: too small and the
 * first frame of a cold start puts the end of the list under the bar, which is
 * visible as a jump the moment the measurement lands.
 */
/**
 * Where the bar at the bottom becomes a rail at the side.
 *
 * Six hundred, which is the width at which a phone stops being the thing on the
 * other end and a tablet starts: below it the bar is under a thumb, above it the
 * thumb is nowhere near the bottom of the screen.
 */
private val TabletWidth = 600.dp

/** And where there is room for the page to be a page rather than a full-bleed list. */
private val WideTabletWidth = 900.dp

private val BottomBarHeight =
    FluidFloatingTabBarDefaults.contentInsetWithAccessory(MiniPlayerHeight)

/**
 * Decode size of the page backdrop, in pixels.
 *
 * Large enough that the blur has something to work with, small enough that
 * blurring it costs nothing and it never reads as a photograph.
 */
/**
 * The permission that lets the app see the phone's own music.
 *
 * Returns what to call to ask for it. Already-granted is answered without a
 * dialog: the system shows nothing for a permission it has, and the caller
 * still needs to hear that the answer is yes so the shelf can fill itself in.
 */
@Composable
private fun rememberLocalAudioPermission(onAnswered: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { onAnswered() }
    return {
        if (dev.lelonio.square.data.LocalLibrary.granted(context)) onAnswered()
        else launcher.launch(dev.lelonio.square.data.LocalLibrary.permission)
    }
}

private const val BACKDROP_DECODE_PX = 128

/** Radius in pixels of the decoded image; see [BlurTransformation]. */
private val BackdropBlur = BlurTransformation(radius = 14, passes = 2)

@UnstableApi
@Composable
fun SquareApp(
    player: Player?,
    openSpotifyLogin: dev.lelonio.square.auth.SpotifyLoginOpener,
    /**
     * Plays a queue.
     *
     * The third argument is the context it came from — a playlist or album URI
     * — which is what the account's listening history is filed under; null when
     * the tracks are a selection rather than a place. The fourth says whether
     * the queue *is* that context in its own order, in which case playback is
     * handed to Spotify as the context itself.
     */
    onPlay: (List<CatalogTrack>, Int, String?, Boolean, String, Long) -> Unit,
    /** Appends one track to the end of the queue; see the swipe gesture on rows. */
    onEnqueue: (CatalogTrack) -> Unit,
    /** Inserts a complete collection as one FIFO block ahead of the context continuation. */
    onEnqueueAll: (List<CatalogTrack>) -> Unit,
    onEnqueueWrapped: (CatalogTrack, (Boolean) -> Unit) -> Unit,
    /**
     * Incremented when something outside the app asks for the player — the
     * notification, for now. A counter, so a second request while the player is
     * already open is still a request.
     */
    openPlayer: Int = 0,
    /** A Spotify link the app was opened with; see [LinkRequest]. */
    link: LinkRequest? = null,
    /**
     * A tab a launcher shortcut asked for, and which request it is.
     *
     * The number is what makes a second identical request a request. See
     * `MainActivity.shortcut`.
     */
    shortcut: Pair<String, Int>? = null,
    viewModel: MainViewModel = viewModel(),
) {
    val logIn: () -> Unit = { viewModel.logIn(openSpotifyLogin) }
    val connectWebApi: () -> Unit = { viewModel.connectWebApi(openSpotifyLogin) }
    val saveWrappedFile = dev.lelonio.square.ui.wrapped.rememberWrappedFileSave()
    val radioRequest by viewModel.radioRequest.collectAsStateWithLifecycle()
    val playSelection: (List<CatalogTrack>, Int, String?, Boolean, String, Long) -> Unit =
        { tracks, index, uri, asContext, label, position ->
            viewModel.cancelRadio()
            onPlay(tracks, index, uri, asContext, label, position)
        }
    DisposableEffect(viewModel) { onDispose { viewModel.cancelRadio() } }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playlistEntryRevision by viewModel.playlistEntryRevision.collectAsStateWithLifecycle()
    val playlistEditFeedback by viewModel.playlistEditFeedback.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Read here, where every screen that needs them can be handed them. The two
    // maps are separate on purpose: a page's button follows [ownerStates],
    // which is a handful of entries, while the rows are answered one at a time
    // out of [files] and [progress] — see DownloadStore.ownerStates.
    val downloadOwners by viewModel.downloads.ownerStates.collectAsStateWithLifecycle()
    val incompleteDownloadOwners by viewModel.downloads.incompleteOwners.collectAsStateWithLifecycle()
    val watchDownloads by viewModel.watchDownloads.collectAsStateWithLifecycle()
    val canHandoffToWatch by viewModel.canHandoffToWatch.collectAsStateWithLifecycle()
    val downloadedFiles by viewModel.downloads.files.collectAsStateWithLifecycle()
    val downloadProgress by viewModel.downloads.progress.collectAsStateWithLifecycle()
    val downloadMembership by viewModel.downloads.owners.collectAsStateWithLifecycle()
    val downloadLabels by viewModel.downloads.ownerLabels.collectAsStateWithLifecycle()
    val downloadFailures by viewModel.downloads.failures.collectAsStateWithLifecycle()
    val downloadCollectionFallback = stringResource(R.string.wf_i09_download_collection)
    val downloadLibraryCollections = remember(downloadMembership, downloadLabels, downloadCollectionFallback) {
        dev.lelonio.square.ui.library.i09DownloadOwnerCollections(
            downloadMembership.keys, downloadLabels, downloadCollectionFallback,
        )
    }
    // Which songs were asked for on their own, so the row menu can offer the
    // opposite of what is already true. A track downloaded only because its
    // playlist was still reads as downloaded; removing it there would be a lie,
    // since the playlist still claims it.
    val downloadSingles = downloadMembership[dev.lelonio.square.data.DownloadStore.SINGLES]
        .orEmpty()

    // The shelf for songs kept on their own, and only when there are some. It
    // is not something the account has — it is something this phone made — so
    // it appears under the Downloads chip and nowhere else.
    val downloadedSongsName = stringResource(R.string.downloaded_tracks)
    val downloadedSongsShelf = remember(downloadSingles, downloadedSongsName) {
        downloadSingles.takeIf { it.isNotEmpty() }?.let {
            CatalogPlaylist(
                uri = dev.lelonio.square.data.DownloadStore.SINGLES,
                name = downloadedSongsName,
                artworkUrl = dev.lelonio.square.ui.components.DOWNLOADS_COVER,
            )
        }
    }

    // Whatever a previous run left owing. Idempotent, and cheap when there is
    // nothing: the queue asks the store and stops again.
    LaunchedEffect(Unit) { viewModel.resumeDownloads() }

    val offlineNow by dev.lelonio.square.playback.OfflineMode.active
        .collectAsStateWithLifecycle()
    val offlineReason by dev.lelonio.square.playback.OfflineMode.reason.collectAsStateWithLifecycle()
    val artistDownload by viewModel.artistDownload.collectAsStateWithLifecycle()
    val downloadRemoval by viewModel.downloadRemoval.collectAsStateWithLifecycle()
    val legacyDownloadChoice by viewModel.legacyDownloadChoice.collectAsStateWithLifecycle()
    val legacyDownloadError by viewModel.legacyDownloadError.collectAsStateWithLifecycle()

    // The session as it was left, so the player has something to draw before
    // the media controller connects. Read once, off the saved queue.
    val seed = remember(context) { savedPlaybackSeed(context) }
    val localState = rememberPlaybackState(player, seed)
    val local by localState

    /**
     * Playback on another of the account's devices, when there is any.
     *
     * When there is, it is what the player shows and what the buttons drive:
     * the phone is not playing, so a player drawn from the phone would be an
     * empty screen next to music the user can hear. This is what the official
     * client does with a speaker in another room.
     */
    val elsewhere by dev.lelonio.square.data.RemoteConnect.playback.collectAsStateWithLifecycle()

    /**
     * Whether the screen is attached to another device.
     *
     * The engine's answer, not a guess. This started as a rule about who was
     * making sound, because that was all this side could see, and every version
     * of it was wrong somewhere: attached to a device that was only paused, or
     * detached the moment the listener paused it, or pointed at the local player
     * while the music was elsewhere, which left the play button reaching for
     * nothing and a spinner turning for ever.
     */
    val elsewhereActive by dev.lelonio.square.data.RemoteConnect.elsewhereActive
        .collectAsStateWithLifecycle()
    val inPlaylists by viewModel.inPlaylists.collectAsStateWithLifecycle()
    val homeShelves by viewModel.homeShelves.collectAsStateWithLifecycle()
    val remote = elsewhere?.takeIf { elsewhereActive }
    val remoteLabel = stringResource(R.string.playing_on, remote?.deviceName.orEmpty())
    val playback = remote?.asPlaybackState(remoteLabel) ?: local

    // Commands to another device are HTTP requests, so none of them may run on
    // the main thread; the screen redraws when the cluster update comes back.
    val remoteScope = rememberCoroutineScope()
    val onRemote: ((String) -> Unit) -> Unit = { action ->
        remote?.deviceId?.let { id -> remoteScope.launch(Dispatchers.IO) { action(id) } }
    }

    // Playback coming back from another device: the queue it was playing is
    // opened here and then wound forward to where it had got to. The seek is a
    // second step because starting a queue is always a start, and the position
    // belongs to the track rather than to the act of playing it.
    LaunchedEffect(Unit) {
        viewModel.resumeHere.collect { resume ->
            playSelection(
                resume.tracks,
                resume.index,
                resume.contextUri,
                resume.contextUri != null,
                "",
                // Straight into the load: the track starts where it was left.
                resume.positionMs,
            )
        }
    }

    // Held as State, not read here: reading the position at this level would
    // recompose the whole app — lists included — several times a second.
    val localPosition = rememberPositionMs(player, local.isPlaying)
    val remotePosition = rememberRemotePositionMs(remote)
    val positionMs = if (remote != null) remotePosition else localPosition
    val displayedQueue = rememberDisplayedPlaybackQueue(player)
    val queueTiming = remember(displayedQueue.timing, playback.durationMs) {
        displayedQueue.timing?.withCurrentDuration(playback.durationMs)
    }
    LaunchedEffect(playback.mediaId, remote?.deviceId, displayedQueue) { viewModel.cancelRadio() }

    // Video keeps playing when the app leaves the foreground, surface or no
    // surface. Switching back to the audio-only stream would be tidier, but the
    // stream has to reopen to do it and that break is audible — which, for
    // someone who put the phone down to keep listening, is the one thing
    // leaving the app must not do.

    // Speed and pitch, written to the player only once the slider settles.
    //
    // A drag produces a value every frame, and each one reconfigures the audio
    // sink: on the ExoPlayer the local files play through, that is a flush every
    // 8ms, which starves the output — the sound stops and the position falls
    // back to where it stalled. The wait is short enough not to be felt after
    // letting go, and the slider draws its own value meanwhile.
    val effectsScope = rememberCoroutineScope()
    var effectsJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val setPlaybackParameters: (PlaybackParameters) -> Unit = { params ->
        effectsJob?.cancel()
        effectsJob = effectsScope.launch {
            kotlinx.coroutines.delay(120)
            player?.playbackParameters = params
        }
    }
    val accent by rememberArtworkColor(playback.artworkUrl)

    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val search by viewModel.search.collectAsStateWithLifecycle()
    val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
    val webApi by viewModel.webApi.collectAsStateWithLifecycle()
    val loginWaiting by viewModel.loginWaiting.collectAsStateWithLifecycle()
    val reverb by AudioEffects.reverb.collectAsStateWithLifecycle()
    val feed by viewModel.feed.collectAsStateWithLifecycle()
    val playlistOrder by viewModel.playlistOrder.collectAsStateWithLifecycle()
    val pinnedPlaylists by viewModel.pinnedPlaylists.collectAsStateWithLifecycle()
    val likedTracks by viewModel.likedTracks.collectAsStateWithLifecycle()
    val friends by viewModel.friends.collectAsStateWithLifecycle()
    val addFriendState by viewModel.addFriendState.collectAsStateWithLifecycle()
    val followedArtists by viewModel.followedArtists.collectAsStateWithLifecycle()
    val savedAlbums by viewModel.savedAlbums.collectAsStateWithLifecycle()
    val videoFileId by viewModel.videoFileId.collectAsStateWithLifecycle()
    val spotifyVideoOn by dev.lelonio.square.backend.spotify.SpotifyVideoMode.enabled
        .collectAsStateWithLifecycle()
    val spotifyVideoGeneration by dev.lelonio.square.backend.spotify.SpotifyVideoMode.generation
        .collectAsStateWithLifecycle()

    val queue = displayedQueue.entries

    // The video has one item; the queue owner still knows the actual skip bounds.
    val playerState = if (spotifyVideoOn) {
        playback.copy(hasNext = displayedQueue.hasNext, hasPrevious = displayedQueue.hasPrevious)
    } else {
        playback
    }

    // Asked once per track: almost no song has a video, and the answer is two
    // catalogue calls rather than something the account volunteers.
    LaunchedEffect(playback.mediaId) {
        val uri = playback.mediaId
        if (!awaitAudible(localState, uri)) return@LaunchedEffect
        viewModel.lookUpVideo(uri)
    }
    val devices by viewModel.devices.collectAsStateWithLifecycle()
    val addToPlaylist by viewModel.addToPlaylist.collectAsStateWithLifecycle()
    // L11: each page's own order, by its address.
    val trackOrders by viewModel.trackOrders.collectAsStateWithLifecycle()
    val onboarded by viewModel.onboarded.collectAsStateWithLifecycle()

    // Asked for again from the settings, after it has already been finished.
    var showTutorial by remember { mutableStateOf(false) }

    // The open track menu, if any. Held here because the menu is drawn above
    // everything the app puts over its screens.
    var trackMenu by remember { mutableStateOf<TrackMenuRequest?>(null) }
    // The playlist a long press opened the actions for.
    var playlistMenu by remember { mutableStateOf<CatalogPlaylist?>(null) }
    // What the menu may offer for the playlist it is open on. Defaults say yes,
    // because the library's own rows are the account's own library: only the
    // detail page, which can be a playlist belonging to anyone, ever says no.
    var playlistMenuMine by remember { mutableStateOf(true) }
    var playlistMenuSaved by remember { mutableStateOf(true) }
    var deleting by remember { mutableStateOf<CatalogPlaylist?>(null) }
    // A song somebody sent, waiting to be looked at; see SharedTrackCard.
    var sharedTrack by remember { mutableStateOf<CatalogTrack?>(null) }
    // Whether the friend list is open; the faces in the header open it.
    var friendsOpen by remember { mutableStateOf(false) }
    // Open when a name is being asked for; the playlist is null when the name is
    // for one that does not exist yet.
    var naming by remember { mutableStateOf<NamingRequest?>(null) }

    // Once, on the first composition that has a usable Web API session. The
    // ViewModel keeps what it fetched, so navigating away and back does not
    // spend the quota again.
    LaunchedEffect(webApi.connected) { viewModel.loadFeed() }
    // Two recordings, and the split is not optional.
    //
    // `pageGlass` records the artwork *and* the screen on top of it, and is
    // what the floating bars, the modals and the menus refract — that is how
    // the list underneath shows through them. Those therefore have to be drawn
    // outside it: a layer that contains something which draws that same layer
    // recurses until the render thread's stack runs out, which is exactly the
    // SIGSEGV this caused once.
    //
    // `groundGlass` (below) records only the blurred artwork, and is what glass
    // *inside* a screen uses, for the same reason.
    //
    // Until 3.0 each of the two was recorded twice, once for the engine and once
    // for the app's own copy of the glass library, on every frame the app drew.
    // That second renderer is gone: one glass, the engine's.
    val pageGlass = dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop()
    // Fullscreen player is outside pageGlass. Modals above it must sample the player,
    // otherwise their blurred scrim replaces it with the library underneath.
    val playerModalGlass = dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop()
    var playerAirPodsSettings by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    /**
     * The artwork wash on its own, with nothing of the pages on top of it.
     *
     * `pageGlass` records the ground *and* the screen standing on it, which is
     * what every surface floating over a page wants — and exactly what a bar
     * belonging to a page cannot have: that bar is inside the recording, so it
     * would be blurring a picture of itself. A page's own chrome combines this
     * with a recording of that page's list instead, which is a pair that adds
     * up to an opaque image and contains no chrome at all.
     */
    val groundGlass = dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop()
    val pageAmbient = rememberFluidifyPageAmbient()

    /**
     * The side panel's own pane, published for the things standing on it.
     *
     * The engine's word for it is `exports`: a surface that hands its finished
     * self -- page, frost, film and all -- to a backdrop of its own, so a pane
     * inside it bends *it* rather than whatever is underneath. It is how a
     * control on a bar bends the bar.
     *
     * This panel needed it twice over and had tried both wrong answers first.
     * Given the page, its discs refracted the carousels through the pane and
     * again through themselves, and over a row of bright covers they read as
     * holes cut in the panel. Given the app's ground instead they refracted a
     * wash, which is calm and also flat, and they stopped being glass at all.
     * What is actually behind a disc in a panel is the panel, and this is that.
     */
    val panelSurface = dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop()
    val airPodsHost = dev.lelonio.square.ui.airpods.host.rememberAirPodsHostBinding()
    val modalHost = dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState()
    val morphMenu = dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidMorphMenuState()

    // Where the player was left, read before anything is drawn.
    //
    // The activity is destroyed while the app sits in the background and the
    // service keeps playing, so coming back from the launcher rebuilds this
    // composition from nothing. Starting the animation at rest in the open
    // position makes the first frame the player itself; waiting for the media
    // controller to connect and *then* animating is what showed the home page
    // for a moment first.
    val preferences = remember(context) {
        (context.applicationContext as dev.lelonio.square.SquareApplication).preferences
    }

    // How far the player is open, 0 to 1. A value rather than a destination:
    // see NowPlayingSheet for why the player stopped being a route.
    // Bounded, and not as a nicety: the silhouette's geometry does not clamp,
    // so below zero it would extrapolate a capsule *smaller* than the pill —
    // drawn, for a frame, on top of the real pill that has already come back.
    val expand = remember {
        Animatable(if (preferences.playerWasOpen()) 1f else 0f).apply { updateBounds(0f, 1f) }
    }

    // How big the panel beside the page is, 0 to 2, on a window wide enough to
    // have one: beside the page, the height of it, opened out. A second number
    // and not a wider `expand`, because everything that reads `expand` — the
    // gates, the floor, the chrome, the saved openness — reads it as "how far
    // is the window here", and the panel growing is not the window arriving.
    // Bounded like `expand` and for the same reason; the upper bound is set
    // below, once the window has been measured, since a narrow window has no
    // third size to be at.
    val reach = remember {
        Animatable(preferences.panelReach().toFloat().coerceIn(0f, 2f)).apply {
            updateBounds(0f, 2f)
        }
    }

    /**
     * Where the pill is, in the window's own pixels.
     *
     * Measured rather than computed. The journey's start is a real rectangle on
     * a real screen, and every number derived from it — the shape it grows from,
     * the distance the top edge travels — is only as true as this is.
     */
    // Held as a state and read by nobody in this body: on a wide window the
    // panel changes size under a finger and this moves with it every frame,
    // and one read of it here recomposed the whole app for every one of them.
    // The window reads it through the state, the travel below derives from it.
    val pillBoundsState = remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    var pillBounds by pillBoundsState

    /**
     * True from the first pixel of the journey.
     *
     * Derived, so it recomposes twice a journey instead of sixty times. The pill
     * is cut dead rather than faded: its picture carries on inside the surface,
     * and a hand-over has nothing to show.
     */
    // The same number the journey draws itself from, so the pill and the glass
    // that replaces it are never both absent for a frame; see MorphDrawGate.
    val pillHidden by remember {
        derivedStateOf { expand.value > dev.lelonio.square.ui.player.MorphDrawGate }
    }

    // One knock at the end of a journey that ends somewhere it did not begin.
    val haptics = dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics.current
    val scope = rememberCoroutineScope()

    // Remembered for the next launch. Written when the animation settles rather
    // than on every frame of the drag.
    LaunchedEffect(Unit) {
        snapshotFlow { expand.isRunning to expand.value }
            .collect { (running, value) ->
                if (!running) preferences.setPlayerOpen(value > 0.5f)
            }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { reach.isRunning to reach.value }
            .collect { (running, value) ->
                if (!running) preferences.setPanelReach(kotlin.math.round(value).toInt())
            }
    }

    // Nothing to be open onto: the queue was cleared, or the saved session did
    // not survive. Closed without animating, so it is never seen.
    LaunchedEffect(player, playback.hasItem) {
        if (player != null && !playback.hasItem && expand.value > 0f) {
            expand.snapTo(0f)
        }
    }

    // Opened from outside — a tap on the media notification.
    //
    // Held as a pending request rather than acted on immediately: the media
    // controller connects a moment after the activity starts, so a launch
    // straight from the notification arrives here with no track yet and the
    // player would have nothing to open onto. This waits for one.
    var pendingOpen by remember { mutableStateOf(false) }
    LaunchedEffect(openPlayer) {
        if (openPlayer > 0) pendingOpen = true
    }
    LaunchedEffect(pendingOpen, playback.hasItem) {
        if (pendingOpen && playback.hasItem) {
            pendingOpen = false
            // Run outside this effect. Clearing the flag changes one of the
            // effect's own keys, so the effect is cancelled immediately — and
            // with it the animation, about two frames in. That is why the player
            // "opened" and was never seen.
            scope.launch {
                expand.animateTo(1f, PlayerMorphSpec)
            }
        }
    }

    // Measured rather than assumed. The constant this replaced was 62dp while
    // the bar is a 64dp capsule with padding around it and the navigation inset
    // under that, so the sheet sat about twenty over it.
    var barHeight by remember { mutableStateOf(BottomBarHeight) }
    val density = LocalDensity.current

    var canvas by remember { mutableStateOf<CanvasClip?>(null) }

    // Fetched per track, like the lyrics. Most tracks have none, so a null is an
    // ordinary answer and the player falls back to the cover.
    // Canvas is Spotify's own, served by its access point: on another source
    // there is nobody to ask.
    val canvasEnabled by preferences.canvasEnabled.collectAsStateWithLifecycle()
    val keepPlayerScreenOn by preferences.keepPlayerScreenOn.collectAsStateWithLifecycle()
    val i13PlayerBackEnabled = !playerAirPodsSettings && !modalHost.isPresenting &&
        !morphMenu.isOpen && !showTutorial && onboarded

    LaunchedEffect(playback.mediaId, canvasEnabled) {
        val uri = playback.mediaId
        // Cleared as well as not asked for: turning the setting off while one
        // is on screen has to take it away, not leave the last one behind.
        canvas = null
        if (uri == null || !canvasEnabled) return@LaunchedEffect

        // After the song, not beside it: a Canvas is a video, and fetching one
        // while the track is still arriving takes the connection the track
        // needs. See awaitAudible — and note that the song is never made to
        // wait for this, in either direction: it is already playing by the time
        // anything below runs, and nothing below can stop it.
        if (!awaitAudible(localState, uri)) return@LaunchedEffect
        // And a moment more, so the stream has a head start on its own buffer
        // before a few megabytes of video ask for the same radio.
        kotlinx.coroutines.delay(CANVAS_SETTLE_MS)

        // Asked again if the asking failed, and only then: most tracks have no
        // Canvas at all, and "there is none" is an answer, not an error. A
        // clip that lost a race with a handover of the network used to be lost
        // for the whole song.
        repeat(CANVAS_ATTEMPTS) { attempt ->
            val answer = Catalog.canvas(uri)
            if (answer.isSuccess) {
                canvas = answer.getOrNull()
                return@LaunchedEffect
            }
            if (attempt < CANVAS_ATTEMPTS - 1) {
                kotlinx.coroutines.delay(CANVAS_RETRY_MS * (attempt + 1))
            }
        }
    }

    val credits by viewModel.credits.collectAsStateWithLifecycle()
    val creditsLoading by viewModel.creditsLoading.collectAsStateWithLifecycle()
    val artistInfo by viewModel.artistInfo.collectAsStateWithLifecycle()
    val artistLoading by viewModel.artistLoading.collectAsStateWithLifecycle()

    var lyrics by remember { mutableStateOf<Lyrics?>(null) }

    /**
     * The track [lyrics] is the answer for.
     *
     * A flag set at the top of the fetch is not enough to say whether an answer
     * is in yet: between the track changing and the effect that fetches for it
     * starting, the flag still reads as it did for the track before — long
     * enough for the panel to say a song has no words before anybody has asked.
     * Naming the track the answer belongs to leaves no such moment.
     */
    var lyricsFor by remember { mutableStateOf<String?>(null) }

    // One small question per track: is this one saved? The player draws a heart
    // from the answer, and there is no other way to know without reading the
    // whole of Liked Songs.
    LaunchedEffect(playback.mediaId) { viewModel.checkLiked(playback.mediaId) }

    // Fetched per track. Most of the catalogue has none, so a null result is an
    // ordinary answer that shows an empty state rather than an error.
    LaunchedEffect(playback.mediaId) {
        val uri = playback.mediaId
        lyrics = null
        lyricsFor = null
        if (uri == null) {
            lyricsFor = null
            return@LaunchedEffect
        }
        // Behind the song as well; see awaitAudible. The panel shows its own
        // spinner meanwhile, so the wait is visible rather than blank.
        awaitAudible(localState, uri)
        // And behind the *metadata*, which is a second wait and a real one.
        //
        // The id of the new track is published before its title, its artist and
        // above all its length: for a frame or two the state still reads as the
        // track before. Two of the three lyrics sources are searched by exactly
        // those fields, so asking too early asks about the wrong song — and the
        // answer is filed under this one, which is how a track with no words of
        // its own ended up showing the words of the one before it.
        val named = withTimeoutOrNull(2_000L) {
            snapshotFlow { playback }
                .first { it.mediaId == uri && it.title.isNotEmpty() && it.durationMs > 0 }
        } ?: playback
        if (named.mediaId != uri) return@LaunchedEffect
        lyrics = runCatching {
            (context.applicationContext as dev.lelonio.square.SquareApplication)
                .activeBackend
                .lyrics(
                    uri = uri,
                    title = named.title,
                    artist = named.artist,
                    durationMs = named.durationMs,
                )
        }.getOrNull()
        lyricsFor = uri
    }

    // The language the app is read in. Changing it re-creates the activity,
    // which is the only way a Compose tree already built out of one set of
    // resources can be rebuilt out of another.
    val languageStore = remember(context) {
        (context.applicationContext as dev.lelonio.square.SquareApplication).language
    }
    val language by languageStore.tag.collectAsStateWithLifecycle()
    val showLocalFiles by viewModel.showLocalFiles.collectAsStateWithLifecycle()
    val setLanguage: (String) -> Unit = remember(languageStore, context) {
        { tag ->
            if (tag != languageStore.tag.value) {
                languageStore.set(tag)
                (context as? android.app.Activity)?.recreate()
            }
        }
    }

    // Read once, up here: these travel with a play as plain text, and the rows
    // that start one are not composables of their own.
    val playAgainLabel = stringResource(R.string.play_again)
    val trendingLabel = stringResource(R.string.trending_now)
    val searchLabel = stringResource(R.string.search)
    val radioLabel = stringResource(R.string.radio)

    // For the library rows' context menus, whose actions are built in
    // long-press lambdas where composable calls are out of reach.
    val rowShareLabel = stringResource(R.string.copy_link)
    val rowPinLabel = stringResource(R.string.pin)
    val rowUnpinLabel = stringResource(R.string.unpin)
    val rowRenameLabel = stringResource(R.string.rename)
    val rowDeleteLabel = stringResource(R.string.delete)

    val inPip by dev.lelonio.square.backend.spotify.SpotifyVideoMode.pictureInPicture
        .collectAsStateWithLifecycle()

    // In a floating window the app is the picture and nothing else.
    //
    // Drawing the whole interface into a window that size would put a home page,
    // a tab bar and a player's worth of controls into a thumbnail, none of it
    // legible and none of it reachable — the system owns the gestures there.
    if (inPip) {
        SquareTheme(seed = accent) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                // The key matters for a Spotify video: its player is built
                // fresh when the mode is entered, and a surface attached to the
                // one before it shows nothing at all.
                player?.let {
                    dev.lelonio.square.ui.player.VideoSurface(
                        it,
                        attachKey = if (spotifyVideoOn) spotifyVideoGeneration else null,
                    )
                }
            }
        }
        return
    }

    // Turned on its side while a video plays, the phone is a screen.
    //
    // Nobody rotates a *phone* music player to read a queue sideways; they
    // rotate it because they are watching something. So landscape gives the
    // picture the whole display and nothing else, the way every video app does —
    // and turning back brings the player exactly as it was, since none of this
    // touches what is playing.
    //
    // A tablet is the case this argument does not cover. It is held sideways for
    // everything, so taking the whole window away the moment a Canvas starts
    // playing is the app deciding, on its own, that you meant to watch a video —
    // once per rotation, on a device that is rotated all the time. There the
    // picture stays where a picture goes, inside the player.
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val landscapePhone = configuration.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE &&
        configuration.screenHeightDp < 500
    if (landscapePhone && spotifyVideoOn && player != null) {
        SquareTheme(seed = accent) {
            dev.lelonio.square.ui.player.FullScreenVideo(
                player = player,
                attachKey = spotifyVideoGeneration,
                state = playerState,
                positionMs = positionMs,
                onTogglePlay = { player.togglePlay() },
                onNext = {
                    viewModel.cancelRadio()
                    if (spotifyVideoOn) {
                        dev.lelonio.square.backend.spotify.SpotifyVideoMode.skip(forward = true)
                    } else {
                        player.seekToNextMediaItem()
                    }
                },
                onPrevious = {
                    viewModel.cancelRadio()
                    if (spotifyVideoOn) {
                        dev.lelonio.square.backend.spotify.SpotifyVideoMode.skip(forward = false)
                    } else {
                        player.seekToPreviousOrRestart()
                    }
                },
                onSeek = { player.seekTo(it) },
                onToggleShuffle = { player.shuffleModeEnabled = !player.shuffleModeEnabled },
                onCycleRepeat = {
                    player.repeatMode = when (player.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                },
            )
        }
        return
    }

    // The one update controller: the launch prompt and the About page read the same one, so a check
    // made in either shows in both. Root scope, so a download goes on while the pages change.
    val updateChannel by (context.applicationContext as dev.lelonio.square.SquareApplication)
        .preferences.updateChannel.collectAsStateWithLifecycle()
    val updateController = dev.antigravity.fluidengine.ui.fluid.rememberFluidUpdateController(
        updater = (context.applicationContext as dev.lelonio.square.SquareApplication).updater,
        currentVersion = FluidifyUpdates.currentVersion,
        channel = updateChannel,
        strings = dev.lelonio.square.ui.theme.rememberFluidifyUpdateStrings(),
    )

    val notifications = rememberFluidNotificationHostState()
    val historyRemoval = rememberHistoryRemoval(notifications) { viewModel.forgetSearchPlay(it) }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalUpdateController provides updateController,
        LocalFluidNotificationHostState provides notifications,
        dev.lelonio.square.ui.player.LocalQueueDurationSource provides
            queueTiming?.takeIf { remote == null && displayedQueue.isCurrent() }?.let {
                dev.lelonio.square.ui.player.QueueDurationSource(it, positionMs, playback.speed)
            },
        dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState provides modalHost,
        dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop provides pageGlass,
        // The ambient canvas: the ground, recorded *before* the page stands on
        // it, so a control inside the page can refract it without refracting
        // itself. A pane drawn inside the layer it samples recurses on the
        // render thread until the process dies — and that is not a figure of
        // speech, it is a stack of four hundred RenderNodes and a SIGSEGV.
        dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop provides groundGlass,
        LocalFluidifyPageAmbient provides pageAmbient,
    ) {
    SquareTheme(seed = accent.takeIf { playback.hasItem }) {
        dev.lelonio.square.ui.settings.FluidifyProblemReportHost(
            lab = (context.applicationContext as dev.lelonio.square.SquareApplication).experimentLab,
        ) {
        // Material's default content colour is black, and it used to arrive from
        // the Surface that wrapped this tree. That Surface is gone — it painted
        // an opaque page over the backdrop — so the colour has to be provided
        // here, or every Text that does not set one explicitly stays black on
        // the darkened artwork.
        // What glass is, once, for everything made of it.
        //
        // This used to be provided around the bottom bar alone, because the bar
        // was the only thing asking. Every other surface then quietly used the
        // library's built-in defaults, which is how the settings below could
        // move a slider and change nothing outside the bar.
        val glassStore = remember(context) {
            (context.applicationContext as dev.lelonio.square.SquareApplication).glass
        }
        val glassConfig by glassStore.config.collectAsStateWithLifecycle()

        // Asking to read the music on the phone.
        //
        // Held at this level rather than in the shelf that needs it: a launcher
        // belongs to the activity, and the answer has to reach the view model
        // whether or not the screen that asked is still on top when it arrives.
        val askLocalPermission = rememberLocalAudioPermission(
            onAnswered = viewModel::onLocalPermissionAnswered,
        )

        // What folds the bar, and what tells the glass the page is moving. Built
        // here rather than beside the bar because both of those are read at the
        // top of the app: the glass configuration is provided from this scope.
        val tabBarScroll = rememberFluidFloatingTabBarScrollConnection()

        // Whether a finger is on the panel beside the page, for the glass to
        // know it is travelling; written by the panel's own detector.
        val panelDragging = remember { mutableStateOf(false) }

        // Thinner glass while the panel travels.
        //
        // A pane that changes size photographs the page behind it on every
        // frame it does, whatever interval it is given at rest — a capture is
        // invalidated by its own geometry — and every pane that moves with it
        // does the same: the bar stepping aside, the discs inside the panel.
        // The engine's answer for a page that scrolls is the same one here:
        // while the panel moves, every capture is taken at half and the lens
        // and its extras are spent at half, and the moment it stops the
        // material is whole again. Read in draw, so neither the spring nor the
        // finger recomposes anything. Provided at the root rather than around
        // the panel, because the bar is not inside the panel and moves anyway.
        val panelQuality = dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassQuality {
            if (reach.isRunning || panelDragging.value) PanelTravelQuality else 1f
        }

        CompositionLocalProvider(
            LocalContentColor provides Ink,
            dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassQuality provides panelQuality,
        ) {
            // The window, in its own pixels. The panel's geometry is worked out
            // from this rather than from the configuration's height, which is
            // the display's and not the activity's.
            var windowHeightPx by remember { mutableStateOf(0) }
            Box(Modifier.fillMaxSize().onSizeChanged { windowHeightPx = it.height }) {
                val navController = rememberNavController()
                val currentEntry by navController.currentBackStackEntryAsState()

                // A tab a launcher shortcut asked for. Here rather than higher up
                // because this is where the controller it drives is made.
                LaunchedEffect(shortcut) {
                    val wanted = shortcut?.first ?: return@LaunchedEffect
                    navController.switchTab(wanted)
                }
                val route = currentEntry?.destination?.route
                route?.let {
                    dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsPage(
                        if (it == Routes.PLAYLIST) "playlist" else it,
                    )
                }
                val navigationAuthority = viewModel.playlistAuthority()
                var i10WebApiRequest by remember(navigationAuthority) {
                    mutableStateOf<dev.lelonio.square.ui.settings.I10WebApiRequest?>(null)
                }
                val openPlaylist: (CatalogPlaylist) -> Unit = { requested ->
                    if (navigationAuthority == viewModel.playlistAuthority()) {
                        if (viewModel.artistNeedsWebApi(requested.uri)) {
                            i10WebApiRequest = dev.lelonio.square.ui.settings.I10WebApiRequest(requested)
                        } else navController.openPlaylist(viewModel, requested)
                    }
                }
                dev.lelonio.square.ui.settings.I10WebApiAccess(
                    request = i10WebApiRequest, state = webApi,
                    onClientIdChange = viewModel::onWebApiClientIdChange,
                    onConnect = { if (i10WebApiRequest != null) connectWebApi() },
                    onCancel = { if (i10WebApiRequest != null) viewModel.cancelWebApiSetup() },
                    onDismiss = {
                        if (i10WebApiRequest != null && webApi.connecting) viewModel.cancelWebApiSetup()
                        i10WebApiRequest = null
                    },
                    onOpenArtist = { artist ->
                        if (i10WebApiRequest?.artist == artist && navigationAuthority == viewModel.playlistAuthority() && viewModel.webApiReadyForArtist()) {
                            i10WebApiRequest = null
                            navController.openPlaylist(viewModel, artist)
                        }
                    },
                )
                PlaylistNavigationBinding(
                    controller = navController, revision = playlistEntryRevision, fallback = Routes.HOME,
                    select = viewModel::selectPlaylistEntry, release = viewModel::releasePlaylistEntry,
                    changed = viewModel::playlistEditDestinationChanged,
                )

                // The bar's route listener exists only while the bar is composed.
                // Settings hides that bar, but its scroll still reaches this shared
                // connection. Reset at the persistent navigation owner as well, so
                // returning to Home cannot retain Settings' fold or scroll hold.
                // Entry identity also distinguishes stacked pages with the same route;
                // a cancelled predictive Back does not change that identity.
                LaunchedEffect(currentEntry?.id) {
                    tabBarScroll.settle()
                    if (!tabBarScroll.locked) tabBarScroll.expand()
                }

                // Back from the search or the library goes to Home, as it always
                // has here. The tabs are one stack of one page (navigateToPeer),
                // so without this the back from a tab would leave the app. The
                // page host and the player are composed after this and so are
                // asked first: a page opened over the tab still goes back to the
                // tab, and an open player still closes.
                androidx.activity.compose.BackHandler(
                    enabled = route == Routes.SEARCH || route == Routes.LIBRARY,
                ) {
                    navController.switchTab(Routes.HOME)
                }

                // Which tab the bar shows as the current one.
                //
                // Not the route: a playlist, an album and an artist are pages
                // pushed over a tab rather than tabs of their own, and asking the
                // bar to select a key it has no tab for left it with nothing
                // selected — you opened an album from the library and the library
                // stopped being where you were. A page opened from a tab belongs
                // to it until you choose another one, which is also what makes
                // the back arrow's destination legible before you press it.
                // Only the two that have one: search is a circle beside the tabs
                // and grows into the field rather than being somewhere you are,
                // so it is the bar's search mode that shows it, not a selection.
                // Naming it here instead left a page opened from a search result
                // with the search key selected and no tab to put it on — nothing
                // lit again, by a different route.
                var activeTab by rememberSaveable { mutableStateOf(Routes.HOME) }
                LaunchedEffect(route) {
                    if (route == Routes.HOME) viewModel.loadFeed()
                    if (route == Routes.SEARCH) viewModel.retrySearchIfNeeded()
                    if (route == Routes.HOME || route == Routes.LIBRARY) {
                        activeTab = route
                    }
                }

                val focus = androidx.compose.ui.platform.LocalFocusManager.current
                // Read here as well as at the bar: what the page does about the
                // keyboard depends on it, and the bar is built much further down.
                val searching = route == Routes.SEARCH

                // A link from outside.
                //
                // A song is offered rather than started. Whoever sent it may
                // have meant "listen to this now" or "keep this", and a link
                // that begins playing over whatever was already on takes the
                // choice away: the card shows what the link is, and both
                // answers are one tap.
                //
                // Everything else is a page, and the page opens in front of
                // whatever was on screen.
                LaunchedEffect(link) {
                    val uri = link?.uri ?: return@LaunchedEffect
                    if (uri.startsWith("spotify:track:")) {
                        sharedTrack = viewModel.resolveTrack(uri)
                    } else {
                        openPlaylist(CatalogPlaylist(uri, ""))
                    }
                }

                // How wide the window is, which on a tablet is a different
                // question from how wide the phone is: the activity handles its
                // own size changes, so this recomposes on a rotation and on a
                // resize in split screen without the app restarting.
                val windowWidth = LocalConfiguration.current.screenWidthDp.dp
                val wide = windowWidth >= TabletWidth
                // Wide enough for what is playing to stay on screen beside the
                // page rather than be compressed into a strip at the bottom of
                // it. See NowPlayingPanel.
                val showPanel = windowWidth >= dev.lelonio.square.ui.player.NowPlayingPanelMinWindow &&
                    playback.hasItem

                /**
                 * How far a finger has to run for a whole journey, per axis.
                 *
                 * The travelling edge's own distance, which is what makes a
                 * journey held halfway mean the same thing to every gesture
                 * that can write it. It replaced a figure derived from the
                 * screen's height minus a constant, which corresponded to
                 * nothing on the screen.
                 *
                 * Worked out here rather than beside the rectangle it reads,
                 * because it needs to know which of the two surfaces is the
                 * source: the pill opens upwards only — sideways on that one is
                 * already how you change track — and the panel opens both ways.
                 */
                // Derived, and read only inside the gestures that need it, so
                // the rectangle moving under a finger — every frame, on a wide
                // window — recomposes nothing. It also keeps a gesture alive
                // across the panel changing size: a `pointerInput` keyed on the
                // run would be torn down and rebuilt thirty times in half a
                // second, cancelling among other things the drag in progress.
                val currentTravel = remember(showPanel, density) {
                    val floor = with(density) {
                        dev.lelonio.square.ui.player.MinMorphTravel.toPx()
                    }
                    derivedStateOf {
                        val bounds = pillBoundsState.value
                        dev.lelonio.square.ui.player.PlayerMorphTravel(
                            up = bounds.top.coerceAtLeast(floor),
                            // The panel's own width, and not the distance its
                            // left edge really travels. That distance is honest and
                            // unusable: on this window it is most of the screen, so
                            // a thumb ran out of tablet at about half a journey and
                            // the only way to finish was to start pulling upwards.
                            // Dragging the panel its own width aside is the gesture
                            // people actually make, and it is the same order as the
                            // run upwards.
                            left = if (showPanel) bounds.width.coerceAtLeast(floor) else 0f,
                        )
                    }
                }

                /**
                 * False from the first pixel of the journey; see NowPlayingPanel.
                 *
                 * Kept as a State rather than read here: this is the body of the
                 * whole app, and reading a number that moves with a finger in it
                 * would recompose every screen twice a journey.
                 */
                val panelCanvasLive = remember {
                    derivedStateOf {
                        expand.value <= dev.lelonio.square.ui.player.MorphDrawGate
                    }
                }

                /**
                 * What the pages are doing, for the chrome that leaves with one
                 * of them: the bars step out of the settings page at the pace
                 * of the page itself, finger included (see `chrome` below).
                 */
                val pageHost = rememberFluidPageHostState()

                val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

                // The clip's shape, once its decoder has said. Held here and not
                // in the panel: the tall pane's width follows it, and that
                // width is something the page and the bar have to agree with
                // the panel about. Forgotten with the clip.
                var clipRatio by remember(canvas?.url) { mutableStateOf<Float?>(null) }

                // The four sizes of the panel, for this window. Recomputed only
                // when the window or the clip changes; everything that moves is
                // `reach`, handed to it.
                val panelBoxHeightPx = with(density) {
                    windowHeightPx - (statusBar + 12.dp + navBar + 12.dp).toPx()
                }
                val geometry = remember(windowWidth, panelBoxHeightPx, clipRatio, density) {
                    if (panelBoxHeightPx > 0f) {
                        dev.lelonio.square.ui.player.PanelGeometry.of(
                            density = density,
                            windowWidth = windowWidth,
                            boxHeightPx = panelBoxHeightPx,
                            clipRatio = clipRatio,
                        )
                    } else {
                        dev.lelonio.square.ui.player.PanelGeometry.rest(density)
                    }
                }
                // A window that lost its third size takes the panel back with
                // it, without animating: there is nothing to animate towards.
                LaunchedEffect(geometry.maxReach) {
                    reach.updateBounds(0f, geometry.maxReach)
                }
                val currentGeometry = rememberUpdatedState(geometry)

                // The panel's size as a `State`, for the panel and its copy to
                // read in measure. An `Animatable` is not one, and handing the
                // animatable itself over would be handing over the pen.
                val reachState = remember(reach) {
                    object : State<Float> {
                        override val value: Float get() = reach.value
                    }
                }

                /**
                 * How much of the page's end the panel takes; see LocalPageEndInset.
                 *
                 * Quantised to a few points, the way the backdrop's drift is:
                 * the rows that read it re-measure when it changes, and while
                 * a finger is on the panel it changes sixty times a second.
                 * The content ends twenty points short of the glass, so a step
                 * this size is under the panel's own air and never seen.
                 */
                val pageEndInset = remember(geometry, showPanel, density) {
                    derivedStateOf {
                        if (!showPanel) {
                            0.dp
                        } else {
                            with(density) { quantiseInset(geometry.widthPx(reach.value).toDp()) }
                        }
                    }
                }

                // Settings is not a place you listen from: it is a full page of
                // its own, and the tab bar and the now-playing bar step out of
                // the way for it instead of floating over a form.
                //
                // At the page's own pace rather than on a timer of their own:
                // the page coming in, the spring taking it out, and a finger
                // holding it halfway all move the bars by the same amount. A
                // State, so only what reads it wakes while the page moves.
                val chromeState = remember(pageHost) {
                    derivedStateOf {
                        1f - pageHost.fractionToward { entry ->
                            (entry as? NavBackStackEntry)?.destination?.route in setOf(
                                Routes.SETTINGS, Routes.DIAGNOSTICS, Routes.AIRPODS, Routes.LISTENING_STATS,
                            )
                        }
                    }
                }
                val chrome by chromeState

                // Lists end above the bottom bar rather than scrolling behind
                // it.
                //
                // The mini player is not added on top any more, and that is not
                // a tightening: it used to be a separate thing floating above
                // the bar, and it is now the bar's own accessory band — so the
                // measured height already has it in. Adding it again left a
                // pill-sized strip of nothing at the end of every list, on
                // exactly the screens where music was playing.
                // No end here. The panel's room is handed to the rows through
                // LocalPageEndInset and nothing reads an end off this, and a
                // value that moved with the panel would recompose four screens
                // a frame for the sake of a number nobody asked for.
                val listPadding = PaddingValues(
                    top = statusBar,
                    bottom = barHeight,
                )

                // Nothing floats over settings, so nothing has to be left free
                // beneath it either.
                val settingsPadding = PaddingValues(top = statusBar, bottom = navBar + 24.dp)

                // The screens are recorded into the backdrop layer along with
                // the artwork behind them, and the bars that float over them are
                // not.
                //
                // That split is the whole point. Recording only the artwork —
                // which is what this did at first — meant the mini player and
                // the tab bar refracted a blurred cover no matter what was
                // actually beneath them, so they looked like frosted panels
                // rather than like glass: nothing of the list underneath ever
                // showed through.
                // Recorded only while something samples it.
                //
                // A layer backdrop is not free to keep: the subtree draws into
                // an offscreen buffer the size of the window and that buffer is
                // then composited, every frame, whether or not anyone reads it.
                // The sheets that read this one are shut most of the time, so
                // the whole app was paying for a full-screen copy of itself for
                // nothing. (The sheets record nothing of their own any more:
                // they are the engine's modals, and the host samples pageGlass.)
                Box(Modifier.fillMaxSize()) {
                // Recorded unconditionally, and that is the fix for a real
                // bug: this modifier used to come and go with the player, and
                // re-attaching it over Home or the library needed a layout pass
                // to repopulate — until one came, the page drew from an empty
                // recording and the content simply was not there. A recording
                // that never detaches has no stale frame to show.
                Box(
                    Modifier
                        .fillMaxSize()
                        .glassBackdropSource(pageGlass),
                ) {
                    FluidifyAmbientSource(
                        ambient = pageAmbient,
                        modifier = Modifier
                            .fillMaxSize()
                            .glassBackdropSource(groundGlass),
                    ) {
                        AppBackdrop(playback.artworkUrl, alive = playback.isPlaying)
                    }

                    // The inset is read inside the host and not here: the
                    // number moves with the panel, and read in this body it
                    // would recompose the whole app with it.
                    PageEndInsetHost(
                        inset = pageEndInset,
                    ) {
                    Box(
                        Modifier
                            .nestedScroll(tabBarScroll)
                            // Touching the page puts the keyboard away.
                            //
                            // The field is in the bar at the bottom of the screen
                            // and the keyboard is under it, so the results are the
                            // only thing left to touch — and touching a result
                            // while the keyboard stays up is the moment the
                            // listener has finished typing. Nothing is consumed
                            // here: the tap goes on to whatever it landed on, and
                            // this only takes the focus with it.
                            .pointerInput(searching) {
                                if (!searching) return@pointerInput
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    focus.clearFocus()
                                }
                            },
                    ) {
                    // The engine's pages (3.0).
                    //
                    // Two movements and no cross-fade: a step sideways between
                    // the tabs (TabOrder), and everywhere else a page that comes
                    // in opaque while the one under it backs off. The back gesture
                    // holds the page under the finger -- its real position, not
                    // the system's eased progress, which is what made the old
                    // declared transitions run ahead of the thumb.
                    //
                    // Each route carries opaque paper and replays only the one
                    // ambient recording above. The wash stays the same, while
                    // Home/text below cannot show through a moving page's body.
                    FluidNavHost(
                        navController = navController,
                        startDestination = Routes.HOME,
                        peer = TabOrder,
                        state = pageHost,
                        pageColor = dev.lelonio.square.ui.theme.pageFloor,
                    ) {
                        fluidifyComposable(Routes.HOME) {
                            HomeScreen(
                                airPods = airPodsHost.binding,
                                state = state,
                                contentPadding = listPadding,
                                ground = groundGlass,
                                onLogIn = logIn,
                                onRetry = { viewModel.loadFeed(force = true); viewModel.refresh() },
                                onLogOut = viewModel::logOut,
                                onOpenPlaylist = { openPlaylist(it) },
                                playlistOrder = playlistOrder,
                                recent = recent,
                                onPlayRecent = { tracks, index ->
                                    playSelection(tracks, index, null, false, playAgainLabel, 0L)
                                },
                                onPlayFeed = { tracks, index, label ->
                                    playSelection(tracks, index, null, false, label, 0L)
                                },
                                onEnqueueWrapped = onEnqueueWrapped,
                                onSaveWrappedFile = saveWrappedFile,
                                feed = feed,
                                onOpenItem = { item ->
                                    openPlaylist(
                                        CatalogPlaylist(item.uri, item.title, item.artworkUrl))
                                },
                                shelves = homeShelves,
                                onSetupWebApi = { i10WebApiRequest = dev.lelonio.square.ui.settings.I10WebApiRequest() },
                                onPlayTrending = { tracks, index ->
                                    playSelection(tracks, index, null, false, trendingLabel, 0L)
                                },
                                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                friends = friends,
                                onOpenFriends = {
                                    friendsOpen = true
                                    // Read again as it opens: what somebody is
                                    // playing is only worth showing if it is
                                    // what they are playing now.
                                    viewModel.loadFriends()
                                },
                            )
                        }

                        fluidifyComposable(Routes.SEARCH) {
                            SearchScreen(
                                state = search,
                                webApi = webApi,
                                onRetrySearch = viewModel::retrySearch,
                                retryOnline = !offlineNow && !dev.lelonio.square.data.SpotifyNetworkPolicy.manual.value,
                                contentPadding = listPadding,
                                nowPlayingUri = playback.mediaId,
                                onClientIdChange = viewModel::onWebApiClientIdChange,
                                onConnectWebApi = connectWebApi,
                                onCancelWebApi = viewModel::cancelWebApiSetup,
                                onPlayTrack = { tracks, index ->
                                    tracks.getOrNull(index)?.let(viewModel::recordSearchPlay)
                                    playSelection(tracks, index, null, false, searchLabel, 0L)
                                },
                                history = historyRemoval.visible(searchHistory),
                                onClearHistory = {
                                    historyRemoval.clearPending()
                                    viewModel.clearSearchHistory()
                                },
                                // L10 (Square a08d90bb, 9d6f7d33).
                                onLoadMore = viewModel::loadMoreSearch,
                                onRemoveHistory = historyRemoval::remove,
                                hasPendingHistoryRemoval = historyRemoval.hasPending,
                                onHistoryMenu = { track ->
                                    trackMenu = TrackMenuRequest(
                                        track = track,
                                        removable = false,
                                        removeFromHistory = {
                                            historyRemoval.remove(dev.lelonio.square.data.SearchHistoryEntry.of(track))
                                        },
                                    )
                                },
                                onEnqueue = onEnqueue,
                                onTrackMenu = { track ->
                                    trackMenu = TrackMenuRequest(
                                        track = track,
                                        // Nothing to take a search result out
                                        // of: it belongs to no playlist here.
                                        removable = false,
                                    )
                                },
                                onOpenContext = { item ->
                                    // Remembered among the recent searches, as Square does (Alessio, 4/12).
                                    viewModel.recordSearchOpen(item)
                                    openPlaylist(
                                        CatalogPlaylist(item.uri, item.title, item.artworkUrl))
                                },
                            )
                        }

                        fluidifyComposable(Routes.LIBRARY) {
                            LibraryScreen(
                                state = state,
                                manualOffline = offlineReason == dev.lelonio.square.playback.OfflineMode.Reason.MANUAL,
                                ground = groundGlass,
                                contentPadding = listPadding,
                                onLogIn = logIn,
                                onRetry = { viewModel.refresh() },
                                onLogOut = viewModel::logOut,
                                onOpenPlaylist = { openPlaylist(it) },
                                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                onOpenListeningStats = { navController.navigate(Routes.LISTENING_STATS) },
                                onOpenListeningHistory = { navController.navigate(Routes.LISTENING_HISTORY) },
                                playlistOrder = playlistOrder,
                                pinned = pinnedPlaylists,
                                canEdit = viewModel.canEditPlaylists,
                                onCreatePlaylist = { naming = NamingRequest(null) },
                                onPlaylistMenu = { playlistMenu = it },
                                playlistActions = actions@{ playlist ->
                                    // The phone's own shelf and Liked Songs are
                                    // fixtures: pinnable at most, never renamed
                                    // or deleted, and with no link to share.
                                    val fixture = playlist.uri.endsWith(":collection") ||
                                        dev.lelonio.square.data.LocalLibrary.isLocalContext(playlist.uri)
                                    val isPinned = playlist.uri in pinnedPlaylists
                                    buildList {
                                        if (!fixture) add(
                                            dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                                label = rowShareLabel,
                                                icon = PhosphorIcons.Regular.Export,
                                            ) {
                                                context.startActivity(
                                                    android.content.Intent.createChooser(
                                                        android.content.Intent(
                                                            android.content.Intent.ACTION_SEND,
                                                        )
                                                            .setType("text/plain")
                                                            .putExtra(
                                                                android.content.Intent.EXTRA_TEXT,
                                                                dev.lelonio.square.ui.library
                                                                    .openLinkOf(playlist.uri),
                                                            ),
                                                        null,
                                                    ),
                                                )
                                            },
                                        )
                                        add(
                                            dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                                label = if (isPinned) rowUnpinLabel else rowPinLabel,
                                                icon = PhosphorIcons.Regular.PushPin,
                                            ) { viewModel.togglePinned(playlist.uri) },
                                        )
                                        if (!fixture && viewModel.canEditPlaylists) {
                                            add(
                                                dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                                    label = rowRenameLabel,
                                                    icon = PhosphorIcons.Regular.PencilSimple,
                                                ) { naming = NamingRequest(playlist) },
                                            )
                                            add(
                                                dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                                    label = rowDeleteLabel,
                                                    icon = PhosphorIcons.Regular.Trash,
                                                    destructive = true,
                                                ) { deleting = playlist },
                                            )
                                        }
                                    }
                                },
                                artists = followedArtists,
                                albums = savedAlbums,
                                downloaded = downloadMembership.keys,
                                downloadedSongs = downloadedSongsShelf,
                                downloadedCollections = downloadLibraryCollections,
                                webApiConnected = webApi.connected,
                                onConnectWebApi = connectWebApi,
                                onOpenArtist = { artist ->
                                    openPlaylist(
                                        CatalogPlaylist(artist.uri, artist.title, artist.artworkUrl))
                                },
                            )
                        }

                        fluidifyComposable(Routes.LISTENING_HISTORY) {
                            dev.lelonio.square.ui.library.history.ListeningHistoryRoute(
                                repository = (context.applicationContext as dev.lelonio.square.SquareApplication).listeningHistory,
                                onBack = { navController.popBackStack() },
                                contentPadding = listPadding,
                                onPlayTrack = { track ->
                                    playSelection(listOf(track), 0, null, false,
                                        context.getString(R.string.wf_i14_title), 0L)
                                },
                            )
                        }

                        fluidifyComposable(Routes.LISTENING_STATS) {
                            dev.lelonio.square.ui.library.stats.ListeningStatsRoute(
                                repository = (context.applicationContext as dev.lelonio.square.SquareApplication).listeningHistory,
                                onBack = { navController.popBackStack() },
                                onSettings = { navController.navigate(Routes.SETTINGS) },
                            )
                        }

                        fluidifyComposable(Routes.AIRPODS, transition = FluidPageTransition.Expand) {
                            dev.lelonio.square.ui.airpods.host.AirPodsHostPage(
                                host = airPodsHost,
                                padding = settingsPadding,
                                backdrop = groundGlass,
                                active = isFront,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        fluidifyComposable(Routes.SETTINGS, transition = FluidPageTransition.Expand) {
                            SettingsScreen(
                                onOpenAirPods = { airPodsHost.dismissQuick(); navController.navigate(Routes.AIRPODS) },
                                onOpenDiagnostics = { navController.navigate(Routes.DIAGNOSTICS) },
                                state = state,
                                webApi = webApi,
                                contentPadding = settingsPadding,
                                ground = groundGlass,
                                deviceName = dev.lelonio.square.playback.ConnectName.of(LocalContext.current),
                                onClientIdChange = viewModel::onWebApiClientIdChange,
                                onConnectWebApi = connectWebApi,
                                onCancelWebApi = viewModel::cancelWebApiSetup,
                                onDisconnectWebApi = viewModel::disconnectWebApi,
                                onLogOut = viewModel::logOut,
                                onShowTutorial = { showTutorial = true },
                                language = language,
                                onLanguage = setLanguage,
                                showLocalFiles = showLocalFiles,
                                onShowLocalFiles = viewModel::setShowLocalFiles,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        fluidifyComposable(Routes.DIAGNOSTICS) {
                            dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsDataPage(
                                diagnostics = (context.applicationContext as dev.lelonio.square.SquareApplication).diagnostics,
                                onBack = { navController.popBackStack() },
                                labels = dev.lelonio.square.ui.settings.localDiagnosticsLabels(),
                            )
                        }

                        fluidifyComposable(
                            Routes.PLAYLIST,
                            arguments = PlaylistDestination.arguments,
                            transition = FluidPageTransition.Expand,
                            // The rows take every sideways drag for the queue (SwipeToQueue), so the
                            // finger goes back from the edge: the engine's default since 3.0.3.
                        ) { entry ->
                            val entryState = remember(entry.id) {
                                retainPlaylistEntry(entry, viewModel::releasePlaylistEntry)
                                viewModel.playlistEntry(entry.id, PlaylistDestination.context(entry))
                            }
                            val pageMemory = remember(entry.id) { viewModel.playlistPageMemory(entry.id) }
                            val playlist by entryState.collectAsStateWithLifecycle()
                            // Re-seeded from the open playlist, album or artist.
                            // The rest of the app is themed after whatever is
                            // playing, which is right for the home page and
                            // wrong here: an album page tinted by an unrelated
                            // track reads as belonging to something else.
                            val detailAccent by rememberArtworkColor(playlist.artworkUrl)
                            // Resolved here because the menu is built in a click
                            // lambda, where composable calls are out of reach.
                            val shareLabel = stringResource(R.string.copy_link)
                            val playLabel = stringResource(R.string.play)
                            val queueLabel = stringResource(R.string.add_to_queue)
                            val queueCollectionLabel = stringResource(
                                if (playlist.kind == MainViewModel.DetailKind.ALBUM)
                                    R.string.wf_root_enqueue_album else R.string.wf_root_enqueue_collection,
                            )
                            val addToPlaylistLabel = stringResource(R.string.add_to_playlist)
                            // L5: the whole page into another playlist.
                            val addAllLabel = stringResource(
                                if (playlist.kind == MainViewModel.DetailKind.ALBUM)
                                    R.string.add_album_to_playlist else R.string.add_playlist_to_playlist,
                            )
                            // Only the songs that go in: no local files, no
                            // episodes, each once (L5).
                            val addAllCount = remember(playlist.tracks) {
                                dev.lelonio.square.ui.library.batchTrackUris(playlist.tracks).size
                            }
                            val addAllTitle = playlist.name + " · " + androidx.compose.ui.res.pluralStringResource(
                                R.plurals.release_song_count, addAllCount, addAllCount,
                            )
                            val goToAlbumLabel = stringResource(R.string.go_to_album)
                            val goToArtistLabel = stringResource(R.string.go_to_artist)
                            val removeLabel = stringResource(R.string.remove_from_playlist)
                            val downloadLabel = stringResource(R.string.download)
                            val removeDownloadLabel = stringResource(R.string.remove_download)
                            val detailClipboard =
                                androidx.compose.ui.platform.LocalClipboardManager.current
                            val pinLabel = stringResource(R.string.pin)
                            val unpinLabel = stringResource(R.string.unpin)
                            val renameLabel = stringResource(R.string.rename)
                            val deleteLabel = stringResource(R.string.delete)
                            // Resolved here rather than inside the play
                            // callbacks: those are not composables.
                            val source = playlist.sourceLabel()
                            val playlistPlayback = PlaylistPlaybackActions(
                                isCurrentContext = playlist.uri != null &&
                                    playback.contextUri == playlist.uri && playback.hasItem,
                                start = { tracks, index, asContext ->
                                    playSelection(tracks, index, playlist.uri, asContext, source, 0L)
                                },
                                togglePlayback = {
                                    if (remote != null) {
                                        val playing = remote?.playing == true
                                        onRemote { id ->
                                            if (playing) RemoteConnect.pause(id) else RemoteConnect.play(id)
                                        }
                                    } else player?.togglePlay()
                                },
                            )
                            val collectionFailures = remember(playlist.uri, downloadMembership, downloadFailures,
                                downloadedFiles, offlineNow) {
                                dev.lelonio.square.ui.library.i09DownloadFailures(
                                    downloadMembership[playlist.uri].orEmpty(), downloadFailures,
                                    downloadedFiles.keys, !offlineNow,
                                )
                            }
                            SquareTheme(seed = detailAccent) {
                                PlaylistScreen(
                                    state = playlist,
                                    pageMemory = pageMemory,
                                    contentPadding = listPadding,
                                    nowPlayingUri = playback.mediaId,
                                    onBack = { navController.popBackStack() },
                                    onAskLocalPermission = { askLocalPermission() },
                                    onPlay = playlistPlayback::select,
                                    onPlayPrimary = playlistPlayback::primary,
                                    onEnqueue = onEnqueue,
                                    // A mode the page reflects rather than an
                                    // action it fires: the player owns the
                                    // truth and stamps it onto whatever queue
                                    // arrives next (see reapplyShuffle).
                                    shuffleOn = playback.shuffleEnabled,
                                    onToggleShuffle = {
                                        if (remote != null) {
                                            val wanted = remote?.shuffle != true
                                            onRemote { id -> RemoteConnect.setShuffle(id, wanted) }
                                        } else {
                                            player?.let {
                                                it.shuffleModeEnabled = !it.shuffleModeEnabled
                                            }
                                        }
                                    },
                                    playingThis = playlist.uri != null &&
                                        playback.contextUri == playlist.uri &&
                                        playback.isPlaying,
                                    onAddToPlaylist = { track ->
                                        viewModel.openAddToPlaylist(track.uri, track.name)
                                    },
                                    onTrackMenu = { track ->
                                        trackMenu = TrackMenuRequest(
                                            track = track,
                                            // Only a playlist can have
                                            // something taken out of it.
                                            // Taking a track out goes through
                                            // the Spotify access point, so only a
                                            // Spotify playlist can offer it.
                                            removable = playlist.kind == MainViewModel.DetailKind.PLAYLIST &&
                                                playlist.uri?.startsWith("spotify:playlist:") == true,
                                            removeOccurrence = viewModel.playlistRemovalAction(playlist, track, -1),
                                        )
                                    },
                                    // L11 (Square d188e86a): this page's own
                                    // order, not one shared by every page.
                                    storedSort = (playlist.uri?.let { trackOrders[it] } ?: viewModel.unsortedTrackOrder()).sort,
                                    onSortChange = { viewModel.setTrackSort(playlist.uri, it) },
                                    storedSortDescending = (playlist.uri?.let { trackOrders[it] }
                                        ?: viewModel.unsortedTrackOrder()).descending,
                                    onSortDescendingChange = { viewModel.setTrackSortDescending(playlist.uri, it) },
                                    onOpenItem = { item ->
                                        if (viewModel.isCurrentPlaylistEntry(entry.id)) {
                                            openPlaylist(CatalogPlaylist(item.uri, item.title, item.artworkUrl))
                                        }
                                    },
                                    onToggleFollow = viewModel::toggleFollowArtist,
                                    onToggleSaved = viewModel::toggleSaved,
                                    onShare = {
                                        val uri = playlist.uri ?: return@PlaylistScreen
                                        context.startActivity(
                                            android.content.Intent.createChooser(
                                                android.content.Intent(android.content.Intent.ACTION_SEND)
                                                    .setType("text/plain")
                                                    .putExtra(
                                                        android.content.Intent.EXTRA_TEXT,
                                                        dev.lelonio.square.ui.library.openLinkOf(uri),
                                                    ),
                                                null,
                                            ),
                                        )
                                    },
                                    downloadState = playlist.uri
                                        ?.let { downloadOwners[it] }
                                        ?: dev.lelonio.square.data.OwnerState.None,
                                    downloadSourceIncomplete = playlist.uri in incompleteDownloadOwners,
                                    onToggleDownload = { viewModel.toggleDownload(playlist) },
                                    downloadOwnerPresent = playlist.uri in downloadMembership,
                                    downloadFailures = collectionFailures.count,
                                    downloadRetryPending = collectionFailures.retryPending,
                                    onRetryDownload = { viewModel.retryPlaylistDownloads(playlist) },
                                    onRetryDownloadSource = { viewModel.retryPlaylistDownloadSource(playlist) },
                                    // Only once a watch with downloads has spoken; see WatchDownloadsRemote.
                                    watchKept = if (watchDownloads != null) {
                                        playlist.uri?.let { uri -> watchDownloads?.owners?.any { it.uri == uri } } ?: false
                                    } else {
                                        null
                                    },
                                    onToggleWatch = { viewModel.toggleWatchDownload(playlist) },
                                    // Everything Spotify serves, and nothing
                                    // else. The local files shelf is already on
                                    // the phone, and an empty page has nothing
                                    // to fetch.
                                    canDownload = playlist.uri in downloadMembership ||
                                        (playlist.uri?.startsWith("spotify:") == true &&
                                            playlist.tracks.isNotEmpty() && playlist.error == null),
                                    offline = offlineNow,
                                    onLeaveOffline = {
                                        viewModel.downloadSettings.setOfflineMode(false)
                                    },
                                    trackDownload = { track ->
                                        when {
                                            downloadedFiles.containsKey(track.uri) ->
                                                dev.lelonio.square.data.DownloadState.Done
                                            downloadProgress.containsKey(track.uri) ->
                                                dev.lelonio.square.data.DownloadState.Running(
                                                    downloadProgress.getValue(track.uri),
                                                )
                                            downloadFailures.containsKey(track.uri) ->
                                                dev.lelonio.square.data.DownloadState.Failed(
                                                    downloadFailures.getValue(track.uri).reason,
                                                )
                                            else -> dev.lelonio.square.data.DownloadState.None
                                        }
                                    },
                                    trackActionsAt = { track, sourceIndex ->
                                        val removeOccurrence = viewModel.playlistRemovalAction(playlist, track, sourceIndex)
                                        buildList {
                                            add(
                                                dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                                    label = playLabel,
                                                    icon = PhosphorIcons.Fill.Play,
                                                ) { playSelection(listOf(track), 0, null, false, "", 0L) },
                                            )
                                            add(
                                                dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                                    label = queueLabel,
                                                    icon = PhosphorIcons.Regular.Queue,
                                                ) { onEnqueue(track) },
                                            )
                                            add(
                                                dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                                    label = addToPlaylistLabel,
                                                    icon = PhosphorIcons.Regular.Plus,
                                                ) { viewModel.openAddToPlaylist(track.uri, track.name) },
                                            )
                                            // L1 (Square 067fe5d5): the record and
                                            // the artists, except the page this
                                            // already is. An album's own rows do
                                            // not offer that album; an artist's
                                            // page does not offer that artist.
                                            val destinations = dev.lelonio.square.ui.components
                                                .trackMenuDestinations(track)
                                            if (destinations.offersAlbum &&
                                                (destinations.album?.uri ?: "") != playlist.uri &&
                                                playlist.kind != MainViewModel.DetailKind.ALBUM
                                            ) {
                                                add(
                                                    dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                                        label = goToAlbumLabel,
                                                        icon = PhosphorIcons.Regular.VinylRecord,
                                                    ) {
                                                        scope.launch {
                                                            val album = destinations.album
                                                                ?: viewModel.resolveTrack(track.uri)?.let {
                                                                    dev.lelonio.square.ui.components.trackMenuDestinations(it).album
                                                                }
                                                            if (album != null) {
                                                                openPlaylist(album)
                                                            } else {
                                                                android.widget.Toast.makeText(
                                                                    context, context.getString(R.string.album_not_found),
                                                                    android.widget.Toast.LENGTH_SHORT,
                                                                ).show()
                                                            }
                                                        }
                                                    },
                                                )
                                            }
                                            val artistsHere = destinations.artists.filter { it.uri != playlist.uri }
                                            artistsHere.forEach { credit ->
                                                add(
                                                    dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                                        label = if (destinations.artists.size == 1) goToArtistLabel
                                                        else context.getString(R.string.go_to_named_artist, credit.name),
                                                        icon = PhosphorIcons.Regular.User,
                                                    ) { openPlaylist(CatalogPlaylist(credit.uri!!, credit.name)) },
                                                )
                                            }
                                            // The only way to download one
                                            // song. Deliberately not the mark in
                                            // the row: a fourteen-pixel target
                                            // inside a list built to be scrolled
                                            // would start megabytes on a mis-tap.
                                            if (track.uri.startsWith("spotify:")) {
                                                // Whether this song is kept in
                                                // its own right. A track that is
                                                // only here because its playlist
                                                // is still shows the mark in the
                                                // row — it is on the phone — but
                                                // this entry is about pinning it
                                                // for itself, so it must not
                                                // offer to remove what another
                                                // owner is holding.
                                                val kept = downloadSingles.contains(track.uri)
                                                add(
                                                    dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                                        label = if (kept) removeDownloadLabel
                                                        else downloadLabel,
                                                        icon = if (kept) {
                                                            PhosphorIcons.Fill.ArrowCircleDown
                                                        } else {
                                                            PhosphorIcons.Regular.ArrowCircleDown
                                                        },
                                                    ) { viewModel.toggleTrackDownload(track) },
                                                )
                                            }
                                            add(
                                                dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                                    label = shareLabel,
                                                    icon = PhosphorIcons.Regular.LinkSimple,
                                                ) {
                                                    detailClipboard.setText(
                                                        AnnotatedString(track.openLink()),
                                                    )
                                                },
                                            )
                                            // Taking a track out goes through the
                                            // Spotify access point, so only a playlist
                                            // can offer it.
                                            if (playlist.kind == MainViewModel.DetailKind.PLAYLIST &&
                                                playlist.uri?.startsWith("spotify:playlist:") == true) {
                                                add(
                                                    dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                                        label = removeLabel,
                                                        icon = PhosphorIcons.Regular.Trash,
                                                        destructive = true,
                                                    ) { removeOccurrence() },
                                                )
                                            }
                                        }
                                    },
                                    onMenuAt = menuAt@{ bounds ->
                                        val uri = playlist.uri ?: return@menuAt
                                        // What the menu is allowed to offer, from
                                        // the page that knows: whose list this is,
                                        // and whether it is in the library at all.
                                        val target = CatalogPlaylist(
                                            uri = uri,
                                            name = playlist.name,
                                            artworkUrl = playlist.artworkUrl,
                                        )
                                        val editable = !uri.endsWith(":collection") &&
                                            playlist.mine != false
                                        val actions = buildList {
                                            if (playlist.collectionQueueTracks() != null) add(
                                                dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                                    label = queueCollectionLabel,
                                                    icon = PhosphorIcons.Regular.Queue,
                                                ) {
                                                    viewModel.enqueueReadyCollection(entry.id, onEnqueueAll)
                                                },
                                            )
                                            // L5 (Square 08efc670): the same
                                            // readiness as the queue above: the
                                            // whole list has arrived.
                                            playlist.collectionQueueTracks()?.let { tracks ->
                                                add(
                                                    dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                                        label = addAllLabel,
                                                        icon = PhosphorIcons.Regular.Plus,
                                                    ) {
                                                        if (viewModel.isCurrentPlaylistEntry(entry.id)) {
                                                            viewModel.openAddAllToPlaylist(tracks, addAllTitle, uri)
                                                        }
                                                    },
                                                )
                                            }
                                            add(
                                                dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                                    label = shareLabel,
                                                    icon = PhosphorIcons.Regular.Export,
                                                ) {
                                                    context.startActivity(
                                                        android.content.Intent.createChooser(
                                                            android.content.Intent(
                                                                android.content.Intent.ACTION_SEND,
                                                            )
                                                                .setType("text/plain")
                                                                .putExtra(
                                                                    android.content.Intent.EXTRA_TEXT,
                                                                    dev.lelonio.square.ui.library.openLinkOf(uri),
                                                                ),
                                                            null,
                                                        ),
                                                    )
                                                },
                                            )
                                            if (playlist.saved != false) add(
                                                dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                                    label = if (uri in pinnedPlaylists) unpinLabel else pinLabel,
                                                    icon = PhosphorIcons.Regular.PushPin,
                                                ) { viewModel.togglePinned(uri) },
                                            )
                                            if (editable) add(
                                                dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                                    label = renameLabel,
                                                    icon = PhosphorIcons.Regular.PencilSimple,
                                                ) { naming = NamingRequest(target) },
                                            )
                                            if (editable) add(
                                                dev.antigravity.fluidengine.ui.fluid.FluidContextAction(
                                                    label = deleteLabel,
                                                    icon = PhosphorIcons.Regular.Trash,
                                                    destructive = true,
                                                ) { deleting = target },
                                            )
                                        }
                                        if (actions.isNotEmpty()) {
                                            morphMenu.open(
                                                bounds,
                                                null,
                                                null,
                                                actions,
                                                // The capsule's own face, so
                                                // the last frame of the return
                                                // journey hands the pixel back
                                                // to something identical
                                                // instead of swapping one dots
                                                // icon for share-and-dots.
                                                content = { CapsuleFace() },
                                            )
                                        }
                                    },
                                    menuShown = { morphMenu.isOnScreen },
                                )
                            }
                        }

                    }
                    }
                }

                }

                // Out here for the same reason as the bars below: it refracts
                // `pageGlass`, so it cannot be drawn inside it.
                SessionExpiredNotice(
                    visible = webApi.expired && !webApi.connecting,
                    onReconnect = connectWebApi,
                    onDismiss = viewModel::dismissWebApiExpiry,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = statusBar + 8.dp),
                )

                // Outside the recorded layer, and that is structural rather than
                // stylistic: these refract `pageGlass`, and a pane drawn
                // inside the layer it samples recurses on the render thread
                // until the process dies.
                // Faded out *and* taken out: a transparent bar still swallows
                // the taps meant for the page underneath it.
                // The same material, on a shape that is not a capsule: the panel
                // is a pane the height of the page, and a capsule that tall is a
                // lozenge.
                val panelGlass = Modifier.glassSurface(
                    state = pageGlass,
                    // The pane changes height whenever a Canvas opens the slot
                    // inside it, and a capture is invalidated by its own
                    // geometry: left alone that is one photograph of the page
                    // per frame for half a second. A tenth of a second between
                    // captures is invisible under a blur this heavy, and the
                    // page beneath a panel is not a thing that moves fast.
                    resampleIntervalMillis = 100L,
                    tint = rememberPillMorphTint(),
                    shape = dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape(
                        dev.antigravity.fluidengine.ui.fluid.FluidRadius.Sheet,
                    ),
                    // A sheet, not a capsule.
                    //
                    // It wore the floating preset -- the one tuned for a
                    // navigation pill -- and at not quite four dp of frost a
                    // pane the height of the page let the home screen's grid of
                    // covers straight through. The panel had no background of
                    // its own: it had bright blotches where the carousels were,
                    // and nothing standing on it could read as a surface because
                    // there was no surface. Modal is the engine's answer for a
                    // pane that has to win an argument with a whole page, and
                    // the scale goes past its own because a wall of album art is
                    // the loudest page this app has. See PanelGlassBlurScale.
                    role = GlassRole.Modal,
                    optics = GlassDefaults.optics(GlassRole.Modal).copy(
                        blurScale = dev.lelonio.square.ui.player.PanelGlassBlurScale,
                    ),
                    exports = panelSurface,
                )

                if (chrome > 0.01f) Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        // Out from under the panel, on a window wide enough to
                        // have one. Read in measure, since the panel's width
                        // moves with a finger.
                        .layout { measurable, constraints ->
                            val end = if (showPanel) {
                                currentGeometry.value.widthPx(reach.value).roundToInt()
                            } else {
                                0
                            }
                            val placeable = measurable.measure(
                                constraints.copy(
                                    minWidth = (constraints.minWidth - end).coerceAtLeast(0),
                                    maxWidth = (constraints.maxWidth - end).coerceAtLeast(0),
                                ),
                            )
                            layout((placeable.width + end).coerceAtMost(constraints.maxWidth), placeable.height) {
                                placeable.place(0, 0)
                            }
                        }
                        // The bar is where you type now, so it has to be above
                        // the keyboard: the search field lived on the page until
                        // a moment ago, where the keyboard covering the bottom of
                        // the screen cost nothing.
                        .imePadding()
                        // Hidden as the player takes over, and out of the way
                        // before it covers it: a tab bar under a full-screen
                        // player still swallows the taps meant for the
                        // transport.
                        .graphicsLayer {
                            alpha = (1f - expand.value * 3f).coerceIn(0f, 1f) * chrome
                        }
                        .onSizeChanged { barHeight = with(density) { it.height.toDp() } },
                ) {
                    // The material comes from the settings now, provided once at
                    // the top of the app; what is still local here is which
                    // backdrop the bar's surfaces sample when they are not handed
                    // one, and that has to stay local — a pane drawn inside the
                    // layer it samples recurses on the render thread until the
                    // process dies.
                    // The bar paints its own glass now (engine 3.0): the panel,
                    // the band the pill sits in and the puck are one material,
                    // the engine's. Until 1.7.5 the app handed the bar a pane
                    // from its own glass renderer (tabBarContentModifier), which
                    // meant two recordings of the page for one bar. What the
                    // settings still say about it is the frost and the wash
                    // under the selected tab, which are the bar's own knobs.

                    // No pill while the panel is up: they are two ways of saying
                    // the same thing, and the window can only grow out of one of
                    // them.
                    val accessory: (@Composable androidx.compose.animation.SharedTransitionScope.(
                        Modifier,
                        androidx.compose.animation.AnimatedVisibilityScope,
                    ) -> Unit)? = if (playback.hasItem && !showPanel) {
                        { accessoryModifier, _ ->
                          Box(
                              Modifier
                                  .fillMaxWidth()
                                  // Cut, not faded: the picture carries on inside
                                  // the travelling surface, and a hand-over has
                                  // nothing to show.
                                  .graphicsLayer { alpha = if (pillHidden) 0f else 1f }
                                  // Measured HERE and not inside the pill: the pill
                                  // wraps its own content in a press-scale layer, and
                                  // bounds taken under that arrive four percent
                                  // larger in the very instant a finger presses to
                                  // open.
                                  .onGloballyPositioned { coordinates ->
                                      val bounds = coordinates.boundsInRoot()
                                      // Measured whether or not the pill is on
                                      // screen. Hidden it is still laid out, and
                                      // the one case that matters most is the app
                                      // coming back with the player already open:
                                      // refusing the measurement there leaves the
                                      // journey with no start and nothing draws at
                                      // all. Alpha does not move a node, and the
                                      // press-scale layer that would have moved it
                                      // is inside the pill, below this.
                                      if (bounds != pillBounds &&
                                          bounds.width > 0f && bounds.height > 0f
                                      ) {
                                          pillBounds = bounds
                                      }
                                  }
                                  .draggable(
                                      state = rememberDraggableState { delta ->
                                          scope.dragPlayerMorph(expand, delta, currentTravel.value.up)
                                      },
                                      orientation = androidx.compose.foundation.gestures.Orientation.Vertical,
                                      onDragStopped = { velocity ->
                                          scope.settlePlayerMorph(expand, velocity, currentTravel.value.up, haptics)
                                      },
                                  ),
                          ) {
                          dev.lelonio.square.ui.theme.ArtworkAccentTheme(seed = accent) {
                            FloatingMiniPlayer(
                                state = playback,
                                positionMs = positionMs,
                                playingOn = remote?.deviceName?.takeIf { it.isNotEmpty() },
                                // The vertical drag has moved out to the box
                                // around this one, so it survives the pill being
                                // cut and so the measurement and the gesture share
                                // a node. The pill's own detector locks to the
                                // horizontal after the touch slop, which is why a
                                // vertical pull never reached it in the first place.
                                modifier = accessoryModifier
                                    .fillMaxWidth(),
                                glass = true,
                                reactiveVisible = !pillHidden,
                                inline = tabBarScroll.isInline,
                                onClick = {
                                    scope.launch { expand.animateTo(1f, PlayerMorphSpec) }
                                },
                                onTogglePlay = {
                                    if (remote != null) {
                                        val playing = remote?.playing == true
                                        onRemote { id ->
                                            if (playing) RemoteConnect.pause(id)
                                            else RemoteConnect.play(id)
                                        }
                                    } else {
                                        player?.togglePlay()
                                    }
                                },
                                onNext = {
                                    viewModel.cancelRadio()
                                    if (remote != null) onRemote(RemoteConnect::next)
                                    else player?.seekToNextMediaItem()
                                },
                                onPrevious = {
                                    viewModel.cancelRadio()
                                    if (remote != null) onRemote(RemoteConnect::previous)
                                    else player?.seekToPreviousOrRestart()
                                },
                                onSeek = { positionMillis -> player?.seekTo(positionMillis) },
                            )
                          }
                          }
                        }
                    } else {
                        null
                    }

                    // Two tabs and a circle beside them: the capsule takes what
                    // is left of the row once the circle has its 80dp, and never
                    // more than the 88dp a tab is designed for. Without this the
                    // bar stretched to the screen and the tabs floated in it.
                    // Measured off the reference, at its own density: a tab is
                    // 88dp wide, the row is inset 16 while folded and 26 while
                    // open, and everything is spaced by 8. Two tabs make a
                    // narrower capsule than its three do, and the row centres
                    // itself — which is the point of measuring the parts rather
                    // than the whole.
                    val barMargin = if (tabBarScroll.isInline) 16.dp else 26.dp

                    // Searching opens the bar and keeps it open.
                    //
                    // The field is in the bar, so arriving at search with the bar
                    // already folded left the search page with nowhere to type
                    // and no sign that unfolding the bar was what you had to do.
                    // And once open it stays: it used to fold on the way down the
                    // results and come back on the way up, taking the field with
                    // it each time and bringing the keyboard back up on every
                    // scroll.
                    // And the same lock serves the setting: a bar told not to
                    // fold is a bar whose scrolling is not allowed to change it.
                    val barFolds by glassStore.barFolds.collectAsStateWithLifecycle()
                    // And while the player is on its way: the journey starts at
                    // the pill's measured rectangle, so a bar that folds
                    // mid-flight moves the very thing the window is growing out
                    // of.
                    // And on a window wide enough to carry the panel, where the
                    // bar has nothing to gain by folding: above that width the
                    // accessory is always null — what is playing is in the panel
                    // at the side — so the fold saves the height of a capsule and
                    // costs the labels under the tabs. Read from the width and
                    // not from `showPanel`, which carries `playback.hasItem` with
                    // it: tying the shape of the bar to that would fold it when
                    // the music stopped and unfold it when it started again.
                    val barStaysOpen = windowWidth >= dev.lelonio.square.ui.player.NowPlayingPanelMinWindow
                    LaunchedEffect(searching, barFolds, pillHidden, barStaysOpen) {
                        tabBarScroll.locked = searching || !barFolds || pillHidden || barStaysOpen
                        if (searching || !barFolds || barStaysOpen) tabBarScroll.expand()
                    }

                    FluidFloatingTabBar(
                        // Always the tab the page belongs to, search included.
                        //
                        // Naming the search circle here instead left the search
                        // bar with no tab beside it: the bar keeps one tab in
                        // search mode — the one you came from, so you can go
                        // back by tapping it — and it finds it by matching this
                        // key against the regular tabs. A key belonging to none
                        // of them matched nothing and the tab disappeared,
                        // leaving the back gesture as the only way out.
                        selectedTabKey = activeTab,
                        scrollConnection = tabBarScroll,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = barMargin)
                            .padding(bottom = navBar + 8.dp),
                        sizes = FluidFloatingTabBarDefaults.sizes(
                            tabBarContentPadding = PaddingValues(4.dp),
                            tabExpandedContentPadding = PaddingValues(vertical = 6.dp, horizontal = 6.dp),
                            tabInlineContentPadding = PaddingValues(8.dp),
                            // The reference's capsule is 272dp wide whatever
                            // is in it: three tabs at 88 there, two at 132
                            // here. Keeping the tab width instead would have
                            // made this app's bar visibly shorter than the one
                            // it is copying — and the accessory above it, which
                            // matches the row, shorter with it.
                            tabWidth = (272.dp - 8.dp) / 2,
                        ),
                        // The bar's own knobs, which are the ones the settings
                        // screen moves. Everything else about its glass is the
                        // engine's business now.
                        glass = FluidFloatingTabBarGlass(
                            blurRadius = glassConfig.blurRadius.dp,
                            puckColor = glassConfig.puckColor,
                            puckOpacity = glassConfig.puckOpacity,
                        ),
                        inlineAccessory = accessory,
                        expandedAccessory = accessory,
                        // The engine's record of the page, not the vendored one.
                        // The bar lives in the engine now, and a surface can only
                        // sample a layer the same stack recorded.
                        backdrop = pageGlass,
                        searchMode = searching,
                        searchBarContent = if (searching) {
                            { fieldModifier ->
                                BarSearchField(
                                    query = search.query,
                                    onQuery = viewModel::onSearchQuery,
                                    onSubmit = viewModel::retrySearch,
                                    modifier = fieldModifier,
                                )
                            }
                        } else {
                            null
                        },
                    ) {
                        tab(
                            key = Routes.HOME,
                            title = { Text(stringResource(R.string.home), fontSize = 10.sp) },
                            icon = {
                                Icon(
                                    if (activeTab == Routes.HOME) PhosphorIcons.Fill.House
                                    else PhosphorIcons.Regular.House,
                                    contentDescription = stringResource(R.string.home),
                                    modifier = Modifier.size(30.dp),
                                )
                            },
                            onClick = { navController.switchTab(Routes.HOME) },
                        )
                        tab(
                            key = Routes.LIBRARY,
                            title = { Text(stringResource(R.string.library), fontSize = 10.sp) },
                            icon = {
                                Icon(
                                    if (activeTab == Routes.LIBRARY) PhosphorIcons.Fill.MusicNotes
                                    else PhosphorIcons.Regular.MusicNotes,
                                    contentDescription = stringResource(R.string.library),
                                    modifier = Modifier.size(30.dp),
                                )
                            },
                            onClick = { navController.switchTab(Routes.LIBRARY) },
                        )
                        // Search is a standalone circle rather than a third tab,
                        // which is what lets it grow into the field: you go there
                        // to do something and come back, and the bar treats it as
                        // that kind of destination.
                        standaloneTab(
                            key = Routes.SEARCH,
                            icon = {
                                Icon(
                                    PhosphorIcons.Regular.MagnifyingGlass,
                                    contentDescription = stringResource(R.string.search),
                                    tint = Ink,
                                    modifier = Modifier.size(26.dp),
                                )
                            },
                            onClick = {
                                if (searching) navController.switchTab(Routes.HOME)
                                else navController.switchTab(Routes.SEARCH)
                            },
                        )
                    }
                }


                // What is playing, beside the page, on a window with room for it.

                //
                // The panel stands in for the pill, and stands in *exactly*: it
                // is the surface the window grows out of, it reports the same
                // rectangle, and it takes the same vertical drag. Everything in
                // PlayerMorph and NowPlayingSheet goes on working without
                // knowing which of the two it started from.
                // The transport's other three verbs, shared between the panel
                // and the window: one place that knows about Connect.
                val onSeekAction: (Long) -> Unit = { target ->
                    if (remote != null) {
                        onRemote { id -> RemoteConnect.seek(id, target) }
                    } else {
                        player?.seekTo(target)
                    }
                }
                val onToggleShuffleAction: () -> Unit = {
                    if (remote != null) {
                        val wanted = remote?.shuffle != true
                        onRemote { id -> RemoteConnect.setShuffle(id, wanted) }
                    } else if (dev.lelonio.square.playback.SoloistFront.active.value && player is androidx.media3.session.MediaController) {
                        // With Soloist: off -> shuffle -> Smart Shuffle -> off on a playlist (S7).
                        (player as androidx.media3.session.MediaController).sendCustomCommand(
                            androidx.media3.session.SessionCommand(
                                dev.lelonio.square.playback.soloist.SoloistContexts.SMART_SHUFFLE_COMMAND,
                                android.os.Bundle.EMPTY,
                            ),
                            android.os.Bundle.EMPTY,
                        )
                    } else {
                        player?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
                    }
                }
                val onCycleRepeatAction: () -> Unit = {
                    if (remote != null) {
                        val current = remote
                        // Off, all, one, off: the same cycle the local button
                        // walks.
                        val context = current?.repeatContext != true &&
                            current?.repeatTrack != true
                        val track = current?.repeatContext == true
                        onRemote { id -> RemoteConnect.setRepeat(id, context, track) }
                    } else {
                        player?.cycleRepeatMode()
                    }
                }

                // And the queue's three, shared the same way.
                val onPlayQueueItemAction: (Int) -> Unit = { index ->
                    viewModel.cancelRadio()
                    displayedQueue.select(index)
                }
                val onRemoveQueueItemAction: (Int) -> Unit = displayedQueue::remove
                val onMoveQueueItemAction: (Int, Int) -> Unit = displayedQueue::move

                // The panel's natural height at rest, for the run upwards:
                // that leg is half the difference between this and the box.
                // A plain array, written from layout and read by the detector.
                val panelMiniHeight = remember { floatArrayOf(0f) }

                if (showPanel && chrome > 0.01f) {
                    Box(
                        Modifier
                            .align(Alignment.CenterEnd)
                            // No width: the panel measures itself to its
                            // geometry and the number it is at.
                            .padding(top = statusBar + 12.dp, bottom = navBar + 12.dp)
                            .padding(end = 14.dp)
                            // Cut, not faded: the picture carries on inside the
                            // travelling surface, and a hand-over has nothing to
                            // show.
                            .graphicsLayer {
                                alpha = if (pillHidden) 0f else 1f
                            }
                            .then(if (pillHidden) Modifier.clearAndSetSemantics {} else Modifier)
                            // Measured HERE, outside the press-scale layer that
                            // lives inside the panel, for the reason the pill's
                            // own note gives: bounds taken under that layer
                            // arrive a few percent large in the very instant a
                            // finger presses to open.
                            .onGloballyPositioned { coordinates ->
                                val bounds = coordinates.boundsInRoot()
                                if (bounds != pillBounds &&
                                    bounds.width > 0f && bounds.height > 0f
                                ) {
                                    pillBounds = bounds
                                }
                                if (reach.value < 0.001f && bounds.height > 0f) {
                                    panelMiniHeight[0] = bounds.height
                                }
                            }
                            // Up, and left, and anything between the two.
                            //
                            // One detector and not two draggables: each of those
                            // waits for the slop on its own axis and the first to
                            // cross it consumes the gesture, so a pull made
                            // diagonally — which is what a hand actually does when
                            // the surface is at the side — lost one of its two
                            // components for the whole of the drag.
                            //
                            // The finger runs along one axis with four anchors on
                            // it — the panel's three sizes and the window — and
                            // each leg has its own length in pixels; see
                            // PanelGeometry. Upwards only counts on the first leg:
                            // past it the panel is already as tall as the page,
                            // and the lists in the extension need the vertical.
                            .pointerInput(Unit) {
                                val tracker = VelocityTracker()
                                // Which way this pull is going, decided once and
                                // then held. One axis and not both summed: the
                                // two runs are different lengths, so the drift
                                // every sideways gesture carries downwards
                                // counted against the journey harder than the
                                // sideways part counted for it, and past halfway
                                // the only way on was to start pulling up.
                                var sideways = false
                                var settled = false
                                var totalX = 0f
                                var totalY = 0f
                                var origin = 0f
                                val slop = viewConfiguration.touchSlop
                                fun units(along: Float): Float {
                                    val geometry = currentGeometry.value
                                    val leg = geometry.legPx(
                                        units = reach.value + expand.value,
                                        horizontal = sideways,
                                        miniHeight = panelMiniHeight[0],
                                        backwards = along < 0f,
                                    )
                                    return if (leg > 0f) along / leg else 0f
                                }
                                detectDragGestures(
                                    onDragStart = {
                                        tracker.resetTracking()
                                        sideways = false
                                        settled = false
                                        totalX = 0f
                                        totalY = 0f
                                        origin = currentGeometry.value
                                            .nearestAnchor(reach.value + expand.value)
                                        panelDragging.value = true
                                    },
                                    onDragCancel = {
                                        panelDragging.value = false
                                        scope.settlePanel(
                                            reach,
                                            expand,
                                            0f,
                                            currentGeometry.value.maxReach,
                                            origin,
                                            haptics,
                                        )
                                    },
                                    onDragEnd = {
                                        panelDragging.value = false
                                        val velocity = tracker.calculateVelocity()
                                        // Through the same projection the drag went
                                        // through, so the spring is handed the
                                        // journey's velocity and not the screen's.
                                        scope.settlePanel(
                                            reach,
                                            expand,
                                            units(if (sideways) -velocity.x else -velocity.y),
                                            currentGeometry.value.maxReach,
                                            origin,
                                            haptics,
                                        )
                                    },
                                ) { change, drag ->
                                    tracker.addPointerInputChange(change)
                                    change.consume()
                                    totalX += drag.x
                                    totalY += drag.y
                                    // Re-read until the pull has gone far enough
                                    // to mean something, then held: the first
                                    // delta after the system's own slop can be a
                                    // pixel of noise, and a gesture that keeps
                                    // changing its mind answers neither axis.
                                    if (!settled) {
                                        val ax = kotlin.math.abs(totalX)
                                        val ay = kotlin.math.abs(totalY)
                                        sideways = ax > ay
                                        settled = ax + ay >= slop
                                    }
                                    val du = units(if (sideways) -drag.x else -drag.y)
                                    if (du != 0f) {
                                        scope.dragPanelBy(
                                            reach,
                                            expand,
                                            du,
                                            currentGeometry.value.maxReach,
                                        )
                                    }
                                }
                            }
                            .then(panelGlass),
                    ) {
                        dev.lelonio.square.ui.theme.ArtworkAccentTheme(seed = accent) {
                            dev.lelonio.square.ui.player.NowPlayingPanel(
                                state = playback,
                                positionMs = positionMs,
                                playingOn = remote?.deviceName?.takeIf { it.isNotEmpty() },
                                interactive = !pillHidden,
                                // The clip, and the gate that keeps a second
                                // decoder from opening behind the player.
                                canvas = canvas,
                                canvasLive = panelCanvasLive,
                                // The same fetch the window reads: one request
                                // per track, two places it is shown.
                                lyrics = lyrics,
                                reach = reachState,
                                geometry = geometry,
                                // The words and the queue, live: the full
                                // player's own stage and list.
                                extension = {
                                    dev.lelonio.square.ui.player.PanelExtension(
                                        lyrics = lyrics,
                                        lyricsLoading = playback.mediaId != null &&
                                            lyricsFor != playback.mediaId,
                                        positionMs = positionMs,
                                        isPlaying = playback.isPlaying,
                                        onSeek = onSeekAction,
                                        queue = queue,
                                        onPlayQueueItem = onPlayQueueItemAction,
                                        onRemoveQueueItem = onRemoveQueueItemAction,
                                        onMoveQueueItem = onMoveQueueItemAction,
                                        interactive = !pillHidden && reach.value >= 2f,
                                    )
                                },
                                onSeek = onSeekAction,
                                onToggleShuffle = onToggleShuffleAction,
                                onCycleRepeat = onCycleRepeatAction,
                                onToggleWide = {
                                    scope.launch {
                                        reach.animateTo(
                                            if (reach.value > 1.5f) 1f else 2f,
                                            PlayerMorphSpec,
                                        )
                                    }
                                },
                                // The panel's own pane; see [panelSurface].
                                //
                                // Two answers were tried here before this one
                                // and both are worth keeping, because they are
                                // the two ways of getting it wrong. The page:
                                // the discs then refracted the carousels once
                                // through the pane and once through themselves,
                                // and over a row of bright covers they read as
                                // holes cut in the panel. The app's ground: calm
                                // at last, and flat -- a lens over a uniform
                                // wash has nothing to bend, so they came out as
                                // pale circles and stopped being glass.
                                //
                                // What is behind a disc in a panel is neither.
                                // It is the panel: the page already frosted, a
                                // surface with a gradient of its own, which is
                                // exactly what a lens wants and exactly what
                                // neither of the other two could be. The panel
                                // pairs it with its own clip, so a disc on a
                                // Canvas still bends the Canvas.
                                backdrop = panelSurface,
                                onClipRatio = { clipRatio = it },
                                onOpen = {
                                    scope.launch { expand.animateTo(1f, PlayerMorphSpec) }
                                },
                                onTogglePlay = {
                                    if (remote != null) {
                                        val playing = remote?.playing == true
                                        onRemote { id ->
                                            if (playing) RemoteConnect.pause(id)
                                            else RemoteConnect.play(id)
                                        }
                                    } else {
                                        player?.togglePlay()
                                    }
                                },
                                onNext = {
                                    viewModel.cancelRadio()
                                    if (remote != null) onRemote(RemoteConnect::next)
                                    else player?.seekToNextMediaItem()
                                },
                                onPrevious = {
                                    viewModel.cancelRadio()
                                    if (remote != null) onRemote(RemoteConnect::previous)
                                    else player?.seekToPreviousOrRestart()
                                },
                            )
                        }
                    }
                }

                if (playback.hasItem && chrome > 0.01f) {
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = chrome }
                        .then(if (pillHidden && (modalHost.isOnScreen || morphMenu.isOnScreen))
                            Modifier.glassBackdropSource(playerModalGlass) else Modifier)) {
                    // Dark while a Canvas is playing, whatever the phone is set to.
                    //
                    // A Canvas is a video, darkened for the controls to be legible on it, so the
                    // page standing on one is a dark page, and the light side has nothing to do
                    // there — near-black letters over a darkened clip, which is what it was.
                    // Turning the whole theme over rather than the ink alone is the difference
                    // between a side the app is already good at and a pile of corrections that each
                    // fix one symptom: a film asks the theme, a rim asks the ink, and half of them
                    // turning over looks worse than none of them.
                    //
                    // Not AMOLED, whatever the setting says. True black is a page with the light
                    // switched off; this one has a film of video playing on it, and a pane of glass
                    // built to stand on nothing looks like a hole cut in the clip.
                    //
                    // Declared here rather than in the slot that discovers it, because the window's
                    // floor has to turn over with its contents, and that is a different slot.
                    //
                    // Which means it is not forgotten on its own. This block outlives the open
                    // window by a long way — it is alive whenever anything is playing, collapsed
                    // pill included, since `chrome` only falls on the settings route — so the
                    // player closing has to be *said*, and PlayerScreen says it on the way out.
                    var canvasVisible by remember { mutableStateOf(false) }
                    val themeIsDark = dev.lelonio.square.ui.theme.rememberThemeIsDark()
                    val themeIsAmoled = dev.lelonio.square.ui.theme.rememberThemeIsAmoled()
                    val playerDark = canvasVisible || themeIsDark

                    // The expanded player's dark Canvas needs to give the bars back when it closes.
                    // With the player collapsed, the page theme owns the bars, including story covers.
                    if (canvasVisible) {
                        val hostView = androidx.compose.ui.platform.LocalView.current
                        DisposableEffect(hostView, themeIsDark) {
                            val controller = (hostView.context as? android.app.Activity)?.window
                                ?.takeIf { !hostView.isInEditMode }
                                ?.let {
                                    androidx.core.view.WindowCompat.getInsetsController(it, hostView)
                                }
                            controller?.isAppearanceLightStatusBars = false
                            controller?.isAppearanceLightNavigationBars = false
                            onDispose {
                                controller?.isAppearanceLightStatusBars = !themeIsDark
                                controller?.isAppearanceLightNavigationBars = !themeIsDark
                            }
                        }
                    }

                    NowPlayingSheet(
                        progress = expand,
                        backEnabled = i13PlayerBackEnabled,
                        pillBounds = pillBoundsState,
                        // The page it is leaving, which is what a window growing
                        // out of that page has to refract.
                        backdrop = pageGlass,
                        // The panel is a pane with corners; the pill is a capsule.
                        startCornerRadius = if (showPanel) {
                            dev.antigravity.fluidengine.ui.fluid.FluidRadius.Sheet
                        } else {
                            null
                        },
                        pillFace = {
                            dev.lelonio.square.ui.theme.ArtworkAccentTheme(seed = accent) {
                                // Whichever of the two the journey started from.
                                // The copy has to be the face of the surface that
                                // is travelling, or the first frame of the
                                // opening is a picture of something else.
                                if (showPanel) {
                                    // No clip and no backdrop, both on purpose:
                                    // this is a picture of the panel riding
                                    // inside a layer that is being scaled, where
                                    // a TextureView goes black and a pane of
                                    // glass drags the page it samples along with
                                    // it. See NowPlayingPanel.PanelGlass.
                                    dev.lelonio.square.ui.player.NowPlayingPanel(
                                        state = playback,
                                        positionMs = positionMs,
                                        playingOn = remote?.deviceName?.takeIf { it.isNotEmpty() },
                                        // Carried, where the clip and the
                                        // backdrop are not: see the parameter.
                                        lyrics = lyrics,
                                        reach = reachState,
                                        geometry = geometry,
                                        // A still of the words and the queue:
                                        // see PanelExtensionStill.
                                        extension = {
                                            dev.lelonio.square.ui.player.PanelExtensionStill(
                                                lyrics = lyrics,
                                                positionMs = positionMs,
                                                queue = queue,
                                            )
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                        interactive = false,
                                        onOpen = {},
                                        onTogglePlay = {},
                                        onNext = {},
                                        onPrevious = {},
                                    )
                                    return@ArtworkAccentTheme
                                }
                                // Inert on purpose. Three more gestures on the
                                // same axis as the one driving the journey is not
                                // a detail, and this copy is a picture rather than
                                // a control: the real pill is one frame away.
                                FloatingMiniPlayer(
                                    state = playback,
                                    positionMs = positionMs,
                                    playingOn = remote?.deviceName?.takeIf { it.isNotEmpty() },
                                    modifier = Modifier.fillMaxSize(),
                                    inline = tabBarScroll.isInline,
                                    interactive = false,
                                    onClick = {},
                                    onTogglePlay = {},
                                    onNext = {},
                                    onPrevious = {},
                                    onSeek = {},
                                )
                            }
                        },
                        // Inside the same flip as the content above it, and that is not a
                        // detail: this floor is opaque — near-black one way and paper the other —
                        // and it is what shows wherever the clip does not reach. Left on the app's
                        // own side it put a paper border round a player that had just gone dark.
                        background = {
                            SquareTheme(
                                seed = accent,
                                darkTheme = playerDark,
                                amoled = themeIsAmoled && !canvasVisible,
                            ) {
                                AppBackdrop(playback.artworkUrl, alive = playback.isPlaying)
                            }
                        },
                        expandedContent = {
                         SquareTheme(
                             seed = accent,
                             darkTheme = playerDark,
                             amoled = themeIsAmoled && !canvasVisible,
                         ) {
                          // The player is the largest glass surface in the app by
                          // a wide margin, so the settings' switch for it is the
                          // one that buys the most. Off leaves the film every
                          // pane falls back to, not a hole.
                          androidx.compose.runtime.CompositionLocalProvider(
                              dev.lelonio.square.ui.player.LocalGlassEnabled provides
                                  (glassConfig.playerEnabled &&
                                      dev.lelonio.square.ui.player.LocalGlassEnabled.current),
                          ) {
                            PlayerScreen(
                                airPods = airPodsHost.binding,
                                state = playerState,
                                keepScreenOn = keepPlayerScreenOn,
                                backEnabled = i13PlayerBackEnabled,
                                positionMs = positionMs,
                                onCanvasVisible = { canvasVisible = it },
                                videoFileId = videoFileId,
                                videoMode = spotifyVideoOn,
                                onToggleVideo = {
                                    // Handed to the service, which swaps what
                                    // the session is playing: the video carries
                                    // the song's own audio and answers the
                                    // transport controls. See SpotifyVideoMode.
                                    val at = player?.currentPosition ?: 0L
                                    val id = videoFileId
                                    if (spotifyVideoOn) {
                                        dev.lelonio.square.backend.spotify
                                            .SpotifyVideoMode.listen(at)
                                    } else if (id != null) {
                                        dev.lelonio.square.backend.spotify
                                            .SpotifyVideoMode.watch(id, at)
                                    }
                                },
                                onCollapse = { scope.launch { expand.animateTo(0f, PlayerMorphSpec) } },
                                onTogglePlay = {
                                    if (remote != null) {
                                        val playing = remote?.playing == true
                                        onRemote { id ->
                                            if (playing) RemoteConnect.pause(id)
                                            else RemoteConnect.play(id)
                                        }
                                    } else {
                                        player?.togglePlay()
                                    }
                                },
                                onNext = {
                                    viewModel.cancelRadio()
                                    if (remote != null) onRemote(RemoteConnect::next)
                                    // Skipping is about the song: a video has
                                    // nowhere of its own to go, and the queue
                                    // is held by the engine parked behind it.
                                    else if (spotifyVideoOn) {
                                        dev.lelonio.square.backend.spotify
                                            .SpotifyVideoMode.skip(forward = true)
                                    } else {
                                        player?.seekToNextMediaItem()
                                    }
                                },
                                onPrevious = {
                                    viewModel.cancelRadio()
                                    if (remote != null) onRemote(RemoteConnect::previous)
                                    else if (spotifyVideoOn) {
                                        dev.lelonio.square.backend.spotify
                                            .SpotifyVideoMode.skip(forward = false)
                                    } else {
                                        player?.seekToPreviousOrRestart()
                                    }
                                },
                                onSeek = onSeekAction,
                                onToggleShuffle = onToggleShuffleAction,
                                onCycleRepeat = onCycleRepeatAction,
                                queue = queue,
                                lyrics = lyrics,
                                // Loading until the answer in hand is this
                                // track's, which covers the wait before the
                                // fetch has even begun.
                                lyricsLoading = playback.mediaId != null &&
                                    lyricsFor != playback.mediaId,
                                credits = credits,
                                creditsLoading = creditsLoading,
                                onWantCredits = viewModel::loadCredits,
                                onWantArtist = viewModel::loadArtist,
                                onPlayQueueItem = onPlayQueueItemAction,
                                onRemoveQueueItem = onRemoveQueueItemAction,
                                onMoveQueueItem = onMoveQueueItemAction,
                                canvas = canvas,
                                devices = devices,
                                onAnotherDevice = remote != null,
                                alreadySaved = playback.mediaId != null &&
                                    playback.mediaId in inPlaylists,
                                inLikedSongs = playback.mediaId != null &&
                                    playback.mediaId in likedTracks,
                                // Spotify's own radio, and only where Spotify
                                // can answer: the station is a context on its
                                // access point and means nothing anywhere else.
                                onRadio = playback.mediaId
                                    ?.takeIf { it.startsWith("spotify:track:") }
                                    ?.let { uri ->
                                        {
                                            val capturedRemote = remote
                                            val capturedQueue = displayedQueue
                                            viewModel.startRadio(uri, selectionCurrent = {
                                                if (capturedRemote != null) {
                                                    dev.lelonio.square.data.RemoteConnect.elsewhereActive.value &&
                                                        dev.lelonio.square.data.RemoteConnect.playback.value?.let {
                                                            it.deviceId == capturedRemote.deviceId && it.uri == uri
                                                        } == true
                                                } else !dev.lelonio.square.data.RemoteConnect.elsewhereActive.value &&
                                                    capturedQueue.isCurrent() &&
                                                    capturedQueue.entries.firstOrNull { it.isCurrent }?.uri == uri
                                            }) { tracks ->
                                                playSelection(tracks, 0, null, false, radioLabel, 0L)
                                            }
                                            Unit
                                        }
                                    },
                                onOpenDevices = viewModel::openDevices,
                                connectAvailable = true,
                                onCloseDevices = viewModel::closeDevices,
                                ground = groundGlass,
                                onMorphDrag = { scope.dragPlayerMorph(expand, it, currentTravel.value.up) },
                                onMorphRelease = {
                                    scope.settlePlayerMorph(expand, it, currentTravel.value.up, haptics)
                                },
                                playerOpen = { expand.value >= 1f - MorphEpsilon },
                                artist = artistInfo,
                                artistLoading = artistLoading,
                                onRefreshDevices = viewModel::refreshDevices,
                                onSetDeviceVolume = viewModel::setDeviceVolume,
                                // The position goes with the request: a
                                // handover resumes where the listener was, and
                                // this is the only side that knows to the
                                // second.
                                onSelectDevice = {
                                    viewModel.transferPlayback(it, positionMs.value)
                                },
                                onContinueOnWatch = if (canHandoffToWatch) viewModel::continueOnWatch else null,
                                // The artist line and the line naming what is
                                // playing both open the page they name. The
                                // player has already folded itself away by the
                                // time this runs, so the page arrives in front.
                                onOpenUri = { uri, name ->
                                    openPlaylist(CatalogPlaylist(uri, name))
                                },
                                // L1 (Square 067fe5d5): the title opens the
                                // record; the catalogue is asked when the queue
                                // item came without its address (a queue put
                                // back after a restart, for one).
                                onOpenAlbum = { trackUri, albumUri ->
                                    scope.launch {
                                        val uri = albumUri ?: viewModel.resolveTrack(trackUri)?.albumUri
                                        if (uri != null) {
                                            if (albumUri == null && expand.value > 0f) expand.animateTo(0f, PlayerMorphSpec)
                                            openPlaylist(CatalogPlaylist(uri, ""))
                                        } else {
                                            android.widget.Toast.makeText(
                                                context, context.getString(R.string.album_not_found),
                                                android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    }
                                },
                                onAddToPlaylist = {
                                    viewModel.openAddToPlaylist(
                                        playback.mediaId,
                                        playback.title,
                                        asSheet = false,
                                    )
                                },
                                addToPlaylist = addToPlaylist,
                                onPickPlaylist = viewModel::addToPlaylist,
                                playlistEditAvailable = true,
                                onWatchVideo = null,
                                videoOn = spotifyVideoOn,
                                videoPlayer = player,
                                videoAttachKey = spotifyVideoGeneration,
                            )
                          }
                         }
                        },
                    )
                    }
                }

                }

                // Above the tab bar and the now-playing bar, which is the whole
                // reason it lives here instead of in the screen that asked for
                // it.
                var lastPlaylistMenu by remember { mutableStateOf<CatalogPlaylist?>(null) }
                LaunchedEffect(playlistMenu) { playlistMenu?.let { lastPlaylistMenu = it } }
                val shownPlaylist = playlistMenu ?: lastPlaylistMenu
                TrackSheet(
                    visible = playlistMenu != null,
                    title = shownPlaylist?.name.orEmpty(),
                    subtitle = stringResource(R.string.playlist),
                    artworkUrl = shownPlaylist?.artworkUrl,
                    onDismiss = { playlistMenu = null },
                ) {
                    if (shownPlaylist != null) {
                        // First action: this is the one that costs nothing and
                        // can be undone by pressing it again.
                        val isPinned = shownPlaylist.uri in pinnedPlaylists
                        // Pinning is about where a row sits in the library, so
                        // it is offered for what is in the library. A playlist
                        // you are only looking at has no row to move.
                        if (playlistMenuSaved) TrackSheetAction(
                            stringResource(if (isPinned) R.string.unpin else R.string.pin),
                            PhosphorIcons.Regular.PushPin,
                        ) {
                            viewModel.togglePinned(shownPlaylist.uri)
                            playlistMenu = null
                        }
                        // Liked Songs is Spotify's own list: it can be pinned
                        // like any other row, but there is no name to change
                        // and no way to delete it. Nor is anything editable on
                        // somebody else's playlist — Spotify has no request for
                        // "delete the list an editor made", and the app offering
                        // one meant offering a button whose only outcome was an
                        // error.
                        val editable = !shownPlaylist.uri.endsWith(":collection") &&
                            playlistMenuMine
                        if (editable) TrackSheetAction(
                            stringResource(R.string.rename),
                            PhosphorIcons.Regular.PencilSimple,
                        ) {
                            naming = NamingRequest(shownPlaylist)
                            playlistMenu = null
                        }
                        if (editable) TrackSheetAction(
                            stringResource(R.string.delete),
                            PhosphorIcons.Regular.Trash,
                            destructive = true,
                        ) {
                            // Asked rather than done: see ConfirmDialog.
                            deleting = shownPlaylist
                            playlistMenu = null
                        }
                    }
                }

                // A new release, offered in a sheet. Here and not at the top: the sheet is a modal
                // and opens in the host, which the root does not have yet.
                UpdatePrompt()

                // The engine's alert, in the modal host: real glass over the
                // page, and an exit that is seen after the question is gone.
                deleting?.let { target ->
                    dev.antigravity.fluidengine.ui.fluid.FluidAlert(
                        onDismissRequest = { deleting = null },
                        title = stringResource(R.string.delete_playlist_title),
                        message = stringResource(R.string.delete_playlist_message, target.name),
                        actions = listOf(
                            dev.antigravity.fluidengine.ui.fluid.FluidAlertAction(
                                stringResource(R.string.cancel),
                                { deleting = null },
                            ),
                            dev.antigravity.fluidengine.ui.fluid.FluidAlertAction(
                                stringResource(R.string.delete),
                                {
                                    viewModel.deletePlaylist(target.uri)
                                    deleting = null
                                },
                                dev.antigravity.fluidengine.ui.fluid.FluidAlertAction.Emphasis.Destructive,
                            ),
                        ),
                    )
                }

                dev.lelonio.square.ui.requests.I07RadioFeedback(
                    radioRequest, viewModel::cancelRadio,
                    Modifier.align(Alignment.TopCenter).padding(top = statusBar + 8.dp, start = 16.dp, end = 16.dp),
                )

                dev.lelonio.square.ui.playlist.PlaylistEditAlert(
                    playlistEditFeedback.firstOrNull(), viewModel::dismissPlaylistEditFeedback,
                )

                // The one tap in the app that can cost gigabytes. The albums
                // have already been resolved by the time this appears, so the
                // numbers in it are real rather than a guess.
                downloadRemoval?.let { asked ->
                    dev.antigravity.fluidengine.ui.fluid.FluidAlert(
                        onDismissRequest = { viewModel.dismissDownloadRemoval(asked) },
                        title = stringResource(R.string.download_removal_title),
                        message = stringResource(R.string.download_removal_message, asked.name),
                        actions = listOf(
                            dev.antigravity.fluidengine.ui.fluid.FluidAlertAction(
                                stringResource(R.string.cancel),
                                { viewModel.dismissDownloadRemoval(asked) },
                            ),
                            dev.antigravity.fluidengine.ui.fluid.FluidAlertAction(
                                stringResource(R.string.remove_download),
                                { viewModel.confirmDownloadRemoval(asked) },
                                dev.antigravity.fluidengine.ui.fluid.FluidAlertAction.Emphasis.Destructive,
                            ),
                        ),
                    )
                }
                legacyDownloadChoice?.let { choice ->
                    dev.lelonio.square.ui.downloads.LegacyDownloadsChoice(choice, legacyDownloadError,
                        viewModel::confirmLegacyDownloads, viewModel::dismissLegacyDownloads)
                }
                artistDownload?.let { asked ->
                    dev.antigravity.fluidengine.ui.fluid.FluidAlert(
                        onDismissRequest = viewModel::dismissArtistDownload,
                        title = stringResource(R.string.download),
                        message = pluralStringResource(
                            R.plurals.download_artist_confirm,
                            asked.tracks.size,
                            asked.tracks.size,
                            asked.name,
                            android.text.format.Formatter.formatShortFileSize(
                                context,
                                asked.estimate,
                            ),
                        ),
                        actions = listOf(
                            dev.antigravity.fluidengine.ui.fluid.FluidAlertAction(
                                stringResource(R.string.cancel),
                                viewModel::dismissArtistDownload,
                            ),
                            // Not red: a download costs room, not anything that
                            // cannot be had back.
                            dev.antigravity.fluidengine.ui.fluid.FluidAlertAction(
                                stringResource(R.string.download),
                                viewModel::confirmArtistDownload,
                                dev.antigravity.fluidengine.ui.fluid.FluidAlertAction.Emphasis.Preferred,
                            ),
                        ),
                    )
                }

                // The engine's prompt: one line of text, the button is the
                // validation, and Enter confirms.
                naming?.let { request ->
                    dev.antigravity.fluidengine.ui.fluid.FluidPromptAlert(
                        title = stringResource(
                            if (request.playlist == null) R.string.new_playlist else R.string.rename,
                        ),
                        initialValue = request.playlist?.name.orEmpty(),
                        confirmLabel = stringResource(
                            if (request.playlist == null) R.string.create else R.string.save,
                        ),
                        cancelLabel = stringResource(R.string.cancel),
                        onConfirm = { name ->
                            val playlist = request.playlist
                            if (playlist == null) {
                                viewModel.createPlaylist(name)
                            } else {
                                viewModel.renamePlaylist(playlist.uri, name)
                            }
                            naming = null
                        },
                        onDismissRequest = { naming = null },
                    )

                }

                // Held one beat longer than the state that opened it: the
                // sheet slides out over a couple of hundred milliseconds, and
                // reading the track straight off `trackMenu` emptied the title,
                // the artist and every action the instant it was dismissed —
                // the sheet was seen leaving with nothing in it.
                var lastMenu by remember { mutableStateOf<TrackMenuRequest?>(null) }
                LaunchedEffect(trackMenu) { trackMenu?.let { lastMenu = it } }
                val menu = trackMenu ?: lastMenu
                // L8: the day the record came out. A song from a search or the
                // home page usually comes without it (the gateway does not
                // say), so the catalogue is asked once the menu is open, and
                // the answer kept for the next time the same song's menu opens.
                val menuDates = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
                LaunchedEffect(trackMenu?.track?.uri) {
                    val track = trackMenu?.track ?: return@LaunchedEffect
                    if (track.releaseDate.isNotBlank() || track.uri in menuDates) return@LaunchedEffect
                    if (!track.uri.startsWith("spotify:track:")) return@LaunchedEffect
                    viewModel.resolveTrack(track.uri)?.releaseDate?.let { menuDates[track.uri] = it }
                }
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                TrackSheet(
                    visible = trackMenu != null,
                    title = menu?.track?.name.orEmpty(),
                    // L8 (Square 0975aabb): and when it came out, where the
                    // source says.
                    subtitle = dev.lelonio.square.ui.components.trackMenuSubtitle(
                        menu?.track?.artist.orEmpty(),
                        dev.lelonio.square.ui.library.releaseDateLabel(
                            menu?.track?.releaseDate?.ifBlank { null }
                                ?: menu?.track?.uri?.let { menuDates[it] }.orEmpty(),
                        ),
                    ),
                    artworkUrl = menu?.track?.artworkUrl,
                    onDismiss = { trackMenu = null },
                ) {
                    if (menu != null) {
                        TrackSheetAction(stringResource(R.string.play), PhosphorIcons.Fill.Play) {
                            trackMenu = null
                            playSelection(listOf(menu.track), 0, null, false, "", 0L)
                        }
                        TrackSheetAction(stringResource(R.string.add_to_queue), PhosphorIcons.Regular.Queue) {
                            trackMenu = null
                            onEnqueue(menu.track)
                        }
                        TrackSheetAction(stringResource(R.string.add_to_playlist), PhosphorIcons.Regular.Plus) {
                            trackMenu = null
                            viewModel.openAddToPlaylist(menu.track.uri, menu.track.name)
                        }
                        // L1 (Square 067fe5d5): the record the song is on, and
                        // each artist with a page. The player folds away first,
                        // so the page arrives in front of it.
                        val destinations = remember(menu.track) {
                            dev.lelonio.square.ui.components.trackMenuDestinations(menu.track)
                        }
                        if (destinations.offersAlbum) {
                            TrackSheetAction(stringResource(R.string.go_to_album), PhosphorIcons.Regular.VinylRecord) {
                                val track = menu.track
                                trackMenu = null
                                scope.launch {
                                    val album = destinations.album ?: viewModel.resolveTrack(track.uri)
                                        ?.let { dev.lelonio.square.ui.components.trackMenuDestinations(it).album }
                                    if (album != null) {
                                        if (expand.value > 0f) expand.animateTo(0f, PlayerMorphSpec)
                                        openPlaylist(album)
                                    } else {
                                        // The player stays as it was (L1).
                                        android.widget.Toast.makeText(
                                            context, context.getString(R.string.album_not_found),
                                            android.widget.Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                }
                            }
                        }
                        destinations.artists.forEach { credit ->
                            val label = if (destinations.artists.size == 1) {
                                stringResource(R.string.go_to_artist)
                            } else {
                                stringResource(R.string.go_to_named_artist, credit.name)
                            }
                            TrackSheetAction(label, PhosphorIcons.Regular.User) {
                                trackMenu = null
                                scope.launch {
                                    if (expand.value > 0f) expand.animateTo(0f, PlayerMorphSpec)
                                    openPlaylist(CatalogPlaylist(credit.uri!!, credit.name))
                                }
                            }
                        }
                        TrackSheetAction(stringResource(R.string.copy_link), PhosphorIcons.Regular.LinkSimple) {
                            trackMenu = null
                            clipboard.setText(AnnotatedString(menu.track.openLink()))
                        }
                        menu.removeFromHistory?.let { remove ->
                            TrackSheetAction(
                                stringResource(R.string.remove_from_recent_searches),
                                PhosphorIcons.Regular.Trash,
                            ) {
                                trackMenu = null
                                remove()
                            }
                        }
                        if (menu.removable) {
                            TrackSheetAction(
                                stringResource(R.string.remove_from_playlist),
                                PhosphorIcons.Regular.Trash,
                                destructive = true,
                            ) {
                                trackMenu = null
                                menu.removeOccurrence?.invoke()
                            }
                        }
                    }
                }

                FriendsPanel(
                    visible = friendsOpen,
                    friends = friends,
                    onOpenTrack = { friend ->
                        friendsOpen = false
                        sharedTrack = dev.lelonio.square.data.CatalogTrack(
                            uri = friend.trackUri,
                            name = friend.trackName,
                            artist = friend.artist,
                            artworkUrl = friend.artworkUrl,
                        )
                    },
                    onAddFriend = viewModel::addFriend,
                    addState = addFriendState,
                    onDismiss = {
                        friendsOpen = false
                        viewModel.clearAddFriend()
                    },
                )

                // A song that arrived by link. Held one beat past the dismissal
                // for the same reason the track sheet is: the card is still on
                // its way out, and reading the track off the state that closed
                // it would empty the cover and the title as it goes.
                var lastShared by remember { mutableStateOf<CatalogTrack?>(null) }
                LaunchedEffect(sharedTrack) { sharedTrack?.let { lastShared = it } }
                SharedTrackCard(
                    visible = sharedTrack != null,
                    track = sharedTrack ?: lastShared,
                    onPlay = {
                        val track = sharedTrack ?: return@SharedTrackCard
                        sharedTrack = null
                        playSelection(listOf(track), 0, null, false, "", 0L)
                    },
                    onAddToPlaylist = {
                        val track = sharedTrack ?: return@SharedTrackCard
                        sharedTrack = null
                        viewModel.openAddToPlaylist(track.uri, track.name)
                    },
                    onDismiss = { sharedTrack = null },
                )

                // Over everything, including the player: the same sheet is
                // opened from a track row in the library and from the plus in
                // the player, and it is one sheet with one state.
                val collectionBatch by viewModel.collectionBatch.collectAsStateWithLifecycle()
                AddToPlaylistSheet(
                    state = addToPlaylist,
                    onSelect = viewModel::addToPlaylist,
                    onDismiss = viewModel::closeAddToPlaylist,
                    // L5: the whole album or playlist on its way.
                    batch = collectionBatch,
                    onStopBatch = viewModel::stopCollectionBatch,
                    onResumeBatch = viewModel::resumeCollectionBatch,
                )

                // Above everything, bars and player included: until it is done
                // there is nothing underneath worth reaching, and on a fresh
                // install most of what is underneath does not work yet.
                // The engine's overlays: every declared modal, every lifted
                // context-menu row, and the menu a button becomes. In-root and
                // above the bars and the player — a pop-up a floating capsule
                // can sit on top of is not a modal — but under the onboarding,
                // which nothing may cover.
                dev.lelonio.square.ui.airpods.host.AirPodsHostQuick(airPodsHost) {
                    if (pillHidden) playerAirPodsSettings = true
                    else navController.navigate(Routes.AIRPODS)
                }
                dev.lelonio.square.ui.airpods.AirPodsPlayerSettingsOverlay(
                    visible = playerAirPodsSettings,
                    onDismiss = { playerAirPodsSettings = false },
                    ground = groundGlass,
                ) { close, backdrop ->
                    dev.lelonio.square.ui.airpods.host.AirPodsHostPage(
                        host = airPodsHost, padding = settingsPadding,
                        backdrop = backdrop, active = true, onBack = close,
                    )
                }
                dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost(
                    state = modalHost,
                    backdrop = if (pillHidden) playerModalGlass else pageGlass,
                )
                dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuHost(
                    state = morphMenu,
                    backdrop = if (pillHidden) playerModalGlass else pageGlass,
                )
                Box(
                    Modifier.matchParentSize().layout { measurable, constraints ->
                        // On wide windows the notice belongs to the page beside the player.
                        val panelWidth = if (showPanel && !pillHidden) {
                            currentGeometry.value.widthPx(reach.value).roundToInt()
                        } else {
                            0
                        }
                        val pageWidth = (constraints.maxWidth - panelWidth).coerceAtLeast(0)
                        val page = measurable.measure(constraints.copy(minWidth = pageWidth, maxWidth = pageWidth))
                        layout(constraints.maxWidth, page.height) { page.placeRelative(0, 0) }
                    },
                ) {
                    FluidNotificationHost(
                        state = notifications,
                        modifier = Modifier.align(Alignment.TopCenter),
                        backdrop = if (pillHidden) playerModalGlass else pageGlass,
                    )
                }

                // The guide asked for again from the settings closes on a back
                // from its first step. On a first launch it does not: there it
                // is the way in, and a back leaves the app as it always has.
                androidx.activity.compose.BackHandler(enabled = showTutorial && onboarded) {
                    showTutorial = false
                }
                if (showTutorial || !onboarded) {
                    AirPodsOnboardingAccess(
                        settings = { close ->
                            dev.lelonio.square.ui.airpods.host.AirPodsHostPage(
                                host = airPodsHost, padding = settingsPadding,
                                backdrop = groundGlass, active = true, onBack = close,
                            )
                        },
                    ) { openAirPods ->
                        OnboardingScreen(
                            state = state,
                            webApi = webApi,
                            onOpenAirPods = openAirPods,
                            onLogIn = logIn,
                            loginWaiting = loginWaiting,
                            onCancelLogIn = viewModel::cancelLogIn,
                            onCancelWebApi = viewModel::cancelWebApiSetup,
                            onClientIdChange = viewModel::onWebApiClientIdChange,
                            onConnectWebApi = connectWebApi,
                            language = language,
                            onLanguage = setLanguage,
                            onFinish = {
                                showTutorial = false
                                viewModel.setOnboarded(true)
                            },
                        )
                    }
                }
            }
        }
        }
    }
    }
}

/**
 * The blurred artwork every screen sits on.
 *
 * Blurred here rather than by the backdrop library: this is the *page*
 * background, not a glass pane, and it has to be soft even where no glass is
 * drawn over it. The scrim on top is what keeps text legible over a bright
 * cover — the palette is built for a dark page.
 */
@Composable
private fun AppBackdrop(artworkUrl: String?, alive: Boolean) {
    val light = dev.lelonio.square.ui.theme.LocalLightTheme.current
    Box(
        Modifier
            .fillMaxSize()
            // The floor under the cover. Near-black one way and paper the other:
            // it is what shows where the artwork does not reach, and a black
            // border round a light page is the one thing that would give the
            // whole arrangement away as a dark design wearing light colours.
            .background(dev.lelonio.square.ui.theme.pageFloor),
    ) {
        if (artworkUrl == null) {
            // Nothing playing yet: instead of a flat black page, the app's own
            // light comes from behind - a soft amethyst halo from above, where
            // the artwork's wash will stand once there is one.
            val halo = MaterialTheme.colorScheme.primary
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to halo.copy(alpha = 0.26f),
                            0.55f to halo.copy(alpha = 0.06f),
                            1f to Color.Transparent,
                        ),
                    ),
            )
        }

        if (artworkUrl != null) {
            // The wash that has finished arriving, and is therefore what the
            // next one has to come out of. Held apart from `artworkUrl` because
            // the hand-over is not instant: for the length of one fade there are
            // two covers on the page, the old one whole underneath and the new
            // one growing over it.
            var settled by remember { mutableStateOf<String?>(null) }
            // Whether the incoming cover has actually been decoded. Starting the
            // fade on the change of the *url* would fade into an empty layer and
            // then pop when the bitmap landed - the same mistake the Canvas was
            // making with its first frame, in a different corner of the app.
            var decoded by remember(artworkUrl) { mutableStateOf(false) }
            val fade = remember { Animatable(0f) }

            LaunchedEffect(artworkUrl, decoded) {
                if (artworkUrl == settled || !decoded) return@LaunchedEffect
                if (settled == null) {
                    // The first cover of the session has nothing to leave, so it
                    // has nothing to cross: it is simply there.
                    fade.snapTo(1f)
                } else {
                    fade.animateTo(1f, FluidMotion.crossFade(BACKDROP_FADE_MS))
                }
                settled = artworkUrl
                fade.snapTo(0f)
            }

            val drift = rememberBackdropDrift(alive)

            val leaving = settled
            if (leaving != null && leaving != artworkUrl) {
                BackdropCover(leaving, drift) { 1f }
            }
            BackdropCover(
                url = artworkUrl,
                drift = drift,
                onDecoded = { decoded = true },
                alpha = { if (artworkUrl == settled) 1f else fade.value },
            )
        }

        Box(
            Modifier
                .fillMaxSize()
                .background(
                    // The veil, and it is the same veil taken in two
                    // directions: down towards the floor, or up towards paper.
                    // It exists because a cover can be anything — the palette
                    // cannot be built for the page when the page is a photograph
                    // nobody chose — so the veil is what makes the ink a safe bet
                    // whatever is playing. Denser at the bottom on both sides,
                    // because that is where the bar and the pill have to stay
                    // legible.
                    Brush.verticalGradient(
                        *veilStops(light, dev.lelonio.square.ui.theme.LocalAmoledTheme.current),
                    ),
                ),
        )
    }
}

private val VeilDark = arrayOf(
    0f to Color.Black.copy(alpha = 0.45f),
    0.5f to Color.Black.copy(alpha = 0.60f),
    1f to Color.Black.copy(alpha = 0.78f),
)

/**
 * The dark veil, taken as far as it goes.
 *
 * On a panel where black is an unlit pixel, a cover left at three quarters is a bright rectangle in
 * a room that is otherwise off — and the point of the setting is that the screen goes dark. Not all
 * the way to opaque, though: a cover that cannot be seen at all is a page that has lost the one
 * thing telling you what is playing.
 */
private val VeilAmoled = arrayOf(
    0f to Color.Black.copy(alpha = 0.70f),
    0.5f to Color.Black.copy(alpha = 0.82f),
    1f to Color.Black.copy(alpha = 0.93f),
)

/**
 * Denser than its dark twin, and it has to be.
 *
 * Dark ink on a cover needs more of the cover taken away than light ink does:
 * the bright parts of a photograph are much brighter than a dark veil ever lets
 * them be, and it is the bright parts that swallow dark letters.
 */
private val VeilLight = arrayOf(
    0f to Color.White.copy(alpha = 0.62f),
    0.5f to Color.White.copy(alpha = 0.72f),
    1f to Color.White.copy(alpha = 0.84f),
)

private fun veilStops(light: Boolean, amoled: Boolean) = when {
    light -> VeilLight
    amoled -> VeilAmoled
    else -> VeilDark
}

/**
 * One blurred cover, drifting.
 *
 * Blurred at decode time rather than by `Modifier.blur`. That modifier is a
 * RenderEffect over the whole window, re-run whenever the layer changes - every
 * frame while the player expands, which is most of what made it stutter.
 * Stretching a 32px bitmap instead was free and looked it: bilinear upscaling
 * from that size shows square blocks, not a wash. This does the blur once per
 * cover, on a small bitmap, and Coil caches it.
 *
 * [alpha] is a lambda, not a value: read inside the layer block it costs a
 * redraw per frame of the crossfade instead of a recomposition of the page that
 * sits behind every screen in the app.
 */
@Composable
private fun BackdropCover(
    url: String,
    drift: BackdropDrift,
    onDecoded: () -> Unit = {},
    alpha: () -> Float,
) {
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current)
            .data(url)
            .size(BACKDROP_DECODE_PX)
            .transformations(BackdropBlur)
            .allowHardware(false)
            // Coil's own crossfade is the wrong clock: it starts when the
            // request finishes and knows nothing about the cover it is
            // replacing, so the two faded past each other and the page dipped
            // dark in the middle. One fade, driven here, between two layers that
            // are both already on screen.
            .crossfade(false)
            .build(),
        onSuccess = { onDecoded() },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                this.alpha = alpha()
                val zoom = drift.zoom()
                scaleX = zoom
                scaleY = zoom
                translationX = drift.x() * size.width
                translationY = drift.y() * size.height
            },
    )
}

/** The three phases of the drift, read at draw time. */
private class BackdropDrift(
    val zoom: () -> Float,
    val x: () -> Float,
    val y: () -> Float,
)

/**
 * The slow life of the page behind the music.
 *
 * Three phases with periods that do not divide into one another, so the wash
 * never visibly returns to a pose it has held before - a single cycle reads as
 * a loop within a minute of looking at it. The numbers are deliberately below
 * the threshold of noticing anything move: this is the difference between a
 * photograph and a room, not an effect.
 *
 * Still when the music is still. A backdrop that keeps breathing over a paused
 * player says the wrong thing, and it says it at sixty frames a second on a
 * screen the listener has put down.
 */
/**
 * The room the panel takes at the end of every page, given to the rows.
 *
 * A composable of its own so that the number is read *here* and nowhere
 * above: it moves with a finger on the panel, and the only things that should
 * wake with it are this provider and the rows that read the local.
 */
@Composable
private fun PageEndInsetHost(
    inset: State<Dp>,
    content: @Composable () -> Unit,
) {
    androidx.compose.runtime.CompositionLocalProvider(
        dev.lelonio.square.ui.theme.LocalPageEndInset provides inset.value,
        content = content,
    )
}

/** The step the page's end inset moves in; see PageEndInsetHost. */
private val PageEndInsetStep = 4.dp

private fun quantiseInset(value: Dp): Dp =
    (kotlin.math.round(value.value / PageEndInsetStep.value) * PageEndInsetStep.value).dp

/**
 * How much of the glass the panel keeps while it changes size: half the
 * lens, the whole film. See the panel's quality in SquareApp.
 */
private const val PanelTravelQuality = 0.5f

@Composable
private fun rememberBackdropDrift(alive: Boolean): BackdropDrift {
    val reducedMotion =
        dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy.current.reducedMotion
    if (!alive || reducedMotion) {
        // The pose the drift passes through, so that stopping and starting is
        // never a jump: the middle of every phase.
        return remember { BackdropDrift({ DRIFT_ZOOM }, { 0f }, { 0f }) }
    }
    val clock = rememberInfiniteTransition(label = "backdrop")
    val zoom by clock.animateFloat(
        initialValue = DRIFT_ZOOM - DRIFT_ZOOM_SWING,
        targetValue = DRIFT_ZOOM + DRIFT_ZOOM_SWING,
        animationSpec = infiniteRepeatable(
            tween(61_000, easing = LinearEasing),
            RepeatMode.Reverse,
        ),
        label = "zoom",
    )
    val x by clock.animateFloat(
        initialValue = -DRIFT_SHIFT,
        targetValue = DRIFT_SHIFT,
        animationSpec = infiniteRepeatable(
            tween(37_000, easing = LinearEasing),
            RepeatMode.Reverse,
        ),
        label = "x",
    )
    val y by clock.animateFloat(
        initialValue = DRIFT_SHIFT,
        targetValue = -DRIFT_SHIFT,
        animationSpec = infiniteRepeatable(
            tween(53_000, easing = LinearEasing),
            RepeatMode.Reverse,
        ),
        label = "y",
    )
    // Read through a step, so the wash asks for a redraw a few times a second
    // rather than sixty.
    //
    // The animation itself is untouched — same easings, same periods, same
    // reduced-motion behaviour. What changes is how often the value a reader
    // sees actually differs, and `derivedStateOf` only wakes its readers when
    // it does. That matters here more than anywhere else in the app: this is
    // the *backdrop*, so every glass surface over it — the bar, the tabs, every
    // chip and button — re-captured and re-blurred the screen on every one of
    // those sixty frames, for the whole time music was playing. Measured on the
    // phone it was most of a render thread, on every screen, whatever was on it.
    //
    // The step is chosen to be smaller than a pixel. The wash drifts about
    // 1.8% of the page over thirty-seven seconds, which is roughly one pixel a
    // second; a quarter-pixel quantum is four steps a second and cannot be
    // seen, least of all through the blur this is drawn under.
    val zoomStep by remember { derivedStateOf { quantise(zoom) } }
    val xStep by remember { derivedStateOf { quantise(x) } }
    val yStep by remember { derivedStateOf { quantise(y) } }
    return remember { BackdropDrift({ zoomStep }, { xStep }, { yStep }) }
}

/** A quarter of a pixel on a 1080-wide screen, as a fraction of the page. */
private const val DRIFT_STEP = 0.00025f

private fun quantise(value: Float): Float =
    kotlin.math.round(value / DRIFT_STEP) * DRIFT_STEP

/** How much larger than the page the wash is drawn, to have room to move in. */
private const val DRIFT_ZOOM = 1.10f
private const val DRIFT_ZOOM_SWING = 0.035f

/** How far it wanders, as a fraction of the page. Room, not travel. */
private const val DRIFT_SHIFT = 0.018f

/** How long one cover takes to become the next. */
private const val BACKDROP_FADE_MS = 900

/** Loads the playlist and shows it, from whichever tab asked. */
private fun NavHostController.openPlaylist(viewModel: MainViewModel, playlist: CatalogPlaylist) {
    pushPlaylist(playlist, viewModel.playlistAuthority(), viewModel::preparePlaylistNavigation)
}

/**
 * What the player says the track is coming from: "Playlist · Estate 2025".
 *
 * The kind first, because the name alone reads as a title and the two are worth
 * telling apart at a glance while a cover is filling the screen.
 */
@Composable
private fun MainViewModel.PlaylistState.sourceLabel(): String {
    val kindName = stringResource(kind.label)
    return if (name.isBlank()) kindName else "$kindName · $name"
}

/**
 * Switches tab without stacking destinations: the engine's one-stack recipe
 * (3.0.1).
 *
 * After the step the stack is the tab alone. A tab already on top does nothing
 * (the second tap belongs to the page); a tab under a page opened from it comes
 * back as it was, the page closing; anything else empties the stack and opens
 * the tab. No saved state, which is what this app had chosen on its own: with
 * `saveState`, leaving Home for a playlist saved [home, playlist] under Home and
 * tapping Home brought the playlist straight back. What a tab loses is its
 * scroll position, the right thing to lose when the tap means "take me there".
 */
private fun NavHostController.switchTab(route: String) = navigateToPeer(route)

private fun Player.togglePlay() {
    // playWhenReady, not isPlaying: a track that is still being fetched is not
    // playing, so asking isPlaying made every tap during a load another play —
    // the listener could tap five times and never stop it. This alternates from
    // the first tap, and the last one wins.
    if (playWhenReady) pause() else play()
}

/** off → all → one → off, the order every player uses. */
private fun Player.cycleRepeatMode() {
    repeatMode = when (repeatMode) {
        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
        else -> Player.REPEAT_MODE_OFF
    }
}

/**
 * The playing track as the last session left it, or null when there was none.
 *
 * The saved index points into the *current* order while the list is kept in the
 * pre-shuffle one, so the permutation has to be applied to find the track that
 * was actually playing.
 */
private fun savedPlaybackSeed(context: android.content.Context): PlaybackState? {
    val saved = dev.lelonio.square.data.PlaybackStore(context).load() ?: return null
    val position = saved.shuffleOrder?.getOrNull(saved.index) ?: saved.index
    val track = saved.tracks.getOrNull(position) ?: return null
    return PlaybackState(
        hasItem = true,
        mediaId = track.uri,
        title = track.name,
        artist = track.artist,
        artworkUrl = track.artworkUrl,
        durationMs = track.durationMs,
        // Not "paused": what it is doing is unknown until the controller
        // answers, and a play button that flips to pause a moment later reads
        // as the app having ignored a tap.
        isBuffering = true,
    )
}

/**
 * The search field, living in the bar.
 *
 * The circle the listener tapped grows into this, so it is focused as it
 * arrives: whoever pressed the magnifier wants to type. The cross clears the
 * field and appears only once there is something to clear.
 */
@Composable
private fun BarSearchField(
    query: String,
    onQuery: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Row(
        modifier.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            PhosphorIcons.Regular.MagnifyingGlass,
            contentDescription = null,
            tint = Ink.copy(alpha = 0.7f),
            modifier = Modifier.size(20.dp),
        )
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onSubmit() }),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(Ink),
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp)
                .focusRequester(focus),
            decorationBox = { field ->
                if (query.isEmpty()) {
                    Text(
                        stringResource(R.string.search_placeholder),
                        style = MaterialTheme.typography.bodyLarge,
                        color = Ink.copy(alpha = 0.5f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                field()
            },
        )
        if (query.isNotEmpty()) {
            Icon(
                PhosphorIcons.Fill.XCircle,
                contentDescription = stringResource(R.string.clear),
                tint = Ink.copy(alpha = 0.55f),
                modifier = Modifier
                    .size(22.dp)
                    .fluidPressable(onClick = { onQuery("") }, pressedScale = 0.9f),
            )
        }
    }
}

/**
 * Waits for the song to be playing before fetching what surrounds it.
 *
 * Everything the player shows around a track — the Canvas clip above all, which
 * is a video, plus the lyrics and the question of whether there is a music
 * video — is worth having and worth nothing at all until the song is audible.
 * Asked for the moment the track changes, they compete with the audio for the
 * same connection, and on a slow one that is the difference between a song
 * starting now and starting in three seconds.
 *
 * Bounded, because a track that never gets going must not hold them for ever:
 * after this, they are fetched anyway.
 */
private suspend fun awaitAudible(
    state: androidx.compose.runtime.State<dev.lelonio.square.ui.player.PlaybackState>,
    /** The track being waited for. Without it this waits for the wrong one. */
    uri: String?,
): Boolean = kotlinx.coroutines.withTimeoutOrNull(AUDIBLE_TIMEOUT_MS) {
    // Both halves matter, and the missing one was the uri.
    //
    // "Not buffering" is asked the instant the track changes, and at that
    // instant the answer is still about the track BEFORE — which was playing
    // perfectly well, so it is "no". The wait therefore returned immediately
    // and every extra this gates went out over the wire in the middle of the
    // new song's own load: the metadata, the key, the first blocks of audio.
    // On a good connection that is a slow start; on a poor one the song does
    // not start at all. Naming the track is what makes this a wait.
    snapshotFlow { state.value }.first { it.mediaId == uri && !it.isBuffering }
    true
} ?: false

/**
 * How long the stream keeps the radio to itself once the song is audible.
 *
 * Not a guess about the network: it is the difference between "a note has been
 * heard" and "there is enough of this song buffered to survive a video being
 * pulled down beside it".
 */
private const val CANVAS_SETTLE_MS = 1_500L

/** How many times a Canvas that could not be asked for is asked for again. */
private const val CANVAS_ATTEMPTS = 3

/** The first gap between those attempts; each one after waits a multiple more. */
private const val CANVAS_RETRY_MS = 2_000L

/** How long the extras wait for the song; see [awaitAudible]. */
private const val AUDIBLE_TIMEOUT_MS = 12_000L

/**
 * Independent of authentication; shares the AirPods binding, but owns the onboarding's UI portals.
 * The global hosts deliberately stay below onboarding. These hosts render AFTER the opaque page
 * host, so its alerts and context menus are visible and receive pointers, including with Product off.
 */
@Composable
internal fun AirPodsOnboardingAccess(
    settings: @Composable (close: () -> Unit) -> Unit,
    onboarding: @Composable (open: () -> Unit) -> Unit,
) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val modal = dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState()
    val menu = dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidMorphMenuState()
    val pageBackdrop = dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop()
    val controlBackdrop = dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop.current
        ?: dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop.current
    androidx.compose.runtime.CompositionLocalProvider(
        dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState provides modal,
        dev.antigravity.fluidengine.ui.fluidphysics.LocalFluidMorphMenuState provides menu,
        // Controls are inside the recording, so sample only the pre-existing ground.
        dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop provides controlBackdrop,
    ) {
        Box(Modifier.fillMaxSize()) {
            // Keep the barrier behind the pages, outside their semantics hierarchy:
            // a clickable ancestor would merge the pages' independent PaneTitle nodes.
            Box(Modifier.matchParentSize()
                .clickable(interactionSource = null, indication = null) {}
                .clearAndSetSemantics {})
            // Only the pages are recorded; the hosts must never sample their own pixels.
            dev.antigravity.fluidengine.ui.page.FluidPageHost(
                stack = if (open) listOf("onboarding", Routes.AIRPODS) else listOf("onboarding"),
                onBack = { open = false },
                modifier = Modifier.glassBackdropSource(pageBackdrop),
                pageColor = dev.lelonio.square.ui.theme.pageFloor,
            ) { page ->
                if (page == Routes.AIRPODS) settings { open = false }
                else onboarding { open = true }
            }
            // Registered after the page host: Back dismisses the innermost modal before popping.
            dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost(modal, pageBackdrop)
            dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuHost(menu, pageBackdrop)
        }
    }
}
