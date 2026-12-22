// SPDX-License-Identifier: GPL-3.0-or-later
// Ear-detection/device preference coupling follows LibrePods' AirPodsViewModel (2025),
// pinned 89356c08cea3db0b6b54792d9329d09a87cc85fa. Local authority remains Fluidify's.
package dev.lelonio.square.ui.airpods

import dev.lelonio.square.airpods.AirPodsState
import dev.lelonio.square.airpods.CommandProperty
import dev.lelonio.square.airpods.protocol.DesiredStatus
import dev.lelonio.square.airpods.protocol.PropertyValue
import dev.lelonio.square.airpods.runtime.storage.PairSettings

enum class AirPodsMainToggleFailure { UNAVAILABLE, LOCAL_SAVE_FAILED, DEVICE_NOT_SENT }

data class AirPodsMainToggleIssue(
    val property: CommandProperty,
    val failure: AirPodsMainToggleFailure,
)

internal val coordinatedMainProperties = setOf(CommandProperty.EAR_DETECTION_CONFIG, CommandProperty.CONVERSATION)

/** One atomic local update. Ear detection switches on all that its pause and resume need to really
 * work, also with the phone in a pocket: the automations and the background. Switching it off ends
 * only its own two, since other features may be using the rest. Other-app access, disconnect policy
 * and head gestures are never opted in: choices left over from before the automations were switched
 * off do not come back with them, they are asked for again where they belong.
 */
internal fun mainToggleSettings(pair: PairSettings, property: CommandProperty, enabled: Boolean): PairSettings {
    val host = pair.host
    return pair.copy(host = when (property) {
        CommandProperty.EAR_DETECTION_CONFIG -> host.copy(
            earPause = enabled, earResume = enabled,
            otherAppsEnabled = host.otherAppsEnabled && (host.automationsEnabled || !enabled),
            disconnectUnworn = host.disconnectUnworn && (host.automationsEnabled || !enabled),
            headGestures = host.headGestures && (host.automationsEnabled || !enabled),
            automationsEnabled = host.automationsEnabled || enabled,
            fluidifyBackgroundEnabled = host.fluidifyBackgroundEnabled || enabled,
        )
        CommandProperty.CONVERSATION -> host.copy(
            // Enabling an empty selection defaults to attenuation. Disabling the detector
            // preserves both saved choices for the next time it is turned on.
            conversationDuck = host.conversationDuck || (enabled && !host.conversationPause),
        )
        else -> error("Not a coordinated main toggle")
    })
}

/** The earbuds ship with their own detection on, and that alone pauses nothing. The row is on only
 * when taking them off really pauses, also with the phone in a pocket: one touch then does it all. */
internal fun PairSettings.earPauseWorks(): Boolean =
    host.automationsEnabled && host.earPause && host.fluidifyBackgroundEnabled

internal fun AirPodsUiState.mainSwitchOn(property: CommandProperty): Boolean = effectiveNumber(this, property) == 1 &&
    (property != CommandProperty.EAR_DETECTION_CONFIG || pair.earPauseWorks())

internal fun AirPodsUiState.mainToggleAllowed(property: CommandProperty, enabled: Boolean): Boolean {
    if (property == CommandProperty.CONVERSATION && !pair.host.automationsEnabled) return false
    if (!writeAllowed(property, PropertyValue.Number(if (enabled) 1 else 2))) return false
    if (property !in coordinatedMainProperties) return true
    val toggles = if (property == CommandProperty.EAR_DETECTION_CONFIG)
        listOf(LocalToggle.EAR_PAUSE, LocalToggle.EAR_RESUME)
    else listOf(LocalToggle.CA_DUCK, LocalToggle.CA_PAUSE)
    return toggles.all { allowed("local.$it.${if (enabled) "enable" else "disable"}") }
}

/** The earbuds have said in this session that they are already there, and no write of ours is in
 * doubt: there is nothing to ask them, and no confirmation to wait for in vain. */
internal fun AirPodsState.alreadyReads(property: CommandProperty, value: PropertyValue): Boolean =
    propertyObserved(property)?.value == value &&
        desired[property]?.let { !it.wasRequestedIn(generation) || it.status == DesiredStatus.CONFIRMED } != false

/** Save first: a storage failure must never dispatch a device-only half operation.
 * If device admission fails after saving, keep the explicit local intent and report the partial
 * result. No compensating write, retry or fabricated RX: the runtime still requires observations.
 * With [alreadyThere] the choice is only saved on the phone.
 * A true return from send means admitted to the repository, never confirmed by the AirPods.
 */
internal suspend fun coordinateMainToggle(
    property: CommandProperty,
    enabled: Boolean,
    alreadyThere: Boolean = false,
    saveLocal: suspend ((PairSettings) -> PairSettings) -> Boolean,
    send: (PropertyValue.Number) -> Boolean,
): AirPodsMainToggleFailure? {
    require(property in coordinatedMainProperties)
    if (!saveLocal { mainToggleSettings(it, property, enabled) }) return AirPodsMainToggleFailure.LOCAL_SAVE_FAILED
    return if (alreadyThere || send(PropertyValue.Number(if (enabled) 1 else 2))) null else AirPodsMainToggleFailure.DEVICE_NOT_SENT
}
