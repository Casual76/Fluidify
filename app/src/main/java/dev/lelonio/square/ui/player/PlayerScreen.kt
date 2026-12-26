package dev.lelonio.square.ui.player

import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.platform.testTag
import com.adamglin.phosphoricons.regular.TextAlignLeft
import com.adamglin.phosphoricons.regular.Info
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import androidx.compose.material3.Icon
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleAction
import dev.antigravity.fluidengine.ui.fluid.LocalFluidIconSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.runtime.Composable
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import coil.compose.AsyncImage
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.withContext
import dev.lelonio.square.backend.spotify.panelAt
import androidx.core.graphics.scale
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.lelonio.square.R
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.components.Artwork
import dev.lelonio.square.ui.components.RoundGlassButton
import dev.lelonio.square.ui.library.formatDuration
import dev.lelonio.square.ui.theme.softShadow
import com.adamglin.phosphoricons.regular.MonitorPlay
import com.adamglin.phosphoricons.regular.MusicNotes
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.Heart
import com.adamglin.phosphoricons.regular.Heart
import com.adamglin.phosphoricons.fill.Pause
import com.adamglin.phosphoricons.fill.MicrophoneStage
import com.adamglin.phosphoricons.fill.Play
import com.adamglin.phosphoricons.fill.SkipBack
import com.adamglin.phosphoricons.fill.SkipForward
import com.adamglin.phosphoricons.regular.CaretDown
import com.adamglin.phosphoricons.regular.Devices
import com.adamglin.phosphoricons.regular.Check
import com.adamglin.phosphoricons.regular.Queue
import com.adamglin.phosphoricons.regular.Broadcast
import com.adamglin.phosphoricons.regular.YoutubeLogo
import com.adamglin.phosphoricons.regular.Repeat
import com.adamglin.phosphoricons.regular.RepeatOnce
import com.adamglin.phosphoricons.regular.Shuffle
import kotlin.math.abs
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.onLongClick
import dev.lelonio.square.ui.components.BufferingRing
import dev.lelonio.square.ui.components.LensAwake
import com.adamglin.phosphoricons.regular.CaretLeft

/**
 * How much of the swipe the clip takes, when it stands in for the cover.
 *
 * Damped: the Canvas is the backdrop every piece of glass above it samples, and
 * moving it one to one drags the whole screen's refraction along with it.
 */
private const val CANVAS_SWIPE_FOLLOW = 0.35f

/**
 * How far a Canvas is darkened while playback is paused.
 *
 * Enough to be unmistakable, not so much that the clip stops being visible —
 * this is a paused picture, not a closed one.
 */
private const val PAUSED_DIM = 0.55f

/** The veil over a playing Canvas where there is least of it: across the middle. */
private const val CLIP_VEIL_THINNEST = 0.18f

/**
 * The player, as a liquid-glass prototype.
 *
 * This screen deliberately does not follow the monochrome paper look the rest of
 * the app uses — it is here to be judged on a device before deciding whether to
 * take the whole interface this way. The two are opposites: the paper design
 * builds hierarchy out of ink and soft shadow on an opaque page, and glass
 * builds it out of depth over something vivid. Glass over a near-white page has
 * nothing to refract and looks like grey panels, which is why the artwork comes
 * back here as a full-bleed backdrop.
 */
/** What occupies the middle of the player. */
/** How long each half of a change between the cover and a panel takes. */
private const val STAGE_FADE_MS = 180

/** And the whole of a change between the cover and a Canvas; see the use of it. */
private const val CLIP_FADE_MS = 460

/** How long a clip takes to come up over the page, and to go; the veil on it takes as long. */
private const val CLIP_ARRIVE_MS = 420
internal const val CLIP_LEAVE_MS = 500

/**
 * How long the stage stops re-recording itself after a panel changes.
 *
 * A little past [CLIP_FADE_MS], which is the longest of the animations a change
 * starts — the fade itself, the blur behind it and the dim over it all finish
 * inside this. See the use of it.
 */
private const val STAGE_SETTLE_NS = 520_000_000L

/** What stands where the cover stands, when it is not the cover. */
private enum class Stage { COVER, CANVAS, VIDEO }

