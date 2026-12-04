package dev.lelonio.square.ui.theme

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.AccentPreset
import dev.antigravity.fluidengine.ui.theme.FluidDefaultBrand

/**
 * FY-02 (engine R25, F8.91): the Pampa indigo every Pampa app starts from, #504CC7 light and
 * #8A89E2 dark. The engine's own preset, not a copy: FluidTheme recognises it (the softer aurora
 * of the Pampa dark side), and a later change of the common indigo reaches Fluidify by itself.
 * The playing cover still wins; with nothing playing the Pampa Store choice does.
 */
internal val FluidifyDefaultBrand: AccentPreset = FluidDefaultBrand
internal val FluidifyDefaultAccentSettings = EngineSettings()

internal fun artworkAccentPreset(seed: Color) = AccentPreset("artwork", "", seed, seed)

internal fun EngineSettings.accentSettings() = FluidifyDefaultAccentSettings.copy(
    accentMode = accentMode,
    customAccentName = customAccentName,
    dynamicColorEnabled = dynamicColorEnabled,
)
