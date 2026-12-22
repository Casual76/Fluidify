/*
 * Adapted from Convx (GPL-3.0), ui/player/FloatingMiniPlayer.kt.
 * https://github.com/cosmictaserdev-creator/Convx
 *
 * Their accessory strip, with their sizes, their press response, their glow and
 * their swipe-to-skip, driven by this app's own playback state instead of
 * Convx's PlayerConnection. What is gone is what belonged to their app and not
 * to the shape of the thing: listen-together, the tablet pill that scales with
 * its height, the queue and lyrics buttons, and the preference keys behind the
 * gesture. The rest is theirs.
 */

package dev.lelonio.square.ui.player

import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleAction
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.FluidProgressBar
import dev.antigravity.fluidengine.ui.fluid.LocalFluidIconSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.glassSurface
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.Pause
import com.adamglin.phosphoricons.fill.Play
import com.adamglin.phosphoricons.fill.SkipForward
import dev.lelonio.square.R
import dev.antigravity.fluidengine.ui.glass.interaction.GlassTouchHighlight
import dev.lelonio.square.ui.components.Artwork
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import com.adamglin.phosphoricons.regular.Devices
import dev.lelonio.square.ui.components.BufferingRing
import dev.lelonio.square.ui.theme.AccentShapes

/** Keep the 56 dp band. The tap target extends almost to its rim. */
private val ArtSize = 40.dp
private val ControlSize = 52.dp

/**
 * What is playing, as the bar's accessory.
 *
 * The pill above the tabs when the bar is open and one of the three things on
 * the row when it has folded — the bar decides which, this only draws it.
 */
