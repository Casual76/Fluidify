// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics

/**
 * A tile that opens on a tap and offers [actions] on a long press, with the engine's context menu: the
 * press lifts this very tile and the entries grow from its nearest corner. The same in the library, in
 * Home and on an artist's page.
 *
 * The list is asked for when the menu opens, so it says how things stand then. With nothing to offer the
 * tile answers the tap alone.
 */
@Composable
internal fun Modifier.menuTile(
    onClick: () -> Unit,
    pressedScale: Float = FluidPressFeedback.DefaultYieldScale,
    actions: (() -> List<FluidContextAction>)?,
): Modifier {
    if (actions == null) return fluidPressable(onClick = onClick, pressedScale = pressedScale)
    val menu = rememberFluidContextMenu(actions = actions)
    // The menu's own word, the engine's Open, and only if it opens: the platform's LongPress came on top
    // of it, outside the 70 ms net, and read as a knock-knock.
    val haptics = LocalFluidHaptics.current
    return fluidContextMenuAnchor(menu).fluidPressable(
        onClick = onClick,
        onLongClick = { if (menu.open()) haptics.play(FluidHapticEvent.Open) },
        pressedScale = pressedScale,
        longClickHaptic = null,
    )
}
