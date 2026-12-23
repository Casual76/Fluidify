// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.requests

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One reading of the same thing at a time.
 *
 * Cancelling a reading does not stop it: the engine's calls block, and with the network going and coming back the
 * next one began while the last was still waiting for its answer. It waits for its turn instead, for as long as
 * [patienceMs] and no longer: a call stuck in the engine does not hold the page for good.
 */
internal class OneAtATime(private val patienceMs: Long = 20_000L) {
    private val turn = Mutex()

    suspend fun <T> run(read: suspend () -> T): T {
        var mine = false
        try {
            withTimeoutOrNull(patienceMs) { turn.lock(); mine = true }
            return read()
        } finally {
            if (mine) turn.unlock()
        }
    }
}