@Composable
fun FloatingMiniPlayer(
    state: PlaybackState,
    positionMs: State<Long>,
    modifier: Modifier = Modifier,
    contentColor: androidx.compose.ui.graphics.Color = MiniPlayerInk,
    /** Folded: the strip has room for the song and one button, nothing else. */
    inline: Boolean = false,
    reactiveVisible: Boolean = true,
    /**
     * Whether the pill wears its own pane over the light that follows the
     * music. False for the copy inside the travelling surface, which is a
     * picture of the pill and is already inside glass.
     */
    glass: Boolean = false,
    /**
     * The device the music is coming out of, when it is not this one.
     *
     * The pill is the only thing on screen while the listener is anywhere but
     * the player, so it is the only place this fact can be told in time to be
     * useful: the buttons here already drive a speaker in another room, and
     * without a word about it they read as broken — pressed, and nothing
     * happens in your hand.
     */
    playingOn: String? = null,
    onClick: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    /**
     * Whether this pill answers to a finger.
     *
     * False for the copy drawn inside the travelling surface, which is a picture
     * and not a control: three more gestures on the same axis as the one driving
     * the journey is not a detail, and the real pill is one frame away.
     */
    interactive: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    val layoutDirection = LocalLayoutDirection.current

    // iOS 26 style press response: the whole glass pill grows slightly while
    // touched.
    val pressInteractionSource = remember { MutableInteractionSource() }
    val isPressed by pressInteractionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 1.04f else 1f,
        animationSpec = FluidMotion.snappy(),
        label = "accessoryPressScale",
    )

    // The same finger-tracking glow the tab bar's puck has. Its gesture tracking
    // never consumes pointer events, so it is safe stacked alongside the swipe
    // detector and the click below.
    val onDark = dev.lelonio.square.ui.theme.onDarkPage
    val glow = remember(scope, onDark) {
        GlassTouchHighlight(animationScope = scope, onDarkSurface = onDark)
    }

    val offsetX = remember { Animatable(0f) }
    val audioLight = rememberAudioLight(state.isPlaying && !state.isBuffering, visible = { interactive && reactiveVisible }, mini = true)
    val lightPalette by dev.lelonio.square.ui.theme.rememberArtworkPalette(state.artworkUrl)
    // Crossed over rather than cut at a track change, like the player's aura; the theme's accent
    // stands in only until the first palette arrives.
    val lightTint = androidx.compose.animation.animateColorAsState(
        targetValue = lightPalette.firstOrNull() ?: MaterialTheme.colorScheme.primary,
        animationSpec = FluidMotion.crossFade(LIGHT_TINT_MS),
        label = "lightTint",
    )
    var dragStart by remember { mutableStateOf(0L) }
    var dragged by remember { mutableStateOf(0f) }
    val settle = remember { spring<Float>(stiffness = Spring.StiffnessMediumLow) }

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .then(
                if (!interactive) Modifier else Modifier.graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                },
            )
            .then(modifier)
            .then(if (interactive) glow.modifier else Modifier)
            .clipToBounds()
            .then(if (interactive) glow.gestureModifier else Modifier)
            .pointerInput(state.hasNext, state.canGoPrevious, interactive) {
                if (!interactive) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragStart = System.currentTimeMillis()
                        dragged = 0f
                    },
                    onDragCancel = { scope.launch { offsetX.animateTo(0f, settle) } },
                    onHorizontalDrag = { _, amount ->
                        val delta = if (layoutDirection == LayoutDirection.Rtl) -amount else amount
                        val goingBack = delta > 0
                        val allowed =
                            (goingBack && state.canGoPrevious) || (!goingBack && state.hasNext)
                        // Or on the way home: a pill dragged where it cannot go
                        // still has to be able to come back.
                        val returning = (goingBack && offsetX.value < 0) || (!goingBack && offsetX.value > 0)
                        if (allowed || returning) {
                            dragged += abs(delta)
                            scope.launch { offsetX.snapTo(offsetX.value + delta) }
                        }
                    },
                    onDragEnd = {
                        val ms = System.currentTimeMillis() - dragStart
                        // Mean velocity over the gesture, px/ms: a short fast
                        // throw should not have to cross the whole distance.
                        val velocity = if (ms > 0) dragged / ms else 0f
                        val threshold = size.width * 0.28f
                        val far = abs(offsetX.value)
                        if (far > threshold || (velocity > 0.55f && far > threshold * 0.25f)) {
                            if (offsetX.value > 0 && state.canGoPrevious) onPrevious()
                            else if (offsetX.value <= 0 && state.hasNext) onNext()
                        }
                        scope.launch { offsetX.animateTo(0f, settle) }
                    },
                )
            },
    ) {
        // The engine draws the accessory pane. A second pane only has work
        // while there is actually reactive light to refract underneath it.
        val lit by remember(audioLight) { androidx.compose.runtime.derivedStateOf { audioLight.value != null } }
        if (glass && lit) {
            val lightGlass = dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop()
            val combinedLight = dev.antigravity.fluidengine.ui.fluid.rememberCombinedGlassBackdrop(
                dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop(),
                lightGlass,
            )
            val lightClock = rememberAudioLightClock(audioLight, mini = true)
            AudioLightHalo(
                audioLight,
                color = { lightTint.value },
                mini = true,
                compact = inline,
                modifier = Modifier.matchParentSize().glassBackdropSource(lightGlass),
                clock = lightClock,
            )
            // The glass is told to redraw on the halo's clock: it samples the halo's own layer,
            // and nothing else would tell it that layer has changed.
            Box(
                Modifier
                    .matchParentSize()
                    .drawWithContent {
                        lightClock.value
                        drawContent()
                    }
                    // The pill's pane: the floating family, the same film as
                    // the bar it sits in, over the light and the page together.
                    .glassSurface(
                        state = combinedLight,
                        tint = dev.antigravity.fluidengine.ui.fluid.GlassDefaults.floatingTint(),
                        shape = dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape,
                        role = dev.antigravity.fluidengine.ui.fluid.GlassRole.Floating,
                    ),

            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .then(
                    if (!interactive) Modifier else Modifier.clickable(
                        interactionSource = pressInteractionSource,
                        indication = null,
                        onClick = onClick,
                    ),
                )
                .padding(
                    start = if (inline) 10.dp else 12.dp,
                    end = if (inline) 4.dp else 6.dp,
                    top = if (inline) 0.dp else 2.dp,
                    bottom = if (inline) 0.dp else 2.dp,
                ),
        ) {
            Artwork(
                url = state.artworkUrl,
                title = state.title,
                modifier = Modifier.size(if (inline) 36.dp else ArtSize),
                corner = 9.dp,
                decodeSize = ArtSize,
            )

            Spacer(Modifier.width(if (inline) 8.dp else 10.dp))

            Column(Modifier.weight(1f)) {
                Text(
                    text = state.title,
                    style = if (inline) {
                        MaterialTheme.typography.bodySmall
                    } else {
                        MaterialTheme.typography.bodyMedium
                    },
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // One size in both shapes: folded, the name of the artist was set at ten
                // points, which is a size for a stamp (G2-52).
                val secondLine = MaterialTheme.typography.bodySmall
                val wait = waitWords()
                if (playingOn != null) {
                    // The device instead of the artist, in the accent, which is
                    // the shape every client uses for this and the reason it is
                    // read without being looked at. The artist has not gone far:
                    // it is a line up in the player, which is one tap away.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            // The devices, as on the button that lists them: the aerial is
                            // the radio's, in the player this one opens (G2-23).
                            PhosphorIcons.Regular.Devices,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(if (inline) 11.dp else 13.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = playingOn,
                            style = secondLine,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else if (wait != null) {
                    // In the artist's place, for as long as there is no music of theirs to hear (B-20).
                    Text(
                        text = wait,
                        style = secondLine,
                        color = contentColor.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (interactive) Modifier.saidByItself() else Modifier,
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (state.explicit) {
                            dev.lelonio.square.ui.components.ExplicitMark(
                                modifier = Modifier.padding(end = 5.dp),
                                color = contentColor.copy(alpha = 0.7f),
                            )
                        }
                        Text(
                            text = state.artist,
                            style = secondLine,
                            color = contentColor.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Skip first and play second, which is the order asked for: the
            // button that starts the music is the one nearest the thumb.
            if (!inline) {
                CompositionLocalProvider(LocalFluidIconSize provides 22.dp) {
                    FluidCapsuleAction(
                        icon = PhosphorIcons.Fill.SkipForward,
                        contentDescription = stringResource(R.string.next),
                        onClick = onNext,
                        enabled = state.transportAvailable && state.hasNext,
                        tint = contentColor,
                        size = ControlSize,
                        // The pill is swiped sideways to change track, and the
                        // swipe has to start here as well as on the words.
                        grip = FluidPressGrip.YieldsToScroll,
                    )
                }
            }

            // The same ring the full player draws, for the same reason: a
            // track being fetched can take long enough that a tap on play
            // looks like nothing happened. Around the icon rather than in
            // its place, so the button stays where it is and stays pressable.
            Box(contentAlignment = Alignment.Center) {
                if (state.waitingForPlay) {
                    BufferingRing(Modifier.size(if (inline) 36.dp else 40.dp), contentColor)
                }
                CompositionLocalProvider(LocalFluidIconSize provides if (inline) 20.dp else 24.dp) {
                    FluidCapsuleAction(
                        icon = if (state.wantsPlay) PhosphorIcons.Fill.Pause else PhosphorIcons.Fill.Play,
                        contentDescription = stringResource(
                            if (state.wantsPlay) R.string.pause else R.string.play,
                        ),
                        onClick = onTogglePlay,
                        enabled = state.transportAvailable,
                        tint = contentColor,
                        size = if (inline) 48.dp else ControlSize,
                        grip = FluidPressGrip.YieldsToScroll,
                    )
                }
            }
        }

        // The old bar's own hairline, back where the wave was: a coloured line
        // along the bottom of the pill. It says where the track is without
        // asking to be read, which on a strip this size is the whole job.
        AccentShapes {
            FluidProgressBar(
                progress = { progressOf(positionMs.value, state.durationMs) },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    // Where the bottom edge is straight: a capsule's ends are half its
                    // height, and at fourteen the line came out of the curve (G2-35).
                    .padding(horizontal = MiniPlayerHeight / 2),
                height = 2.dp,
            )
        }
    }
}

/** Whether a position makes sense as a fraction of a duration, and what it is. */
fun progressOf(positionMs: Long, durationMs: Long): Float =
    if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

/**
 * What the pill actually lays out to: 52 dp controls with 2 dp above and below.
 *
 * It said 48 for a long time, and 52 in the comment above it, and neither was
 * ever the height of anything — the pill floated above the bar and simply took
 * the room it needed, so the number only ever fed a content inset that could
 * afford to be wrong. It is the bar's accessory band now, and the band is
 * measured to exactly this: short by eight and the artist's name is cut off.
 *
 * Still shorter than the tab capsule under it, which is the point the old
 * comment was making and is still true: a mini player as tall as the bar makes
 * the two read as one slab.
 */
val MiniPlayerHeight = 56.dp

/** How long the pill's light takes to change colour with the record. */
private const val LIGHT_TINT_MS = 700
