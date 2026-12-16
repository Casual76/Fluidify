package dev.lelonio.square.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.lelonio.square.ui.Oklch
import dev.lelonio.square.ui.veilStops

/** A bright or dark patch of the playing cover can sit under any row. Use the least covered end
 * of the page and the engine's content film, without sampling pixels or observing scroll. */
@Composable
internal fun artworkGroupReference(): Color {
    val light = LocalLightTheme.current
    val veil = veilStops(light, LocalAmoledTheme.current).first().second
    val page = veil.compositeOver(if (light) Color.Black else Color.White)
    return GlassDefaults.contentTint().overlay.compositeOver(page)
}

/** The usual secondary ink fades too far into a bright cover in dark mode. */
@Composable
internal fun artworkGroupColors(panel: Color = artworkGroupReference()): ColorScheme {
    val colors = MaterialTheme.colorScheme
    return remember(colors, panel) {
        val subtitle = colors.onSurfaceVariant.compositeOver(panel)
        if (Oklch.contrast(subtitle, panel) >= 4.5f) colors
        else colors.copy(onSurfaceVariant = colors.onSurface)
    }
}