@UnstableApi
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(
    state: PlaybackState,
    /** Read only inside the waveform, to keep position updates off the rest. */
    positionMs: State<Long>,
    onCollapse: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    /**
     * True while a Canvas is playing behind the controls.
     *
     * The caller turns the page dark on it; see the note at the call. A callback and not something
     * read from here because the thing that has to react to it is the theme, which *wraps* this.
     */
    onCanvasVisible: (Boolean) -> Unit = {},
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    queue: List<QueueEntry>,
    lyrics: dev.lelonio.square.data.Lyrics?,
    lyricsLoading: Boolean,
    /** Who made the track, for the credits panel; null until it is asked for. */
    credits: dev.lelonio.square.backend.spotify.SpotifyCredits.Credits?,
    creditsLoading: Boolean,
    /** Asked for when the credits panel is opened, and not before. */
    onWantCredits: (String?) -> Unit,
    /** Asked when the Info panel opens; the name is what to show while it loads. */
    onWantArtist: (String?, String) -> Unit,
    onPlayQueueItem: (Int) -> Unit,
    /** Drops one track out of the queue, by index. */
    onRemoveQueueItem: (Int) -> Unit,
    /** Moves a queued track to another place in the queue. */
    onMoveQueueItem: (from: Int, to: Int) -> Unit,
    /** The music video for this track, when the catalogue has one. */
    videoFileId: String? = null,
    /** Whether the listener has asked to watch rather than listen. */
    videoMode: Boolean = false,
    onToggleVideo: () -> Unit = {},
    /** The track's Canvas clip, or null when it has none. */
    canvas: dev.lelonio.square.data.CanvasClip?,
    /** See MiniPlayer: the cover is shared with the bar this screen grew out of. */
    /** The Spotify Connect device list, and what to do with it. */
    devices: dev.lelonio.square.ui.MainViewModel.DevicesState,
    onOpenDevices: () -> Unit,
    onCloseDevices: () -> Unit,
    /** Pixels of a collapse drag, positive downwards; see PlayerCollapseDrag. */
    onMorphDrag: (Float) -> Unit,
    /** Pixels per second when that drag is let go. */
    onMorphRelease: (Float) -> Unit,
    /** Whether the window is at its full size; read during the gesture. */
    playerOpen: () -> Boolean,
    /** The artwork wash on its own, under everything this screen draws. */
    ground: dev.antigravity.fluidengine.ui.fluid.GlassBackdropState,
    /** Who is playing, for the Info panel's first page. */
    artist: dev.lelonio.square.data.ArtistInfo?,
    artistLoading: Boolean,
    onRefreshDevices: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onSetDeviceVolume: (String, Int) -> Unit,
    /** "Continua sull'orologio", when a watch that can is in reach; null hides it. */
    onContinueOnWatch: (() -> Unit)? = null,
    /**
     * Opens the "add to playlist" sheet.
     *
     * The sheet itself is drawn by the app rather than by this screen: the track
     * rows in the library open the same one, and two copies would be two states
     * of one thing.
     */
    onAddToPlaylist: () -> Unit,
    /**
     * Puts the track in Liked Songs, at once (G2-24). Null where it cannot be
     * put there (a file of the phone): the heart then only opens the playlists.
     */
    onLike: (() -> Unit)? = null,
    /**
     * Opens an artist, a playlist or an album by uri, with a name to show while
     * it loads. The player closes itself first; see the two callers.
     */
    onOpenUri: (String, String) -> Unit = { _, _ -> },
    /**
     * L1 (Square 067fe5d5): the title opens the record the song is on. Given
     * the track and the album's address where the queue knows it; then the
     * player has already folded away. Without the address the caller asks the
     * catalogue, and folds the player only once there is a page to show.
     */
    onOpenAlbum: ((trackUri: String, albumUri: String?) -> Unit)? = null,
    /**
     * Whether this track is already in one of the account's playlists.
     *
     * Only ever true when it is known to be; see MainViewModel.inPlaylists. A
     * button that says "add" over a track that is already there is a small lie,
     * and the answer is cheap for anything the app has already read.
     */
    alreadySaved: Boolean = false,
    /**
     * Whether it is in Liked Songs, which is a different answer and a different
     * mark: a heart, the way every Spotify client says it.
     */
    inLikedSongs: Boolean = false,
    /** Starts a station from the current track; null where there is none. */
    onRadio: (() -> Unit)? = null,
    /** The playlist picker's state, shown in the panel rather than as a sheet. */
    addToPlaylist: MainViewModel.AddToPlaylistState,
    onPickPlaylist: (dev.lelonio.square.data.CatalogPlaylist) -> Unit,
    /** Over them, a playlist that does not exist yet; null where one cannot be made. */
    onCreatePlaylist: (() -> Unit)? = null,
    /** The panel with them is closed, whatever was still on its way. */
    onLeavePlaylists: () -> Unit = {},
    /**
     * False when the source has no writable playlists.
     *
     * Adding a track to a playlist goes through the Spotify Web API; on another
     * source the button could only open a picker that fails on every choice.
     */
    playlistEditAvailable: Boolean = true,
    /**
     * Turns the current track's video on or off, or null when it has none.
     *
     * The same track either way — the source reopens on the muxed stream, which
     * carries the picture along with the sound — so the queue, the position and
     * everything else stay as they were.
     */
    onWatchVideo: (() -> Unit)? = null,
    /** Showing the picture right now. */
    videoOn: Boolean = false,
    /** The player to hang the video surface off; null when there is no video. */
    videoPlayer: Player? = null,
    /** Changes when the session starts playing a new video; see VideoStage. */
    videoAttachKey: Any? = null,
    /**
     * False when the source is not Spotify.
     *
     * Connect is Spotify's own protocol for handing playback to another
     * speaker; on any other source the button would open a list that can only
     * ever be empty, so it is not drawn at all.
     */
    connectAvailable: Boolean = true,
    /** Whether the sound is coming out of another of the account's devices. */
    onAnotherDevice: Boolean = false,
    airPods: dev.lelonio.square.ui.airpods.AirPodsUiBinding? = null,
    /** The persisted opt-in; fullscreen/playing/lifecycle gates live in this player. */
    keepScreenOn: Boolean = false,
    /** False while a host overlay owns Back, including AirPods settings. */
    backEnabled: Boolean = true,
) {
    val motionPolicy = dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy.current
    I13PlayerScreenOn(keepScreenOn, state.isPlaying && !state.isBuffering, playerOpen)
    // The title and the artists that do not fit go by once: here, above everything the panels and a phone turned on
    // its side put together again.
    val openNow by rememberUpdatedState(playerOpen)
    val uncovered by rememberUpdatedState(backEnabled)
    val passes = remember { LinePasses { openNow() && uncovered } }
    // Font-scale changes recreate the Activity even when ordinary window resizes do not.
    var panel by rememberSaveable { mutableStateOf(PlayerPanel.NONE) }
    if (panel == PlayerPanel.ADD_TO_PLAYLIST) DisposableEffect(Unit) { onDispose { onLeavePlaylists() } }
    val queueScroll = androidx.compose.foundation.lazy.rememberLazyListState()
    val controlsScroll = rememberScrollState()
    val devicesScroll = rememberScrollState()
    val playlistsScroll = rememberScrollState()

    /** Bumped to open the karaoke control; see KaraokeDial. */
    var karaokeExpand by remember { androidx.compose.runtime.mutableIntStateOf(0) }



    // The one panel whose contents are fetched rather than already here, and
    // the one nobody opens for most songs. Asking on open keeps a request per
    // track from being made for a page most listeners never see.
    /**
     * Nothing on screen but the picture, the song's name and where it has got to.
     *
     * Not a "hide the controls" flag: the chrome leaves the composition
     * entirely. A bar faded to zero is still a bar, and it still swallows every
     * touch that lands on it — which over a full-screen picture is most of them.
     *
     * Reset by the player closing, because this is remembered inside a sheet
     * that leaves the composition with it: coming back to a player with no
     * controls, having forgotten how they were hidden, is the one way this can
     * be a trap.
     */
    var immersive by rememberSaveable { mutableStateOf(false) }

    // Inner content before immersion, and both before the sheet's collapse.
    I13PlayerBackHandler(panel, immersive, enabled = backEnabled,
        onClosePanel = { panel = PlayerPanel.NONE },
        onExitImmersive = { immersive = false })
    val closeDevices by rememberUpdatedState(onCloseDevices)
    DisposableEffect(panel == PlayerPanel.DEVICES) {
        val wasDevices = panel == PlayerPanel.DEVICES
        onDispose { if (wasDevices) closeDevices() }
    }

    // A panel and immersion are opposite requests: one asks for more on screen,
    // the other for less. Opening one has to end the other, or the panel would
    // open behind a screen with no way to see it.
    LaunchedEffect(panel) { if (panel != PlayerPanel.NONE) immersive = false }

    // The first credited artist, which is the one the title line leads with. A
    // track credited to three people has one page, not three: the page is about
    // who is playing, and that is the name at the front.
    //
    // Keyed on the artist and not on the track, and that is the whole of why the
    // page used to sit on the previous singer until the panel was closed and
    // opened again: the uri of a new track is published before its credits are,
    // so an effect watching the track ran once with no artist at all — and
    // nothing woke it when the names arrived a moment later.
    val leadArtist = state.artists.firstOrNull()
    LaunchedEffect(panel, leadArtist?.uri) {
        if (panel != PlayerPanel.INFO) return@LaunchedEffect
        // Nothing to ask about yet. Deliberately not a request to clear: the
        // gap between a track starting and its credits arriving is a fraction
        // of a second, and blanking the page for it makes every skip flash.
        val uri = leadArtist?.uri ?: return@LaunchedEffect
        onWantArtist(uri, leadArtist.name)
    }

    LaunchedEffect(panel, state.mediaId) {
        if (panel != PlayerPanel.INFO) return@LaunchedEffect
        onWantCredits(state.mediaId)
    }

    // How far the track-change swipe has been dragged, when the clip stands in
    // for the cover. Written from the gesture and read only inside a
    // graphicsLayer, so following the finger costs a redraw of one layer rather
    // than a recomposition of the player.
    // No Canvas behind a video.
    //
    // The Canvas is the loop that stands in for a picture when there is none;
    // with the video playing there is one, and two moving images arguing over
    // the same screen is what the official client does not do either.
    @Suppress("NAME_SHADOWING")
    val canvas = canvas?.takeIf { !videoOn }

    val canvasShift = remember { mutableFloatStateOf(0f) }

    // Whether the clip has put a frame on screen yet.
    //
    // A Canvas is known about — the URL arrives with the track — well before it
    // has decoded anything, and in between the surface is empty. Opening the
    // player onto that gap showed a blank middle where the cover belongs, so
    // the cover stays until this turns true and the clip fades in over it.
    // Reset per track: the next one starts from nothing again.
    var canvasReady by remember(canvas?.url) { mutableStateOf(false) }
    // How bright the clip is, for the glass that stands on it (FY-67): seen on its own frames for a film,
    // and for a still read as every cover's is.
    var clipTone by remember(canvas?.url) { mutableStateOf<dev.lelonio.square.ui.theme.PictureTone?>(null) }
    val stillTone by dev.lelonio.square.ui.theme.rememberArtworkTone(canvas?.takeIf { !it.isVideo }?.url)
    // `playerOpen` is handed over as it is: it reads the morph's open fraction, and read here it
    // recomposed this whole screen on every frame of opening and dragging the player.
    val audioLight = rememberAudioLight(state.isPlaying && !state.isBuffering && motionPolicy.allowDecorativeMotion, visible = playerOpen)
    val audioLit by remember { derivedStateOf { audioLight.value != null } }
    var lightCoverBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    var lightOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }

    // The Canvas gets a layer of its own so the glass over it refracts the clip
    // rather than the app's blurred artwork. It is combined with the app
    // backdrop rather than replacing it, because with no Canvas this layer is
    // empty and the panes would have nothing to sample.

    /**
     * What the engine's own glass refracts inside this screen.
     *
     * The app provides `LocalGlassBackdrop` at its root, and what it provides
     * there is the *page*: the artwork wash with the navigation host standing on
     * it. That is right for everything floating over a page and wrong for
     * everything inside this one — the player is a sheet drawn above the host,
     * so a control here refracting the page shows the home screen through it,
     * which is a picture that is not on this screen at all.
     *
     * So the stage records itself — the clip, the light, the veil, and nothing
     * of the chrome — and it is paired with the ground for the parts a Canvas
     * does not cover. An opaque image containing none of the controls that
     * sample it, which is the only kind this material can be built on.
     */
    val stageGlass = dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop()
    val playerGlass = dev.antigravity.fluidengine.ui.fluid
        .rememberCombinedGlassBackdrop(ground, stageGlass)

    /**
     * Held still while a panel is arriving or leaving.
     *
     * Every re-recording of the stage tells every pane above it that its source
     * changed, and this screen wears a dozen of them — the top bar, the title
     * capsule, five transport buttons, the switch, the dial. The aura drifts
     * continuously, so without this they all re-blur on every frame of the
     * change, on top of the words being composed and measured for the first
     * time. What it costs is a reflection that stops drifting for the length of
     * the fade, behind twenty-six dp of blur, which is nothing.
     *
     * A plain array and a wall clock, the pattern from `BackdropFreeze`: this is
     * read in the draw phase, where a snapshot read would register a dependency
     * and re-invalidate the very frame it is in. It also holds for the first
     * half-second the player is open, which is the opening animation and wants
     * the same thing.
     */
    val panelSettled = remember { longArrayOf(System.nanoTime()) }
    LaunchedEffect(panel) { panelSettled[0] = System.nanoTime() }
    val stageFrozen = remember {
        { System.nanoTime() - panelSettled[0] < STAGE_SETTLE_NS }
    }

    // Lyrics take over the middle of the screen rather than opening a panel at
    // the bottom, and the Canvas goes out of focus behind them: a clip is
    // motion, and reading over motion is the one thing that does not work. Blur
    // keeps it present as light and colour without competing for attention.
    // Any panel, not just the lyrics: they all sit in the middle of the screen
    // now, and reading a slider over a moving clip is no easier than reading a
    // lyric over one.
    //
    // Held as a State and read only inside the layer block below, never with
    // `by` here. Unwrapped at this level the radius is a composition read, so
    // every frame of those 320ms re-ran the whole of this function — the top
    // bar, the transport, the panels, the glass surfaces that then re-record
    // their captures — and the frames it cost landed exactly on the switch
    // between the cover and the words, which is where the stutter was.
    val panelOpen = panel != PlayerPanel.NONE

    // The page is one ground, as alive as its cover; with a panel over it a little less light, all of it, on the clock the
    // panel comes and goes by, see `stageFade` and [LivePage].
    val lampsPose = remember { floatArrayOf(0f) }
    val pageTone = dev.lelonio.square.ui.theme.LocalPageTone.current
    val pageCovered = animateFloatAsState(
        targetValue = if (panelOpen) 1f else 0f,
        animationSpec = FluidMotion.crossFade(if (panelOpen) STAGE_FADE_MS * 2 else CLIP_FADE_MS),
        label = "pageCovered",
    )
    val chromeThere = animateFloatAsState(
        targetValue = if (immersive) 0f else 1f,
        animationSpec = FluidMotion.crossFade(420),
        label = "chromeThere",
    )
    val canvasBlur = animateDpAsState(
        targetValue = if (panelOpen) 26.dp else 0.dp,
        animationSpec = FluidMotion.crossFade(320),
        label = "canvasBlur",
    )

    // The video's own light, sampled by the stage below and spread over the
    // whole screen from here — the way an ambient television lights the wall
    // behind it rather than just its own frame. Null whenever no video is
    // showing, which is what puts the ordinary backdrop back.
    var ambient by remember { mutableStateOf<AmbientEdges?>(null) }
    LaunchedEffect(videoOn) { if (!videoOn) ambient = null }

    val auraColors by dev.lelonio.square.ui.theme.rememberArtworkPalette(
        state.artworkUrl,
    )
    val lightBottom = animateFloatAsState(
        targetValue = if (canvasReady || videoOn || panel != PlayerPanel.NONE) 1f else 0f,
        animationSpec = FluidMotion.crossFade(420), label = "audioLightOrigin")
    // Crossed over at a track change like the aura's own colours, not switched in one frame.
    val lightColor = androidx.compose.animation.animateColorAsState(
        targetValue = auraColors.firstOrNull() ?: MaterialTheme.colorScheme.primary,
        animationSpec = FluidMotion.crossFade(700),
        label = "audioLightColor",
    )
    val lightContrast = animateFloatAsState(
        targetValue = if (canvasReady || videoOn) 1f else 0f,
        animationSpec = FluidMotion.crossFade(420), label = "audioLightContrast")

    val clipAlpha = animateFloatAsState(
        targetValue = if (canvasReady) 1f else 0f,
        animationSpec = FluidMotion.crossFade(CLIP_ARRIVE_MS),
        label = "clipAlpha",
    )
    val clipWhole by remember(canvas?.url) { derivedStateOf { canvasReady && clipAlpha.value >= 1f } }

    Box(Modifier.fillMaxSize()) {
        // Capture the rendered stage, including its blur and swipe transform.
        // glassBackdropSource records only modifiers AFTER it: putting it
        // inside graphicsLayer gave the glass its input before blur/transform.
        // Chrome stays in the sibling subtree below, outside this source.
        Box(Modifier.fillMaxSize().glassBackdropSource(stageGlass, stageFrozen)) {
        // The stand-in for a Canvas, for the tracks that have none, and only when it has been asked for.
        //
        // And until there is something else to look at, not until something else is expected (N-4): a Canvas is known
        // two seconds before its first frame, and the lights went out in one frame with nothing to take their place.
        // It is under the clip, and its lamps are taken away once the clip hides all of it.
        //
        // Beside what is blurred and pushed about, and not in it. There is nothing here a blur could do anything to,
        // and the layer that blurs is empty for the first frame of its life: at every panel that opened, one frame with
        // no page under it.
        LivePage(auraColors, pageTone, pageCovered, chromeThere, state.isPlaying, lampsPose, lamps = !clipWhole,
            // Nor with a video in the cover's place, which has a light of its own (T-2): they went round under it for nothing.
            suppress = { audioLit || videoOn })
        Box(
            Modifier
                .fillMaxSize()
                // One layer for both of the things that happen to the clip.
                .onGloballyPositioned { lightOrigin = it.localToRoot(androidx.compose.ui.geometry.Offset.Zero) }
                // The blur is spelled out as a render effect rather than left to
                // `Modifier.blur`, which takes its radius as an argument and so
                // reads the animation up in the composition; here it is read in
                // the layer block, where a change costs a redraw of one layer
                // and nothing else. Clamped edges and a clip are what
                // `Modifier.blur` does by default, and the look is its look.
                //
                // The clip also follows a track-change swipe, since with a
                // Canvas playing it is the only thing on screen the gesture
                // could be about. Damped, because the clip is the backdrop of
                // everything above it and moving it one to one drags the whole
                // screen's refraction with it.
                .graphicsLayer {
                    val radius = canvasBlur.value.toPx()
                    renderEffect = if (radius > 0.5f) {
                        BlurEffect(radius, radius, TileMode.Clamp)
                    } else {
                        null
                    }
                    clip = radius > 0.5f

                    val shift = canvasShift.floatValue
                    if (shift == 0f) return@graphicsLayer
                    translationX = shift * CANVAS_SWIPE_FOLLOW
                    val travel = (abs(shift) / size.width).coerceIn(0f, 1f)
                    val shrink = 1f - travel * 0.12f
                    scaleX = shrink
                    scaleY = shrink
                }
                // And it fades as it goes, by its drawing and not by the layer: see [asOnePicture].
                .fadedInTheDrawing { 1f - (abs(canvasShift.floatValue) / size.width).coerceIn(0f, 1f) * 0.5f },
        ) {
            // Inside the recorded layer, and that is the point: the glass above
            // samples this backdrop, so light drawn here is light the buttons
            // and the panels refract. Drawn outside it they sat on top of the
            // colour without ever picking any of it up.
            AmbientLight(ambient)


            // The clip is held at zero until its first frame, then faded up. Without
            // this its own surface appears the instant it decodes, which next
            // to a cover crossfading out reads as two separate events.
            //
            // And one that is sent away while it is still coming up goes from where it had got to (N-9): it went to
            // full first, for the length of one frame, under a veil that had only come half way.
            val clipReached = remember { floatArrayOf(1f) }

            // Only over a Canvas, and deliberately light. Clips are graded for
            // their own sake and some are near-white; this buys the controls
            // enough contrast without turning the video into a mood board. With
            // no Canvas there is nothing to darken — the app's backdrop is
            // already dimmed.
            //
            // It deepens on pause. A stilled clip is a frozen picture that looks
            // no different from a playing one held on a slow shot, so pausing
            // read as the video having stalled rather than as playback having
            // stopped. Dimming it says the same thing the picture cannot.
            // And only once there is a picture to darken. Drawn on `canvas`
            // alone, this painted 55% black over a clip that had not rendered
            // a single frame yet — which is the whole of why opening the player
            // on a paused track showed a black screen.
            //
            // And for as long as there is a picture to darken. Gone the instant the next song was known, it left
            // the last half second of a clip bare, five times as bright at the foot as it had been the frame
            // before, and twenty when paused (A-4). So it is laid on the picture and not on the screen: painted
            // atop of it, in one layer with it, it is as much there as the clip is, all the way in and out. The
            // music's light is in that layer too, and once the clip has gone comes out from under it.
            val clipShown = canvas != null && canvasReady
            val shadeAlpha = animateFloatAsState(
                targetValue = if (clipShown) 1f else 0f,
                animationSpec = if (clipShown) FluidMotion.crossFade(CLIP_ARRIVE_MS)
                    else androidx.compose.animation.core.tween(CLIP_ARRIVE_MS, delayMillis = CLIP_LEAVE_MS),
                label = "canvasShade",
            )
            // Darkened for a paused track and for an open panel alike. Both
            // are the same statement — the clip is not what you are looking
            // at right now — and the blur alone left a bright moving picture
            // behind a column of text.
            // Both of these are States read inside the draw lambda below
            // rather than unwrapped here: this veil sits inside the layer
            // the whole screen's glass samples, so a recomposition of it
            // is a re-record of that layer and a re-capture in every pane
            // above. Opening a panel starts both animations at once, which
            // is precisely when nothing else can afford it.
            val dim = animateFloatAsState(
                targetValue = if (state.isPlaying && !panelOpen) 0f else 1f,
                animationSpec = FluidMotion.crossFade(420),
                label = "canvasDim",
            )
            // The veil exists for the controls, so with the controls gone
            // most of it goes too. Not all: a name still has to be legible
            // over a near-white frame, and the little that is left is
            // exactly what carries it.
            val veil = animateFloatAsState(
                targetValue = if (immersive) IMMERSIVE_VEIL else 1f,
                animationSpec = FluidMotion.crossFade(420),
                label = "canvasVeil",
            )
            // And a clip that is white all over is a little darker at its two ends, as the page is; see [ClipVeilEnds]. Not
            // with a panel open: it is out of focus and dimmed by then, and the ink is enough.
            //
            // Of the one that is leaving as long as it is there: this goes with the clip, like the veil.
            val lastTone = remember { arrayOfNulls<dev.lelonio.square.ui.theme.PictureTone>(1) }
            if (canvas != null) lastTone[0] = if (canvas.isVideo) clipTone else stillTone
            val clipWhite = animateFloatAsState(
                targetValue = remember(lastTone[0]) { whiteAllOver(lastTone[0]) },
                animationSpec = FluidMotion.crossFade(CLIP_ARRIVE_MS), label = "canvasWhite",
            )
            val clipEnds = remember { veilOfTheEnds(Color.Black) }
            // Black on both sides, and this one does not turn over.
            //
            // It is the odd one out and it is worth saying why. Everywhere
            // else a wash over a picture exists to carry the page's ink, so
            // on paper it has to push towards paper — see pageWash. This one
            // is grading a video. A moving picture put behind controls gets
            // darkened, in every player there has ever been, because that is
            // what the eye reads as "this is behind something"; lightening
            // it washes the clip out and looks, in the one word that decided
            // it, unnatural.
            //
            // What follows the picture instead is the page: standing on a
            // clip this has just darkened, the player asks its caller for
            // the dark theme whatever the phone is set to, and the letters,
            // the films and the rims all turn over together. See the note
            // under `overCanvas` below.
            Box(
                Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val shade = shadeAlpha.value
                        val veiled = {
                            drawContent()
                            val much = veil.value * shade
                            if (much > 0f) drawRect(
                                brush = Brush.verticalGradient(
                                    listOf(
                                        Color.Black.copy(alpha = 0.28f * much),
                                        Color.Black.copy(alpha = CLIP_VEIL_THINNEST * much),
                                        Color.Black.copy(alpha = 0.52f * much),
                                    ),
                                ),
                                blendMode = androidx.compose.ui.graphics.BlendMode.SrcAtop,
                            )
                            val more = dim.value * PAUSED_DIM * much
                            if (more > 0f) drawRect(Color.Black, alpha = more, blendMode = androidx.compose.ui.graphics.BlendMode.SrcAtop)
                            val ends = ClipVeilEnds * clipWhite.value * chromeThere.value * (1f - pageCovered.value) * shade
                            if (ends > 0f) drawRect(clipEnds, alpha = ends, blendMode = androidx.compose.ui.graphics.BlendMode.SrcAtop)
                        }
                        // One picture only while something comes or goes: a clip that is all there has nothing under
                        // it to be kept apart from, and is spared a second full screen at every frame.
                        val whole = shade <= 0f || (canvas != null && canvasReady && clipAlpha.value >= 1f)
                        if (whole) veiled() else asOnePicture { veiled() }
                    },
            ) {
                PictureCrossfade(
                    targetState = canvas,
                    animationSpec = FluidMotion.crossFade(CLIP_LEAVE_MS),
                    label = "canvas",
                    modifier = Modifier
                        .fillMaxSize()
                        // A still comes up like a clip does: it is decoded like one, and
                        // without this it was simply there from one frame to the next.
                        .fadedInTheDrawing {
                            if (canvas != null) clipReached[0] = clipAlpha.value
                            clipReached[0]
                        },
                ) { clip ->
                    // The one on its way out is still here, and still speaks: what it says is not for the next (N-14).
                    val current = clip?.url == canvas?.url
                    when {
                        clip == null -> Unit

                        // The video only while the player is at rest.
                        //
                        // A TextureView inside a layer that is being scaled and
                        // faded — which is exactly what the closing animation does —
                        // goes black for the length of the travel: its surface is
                        // detached and re-attached around the layer change, and
                        // there is nothing to draw in between. Standing in the
                        // artwork for those few hundred milliseconds is invisible;
                        // a black rectangle sliding down the screen is not.
                        clip.isVideo && LocalGlassEnabled.current -> CanvasSurface(
                            url = clip.url,
                            isPlaying = state.isPlaying,
                            onFirstFrame = { if (current) canvasReady = true },
                            onTone = { if (current) clipTone = it },
                            modifier = Modifier.fillMaxSize(),
                        )

                        // Nothing at all, rather than the cover: what shows through
                        // is the app's own blurred artwork, which is the same
                        // picture out of focus and reads as the clip softening for a
                        // moment. Dropping a sharp cover in for the length of the
                        // animation was worse than the black rectangle it fixed.
                        clip.isVideo -> Unit

                        // A handful of canvases are stills rather than clips.
                        else -> AsyncImage(
                            model = clip.url,
                            onSuccess = { if (current) canvasReady = true },
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                AudioLightHalo(audioLight, color = { lightColor.value },
                    cover = {
                        if (lightCoverBounds == androidx.compose.ui.geometry.Rect.Zero) null
                        else lightCoverBounds.translate(-lightOrigin)
                    }, bottomMix = { lightBottom.value }, contrastColor = CanvasAudioLightColor, contrastMix = { lightContrast.value })
            }
        }
        }

        // Said out loud rather than fixed here, because what has to change is the *theme*.
        //
        // A Canvas is a video graded for its own sake and darkened for the controls' sake, so the
        // player standing on one is a dark page whatever the phone is set to. Turning the ink over
        // here and leaving everything else was the first attempt and it was worse than the problem:
        // white letters landed on a white film, because a film asks the theme and not the ink. Two
        // half-measures make a mess where one whole one is easy — the caller wraps this in the dark
        // theme, which is a side the whole app already knows how to look right on.
        //
        // Reported rather than decided, because the theme is applied a level up, where the cover's
        // accent is known: an accent is derived for the side it will be read on, and one worked out
        // for paper is not the one this page wants.
        val overCanvas = canvas != null && canvasReady
        // Inside both recorded backdrops; the controls refract this light instead of an overlay.
        // Halfway through the clip's own crossfade, and not at the start of it.
        //
        // A theme cannot dissolve — it is a set of tokens and it changes between one frame and the
        // next — so the only thing left to choose is *when*, and the answer is the instant the
        // picture underneath is least itself. At the midpoint the cover and the clip are each at
        // half, which is the one moment in the change where nothing on screen is definitely one
        // thing or the other, and the snap disappears into it. At either end it lands on a settled
        // picture and reads as a flash.
        val reportCanvas by rememberUpdatedState(onCanvasVisible)
        LaunchedEffect(overCanvas) {
            kotlinx.coroutines.delay(CLIP_FADE_MS / 2L)
            reportCanvas(overCanvas)
        }
        // Closing the player is also news, and nobody else is in a position to send it.
        //
        // This screen is composed only while the window is open, and leaving composition cancels
        // the effect above rather than running it — so a `true` sent on the way in was the last
        // word, and the page it had turned over stayed turned over behind the collapsed pill. It
        // showed up as white glyphs in the status bar of a light page, and as the next track
        // opening dark for a quarter of a second because it had never been told otherwise.
        DisposableEffect(Unit) { onDispose { reportCanvas(false) } }

        CompositionLocalProvider(
            LocalContentColor provides GlassInk,
            dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop provides playerGlass,
            // And the canvas twin, which was the half that got forgotten.
            //
            // `LocalGlassBackdrop` is what chrome floating *over* a page refracts;
            // `LocalFluidCanvasBackdrop` is what glass standing *inside* one refracts, and every
            // engine control prefers the second — see `GlassButton`. Re-providing only the first
            // left the transport buttons reading the app's root ground: the blurred sleeve of the
            // playing track under the *page's* veil, which on the light side is a near-white wash.
            // A control's film is a third of an alpha by design, so that wash came straight
            // through and the buttons sat on the player as pale discs with white glyphs on them,
            // while the capsule two inches above — drawn by the other renderer, with a film at a
            // half — had turned dark with the rest of the page. Only a part of the player changing
            // side is exactly what that looks like.
            //
            // Match the visible composition in both scopes. Without an opaque
            // Canvas the stage is transparent over ground; sampling stage alone
            // omitted that floor. An opaque Canvas naturally covers ground.
            // Both recordings exclude the player's chrome.
            dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop provides playerGlass,
            // The picture as the glass finds it: under the thinnest part of the clip's own veil.
            dev.lelonio.square.ui.theme.LocalPictureBehind provides
                (if (canvas?.isVideo == true) clipTone else stillTone)
                    ?.takeIf { canvas != null && canvasReady }
                    ?.under(Color.Black.copy(alpha = CLIP_VEIL_THINNEST)),
        ) {
            PlayerInks {
            val lamps = auraLamps(auraColors, pageTone)
            PlayerCollapseDrag(
                onDrag = onMorphDrag,
                onRelease = onMorphRelease,
                open = playerOpen,
                modifier = Modifier.fillMaxSize(),
            ) {
                BoxWithConstraints(
                    Modifier.fillMaxSize()
                        // The bars and the camera: on its side a phone has the hole at one end
                        // of the row, right where the cover or Play stand (G2-52).
                        .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)),
                ) {
                val arrangement = playerArrangement(
                    maxWidth, maxHeight, androidx.compose.ui.platform.LocalDensity.current.fontScale,
                )
                // Beside the cover there is a column for the controls; on a tablet the panels open in
                // it too, and on a phone on its side they take the cover's place, as they do upright.
                val sideControls = arrangement != PlayerArrangement.Stacked
                val twoPane = arrangement == PlayerArrangement.Beside
                val short = arrangement == PlayerArrangement.Short
                val tight = short && maxWidth < PlayerTightWidth
                val narrow = short && maxWidth < PlayerLargeDiscsWidth
                Column(
                    Modifier.align(Alignment.Center)
                        .then(Modifier.widthIn(max = if (sideControls) 1240.dp else 600.dp))
                        .fillMaxSize().padding(horizontal = if (tight) 12.dp else 20.dp),
                ) {
                    // Leaving, not vanishing.
                    //
                    // AnimatedVisibility keeps the chrome composed for exactly
                    // as long as it is on its way out and then removes it, which
                    // is the difference that matters: a bar held at alpha zero
                    // for ever still swallows every touch that lands on it, and
                    // over a full-screen picture that is most of them.
                    //
                    // Upwards for the bar and downwards for the transport,
                    // because each leaves by the edge it belongs to. The veil
                    // takes longer to lift than the controls take to go, so the
                    // picture opens *after* they have left rather than under
                    // them.
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !immersive,
                        enter = androidx.compose.animation.expandVertically(
                            animationSpec = FluidMotion.intSize(),
                            expandFrom = Alignment.Bottom,
                        ) + androidx.compose.animation.fadeIn(FluidMotion.fadeIn(CHROME_IN_MS)),
                        exit = androidx.compose.animation.shrinkVertically(
                            animationSpec = FluidMotion.intSize(),
                            shrinkTowards = Alignment.Bottom,
                        ) + androidx.compose.animation.fadeOut(FluidMotion.fadeOut(CHROME_FADE_MS)),
                    ) {
                        Box {
                        TopBar(
                            airPods = airPods,
                            panel = panel,
                            source = state.source,
                            onOpenSource = state.contextUri?.let { uri ->
                                {
                                    onCollapse()
                                    onOpenUri(uri, state.source.substringAfterLast("· ").trim())
                                }
                            },
                            onCollapse = onCollapse,
                            onOpenDevices = {
                                panel = if (panel == PlayerPanel.DEVICES) {
                                    PlayerPanel.NONE
                                } else {
                                    onOpenDevices()
                                    PlayerPanel.DEVICES
                                }
                            },
                            connectAvailable = connectAvailable,
                            onAnotherDevice = onAnotherDevice,
                            onWatchVideo = onWatchVideo,
                            videoOn = videoOn,
                            compact = short,
                            onClosePanel = { panel = PlayerPanel.NONE }.takeIf { tight && panel != PlayerPanel.NONE },
                        ) {
                            PlayerBadges {
                                panel = PlayerPanel.LYRICS
                                karaokeExpand++
                            }
                        }
                        }
                    }

                        val videoShown = videoOn && videoPlayer != null && LocalGlassEnabled.current
                        // On a tablet the cover has a side of its own and keeps it, beside a panel and
                        // over a Canvas alike; only a video, which stands in that same place, sends it
                        // away. A square behind a picture wider than it is tall stuck out of it above
                        // and below (G2-16).
                        val coverShowing = !videoShown && (twoPane ||
                            (panel == PlayerPanel.NONE && (canvas == null || !canvasReady)))
                        // One at a time, from one clock.
                        //
                        // Faded together, the cover and the panel are both half
                        // visible through the middle of the change: lyrics
                        // printed over a record sleeve, which reads as a mistake
                        // rather than as a transition. Two animations with the
                        // same duration and opposite delays were still two
                        // clocks, and they overlapped by however far apart they
                        // started. This is a single number: the first half of it
                        // takes the cover away, the second half brings the panel
                        // in, and neither half can begin before the other ends.
                        // Slower when the cover is handing over to a clip.
                        //
                        // With a panel it is a change the listener asked for and
                        // wants over with. A Canvas arriving is not: the clip
                        // fades up behind the glass over four hundred
                        // milliseconds, and a cover that left in a hundred and
                        // eighty made the two look like separate events instead
                        // of one dissolve.
                        val toClip = panel == PlayerPanel.NONE
                        val phase = animateFloatAsState(
                            targetValue = if (coverShowing) 0f else 1f,
                            animationSpec = FluidMotion.crossFade(if (toClip) CLIP_FADE_MS else STAGE_FADE_MS * 2),
                            label = "stageFade",
                        )
                        // The two halves of the clock, each read where it is
                        // used and not here.
                        //
                        // Unwrapped at this level they recomposed this whole
                        // column on every frame of the change — the cover, the
                        // panel arriving, the title capsule, the progress bar,
                        // the transport and the switch — which is a great deal
                        // of work to do in the same frames the lyrics are being
                        // composed and measured for the first time. In a layer
                        // block the same number costs one redraw.
                        //
                        // Only the question the composition genuinely turns on
                        // — is there any cover left to draw — stays up here,
                        // and derived so it fires twice a change rather than
                        // sixty times a second.
                        val coverPresent by remember(phase) {
                            derivedStateOf { phase.value < 0.5f }
                        }
                        // The second half of the clock, for whatever takes the cover's place.
                        val arriving: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {
                            alpha = ((phase.value - 0.5f) * 2f).coerceIn(0f, 1f)
                        }

                        AdaptivePlayerLayout(
                            twoPane = twoPane,
                            short = short,
                            tight = tight,
                            panelOpen = panel != PlayerPanel.NONE,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            media = {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (coverPresent) {
                                Box(
                                    Modifier.fillMaxSize()
                                        .graphicsLayer { alpha = (1f - phase.value * 2f).coerceIn(0f, 1f) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Cover(
                                        state,
                                        // Always as if nothing were open: the
                                        // cover shrinks towards the size it
                                        // takes beside a panel, and doing that
                                        // while it fades is two movements where
                                        // one was asked for. It is only ever
                                        // seen at full size now.
                                        PlayerPanel.NONE,
                                        onNext,
                                        onPrevious,
                                        { immersive = !immersive },
                                        { immersive = false }.takeIf { immersive },
                                        onBounds = { lightCoverBounds = it },
                                    )
                                }
                            }

                            }
                            },
                            stage = {
                        AnimatedContent(
                            targetState = when {
                                // One place for the two of them, except on a tablet: the panel has it.
                                !twoPane && panel != PlayerPanel.NONE -> Stage.COVER
                                // Not while the player is travelling: a
                                // TextureView inside a layer being scaled
                                // and faded loses its surface for the length
                                // of the animation and leaves a black
                                // rectangle sliding down the screen. The
                                // cover stands in for those few hundred
                                // milliseconds — the same trick the Canvas
                                // above uses, and for the same reason.
                                videoShown -> Stage.VIDEO
                                canvas == null || !canvasReady -> Stage.COVER
                                else -> Stage.CANVAS
                            },
                            transitionSpec = {
                                fadeIn(FluidMotion.fadeIn(STAGE_FADE_MS)) togetherWith
                                    fadeOut(FluidMotion.fadeOut(STAGE_FADE_MS)) using null
                            },
                            label = "stage",
                            modifier = Modifier.fillMaxSize().graphicsLayer(arriving),
                        ) { stage ->
                            when (stage) {
                                // Empty: the cover under this AnimatedContent
                                // is what fills the slot.
                                Stage.COVER -> Box(Modifier.fillMaxSize())

                                Stage.VIDEO -> Box(
                                    Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    // Nullable even in this stage: the crossfade
                                    // keeps drawing the one it is leaving, and
                                    // the controller it holds is gone the moment
                                    // the activity stops.
                                    videoPlayer?.let {
                                        VideoStage(
                                            it,
                                            videoAttachKey,
                                            protectedContent = videoMode,
                                        ) { ambient = it }
                                    }
                                }

                                // The clip is the picture, and it is drawn
                                // behind everything: this slot only has to keep
                                // the space.
                                // With a clip playing there is no cover to
                                // swipe, and the track-change gesture went with
                                // it. The slot keeps the same drag handler over
                                // the clip — nothing moves, because the clip is
                                // drawn behind this and is not ours to shift,
                                // but the swipe still changes track.
                                Stage.CANVAS -> CoverGestures(
                                    onNext = onNext,
                                    onPrevious = onPrevious,
                                    canGoNext = state.hasNext,
                                    canGoPrevious = state.canGoPrevious,
                                    followFinger = false,
                                    onDrag = { canvasShift.floatValue = it },
                                    onTap = { immersive = !immersive },
                                    onPullDown = { immersive = false }
                                        .takeIf { immersive },
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    Box(Modifier.fillMaxSize())
                                }
                            }
                        }
                            },
                            detail = {
                        AnimatedContent(
                            targetState = panel,
                            // Spelled out rather than left to Crossfade.
                            //
                            // Crossfade dropped the cover the instant a panel
                            // opened — the log had it leaving the composition in
                            // the same millisecond the lyrics arrived, while the
                            // panels dissolved into each other perfectly. Said
                            // this way, both halves of the change are named and
                            // both are given the same time.
                            // Between one panel and another, where no cover
                            // is involved, this is the whole animation. Going to
                            // or from the cover it is held at nothing until its
                            // turn; see the second half of the clock below.
                            transitionSpec = {
                                fadeIn(FluidMotion.fadeIn(STAGE_FADE_MS)) togetherWith
                                    fadeOut(FluidMotion.fadeOut(STAGE_FADE_MS)) using null
                            },
                            label = "panel",
                            modifier = Modifier.fillMaxSize()
                                // In its own column on a tablet, with nobody to wait for.
                                .then(if (twoPane) Modifier else Modifier.graphicsLayer(arriving)),
                        ) { shown ->
                            when (shown) {
                                PlayerPanel.NONE -> Box(Modifier.fillMaxSize())

                                PlayerPanel.LYRICS -> LyricsStage(
                                    lyrics = lyrics,
                                    loading = lyricsLoading,
                                    positionMs = positionMs,
                                    isPlaying = state.isPlaying,
                                    onSeek = onSeek,
                                    expandSignal = karaokeExpand,
                                    controlsAbove = twoPane,
                                )

                                // Effects and the queue share the lyrics' space
                                // rather than opening a sheet under the
                                // controls. A panel that pushed the transport
                                // around every time it opened was the reason
                                // this screen never sat still.
                                PlayerPanel.INFO -> InfoPanel(
                                    artist = artist,
                                    artistLoading = artistLoading,
                                    credits = credits,
                                    creditsLoading = creditsLoading,
                                    modifier = Modifier.fillMaxSize(),
                                )

                                PlayerPanel.QUEUE -> Box(Modifier.fillMaxSize()) {
                                    QueueList(
                                        queue = queue,
                                        playing = state.isPlaying,
                                        onPlay = onPlayQueueItem,
                                        onRemove = onRemoveQueueItem,
                                        onMove = onMoveQueueItem,
                                        listState = queueScroll,
                                    )
                                }

                                PlayerPanel.DEVICES -> Box(
                                    Modifier
                                        .fillMaxSize()
                                        .verticalScroll(devicesScroll),
                                ) {
                                    DeviceList(
                                        state = devices,
                                        onSelect = onSelectDevice,
                                        onRefresh = onRefreshDevices,
                                        onSetVolume = onSetDeviceVolume,
                                        onContinueOnWatch = onContinueOnWatch,
                                    )
                                }

                                PlayerPanel.ADD_TO_PLAYLIST -> Box(
                                    Modifier
                                        .fillMaxSize()
                                        .verticalScroll(playlistsScroll),
                                ) {
                                    PlaylistPicker(
                                        state = addToPlaylist,
                                        onSelect = onPickPlaylist,
                                        // The bar above already says it.
                                        titled = false,
                                        onCreate = onCreatePlaylist,
                                    )
                                }
                            }
                        }
                            },
                            controls = {
                        if (sideControls) WordsGround(lamps) {
                            TabletPlayerControls(
                                compact = short,
                                tight = tight,
                                narrow = narrow,
                                state = state, passes = passes, positionMs = positionMs, panel = panel,
                                onSelectPanel = { panel = it }, controlsScroll = controlsScroll,
                                lyrics = lyrics, lyricsLoading = lyricsLoading, immersive = immersive,
                                onPicture = { canvas != null },
                                onOpenArtist = { uri, name -> onCollapse(); onOpenUri(uri, name) },
                                onOpenAlbum = albumOpener(state, onCollapse, onOpenAlbum),
                                onTogglePlay = onTogglePlay, onNext = onNext, onPrevious = onPrevious,
                                onSeek = onSeek, onToggleShuffle = onToggleShuffle, onCycleRepeat = onCycleRepeat,
                                onRadio = onRadio, playlistEditAvailable = playlistEditAvailable,
                                inLikedSongs = inLikedSongs, alreadySaved = alreadySaved,
                                onAddToPlaylist = onAddToPlaylist, onLike = onLike,
                                videoAvailable = videoFileId != null, videoMode = videoMode, onToggleVideo = onToggleVideo,
                            )
                        } else {
                        Column(
                            Modifier.fillMaxWidth().verticalScroll(controlsScroll),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {

                        Spacer(Modifier.height(20.dp))

                        // Only for the few tracks that have a video, and above
                        // the title because that is where the official client
                        // puts it: it is a choice about this song, not about
                        // the app.
                        // Faded and grown in, not dropped in.
                        //
                        // Whether a track has a video is answered a moment
                        // after it starts, so this button arrives while the
                        // listener is already looking at the screen. Appearing
                        // in one frame reads as a glitch; arriving reads as an
                        // answer.
                        androidx.compose.animation.AnimatedVisibility(
                            // Chrome as much as the transport is, so it leaves
                            // with it: the immersive screen is the picture, the
                            // song's name and where it has got to, and an offer
                            // to watch something else is none of those.
                            visible = videoFileId != null && !immersive,
                            enter = fadeIn(FluidMotion.fadeIn(260)) + scaleIn(FluidMotion.standard(), initialScale = 0.9f) +
                                expandVertically(FluidMotion.intSize()),
                            exit = fadeOut(FluidMotion.fadeOut(180)) + scaleOut(FluidMotion.standard(), targetScale = 0.92f) +
                                shrinkVertically(FluidMotion.intSize()),
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        ) {
                            WordsGround(lamps) {
                            PlayerPane(
                                onPicture = { canvas != null },
                                shape = dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape,
                                // The gap to the title lives here rather than
                                // in a spacer beside it: what a visibility
                                // block holds is stacked in a box, so a spacer
                                // next to the button sat *on* it and the button
                                // ended up against the title.
                                modifier = Modifier
                                    .padding(bottom = 14.dp)
                                    .fluidPressable(onClick = onToggleVideo),
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    // The icon says what the button leads to,
                                    // like the words beside it: a screen while
                                    // listening, a note while watching.
                                    Icon(
                                        if (videoMode) PhosphorIcons.Regular.MusicNotes
                                        else PhosphorIcons.Regular.MonitorPlay,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .padding(end = 8.dp)
                                            .size(18.dp),
                                    )
                                    Text(
                                        stringResource(
                                            if (videoMode) R.string.switch_to_audio
                                            else R.string.switch_to_video,
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                            }
                        }

                        // The line being sung, above the name of the song it
                        // comes from — where the official client puts it, and
                        // for the same reason: the words are what a listener is
                        // following, and the panel holding all of them is a
                        // screen away.
                        WordsGround(lamps) { SungLineCapsule(
                            lyrics = lyrics,
                            positionMs = positionMs,
                            isPlaying = state.isPlaying,
                            // Only while the record is what one is looking at
                            // (B-07, and G2-15 on a tablet). Over the lyrics it
                            // repeats the line lit in the middle of the screen;
                            // over the queue, the devices or the playlists it is
                            // one more pane between a list and the controls, and
                            // it took a phone a row and a half of the list one
                            // had just opened. Whether it fits is not asked: a
                            // line that is there on one phone and not on another,
                            // or that goes when the letters grow, is a rule
                            // nobody can learn.
                            wanted = panel == PlayerPanel.NONE,
                            loading = lyricsLoading,
                            // The same question the title's own capsule asks,
                            // asked the same way; see GlassSurface.
                            onPicture = { canvas != null },
                            onOpenLyrics = { panel = PlayerPanel.LYRICS },
                        ) }

                        // Title and artist on their own capsule, with the two
                        // per-track actions on the right.
                        WordsGround(lamps) {
                        PlayerPane(
                            // On a clip, this pane is on a dark floor whatever
                            // the phone is set to — so it takes the dark-page
                            // film rather than paper's, which over a Canvas is a
                            // near-white lozenge with white letters on it.
                            //
                            // Handed over as a lambda because `GlassSurface` has
                            // to read it *itself*: this scope has already settled
                            // by the time the first frame lands, which is why the
                            // same answer passed as a value arrived when the
                            // player opened at start-up and never arrived when it
                            // was expanded from the side panel.
                            onPicture = { canvas != null },
                            // A capsule while it is one line tall. With letters half as large
                            // again it holds four, its ends turn into two half-moons and the
                            // title began outside the glass (G2-17): from there up it is a
                            // pane, with the corners the sheets have.
                            shape = if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f) {
                                ContinuousCornerShape(dev.antigravity.fluidengine.ui.fluid.FluidRadius.Sheet)
                            } else {
                                dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
                            },
                            modifier = Modifier
                                .fillMaxWidth()

                        ) {
                            androidx.compose.foundation.layout.FlowRow(
                                Modifier.padding(start = 22.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                                maxItemsInEachRow = if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f) 1 else 2,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TitleBlock(
                                    state,
                                    passes,
                                    Modifier.weight(1f),
                                    onOpenArtist = { uri, name ->
                                        onCollapse()
                                        onOpenUri(uri, name)
                                    },
                                    onOpenAlbum = albumOpener(state, onCollapse, onOpenAlbum),
                                )
                                // Together, and sideways: they leave by folding
                                // into the title's own line rather than by
                                // fading where they stand, so the name grows
                                // into the room they were taking.
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = !immersive,
                                    enter = androidx.compose.animation.expandHorizontally(
                                        animationSpec = FluidMotion.intSize(),
                                        expandFrom = Alignment.Start,
                                    ) + androidx.compose.animation.fadeIn(FluidMotion.fadeIn(CHROME_IN_MS)),
                                    exit = androidx.compose.animation.shrinkHorizontally(
                                        animationSpec = FluidMotion.intSize(),
                                        shrinkTowards = Alignment.Start,
                                    ) + androidx.compose.animation.fadeOut(FluidMotion.fadeOut(CHROME_FADE_MS)),
                                ) {
                                // The track's own actions in one body of glass (Salto Estetico,
                                // F8.137): radio, queue and playlist are one group of commands about
                                // this track, so they share a capsule and respond to the finger as
                                // one piece, instead of three discs side by side. The two that open a
                                // panel are switches and say so to TalkBack (on while their panel is
                                // the one open), and still close it on a second press.
                                TrackActionsGroup(
                                    onRadio = onRadio,
                                    queueOpen = panel == PlayerPanel.QUEUE,
                                    onToggleQueue = {
                                        panel = if (panel == PlayerPanel.QUEUE) {
                                            PlayerPanel.NONE
                                        } else {
                                            PlayerPanel.QUEUE
                                        }
                                    },
                                    playlistEditAvailable = playlistEditAvailable,
                                    playlistOpen = panel == PlayerPanel.ADD_TO_PLAYLIST,
                                    inLikedSongs = inLikedSongs,
                                    alreadySaved = alreadySaved,
                                    onLike = onLike,
                                    onTogglePlaylist = {
                                        panel = if (panel == PlayerPanel.ADD_TO_PLAYLIST) {
                                            PlayerPanel.NONE
                                        } else {
                                            onAddToPlaylist()
                                            PlayerPanel.ADD_TO_PLAYLIST
                                        }
                                    },
                                )
                                }
                            }
                        }
                        }

                        Spacer(Modifier.height(18.dp))

                        PlaybackScrubber(positionMs, state.durationMs, onSeek, resetKey = state.mediaId, enabled = state.transportAvailable)

                        androidx.compose.animation.AnimatedVisibility(
                            visible = !immersive,
                            enter = androidx.compose.animation.expandVertically(
                                animationSpec = FluidMotion.intSize(),
                                expandFrom = Alignment.Top,
                            ) + androidx.compose.animation.fadeIn(FluidMotion.fadeIn(CHROME_IN_MS)),
                            exit = androidx.compose.animation.shrinkVertically(
                                animationSpec = FluidMotion.intSize(),
                                shrinkTowards = Alignment.Top,
                            ) + androidx.compose.animation.fadeOut(FluidMotion.fadeOut(CHROME_FADE_MS)),
                        ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(14.dp))

                        Controls(
                            state = state,
                            onTogglePlay = onTogglePlay,
                            onNext = onNext,
                            onPrevious = onPrevious,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat,
                        )

                        Spacer(Modifier.height(14.dp))

                        PlayerPanelSection(
                            panel = panel,
                            onSelect = { panel = it },
                            queue = queue,
                            lyrics = lyrics,
                            lyricsLoading = lyricsLoading,
                            positionMs = positionMs,
                            onPlayQueueItem = onPlayQueueItem,
                            onSeek = onSeek,
                        )
                        }
                        }

                        Spacer(Modifier.height(20.dp))
                        }
                        }
                            },
                        )
                    }
                }
            }
            }
        }

    }
}

