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
     * A phone on its side, or half a phone's screen. No room for anything under anything: the picture on one
     * side, and it is the picture that gives its place to the lyrics or the queue, so the controls never move
     * and Play is never half out of the window (G2-13, A-2). Below [PlayerTightWidth] the picture's side is too
     * narrow for a list, and the lyrics or the queue take the controls' side as well. Narrower still, there is no
     * picture: a sleeve of fifty points is no sleeve, and Play is never what goes (N-6).
     */
    Short,
}

internal fun playerArrangement(width: Dp, height: Dp, fontScale: Float): PlayerArrangement = when {
    width >= 840.dp && height >= 480.dp && fontScale < 1.5f -> PlayerArrangement.Beside
    // From three hundred and sixty: a window split across is as low as a phone on its side and half as wide, and went
    // back to the upright arrangement, which has no Play in it at that height (A-14, N-6). Taller than wide as well,
    // when it is that low: half of a phone held upright.
    width >= 360.dp && (height < 440.dp || height < 480.dp && width > height) -> PlayerArrangement.Short
    else -> PlayerArrangement.Stacked
}

/** Where [PlayerArrangement.Short] has room for a list beside the controls. */
internal val PlayerTightWidth = 560.dp

/**
 * From where [PlayerArrangement.Short] has room for the large discs: with the two toggles they are 296 points, and their
 * side of a narrower window is less than that. The spread cannot go below nothing, so Repeat hung over the pane's edge,
 * cut in half with a part of its target.
 */
internal val PlayerLargeDiscsWidth = 632.dp

/** What the transport's five controls and the rail under them take, with the pane's own margins. */
private val ShortControlsWidth = 264.dp

/** A picture narrower than this beside them is not worth the room: it goes, and the controls have all of it. */
private val ShortPictureLeast = 72.dp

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
    /** [short] in a window narrower than [PlayerTightWidth]: a panel takes the place of the controls too. */
    tight: Boolean = false,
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
        val bare = short && contentWidth - (12.dp + ShortControlsWidth).roundToPx() < ShortPictureLeast.roundToPx()
        val gap = if (side && !bare) (if (tight) 12.dp else 24.dp).roundToPx() else 0
        val wanted = if (side && !bare) ((contentWidth - gap) * .55f).roundToInt() else contentWidth
        // The controls first where there is little of it: a small sleeve is a sleeve, half a Play is nothing.
        val controlsWidth = (if (short) maxOf(wanted, ShortControlsWidth.roundToPx()) else wanted)
            .coerceIn(0, minOf(contentWidth, 560.dp.roundToPx()))
        val mediaWidth = if (side) (contentWidth - gap - controlsWidth).coerceAtLeast(0) else contentWidth
        val overControls = short && tight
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
            when {
                beside -> Constraints.fixed(controlsWidth, under)
                overControls -> Constraints.fixed(contentWidth, height)
                else -> Constraints.fixed(mediaWidth, pictureHeight)
            },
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
                    if (!overControls) {
                        control.placeRelative(right, under / 2)
                    } else if (share < 0.5f) {
                        // Gone before the panel is there, on the clock the cover leaves by; and really gone, so
                        // that nothing of it is pressed or read under a list.
                        control.placeRelativeWithLayer(right, under / 2) { alpha = 1f - share * 2f }
                    }
                }
                else -> {
                    panel.placeRelative(start, 0)
                    control.placeRelative(start, under)
                }
            }
        }
    }
}
