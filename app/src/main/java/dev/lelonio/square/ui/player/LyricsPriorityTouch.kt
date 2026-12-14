package dev.lelonio.square.ui.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import kotlin.math.abs

/**
 * Priority touch arbitration for Fluidify controls floating directly above the scrollable
 * lyrics list and the player collapse gesture (`PlayerCollapseDrag`).
 *
 * Both ancestors listen on the `Main` pass and claim vertical travel once it passes touch slop.
 * Claiming the pointer on [PointerEventPass.Initial] keeps the gesture owned by the floating
 * control, while the engine's [dev.antigravity.fluidengine.ui.fluid.glassControlSurface]
 * (`interactive = true`, `pressState = null`) still observes every event on `PointerEventPass.Final`
 * with `requireUnconsumed = false` to drive its native lens swell, lean, and specular glow.
 */
internal fun Modifier.lyricsPriorityTap(
    onTap: () -> Unit,
): Modifier = composed {
    val currentTap by rememberUpdatedState(onTap)
    pointerInput(Unit) {
        awaitEachGesture {
            val first = awaitFirstDown(
                requireUnconsumed = false,
                pass = PointerEventPass.Initial,
            )
            first.consume()
            var moved = 0f

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pointer = event.changes.firstOrNull { it.id == first.id } ?: break
                if (!pointer.pressed) break
                val delta = pointer.positionChange()
                moved += abs(delta.x) + abs(delta.y)
                pointer.consume()
            }

            if (moved < viewConfiguration.touchSlop) {
                currentTap()
            }
        }
    }
}

/**
 * Priority vertical dial gesture for [KaraokeDial]: claims touch on [PointerEventPass.Initial]
 * before the lyrics list or player collapse detector can steal it. Keyed on `Unit` so opening
 * the capsule mid-drag never cancels the live gesture.
 */
internal fun Modifier.lyricsPriorityVerticalDial(
    onDown: () -> Unit,
    onVerticalStep: (stepPx: Float, totalMovedPx: Float, touchSlopPx: Float) -> Unit,
    onRelease: (wasTap: Boolean) -> Unit,
): Modifier = composed {
    val currentDown by rememberUpdatedState(onDown)
    val currentStep by rememberUpdatedState(onVerticalStep)
    val currentRelease by rememberUpdatedState(onRelease)
    pointerInput(Unit) {
        awaitEachGesture {
            val first = awaitFirstDown(
                requireUnconsumed = false,
                pass = PointerEventPass.Initial,
            )
            first.consume()
            currentDown()
            var moved = 0f
            val slop = viewConfiguration.touchSlop

            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pointer = event.changes.firstOrNull { it.id == first.id } ?: break
                    if (!pointer.pressed) break
                    val stepY = pointer.positionChange().y
                    pointer.consume()
                    if (stepY != 0f) {
                        moved += abs(stepY)
                        currentStep(stepY, moved, slop)
                    }
                }
            } finally {
                currentRelease(moved < slop)
            }
        }
    }
}