/** One shared material gives the tablet column a header, transport and action rail.
 * Panel/session/scroll owners remain in PlayerScreen, above the adaptive layout. */
@Composable
private fun TabletPlayerControls(
    state: PlaybackState,
    passes: LinePasses,
    positionMs: State<Long>,
    panel: PlayerPanel,
    onSelectPanel: (PlayerPanel) -> Unit,
    controlsScroll: androidx.compose.foundation.ScrollState,
    lyrics: dev.lelonio.square.data.Lyrics?,
    lyricsLoading: Boolean,
    immersive: Boolean,
    onPicture: () -> Boolean,
    onOpenArtist: (String, String) -> Unit,
    onOpenAlbum: (() -> Unit)?,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onRadio: (() -> Unit)?,
    playlistEditAvailable: Boolean,
    inLikedSongs: Boolean,
    alreadySaved: Boolean,
    onAddToPlaylist: () -> Unit,
    videoAvailable: Boolean,
    videoMode: Boolean,
    onToggleVideo: () -> Unit,
    onLike: (() -> Unit)? = null,
    /** A phone on its side: the same column in three hundred points of height, Play included. */
    compact: Boolean = false,
    /** And in half the width; see [PlayerTightWidth]. */
    tight: Boolean = false,
    /** With no room for the large discs; see [PlayerLargeDiscsWidth]. */
    narrow: Boolean = tight,
) {
    // Letters half as large again leave the discs a third less.
    val smallDiscs = compact && (narrow || androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f)
    val air = if (compact) 4.dp else 8.dp
    // The finite scroll viewport keeps every action reachable on a short window.
    // No additional surface around title or sung line.
    Column(Modifier.fillMaxWidth().verticalScroll(controlsScroll).padding(vertical = if (compact) 0.dp else 12.dp)) {
        PlayerPane(
            onPicture = onPicture,
            shape = ContinuousCornerShape(dev.antigravity.fluidengine.ui.fluid.FluidRadius.Card),
            modifier = Modifier.fillMaxWidth().testTag("tablet-player-controls"),
            shadow = false,
        ) {
            Column(Modifier.padding(horizontal = if (tight) 14.dp else 20.dp, vertical = if (compact) 10.dp else 16.dp)) {
                TitleBlock(state, passes, Modifier.fillMaxWidth(), onOpenArtist, tablet = true, onOpenAlbum = onOpenAlbum,
                    compact = compact)

                // A quiet, tappable annotation within the same material. The full
                // lyric view has its own entry in the rail and needs no duplicate.
                //
                // Only while nothing is open (G2-15): with a panel under them the
                // controls have half the height, and the line of the song cost the
                // rail its own, which was cut across the middle of its icons. Folded
                // on the way the slab travels, so the two are one movement.
                if (!compact) {
                    val sungRoom = animateFloatAsState(
                        targetValue = if (rememberVersePlace(lyrics, lyricsLoading) && panel == PlayerPanel.NONE) 1f else 0f,
                        animationSpec = FluidMotion.tuned(FluidMotion.DampingChrome, FluidMotion.ResponseSmooth),
                        label = "sung-room",
                    )
                    val sungShown by remember(sungRoom) { derivedStateOf { sungRoom.value > 0.001f } }
                    if (sungShown) {
                        // Between two verses there is nothing to press: TalkBack found a button with no name (A-20).
                        var singing by remember { mutableStateOf(false) }
                        Box(
                            Modifier.fillMaxWidth().foldHeight { sungRoom.value }.heightIn(min = 48.dp)
                                .then(if (singing) Modifier.plainClickable { onSelectPanel(PlayerPanel.LYRICS) } else Modifier),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            SungLineLabel(lyrics, positionMs, state.isPlaying, loading = lyricsLoading, onSinging = { singing = it })
                        }
                    }
                }

                Spacer(Modifier.height(air))
                // One margin for the whole column (G2-43). The engine's bar and the icons
                // each bring some air of their own, for a thumb and for a finger; given
                // back here, the bar and the outer glyphs of both rows line up with the title.
                PlaybackScrubber(positionMs, state.durationMs, onSeek, Modifier.outdent(ScrubberAir),
                    resetKey = state.mediaId, enabled = state.transportAvailable)
                AnimatedVisibility(
                    visible = !immersive,
                    enter = expandVertically(FluidMotion.intSize()) + fadeIn(FluidMotion.fadeIn(CHROME_IN_MS)),
                    exit = shrinkVertically(FluidMotion.intSize()) + fadeOut(FluidMotion.fadeOut(CHROME_FADE_MS)),
                ) {
                    Column {
                        Spacer(Modifier.height(air))
                        Controls(state, onTogglePlay, onNext, onPrevious, onToggleShuffle, onCycleRepeat,
                            modifier = Modifier.outdent(GlyphAir), edgeToEdge = true,
                            discs = { if (smallDiscs) 0f else 1f })
                        Spacer(Modifier.height(if (compact) 4.dp else 12.dp))
                        Row(
                            Modifier.outdent(GlyphAir).fillMaxWidth().testTag("tablet-player-actions"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TabletPlayerAction(PhosphorIcons.Regular.Queue, stringResource(R.string.queue), panel == PlayerPanel.QUEUE) {
                                onSelectPanel(if (panel == PlayerPanel.QUEUE) PlayerPanel.NONE else PlayerPanel.QUEUE)
                            }
                            TabletPlayerAction(PhosphorIcons.Regular.TextAlignLeft, stringResource(R.string.lyrics), panel == PlayerPanel.LYRICS) {
                                onSelectPanel(if (panel == PlayerPanel.LYRICS) PlayerPanel.NONE else PlayerPanel.LYRICS)
                            }
                            TabletPlayerAction(PhosphorIcons.Regular.Info, stringResource(R.string.info_panel), panel == PlayerPanel.INFO) {
                                onSelectPanel(if (panel == PlayerPanel.INFO) PlayerPanel.NONE else PlayerPanel.INFO)
                            }
                            if (onRadio != null) {
                                TabletPlayerAction(PhosphorIcons.Regular.Broadcast, stringResource(R.string.radio), onClick = onRadio)
                            }
                            if (playlistEditAvailable) {
                                val heart = heartAction(
                                    liked = inLikedSongs, saved = alreadySaved,
                                    pickerOpen = panel == PlayerPanel.ADD_TO_PLAYLIST,
                                    onLike = onLike,
                                    onPicker = {
                                        if (panel == PlayerPanel.ADD_TO_PLAYLIST) onSelectPanel(PlayerPanel.NONE)
                                        else { onAddToPlaylist(); onSelectPanel(PlayerPanel.ADD_TO_PLAYLIST) }
                                    },
                                )
                                TabletPlayerAction(
                                    heart.icon, heart.name,
                                    panel == PlayerPanel.ADD_TO_PLAYLIST || inLikedSongs || alreadySaved,
                                    modifier = heart.words, onLongClick = heart.onHold, onClick = heart.onTap,
                                )
                            }
                            if (videoAvailable) {
                                TabletPlayerAction(
                                    if (videoMode) PhosphorIcons.Regular.MusicNotes else PhosphorIcons.Regular.MonitorPlay,
                                    stringResource(if (videoMode) R.string.switch_to_audio else R.string.switch_to_video),
                                    onClick = onToggleVideo,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Flat controls share their parent's material, retaining Fluid press/motion/haptics. */
@Composable
private fun TabletPlayerAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean? = null,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Box(
        modifier.size(48.dp).semantics {
            if (active != null) selected = active
            role = Role.Button
        }
            .fluidPressable(onClick = onClick, onLongClick = onLongClick)
            .clip(ContinuousCornerShape(dev.antigravity.fluidengine.ui.fluid.FluidRadius.Card))
            // The film by name, on a pane that is glass already; the scheme's container is a solid tint.
            .background(if (active == true) dev.lelonio.square.ui.theme.glassFilm(0.10f) else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = if (active == true) dev.lelonio.square.ui.litIcon(dev.lelonio.square.ui.theme.LiquidLook.Pane) else GlassInk,
            modifier = Modifier.size(22.dp))
    }
}

/**
 * The middle of the top row in a low window: the [name] of the place, and at the end of it the [signs] that have a row
 * of their own elsewhere. All of what is between the buttons, whatever is in it: shared out between the two, what the
 * signs did not take stayed empty at the end of the row, and the devices' button stood in the middle of the window
 * with three hundred points of nothing after it.
 *
 * The signs have what they need, up to a half; the name is in the middle of the row as long as they leave it there,
 * and in the middle of what is left when they do not.
 */
@Composable
private fun NameAndSigns(modifier: Modifier, name: @Composable () -> Unit, signs: @Composable RowScope.() -> Unit) =
    androidx.compose.ui.layout.Layout(
        modifier = modifier,
        content = { Box { name() }; Row(verticalAlignment = Alignment.CenterVertically, content = signs) },
    ) { (named, signed), constraints ->
        val width = constraints.maxWidth
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val sign = signed.measure(loose.copy(maxWidth = width / 2))
        val rest = width - sign.width
        val before = (rest - named.maxIntrinsicWidth(constraints.maxHeight)).coerceIn(0, minOf(sign.width, rest))
        val word = named.measure(loose.copy(minWidth = rest - before, maxWidth = rest - before))
        val height = maxOf(word.height, sign.height, constraints.minHeight)
        layout(width, height) {
            word.placeRelative(before, (height - word.height) / 2)
            sign.placeRelative(rest, (height - sign.height) / 2)
        }
    }

/** The air the engine's bar keeps at each end for its thumb, and an icon inside its target. */
private val ScrubberAir = 10.dp
private val GlyphAir = 13.dp

/** Wider than the room it is given by [by] on each side, and in its middle: the margin a child adds, taken back. */
private fun Modifier.outdent(by: Dp): Modifier = layout { measurable, constraints ->
    val extra = by.roundToPx()
    if (!constraints.hasBoundedWidth) {
        val placeable = measurable.measure(constraints)
        return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
    val width = constraints.maxWidth
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = width + extra * 2))
    layout(width, placeable.height) { placeable.place((width - placeable.width) / 2, 0) }
}

/**
 * What the heart does, on a phone and on a tablet alike (G2-24, as Alessio decided it).
 *
 * A press on a song that is not in Liked Songs puts it there, and the heart fills under the finger. A press
 * on one that is already there opens the playlists, which is also where it can be taken out: one press too
 * many must not undo what the first one did. And a long press opens the playlists whatever the song.
 */
internal class HeartAction(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    /** The control's name for TalkBack. */
    val name: String,
    /** What each of the two presses does, said by TalkBack after the name. */
    val words: Modifier,
    val onTap: () -> Unit,
    val onHold: (() -> Unit)?,
)

@Composable
internal fun heartAction(
    liked: Boolean,
    /** In one of the account's playlists, as far as the app has read. */
    saved: Boolean,
    pickerOpen: Boolean,
    /** Null where the song cannot be liked: then the heart only opens the playlists, as the menus' «+» does. */
    onLike: (() -> Unit)?,
    onPicker: () -> Unit,
): HeartAction {
    val choose = stringResource(R.string.lettore_choose_playlists)
    val close = stringResource(R.string.close)
    val alsoSaved = stringResource(R.string.in_a_playlist)
    if (onLike == null) {
        return HeartAction(
            icon = when {
                liked -> PhosphorIcons.Fill.Heart
                saved -> PhosphorIcons.Regular.Check
                else -> PhosphorIcons.Regular.Heart
            },
            name = stringResource(
                when {
                    liked -> R.string.liked_songs
                    saved -> R.string.in_a_playlist
                    else -> R.string.add_to_playlist
                },
            ),
            words = Modifier, onTap = onPicker, onHold = null,
        )
    }
    // With the playlists open the press closes them again, as every button that opened a panel does.
    val likes = !liked && !pickerOpen
    return HeartAction(
        icon = if (liked) PhosphorIcons.Fill.Heart else PhosphorIcons.Regular.Heart,
        name = stringResource(if (liked) R.string.liked_songs else R.string.lettore_like),
        words = Modifier.semantics {
            // Not a switch, whatever the lit disc under it: the second press does not put it out.
            role = Role.Button
            if (saved && !liked) stateDescription = alsoSaved
            if (!likes) onClick(label = if (pickerOpen) close else choose, action = null)
            onLongClick(label = choose, action = null)
        },
        onTap = if (likes) onLike else onPicker,
        onHold = { if (!pickerOpen) onPicker() },
    )
}

/**
 * The video, on a surface the player draws straight into.
 *
 * A `SurfaceView` rather than a `TextureView`: the player writes to it without
 * the frame ever passing through the view hierarchy, which is what keeps a
 * 720p stream from costing anything on the UI thread. The surface is handed
 * back on the way out, or the player would go on rendering into a dead one.
 */
@Composable
private fun VideoStage(
    player: Player,
    attachKey: Any?,
    /**
     * True for content the device decrypts in a protected buffer.
     *
     * Which decides the surface, and takes the ambient glow away with it: a
     * texture is the only surface whose pixels can be read back, and pixels
     * that can be read back are exactly what protected playback does not
     * allow. Drawn into one, a Widevine video shows nothing at all — the
     * decoder refuses the surface rather than the licence. So this gets the
     * plain surface the floating window uses, and the glow falls back to the
     * cover's colours, which is the honest best available.
     */
    protectedContent: Boolean,
    onAmbient: (AmbientEdges) -> Unit,
) {
    if (protectedContent) {
        VideoSurface(
            player,
            attachKey,
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(ContinuousCornerShape(18.dp)),
        )
        PanelAmbient(player, onAmbient)
        return
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    // A TextureView rather than the SurfaceView the floating window uses: only
    // a texture can be read back, and reading the picture back is the whole
    // ambient effect — the glow is the video's own colour, not a guess made
    // from the cover.
    val texture = remember(context) { android.view.TextureView(context) }
    // `attachKey` as well as the player: the session can change what it is
    // playing on without changing the handle this screen holds, and the
    // picture goes to whoever the surface was last given to.
    DisposableEffect(player, texture, attachKey) {
        player.setVideoTextureView(texture)
        onDispose { player.clearVideoTextureView(texture) }
    }

    val report by rememberUpdatedState(onAmbient)
    LaunchedEffect(texture, player) {
        while (true) {
            // Slowly, off a thumbnail. Reading the whole picture back at frame
            // rate would cost far more than it shows, and a glow that tracked
            // every cut would strobe: this is meant to be light in the room, and
            // light in a room does not flicker.
            kotlinx.coroutines.delay(AMBIENT_INTERVAL_MS)
            if (!player.isPlaying || !texture.isAvailable) continue
            val frame = runCatching {
                texture.getBitmap(AMBIENT_SAMPLE, AMBIENT_SAMPLE)
            }.getOrNull() ?: continue
            report(frame.edges())
            frame.recycle()
        }
    }

    androidx.compose.ui.viewinterop.AndroidView(
        factory = { texture },
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(ContinuousCornerShape(18.dp)),
    )
}

/**
 * The sampled colour, over the whole screen.
 *
 * Each corner eased into its new value over seconds rather than frames: the
 * point is the colour of the scene, and a scene lasts. Drawn under everything,
 * so the glass above it refracts the light the same way it refracts artwork.
 */
@Composable
private fun AmbientLight(edges: AmbientEdges?) {
    val topLeft by animateColorAsState(
        edges?.topLeft ?: Color.Transparent, FluidMotion.color(AMBIENT_FADE_MS), label = "tl",
    )
    val topRight by animateColorAsState(
        edges?.topRight ?: Color.Transparent, FluidMotion.color(AMBIENT_FADE_MS), label = "tr",
    )
    val bottomLeft by animateColorAsState(
        edges?.bottomLeft ?: Color.Transparent, FluidMotion.color(AMBIENT_FADE_MS), label = "bl",
    )
    val bottomRight by animateColorAsState(
        edges?.bottomRight ?: Color.Transparent, FluidMotion.color(AMBIENT_FADE_MS), label = "br",
    )

    Canvas(Modifier.fillMaxSize()) {
        // One soft glow per corner rather than two bands across the screen.
        //
        // Bands meet along a line, and a line is exactly what light does not
        // have: the first version left a visible seam across the middle of the
        // screen. Radial gradients reaching past each other have no edge to
        // show, which is also what the lamps behind an ambient television
        // actually do.
        val radius = size.maxDimension * 0.9f
        listOf(
            topLeft to androidx.compose.ui.geometry.Offset(0f, 0f),
            topRight to androidx.compose.ui.geometry.Offset(size.width, 0f),
            bottomLeft to androidx.compose.ui.geometry.Offset(0f, size.height),
            bottomRight to androidx.compose.ui.geometry.Offset(size.width, size.height),
        ).forEach { (color, center) ->
            drawRect(
                Brush.radialGradient(
                    listOf(color, color.copy(alpha = 0f)),
                    center = center,
                    radius = radius,
                ),
            )
        }
    }
}

/** The colour of each corner of a frame, which is what the glow is made of. */
private data class AmbientEdges(
    val topLeft: Color,
    val topRight: Color,
    val bottomLeft: Color,
    val bottomRight: Color,
)

/**
 * Averages each quadrant of the thumbnail.
 *
 * Quadrants rather than single pixels: one pixel of a dark scene with a bright
 * speck in it would swing the whole glow, and the average is what a wall
 * actually reflects.
 */
private fun android.graphics.Bitmap.edges(): AmbientEdges {
    val half = AMBIENT_SAMPLE / 2
    fun quadrant(x0: Int, y0: Int): Color {
        var r = 0L
        var g = 0L
        var b = 0L
        for (x in x0 until x0 + half) {
            for (y in y0 until y0 + half) {
                val pixel = getPixel(x, y)
                r += android.graphics.Color.red(pixel)
                g += android.graphics.Color.green(pixel)
                b += android.graphics.Color.blue(pixel)
            }
        }
        val count = (half * half).toFloat()
        return Color(r / count / 255f, g / count / 255f, b / count / 255f)
    }
    return AmbientEdges(
        topLeft = quadrant(0, 0),
        topRight = quadrant(half, 0),
        bottomLeft = quadrant(0, half),
        bottomRight = quadrant(half, half),
    )
}

/** How often the picture is read back, in milliseconds. */
private const val AMBIENT_INTERVAL_MS = 900L

/** How long a colour takes to become the next one. */
private const val AMBIENT_FADE_MS = 2500

/** Side of the thumbnail each sample is taken from. */
private const val AMBIENT_SAMPLE = 16

/**
 * The glow for a video whose own pixels cannot be read.
 *
 * Sampled from the thumbnail sheets the scrubber uses — ordinary JPEGs, one
 * frame a second — because protected playback decrypts into a buffer nothing
 * can read back. Same effect, same pictures, arrived at from the outside.
 *
 * One small fetch every couple of seconds, and the sheet holds thirty-six
 * frames, so most of those are already in the cache the loader keeps.
 */
@Composable
private fun PanelAmbient(player: Player, onAmbient: (AmbientEdges) -> Unit) {
    val manifest by dev.lelonio.square.backend.spotify.SpotifyVideoMode.manifest
        .collectAsStateWithLifecycle()
    val report by rememberUpdatedState(onAmbient)
    LaunchedEffect(manifest) {
        val current = manifest ?: return@LaunchedEffect
        val permit = runCatching { dev.lelonio.square.data.SpotifyNetworkPolicy.capture() }.getOrNull() ?: return@LaunchedEffect
        var lastUrl: String? = null
        var sheet: android.graphics.Bitmap? = null
        while (true) {
            if (!dev.lelonio.square.data.SpotifyNetworkPolicy.isCurrent(permit.revision)) return@LaunchedEffect
            if (!player.isPlaying) {
                kotlinx.coroutines.delay(AMBIENT_INTERVAL_MS)
                continue
            }
            val at = withContext(kotlinx.coroutines.Dispatchers.Main) { player.currentPosition }
            val panel = current.panelAt(at)
            if (panel == null) {
                kotlinx.coroutines.delay(AMBIENT_INTERVAL_MS)
                continue
            }
            withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    if (panel.url != lastUrl) {
                        val bytes = dev.lelonio.square.io.HttpFetch.bytes(panel.url, 32 * 1024 * 1024, permit)
                        sheet?.recycle()
                        sheet = bytes?.let {
                            android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size)
                        }
                        lastUrl = panel.url
                    }
                    val whole = sheet ?: return@runCatching
                    // The one frame out of the sheet, small: the glow is four
                    // averaged edges, and averaging is cheaper on few pixels.
                    val frame = android.graphics.Bitmap.createBitmap(
                        whole,
                        panel.left.coerceIn(0, (whole.width - 1).coerceAtLeast(0)),
                        panel.top.coerceIn(0, (whole.height - 1).coerceAtLeast(0)),
                        panel.width.coerceAtMost(whole.width - panel.left),
                        panel.height.coerceAtMost(whole.height - panel.top),
                    )
                    val small = frame.scale(AMBIENT_SAMPLE, AMBIENT_SAMPLE)
                    frame.recycle()
                    val edges = small.edges()
                    small.recycle()
                    withContext(kotlinx.coroutines.Dispatchers.Main) { permit.admit { report(edges) } }
                }
            }
            kotlinx.coroutines.delay(AMBIENT_INTERVAL_MS)
        }
    }
}

/** The surface itself, shared with the floating window; see [VideoStage]. */
@Composable
fun VideoSurface(player: Player, attachKey: Any? = null, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val surface = remember(context) { android.view.SurfaceView(context) }
    DisposableEffect(player, surface, attachKey) {
        player.setVideoSurfaceView(surface)
        onDispose { player.clearVideoSurfaceView(surface) }
    }
    androidx.compose.ui.viewinterop.AndroidView(factory = { surface }, modifier = modifier)
}

@Composable
private fun PlayerBadges(onKaraoke: () -> Unit) {
    val karaokeAmount by dev.lelonio.square.playback.AudioEffects.karaoke.collectAsStateWithLifecycle()
    val soloistFront by dev.lelonio.square.playback.SoloistFront.active.collectAsStateWithLifecycle()
    // Keep the outgoing value alive during the fade (including the last karaoke
    // percentage) and animate the space above the cover along with the badge.
    val badge = when {
        soloistFront -> PlayerBadge.Soloist
        karaokeAmount > 0f && SoloistPlayerEffects.available(soloistFront) -> PlayerBadge.Karaoke
        else -> null
    }
    val reduced = dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy.current.reducedMotion
    Box(Modifier.testTag("player-badge"), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(
            visible = badge != null,
            enter = if (reduced) androidx.compose.animation.EnterTransition.None else
                expandVertically(FluidMotion.intSize()) + fadeIn(FluidMotion.fadeIn(CHROME_IN_MS)),
            exit = if (reduced) androidx.compose.animation.ExitTransition.None else
                shrinkVertically(FluidMotion.intSize()) + fadeOut(FluidMotion.fadeOut(CHROME_FADE_MS)),
        ) {
            var shown by remember { mutableStateOf(badge) }
            var lastAmount by remember { mutableFloatStateOf(karaokeAmount) }
            val opacity = remember { Animatable(1f) }
            LaunchedEffect(badge, reduced) {
                if (!reduced && shown != null && badge != null && shown != badge) {
                    // Keep the row at full height, but never compose two competing badges.
                    opacity.animateTo(0f, FluidMotion.fadeOut(CHROME_FADE_MS))
                }
                if (badge != null) shown = badge
                if (reduced) opacity.snapTo(1f) else opacity.animateTo(1f, FluidMotion.fadeIn(CHROME_IN_MS))
            }
            if (karaokeAmount > 0f) androidx.compose.runtime.SideEffect { lastAmount = karaokeAmount }
            Box(Modifier.graphicsLayer { alpha = opacity.value }) {
                when (if (reduced) badge else shown ?: badge) {
                    PlayerBadge.Soloist -> SoloistPlayerBadge()
                    PlayerBadge.Karaoke -> KaraokeBadge(lastAmount, onKaraoke)
                    null -> Unit
                }
            }
        }
    }
}

private enum class PlayerBadge { Soloist, Karaoke }

@Composable
internal fun TopBar(
    panel: PlayerPanel,
    /** Where the queue came from: "Playlist · Estate 2025", "Ricerca". */
    source: String,
    /** Opens that place, when it is one; null leaves the line as a caption. */
    onOpenSource: (() -> Unit)?,
    onCollapse: () -> Unit,
    onOpenDevices: () -> Unit,
    connectAvailable: Boolean,
    onAnotherDevice: Boolean,
    /** Null when the track has no video to watch. */
    onWatchVideo: (() -> Unit)?,
    videoOn: Boolean,
    airPods: dev.lelonio.square.ui.airpods.AirPodsUiBinding? = null,
    /**
     * On one row, for a window as low as a phone on its side: the earbuds and the sign of what is playing beside
     * the name of the place, and not under it. A row each, they took Play's room (A-2).
     */
    compact: Boolean = false,
    /** Where the panel covers the controls that opened it, the way out of it; it takes the player's own place. */
    onClosePanel: (() -> Unit)? = null,
    badge: @Composable () -> Unit,
) {
    // On the cover only. With a panel open this place says which one it is, and the earbuds' capsule
    // took it away: a queue, a list of devices and a list of playlists with no name over them (G2-38).
    val showAirPods = airPods?.playerVisible == true && panel == PlayerPanel.NONE
    val reduced = dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy.current.reducedMotion
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = if (compact) 2.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayerGlassButton(onClick = onClosePanel ?: onCollapse) {
                Icon(if (onClosePanel != null) PhosphorIcons.Regular.CaretLeft else PhosphorIcons.Regular.CaretDown,
                    contentDescription = stringResource(R.string.close))
            }
            // Names whatever the middle of the screen is currently showing, so the
            // switch below has a label without carrying one.
            val title = when (panel) {
                PlayerPanel.LYRICS -> stringResource(R.string.lyrics)
                PlayerPanel.INFO -> stringResource(R.string.info_panel)
                PlayerPanel.QUEUE -> stringResource(R.string.queued)
                PlayerPanel.DEVICES -> stringResource(R.string.play_on)
                PlayerPanel.ADD_TO_PLAYLIST -> stringResource(R.string.add_to_playlist)
                // The source in place of the words "in riproduzione", which
                // said nothing the screen was not already saying. What is worth
                // knowing here is where the track came from — the playlist you
                // opened, the album, the search — and this is the one line of
                // the player not already spoken for.
                PlayerPanel.NONE -> source.ifBlank { stringResource(R.string.now_playing) }
            }
            val name: @Composable (Modifier) -> Unit = { room -> Crossfade(
                targetState = airPods.takeIf { showAirPods && !compact } to title.takeUnless { showAirPods && !compact },
                animationSpec = if (reduced) androidx.compose.animation.core.snap() else FluidMotion.crossFade(220),
                label = "topBarTitle",
                modifier = room.heightIn(min = 48.dp),
            ) { (binding, caption) ->
                if (binding != null) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                        dev.lelonio.square.ui.airpods.AirPodsCapsule(binding, Modifier.widthIn(max = 160.dp))
                    }
                } else if (caption != null) {
                    // Only the source line is a way back, and only while it is the one
                    // being shown: the panel names above it are labels for what is on
                    // screen already.
                    val open = onOpenSource
                        .takeIf { (compact || !showAirPods) && panel == PlayerPanel.NONE && source.isNotBlank() }
                    Box(Modifier.fillMaxWidth()
                        .then(if (open != null) Modifier.plainClickable(open) else Modifier)
                        .heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                        Text(caption, style = MaterialTheme.typography.titleMedium.withSoftShadow(),
                            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            } }
            if (!compact) name(Modifier.weight(1f))
            else NameAndSigns(Modifier.weight(1f), name = { name(Modifier) }) {
                if (showAirPods && airPods != null) {
                    dev.lelonio.square.ui.airpods.AirPodsCapsule(airPods, Modifier.widthIn(max = 160.dp))
                }
                Box(Modifier.padding(horizontal = 8.dp)) { badge() }
            }
            // Connect gets the permanent slot rather than hiding behind "more":
            // moving playback to another speaker is the thing you reach for while
            // the player is open, and the queue already has its own tab below.
            // Every YouTube Music track is a video underneath, and switching to it
            // is the thing this app cannot do itself — so it hands the track over
            // at the position it had reached rather than pretending otherwise.
            if (onWatchVideo != null) {
                PlayerGlassButton(onClick = onWatchVideo) {
                    Icon(
                        PhosphorIcons.Regular.YoutubeLogo,
                        contentDescription = stringResource(R.string.watch_video),
                        // Lit while the video is on, like every other button here
                        // that opens something: it is a switch, not a one-way trip.
                        tint = panelTint(videoOn),
                    )
                }
            }
            if (connectAvailable) {
                PlayerGlassButton(onClick = onOpenDevices) {
                    Icon(
                        PhosphorIcons.Regular.Devices,
                        contentDescription = stringResource(R.string.devices),
                        // Lit for as long as the music is coming out of another
                        // device, not only while its list is open: on this screen it
                        // is the one thing that says the buttons are reaching
                        // somewhere else, and it has to still say it once the panel
                        // is closed.
                        tint = when {
                            onAnotherDevice -> panelTint(true)
                            else -> panelTint(panel == PlayerPanel.DEVICES)
                        },
                    )
                }
            }

        }
        if (!compact) Box(Modifier.testTag("player-source-row")) {
            androidx.compose.animation.AnimatedVisibility(
                visible = showAirPods && source.isNotBlank(),
                enter = if (reduced) androidx.compose.animation.EnterTransition.None else
                    expandVertically(FluidMotion.intSize(), expandFrom = Alignment.Top) + fadeIn(FluidMotion.fadeIn(220)),
                exit = if (reduced) androidx.compose.animation.ExitTransition.None else
                    shrinkVertically(FluidMotion.intSize(), shrinkTowards = Alignment.Top) + fadeOut(FluidMotion.fadeOut(150)),
            ) {
                Box(Modifier.fillMaxWidth()
                    .then(if (showAirPods && onOpenSource != null) Modifier.plainClickable(onOpenSource) else Modifier)
                    .heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                    Text(source, style = MaterialTheme.typography.labelMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            }
        }
        if (!compact) badge()
    }
}

/**
 * The cover, shown only when the track has no Canvas.
 *
 * Pausing pulls it back and lets the shadow settle toward the page; playing
 * pushes it out again. A spring rather than a tween on the scale, because this
 * answers a button press directly and an eased ramp reads as lag — while the
 * shadow follows a plain tween, since a bouncing shadow makes the cover look
 * like it is trembling.
 */
@Composable
private fun Cover(
    state: PlaybackState,
    panel: PlayerPanel,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    /** A tap on the artwork, which is the whole of the empty space here. */
    onToggleImmersive: () -> Unit,
    /** Null unless the chrome is already away; see PlayerScreen's `immersive`. */
    onLeaveImmersive: (() -> Unit)?,
    onBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {},
) {
    val motion = dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy.current
    val coverFraction by animateFloatAsState(
        targetValue = if (panel == PlayerPanel.NONE) 0.82f else 0.44f,
        animationSpec = if (motion.reducedMotion) androidx.compose.animation.core.snap() else FluidMotion.standard(),
        label = "cover",
    )
    val playingScale by animateFloatAsState(
        targetValue = if (state.isPlaying || motion.reducedMotion) 1f else 0.88f,
        animationSpec = FluidMotion.fluid(),
        label = "coverScale",
    )
    val playingLift by animateFloatAsState(
        targetValue = if (state.isPlaying || motion.reducedMotion) 1f else 0.35f,
        animationSpec = FluidMotion.crossFade(420),
        label = "coverLift",
    )

    // The smaller of a share of the width and all of the height.
    //
    // It used to be a share of the width alone, which is the same thing on a
    // phone — the slot is always taller than 82% of a phone is wide — and is a
    // nine-hundred-point square on a tablet held sideways: the cover ran off the
    // top and the bottom of the window and the transport was printed on top of
    // it. A square is bounded by whichever side runs out first, and on a tablet
    // that is the height.
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
    val side = minOf(maxWidth * coverFraction, maxHeight)
    CoverGestures(
        onNext = onNext,
        onPrevious = onPrevious,
        canGoNext = state.hasNext,
        canGoPrevious = state.canGoPrevious,
        onTap = onToggleImmersive,
        onPullDown = onLeaveImmersive,
        modifier = Modifier
            .size(side)
            .testTag("player-cover")
            .onGloballyPositioned { onBounds(it.boundsInRoot()) }
            .graphicsLayer {
                scaleX = playingScale
                scaleY = playingScale
            },
    ) {
        Crossfade(
            targetState = state.artworkUrl to state.title,
            animationSpec = FluidMotion.crossFade(320),
            label = "art",
        ) { (url, title) ->
            Artwork(
                url = url,
                title = title,
                modifier = Modifier
                    .fillMaxSize()

                    .softShadow(
                        ContinuousCornerShape(26.dp),
                        elevation = (10 + 30 * playingLift).dp,
                        ambient = 0.10f + 0.10f * playingLift,
                        spot = 0.20f + 0.25f * playingLift,
                    ),
                corner = 26.dp,
            )
        }
    }
    }
}

@Composable
private fun TitleBlock(
    state: PlaybackState,
    /** Which of its lines have gone by already. */
    passes: LinePasses,
    modifier: Modifier = Modifier,
    onOpenArtist: (uri: String, name: String) -> Unit = { _, _ -> },
    tablet: Boolean = false,
    /** L1: the title leads to the record; null leaves it plain text. */
    onOpenAlbum: (() -> Unit)? = null,
    /** One line and a size down, where the window is not three hundred points tall. */
    compact: Boolean = false,
) {
    val goToAlbum = stringResource(R.string.go_to_album)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val large = density.fontScale >= 1.5f
    // Lines go by while there is music and somebody can be looking at them; otherwise they stand still, with their dots.
    val alone by remember(passes) { derivedStateOf { passes.open() } }
    val lifecycle by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val goes = alone && (state.isPlaying || state.waitingForPlay) && lifecycle.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
        dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy.current.allowDecorativeMotion
    // Slid rather than swapped on a track change: this capsule is the only place
    // the track is named now that the big cover is gone, so the change has to be
    // visible without watching for it.
    //
    // All the lines of one song travel together: the artists and the rating used to be read from the
    // song playing now, and the title on its way out was already signed by the next one (G2-37).
    AnimatedContent(
        targetState = TitleLines(state.title, state.artist, state.artistUri, state.artists, state.explicit, state.mediaId),
        // The credits arrive a moment after the title: the same song said better, not another song.
        contentKey = { it.title to it.artist },
        transitionSpec = {
            (slideInVertically(FluidMotion.intOffset()) { it / 2 } + fadeIn(FluidMotion.fadeIn(220)))
                .togetherWith(slideOutVertically(FluidMotion.intOffset()) { -it / 2 } + fadeOut(FluidMotion.fadeOut(170)))
        },
        label = "title",
        modifier = modifier,
    ) { lines ->
        val title = remember { LineSlide() }
        val names = remember { LineSlide() }
        val leaving = transition.targetState != androidx.compose.animation.EnterExitState.Visible
        LaunchedEffect(lines.song, goes, leaving) {
            // On its way out it goes as it is: nothing of it is put right any more.
            if (leaving) return@LaunchedEffect
            if (goes) with(density) { passes.run(lines.song, listOf(title, names), LineGap.toPx(), LineSpeed.toPx() * fontScale) }
            title.rest()
            names.rest()
        }
        Column {
            SlidingText(
                text = lines.title,
                slide = title,
                style = when {
                    tablet && !compact -> MaterialTheme.typography.headlineSmall
                    // With letters twice the size the lowest phones have eight points too few for Play (N-15).
                    compact && androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.8f -> MaterialTheme.typography.titleMedium
                    else -> MaterialTheme.typography.titleLarge
                },
                modifier = (if (tablet) Modifier.semantics { heading() } else Modifier).then(
                    onOpenAlbum?.let { open ->
                        // A plain tap, like the artist line under it: no
                        // ripple across a title that reads as a title. TalkBack
                        // hears where it leads.
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = goToAlbum,
                            role = androidx.compose.ui.semantics.Role.Button,
                            onClick = open,
                        )
                    } ?: Modifier,
                ),
                maxLines = if (!compact && (large || tablet)) 2 else 1,
            )
            // L7 (Square 8a2cb31b): the rating beside the names rather than
            // on a line of its own, where it would read as a warning.
            if (lines.explicit) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    dev.lelonio.square.ui.components.ExplicitMark(color = GlassInkDim)
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.weight(1f, fill = false)) { ArtistLine(lines, names, onOpenArtist, tablet && !compact, compact) }
                }
            } else {
                ArtistLine(lines, names, onOpenArtist, tablet && !compact, compact)
            }
        }
    }
}

/** What the player says about one song, held together while it comes and goes. */
@androidx.compose.runtime.Immutable
private data class TitleLines(
    val title: String,
    val artist: String,
    val artistUri: String?,
    val artists: List<dev.lelonio.square.data.CatalogArtist>,
    val explicit: Boolean,
    val song: String?,
)

/**
 * The line under the title: who made this, and a way to each of them.
 *
 * "Pyrex, Sfera Ebbasta" is two artists and two pages, so the whole line
 * cannot lead to one of them. Where the finger landed is turned into a
 * character offset and matched against the span each name occupies, which is
 * what makes the second name reach the second artist.
 *
 * Plain text when there is nowhere to go: a queue built from search results, or
 * a track another device is playing, names an artist this app has no page for,
 * and a line that looks like a link and does nothing is worse than a caption.
 */
@Composable
private fun ArtistLine(
    lines: TitleLines,
    slide: LineSlide,
    onOpenArtist: (uri: String, name: String) -> Unit,
    /** As tall as a finger, where the column has the room. */
    roomy: Boolean = false,
    /** One line whatever the size of the letters. */
    single: Boolean = false,
) {
    val artist = lines.artist
    val credits = lines.artists
    // The names as written, so the spans below line up with what is drawn.
    val label = if (credits.isEmpty()) artist else credits.joinToString(", ") { it.name }

    val openable = credits.any { it.uri != null } || lines.artistUri != null
    val goToArtist = stringResource(R.string.go_to_artist)

    SlidingText(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        slide = slide,
        color = GlassInkDim,
        maxLines = if (!single && androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f) 2 else 1,
        // The line a finger can press has the same words for TalkBack on a phone and on a tablet (G2-44).
        modifier = (if (openable) Modifier.then(if (roomy) Modifier.heightIn(min = 48.dp) else Modifier).semantics {
            onClick(label = goToArtist) {
                val credit = credits.firstOrNull { it.uri != null }
                val uri = credit?.uri ?: lines.artistUri
                if (uri != null) onOpenArtist(uri, credit?.name ?: artist)
                uri != null
            }
            customActions = credits.mapNotNull { credit ->
                credit.uri?.let { uri ->
                    CustomAccessibilityAction(credit.name) { onOpenArtist(uri, credit.name); true }
                }
            }
        } else Modifier).then(if (!openable) {
            Modifier
        } else {
            Modifier.pointerInput(credits, label) {
                detectTapGestures { position ->
                    val offset = slide.letterAt(position, LineGap.toPx())
                    val hit = offset?.let { at ->
                        var start = 0
                        credits.firstOrNull { credit ->
                            val end = start + credit.name.length
                            val contains = at in start..end
                            start = end + 2
                            contains
                        }
                    }
                    // Anywhere else on the line, and any track that named only
                    // one artist, goes to the first.
                    val uri = hit?.uri ?: lines.artistUri ?: return@detectTapGestures
                    onOpenArtist(uri, hit?.name ?: artist)
                }
            }
        }),
    )
}

/**
 * What the title does (L1): opens the record when the queue knows it, or when
 * the song is a Spotify one the catalogue can be asked about. A local file or a
 * track another device is playing with no address stays plain text.
 */
private fun albumOpener(
    state: PlaybackState,
    onCollapse: () -> Unit,
    onOpenAlbum: ((String, String?) -> Unit)?,
): (() -> Unit)? {
    val open = onOpenAlbum ?: return null
    val track = state.mediaId ?: return null
    if (state.albumUri == null && !track.startsWith("spotify:track:")) return null
    val album = state.albumUri
    // With the address in hand the player folds away at once. Without it the
    // catalogue is asked first, and the player stays put if it has no answer:
    // folding it to show nothing would lose the listener's place for no page.
    return if (album != null) {
        { onCollapse(); open(track, album) }
    } else {
        { open(track, null) }
    }
}

/**
 * A tap with no ripple behind it.
 *
 * These two are lines of text rather than controls, and the ripple draws a
 * rectangle around a word: the highlight ends up wider and squarer than the
 * thing it is meant to be acknowledging.
 */
@Composable
private fun Modifier.plainClickable(onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    return clickable(interactionSource = interaction, indication = null, onClick = onClick)
}

/** Isolated so the ticking position recomposes only these two labels. */
@Composable
internal fun TimeRow(positionMs: State<Long>, durationMs: Long) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            formatDuration(positionMs.value),
            style = MaterialTheme.typography.bodySmall,
            color = GlassInkDim,
        )
        Text(
            formatDuration(durationMs),
            style = MaterialTheme.typography.bodySmall,
            color = GlassInkDim,
        )
    }
}

