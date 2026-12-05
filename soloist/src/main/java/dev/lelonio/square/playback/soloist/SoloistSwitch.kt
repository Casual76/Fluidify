// SPDX-License-Identifier: GPL-3.0-or-later
// The experimental switch is the engine's Lab (FluidLab, F8.92, engine R24):
// the app declares Soloist there and says here what the Lab says. This module
// does not know the Lab, so it can be built and tested on its own.
package dev.lelonio.square.playback.soloist

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * What the Lab says about Soloist.
 *
 * @param wanted the listener switched it on (their choice, kept even while the
 *   developer has it switched off from afar).
 * @param remoteOff the developer switched it off for everyone
 *   (`experiment.soloist.off` in the manifest): Soloist is suspended, as with
 *   [SoloistRemotePolicy.suspended], and the choice comes back when the flag does.
 */
data class SoloistChoice(val wanted: Boolean = false, val remoteOff: Boolean = false)

/**
 * The switch, for the whole process. The app sets it from the Lab as soon as
 * it starts (before the playback service or the renewal can ask) and at each
 * change; off until then.
 */
object SoloistSwitch {
    private val _state = MutableStateFlow(SoloistChoice())
    val state: StateFlow<SoloistChoice> = _state.asStateFlow()

    val current: SoloistChoice get() = _state.value

    fun set(choice: SoloistChoice) {
        _state.value = choice
    }
}

/** The remote brake as it applies now: the manifest's, suspended as well when the Lab's flag is on. */
fun SoloistRemotePolicy.withRemoteOff(remoteOff: Boolean): SoloistRemotePolicy =
    if (remoteOff && !suspended) copy(suspended = true) else this

/**
 * The Lab's remote off switch read from the manifest's JSON (`engine.flags`,
 * merged with `engine.overrides[<applicationId>].flags`, as the engine does in
 * `resolveEngineConfig`). The daily renewal fetches the manifest itself, with
 * no Lab in sight: it reads the flag here, so a Soloist switched off from afar
 * is not renewed either.
 */
object SoloistRemoteFlag {
    /** `FluidLab.RemoteFlagPrefix` + the Lab's key + `.off`. */
    const val OFF = "experiment.soloist.off"

    /** Reject malformed policy fields instead of treating them as a switch-on. */
    internal fun validated(root: JsonObject, applicationId: String?): Boolean? = runCatching {
        val engine = root["engine"]?.let { it as? JsonObject ?: return null } ?: return false
        val shared = engine["flags"]?.let { it as? JsonObject ?: return null }
        val overrides = engine["overrides"]?.let { it as? JsonObject ?: return null }
        val own = applicationId?.let { id ->
            overrides?.get(id)?.let { it as? JsonObject ?: return null }
                ?.get("flags")?.let { it as? JsonObject ?: return null }
        }
        val default = shared?.get(OFF)?.let { it.jsonPrimitive.booleanOrNull ?: return null }
        own?.get(OFF)?.let { it.jsonPrimitive.booleanOrNull ?: return null } ?: default ?: false
    }.getOrNull()
}
