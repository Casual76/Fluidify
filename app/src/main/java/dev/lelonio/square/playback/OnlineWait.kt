// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import dev.lelonio.square.data.AccountLocalDataCoordinator
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * The account of a request once Spotify has confirmed it, for whoever arrives before that: a car, which binds the
 * service by itself, or a title said to an assistant with the app closed. Both were answered at once, as if there were
 * no Spotify at all, one with an empty list and the other with an error.
 *
 * [now] is the account of the request as it is at that moment, and throws when it is not that one any more. Null when
 * there is nothing to wait for (the listener's own offline mode, a connection that has just failed), or not in time.
 */
internal suspend fun AccountLocalDataCoordinator.awaitOnline(
    now: () -> AccountLocalDataCoordinator.Access,
): AccountLocalDataCoordinator.Access? {
    repeat(ONLINE_TRIES) {
        val access = now()
        if (isOnlineCurrent(access)) return access
        val offline = OfflineMode.reason.value
        if (offline == OfflineMode.Reason.MANUAL || offline == OfflineMode.Reason.NO_SESSION) return null
        delay(ONLINE_POLL_MS)
    }
    return now().takeIf { isOnlineCurrent(it) }
}

/** The same with no hurry: true when Spotify confirms the account of [asked], false when somebody else's turn comes first. */
internal suspend fun AccountLocalDataCoordinator.onceOnline(asked: AccountLocalDataCoordinator.Access): Boolean =
    access.first {
        it == null || it.requestSession != asked.requestSession || it.origin == AccountLocalDataCoordinator.Origin.ONLINE
    }?.requestSession == asked.requestSession

/** Ten seconds in all. Whoever has less than that to answer in stops waiting for this, and does not stop it. */
private const val ONLINE_TRIES = 40
private const val ONLINE_POLL_MS = 250L
