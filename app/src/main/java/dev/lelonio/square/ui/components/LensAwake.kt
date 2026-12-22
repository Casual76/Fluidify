package dev.lelonio.square.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/**
 * Goes round the engine's glass tabs, so that their lens follows the choice.
 *
 * Until its first animation the lens reads where it stands from a plain field, and nothing tells its layer when
 * the animated position takes over. It moves only once something has it measured again, and that is when the tab
 * it goes to is not as wide as the one it leaves. «Artista» and «Crediti» are, to the pixel, on a phone at twice
 * the density: the credits opened and the lens stayed on the artist. A density one part in ten thousand larger,
 * two frames in, makes every layer inside read itself again and changes no measure.
 *
 * To be taken away when the engine keeps that field in a state; asked for in LETTORE-21-12.md.
 */
@Composable
internal fun LensAwake(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    var awake by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        repeat(2) { withFrameNanos { } }
        awake = true
    }
    CompositionLocalProvider(
        LocalDensity provides if (awake) Density(density.density * 1.0001f, density.fontScale) else density,
        content = content,
    )
}
