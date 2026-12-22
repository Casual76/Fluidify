package dev.pampa.fluidify.wear.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/**
 * Lays out [content] at the listener's text size, but no larger than [max]. For the few places that
 * have a fixed room and cannot scroll: there, words any larger are cut rather than read.
 */
@Composable
fun TextNoLargerThan(max: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    if (density.fontScale <= max) content()
    else CompositionLocalProvider(LocalDensity provides Density(density.density, max), content = content)
}
