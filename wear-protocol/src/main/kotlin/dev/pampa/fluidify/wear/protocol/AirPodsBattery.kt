package dev.pampa.fluidify.wear.protocol

import kotlinx.serialization.Serializable

/** Observed phone telemetry only. No pair address, name, serial or account identity travels here. */
@Serializable
data class AirPodsBatterySnapshot(
    /** The phone's existing, ephemeral account correlation, never a Spotify credential. */
    val accountSession: String,
    /** Random, process-local correlation for one admitted AirPods connection generation. */
    val sourceSession: String,
    val left: AirPodsBatteryLevel? = null,
    val right: AirPodsBatteryLevel? = null,
    val case: AirPodsBatteryLevel? = null,
)

@Serializable
data class AirPodsBatteryLevel(
    val percent: Int,
    /** Original RX time translated from the phone's monotonic clock, never the publish time. */
    val observedAtEpochMs: Long,
    /** On the charger when it was read. Absent from a phone that does not say: not known to be. */
    val charging: Boolean = false,
    /**
     * The last reading of a connection still open, older than [AIRPODS_BATTERY_LIFETIME_MS]: to be
     * shown as such, and never as charging. A phone from before it sends no reading that old; a
     * watch from before it tells its age by [observedAtEpochMs] and leaves it out, as it always did.
     */
    val stale: Boolean = false,
)

/** Same strict lifetime as AirPodsState.liveBattery: past it a reading is an old one. Absent components are unknown. */
const val AIRPODS_BATTERY_LIFETIME_MS = 300_000L
