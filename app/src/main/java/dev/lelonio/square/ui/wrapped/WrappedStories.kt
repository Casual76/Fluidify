package dev.lelonio.square.ui.wrapped

import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.Pause
import com.adamglin.phosphoricons.fill.Play
import com.adamglin.phosphoricons.regular.CaretLeft
import com.adamglin.phosphoricons.regular.Check
import com.adamglin.phosphoricons.regular.Export
import com.adamglin.phosphoricons.regular.Queue
import com.adamglin.phosphoricons.regular.CaretRight
import com.adamglin.phosphoricons.regular.SpeakerHigh
import com.adamglin.phosphoricons.regular.SpeakerSlash
import com.adamglin.phosphoricons.regular.X
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidLiveBackground
import dev.antigravity.fluidengine.ui.fluid.FluidLiveBackgroundCanvas
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.output.rememberFluidShareImageRenderer
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.lelonio.square.R
import dev.lelonio.square.data.wrapped.WrappedFeed
import dev.lelonio.square.ui.components.Artwork
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat

/** How long a story stays before the next one, unless paused or held (Square's measure). */
private const val STORY_MS = 7_000L

/** Spotify's near-black, for a story that names no ground of its own. */
private const val GROUND_FALLBACK = 0xFF121212L

/** The words' colour when a story names none: Spotify's lilac. */
private const val ACCENT_FALLBACK = 0xFFA1A2F7L

/** The widest a story's words run, so a tablet in landscape reads them as a phone does. */
private val READING_WIDTH = 520.dp

/**
 * The year's Wrapped, one story at a time, over everything.
 *
 * Square shows Spotify's stories in a dialog of its own (`WrappedStories.kt`, `e5aff719`, Lelonio,
 * GPL-3.0-or-later): a tap on the right goes on, on the left goes back, a finger held down holds
 * the story, a pill at the foot plays the song. Fluidify keeps the gestures and the words, and draws
 * the rest with the engine:
 * - Spotify's own Rive backgrounds are not fetched or played: under the words is the engine's live
 *   background ([FluidLiveBackgroundCanvas], the aurora) in the story's colours, which stops by
 *   itself with reduced motion, battery saver and the app out of sight;
 * - the type is the engine's (Inter), at Spotify's sizes, instead of Roboto Flex;
 * - the movement is the engine's ([FluidMotion]) and none of it is drawn with reduced motion;
 * - the stories can be paused and muted with a button, and stepped through with TalkBack's actions
 *   (with TalkBack on they do not move on by themselves; otherwise they wait as long as the
 *   system's "time to take action" asks);
 * - the music is [WrappedAudio], which never touches the queue and holds the audio focus only
 *   while it sounds;
 * - out of sight (screen off, another app) the stories close: their music stops and gives the
 *   focus back, so the song from before them is free to play again.
 *
 * [songAddsToQueue]: the song pill adds the song to the queue and the stories stay open, instead
 * of closing them and playing it (see [WRAPPED_SONG_ADDS_TO_QUEUE]).
 */
@Composable
fun WrappedStories(
    stories: List<WrappedFeed.Story>,
    year: Int,
    onPlaySong: (WrappedFeed.Song) -> Unit,
    onDismiss: () -> Unit,
    songAddsToQueue: Boolean = WRAPPED_SONG_ADDS_TO_QUEUE,
) {
    if (stories.isEmpty()) return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        StoriesWindow(stories, year, onPlaySong, onDismiss, songAddsToQueue)
    }
}

/**
 * What the song pill at the foot of a story does. True (Alessio, 4/12): it adds the song to the
 * queue and the stories go on, so whatever was playing before them is not replaced. False: it
 * closes the stories and plays the song, replacing the queue like a song tapped anywhere else.
 */
const val WRAPPED_SONG_ADDS_TO_QUEUE = true

