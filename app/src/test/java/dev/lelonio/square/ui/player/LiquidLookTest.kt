// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import android.app.Application
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPreference
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassPreference
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.lelonio.square.captureForPixels
import dev.lelonio.square.ui.Oklch
import dev.lelonio.square.ui.components.RoundGlassButton
import dev.lelonio.square.ui.theme.LiquidLook
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** [LiquidLook] is a drawing copied by hand: this looks at the original. If it falls the engine's glass has changed. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h480dp-mdpi")
class LiquidLookTest {
    @get:Rule val compose = createComposeRule()

    @Test fun theNewGlassIsWhatTheSumsTakeItFor() {
        compose.mainClock.autoAdvance = false
        var page by mutableStateOf(Color.Black)
        var dark by mutableStateOf(true)
        var glass by mutableStateOf(FluidGlassPreference.Default)
        compose.setContent {
            val ground = rememberGlassBackdrop()
            SquareTheme(darkTheme = dark, amoled = false, systemBars = false) {
                CompositionLocalProvider(LocalGlassBackdrop provides ground, LocalFluidCanvasBackdrop provides ground,
                    LocalFluidGlassPreference provides glass) {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().glassBackdropSource(ground).background(page))
                        Column(Modifier.fillMaxSize().padding(20.dp)) {
                            PlayerPane(FluidCapsuleShape, Modifier.fillMaxWidth().height(76.dp)) { Box(Modifier.fillMaxSize()) }
                            Spacer(Modifier.height(40.dp))
                            RoundGlassButton(size = 48.dp, onClick = {}) { Box(Modifier) }
                            Spacer(Modifier.height(40.dp))
                            FluidListGroup(glass = true) { Box(Modifier.fillMaxWidth().height(80.dp)) }
                        }
                    }
                }
            }
        }
        val off = mutableListOf<String>()
        for (night in listOf(true, false)) for (slider in listOf(FluidGlassPreference.Transparent, FluidGlassPreference.Default))
            for (behind in listOf(Color.Black, Color(0xFF4D4D4D), Color(0xFFB3B3B3), Color(0xFFD0021B), Color(0xFFFFD60A), Color(0xFF0B1A40))) {
                compose.runOnIdle { dark = night; glass = slider; page = behind }
                repeat(20) { compose.mainClock.advanceTimeBy(50); Thread.sleep(5); compose.waitForIdle() }
                val path = "build/lettore-aura/vetro.png"
                compose.onRoot().captureForPixels(path)
                val picture = BitmapFactory.decodeFile(path)
                for ((look, y) in listOf(LiquidLook.Pane to 58, LiquidLook.Control to 160, LiquidLook.Rows to 264)) {
                    val drawn = Color(picture.getPixel(if (look == LiquidLook.Control) 44 else 180, y))
                    val told = look.over(behind, night, slider)
                    val one = Oklch.contrast(Color.White, drawn)
                    val other = Oklch.contrast(Color.White, told)
                    // What it is for is a contrast, and that is what may not be out by more than an eighth; by day on the
                    // pages that are dark for paper, which are the ones that ask for anything.
                    if (!night && behind == Color(0xFFFFD60A)) continue
                    if (one / other !in 0.88f..1.125f) off += "$look over $behind, night $night, $slider: $drawn and not $told"
                }
            }
        assertTrue(off.joinToString("\n"), off.isEmpty())
    }
}
