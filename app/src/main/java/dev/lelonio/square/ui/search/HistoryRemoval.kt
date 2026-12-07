package dev.lelonio.square.ui.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationAction
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationResult
import dev.lelonio.square.R
import dev.lelonio.square.data.SearchHistoryEntry
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun rememberHistoryRemoval(
    notifications: FluidNotificationHostState,
    history: List<SearchHistoryEntry>,
    commit: (String) -> Job?,
): HistoryRemoval {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentContext by rememberUpdatedState(context)
    val currentCommit by rememberUpdatedState(commit)
    val removal = remember(scope, notifications) {
        HistoryRemoval(
            scope,
            notifications,
            history,
            message = { currentContext.getString(R.string.removed_from_recent_searches, it) },
            undoLabel = { currentContext.getString(R.string.undo) },
            commit = { currentCommit(it) },
        )
    }
    SideEffect { removal.sync(history) }
    DisposableEffect(removal) { onDispose { removal.flush() } }
    return removal
}

/**
 * The row disappears at once. Keeping it in the store until the notice ends
 * lets Undo restore it to its original place, and holding a committed URI
 * hidden until the store emits the updated list avoids a one-frame flash when
 * the notice expires before async persistence finishes.
 */
internal class HistoryRemoval(
    private val scope: CoroutineScope,
    private val notifications: FluidNotificationHostState,
    history: List<SearchHistoryEntry>,
    private val message: (String) -> String,
    private val undoLabel: () -> String,
    private val commit: (String) -> Job?,
) {
    private data class Pending(val entry: SearchHistoryEntry, val notice: FluidNotification)

    private var pending by mutableStateOf<Pending?>(null)
    private var committed by mutableStateOf<Map<String, String>>(emptyMap())
    private var observedHistory = history
    val hasPending: Boolean get() = pending != null

    fun remove(entry: SearchHistoryEntry) {
        flush()
        val notice = FluidNotification(
            id = UUID.randomUUID().toString(),
            title = "",
            message = message(entry.title),
            inlineActions = listOf(FluidNotificationAction(undoLabel()) {}),
            durationMillis = 5_000,
            replaceGroup = "recent-search-removal",
        )
        val removal = Pending(entry, notice)
        pending = removal
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            // Both calls share one request. The delivery check also handles
            // clearing the history while this notice is still queued.
            launch(start = CoroutineStart.UNDISPATCHED) {
                notifications.show(notice)
                if (pending !== removal) dismiss(notice)
            }
            val result = notifications.showForResult(notice)
            if (pending === removal) {
                if (result is FluidNotificationResult.ActionPerformed) pending = null else flush()
            }
        }
    }

    fun clearPending() {
        val notice = pending?.notice ?: return
        pending = null
        dismiss(notice)
    }

    fun flush() {
        val taken = pending ?: return
        val uri = taken.entry.uri
        val noticeId = taken.notice.id
        val stillPresent = observedHistory.any { it.uri == uri }
        if (stillPresent) committed = committed + (uri to noticeId)
        pending = null
        val job = commit(uri)
        if (!stillPresent) return
        if (job == null) {
            committed = committed - uri
        } else {
            job.invokeOnCompletion { cause ->
                if (cause != null) scope.launch {
                    // The same URI may have been removed again after a history refresh.
                    if (committed[uri] == noticeId) committed = committed - uri
                }
            }
        }
    }

    fun sync(history: List<SearchHistoryEntry>) {
        observedHistory = history
        if (committed.isEmpty()) return
        val present = history.mapTo(HashSet(history.size)) { it.uri }
        val stillPresent = committed.filterKeys { it in present }
        if (stillPresent.size != committed.size) committed = stillPresent
    }

    fun visible(history: List<SearchHistoryEntry>): List<SearchHistoryEntry> {
        val pendingUri = pending?.entry?.uri
        if (pendingUri == null && committed.isEmpty()) return history
        return history.filterNot { it.uri == pendingUri || it.uri in committed }
    }

    private fun dismiss(notice: FluidNotification) {
        if (notifications.updateCurrent(notice)) notifications.dismissCurrent()
    }
}
