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
internal open class OneAtATime(private val patienceMs: Long = 20_000L) {
    private val turn = Mutex()

    open suspend fun <T> run(read: suspend () -> T): T {
        var mine = false
        try {
            withTimeoutOrNull(patienceMs) { turn.lock(); mine = true }
            return read()
        } finally {
            if (mine) turn.unlock()
        }
    }
}

/**
 * The turns of the whole process: a screen closed and opened again is another view model, and the one of before may
 * still have a question waiting in the engine. By account too: nobody waits for what was asked for somebody else, and
 * the same account out and in again does, since it is the same list.
 */
internal open class ReadTurns {
    private val turns = java.util.concurrent.ConcurrentHashMap<Pair<Any, String>, OneAtATime>()

    open fun of(owner: Any, what: String): OneAtATime = turns.getOrPut(accountOf(owner) to what) { OneAtATime() }

    protected fun accountOf(owner: Any): Any = (owner as? I07RequestProof.Owner)?.account ?: owner
}