/**
 * The transport: shuffle, back, play, forward, repeat.
 *
 * It has two sizes and every size between them. At [amount] one it is the
 * player's own row — three discs of glass with the two toggles spread evenly
 * either side. At zero it is the now-playing panel's — the three discs alone,
 * three quarters the size, spaced rather than spread, with the toggles tucked
 * behind the skips. The panel growing into a player carries the row from one
 * to the other, and it is one row: the discs are measured at the size the
 * number says, never scaled, because a disc is a lens and a lens scaled by its
 * layer scales the page it is bending along with it.
 */
@Composable
internal fun Controls(
    state: PlaybackState,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    /** How much of the player's row this is, 0 (the panel's) to 1. Read in measure. */
    amount: () -> Float = { 1f },
    /** How large its discs are, where that is not the same question: a low window has the row and not the room. */
    discs: () -> Float = amount,
    /** False for a copy that is a picture of a transport rather than a transport. */
    isInteractive: Boolean = true,
    /** Whether shuffle and repeat can be pressed: false while they are still folded away. */
    togglesEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    /** The two toggles at the two ends of the row, for a row that has to line up with another. */
    edgeToEdge: Boolean = false,
) {
    // Three discs of the same material, the middle one larger. The reference
    // gives the transport its own row of circles rather than icons on a bar,
    // and the size difference is the only thing marking the primary action —
    // no fill, no accent.
    // The engine's round buttons (3.0.1, at a free size): each one knocks at
    // the touch, at the release and on the click, as LibrePods' do, and play
    // says ToggleOn/ToggleOff in place of the click. The transport is the one
    // place in the app where the control is small, the consequence is large,
    // and the eyes are often somewhere else.

    val shuffle: @Composable () -> Unit = {
        ToggleIcon(
            icon = PhosphorIcons.Regular.Shuffle,
            description = stringResource(R.string.shuffle_play),
            active = state.shuffleEnabled,
            enabled = isInteractive && togglesEnabled && state.transportAvailable,
            onClick = onToggleShuffle,
        )
    }
    val previous: @Composable () -> Unit = {
        RoundGlassButton(
            size = SkipDisc,
            enabled = state.transportAvailable && state.canGoPrevious,
            isInteractive = isInteractive,
            // The button's own click: a second Tap here was a double knock.
            onClick = onPrevious,
        ) {
            Icon(
                PhosphorIcons.Fill.SkipBack,
                contentDescription = stringResource(R.string.previous),
                modifier = Modifier.grow(SkipGlyphSmall, SkipGlyph, discs),
            )
        }
    }
    val play: @Composable () -> Unit = {
        RoundGlassButton(
            size = PlayDisc,
            enabled = state.transportAvailable,
            isInteractive = isInteractive,
            // Play and pause are a toggle, and say so in place of the click; the
            // press and the release are the button's.
            haptic = if (state.isPlaying) FluidHapticEvent.ToggleOff else FluidHapticEvent.ToggleOn,
            onClick = onTogglePlay,
        ) {
            // A ring around the icon while the track is still being fetched.
            //
            // Worth its place here and nowhere else: a YouTube track has to have
            // its stream resolved before a single byte can be read, which takes
            // long enough that a tap on play looks like it did nothing at all.
            // Around the button rather than in place of it, so the control stays
            // where it is and stays pressable.
            // A Box, because the button lays its content out in a row and the
            // ring belongs *around* the icon rather than beside it.
            Box(contentAlignment = Alignment.Center) {
                if (state.waitingForPlay) {
                    BufferingRing(Modifier.grow(BufferRingSmall, BufferRing, discs))
                }
                Crossfade(
                    state.wantsPlay,
                    animationSpec = FluidMotion.crossFade(180),
                    label = "playPause",
                ) { playing ->
                    Icon(
                        imageVector = if (playing) PhosphorIcons.Fill.Pause else PhosphorIcons.Fill.Play,
                        contentDescription = stringResource(if (playing) R.string.pause else R.string.play),
                        modifier = Modifier.grow(PlayGlyphSmall, PlayGlyph, discs),
                    )
                }
            }
        }
    }
    val next: @Composable () -> Unit = {
        RoundGlassButton(
            size = SkipDisc,
            enabled = state.transportAvailable && state.hasNext,
            isInteractive = isInteractive,
            onClick = onNext,
        ) {
            Icon(
                PhosphorIcons.Fill.SkipForward,
                contentDescription = stringResource(R.string.next),
                modifier = Modifier.grow(SkipGlyphSmall, SkipGlyph, discs),
            )
        }
    }
    val repeat: @Composable () -> Unit = {
        ToggleIcon(
            icon = if (state.repeatMode == Player.REPEAT_MODE_ONE) {
                PhosphorIcons.Regular.RepeatOnce
            } else {
                PhosphorIcons.Regular.Repeat
            },
            description = stringResource(R.string.repeat),
            active = state.repeatMode != Player.REPEAT_MODE_OFF,
            enabled = isInteractive && togglesEnabled && state.transportAvailable,
            onClick = onCycleRepeat,
            stateLabel = stringResource(
                when (state.repeatMode) {
                    Player.REPEAT_MODE_ONE -> R.string.repeat_state_one
                    Player.REPEAT_MODE_ALL -> R.string.repeat_state_all
                    else -> R.string.repeat_state_off
                },
            ),
        )
    }

    // The toggles first, so the discs are above them: folded away they sit
    // behind the skips, and a hidden target on top of a visible one is the
    // tap that goes nowhere.
    androidx.compose.ui.layout.Layout(
        contents = listOf(shuffle, repeat, previous, play, next),
        modifier = modifier.fillMaxWidth(),
    ) { (shuffles, repeats, previouses, plays, nexts), constraints ->
        val a = amount().coerceIn(0f, 1f)
        val large = discs().coerceIn(0f, 1f)
        val disc = lerpPx(SkipDiscSmall.toPx(), SkipDisc.toPx(), large).roundToInt()
        val playSide = lerpPx(PlayDiscSmall.toPx(), PlayDisc.toPx(), large).roundToInt()
        val gap = TransportGap.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val shuffleP = shuffles.first().measure(loose)
        val repeatP = repeats.first().measure(loose)
        val previousP = previouses.first().measure(androidx.compose.ui.unit.Constraints.fixed(disc, disc))
        val playP = plays.first().measure(androidx.compose.ui.unit.Constraints.fixed(playSide, playSide))
        val nextP = nexts.first().measure(androidx.compose.ui.unit.Constraints.fixed(disc, disc))
        val width = constraints.maxWidth
        val height = maxOf(playSide, shuffleP.height, repeatP.height)

        // The panel's row: three discs, spaced, in the middle.
        val compact = disc + gap + playSide + gap + disc
        val previous0 = (width - compact) / 2f
        val play0 = previous0 + disc + gap
        val next0 = play0 + playSide + gap
        // The player's: five, spread with the same air between and around.
        val spread = shuffleP.width + disc + playSide + disc + repeatP.width
        val air = ((width - spread) / (if (edgeToEdge) 4f else 6f)).coerceAtLeast(0f)
        val shuffle1 = if (edgeToEdge) 0f else air
        val previous1 = shuffle1 + shuffleP.width + air
        val play1 = previous1 + disc + air
        val next1 = play1 + playSide + air
        val repeat1 = next1 + disc + air
        // Where the toggles wait while folded: behind the skips.
        val shuffle0 = previous0 + (disc - shuffleP.width) / 2f
        val repeat0 = next0 + (disc - repeatP.width) / 2f

        layout(width, height) {
            fun centred(h: Int) = (height - h) / 2
            val toggles = a * a
            shuffleP.placeWithLayer(lerpPx(shuffle0, shuffle1, a).roundToInt(), centred(shuffleP.height)) {
                alpha = toggles
            }
            repeatP.placeWithLayer(lerpPx(repeat0, repeat1, a).roundToInt(), centred(repeatP.height)) {
                alpha = toggles
            }
            previousP.place(lerpPx(previous0, previous1, a).roundToInt(), centred(disc))
            playP.place(lerpPx(play0, play1, a).roundToInt(), centred(playSide))
            nextP.place(lerpPx(next0, next1, a).roundToInt(), centred(disc))
        }
    }
}