@Composable
private fun StoriesWindow(
    stories: List<WrappedFeed.Story>,
    year: Int,
    onPlaySong: (WrappedFeed.Song) -> Unit,
    onDismiss: () -> Unit,
    songAddsToQueue: Boolean,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val haptics = LocalFluidHaptics.current
    val motion = LocalFluidMotionPolicy.current
    val reduced = motion.reducedMotion
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    var shownIndex by rememberSaveable { mutableStateOf(0) }
    val index = shownIndex.coerceIn(0, stories.lastIndex)
    val story = stories[index]
    // Paused with the button: a decision, so it holds the music too.
    var paused by rememberSaveable { mutableStateOf(false) }
    // Held under a finger: a look, so the music goes on (as in Spotify).
    var held by remember { mutableStateOf(false) }
    var muted by rememberSaveable { mutableStateOf(false) }
    var resumed by remember { mutableStateOf(true) }
    var progress by remember { mutableFloatStateOf(0f) }

    val accessibility = remember { context.getSystemService(AccessibilityManager::class.java) }
    var talkBack by remember { mutableStateOf(accessibility?.isTouchExplorationEnabled == true) }
    DisposableEffect(accessibility) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { talkBack = it }
        accessibility?.addTouchExplorationStateChangeListener(listener)
        onDispose { accessibility?.removeTouchExplorationStateChangeListener(listener) }
    }
    val storyMillis = remember(accessibility) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && accessibility != null) {
            accessibility.getRecommendedTimeoutMillis(STORY_MS.toInt(), AccessibilityManager.FLAG_CONTENT_TEXT).toLong()
        } else {
            STORY_MS
        }.coerceAtLeast(STORY_MS)
    }

    // The window comes up from the bottom and goes back down; with reduced motion it is simply there.
    val shown = remember { Animatable(if (reduced) 1f else 0f) }
    var closing by remember { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        haptics.play(FluidHapticEvent.Open)
        if (!reduced) shown.animateTo(1f, FluidMotion.smooth())
    }
    fun close() {
        if (closing) return
        closing = true
        haptics.play(FluidHapticEvent.Close)
        scope.launch {
            if (!reduced) shown.animateTo(0f, FluidMotion.standard())
            onDismiss()
        }
    }

    fun go(to: Int) {
        if (closing) return
        when {
            to < 0 -> progress = 0f
            to > stories.lastIndex -> close()
            else -> {
                progress = 0f
                shownIndex = to
            }
        }
    }

    // Relative to the story on screen when it is called, not when it was composed: the gesture
    // detector and the accessibility actions outlive a composition.
    fun step(delta: Int) = go(shownIndex.coerceIn(0, stories.lastIndex) + delta)

    BackHandler(enabled = !closing) { close() }

    // A story as a picture (Alessio, 4/12): drawn off screen by the engine, then Android's share
    // sheet. Only on the listener's tap; one at a time.
    val renderer = rememberFluidShareImageRenderer()
    var sharing by remember { mutableStateOf(false) }
    val shareTitle = stringResource(R.string.wrapped_share)
    val shareFailed = stringResource(R.string.wrapped_share_failed)
    val shareHeading = stringResource(R.string.wrapped_title, year)
    val signature = stringResource(R.string.app_name)
    fun share() {
        if (sharing || closing) return
        sharing = true
        val shown = stories[shownIndex.coerceIn(0, stories.lastIndex)]
        scope.launch {
            try {
                val file = WrappedShare.render(renderer, shown, year, shareHeading, signature)
                WrappedShare.share(context, file, shareTitle)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failed: Exception) {
                android.util.Log.w("FluidifyWrapped", "share: ${failed.javaClass.simpleName}")
                android.widget.Toast.makeText(context, shareFailed, android.widget.Toast.LENGTH_SHORT).show()
            } finally {
                sharing = false
            }
        }
    }

    // The songs added from the pill while the stories are open: once each, said on the pill.
    var queued by rememberSaveable { mutableStateOf(listOf<String>()) }

    val audio = remember { WrappedAudio(context, scope) }
    DisposableEffect(audio) { onDispose { audio.release() } }
    LaunchedEffect(story.audio) {
        audio.play(story.audio)
        audio.prefetch(stories.getOrNull(index + 1)?.audio)
    }
    LaunchedEffect(paused) { audio.setPaused(paused) }
    LaunchedEffect(muted) { audio.setMuted(muted) }

    // Covered for a moment (the notification shade, a dialog), the clock waits. Out of sight
    // (screen off, another app), the stories close: holding the music, and the focus with it,
    // while nobody is reading them would keep the listener's own song from playing.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (event == Lifecycle.Event.ON_STOP && !closing) {
                closing = true
                audio.release()
                onDismiss()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // The clock of the story on screen: read from the frames, so a pause stops it where it is and
    // the system's animation scale does not change how long a story is read for.
    val running = !paused && !held && resumed && !talkBack && !closing
    LaunchedEffect(index, running) {
        if (!running) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (true) {
            val now = withFrameMillis { it }
            progress = (progress + (now - last).toFloat() / storyMillis).coerceAtMost(1f)
            last = now
            if (progress >= 1f) {
                step(1)
                break
            }
        }
    }

    val ground by animateColorAsState(Color(story.ground ?: GROUND_FALLBACK), FluidMotion.color(), label = "wrappedGround")
    val accentValue = story.accent?.let(::Color) ?: readableOn(Color(story.ground ?: GROUND_FALLBACK), Color(ACCENT_FALLBACK))
    val accent by animateColorAsState(accentValue, FluidMotion.color(), label = "wrappedAccent")
    val ink = readableOn(ground, Color.White)

    // The status and navigation bars' icons, readable on the story's own ground.
    val window = (view.parent as? DialogWindowProvider)?.window
    val lightGround = ground.luminance() > 0.5f
    LaunchedEffect(window, lightGround) {
        window ?: return@LaunchedEffect
        window.setDimAmount(0f)
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = lightGround
            isAppearanceLightNavigationBars = lightGround
        }
    }

    // Pulled down past the top of the story, the stories go; let go early, they come back.
    val closeDistance = with(androidx.compose.ui.platform.LocalDensity.current) { CLOSE_PULL.toPx() }
    val pullToClose = remember(closeDistance) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Pushed back up while pulled: the pull gives way first.
                if (drag > 0f && available.y < 0f) {
                    val used = maxOf(available.y, -drag)
                    drag += used
                    return Offset(0f, used)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f || closing) return Offset.Zero
                drag += available.y
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (drag <= 0f) return Velocity.Zero
                if (drag > closeDistance || available.y > CLOSE_FLING) {
                    close()
                } else {
                    val back = Animatable(drag)
                    back.animateTo(0f, FluidMotion.pixels()) { drag = value }
                }
                return available
            }
        }
    }

    val next = stringResource(R.string.wrapped_next)
    val previous = stringResource(R.string.wrapped_previous)
    val pauseLabel = stringResource(if (paused) R.string.wrapped_resume else R.string.wrapped_pause)
    val closeLabel = stringResource(R.string.wrapped_close)
    val paneTitle = stringResource(R.string.wrapped_title, year)

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = shown.value
                translationY = (1f - p) * size.height + drag
                alpha = if (reduced) 1f else (0.4f + 0.6f * p)
            }
            .semantics {
                this.paneTitle = paneTitle
                customActions = listOf(
                    CustomAccessibilityAction(next) { step(1); true },
                    CustomAccessibilityAction(previous) { step(-1); true },
                    CustomAccessibilityAction(pauseLabel) { paused = !paused; true },
                    CustomAccessibilityAction(closeLabel) { close(); true },
                )
            },
    ) {
        StoryGround(ground = ground, accent = accent, modifier = Modifier.fillMaxSize())

        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .pointerInput(stories.size, rtl) {
                    detectTapGestures(
                        onPress = {
                            held = true
                            tryAwaitRelease()
                            held = false
                        },
                        onTap = { at ->
                            val start = at.x < size.width / 3f
                            val back = if (rtl) at.x > size.width * 2f / 3f else start
                            haptics.play(FluidHapticEvent.Tap)
                            step(if (back) -1 else 1)
                        },
                    )
                }
                .nestedScroll(pullToClose),
        ) {
            ProgressBars(count = stories.size, index = index, progress = { progress }, ink = ink)
            TopRow(
                year = year,
                ink = ink,
                paused = paused,
                muted = muted,
                hasMusic = story.audio != null,
                onPause = { paused = !paused },
                onMute = { muted = !muted },
                onClose = ::close,
                onShare = ::share,
                sharing = sharing,
                pauseLabel = pauseLabel,
                closeLabel = closeLabel,
            )
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                key(story.id) {
                    StoryPage(story = story, accent = accent, ground = ground, reduced = reduced)
                }
            }
            story.song?.let { song ->
                SongPill(song = song, ink = ink, addsToQueue = songAddsToQueue, queued = song.uri in queued, onPlay = {
                    if (songAddsToQueue) {
                        if (song.uri !in queued) {
                            haptics.play(FluidHapticEvent.Confirm)
                            queued = queued + song.uri
                            onPlaySong(song)
                        }
                    } else {
                        closing = true
                        audio.handOver()
                        onPlaySong(song)
                        onDismiss()
                    }
                })
            }
            // With TalkBack the taps on the sides are not there to be found: two buttons are.
            if (talkBack) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    RoundButton(PhosphorIcons.Regular.CaretLeft, previous, ink, onClick = { step(-1) })
                    RoundButton(PhosphorIcons.Regular.CaretRight, next, ink, onClick = { step(1) })
                }
            }
        }
    }
}

