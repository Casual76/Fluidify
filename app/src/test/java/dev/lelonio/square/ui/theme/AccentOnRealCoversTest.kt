// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.theme

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.lelonio.square.testing.InventedCovers
import dev.lelonio.square.ui.Oklch
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.pow

/**
 * The colours of a cover on the page that cover makes, for covers of more than one colour (A-1, A-6, A-10, A-11).
 *
 * The grounds are worked out here, from the pixels of the blurred cover and the veil by hand, and with a contrast
 * of its own: the first proof of these colours asked the rule that chose them what they were to be read on, and
 * could only ever say yes. The colours come out of the real theme.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class AccentOnRealCoversTest {
    @get:Rule val compose = createComposeRule()

    private enum class Side(val dark: Boolean, val amoled: Boolean, val veil: List<Float>) {
        Chiaro(false, false, listOf(0.62f, 0.72f, 0.84f)),
        Scuro(true, false, listOf(0.45f, 0.60f, 0.78f)),
        Nero(true, true, listOf(0.70f, 0.82f, 0.93f)),
    }

    private class Rgb(val r: Double, val g: Double, val b: Double) {
        constructor(color: Color) : this(color.red.toDouble(), color.green.toDouble(), color.blue.toDouble())

        fun under(film: Rgb, alpha: Double) =
            Rgb(film.r * alpha + r * (1 - alpha), film.g * alpha + g * (1 - alpha), film.b * alpha + b * (1 - alpha))

        val light: Double by lazy {
            fun channel(v: Double) = if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
            0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
        }

        override fun toString() = "#%02x%02x%02x".format((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt())
    }

    private fun contrast(a: Rgb, b: Rgb): Double = (maxOf(a.light, b.light) + 0.05) / (minOf(a.light, b.light) + 0.05)

    private class Colours(
        val word: Color, val shape: Color, val name: Color, val icon: Color, val tint: Color, val onTint: Color,
        val pane: Color, val control: Color,
    )

    /** The page at its top, its middle and its foot: every sixth pixel of the wash, as it is under the veil there. */
    private fun page(side: Side, wash: Bitmap, tone: PictureTone): List<Rgb> {
        val veil = if (side.dark) Rgb(0.0, 0.0, 0.0) else Rgb(1.0, 1.0, 1.0)
        val floor = veilFloor(!side.dark, tone)
        return side.veil.flatMap { alpha ->
            (0 until wash.height step 6).flatMap { y ->
                (0 until wash.width step 6).map { x -> Rgb(Color(wash.getPixel(x, y))).under(veil, maxOf(alpha, floor).toDouble()) }
            }
        }
    }

    private fun eachCover(read: (String, List<Rgb>, Colours) -> Unit) {
        var side by mutableStateOf(Side.Chiaro)
        var cover by mutableStateOf(Color.Black to PictureTone(Color.Black, Color.Black))
        lateinit var colours: Colours
        compose.setContent {
            key(side, cover) {
                CompositionLocalProvider(LocalPageTone provides cover.second) {
                    SquareTheme(seed = cover.first, darkTheme = side.dark, amoled = side.amoled, systemBars = false) {
                        val scheme = MaterialTheme.colorScheme
                        colours = Colours(
                            scheme.primary, accentShape, dev.lelonio.square.ui.actionAccent(word = true),
                            dev.lelonio.square.ui.actionAccent(word = false), scheme.primaryContainer, scheme.onPrimaryContainer,
                            GlassDefaults.floatingTint().overlay, GlassDefaults.controlTint().overlay,
                        )
                    }
                }
            }
        }
        for ((name, make) in InventedCovers.all) {
            val bitmap = make()
            val tone = pictureToneOf(bitmap)
            val wash = InventedCovers.wash(bitmap)
            for (next in Side.entries) {
                compose.runOnIdle {
                    side = next
                    cover = InventedCovers.seed(bitmap) to tone
                }
                compose.waitForIdle()
                read("${next.name}, $name", page(next, wash, tone), colours)
            }
        }
    }

    private fun Rgb.glass(film: Color) = under(Rgb(film), film.alpha.toDouble())

    @Test fun theWordsAndTheShapesAreSeenOnTheRealPage() {
        val weak = mutableListOf<String>()
        eachCover { name, page, colours ->
            fun check(what: String, colour: Color, grounds: List<Rgb>, least: Double) {
                val ink = Rgb(colour)
                val worst = grounds.minBy { contrast(ink, it) }
                val ratio = contrast(ink, worst)
                if (ratio < least) weak += "$name: $what $ink su $worst, %.2f".format(ratio)
            }
            check("parola", colours.word, page, 4.45)
            check("parola sul vetro", colours.word, page.map { it.glass(colours.pane) }, 4.45)
            check("nome acceso", colours.name, page, 4.45)
            check("barra", colours.shape, page, 2.95)
            check("icona sul tasto", colours.icon, page.map { it.glass(colours.control) }, 2.95)
        }
        assertTrue(weak.joinToString("\n"), weak.isEmpty())
    }

    /** A-6: the shape of a secondary button on the page itself, and its word. */
    @Test fun theSecondaryButtonHasAShapeOnTheRealPage() {
        val weak = mutableListOf<String>()
        eachCover { name, page, colours ->
            val tint = Rgb(colours.tint)
            val worst = page.minBy { contrast(tint, it) }
            if (contrast(tint, worst) < 1.12) weak += "$name: tasto $tint su $worst, %.2f".format(contrast(tint, worst))
            if (contrast(Rgb(colours.onTint), tint) < 4.45) weak += "$name: parola del tasto %.2f".format(contrast(Rgb(colours.onTint), tint))
        }
        assertTrue(weak.joinToString("\n"), weak.isEmpty())
    }

    /** What the eye was promised in exchange: bars and icons no further from the cover than the words. */
    @Test fun theShapesStayNearerToTheCover() {
        var nearer = 0
        var further = 0
        eachCover { name, _, colours ->
            val seed = InventedCovers.seed(InventedCovers.all.getValue(name.substringAfter(", ")).invoke())
            val word = Oklch.distance(seed, colours.word)
            val shape = Oklch.distance(seed, colours.shape)
            if (shape < word - 0.02f) nearer++
            if (shape > word + 0.005f) further++
        }
        assertTrue("$further covers have a bar further from them than the words", further == 0)
        assertTrue("only $nearer sides of a cover have a truer bar", nearer >= 20)
    }

    /** A-11: what is on is never the dimmest of the row. A black sleeve by night, a white one by day. */
    @Test fun aGreyCoverLightsWhatIsOnInAColour() {
        eachCover { name, _, colours ->
            assertTrue("$name: nome ${colours.name}", Oklch.of(colours.name).c >= 0.03f)
            assertTrue("$name: icona ${colours.icon}", Oklch.of(colours.icon).c >= 0.03f)
        }
    }
}
