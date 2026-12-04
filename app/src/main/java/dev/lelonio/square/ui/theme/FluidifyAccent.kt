package dev.lelonio.square.ui.theme

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.AccentPreset
import dev.antigravity.fluidengine.ui.theme.FluidDefaultBrand

/**
 * The engine's shared Iris brand supplies the palette and its softer dark aurora. The playing
 * cover takes precedence, then the Pampa Store choice, then Iris.
 */
internal val FluidifyDefaultBrand: AccentPreset = FluidDefaultBrand
internal val FluidifyDefaultAccentSettings = EngineSettings()

internal fun artworkAccentPreset(seed: Color) = AccentPreset("artwork", "", seed, seed)

internal fun EngineSettings.accentSettings() = FluidifyDefaultAccentSettings.copy(
    accentMode = accentMode,
    customAccentName = customAccentName,
    dynamicColorEnabled = dynamicColorEnabled,
)
