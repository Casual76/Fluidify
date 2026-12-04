package dev.lelonio.square.ui.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.lelonio.square.data.SearchHistoryEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Taking one song, artist, album or playlist out of the recent searches, with a few seconds to change
 * one's mind (L10, Square 9d6f7d33; "Undo" as the engine's swipe card asks).
 *
 * The row leaves the list at once and comes back where it was on [undo]; the
 * store forgets it only when the time is up, when another one is taken out, or
 * when the screen goes ([flush]). Keeping it until then is what lets Undo put
 * it back in its own place instead of at the top.
 */
class HistoryRemoval(
    private val scope: CoroutineScope,
    private val commit: (String) -> Unit,
    private val holdMillis: Long = HOLD_MILLIS,
) {
    /** The entry taken out and not yet forgotten, if any. */
    var pending: SearchHistoryEntry? by mutableStateOf(null)
        private set
    private var timer: Job? = null

    fun remove(entry: SearchHistoryEntry) {
        flush()
        pending = entry
        timer = scope.launch {
            delay(holdMillis)
            flush()
        }
    }

    fun undo() {
        timer?.cancel()
        timer = null
        pending = null
    }

    /** Forgets the pending one now. */
    fun flush() {
        val taken = pending ?: return
        timer?.cancel()
        timer = null
        pending = null
        commit(taken.uri)
    }

    /** The list as it should be drawn. */
    fun visible(history: List<SearchHistoryEntry>): List<SearchHistoryEntry> {
        val taken = pending ?: return history
        return history.filterNot { it.uri == taken.uri }
    }

    companion object {
        const val HOLD_MILLIS = 5_000L
    }
}
