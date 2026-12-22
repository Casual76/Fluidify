package dev.lelonio.square.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.currentFluidReduceTransparency
import dev.lelonio.square.ui.Oklch
import dev.lelonio.square.ui.veilStops

/** A bright or dark patch of the playing cover can sit under any row. Use the least covered end
 * of the page and the engine's content film, without sampling pixels or observing scroll. The page is the
 * one there is: the patch the cover really has, under the veil it really gets (A-18). */
@Composable
internal fun artworkPageReference(): Color {
    val light = LocalLightTheme.current
    val amoled = LocalAmoledTheme.current
    val tone = LocalPageTone.current ?: (if (light) Color.Black else Color.White).let { PictureTone(it, it) }
    return remember(light, amoled, tone) {
        veilStops(light, amoled, veilFloor(light, tone)).first().second.compositeOver(tone.worst(!light))
    }
}

@Composable
internal fun artworkGroupReference(page: Color = artworkPageReference()): Color =
    GlassDefaults.contentTint().overlay.compositeOver(page)

/** The usual secondary ink fades too far into a bright cover in dark mode. The replacement keeps a step
 * below the title: full ink at 85%, the engine's own rule for secondary text over a busy ground. */
@Composable
internal fun artworkGroupColors(panel: Color = artworkGroupReference(), page: Color = panel): ColorScheme {
    val colors = MaterialTheme.colorScheme
    return remember(colors, panel, page) {
        fun quietOn(background: Color) = Oklch.contrast(colors.onSurfaceVariant.compositeOver(background), background)
        // The other pages' rule, and no other (decided on 22/12): the ink they all have where it is read, and
        // the stronger one only where it is not. Asked for more than that, these three were in the stronger one on
        // every light cover and on most of the dark, and did not look like the rest (N-12).
        if (quietOn(panel) >= ReadableContrast && quietOn(page) >= ReadableContrast) colors
        else colors.copy(onSurfaceVariant = colors.onSurface.copy(alpha = SecondaryInkOnBusy))
    }
}

private const val SecondaryInkOnBusy = 0.85f

/**
 * An engine group with no `glass` parameter yet (the Lab and the diagnostics, FY-85 and FY-86) among
 * glass ones: its solid fill becomes the content film, as `FluidGroupedMaterial.Tinted` paints it.
 * Keep the solid fill without a canvas or when transparency is reduced.
 */
@Composable
internal fun TintedEngineGroup(content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tint = if (LocalFluidCanvasBackdrop.current != null && !currentFluidReduceTransparency()) {
        GlassDefaults.contentTint().overlay
    } else null
    // Keep the content at the same call site when accessibility changes with a confirmation open.
    val scheme = remember(colors, tint) { if (tint == null) colors else colors.copy(surfaceContainerLow = tint) }
    MaterialTheme(colorScheme = scheme, content = content)
}
