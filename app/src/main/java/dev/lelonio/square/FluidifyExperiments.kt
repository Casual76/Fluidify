// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square

import android.content.Context
import dev.antigravity.fluidengine.foundation.lab.FluidExperiment
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentRequirement
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentStatus
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabState
import dev.antigravity.fluidengine.ui.fluid.lab.FluidLabLabelResources
import dev.lelonio.square.playback.soloist.Soloist
import dev.lelonio.square.playback.soloist.SoloistChoice
import dev.lelonio.square.playback.soloist.SoloistRuntime
import dev.lelonio.square.playback.soloist.SoloistSwitch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Fluidify's experimental features, in the engine's Lab (FluidLab, F8.92):
 * Settings → App → «Experimental features». Each is off until the listener
 * switches it on, and each can be switched off for everyone from the
 * manifest (`experiment.<key>.off`) without losing anyone's choice.
 */
object FluidifyExperiments {
    /** The Lab's key: the remote flags are `experiment.soloist.off` and `experiment.soloist.hidden`. */
    const val SOLOIST_KEY = "soloist"

    /**
     * Spotify's Soloist as the phone's player (plan: docs/piano-4.0/soloist/).
     * Off by default, asked for confirmation before it is switched on, and
     * only where it can run: a 64-bit ARM phone, and a build of Fluidify that
     * carries Soloist's runtime (`-Pfluidify.soloist=true`).
     *
     * The words are the app's resources (engine F8.98), so Android picks the
     * app's language for them; `soloist_lab_*` in `strings_soloist_ui.xml`.
     * Switched on, its row links to the Soloist page («Soloist settings ›»,
     * F8.99): the section says where that goes (`onOpenSettings`).
     */
    fun soloist(
        runtimePresent: () -> Boolean,
        arm64: FluidExperimentRequirement = FluidExperimentRequirement.arm64(R.string.soloist_lab_requirement_arm64),
    ) = FluidExperiment(
        key = SOLOIST_KEY,
        titleRes = R.string.soloist_lab_title,
        summaryRes = R.string.soloist_lab_summary,
        warningRes = R.string.soloist_lab_warning,
        requirements = listOf(
            arm64,
            FluidExperimentRequirement("soloist-runtime", R.string.soloist_lab_requirement_runtime, runtimePresent),
        ),
        confirmBeforeEnabling = true,
        hasSettings = true,
    )

    /**
     * The Lab's own words in the app's languages (engine F8.98): the
     * section, its states, the confirmation, and «%1$s settings» (F8.99).
     */
    val LabWords = FluidLabLabelResources(
        sectionTitle = R.string.lab_section_title,
        sectionFootnote = R.string.lab_section_footnote,
        experimentalBadge = R.string.lab_experimental,
        turnedOffRemotely = R.string.lab_turned_off,
        unavailable = R.string.lab_unavailable,
        nextLaunch = R.string.lab_next_launch,
        confirmTitle = R.string.lab_confirm_title,
        confirmDefault = R.string.lab_confirm_default,
        confirmTurnOn = R.string.lab_turn_on,
        cancel = R.string.lab_cancel,
        openSettings = R.string.lab_open_settings,
    )

    /**
     * All of them, for `FluidLab.create`. Whether this build carries Soloist
     * is a constant (no disk at the Lab's birth): the runtime's files are
     * checked by Soloist itself, and only once it is switched on.
     */
    fun all(): List<FluidExperiment> = listOf(soloist(runtimePresent = { SoloistRuntime.packaged }))

    /**
     * Only what this phone and this build can run: a feature whose
     * requirements are not met (Soloist in a build without it, or on a
     * 32-bit phone) has no row at all rather than a row switched off with
     * «Not included» (Alessio, 4/12). Only the settings section uses this
     * visibility rule; the Lab keeps the experiment registered.
     */
    internal fun isOffered(experiment: FluidExperiment): Boolean = experiment.unmetRequirement() == null

    /**
     * What the Lab says about Soloist, as `:soloist` reads it. The listener's
     * choice counts while the feature is visible; switched off from afar it is
     * kept and Soloist is suspended (`SoloistRemotePolicy(suspended = true)`),
     * as Alessio's emergency brake wants. Missing requirements leave the
     * saved choice dormant so the playback link has no work to start.
     */
    fun soloistChoice(state: FluidLabState): SoloistChoice {
        val status = state.status(SOLOIST_KEY)
        return SoloistChoice(
            wanted = state.isChosen(SOLOIST_KEY) &&
                (status == FluidExperimentStatus.Available || status == FluidExperimentStatus.TurnedOffRemotely),
            remoteOff = status == FluidExperimentStatus.TurnedOffRemotely,
        )
    }

    /**
     * Keeps `:soloist`'s switch on the Lab: set at once (before the playback
     * service or the renewal can ask), then at every change, which is also
     * passed to Soloist (renewal scheduled or cancelled, Soloist stopped when
     * it should no longer run) off the main thread.
     */
    fun linkSoloist(context: Context, lab: FluidLab, scope: CoroutineScope) {
        val app = context.applicationContext
        val first = soloistChoice(lab.state.value)
        SoloistSwitch.set(first)
        scope.launch {
            // Compared with what was passed on, not dropped by position: a change made
            // between the line above and this collector is the collector's first value.
            var passed = first
            lab.state.map(::soloistChoice).distinctUntilChanged().collect { choice ->
                if (choice == passed) return@collect
                passed = choice
                SoloistSwitch.set(choice)
                runCatching { Soloist.get(app).onSwitch(choice) }
                    .onFailure { android.util.Log.w("FluidifyLab", "Soloist switch: ${it.javaClass.simpleName}") }
            }
        }
    }

    /**
     * Whether the manifest's flags are worth fetching now: only for someone
     * who switched Soloist on, on a build that carries it. Anyone else pays no
     * network for it; the cached copy still applies.
     */
    fun wantsManifest(lab: FluidLab): Boolean =
        lab.experiment(SOLOIST_KEY)?.let(::isOffered) == true && lab.state.value.isChosen(SOLOIST_KEY)

    /** The probe page (test builds) turns the same switch: the Lab's, never one of its own. */
    fun setSoloist(lab: FluidLab, on: Boolean) {
        lab.experiment(SOLOIST_KEY)?.let { lab.setEnabled(it, on) }
    }
}
