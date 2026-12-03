package dev.lelonio.square.ui.theme

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.AccentPreset
import dev.antigravity.fluidengine.ui.theme.fluidAccentPresets

// FY-02: switch this to FluidDefaultBrand with the common indigo in R25.
internal val FluidifyDefaultBrand = fluidAccentPresets.first { it.name == "ocean" }
internal val FluidifyDefaultAccentSettings = EngineSettings()

internal fun artworkAccentPreset(seed: Color) = AccentPreset("artwork", "", seed, seed)

internal fun EngineSettings.accentSettings() = FluidifyDefaultAccentSettings.copy(
    accentMode = accentMode,
    customAccentName = customAccentName,
    dynamicColorEnabled = dynamicColorEnabled,
)
