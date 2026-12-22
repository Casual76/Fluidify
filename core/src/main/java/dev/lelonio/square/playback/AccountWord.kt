// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.nativecore.NativeBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Who has the account's music now, asked before music starts again by itself
 * after a time without a network (B-4, A-6, 22/12).
 *
 * What the engine knows then is from before the gap. A phone that had been
 * waiting read there that nobody else was playing, and with the first bar of
 * signal it took the music from the PC it had been moved to meanwhile. Nothing
 * that starts by itself goes by that picture: it waits for a newer one, and
 * without one it goes on waiting. What the listener does by hand is a choice,
 * and asks nobody.
 */
object AccountWord {
    /** True once the account has answered something asked from now on; false when it has not within [timeoutMs]. */
    suspend fun anew(timeoutMs: Long = WAIT_MS): Boolean = withContext(Dispatchers.IO) {
        try {
            val before = NativeBridge.stateAcks
            SpotifyNetworkPolicy.capture().dispatch { NativeBridge.refreshCluster() }
            withTimeoutOrNull(timeoutMs) {
                while (NativeBridge.stateAcks <= before) delay(POLL_MS)
                true
            } ?: false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            false // no session yet to ask through, or no engine
        }
    }

    private const val WAIT_MS = 6_000L
    private const val POLL_MS = 60L
}
