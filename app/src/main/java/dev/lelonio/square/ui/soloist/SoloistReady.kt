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
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationPreset
import dev.antigravity.fluidengine.ui.fluid.FluidFullScreenConfirmation
import dev.antigravity.fluidengine.ui.fluid.FluidSweepHost
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSweepController
import dev.lelonio.square.R
import dev.lelonio.square.playback.soloist.SoloistRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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
    const val SWEEP_KEY = "soloist-guide-key"
    const val SWEEP_DOWNLOAD = "soloist-guide-download"
    const val SWEEP_PAIR = "soloist-guide-pair"
    const val SWEEP_FORGET = "soloist-guide-forget"

    private const val PREFS = "fluidify_soloist_ready"
    private const val KEY_CELEBRATED = "celebrated"

    private val _visible = MutableStateFlow(false)
    val visible: StateFlow<Boolean> = _visible.asStateFlow()

    /**
     * One reading at a time, in the order the guide made them. The lock is fair (first come, first
     * served) and is taken on the caller's thread, before going to the disk.
     */
    private val reading = Mutex()

    /**
     * Applies [SoloistReadyGate] to a reading of the guide, and shows the confirmation if it says so.
     *
     * Readings apply in the order they were made: an older one («not complete yet») landing after a
     * newer one would mark the configuration as not celebrated again, and the next reading would
     * show the confirmation a second time. A reading still waiting its turn when the guide's effect
     * moves on is dropped. Once its turn comes it is not cancellable: a reading that marks the
     * configuration as celebrated also shows it. The preferences are read and written off the main
     * thread (the first read of the file waits on the disk).
     */
    suspend fun onGuideRead(context: Context, complete: Boolean, acted: Boolean) {
        val app = context.applicationContext
        reading.withLock {
            withContext(NonCancellable + Dispatchers.IO) {
                val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val celebrated = prefs.getBoolean(KEY_CELEBRATED, false)
                val decision = SoloistReadyGate.next(complete, celebrated, acted)
                if (decision.celebrated != celebrated) {
                    prefs.edit().putBoolean(KEY_CELEBRATED, decision.celebrated).apply()
                }
                if (decision.show) _visible.value = true
            }
        }
    }

    fun dismiss() {
        _visible.value = false
    }

    /** For tests: whether the current configuration is marked as celebrated on disk. */
    internal fun celebratedForTest(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_CELEBRATED, false)

    /** For tests: back to a phone that never celebrated anything. */
    internal fun resetForTest(context: Context) {
        // After any reading still under way: a test's last reading must not land in the next one.
        kotlinx.coroutines.runBlocking {
            reading.withLock {
                _visible.value = false
                context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit()
            }
        }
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
 * (the engine's polite live region) and waits on a «Done» button, which TalkBack can reach. Since
 * engine R38 (FY-62) the whole-screen layer has a name of its own (`fluid_confirmation_dismiss`,
 * «Dismiss», «Chiudi», and the app's six other languages) with the Dismiss action, so it stays a way
 * out with TalkBack too and exploring by touch never lands on a nameless button.
 *
 * It does not vibrate: the droplet that finished the setup has just played its own success.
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
        haptic = false,
        // No tag of the app's own: on the same node it would hide the engine's overlay tag.
        modifier = modifier,
    )
}

/**
 * The engine's wave host (F8.146b) around the whole app, only in the builds that carry Soloist: the
 * one confirmation that uses it is at the end of Soloist's setup, and a build without Soloist keeps
 * exactly the tree it had.
 *
 * At rest the host costs one layer that does nothing (no effect, no overlay, no touch taken). While
 * the wave runs, it refracts the page from the guide's button outwards. The page does not lean: since
 * engine R38 (FY-60) that is the host's default, and a lean turned on would only shift the page,
 * never scale it, because the page is made of glass and the engine never scales a glass node from an
 * ancestor.
 */
@Composable
internal fun SoloistSweepRoot(
    /** Whether this build carries Soloist; a parameter only so that both trees can be tested. */
    packaged: Boolean = SoloistRuntime.packaged,
    content: @Composable () -> Unit,
) {
    if (!packaged) {
        content()
        return
    }
    val controller = rememberFluidSweepController()
    FluidSweepHost(controller = controller) { content() }
}

/** How long the confirmation stays without TalkBack, before «Time to take action» stretches it. */
internal const val READY_HOLD_MS = 2_000L

