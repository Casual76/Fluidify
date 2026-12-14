package dev.lelonio.square.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

/**
 * PILLOLA: the chosen tab in the bottom bar is legible and told apart from the others, whatever the
 * cover, on both sides.
 *
 * These are the colour rules, on a dozen covers. The contrast on the engine's **real** bubble, for all 360
 * hues, is in [TabSelectionAccentBubbleTest] (revisione: the first round measured it on the bare page
 * behind the bubble, #E5E5EA, where the bubble is #DBDBDD). The other tabs are written in the side's ink.
 */
class TabSelectionAccentTest {
    private val darkBubble = Color(0xFF2C2C2E)
    private val lightBubble = Color(0xFFE5E5EA)
    private val darkInk = Color(0xFFF2F2F7)
    private val lightInk = Color(0xFF1C1C1E)
    private val iris = Color(0xFF5E5CE6)

    private val covers = mapOf(
        "black" to Color(0xFF050505),
        "white" to Color(0xFFF7F7F7),
        "grey" to Color(0xFF808080),
        "sepia, almost grey" to Color(0xFF8A8378),
        "dark navy" to Color(0xFF0B1A40),
        "deep red" to Color(0xFF6B0F12),
        "saturated red" to Color(0xFFE5202A),
        "yellow" to Color(0xFFFFD60A),
        "pastel pink" to Color(0xFFF4C7D6),
        "cyan" to Color(0xFF00D1FF),
        "forest green" to Color(0xFF1E5631),
        "the same as Iris" to iris,
    )

    /** The covers with a colour of their own: the ones the bar's colour is recomputed for. */
    private val coloured = covers.filterValues { Oklch.of(it).c >= TabSelectionAccent.NeutralChroma }

    @Test fun everyColouredCoverReadsOnThePageWithoutTheEnginePushingIt() {
        for ((name, cover) in coloured) {
            for (dark in listOf(true, false)) {
                val ink = TabSelectionAccent.of(cover, iris, dark)!!
                val bubble = if (dark) darkBubble else lightBubble
                val contrast = Oklch.contrast(ink, bubble)
                assertTrue("$name, ${side(dark)}: $contrast:1 on the bubble", contrast >= 4.6f)
            }
        }
    }

    @Test fun theChosenTabIsAColourAndTheOthersAreInk() {
        for ((name, cover) in covers) {
            for (dark in listOf(true, false)) {
                val ink = TabSelectionAccent.of(cover, iris, dark)!!
                val others = if (dark) darkInk else lightInk
                val chroma = Oklch.of(ink).c
                assertTrue("$name, ${side(dark)}: chroma $chroma", chroma >= 0.08f)
                val distance = Oklch.distance(ink, others)
                assertTrue("$name, ${side(dark)}: $distance from the other tabs", distance >= 0.2f)
            }
        }
    }

    @Test fun aCoverWithAColourKeepsItsHue() {
        for (name in listOf("saturated red", "yellow", "cyan", "forest green", "dark navy", "deep red")) {
            val cover = covers.getValue(name)
            for (dark in listOf(true, false)) {
                val ink = TabSelectionAccent.of(cover, iris, dark)!!
                val delta = hueDistance(Oklch.of(cover).h, Oklch.of(ink).h)
                assertTrue("$name, ${side(dark)}: hue moved by $delta rad", delta < 0.35f)
            }
        }
    }

    @Test fun aGreyCoverHandsOverToTheAppsAccentAsItIs() {
        // The app's accent is the colour the rest of the app wears: not recomputed (revisione, medio).
        val blue = Color(0xFF0A84FF)
        for (name in listOf("black", "white", "grey", "sepia, almost grey")) {
            for (dark in listOf(true, false)) {
                assertEquals("$name, ${side(dark)}", blue, TabSelectionAccent.of(covers.getValue(name), blue, dark))
            }
        }
    }

    @Test fun nothingPlayingLeavesTheThemesAccent() {
        // With the preset Blue and the music stopped, the bar takes the theme's accent: the Blue of the
        // rest of the app, not a recomputed blue.
        for (dark in listOf(true, false)) assertNull(TabSelectionAccent.of(null, Color(0xFF0A84FF), dark))
    }

    @Test fun aGreyAppAccentStillGivesAColourWithTheBrandsHue() {
        val systemGrey = Color(0xFF8E8E93)
        for (artwork in listOf(null, Color.Gray)) {
            for (dark in listOf(true, false)) {
                val ink = TabSelectionAccent.of(artwork, systemGrey, dark)!!
                assertTrue(Oklch.of(ink).c >= 0.08f)
                val delta = hueDistance(Oklch.of(dev.antigravity.fluidengine.ui.theme.FluidDefaultBrand.light).h, Oklch.of(ink).h)
                assertTrue("hue $delta away from the brand's", delta < 0.2f)
            }
        }
    }

    @Test fun theOldColourWasTheProblem() {
        // What the bar was handed before: the cover itself. Grey, black and white have no colour to
        // tell a tab by, and a dark navy has next to no contrast on the dark bubble.
        for (name in listOf("black", "white", "grey")) {
            assertTrue(name, Oklch.of(covers.getValue(name)).c < TabSelectionAccent.NeutralChroma)
        }
        assertTrue(Oklch.contrast(covers.getValue("dark navy"), darkBubble) < 1.5f)
    }

    private fun side(dark: Boolean) = if (dark) "dark side" else "light side"

    private fun hueDistance(a: Float, b: Float): Float {
        val d = abs(a - b) % (2 * PI).toFloat()
        return if (d > PI) (2 * PI).toFloat() - d else d
    }
}
