package dev.lelonio.square.playback

/**
 * The numbers of librespot's player that Connect decides (R12, C26), in one
 * public place so the tests can read them; see LibrespotPlayer.
 */
object LibrespotConnect {
    /** Steps of another device's volume on the phone's keys, as Spotify's app has it (R12). */
    const val REMOTE_VOLUME_STEPS = 16

    /** How long a volume just set is shown before the account's word is taken again (R12). */
    const val REMOTE_VOLUME_HOLD_MS = 2_000L

    /** How long a load waits for this device to be active after taking playback back (C26). */
    const val TAKE_OVER_WAIT_MS = 1_500L

    /** How often it asks, on the player's looper, while it waits (C26). */
    const val TAKE_OVER_POLL_MS = 25L

    /** Raw 0..65535, as Connect carries it, to the nearest step. */
    fun remoteVolumeToSteps(raw: Int): Int =
        ((raw.coerceIn(0, 65_535).toLong() * REMOTE_VOLUME_STEPS + 32_767) / 65_535).toInt()

    /** A step back to raw 0..65535. */
    fun remoteVolumeToRaw(steps: Int): Int =
        (steps.coerceIn(0, REMOTE_VOLUME_STEPS).toLong() * 65_535 / REMOTE_VOLUME_STEPS).toInt()
}
