package dev.lelonio.square.ui

import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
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
import androidx.compose.ui.graphics.compositeOver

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
 * = …)`), and only where the engine's own reading would fail (revisione, medio):
 * - **a cover with a colour**: its hue, so the bar still follows the music, with the two things the cover
 *   cannot be trusted with fixed. **Lightness** by side, light on the dark side and deep on the light
 *   side, at a level that reads at more than 4.6:1 on the engine's real bubble for every hue (the 360 of
 *   them, `TabSelectionAccentBubbleTest`), so the engine does not have to push it at all; and **colour**,
 *   never less than [MinChroma], so the chosen tab is a colour and the others are ink;
 * - **a grey cover** (black, white, grey, a sepia photo): the app's own accent, Pampa Store's or a preset
 *   or Iris, **as it is**, the colour the rest of the app wears, which the engine reads on its bubble as
 *   it does for every Pampa app;
 * - **nothing playing**: nothing at all ([of] answers null), so the bar takes the theme's accent, which is
 *   then the app's: with the preset Blue and the music stopped, the chosen tab is the Blue of the rest of
 *   the app, not a recomputed one;
 * - **a grey app accent** (the system's colours on a black-and-white wallpaper): the brand's hue, through
 *   the same two rules, so there is always a colour.
 *
 * The filled icon of the chosen tab stays as it was: colour and shape both say which one it is.
 */
internal object TabSelectionAccent {
    /** Below this a colour is grey, as far as a tab can tell (OKLCH chroma). */
    const val NeutralChroma = 0.045f

    /** The least colour a chosen tab is given (OKLCH chroma), clipped to what sRGB can show. */
    const val MinChroma = 0.13f

    /** Lightness of the chosen tab on the dark side (OKLab L): a light tint of the hue. */
    const val DarkSideLightness = 0.76f

    /**
     * On the light side: a deep shade of the hue. 0.45 and not the 0.47 of the first round: on the engine's
     * real bubble (#DBDBDD with the default film, not the bare #E5E5EA page) a saturated green at 0.47 read
     * at 4.62:1, a hair over the engine's 4.6. At 0.45 every hue has a margin.
     */
    const val LightSideLightness = 0.45f

    /** The engine's brand hue (Iris, its light side), for an app accent that turned out grey. */
    private val BrandHue = Oklch.of(FluidifyDefaultBrand.light).h

    /**
     * The colour to hand the bar, or null to leave it the theme's accent.
     *
     * @param artwork the playing cover's colour, or null when nothing is playing.
     * @param appAccent the app's own accent (Pampa Store's, a preset, Iris, the system's colours).
     * @param dark whether the app is on its dark side.
     */
    fun of(artwork: Color?, appAccent: Color, dark: Boolean): Color? {
        val cover = artwork?.let(Oklch::of)
        if (cover != null && cover.c >= NeutralChroma) return reshape(cover.c, cover.h, dark)
        val app = Oklch.of(appAccent)
        return when {
            app.c < NeutralChroma -> reshape(app.c, BrandHue, dark)
            artwork == null -> null
            else -> appAccent
        }
    }

    private fun reshape(chroma: Float, hue: Float, dark: Boolean): Color =
        Oklch(if (dark) DarkSideLightness else LightSideLightness, maxOf(chroma, MinChroma), hue).toSrgbInGamut()
}

/**
 * The chosen tab's colour for the cover [artwork], in this theme, or null for the theme's own accent.
 *
 * Read in [WithTabSelectionAccent]'s scope, not in the root's (revisione, medio): the side, the app's
 * accent and the system's palette are read here. The system's palette is asked once per side and
 * configuration (a wallpaper change is a configuration change), not at every composition, and the scheme
 * built from it is remembered with it.
 */
@Composable
internal fun rememberTabSelectionAccent(artwork: Color?): Color? {
    val dark = !LocalLightTheme.current
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val app = context.applicationContext as? SquareApplication
    val settings = app?.fallbackAccent?.collectAsStateWithLifecycle()?.value ?: FluidifyDefaultAccentSettings
    val useDynamic = settings.accentMode == AccentMode.DYNAMIC && settings.dynamicColorEnabled &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val dynamic = remember(context, configuration, dark, useDynamic) {
        if (!useDynamic) null
        else if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    val appAccent = remember(settings, dark, dynamic) {
        fluidColorScheme(settings, isDark = dark, brand = FluidifyDefaultBrand, dynamicScheme = dynamic).primary
    }
    return remember(artwork, appAccent, dark) { TabSelectionAccent.of(artwork, appAccent, dark) }
}

/**
 * The bottom bar, given its chosen tab's colour in a scope of its own.
 *
 * Until the review the colour was worked out in the root's body: the app's accent collected there, the
 * side read there, the system's palette asked there at every run. Here it is this scope that wakes when
 * one of them changes, and [content] (the bar) with it; the root does not.
 */
@Composable
internal fun WithTabSelectionAccent(artwork: Color?, content: @Composable (Color?) -> Unit) {
    content(rememberTabSelectionAccent(artwork))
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

/**
 * The accent of something that is on: a lit icon, or a [word]. Every caller says which: one that did not got the
 * icons' colour for a row of words, which is a third less of a contrast (N-2).
 *
 * A monochrome cover can make active controls look disabled. Use the same neutral-colour fallback as the
 * tab bar and leave coloured themes unchanged. Either way it reads on what the theme's own accent was made
 * for, at the measure of what it is: see [dev.lelonio.square.ui.theme.accentShape].
 */
@Composable
internal fun actionAccent(word: Boolean): Color {
    val own = if (word) androidx.compose.material3.MaterialTheme.colorScheme.primary
        else dev.lelonio.square.ui.theme.accentShape
    val dark = !LocalLightTheme.current
    val grounds = dev.lelonio.square.ui.theme.LocalAccentGrounds.current
    // A Canvas is no cover, and what the accent was made for says nothing of it: on the glass of a button over a
    // white one a lit icon was at 1.8:1 (A-9).
    val picture = clipUnderWords(small = word)
    val film = if (picture == null) null else dev.lelonio.square.ui.components.controlTintHere().overlay
    return remember(own, dark, grounds, word, picture, film) {
        val on = if (picture != null && film != null) listOf(picture, film.compositeOver(picture))
            else (if (word) grounds?.words else grounds?.shapes).orEmpty()
        val hue = if (Oklch.of(own).c >= TabSelectionAccent.NeutralChroma) own
            else TabSelectionAccent.of(null, own, dark) ?: own
        if (hue == own && picture == null) own
        else dev.lelonio.square.ui.theme.readableColor(hue, on,
            if (word) dev.lelonio.square.ui.theme.CoverWordContrast else dev.lelonio.square.ui.theme.ShapeContrast)
    }
}

/**
 * [actionAccent] for a lit icon on the player's glass: read where it really stands, which is on the disc of its own
 * colour that says it is on, on the glass, on the page.
 *
 * The accent was made for the film the classic glass paints. The new one is lighter over a dark page, and with the
 * disc on top a red heart on a red cover was at 1.9:1, whatever moved behind it.
 */
@Composable
internal fun litIcon(on: dev.lelonio.square.ui.theme.LiquidLook = dev.lelonio.square.ui.theme.LiquidLook.Control): Color {
    val own = actionAccent(word = false)
    val dark = !LocalLightTheme.current
    val amoled = dev.lelonio.square.ui.theme.LocalAmoledTheme.current
    val tone = dev.lelonio.square.ui.theme.LocalPageTone.current
    val picture = clipUnderWords(small = false)
    val film = dev.lelonio.square.ui.components.controlTintHere().overlay
    val preference = dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassPreference.current
    return remember(own, dark, amoled, tone, picture, film, preference, on) {
        val glass = when {
            picture != null -> listOf(film.compositeOver(picture))
            tone == null -> emptyList()
            else -> dev.lelonio.square.ui.theme.coverPages(tone, dark, amoled).map { on.over(it, dark, preference) }
        }
        dev.lelonio.square.ui.theme.readableColor(own, glass, dev.lelonio.square.ui.theme.ShapeContrast, disc = LitDisc)
    }
}

/**
 * The Canvas as it is where anything is written on it or lit: a near-white one is darker there, by what the words ask
 * for (canvas C). Null with no Canvas. Taken as light as it is in the middle, a lit icon was made for a ground lighter
 * than itself, and came out a dark blue on a button that was dark already.
 */
@Composable
private fun clipUnderWords(small: Boolean): Color? {
    val dark = !LocalLightTheme.current
    val clip = dev.lelonio.square.ui.theme.LocalPictureBehind.current?.worst(dark) ?: return null
    return remember(clip, dark, small) {
        val floor = dev.lelonio.square.ui.theme.veilFloor(!dark, dev.lelonio.square.ui.theme.PictureTone(clip, clip),
            if (small) dev.lelonio.square.ui.theme.QuietInk else 1f)
        (if (dark) Color.Black else Color.White).copy(alpha = floor).compositeOver(clip)
    }
}

/** The engine's own, on a button of a group; the film under an icon of the tablet's rail is a lighter one. */
private const val LitDisc = 0.16f
