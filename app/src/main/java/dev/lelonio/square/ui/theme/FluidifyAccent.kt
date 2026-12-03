package dev.lelonio.square.ui.theme

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.AccentPreset
import dev.antigravity.fluidengine.ui.theme.fluidAccentPresets

// R22: use the existing indigo preset until F8.91 makes it the common brand.
internal val FluidifyDefaultBrand = fluidAccentPresets.first { it.name == "ocean" }
internal val FluidifyDefaultAccentSettings = EngineSettings()

internal fun artworkAccentPreset(seed: Color) = AccentPreset("artwork", "", seed, seed)

internal fun EngineSettings.accentSettings() = FluidifyDefaultAccentSettings.copy(
    accentMode = accentMode,
    customAccentName = customAccentName,
    dynamicColorEnabled = dynamicColorEnabled,
)
