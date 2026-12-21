package dev.pampa.fluidify.wear.ui.player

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
    fun visible(level: AirPodsBatteryLevel?, expires: Long?) = level?.takeIf { expires != null && elapsedMs < expires }
    val left = visible(battery.left, receipt.leftExpiresAtElapsedMs)
    val right = visible(battery.right, receipt.rightExpiresAtElapsedMs)
    val case = visible(battery.case, receipt.caseExpiresAtElapsedMs)
    return AirPodsBatteryModel(
        left?.percent, right?.percent, case?.percent,
        left?.charging == true, right?.charging == true, case?.charging == true,
    )
}
