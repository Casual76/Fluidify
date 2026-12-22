package dev.pampa.fluidify.wear.ui.player

import dev.pampa.fluidify.wear.link.AirPodsBatteryReceipt
import dev.pampa.fluidify.wear.link.LinkStatus
import dev.pampa.fluidify.wear.link.ReceivedSnapshot
import dev.pampa.fluidify.wear.protocol.AirPodsBatteryLevel
import dev.pampa.fluidify.wear.protocol.PlaybackSource

internal data class AirPodsBatteryModel(
    val left: Int? = null,
    val right: Int? = null,
    val case: Int? = null,
    val leftCharging: Boolean = false,
    val rightCharging: Boolean = false,
    val caseCharging: Boolean = false,
    /** Which of the three are the last heard, from more than five minutes ago. */
    val stale: Set<AirPodsBatteryReceipt.Component> = emptySet(),
) {
    val available: Boolean get() = left != null || right != null || case != null
}

/** The exact projection used by the screen, also valid for optimistic snapshot.copy frames. */
internal fun airPodsBatteryModel(
    received: ReceivedSnapshot?,
    link: LinkStatus,
    accountSession: String?,
    wallMs: Long,
    elapsedMs: Long,
): AirPodsBatteryModel {
    val snapshot = received?.snapshot ?: return AirPodsBatteryModel()
    val receipt = received.airPodsBatteryReceipt ?: return AirPodsBatteryModel()
    val battery = snapshot.airPodsBattery ?: return AirPodsBatteryModel()
    if (link != LinkStatus.CONNECTED || snapshot.source != PlaybackSource.PHONE ||
        accountSession.isNullOrBlank() || battery.accountSession != accountSession ||
        receipt.battery != battery || !receipt.isCurrent(wallMs, elapsedMs)) return AirPodsBatteryModel()
    // Fresh, or the last heard for as long as the connection it came from is open: the receipt goes
    // with it, and a component the phone never spoke of is still unknown.
    val stale = mutableSetOf<AirPodsBatteryReceipt.Component>()
    fun shown(component: AirPodsBatteryReceipt.Component, level: AirPodsBatteryLevel?, expires: Long?): AirPodsBatteryLevel? {
        if (level == null || component !in receipt.known) return null
        if (expires != null && elapsedMs < expires) return level
        stale += component
        return level.copy(charging = false)
    }
    val left = shown(AirPodsBatteryReceipt.Component.LEFT, battery.left, receipt.leftExpiresAtElapsedMs)
    val right = shown(AirPodsBatteryReceipt.Component.RIGHT, battery.right, receipt.rightExpiresAtElapsedMs)
    val case = shown(AirPodsBatteryReceipt.Component.CASE, battery.case, receipt.caseExpiresAtElapsedMs)
    return AirPodsBatteryModel(
        left?.percent, right?.percent, case?.percent,
        left?.charging == true, right?.charging == true, case?.charging == true, stale,
    )
}
