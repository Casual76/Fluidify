package dev.lelonio.square.ui.player

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.Translate
import com.adamglin.phosphoricons.regular.Translate
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassControlSurface
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.lelonio.square.R
import dev.lelonio.square.ui.components.controlTintOnPhoto
import dev.lelonio.square.ui.theme.LocalOnPicture

/**
 * Whether to read the song in your own language as well.
 *
 * Built in Fluidify on the engine's [glassControlSurface], [LocalFluidHaptics] and
 * [lyricsPriorityTap]: a 44 dp control glass lens inside a 48 dp touch target that claims
 * touches on the initial pass above the scrollable lyrics and player collapse drag, while
 * letting the engine's glass surface drive its own native lens press and specular glow
 * without scaling a glass node from outside.
 */
@Composable
fun TranslationToggle(
    on: Boolean,
    /** Turns the glyph into a spinner while the lines are away being translated. */
    busy: Boolean = false,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val change by rememberUpdatedState(onChange)
    val state by rememberUpdatedState(on)
    val haptics = LocalFluidHaptics.current
    val onPicture = LocalOnPicture.current
    val label = stringResource(R.string.translation)
    val status = stringResource(
        if (busy) R.string.wf_i13_translation_loading
        else if (on) R.string.wf_i13_on else R.string.wf_i13_off,
    )
    val toggle: () -> Unit = {
        val next = !state
        haptics.play(if (next) FluidHapticEvent.ToggleOn else FluidHapticEvent.ToggleOff)
        change(next)
    }

    Box(
        modifier
            .size(TOUCH_TARGET)
            .semantics(mergeDescendants = true) {
                role = Role.Switch
                contentDescription = label
                stateDescription = status
                toggleableState = if (on) ToggleableState.On else ToggleableState.Off
                onClick { toggle(); true }
            }
            .onKeyEvent { event ->
                if (event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.Spacebar) {
                    if (event.type == KeyEventType.KeyUp) toggle()
                    true
                } else false
            }
            .focusable()
            .lyricsPriorityTap(onTap = toggle),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(LENS_SIZE)
                .glassControlSurface(
                    backdrop = LocalFluidCanvasBackdrop.current ?: currentGlassBackdrop(),
                    shape = FluidCapsuleShape,
                    tint = if (onPicture) controlTintOnPhoto() else GlassDefaults.controlTint(),
                    optics = GlassDefaults.buttonOptics(),
                    // Never lit in the accent: the accent comes from the cover, and a
                    // light one under the page's white glyph is a glyph nobody can
                    // read. The filled glyph says it is on (see below).
                    selected = false,
                    interactive = true,
                ),
            contentAlignment = Alignment.Center,
        ) {
            // A turning ring while the lines are away, in place of the glyph: the
            // wait is a request over the network on a song nobody has asked for
            // before, and a button that only dimmed looked like one that had not
            // registered the press.
            if (busy) {
                FluidSpinner(size = 18.dp, color = GlassInk)
            } else {
                Icon(
                    if (on) PhosphorIcons.Fill.Translate else PhosphorIcons.Regular.Translate,
                    contentDescription = null,
                    // The page's ink throughout, as the dial is: the filled glyph
                    // is what says it is on, and a coloured one competes with the
                    // artwork.
                    tint = GlassInk,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

private val LENS_SIZE = 44.dp
private val TOUCH_TARGET = 48.dp
