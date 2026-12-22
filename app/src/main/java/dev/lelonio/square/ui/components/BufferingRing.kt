package dev.lelonio.square.ui.components

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy

/**
 * The song is on its way: a ring around Play, and never under its symbol.
 *
 * It was the engine's spinner, larger. That one is eight spokes that begin half way to the middle, made to stand
 * alone in an empty place: around a pause sign they came out from behind it, like a second drawing under the
 * first (B-12). A ring has nothing in the middle, so the symbol keeps the middle and the ring keeps the edge,
 * and the button is still a button that can be pressed.
 *
 * With "Remove animations" on it stands still. What says "wait" is the arc on its track, not the turning.
 */
@Composable
internal fun BufferingRing(
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
) {
    val turn = if (LocalFluidMotionPolicy.current.reducedMotion) {
        null
    } else {
        rememberInfiniteTransition(label = "buffering-ring").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = FluidMotion.loop(TURN_MS),
            label = "buffering-ring-turn",
        )
    }
    // Read while drawing: a turn is a redraw of the ring, and of nothing else.
    Canvas(modifier) {
        val line = Line.toPx()
        val side = size.minDimension - line
        val corner = Offset((size.width - side) / 2f, (size.height - side) / 2f)
        drawCircle(color.copy(alpha = color.alpha * TRACK), radius = side / 2f, style = Stroke(line))
        drawArc(
            color = color.copy(alpha = color.alpha * ARC),
            startAngle = -90f + (turn?.value ?: 0f),
            sweepAngle = SWEEP,
            useCenter = false,
            topLeft = corner,
            size = Size(side, side),
            style = Stroke(line, cap = StrokeCap.Round),
        )
    }
}

private val Line = 2.5.dp
private const val TURN_MS = 1100
private const val SWEEP = 96f
private const val TRACK = 0.18f
private const val ARC = 0.85f
