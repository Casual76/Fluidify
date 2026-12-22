package dev.lelonio.square.ui.player

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas

/**
 * Draws what [draw] does as one picture, at [alpha].
 *
 * For what is behind the glass, in place of a layer that comes and goes. `graphicsLayer { alpha = … }` gives its
 * node a texture of its own at the moment the alpha leaves one, and inside a source the glass is reading that
 * texture is empty for the frame it is born in: at the end of every Canvas there was one frame with no clip in
 * it (`Lettore2112CanvasTest`). The same picture put together in the drawing is there from the first.
 */
internal inline fun DrawScope.asOnePicture(alpha: Float = 1f, draw: () -> Unit) {
    val paint = Paint().apply { this.alpha = alpha.coerceIn(0f, 1f) }
    drawIntoCanvas { it.saveLayer(Rect(Offset.Zero, size), paint) }
    draw()
    drawIntoCanvas { it.restore() }
}

/** At nought too it is drawn: a video that is not drawn is never given the surface its first frame comes on. */
internal fun Modifier.fadedInTheDrawing(alpha: DrawScope.() -> Float): Modifier = drawWithContent {
    val much = alpha()
    if (much >= 1f) drawContent() else asOnePicture(much) { drawContent() }
}

/** Compose's own `Crossfade`, for pictures behind the glass: see [asOnePicture]. */
@Composable
internal fun <T> PictureCrossfade(
    targetState: T,
    animationSpec: FiniteAnimationSpec<Float>,
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val transition = updateTransition(targetState, label)
    val shown = remember { mutableStateListOf(transition.currentState) }
    val target = transition.targetState
    if (transition.currentState == target && shown.size > 1) shown.removeAll { it != target }
    if (target !in shown) shown.add(target)
    Box(modifier) {
        for (each in shown) key(each) {
            val alpha = transition.animateFloat({ animationSpec }, label) { if (it == each) 1f else 0f }
            Box(Modifier.fadedInTheDrawing { alpha.value }) { content(each) }
        }
    }
}
