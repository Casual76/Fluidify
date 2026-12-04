// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square

import android.content.Context
import dev.antigravity.fluidengine.foundation.lab.FluidExperiment
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentRequirement
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentStatus
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabState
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
     */
    fun soloist(
        runtimePresent: () -> Boolean,
        arm64: FluidExperimentRequirement = FluidExperimentRequirement.Arm64,
    ) = FluidExperiment(
        key = SOLOIST_KEY,
        title = "Soloist",
        summary = "Plays Spotify with Soloist, Spotify's own player, in lossless quality when your plan has it. " +
            "When Soloist cannot play, Fluidify's built-in player takes over by itself. Audio effects are off while Soloist plays.",
        titleItalian = "Soloist",
        summaryItalian = "Suona Spotify con Soloist, il player di Spotify, in qualità lossless se il tuo abbonamento la include. " +
            "Quando Soloist non può suonare, torna da solo il player di Fluidify. Con Soloist gli effetti audio sono spenti.",
        warning = "Soloist is Spotify's player for Linux; Fluidify runs it in a way Spotify does not plan for. " +
            "It may stop working with any update, it signs in with your Spotify account and a key you create on " +
            "Spotify's developer site, and it uses more data and battery.",
        warningItalian = "Soloist è il player di Spotify per Linux; Fluidify lo fa girare in un modo che Spotify non prevede. " +
            "Può smettere di funzionare a ogni aggiornamento, entra col tuo account Spotify e con una chiave che crei " +
            "sul sito di Spotify per sviluppatori, e consuma più dati e batteria.",
        requirements = listOf(
            arm64,
            FluidExperimentRequirement(
                key = "soloist-runtime",
                reason = "Not included in this version of Fluidify",
                reasonItalian = "Non incluso in questa versione di Fluidify",
                check = runtimePresent,
            ),
        ),
        confirmBeforeEnabling = true,
    )

    /**
     * All of them, for `FluidLab.create`. Whether this build carries Soloist
     * is a constant (no disk at the Lab's birth): the runtime's files are
     * checked by Soloist itself, and only once it is switched on.
     */
    @Suppress("UNUSED_PARAMETER")
    fun all(context: Context): List<FluidExperiment> = offered(listOf(soloist(runtimePresent = { SoloistRuntime.packaged })))

    /**
     * Only what this phone and this build can run: a feature whose
     * requirements are not met (Soloist in a build without it, or on a
     * 32-bit phone) has no row at all rather than a row switched off with
     * «Not included» (Alessio, 4/12). The requirements cannot change while
     * the app runs, so they are read once, when the Lab is made.
     */
    internal fun offered(experiments: List<FluidExperiment>): List<FluidExperiment> =
        experiments.filter { it.unmetRequirement() == null }

    /**
     * What the Lab says about Soloist, as `:soloist` reads it. The listener's
     * choice counts while the feature is visible; switched off from afar it is
     * kept and Soloist is suspended (`SoloistRemotePolicy(suspended = true)`),
     * as Alessio's emergency brake wants. A phone or build that cannot run it
     * is told apart by `:soloist` itself (UNSUPPORTED).
     */
    fun soloistChoice(state: FluidLabState): SoloistChoice {
        val status = state.status(SOLOIST_KEY)
        return SoloistChoice(
            wanted = state.isChosen(SOLOIST_KEY) && status != FluidExperimentStatus.Hidden,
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
    fun wantsManifest(lab: FluidLab): Boolean = SoloistRuntime.packaged && lab.state.value.isChosen(SOLOIST_KEY)

    /** The probe page (test builds) turns the same switch: the Lab's, never one of its own. */
    fun setSoloist(lab: FluidLab, on: Boolean) {
        lab.experiment(SOLOIST_KEY)?.let { lab.setEnabled(it, on) }
    }
}
