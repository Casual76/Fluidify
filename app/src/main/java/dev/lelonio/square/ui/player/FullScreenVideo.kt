package dev.lelonio.square.ui.player

import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import com.adamglin.PhosphorIcons
import dev.lelonio.square.R
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.windowInsetsPadding
import dev.lelonio.square.ui.components.RoundGlassButton
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretDown
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop

/**
 * The video, and nothing else, for a phone held on its side.
 *
 * Turning the screen while something is playing is how everybody asks for a
 * video to fill the display, so that is what it does. What it is not is a
 * second player: the same session is playing, and the controls here are the
 * same ones, so this is a way of looking at what is already happening.
 *
 * The controls are drawn over the picture and fade out of the way, because in
 * this orientation the picture is the whole point; a tap brings them back.
 */
@Composable
fun FullScreenVideo(
    player: Player,
    attachKey: Any?,
    state: PlaybackState,
    positionMs: State<Long>,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    /** Leaves the full screen, and not the video. */
    onClose: () -> Unit,
) {
    // Back is a way out of here before it is a way out of the app (G2-28): the
    // phone was turned from the library, and the picture took the whole of it.
    androidx.activity.compose.BackHandler(onBack = onClose)

    // The video's own shape, so it is fitted rather than stretched. A default
    // until the first frame reports one: the alternative is a black screen
    // that jumps as soon as the decoder speaks.
    var ratio by remember { mutableFloatStateOf(16f / 9f) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) {
                    ratio = size.width * size.pixelWidthHeightRatio / size.height
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    var showControls by remember { mutableStateOf(true) }
    val spoken = rememberTouchExploration()
    LaunchedEffect(spoken) { if (spoken) showControls = true }

    // Out of the way on their own, the way every video player does it. Only
    // while something is playing: paused, the controls are what the listener
    // is looking for.
    //
    // The position is only a key in four-second steps, and read through a derived state so that
    // this screen recomposes at those steps and not on every tick of the clock.
    val positionStep by remember { androidx.compose.runtime.derivedStateOf { positionMs.value / 4000 } }
    // Never while TalkBack is reading them out: a control that leaves while the finger
    // is on its way to it is a control that is not there.
    LaunchedEffect(showControls, state.isPlaying, positionStep, spoken) {
        if (showControls && state.isPlaying && !spoken) {
            kotlinx.coroutines.delay(CONTROLS_LINGER_MS)
            showControls = false
        }
    }

    // What the glass refracts here is the black behind the picture, recorded on
    // its own: a pane cannot sample a protected video, and asking it to would
    // leave the discs empty. Asked for nothing, it took the app's page: with the
    // light theme the discs were pale and their white signs went with them (G2-8).
    val stage = rememberGlassBackdrop()

    // The status bar and the gesture pill go away with everything else.
    //
    // A phone turned on its side to watch something is not showing a page any
    // more, and leaving the system's own furniture on top of the picture is the
    // difference between a video player and a video in a window. Put back on
    // the way out, whatever the way out was.
    val context = androidx.compose.ui.platform.LocalContext.current
    DisposableEffect(context) {
        val window = (context as? android.app.Activity)?.window
        val controller = window?.let {
            androidx.core.view.WindowCompat.getInsetsController(it, it.decorView)
        }
        controller?.systemBarsBehavior =
            androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
    }

    androidx.compose.runtime.CompositionLocalProvider(
        LocalGlassBackdrop provides stage,
        LocalFluidCanvasBackdrop provides stage,
    ) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        // The recorded layer holds the black and nothing else, and it has to be
        // a sibling of the controls rather than their parent: a pane drawn
        // inside the layer it samples asks the render tree to draw itself to
        // draw itself, and the stack runs out.
        Box(
            Modifier
                .fillMaxSize()
                .glassBackdropSource(stage)
                .background(Color.Black),
        )

        // Whole, with black at the sides where the shapes differ (G2-9). Made as wide as the
        // screen whatever its height, a film lost a fifth of itself above and below on a long
        // phone: heads, and the subtitles.
        VideoSurface(player, attachKey, Modifier.aspectRatio(ratio).testTag("fullscreen-picture"))

        // The picture's own press, under the controls and not around them: named, and a
        // thing of its own for TalkBack, which read the whole screen as one button.
        val pictureName = stringResource(R.string.lettore_video)
        val pictureAction = stringResource(R.string.lettore_video_controls)
        Box(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = pictureName }
                .clickable(interactionSource = null, indication = null, onClickLabel = pictureAction) {
                    showControls = spoken || !showControls
                },
        )

        // A wash over the picture while the controls are up, so white text and
        // white glass have something to sit on. It goes with them.
        androidx.compose.animation.AnimatedVisibility(
            visible = showControls,
            enter = androidx.compose.animation.fadeIn(
                FluidMotion.fadeIn(180),
            ),
            exit = androidx.compose.animation.fadeOut(
                FluidMotion.fadeOut(220),
            ),
            modifier = Modifier.fillMaxSize(),
        ) {
            // Densest where the words are: at an even third, a title over a white frame
            // was read at 2.4:1 and the artist under it at 2.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.68f),
                            0.34f to Color.Black.copy(alpha = 0.35f),
                            0.5f to Color.Black.copy(alpha = 0.35f),
                            0.72f to Color.Black.copy(alpha = 0.70f),
                            1f to Color.Black.copy(alpha = 0.76f),
                        ),
                    ),
            )
        }

        // What is playing, at the top, with the controls: on a screen with no
        // cover and no page around it, this is the only thing naming the song.
        androidx.compose.animation.AnimatedVisibility(
            visible = showControls,
            enter = androidx.compose.animation.fadeIn(
                FluidMotion.fadeIn(180),
            ),
            exit = androidx.compose.animation.fadeOut(
                FluidMotion.fadeOut(220),
            ),
            modifier = Modifier.align(Alignment.TopStart),
        ) {
            Row(
                Modifier
                    // The camera is at one end of the row when a phone is on its side.
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(horizontal = 28.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundGlassButton(size = 48.dp, onClick = onClose) {
                    Icon(
                        PhosphorIcons.Regular.CaretDown,
                        contentDescription = stringResource(R.string.lettore_video_close),
                        tint = Color.White,
                    )
                }
                Column(Modifier.weight(1f, fill = false)) {
                    Text(
                        state.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    Text(
                        state.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = showControls,
            enter = androidx.compose.animation.fadeIn(
                FluidMotion.fadeIn(180),
            ),
            exit = androidx.compose.animation.fadeOut(
                FluidMotion.fadeOut(220),
            ),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides Color.White,
        ) {
        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(horizontal = 28.dp, vertical = 20.dp),
        ) {
            // The vertical player's own bar and its own discs of glass. Same
            // controls, same material: turning the phone changes where they sit
            // on the screen, not what the app is made of.
            PlaybackScrubber(positionMs, state.durationMs, onSeek, resetKey = state.mediaId)

            Spacer(Modifier.height(10.dp))

            Controls(
                state = state,
                onTogglePlay = onTogglePlay,
                onNext = onNext,
                onPrevious = onPrevious,
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
            )
        }
        }
        }
    }
    }
}

/** Whether TalkBack is exploring the screen by touch, now. */
@Composable
private fun rememberTouchExploration(): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    val manager = remember(context) {
        context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
    }
    var on by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = android.view.accessibility.AccessibilityManager.TouchExplorationStateChangeListener { on = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return on
}

/** How long the controls stay up before getting out of the picture. */
private const val CONTROLS_LINGER_MS = 3_500L
