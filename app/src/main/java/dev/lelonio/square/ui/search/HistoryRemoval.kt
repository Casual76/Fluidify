package dev.lelonio.square.ui.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import kotlinx.coroutines.launch

@Composable
internal fun rememberHistoryRemoval(
    notifications: FluidNotificationHostState,
    commit: (String) -> Unit,
): HistoryRemoval {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentContext by rememberUpdatedState(context)
    val currentCommit by rememberUpdatedState(commit)
    val removal = remember(scope, notifications) {
        HistoryRemoval(
            scope,
            notifications,
            message = { currentContext.getString(R.string.removed_from_recent_searches, it) },
            undoLabel = { currentContext.getString(R.string.undo) },
            commit = { currentCommit(it) },
        )
    }
    DisposableEffect(removal) { onDispose { removal.flush() } }
    return removal
}

/**
 * The row disappears at once. Keeping it in the store until the notice ends
 * lets Undo restore it to its original place.
 */
internal class HistoryRemoval(
    private val scope: CoroutineScope,
    private val notifications: FluidNotificationHostState,
    private val message: (String) -> String,
    private val undoLabel: () -> String,
    private val commit: (String) -> Unit,
) {
    private data class Pending(val entry: SearchHistoryEntry, val notice: FluidNotification)

    private var pending by mutableStateOf<Pending?>(null)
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
        pending = null
        commit(taken.entry.uri)
    }

    fun visible(history: List<SearchHistoryEntry>): List<SearchHistoryEntry> {
        val taken = pending ?: return history
        return history.filterNot { it.uri == taken.entry.uri }
    }

    private fun dismiss(notice: FluidNotification) {
        if (notifications.updateCurrent(notice)) notifications.dismissCurrent()
    }
}
