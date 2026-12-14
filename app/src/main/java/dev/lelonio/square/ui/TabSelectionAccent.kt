package dev.lelonio.square.ui

import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.ui.theme.fluidColorScheme
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.ui.theme.FluidifyDefaultAccentSettings
import dev.lelonio.square.ui.theme.FluidifyDefaultBrand
import dev.lelonio.square.ui.theme.LocalLightTheme
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * PILLOLA · The colour of the chosen tab in the bottom bar.
 *
 * **Why it could not be told apart.** The bar marks the chosen tab with the theme's accent, and in this
 * app the accent is the playing cover's colour. That is the one colour guaranteed to be bad there: the
 * bar is glass over the app's backdrop, and the backdrop *is* that cover, blurred. A cover's colour seen
 * through glass over the same cover has nothing to stand out against. The engine pushes the accent
 * towards black or white until it reads at 3:1 (the icon) and 4.6:1 (the word) on its standard grey
 * bubble, but against a grey, a black or a white cover that leaves a grey that looks exactly like the
 * other tabs, and against a dark navy one on the dark side it leaves a white with a breath of blue. The
 * engine is right for the accent it was designed for, an app's own colour; what Fluidify hands it is a
 * colour the engine cannot know is the background.
 *
 * **What this does, in the app and with the engine's own parameter** (`FluidFloatingTabBar(accentColor
 * = …)`): it keeps the cover's hue, so the bar still follows the music, and fixes the two things the
 * cover cannot be trusted with.
 * - **Lightness**, by side: light on the dark side and deep on the light side, at a level that reads at
 *   more than 4.6:1 on the engine's bubble on its own, so the engine does not have to push it (and wash
 *   it out) at all.
 * - **Colour**: never less than [MinChroma], so the chosen tab is a colour and the others are ink. A cover
 *   with no colour to speak of (black, white, grey, a sepia photo) hands over to the app's own accent
 *   (Pampa Store's, or Iris), which goes through the same two rules.
 *
 * The filled icon of the chosen tab stays as it was: colour and shape both say which one it is.
 */
internal object TabSelectionAccent {
    /** Below this a cover is grey, as far as a tab can tell (OKLCH chroma). */
    const val NeutralChroma = 0.045f

    /** The least colour a chosen tab is given (OKLCH chroma), clipped to what sRGB can show. */
    const val MinChroma = 0.13f

    /** Lightness of the chosen tab on the dark side (OKLab L): a light tint of the hue. */
    const val DarkSideLightness = 0.76f

    /** On the light side: a deep shade of the hue. */
    const val LightSideLightness = 0.47f

    /**
     * The colour to hand the bar.
     *
     * @param artwork the playing cover's colour, or null when nothing is playing.
     * @param fallback the app's own accent, used when the cover has no colour of its own.
     * @param dark whether the app is on its dark side.
     */
    fun of(artwork: Color?, fallback: Color, dark: Boolean): Color {
        val source = artwork?.takeIf { Oklch.of(it).c >= NeutralChroma } ?: fallback
        val lch = Oklch.of(source)
        // The fallback can itself be grey (a system palette on a monochrome wallpaper): the hue of the
        // app's brand then, so there is always a colour.
        val hue = if (lch.c >= NeutralChroma) lch.h else Oklch.of(FluidifyBrandProbe).h
        val lightness = if (dark) DarkSideLightness else LightSideLightness
        return Oklch(lightness, maxOf(lch.c, MinChroma), hue).toSrgbInGamut()
    }

    /** Iris's hue, for a fallback that turned out grey: the engine's default brand, light side. */
    private val FluidifyBrandProbe = Color(0xFF5E5CE6)
}

/**
 * The chosen tab's colour for the cover [artwork], in this theme. The app's accent (Pampa Store's, or
 * Iris) is worked out here and not read from the theme, which is the cover's while something plays.
 */
@Composable
internal fun rememberTabSelectionAccent(artwork: Color?): Color {
    val dark = !LocalLightTheme.current
    val context = LocalContext.current
    val app = context.applicationContext as? SquareApplication
    val settings = app?.fallbackAccent?.collectAsStateWithLifecycle()?.value ?: FluidifyDefaultAccentSettings
    val dynamic = if (settings.accentMode == AccentMode.DYNAMIC && settings.dynamicColorEnabled &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    ) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        null
    }
    val fallback = remember(settings, dark, dynamic) {
        fluidColorScheme(settings, isDark = dark, brand = FluidifyDefaultBrand, dynamicScheme = dynamic).primary
    }
    return remember(artwork, fallback, dark) { TabSelectionAccent.of(artwork, fallback, dark) }
}

/** OKLab in polar form (Björn Ottosson's): perceptual lightness, chroma and hue, from sRGB and back. */
internal data class Oklch(val l: Float, val c: Float, val h: Float) {
    /** Back to sRGB, taking chroma away until the colour exists there. Lightness and hue are kept. */
    fun toSrgbInGamut(): Color {
        if (inGamut(c)) return toLinear(c).toSrgb()
        var low = 0f
        var high = c
        repeat(24) {
            val mid = (low + high) / 2f
            if (inGamut(mid)) low = mid else high = mid
        }
        return toLinear(low).toSrgb()
    }

    private fun inGamut(chroma: Float): Boolean = toLinear(chroma).all { it in -1e-4f..1.0001f }

    private fun toLinear(chroma: Float): FloatArray {
        val a = chroma * cos(h)
        val b = chroma * sin(h)
        val l1 = (l + 0.3963377774f * a + 0.2158037573f * b).cube()
        val m1 = (l - 0.1055613458f * a - 0.0638541728f * b).cube()
        val s1 = (l - 0.0894841775f * a - 1.2914855480f * b).cube()
        return floatArrayOf(
            4.0767416621f * l1 - 3.3077115913f * m1 + 0.2309699292f * s1,
            -1.2684380046f * l1 + 2.6097574011f * m1 - 0.3413193965f * s1,
            -0.0041960863f * l1 - 0.7034186147f * m1 + 1.7076147010f * s1,
        )
    }

    companion object {
        fun of(color: Color): Oklch {
            val r = linear(color.red)
            val g = linear(color.green)
            val b = linear(color.blue)
            val l1 = cbrt(0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * b)
            val m1 = cbrt(0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * b)
            val s1 = cbrt(0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * b)
            val lightness = 0.2104542553f * l1 + 0.7936177850f * m1 - 0.0040720468f * s1
            val a = 1.9779984951f * l1 - 2.4285922050f * m1 + 0.4505937099f * s1
            val bb = 0.0259040371f * l1 + 0.7827717662f * m1 - 0.8086757660f * s1
            return Oklch(lightness, hypot(a, bb), atan2(bb, a))
        }

        internal fun linear(channel: Float): Float =
            if (channel <= 0.04045f) channel / 12.92f else ((channel + 0.055f) / 1.055f).pow(2.4f)

        private fun encode(channel: Float): Float {
            val c = channel.coerceIn(0f, 1f)
            return if (c <= 0.0031308f) 12.92f * c else 1.055f * c.pow(1f / 2.4f) - 0.055f
        }

        private fun FloatArray.toSrgb() = Color(encode(this[0]), encode(this[1]), encode(this[2]))

        private fun Float.cube() = this * this * this

        /** WCAG contrast between two opaque colours. */
        fun contrast(a: Color, b: Color): Float {
            val la = luminance(a)
            val lb = luminance(b)
            return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
        }

        fun luminance(color: Color): Float =
            0.2126f * linear(color.red) + 0.7152f * linear(color.green) + 0.0722f * linear(color.blue)

        /** Distance between two colours in OKLab: 0.02 is about the least anyone can see. */
        fun distance(a: Color, b: Color): Float {
            val x = of(a)
            val y = of(b)
            val dl = x.l - y.l
            val da = x.c * cos(x.h) - y.c * cos(y.h)
            val db = x.c * sin(x.h) - y.c * sin(y.h)
            return kotlin.math.sqrt(dl * dl + da * da + db * db)
        }
    }
}