/**
 * The page under a story: the engine's aurora in the story's colours, Spotify's ground with its
 * accent drifting slowly over it. The engine reads its colours from the theme, so the theme is
 * given the story's for this one drawing (see FY-11 in `docs/piano-4.0/wrapped/RICHIESTE-FY.md`).
 */
@Composable
internal fun StoryGround(ground: Color, accent: Color, modifier: Modifier = Modifier, intensity: Float = 0.55f) {
    val scheme = MaterialTheme.colorScheme
    MaterialTheme(colorScheme = scheme.copy(background = ground, primary = accent)) {
        FluidLiveBackgroundCanvas(
            background = FluidLiveBackground.Aurora,
            modifier = modifier,
            intensity = intensity,
        )
    }
}

@Composable
private fun ProgressBars(count: Int, index: Int, progress: () -> Float, ink: Color) {
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        repeat(count) { n ->
            Box(
                Modifier
                    .weight(1f)
                    .height(3.dp)
                    .clip(FluidCapsuleShape)
                    .background(ink.copy(alpha = 0.28f)),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val fill = when {
                                n < index -> 1f
                                n == index -> progress()
                                else -> 0f
                            }
                            scaleX = fill
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                        }
                        .background(ink),
                )
            }
        }
    }
}

@Composable
private fun TopRow(
    year: Int,
    ink: Color,
    paused: Boolean,
    muted: Boolean,
    hasMusic: Boolean,
    onPause: () -> Unit,
    onMute: () -> Unit,
    onClose: () -> Unit,
    onShare: () -> Unit,
    sharing: Boolean,
    pauseLabel: String,
    closeLabel: String,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.wrapped_title, year),
            style = MaterialTheme.typography.titleMedium,
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (hasMusic) {
            RoundButton(
                if (muted) PhosphorIcons.Regular.SpeakerSlash else PhosphorIcons.Regular.SpeakerHigh,
                stringResource(if (muted) R.string.wrapped_unmute else R.string.wrapped_mute),
                ink,
                onMute,
            )
        }
        RoundButton(
            PhosphorIcons.Regular.Export,
            stringResource(R.string.wrapped_share),
            ink,
            enabled = !sharing,
            onClick = onShare,
        )
        RoundButton(if (paused) PhosphorIcons.Fill.Play else PhosphorIcons.Fill.Pause, pauseLabel, ink, onPause)
        RoundButton(PhosphorIcons.Regular.X, closeLabel, ink, onClose)
    }
}

