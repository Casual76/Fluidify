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
 * Whether a queue that librespot is already playing moves to Soloist when
 * Soloist becomes ready (S4). Alessio has not chosen yet (S4-S5.md, questions):
 * until then it waits for the next queue, as Square does.
 */
enum class SoloistTakeover {
    /** The queue playing stays on librespot; the next one the listener starts goes to Soloist. */
    NEXT_QUEUE,

    /** The queue playing moves at once, where it is (its song and position), if nothing is paused. */
    AT_ONCE,
    ;

    /** Whether a librespot queue in this state moves to Soloist now. */
    fun movesNow(hasQueue: Boolean, playing: Boolean): Boolean = this == AT_ONCE && hasQueue && playing
}
