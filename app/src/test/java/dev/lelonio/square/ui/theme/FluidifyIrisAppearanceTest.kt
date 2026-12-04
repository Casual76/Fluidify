package dev.lelonio.square.ui.theme

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.storage.EngineAppearanceLayer
import dev.antigravity.fluidengine.ui.fluid.FluidAccentPicker
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class FluidifyIrisAppearanceTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `the shared Appearance selector has one selected Iris dot for legacy Indigo`() {
        val settings = EngineAppearanceLayer(accent = "#5856D6")
            .applyTo(FluidifyDefaultAccentSettings)
            .accentSettings()

        compose.setContent {
            FluidTheme(settings = settings, brand = FluidifyDefaultBrand, systemBars = false) {
                FluidAccentPicker(
                    settings = settings,
                    onSettingsChange = {},
                    brand = FluidifyDefaultBrand,
                    dynamicColor = null,
                )
            }
        }

        compose.onAllNodesWithContentDescription("Iris").assertCountEquals(1)
        compose.onNodeWithContentDescription("Iris").assertIsSelected()
        compose.onAllNodesWithContentDescription("Indigo").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Indaco").assertCountEquals(0)
    }
}
