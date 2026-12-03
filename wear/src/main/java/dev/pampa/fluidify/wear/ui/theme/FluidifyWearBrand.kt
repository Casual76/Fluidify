package dev.pampa.fluidify.wear.ui.theme

import dev.antigravity.fluidengine.ui.theme.fluidAccentPresets

// R22: use the existing indigo preset until F8.91 makes it the common brand.
val FluidifyWearBrand = fluidAccentPresets.first { it.name == "ocean" }
