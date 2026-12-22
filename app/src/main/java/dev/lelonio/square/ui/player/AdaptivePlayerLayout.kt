package dev.lelonio.square.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import kotlin.math.roundToInt

/** How the player lays itself out in the window it is given. */
internal enum class PlayerArrangement {
    /** A phone held upright: the picture, and the controls under it. */
    Stacked,

    /** A tablet: the picture on one side, the controls and what they open on the other. */
    Beside,

    /**
     * A phone on its side. No room for anything under anything: the picture on one side, and it is the
     * picture that gives its place to the lyrics or the queue, so the controls never move and Play is never
     * half out of the window (G2-13).
     */
    Short,
}

internal fun playerArrangement(width: Dp, height: Dp, fontScale: Float): PlayerArrangement = when {
    width >= 840.dp && height >= 480.dp && fontScale < 1.5f -> PlayerArrangement.Beside
    width >= 560.dp && height < 480.dp && width > height -> PlayerArrangement.Short
    else -> PlayerArrangement.Stacked
}

internal fun playerUsesTwoPanes(width: Dp, height: Dp, fontScale: Float) =
    playerArrangement(width, height, fontScale) == PlayerArrangement.Beside

/**
 * Changes measurement and placement only: resizing never reparents a video or panel.
 *
 * The picture has two slots and the panel one of its own. They shared one until the panel had to be in two
 * places at once: closing, it was put back over the cover in the very frame it began to fade, and the slab of
 * the controls jumped from the top of its column to the middle in the same frame (G2-14). Now the panel stays
 * in its column until it is gone, and the controls travel there and back on a spring.
 */
@Composable
internal fun AdaptivePlayerLayout(
    twoPane: Boolean,
    panelOpen: Boolean,
    modifier: Modifier = Modifier,
    /** See [PlayerArrangement.Short]; the controls are at the side whatever [twoPane] says. */
    short: Boolean = false,
    /** The cover. */
    media: @Composable () -> Unit,
    /** Lyrics, queue, devices, playlists: whatever a button of the controls opens. */
    detail: @Composable () -> Unit,
    controls: @Composable () -> Unit,
    /** What takes the cover's place without being a panel: the video, the Canvas's gestures. */
    stage: @Composable () -> Unit = {},
) {
    val reduced = LocalFluidMotionPolicy.current.reducedMotion
    // Read in the measure pass: the travel is a re-layout of these four and recomposes nothing.
    val open = animateFloatAsState(
        targetValue = if (panelOpen) 1f else 0f,
        animationSpec = if (reduced) snap() else FluidMotion.tuned(FluidMotion.DampingChrome, FluidMotion.ResponseSmooth),
        label = "player-panel-room",
    )
    Layout(
        modifier = modifier,
        content = {
            Box { media() }
            Box { stage() }
            Box { detail() }
            Box { controls() }
        },
    ) { children, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val beside = twoPane && !short
        val side = beside || short
        val contentWidth = if (side) {
            // Cap the complete pair as well as its control column, retaining the 45/55 ratio.
            minOf(width, 1200.dp.roundToPx(), (560.dp.toPx() / .55f + 24.dp.toPx()).roundToInt())
        } else minOf(width, 560.dp.roundToPx())
        val gap = if (side) 24.dp.roundToPx() else 0
        val mediaWidth = if (side) ((contentWidth - gap) * .45f).roundToInt() else contentWidth
        val controlsWidth = if (side) minOf(contentWidth - gap - mediaWidth, 560.dp.roundToPx()) else contentWidth
        val share = open.value.coerceIn(0f, 1f)
        fun between(from: Int, to: Int) = (from + (to - from) * share).roundToInt()
        // The scroll viewport always has finite constraints. On a short window the artwork
        // yields first; panels retain a usable viewport and transport/actions scroll together.
        val controlLimit = when {
            short -> height
            beside -> {
                // A real reading/list viewport, even when lyrics, a long title or video
                // actions make the controls scroll. Never leave the panel the scraps.
                val reading = maxOf(192.dp.roundToPx(), (height * .42f).roundToInt()).coerceAtMost(height / 2)
                between(height, height - reading)
            }
            else -> height - minOf(height / 2, between(72.dp.roundToPx(), 144.dp.roundToPx()))
        }.coerceAtLeast(0)
        val control = children[3].measure(Constraints(maxWidth = controlsWidth, minWidth = controlsWidth, maxHeight = controlLimit))
        val under = (height - control.height).coerceAtLeast(0)
        val pictureHeight = if (side) height else under
        val art = children[0].measure(Constraints.fixed(mediaWidth, pictureHeight))
        val scene = children[1].measure(Constraints.fixed(mediaWidth, pictureHeight))
        val panel = children[2].measure(
            if (beside) Constraints.fixed(controlsWidth, under) else Constraints.fixed(mediaWidth, pictureHeight),
        )
        layout(width, height) {
            val usedWidth = if (side) mediaWidth + gap + controlsWidth else contentWidth
            val start = (width - usedWidth) / 2
            val right = start + mediaWidth + gap
            art.placeRelative(start, 0)
            scene.placeRelative(start, 0)
            when {
                beside -> {
                    val top = between(under / 2, 0)
                    panel.placeRelative(right, top + control.height)
                    control.placeRelative(right, top)
                }
                short -> {
                    panel.placeRelative(start, 0)
                    control.placeRelative(right, under / 2)
                }
                else -> {
                    panel.placeRelative(start, 0)
                    control.placeRelative(start, under)
                }
            }
        }
    }
}