@Composable
private fun RoundButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    ink: Color,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    // 48 dp: the smallest target Android's accessibility guidelines ask for.
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .fluidPressable(onClick = onClick, enabled = enabled, role = Role.Button, feedback = FluidPressFeedback.ExpandRound)
            .semantics { contentDescription = label }
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(ink.copy(alpha = 0.14f)))
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
    }
}

/**
 * The words of a story, entering one after another. What TalkBack reads is the whole story at
 * once, in order, as a polite announcement when it changes.
 */
@Composable
private fun StoryPage(story: WrappedFeed.Story, accent: Color, ground: Color, reduced: Boolean) {
    val numbers = remember { NumberFormat.getIntegerInstance() }
    val spoken = remember(story) { WrappedFeed.spoken(story) { numbers.format(it) } }
    val stepMillis = (STAGGER_MS * LocalFluidMotionPolicy.current.specScale).toLong()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screen = maxHeight
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        Column(
            Modifier
                .widthIn(max = READING_WIDTH)
                .fillMaxWidth()
                .heightIn(min = screen)
                .padding(horizontal = 24.dp, vertical = 16.dp)
                // One node, read whole: the lines one by one would be a dozen swipes per story.
                .clearAndSetSemantics {
                    contentDescription = spoken
                    liveRegion = LiveRegionMode.Polite
                },
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            story.blocks.forEachIndexed { n, block ->
                Entering(delayMillis = stepMillis * n, reduced = reduced) {
                    when (block) {
                        is WrappedFeed.Block.Count -> CountUp(block.value, accent, reduced, Modifier.fillMaxWidth())
                        is WrappedFeed.Block.Line -> StoryLine(block, accent, ground)
                        is WrappedFeed.Block.Row -> StoryRow(block, accent, ground)
                        is WrappedFeed.Block.Covers -> StoryCovers(block.urls)
                    }
                }
            }
        }
        }
    }
}

