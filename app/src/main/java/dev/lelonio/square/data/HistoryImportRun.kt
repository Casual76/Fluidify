// SPDX-License-Identifier: GPL-3.0-only
package dev.lelonio.square.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The import of the recent listens, on the process's scope and one at a time. On its row's own it was cancelled by
 * leaving the page, or by scrolling the row away: the pages already in stayed, the rest did not come, and nobody said so.
 */
class HistoryImportRun(
    private val scope: CoroutineScope,
    private val refresh: suspend (HistoryAccess) -> HistoryCoverage,
) {
    enum class Outcome { OBSERVED, EMPTY, PARTIAL, FAILED }

    /** [outcome] is the last one there was for [access], also while another import is [running]. */
    data class State(val access: HistoryAccess? = null, val running: Boolean = false, val outcome: Outcome? = null)

    private val mutable = MutableStateFlow(State())
    val state = mutable.asStateFlow()

    fun start(access: HistoryAccess) {
        val before = mutable.value
        if (before.running) return
        val last = before.outcome.takeIf { before.access == access }
        mutable.value = State(access, running = true, outcome = last)
        scope.launch {
            var said = last
            try {
                val result = refresh(access)
                said = when (result.status) {
                    "error" -> Outcome.FAILED
                    "empty" -> Outcome.EMPTY
                    "partial" -> Outcome.PARTIAL
                    else -> if (result.truncated) Outcome.PARTIAL else Outcome.OBSERVED
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { said = Outcome.FAILED }
            finally { mutable.value = State(access, outcome = said) }
        }
    }
}