/** The player's discs: the reference's own sizes. */
private val SkipDisc = 62.dp
private val PlayDisc = 76.dp

/**
 * The panel's, three quarters of them: the panel has three hundred points
 * between its gutters against a phone's four hundred, and the ratio between the
 * two sizes is the ratio between the two widths.
 */
private val SkipDiscSmall = 48.dp
private val PlayDiscSmall = 58.dp

/** The glyphs inside, at each size. */
private val SkipGlyph = 30.dp
private val SkipGlyphSmall = 22.dp
private val PlayGlyph = 34.dp
private val PlayGlyphSmall = 26.dp

/** Just inside the rim of the disc, and clear of the corners of the pause sign (B-12). */
private val BufferRing = 66.dp
private val BufferRingSmall = 50.dp

/**
 * The air between the panel's three discs. Spaced rather than spread: 48 + 16 +
 * 58 + 16 + 48 reads as one group in the middle of the panel, where evenly
 * spread pushes the skips against the gutter and their rims into the panel's own.
 */
private val TransportGap = 16.dp

/**
 * A word for the setting that is quietly changing the record.
 *
 * Small, unclickable and out of the way: it is a note to self, not a control.
 * The control is the microphone at the other end of the panel.
 */
@Composable
private fun KaraokeBadge(amount: Float, onClick: () -> Unit) {
    Row(
        Modifier
            .padding(top = 4.dp)
            .clip(dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape)
            // A way to the thing it is talking about: the lyrics, with the
            // control open. A label about a setting that cannot be reached from
            // where it is read is half a message.
            .fluidPressable(onClick = onClick, pressedScale = 0.94f)
            // The app's material, not a grey plate: it sits among glass and a
            // painted rectangle is the one thing that reads as pasted on.
            .playerControlGlass(dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            PhosphorIcons.Fill.MicrophoneStage,
            contentDescription = null,
            // The page's ink, like the control it refers to: an accent pulled
            // from the cover lands anywhere, including on the cover itself.
            tint = GlassInk,
            modifier = Modifier.size(13.dp),
        )
        Text(
            stringResource(R.string.karaoke_on, (amount * 100).toInt()),
            style = MaterialTheme.typography.labelMedium,
            color = GlassInk,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

/**
 * A disc of glass that answers a press, at the size the player's transport uses.
 *
 * Named apart from [dev.lelonio.square.ui.components.GlassButton] because it is
 * not the same thing: that one is the app's button, this one is a fixed 44 dp
 * circle wired to [dev.lelonio.square.ui.components.RoundGlassButton]. They used
 * to be able to share a name because they lived in different files; they cannot,
 * because they live in the same package.
 */
@Composable
private fun PlayerGlassButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    RoundGlassButton(size = 48.dp, onClick = onClick) { content() }
}

/** A control that opened the panel currently showing is coloured, not just lit. */
@Composable
private fun panelTint(active: Boolean) =
    if (active) dev.lelonio.square.ui.litIcon() else GlassInk


/**
 * The current track's own commands — a radio built from it, the queue, the playlists it can go
 * in — as one engine glass group (F8.137): one capsule, one capture of the page behind it, one
 * elastic response to whichever of them is pressed. Regular size: the items are 44 dp tall in a
 * 52 dp capsule, and the touch reaches the 48 dp minimum through Compose's own target expansion.
 *
 * Only these three are a group. The transport has a play button that is larger on purpose and
 * stands apart, and the two buttons of the top bar lead to different places (another app, the
 * devices), so neither is folded into a capsule.
 */
@Composable
internal fun TrackActionsGroup(
    onRadio: (() -> Unit)?,
    queueOpen: Boolean,
    onToggleQueue: () -> Unit,
    playlistEditAvailable: Boolean,
    playlistOpen: Boolean,
    inLikedSongs: Boolean,
    alreadySaved: Boolean,
    /** Puts the track in Liked Songs; null where it cannot be, and the heart is the playlists' button. */
    onLike: (() -> Unit)? = null,
    onTogglePlaylist: () -> Unit,
) {
    dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroup(
        modifier = Modifier.testTag("player-track-actions"),
        size = dev.antigravity.fluidengine.ui.fluid.FluidGlassSize.Regular,
    ) {
        if (onRadio != null) {
            dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupItem(
                icon = PhosphorIcons.Regular.Broadcast,
                contentDescription = stringResource(R.string.radio),
                onClick = onRadio,
            )
        }
        // The queue is a sheet over the player rather than a view of it, which is why it sits
        // here and not in the tabs below. Coloured while its panel is the one open.
        dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupItem(
            icon = PhosphorIcons.Regular.Queue,
            contentDescription = stringResource(R.string.queue),
            onClick = onToggleQueue,
            selected = queueOpen,
            // Not the engine's own accent, which over a black sleeve is a grey: the button that was on was the
            // dimmest of the three (A-11).
            tint = if (queueOpen) panelTint(true) else Color.Unspecified,
        )
        if (playlistEditAvailable) {
            val heart = heartAction(
                liked = inLikedSongs, saved = alreadySaved, pickerOpen = playlistOpen,
                onLike = onLike, onPicker = onTogglePlaylist,
            )
            dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupItem(
                icon = heart.icon,
                contentDescription = heart.name,
                modifier = heart.words,
                onClick = heart.onTap,
                onLongClick = heart.onHold,
                selected = playlistOpen || inLikedSongs,
                // Already somewhere: the accent says so even with the panel closed, as before.
                tint = if (inLikedSongs || alreadySaved) panelTint(true) else Color.Unspecified,
            )
        }
    }
}

@Composable
private fun ToggleIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    active: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    /**
     * What TalkBack says the button is set to, for a button that goes round more than two states.
     *
     * Null keeps it a switch, which shuffle is. Repeat is not: it goes off, all, one, and a switch
     * says "on" for both of the last two and promises that a tap turns it off, when a tap from
     * "all" goes to "one". So repeat is a plain button that says its state in words, and the lit
     * disc a switch gets from the engine is drawn here, so the two still look like a pair.
     */
    stateLabel: String? = null,
) {
    // Whole, on or off: off it stands on the bare page. What says that it is on is the disc under it.
    val ink = GlassInk
    val reducedMotion = dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy.current.reducedMotion
    // Read only where it is drawn (ricontrollo dei componenti, minore): through `by` every frame of the change
    // recomposed this button. The disc stays still under the finger while the icon grows: the engine's own disc
    // grows with it, but `modifier` comes before its press and no press state is handed out (a bozza for it).
    val disc = animateFloatAsState(
        targetValue = if (stateLabel != null && active) ToggleDiscAlpha else 0f,
        animationSpec = if (reducedMotion) androidx.compose.animation.core.snap() else FluidMotion.flick(),
        label = "toggle disc",
    )
    CompositionLocalProvider(LocalFluidIconSize provides 22.dp) {
        FluidCapsuleAction(
            icon = icon,
            contentDescription = description,
            onClick = onClick,
            enabled = enabled,
            selected = if (stateLabel == null) active else null,
            tint = ink,
            size = 48.dp,
            modifier = if (stateLabel == null) {
                Modifier
            } else {
                Modifier
                    .semantics { stateDescription = stateLabel }
                    .drawBehind {
                        val alpha = disc.value * (if (enabled) 1f else ToggleDisabledAlpha)
                        if (alpha <= 0.001f) return@drawBehind
                        val inset = ToggleDiscInset.toPx()
                        val w = size.width - inset * 2f
                        val h = size.height - inset * 2f
                        if (w <= 0f || h <= 0f) return@drawBehind
                        drawRoundRect(
                            color = ink.copy(alpha = alpha),
                            topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                            size = androidx.compose.ui.geometry.Size(w, h),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(minOf(w, h) / 2f),
                        )
                    }
            },
        )
    }
}

/** Stronger than the default disc to distinguish both repeat modes on a dark stage. */
private const val ToggleDiscAlpha = 0.26f
private val ToggleDiscInset = 3.dp
private const val ToggleDisabledAlpha = 0.38f

/**
 * The page's ink, which is what it should have been all along.
 *
 * It was fixed light, with a note saying that what sits behind every control
 * here is album art under a dark wash rather than the app's page colour. That
 * was true of an app with one side. It is not true of one with two: the wash
 * goes up towards paper on the light side, and white letters on it are white
 * letters on white.
 *
 * What the note was really protecting against is a control landing on a bright
 * patch of a cover, and that is the veil's job — see AppBackdrop, where it is
 * denser at the bottom precisely because that is where the transport is.
 */
internal val GlassInk: Color
    @Composable get() = dev.lelonio.square.ui.theme.Ink

/** The quiet words of the player: the theme's, and on its own page more of the ink; see [PlayerInks]. */
internal val GlassInkDim: Color
    @Composable get() = dev.lelonio.square.ui.theme.InkDim

/**
 * What is written on the player's page is read by its ink and not by a darker page under it (Alessio, 22/12; see
 * [LivePage]): the quiet words have more of it than on the other pages, and those with no glass under them all of it,
 * see [BareInk]. As they are and not to a contrast: the numbers this comes to are in LETTORE-21-12.md.
 */
@Composable
internal fun PlayerInks(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = MaterialTheme.colorScheme.copy(onSurfaceVariant = GlassInk.copy(alpha = PlayerQuietInk)), content = content)

/** The times under the bar, which are the engine's to write: with all of the ink, and the shadow of the name. */
@Composable
internal fun BareInk(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = MaterialTheme.colorScheme.copy(onSurfaceVariant = GlassInk),
    typography = MaterialTheme.typography.copy(labelMedium = MaterialTheme.typography.labelMedium.withSoftShadow()),
    content = content)

/** A shadow so far out of focus that it is not one: a little of the page's own dark behind the letters, or of its white. */
@Composable
internal fun androidx.compose.ui.text.TextStyle.withSoftShadow(): androidx.compose.ui.text.TextStyle {
    val paper = if (dev.lelonio.square.ui.theme.LocalLightTheme.current) Color.White else Color.Black
    val blur = with(androidx.compose.ui.platform.LocalDensity.current) { 10.dp.toPx() }
    return copy(shadow = androidx.compose.ui.graphics.Shadow(paper.copy(alpha = 0.35f), blurRadius = blur))
}

/** How much of the ink the quiet words of the player have. On the other pages it is `QuietInk`, two thirds. */
internal const val PlayerQuietInk = 0.86f

/**
 * The film every glass surface is tinted with.
 *
 * One value, shared, because the surfaces looked like different materials when
 * each picked its own: the tab bar came out noticeably paler than the mini
 * player and the search button beside it. The app's own film by name, not the
 * scheme's `surface`: that one is a solid colour (see `solidSurface`).
 */
internal val GlassFilm: Color
    @Composable get() = dev.lelonio.square.ui.theme.glassFilm(0.10f)

/**
 * The lyrics, centre stage.
 *
 * Its own composable only so the empty and loading cases stay out of the layout
 * above: this sits where the cover would, so "no lyrics" has to occupy the same
 * space rather than collapsing the screen around it.
 */
@Composable
internal fun LyricsStage(
    lyrics: dev.lelonio.square.data.Lyrics?,
    loading: Boolean,
    positionMs: State<Long>,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    /** Bumped when somebody arrives here asking for the karaoke control. */
    expandSignal: Int,
    modifier: Modifier = Modifier,
    controlsAbove: Boolean = false,
    translate: suspend (List<String>, String) -> List<String>? =
        dev.lelonio.square.backend.lyrics.Translate::lines,
) {
    // The language the app itself is read in, which is the one to translate
    // into — not the phone's, when the two have been made to differ on purpose.
    val context = androidx.compose.ui.platform.LocalContext.current
    val target = remember(context) {
        val language = (context.applicationContext as? dev.lelonio.square.SquareApplication)
            ?.language ?: dev.lelonio.square.data.LanguageStore(context)
        language.language()
    }

    val translationScope = androidx.compose.runtime.rememberCoroutineScope()
    val translator = remember(lyrics, target, translate) {
        lyrics?.let { I13LyricsTranslation(it, target, translationScope, translate) }
    }
    DisposableEffect(translator) { onDispose { translator?.dispose() } }
    val translation = translator?.state?.collectAsStateWithLifecycle()?.value ?: I13TranslationState()
    val machine = translation.machine

    val shown = remember(lyrics, machine) {
        val answers = machine
        if (lyrics == null || answers == null) {
            lyrics
        } else {
            lyrics.copy(
                lines = lyrics.lines.mapIndexed { index, line ->
                    line.copy(translation = answers.getOrNull(index)?.takeIf { it.isNotBlank() })
                },
            )
        }
    }

    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            loading -> FluidSpinner(size = 36.dp, color = GlassInkDim)

            lyrics == null -> Text(
                stringResource(if (LocalLyricsUnheard.current) R.string.senza_rete_testi else R.string.no_lyrics),
                style = MaterialTheme.typography.bodyMedium,
                color = GlassInkDim,
                textAlign = TextAlign.Center,
            )

            else -> LyricsView(
                lyrics = shown ?: lyrics,
                positionMs = positionMs,
                isPlaying = isPlaying,
                showTranslation = translation.enabled,
                scrollIdentity = lyrics,
                controlsAbove = controlsAbove,
                onSeek = onSeek,
                // Keep words out of the translation/karaoke control column.
                modifier = Modifier.fillMaxSize().padding(end = 64.dp),
            )
        }

        // Beside the words rather than under them: a band across the panel took
        // the room the lyrics need, for a control touched once a song.
        val karaoke by dev.lelonio.square.playback.AudioEffects.karaoke
            .collectAsStateWithLifecycle()
        if (translation.failed || (translation.enabled && translation.unchanged)) {
            Column(
                Modifier.align(Alignment.TopStart).padding(start = 12.dp, end = 64.dp, top = 6.dp),
            ) {
                Text(
                    stringResource(if (translation.failed) R.string.wf_i13_translation_failed
                        else R.string.wf_i13_translation_unchanged),
                    style = MaterialTheme.typography.bodySmall,
                    color = GlassInk,
                    modifier = Modifier.semantics {
                        liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite
                    },
                )
                if (translation.failed) dev.antigravity.fluidengine.ui.fluid.FluidButton(
                    text = stringResource(R.string.wf_i13_retry_translation),
                    onClick = { translator?.setEnabled(true) },
                    style = dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle.Plain,
                )
            }
        }

        // Not with Soloist in front: its audio does not go through Fluidify's output (S6).
        val soloistFront by dev.lelonio.square.playback.SoloistFront.active.collectAsStateWithLifecycle()
        // Measure the two controls together. The dial expands upwards and takes
        // Translation with it, including throughout the height animation.
        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (lyrics != null) TranslationToggle(
                on = translation.enabled,
                busy = translation.busy,
                onChange = { translator?.setEnabled(it) },
            )
            if (SoloistPlayerEffects.available(soloistFront)) KaraokeDial(
                amount = karaoke,
                onChange = dev.lelonio.square.playback.AudioEffects::setKaraoke,
                expandSignal = expandSignal,
            )
        }
    }
}

