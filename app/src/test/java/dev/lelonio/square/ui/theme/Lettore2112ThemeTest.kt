package dev.lelonio.square.ui.theme

import android.app.Application
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidProgressBar
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.lelonio.square.captureForPixels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The theme's colours, on its three sides (G2-1, G2-2, G2-3, G3-45, G1-13).
 *
 * One cause for the first three: `surface` was a white at ten per cent, and whatever reads it as a colour
 * (a sum of contrasts, a page laid over a sheet, the solid glass below Android 12) read white.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class Lettore2112ThemeTest {
    @get:Rule val compose = createComposeRule()

    private enum class Side(val dark: Boolean, val amoled: Boolean) {
        Chiaro(false, false), Scuro(true, false), Nero(true, true)
    }

    private val covers = mapOf(
        "nera" to Color(0xFF050505),
        "bianca" to Color(0xFFF7F7F7),
        "grigia" to Color(0xFF808080),
        "blu notte" to Color(0xFF0B1A40),
        "viola" to Color(0xFF26154E),
        "rossa" to Color(0xFFE5202A),
        "arancio" to Color(0xFFFF9500),
        "gialla" to Color(0xFFFFD60A),
        "verde" to Color(0xFF1ED760),
        "rosa" to Color(0xFFE17590),
    )

    private fun contrast(a: Color, b: Color): Float {
        val hi = maxOf(a.luminance(), b.luminance())
        val lo = minOf(a.luminance(), b.luminance())
        return (hi + 0.05f) / (lo + 0.05f)
    }

    private fun eachSide(seed: Color? = null, read: (String, ColorScheme) -> Unit) {
        var side by mutableStateOf(Side.Chiaro)
        lateinit var scheme: ColorScheme
        compose.setContent {
            SquareTheme(seed = seed, darkTheme = side.dark, amoled = side.amoled, systemBars = false) {
                scheme = MaterialTheme.colorScheme
            }
        }
        for (next in Side.entries) {
            side = next
            compose.waitForIdle()
            read(next.name, scheme)
        }
    }

    @Test fun theSurfaceIsAColourAndNotAFilm() = eachSide { side, scheme ->
        assertEquals("$side: alpha", 1f, scheme.surface.alpha)
        assertTrue("$side: ${scheme.surface}", (scheme.surface.luminance() > 0.5f) == (side == Side.Chiaro.name))
        // Told apart from the floor it stands on: glass below Android 12 is painted in it.
        assertTrue("$side: same as the page", scheme.surface != scheme.background)
        assertTrue("$side: ink on it", contrast(scheme.onSurface, scheme.surface) >= 12f)
    }

    /** G3-45: seven per cent of the ink over the page, and on true black that is seventeen, not one. */
    @Test fun theGroupsCanBeSeenOnTrueBlack() = eachSide { side, scheme ->
        val fill = scheme.surfaceContainerLow
        assertEquals("$side: alpha", 1f, fill.alpha)
        if (side == Side.Nero.name) {
            for ((name, channel) in listOf("red" to fill.red, "green" to fill.green, "blue" to fill.blue)) {
                assertTrue("$name is ${channel * 255}", channel * 255 >= 14f)
            }
        }
    }

    /** G2-1: the part already played is the cover's colour. It was pure black on nine covers out of ten. */
    @Test fun thePlayedPartOfABarIsNeverBlackOnTheDarkSides() {
        var side by mutableStateOf(Side.Scuro)
        var seed by mutableStateOf(covers.getValue("rosa"))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            SquareTheme(seed = seed, darkTheme = side.dark, amoled = side.amoled, systemBars = false) {
                Box(Modifier.size(200.dp, 20.dp).background(Color(0xFF261F32))) {
                    FluidProgressBar(progress = { 1f }, height = 20.dp, modifier = Modifier.testTag("bar"))
                }
            }
        }
        for (next in listOf(Side.Scuro, Side.Nero)) for ((name, cover) in covers) {
            side = next
            seed = cover
            compose.mainClock.advanceTimeBy(1_500)
            val file = "build/lettore-2112/barra-${next.name}-$name.png"
            compose.onNodeWithTag("bar").captureForPixels(file)
            val bitmap = BitmapFactory.decodeFile(file)
            val pixel = Color(bitmap.getPixel(bitmap.width / 2, bitmap.height / 2))
            bitmap.recycle()
            assertTrue(
                "${next.name}, copertina $name: $pixel is ${contrast(pixel, Color(0xFF261F32))}:1",
                contrast(pixel, Color(0xFF261F32)) >= 3f,
            )
        }
    }

    /** G2-3: with no blur to draw, a pane is its fallback, and the ink has to read on it. */
    @Test @Config(sdk = [30]) fun theSolidGlassBelowAndroid12HoldsTheInk() {
        var side by mutableStateOf(Side.Chiaro)
        var panes = emptyMap<String, Color>()
        var ink = Color.Unspecified
        var page = Color.Unspecified
        compose.setContent {
            SquareTheme(darkTheme = side.dark, amoled = side.amoled, systemBars = false) {
                panes = mapOf(
                    "bar" to GlassDefaults.barTint().fallback,
                    "floating" to GlassDefaults.floatingTint().fallback,
                    "control" to GlassDefaults.controlTint().fallback,
                    "modal" to GlassDefaults.modalTint().fallback,
                )
                ink = Ink
                page = pageFloor
            }
        }
        for (next in Side.entries) {
            side = next
            compose.waitForIdle()
            for ((name, pane) in panes) for (behind in listOf(page, Color.White, Color.Black)) {
                val body = pane.compositeOver(behind)
                assertTrue(
                    "${next.name}, $name over $behind: ${contrast(ink, body)}:1",
                    contrast(ink, body) >= 4.5f,
                )
            }
        }
    }

    /** G1-13: «Riprova», «Cancella» and the playing title are written in the accent, on the page and in groups. */
    @Test fun theCoversColourReadsOnThePageAndInItsGroups() {
        var side by mutableStateOf(Side.Chiaro)
        var seed by mutableStateOf<Color?>(null)
        lateinit var scheme: ColorScheme
        compose.mainClock.autoAdvance = false
        compose.setContent {
            SquareTheme(seed = seed, darkTheme = side.dark, amoled = side.amoled, systemBars = false) {
                scheme = MaterialTheme.colorScheme
            }
        }
        val wrong = mutableListOf<String>()
        for (next in Side.entries) for ((name, cover) in covers) {
            compose.runOnIdle { side = next; seed = cover }
            // The accent slides to the new cover, and what counts is where it stops.
            compose.mainClock.advanceTimeBy(1_500)
            compose.waitForIdle()
            val grounds = listOf(
                "pagina" to scheme.background,
                "gruppo" to scheme.surfaceContainerLow,
                "superficie" to scheme.surface,
            )
            for ((where, ground) in grounds) {
                val ratio = contrast(scheme.primary, ground)
                if (ratio < 4.5f) wrong += "${next.name}, copertina $name, $where: $ratio:1"
            }
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    /**
     * G3b-05: a secondary button has a shape, on the page, on a sheet and in a group, whatever the cover; and
     * its word is read on it.
     */
    @Test fun theSecondaryButtonHasAShape() {
        var side by mutableStateOf(Side.Chiaro)
        var seed by mutableStateOf<Color?>(null)
        lateinit var scheme: ColorScheme
        compose.mainClock.autoAdvance = false
        compose.setContent {
            SquareTheme(seed = seed, darkTheme = side.dark, amoled = side.amoled, systemBars = false) {
                scheme = MaterialTheme.colorScheme
            }
        }
        val wrong = mutableListOf<String>()
        for (next in Side.entries) for ((name, cover) in covers.entries.map { it.key to it.value } + ("nessuna" to null)) {
            compose.runOnIdle { side = next; seed = cover }
            compose.mainClock.advanceTimeBy(1_500)
            compose.waitForIdle()
            val fill = scheme.primaryContainer
            if (fill.alpha < 1f) wrong += "${next.name}, copertina $name: trasparente (${fill.alpha})"
            val seen = fill.compositeOver(scheme.background)
            for ((where, ground) in listOf("pagina" to scheme.background, "foglio" to scheme.surface.copy(alpha = 1f),
                "riquadro" to scheme.surfaceContainerLow)) {
                val ratio = contrast(seen, ground)
                if (ratio < 1.15f) wrong += "${next.name}, copertina $name, $where: $ratio:1"
            }
            val word = contrast(scheme.onPrimaryContainer, seen)
            if (word < 4.5f) wrong += "${next.name}, copertina $name, parola: $word:1"
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    /** Every role is a colour. The three that are not are named here, each with its reason. */
    @Test fun threeRolesAreSeeThroughAndNoMore() {
        eachSide { side, scheme ->
            val roles = mapOf(
                "primary" to scheme.primary, "onPrimary" to scheme.onPrimary, "primaryContainer" to scheme.primaryContainer,
                "onPrimaryContainer" to scheme.onPrimaryContainer, "inversePrimary" to scheme.inversePrimary,
                "secondary" to scheme.secondary, "onSecondary" to scheme.onSecondary,
                "secondaryContainer" to scheme.secondaryContainer, "onSecondaryContainer" to scheme.onSecondaryContainer,
                "tertiary" to scheme.tertiary, "onTertiary" to scheme.onTertiary,
                "tertiaryContainer" to scheme.tertiaryContainer, "onTertiaryContainer" to scheme.onTertiaryContainer,
                "background" to scheme.background, "onBackground" to scheme.onBackground,
                "surface" to scheme.surface, "onSurface" to scheme.onSurface, "surfaceVariant" to scheme.surfaceVariant,
                // Written over glass and over covers, where a solid grey would be somebody else's grey.
                "onSurfaceVariant" to null,
                // Material's own film over a raised surface, which the engine turns off by leaving it empty.
                "surfaceTint" to null,
                "inverseSurface" to scheme.inverseSurface,
                "inverseOnSurface" to scheme.inverseOnSurface, "error" to scheme.error, "onError" to scheme.onError,
                "errorContainer" to scheme.errorContainer, "onErrorContainer" to scheme.onErrorContainer,
                "outline" to scheme.outline,
                // A line drawn over whatever is there, and never a ground.
                "outlineVariant" to null,
                "scrim" to scheme.scrim, "surfaceBright" to scheme.surfaceBright, "surfaceDim" to scheme.surfaceDim,
                "surfaceContainer" to scheme.surfaceContainer, "surfaceContainerHigh" to scheme.surfaceContainerHigh,
                "surfaceContainerHighest" to scheme.surfaceContainerHighest,
                "surfaceContainerLow" to scheme.surfaceContainerLow, "surfaceContainerLowest" to scheme.surfaceContainerLowest,
            )
            val seeThrough = roles.filterValues { it != null && it.alpha < 1f }.keys
            assertEquals(side, emptySet<String>(), seeThrough)
        }
    }
}
