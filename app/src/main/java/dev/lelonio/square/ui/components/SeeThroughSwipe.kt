package dev.lelonio.square.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeAction
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeState
import dev.antigravity.fluidengine.ui.fluid.fluidSwipeActions

/**
 * The engine's swipe on a row, with no ground of the row's own.
 *
 * While a row moves, `fluidSwipeActions` paints the row's fill under it, because the action's space
 * is behind; left unspecified that fill is the opaque surface of a list group. The rows of a record
 * and of the search stand on the page itself — the blurred cover, the page's veil — and an opaque
 * fill drew a band across it for as long as the finger was down (FY-56, which the old
 * `SwipeToQueue` had learnt). One place for every such row, so the pages cannot drift apart and
 * `SquareThemeBackgroundTest` drags the same thing the rows use.
 */
@Composable
fun Modifier.seeThroughSwipe(
    state: FluidSwipeState,
    startAction: FluidSwipeAction? = null,
    endAction: FluidSwipeAction? = null,
): Modifier = fluidSwipeActions(
    state = state,
    startAction = startAction,
    endAction = endAction,
    fill = Color.Transparent,
)
