// SPDX-License-Identifier: GPL-3.0-or-later
// Salto Estetico (engine R35, F8.146b): «Soloist is ready», full screen, once per configuration,
// with the engine's sweep leaving from the button that finished the setup.
package dev.lelonio.square.ui.soloist

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationPreset
import dev.antigravity.fluidengine.ui.fluid.FluidFullScreenConfirmation
import dev.antigravity.fluidengine.ui.fluid.FluidSweepHost
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSweepController
import dev.lelonio.square.R
import dev.lelonio.square.playback.soloist.SoloistRuntime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * When the end of the setup is celebrated: a pure rule, read at every new reading of the guide.
 *
 * - Not complete: nothing to say, and the configuration is open again — the next completion
 *   (after «forget the pairing», a key taken away, a Soloist downloaded again) is a new one.
 * - Complete and already celebrated: once is enough, whatever the guide reads after.
 * - Complete, not celebrated, and a person pressed a step's button in this run of the guide: the
 *   confirmation answers that press.
 * - Complete, not celebrated, and nobody pressed anything: a configuration finished before (or
 *   before this version) and found on opening the guide. It is marked without a show, so a
 *   celebration never arrives late and out of context.
 */
internal object SoloistReadyGate {
    data class Decision(val show: Boolean, val celebrated: Boolean)

    fun next(complete: Boolean, celebrated: Boolean, acted: Boolean): Decision = when {
        !complete -> Decision(show = false, celebrated = false)
        celebrated -> Decision(show = false, celebrated = true)
        acted -> Decision(show = true, celebrated = true)
        else -> Decision(show = false, celebrated = true)
    }
}

/**
 * The confirmation's state for the whole process, and its one remembered fact: whether the current
 * configuration has been celebrated. Kept in the app's own preferences, not in Soloist's vault:
 * it is a fact about the interface, and losing it costs at most one more confirmation.
 */
internal object SoloistReady {
    /** The sweep's keys for the guide's buttons (see Modifier.fluidSweepOrigin). */
    const val SWEEP_DOWNLOAD = "soloist-guide-download"
    const val SWEEP_PAIR = "soloist-guide-pair"

    private const val PREFS = "fluidify_soloist_ready"
    private const val KEY_CELEBRATED = "celebrated"

    private val _visible = MutableStateFlow(false)
    val visible: StateFlow<Boolean> = _visible.asStateFlow()

    /** Applies [SoloistReadyGate] to a reading of the guide, and shows the confirmation if it says so. */
    fun onGuideRead(context: Context, complete: Boolean, acted: Boolean) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val celebrated = prefs.getBoolean(KEY_CELEBRATED, false)
        val decision = SoloistReadyGate.next(complete, celebrated, acted)
        if (decision.celebrated != celebrated) {
            prefs.edit().putBoolean(KEY_CELEBRATED, decision.celebrated).apply()
        }
        if (decision.show) _visible.value = true
    }

    fun dismiss() {
        _visible.value = false
    }

    /** For tests: back to a phone that never celebrated anything. */
    internal fun resetForTest(context: Context) {
        _visible.value = false
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }
}

/** Whether a screen reader that explores by touch (TalkBack) is on right now. */
internal fun touchExplorationEnabled(context: Context): Boolean =
    runCatching {
        context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true
    }.getOrDefault(false)

/**
 * «Soloist is ready», over everything, as the last child of the app's root (inside its sweep host).
 *
 * The sweep leaves from the last guide button pressed with the sweep's origin on it — the one that
 * started the step that completed the setup. With «Remove animations» the engine shows a short
 * fade, without the wave and without the page leaning.
 *
 * Closing: a tap anywhere, Back, or by itself after a while that follows the system's «Time to
 * take action». With TalkBack on it never goes by itself: it says the title and the sentence once
 * (the engine's polite live region) and waits on a «Done» button, which TalkBack can reach.
 */
@Composable
internal fun SoloistReadyConfirmation(modifier: Modifier = Modifier) {
    val visible by SoloistReady.visible.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val accessibility = LocalAccessibilityManager.current
    val screenReader = remember(visible) { visible && touchExplorationEnabled(context) }
    val hold = remember(accessibility) {
        // Stretched by the system's «Time to take action», never shortened below the base.
        (
            accessibility?.calculateRecommendedTimeoutMillis(
                READY_HOLD_MS, containsIcons = true, containsText = true,
            ) ?: READY_HOLD_MS
        ).coerceAtLeast(READY_HOLD_MS)
    }
    FluidFullScreenConfirmation(
        visible = visible,
        title = stringResource(R.string.salto_soloist_ready_title),
        subtitle = stringResource(R.string.salto_soloist_ready_subtitle),
        onDismiss = SoloistReady::dismiss,
        preset = FluidConfirmationPreset.Success,
        actionLabel = if (screenReader) stringResource(R.string.salto_soloist_ready_close) else null,
        holdDurationMs = if (screenReader) null else hold,
        modifier = modifier.testTag(SOLOIST_READY_TAG),
    )
}

/**
 * The engine's wave host (F8.146b) around the whole app, only in the builds that carry Soloist: the
 * one confirmation that uses it is at the end of Soloist's setup, and a build without Soloist keeps
 * exactly the tree it had.
 *
 * At rest the host costs one layer that does nothing (no effect, no overlay, no touch taken). While
 * the wave runs, it refracts the page from the guide's button outwards. The page does not lean
 * (`enablePageLean = false`): the lean scales the whole page to 97.6%, and the page is made of glass
 * — the engine's own rule is never to scale a glass node from an ancestor, because the glass then
 * refracts content that is no longer where it was.
 */
@Composable
internal fun SoloistSweepRoot(content: @Composable () -> Unit) {
    if (!SoloistRuntime.packaged) {
        content()
        return
    }
    val controller = rememberFluidSweepController()
    FluidSweepHost(controller = controller, enablePageLean = false) { content() }
}

/** How long the confirmation stays without TalkBack, before «Time to take action» stretches it. */
internal const val READY_HOLD_MS = 2_000L

internal const val SOLOIST_READY_TAG = "soloist-ready-confirmation"
