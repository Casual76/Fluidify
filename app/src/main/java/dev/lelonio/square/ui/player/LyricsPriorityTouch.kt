package dev.lelonio.square.ui.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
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
            var lifted = false

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pointer = event.changes.firstOrNull { it.id == first.id } ?: break
                if (!pointer.pressed) {
                    lifted = pointer.isLift()
                    break
                }
                val delta = pointer.positionChange()
                moved += abs(delta.x) + abs(delta.y)
                pointer.consume()
            }

            if (lifted && moved < viewConfiguration.touchSlop) {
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
            var lifted = false

            // Released only when the finger really comes up. A gesture the system
            // takes away (the panel changing under it, a system gesture) and one
            // cut short by this node leaving are neither a tap nor a drag that
            // ended: the dial must not open, close or knock on its own.
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pointer = event.changes.firstOrNull { it.id == first.id } ?: break
                if (!pointer.pressed) {
                    lifted = pointer.isLift()
                    break
                }
                val stepY = pointer.positionChange().y
                pointer.consume()
                if (stepY != 0f) {
                    moved += abs(stepY)
                    currentStep(stepY, moved, slop)
                }
            }
            if (lifted) currentRelease(moved < slop)
        }
    }
}

/**
 * True when this up is the finger leaving, false when it is a cancel.
 *
 * Compose turns a cancel (`ACTION_CANCEL`, the pointer node going away) into an up whose change
 * is already consumed when it is delivered (`isInitiallyConsumed = previousPressed` in
 * `SuspendingPointerInputModifierNodeImpl.onCancelPointerInput`). A real lift reaches the
 * [PointerEventPass.Initial] pass unconsumed: nothing above these controls takes an up there.
 */
private fun PointerInputChange.isLift(): Boolean = !pressed && previousPressed && !isConsumed
