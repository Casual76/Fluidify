package dev.pampa.fluidify.wear.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import dev.antigravity.fluidengine.wear.components.FluidWearToast
import dev.antigravity.fluidengine.wear.theme.FluidWearDimens

/**
 * The app's one short notice: the engine's toast, at the largest text up to the listener's own at
 * which it is read to its end. The toast has three lines and cuts what is over without a sign: at
 * large text "Not sure it went in: check the" was all there was to read, and it cannot be scrolled.
 */
@Composable
fun WatchNotice(message: String?) {
    // The words stay while the toast fades, and so must their size.
    var shown by remember { mutableStateOf("") }
    if (message != null) shown = message
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodySmall
    val room = LocalConfiguration.current.screenWidthDp.dp * ToastWidthFraction - FluidWearDimens.CapsulePaddingHorizontal * 2
    val scale = remember(shown, density, style, room) {
        val width = with(density) { room.roundToPx() }
        generateSequence(density.fontScale) { it - ScaleStep }.takeWhile { it > 1f }.firstOrNull { scale ->
            val text = measurer.measure(shown, style, constraints = Constraints(maxWidth = width), density = Density(density.density, scale))
            text.lineCount <= ToastLines && text.multiParagraph.minIntrinsicWidth <= width
        } ?: 1f
    }
    TextNoLargerThan(scale) { FluidWearToast(message) }
}

/** The engine toast's own measures (`FluidWearToast.kt`). */
private const val ToastWidthFraction = 0.78f
private const val ToastLines = 3

private const val ScaleStep = 0.05f