private const val STAGGER_MS = 90L

/** How far a pull past the top takes the stories down before letting go closes them. */
private val CLOSE_PULL = 120.dp

/** Or how fast, in pixels a second. */
private const val CLOSE_FLING = 1_800f

/** A block that rises into place after the ones above it; with reduced motion, already there. */
@Composable
private fun Entering(delayMillis: Long, reduced: Boolean, content: @Composable () -> Unit) {
    val p = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (reduced) return@LaunchedEffect
        delay(delayMillis)
        p.animateTo(1f, FluidMotion.smooth())
    }
    Box(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = p.value.coerceIn(0f, 1f)
                translationY = (1f - p.value) * 24.dp.toPx()
            },
    ) { content() }
}

/**
 * Spotify's type scale, from its 1 (largest) to its 9, a step smaller than the numbers suggest
 * (Square's measure). Out of the engine's scale on purpose: these are the story's own sizes, so
 * they are written as copies of the nearest engine style (the rule on type in the engine's
 * `regole.md`).
 */
private fun sizeOf(style: Int): TextUnit = when (style) {
    1 -> 56.sp
    2 -> 46.sp
    3 -> 38.sp
    4 -> 28.sp
    5 -> 22.sp
    6 -> 19.sp
    7 -> 16.sp
    8 -> 15.sp
    else -> 13.sp
}

@Composable
private fun storyStyle(size: TextUnit, weight: Int) = (
    if (size.value >= 20f) MaterialTheme.typography.displayLarge else MaterialTheme.typography.bodyLarge
    ).copy(
    fontSize = size,
    lineHeight = size * 1.1f,
    fontWeight = FontWeight(weight.coerceIn(100, 900)),
)

@Composable
internal fun StoryLine(line: WrappedFeed.Block.Line, accent: Color, ground: Color) {
    val color = line.color?.let(::Color) ?: accent
    val box = line.box
    val shadowed = box == null && color.luminance() > 0.5f && ground.luminance() < 0.5f
    Text(
        line.text,
        color = color,
        style = storyStyle(sizeOf(line.style), line.weight).copy(
            shadow = if (shadowed) Shadow(Color.Black.copy(alpha = 0.35f), blurRadius = 14f) else null,
        ),
        textAlign = if (line.centered) TextAlign.Center else TextAlign.Start,
        modifier = Modifier
            .fillMaxWidth()
            .wrapIn(box),
    )
}

/** Spotify's pill behind a line or a row, at its own colour, corner and padding. */
private fun Modifier.wrapIn(box: WrappedFeed.Pill?, extraVertical: Dp = 0.dp): Modifier =
    if (box == null) {
        this
    } else {
        this
            .clip(ContinuousCornerShape(box.radius.dp))
            .background(Color(box.color))
            .padding(horizontal = box.horizontal.dp, vertical = box.vertical.dp + extraVertical)
    }

