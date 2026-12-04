// SPDX-License-Identifier: GPL-3.0-or-later
// S5: Soloist as this phone's Connect device. Square has no account check
// (its issue #261, plan 4.2): this is Fluidify's, from the S1–S3 proposal.
package dev.lelonio.square.playback.soloist

/**
 * The account check from the app account's Connect devices (the lesson of
 * Square's #261): Soloist signed in to the app's account is one of that
 * account's devices, so the app sees it in its own list.
 *
 *  - Seen once → the same account, for as long as this sign-in lasts.
 *  - Not seen in [listsNeeded] lists, the last at least [graceMs] after
 *    Soloist signed in → another account. Spotify takes a while to list a
 *    device that has just come up (it refuses commands for about 30 s, Square
 *    6de91320), hence the wait; an empty list (no session in the app) says
 *    nothing either way.
 *
 * Each answer is given once ([onDevices] returns it, then null until it
 * changes), for `SoloistEngine.onAppDevices`. The name in Soloist's log, when
 * there is one, is weighed there too and wins over a device not seen.
 */
class SoloistDeviceSighting(
    private val now: () -> Long,
    private val graceMs: Long = GRACE_MS,
    private val listsNeeded: Int = LISTS_NEEDED,
) {
    private var deviceId: String? = null
    private var since = 0L
    private var lists = 0
    private var answered: Boolean? = null

    /** Starts over: the app's account changed, every answer given is void. */
    @Synchronized
    fun reset() {
        deviceId = null
        lists = 0
        answered = null
    }

    /** Waiting for an answer past the grace: the app should ask the account for its devices now. */
    @Synchronized
    fun overdue(): Boolean = deviceId != null && answered == null && now() - since >= graceMs

    /** Soloist's Connect id now, and whether it is signed in; a new id (or none) starts over. */
    @Synchronized
    fun onSoloist(deviceId: String?, loggedIn: Boolean) {
        val id = deviceId?.trim()?.takeIf { loggedIn && it.isNotEmpty() }
        if (id == this.deviceId) return
        this.deviceId = id
        since = now()
        lists = 0
        answered = null
    }

    /**
     * The account's devices as the app sees them. Returns true (seen: same
     * account) or false (not seen in time: another account) when that is new,
     * null otherwise.
     */
    @Synchronized
    fun onDevices(ids: Collection<String>): Boolean? {
        val id = deviceId ?: return null
        if (ids.isEmpty()) return null
        val verdict = when {
            id in ids -> true
            // Seen once in this sign-in: a list without it is a list in flux, not another account.
            answered == true -> null
            else -> {
                lists++
                if (lists >= listsNeeded && now() - since >= graceMs) false else null
            }
        }
        if (verdict == null || verdict == answered) return null
        answered = verdict
        return verdict
    }

    companion object {
        const val GRACE_MS = 120_000L
        const val LISTS_NEEDED = 3
    }
}

/**
 * Whether the playback service does any Soloist work at all: only on a build
 * that carries Soloist's runtime, with Soloist switched on and not switched
 * off from afar. Anyone else pays nothing (no engine, no vault, no files, no
 * network watch): review of S4–S5.
 */
object SoloistGate {
    fun activates(choice: SoloistChoice, packaged: Boolean): Boolean = packaged && choice.wanted && !choice.remoteOff
}

/**
 * Whether Soloist still counts as playing through a short drop (review of
 * S4–S5, point 5): a Wi-Fi to mobile data switch, a network that is not
 * validated for a moment, a restart. Only those (offline, not signed in yet)
 * wait [GRACE_MS] before the queue goes to librespot; anything else (switched
 * off, another account, given up, expired) does not wait.
 */
class SoloistPlaysGrace(private val now: () -> Long) {
    private var plays = false
    private var since: Long? = null

    /** [ready]: Soloist can play now; [transient]: it cannot only for a reason that may pass in seconds. */
    @Synchronized
    fun update(ready: Boolean, transient: Boolean): Boolean {
        if (ready) {
            plays = true
            since = null
            return true
        }
        if (plays && transient) {
            val start = since ?: now().also { since = it }
            if (now() - start < GRACE_MS) return true
        }
        plays = false
        since = null
        return false
    }

    companion object {
        const val GRACE_MS = 8_000L

        /** The reasons that may pass in seconds. */
        fun transient(decision: EngineDecision?, loggedIn: Boolean): Boolean =
            decision?.reason == FallbackReason.OFFLINE || decision?.reason == FallbackReason.NOT_SIGNED_IN ||
                (decision?.soloist == true && !loggedIn)
    }
}

/**
 * Whether a queue that librespot is already playing moves to Soloist when
 * Soloist becomes ready (S4). Alessio chose (4/12): «quando si attiva Soloist
 * viene ricaricata la stessa coda, ma il punto non importa», so the service
 * uses [AT_ONCE]; [NEXT_QUEUE] is Square's way, kept for comparison.
 */
enum class SoloistTakeover {
    /** The queue playing stays on librespot; the next one the listener starts goes to Soloist. */
    NEXT_QUEUE,

    /**
     * The queue playing moves at once: the same list, the song playing included, from
     * where it was if Soloist takes the position (Alessio: the point does not matter).
     * Only a playing queue: a paused one waits for the next queue, as before.
     */
    AT_ONCE,
    ;

    /** Whether a librespot queue in this state moves to Soloist now. */
    fun movesNow(hasQueue: Boolean, playing: Boolean): Boolean = this == AT_ONCE && hasQueue && playing

    /**
     * The whole question the service asks when Soloist becomes ready ([movesNow] and the
     * rest). Not when librespot is only drawing another device, or the account's last track
     * (the music is not this phone's to move), nor while the account plays on another
     * device (moving would take it from there), nor when the song playing is one Soloist
     * does not take (downloaded, a file of the phone's, no network: S4).
     */
    fun movesNow(state: TakeoverState): Boolean =
        movesNow(state.hasQueue, state.playing) && state.librespotInFront && !state.mirroring &&
            !state.accountElsewhere && state.soloistTakesCurrent
}

/** What [SoloistTakeover.movesNow] weighs; read by the service at the moment Soloist is ready. */
data class TakeoverState(
    val hasQueue: Boolean,
    val playing: Boolean,
    /** librespot is the session's player (not a local file, a video, or Soloist already). */
    val librespotInFront: Boolean,
    /** librespot is showing another device's music or the account's last track. */
    val mirroring: Boolean,
    /** The account is playing on a device that is not this phone. */
    val accountElsewhere: Boolean,
    /** Soloist would play the song in front (SoloistLink.wantsSoloist). */
    val soloistTakesCurrent: Boolean,
)

/**
 * The takeover itself, in the order that keeps the music going: the queue saved as it
 * is, Soloist's player put in front with it (librespot parked, still sounding until
 * Soloist is heard, then faded: S4), then play. Without the last step the list waited on
 * Soloist for a play that never came, and the music stopped after the handover's 8 s.
 * Returns whether Soloist was asked to play.
 */
suspend fun takeOverPlayingQueue(
    save: () -> Unit,
    putSoloistInFront: suspend () -> Unit,
    soloistInFront: () -> Boolean,
    play: () -> Unit,
): Boolean {
    save()
    putSoloistInFront()
    if (!soloistInFront()) return false
    play()
    return true
}
