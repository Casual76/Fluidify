package dev.lelonio.square.ui

import android.app.Application
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * PILLOLA, revisione (medio, prova debole): the chosen tab reads on the engine's **real** bubble, for every
 * hue a cover can have.
 *
 * The first round measured the contrast against the bare page behind the bubble (#E5E5EA, #2C2C2E). The
 * bubble is that page with the bar's film over it and the pill's selection over that: #DBDBDD on the light
 * side with the default film, where a saturated green read at 4.63:1. Here:
 *
 * - **all 360 hues**, at three chromas (a hint of colour, a usual one, the most sRGB has at that hue), on
 *   both sides;
 * - the **film of the real theme** for that cover: `GlassDefaults.floatingTint()` under `SquareTheme` with
 *   the cover as its seed, as the bar has it (the film takes some of the theme's surface, which follows the
 *   cover);
 * - the **engine's own functions** decide: `puckRestLabelInk` (the word, 4.6:1) and `puckRestInk` (the icon,
 *   3:1) hand the colour back unchanged only if it already reads on the bubble they compute from that film.
 *   They are internal to the engine and reached by reflection, so the test follows the engine if it moves.
 *
 * The bubble is also worked out here the engine's way (the film under the selection's black, over the
 * page), to report the weakest contrast.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class TabSelectionAccentBubbleTest {
    @get:Rule val compose = createComposeRule()

    private val iris = Color(0xFF5E5CE6)
    private val chromas = listOf(0.06f, 0.16f, 0.40f)

    private val covers: List<Pair<String, Color>> = (0 until 360).flatMap { hue ->
        chromas.map { chroma ->
            "hue $hue, chroma $chroma" to Oklch(0.62f, chroma, Math.toRadians(hue.toDouble()).toFloat()).toSrgbInGamut()
        }
    }

    private val tabBar = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarKt")

    /** One of the engine's inks: `(accent, film, onDarkSide) -> Color`, internal, by reflection. */
    private fun engineInk(name: String, accent: Color, film: Color, dark: Boolean): Color {
        val method = tabBar.declaredMethods.single { it.name == name || it.name.startsWith("$name-") }
        method.isAccessible = true
        val packed = method.invoke(null, accent.value.toLong(), film.value.toLong(), dark) as Long
        return Color::class.java.getMethod("box-impl", Long::class.javaPrimitiveType).invoke(null, packed) as Color
    }

    /** The bubble as the engine computes it: `glassPuckFilm` (the selection's black under the film) over the page. */
    private fun bubble(film: Color, dark: Boolean): Color {
        val selection = if (dark) 0.24f else 0.09f
        val alpha = 1f - (1f - film.alpha) * (1f - selection)
        val k = film.alpha * (1f - selection) / alpha
        val pill = Color(film.red * k, film.green * k, film.blue * k, alpha)
        return pill.compositeOver(if (dark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA))
    }

    @Test fun everyHueReadsOnTheEnginesBubbleOnBothSides() {
        val films = Array(2) { arrayOfNulls<Color>(covers.size) }
        compose.setContent {
            for (side in 0..1) {
                covers.forEachIndexed { index, (_, cover) ->
                    key(side, index) {
                        SquareTheme(seed = cover, darkTheme = side == 1, amoled = false, systemBars = false) {
                            films[side][index] = GlassDefaults.floatingTint().overlay
                        }
                    }
                }
            }
        }
        compose.waitForIdle()

        val failures = mutableListOf<String>()
        for (side in 0..1) {
            val dark = side == 1
            var weakest = Float.MAX_VALUE
            var weakestName = ""
            covers.forEachIndexed { index, (name, cover) ->
                val film = requireNotNull(films[side][index]) { "no film for $name" }
                val ink = requireNotNull(TabSelectionAccent.of(cover, iris, dark)) { "$name has a colour" }
                if (engineInk("puckRestLabelInk", ink, film, dark) != ink) failures += "$name, ${side(dark)}: the word was pushed"
                if (engineInk("puckRestInk", ink, film, dark) != ink) failures += "$name, ${side(dark)}: the icon was pushed"
                val contrast = Oklch.contrast(ink, bubble(film, dark))
                if (contrast < weakest) { weakest = contrast; weakestName = name }
            }
            println("TabSelectionAccentBubbleTest ${side(dark)}: weakest $weakest:1 ($weakestName)")
            assertTrue("${side(dark)}: $weakest:1 at $weakestName", weakest >= 4.6f)
        }
        assertTrue(failures.take(10).joinToString("\n"), failures.isEmpty())
    }

    @Test fun theBrandsHueForAGreyAppAccentReadsToo() {
        val systemGrey = Color(0xFF8E8E93)
        val films = arrayOfNulls<Color>(2)
        compose.setContent {
            for (side in 0..1) key(side) {
                SquareTheme(seed = null, darkTheme = side == 1, amoled = false, systemBars = false) {
                    films[side] = GlassDefaults.floatingTint().overlay
                }
            }
        }
        compose.waitForIdle()
        for (side in 0..1) {
            val dark = side == 1
            val ink = TabSelectionAccent.of(null, systemGrey, dark)!!
            val film = films[side]!!
            assertTrue(side(dark), engineInk("puckRestLabelInk", ink, film, dark) == ink)
            assertTrue(side(dark), Oklch.contrast(ink, bubble(film, dark)) >= 4.6f)
        }
    }

    private fun side(dark: Boolean) = if (dark) "dark side" else "light side"
}