@Composable
internal fun StoryRow(row: WrappedFeed.Block.Row, accent: Color, ground: Color) {
    val ink = if (row.box != null) readableOn(Color(row.box.color), accent) else accent
    Row(
        Modifier.fillMaxWidth().wrapIn(row.box, extraVertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            row.rank,
            color = ink,
            style = storyStyle(22.sp, 400),
            textAlign = TextAlign.Center,
            modifier = Modifier.width(36.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                row.name,
                color = ink,
                style = storyStyle(19.sp, 800),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            row.detail?.let {
                Text(it, color = ink, style = storyStyle(15.sp, 400), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun StoryCovers(urls: List<String>) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
        if (urls.size == 1) {
            Artwork(url = urls.first(), title = "", modifier = Modifier.size(220.dp), corner = FluidRadius.Card, decodeSize = 220.dp)
        } else {
            urls.take(4).forEach { url ->
                Artwork(url = url, title = "", modifier = Modifier.size(72.dp), corner = FluidRadius.Small, decodeSize = 72.dp)
            }
        }
    }
}

/** The minutes, counted up from nothing as the story opens; with reduced motion, the number. */
@Composable
internal fun CountUp(value: Long, accent: Color, reduced: Boolean, modifier: Modifier = Modifier) {
    val shown = remember { Animatable(if (reduced) value.toFloat() else 0f) }
    val scale = LocalFluidMotionPolicy.current.specScale
    LaunchedEffect(value, reduced) {
        if (reduced) {
            shown.snapTo(value.toFloat())
        } else {
            shown.animateTo(value.toFloat(), tween((COUNT_MS * scale).toInt(), easing = FluidMotion.EaseOut))
        }
    }
    val numbers = remember { NumberFormat.getIntegerInstance() }
    Text(
        numbers.format(shown.value.toLong()),
        color = accent,
        style = storyStyle(72.sp, 800).copy(fontFeatureSettings = "tnum"),
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = modifier,
    )
}

private const val COUNT_MS = 1_800

@Composable
private fun SongPill(song: WrappedFeed.Song, ink: Color, addsToQueue: Boolean, queued: Boolean, onPlay: () -> Unit) {
    val playLabel = stringResource(
        when {
            queued -> R.string.wrapped_song_queued
            addsToQueue -> R.string.wrapped_queue_song
            else -> R.string.wrapped_play_song
        },
        song.name,
    )
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .widthIn(max = READING_WIDTH)
            .fillMaxWidth()
            .clip(FluidCapsuleShape)
            .background(ink.copy(alpha = 0.12f))
            .fluidPressable(onClick = onPlay, enabled = !queued, role = Role.Button)
            .semantics(mergeDescendants = true) {
                contentDescription = playLabel
                // Said when it changes to «… added to the queue».
                liveRegion = LiveRegionMode.Polite
            }
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(
            url = song.cover,
            title = song.name,
            modifier = Modifier.size(40.dp).clip(CircleShape),
            corner = 20.dp,
            decodeSize = 40.dp,
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                song.name,
                color = ink,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (song.artist.isNotBlank()) {
                Text(
                    song.artist,
                    color = ink.copy(alpha = 0.72f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            when {
                queued -> PhosphorIcons.Regular.Check
                addsToQueue -> PhosphorIcons.Regular.Queue
                else -> PhosphorIcons.Fill.Play
            },
            contentDescription = null,
            tint = ink,
            modifier = Modifier.padding(end = 10.dp).size(20.dp),
        )
    }
}

/** [preferred] if it reads on [ground] (4.5:1), otherwise black or white, whichever does. */
internal fun readableOn(ground: Color, preferred: Color): Color {
    fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f
        val lb = b.luminance() + 0.05f
        return if (la > lb) la / lb else lb / la
    }
    if (contrast(preferred, ground) >= 4.5f) return preferred
    return if (contrast(Color.White, ground) >= contrast(Color.Black, ground)) Color.White else Color.Black
}
