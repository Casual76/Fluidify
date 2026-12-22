package dev.lelonio.square.ui.theme

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPreference

/**
 * What the engine's new glass makes of the page behind it, for the sums that have to know before anything is drawn.
 *
 * It has no film to read off it, as the classic one has: it looks at what is there and decides. So it was measured, on
 * flat pages from black to white and in a few colours, on both sides and along the glass slider, and comes out as a
 * straight line from what a black page becomes to what a white one does, with the colour made half as strong again.
 * To be asked of the engine instead when the engine can say it (asked for in LETTORE-21-12.md).
 */
internal enum class LiquidLook(
    /** By night: a black page and a white one, with the slider at its clearest and where it is from the start. */
    private val darkClear: Pair<Float, Float>,
    private val darkFull: Pair<Float, Float>,
    /** By day, where a white page would come out past white if there were any more of it. */
    private val lightClear: Pair<Float, Float>,
) {
    /** A floating pane: the title's capsule, the verse, the slab of a tablet. */
    Pane(0.075f to 0.831f, 0.169f to 0.627f, 0.212f to 1.01f),

    /** A round button, or a row of them. */
    Control(0.059f to 0.933f, 0.184f to 0.792f, 0.141f to 1.01f),

    /** A group of rows. */
    Rows(0.082f to 0.784f, 0.157f to 0.588f, 0.251f to 1.01f);

    fun over(page: Color, dark: Boolean, preference: Float): Color {
        val full = FluidGlassPreference.effective(preference) / FluidGlassPreference.Default
        val (black, white) = if (dark) between(darkClear, darkFull, full) else between(lightClear, LightFull, full)
        val grey = 0.2126f * page.red + 0.7152f * page.green + 0.0722f * page.blue
        fun channel(own: Float): Float {
            val vivid = (grey + (own - grey) * if (dark) 1.5f else 1.3f).coerceIn(0f, 1f)
            return (black + (white - black) * vivid).coerceIn(0f, 1f)
        }
        return Color(channel(page.red), channel(page.green), channel(page.blue))
    }

    private fun between(a: Pair<Float, Float>, b: Pair<Float, Float>, share: Float) =
        (a.first + (b.first - a.first) * share) to (a.second + (b.second - a.second) * share)

    private companion object {
        val LightFull = 0.439f to 1.06f
    }
}