/**
 * The Info panel: who is playing, and who made the record.
 *
 * Two pages rather than one long scroll, because they answer different
 * questions and only one of them is ever the reason the panel was opened. The
 * artist comes first: it is the page with a picture in it, and the one a
 * listener opens out of curiosity rather than to check a name.
 *
 * The switch is a pair of chips and not a third tab in the bar below. That bar
 * is about what fills the *stage* — cover or words — and this is a choice inside
 * one of its neighbours; putting it there would have made two controls that look
 * alike mean different things.
 */
@Composable
private fun InfoPanel(
    artist: dev.lelonio.square.data.ArtistInfo?,
    artistLoading: Boolean,
    credits: dev.lelonio.square.backend.spotify.SpotifyCredits.Credits?,
    creditsLoading: Boolean,
    modifier: Modifier = Modifier,
) {
    var page by rememberSaveable { mutableStateOf(InfoPage.ARTIST) }
    // One per page, and the active one drives the fade at the foot. Shared, the
    // credits would open wherever the biography had been left.
    val artistScroll = rememberScrollState()
    val creditsScroll = rememberScrollState()
    val scroll = if (page == InfoPage.ARTIST) artistScroll else creditsScroll

    Column(modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            val artistLabel = stringResource(R.string.artist)
            val creditsLabel = stringResource(R.string.credits)
            TabsGround {
                LensAwake {
                    dev.antigravity.fluidengine.ui.fluid.FluidGlassTabs(
                        options = InfoPage.entries,
                        selected = page,
                        onSelect = { page = it },
                        size = dev.antigravity.fluidengine.ui.fluid.FluidGlassTabsSize.Large,
                        label = { if (it == InfoPage.ARTIST) artistLabel else creditsLabel },
                    )
                }
            }
        }

        // Where the panel ends, it ends by fading.
        //
        // The scroller clips, so the content used to be sheared off in a
        // straight line under the buttons — a cut edge, on a screen made of a
        // material whose whole argument is that edges are soft. The mask runs
        // on the *outside* of the scroller, so the ramp stays welded to the
        // viewport instead of scrolling away with the text, and it covers both
        // pages and the change between them.
        //
        // The offscreen layer is not optional. `DstIn` multiplies the alpha of
        // everything already drawn beneath it, so without a buffer of its own
        // this would take a rectangular bite out of the cover, the Canvas and
        // the veil as well.
        //
        // The foot retreats when there is nothing left to scroll: a fade held
        // over the last line for ever is a line permanently dimmed, which reads
        // as a rendering fault rather than as depth.
        val tail by animateFloatAsState(
            targetValue = if (scroll.canScrollForward) 1f else 0.18f,
            animationSpec = FluidMotion.crossFade(180),
            label = "infoTail",
        )
        androidx.compose.animation.AnimatedContent(
            targetState = page,
            transitionSpec = {
                // The same short vertical swap the library's chips make: the
                // pages are siblings, so nothing about the change is sideways.
                (androidx.compose.animation.fadeIn(FluidMotion.fadeIn(200)) +
                    androidx.compose.animation.slideInVertically(FluidMotion.intOffset()) { it / 14 })
                    .togetherWith(androidx.compose.animation.fadeOut(FluidMotion.fadeOut(110)))
            },
            label = "info page",
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val head = InfoHeadFade.toPx()
                    val foot = InfoFootFade.toPx()
                    // Clamped gradients: above `endY` the brush stays black and
                    // holds, below `startY` likewise, so two full-size rects are
                    // the whole mask.
                    val enter = Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to Color.Black,
                        startY = 0f,
                        endY = head,
                    )
                    onDrawWithContent {
                        drawContent()
                        drawRect(brush = enter, blendMode = BlendMode.DstIn)
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Black,
                                1f to Color.Black.copy(alpha = 1f - tail),
                                startY = size.height - foot,
                                endY = size.height,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                },
        ) { current ->
            when (current) {
                InfoPage.ARTIST -> androidx.compose.animation.AnimatedContent(
                    targetState = artist,
                    // By artist, not by object: the Web API half arrives a beat
                    // after the access point's and rewrites the same page, and
                    // animating that would be the page flinching at its own
                    // follower count.
                    contentKey = { it?.uri },
                    transitionSpec = {
                        (androidx.compose.animation.fadeIn(FluidMotion.fadeIn(260)) +
                            androidx.compose.animation.slideInVertically(FluidMotion.intOffset()) { it / 16 })
                            .togetherWith(androidx.compose.animation.fadeOut(FluidMotion.fadeOut(150)))
                    },
                    label = "artist",
                    modifier = Modifier.fillMaxSize(),
                ) { current ->
                    ArtistInfoView(
                        artist = current,
                        loading = artistLoading,
                        modifier = Modifier.fillMaxSize(),
                        scroll = artistScroll,
                    )
                }

                InfoPage.CREDITS -> CreditsView(
                    credits = credits,
                    loading = creditsLoading,
                    modifier = Modifier.fillMaxSize(),
                    scroll = creditsScroll,
                )
            }
        }
    }
}

/** How far the panel's content dissolves as it passes under the buttons. */
private val InfoHeadFade = 28.dp

/** And at the foot, where it has a little further to go before it is gone. */
private val InfoFootFade = 34.dp

/**
 * How long the chrome takes to fold away, and to come back.
 *
 * Out is quicker than in, and the fade quicker than either: leaving should feel
 * like getting out of the way, arriving like something placing itself. The veil
 * lifts over four hundred, so by the time the picture is open the controls have
 * been gone for a moment rather than dissolving inside it.
 */
private const val CHROME_OUT_MS = 240

private const val CHROME_IN_MS = 320

private const val CHROME_FADE_MS = 150

/**
 * How much of the veil survives immersion.
 *
 * Not zero. The song's name and its progress stay on screen, and a Canvas
 * graded near-white would take them with it — a fifth of the shade is what a
 * white frame needs and what a dark one does not notice.
 */
internal const val IMMERSIVE_VEIL = 0.22f

private enum class InfoPage { ARTIST, CREDITS }
