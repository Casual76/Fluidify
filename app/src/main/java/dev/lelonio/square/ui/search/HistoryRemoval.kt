package dev.lelonio.square.ui.search

import android.util.Log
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationAction
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationResult
import dev.lelonio.square.R
import dev.lelonio.square.data.SearchHistoryEntry
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * [session] identifies the authority session (e.g. `Binding.lineage`) that owns [history], or null
 * when signed out. A removal belongs to the session captured when the row or its menu was opened:
 * stale callbacks from another session are dropped immediately, when the session changes a removal
 * still waiting for its Undo is dropped unsaved and its notice closed, and [commit] receives the
 * originating session so the caller can refuse to write it anywhere else.
 */
@Composable
internal fun <S> rememberHistoryRemoval(
    notifications: FluidNotificationHostState,
    history: List<SearchHistoryEntry>,
    session: S,
    /** «Clear» takes them all out together. */
    commitAll: (uris: Set<String>, session: S) -> Job? = { _, _ -> null },
    commit: (uri: String, session: S) -> Job?,
): HistoryRemoval<S> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentContext by rememberUpdatedState(context)
    val currentCommit by rememberUpdatedState(commit)
    val currentCommitAll by rememberUpdatedState(commitAll)
    val removal = remember(scope, notifications) {
        HistoryRemoval(
            scope,
            notifications,
            history,
            session,
            message = { currentContext.getString(R.string.removed_from_recent_searches, it) },
            undoLabel = { currentContext.getString(R.string.undo) },
            clearedMessage = { currentContext.getString(R.string.search_history_cleared) },
            commit = { uris, owner ->
                if (uris.size == 1) currentCommit(uris.single(), owner) else currentCommitAll(uris, owner)
            },
        )
    }
    SideEffect { removal.sync(history, session) }
    DisposableEffect(removal) { onDispose { removal.flush() } }
    // The notice's seconds do not run with the app out of sight, and Android may close it there (CA-6).
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { removal.settle() }
    return removal
}

/**
 * The row disappears at once. Keeping it in the store until the notice ends
 * lets Undo restore it to its original place, and holding a committed URI
 * hidden until the store emits the updated list avoids a one-frame flash when
 * the notice expires before async persistence finishes.
 */
internal class HistoryRemoval<S>(
    private val scope: CoroutineScope,
    private val notifications: FluidNotificationHostState,
    history: List<SearchHistoryEntry>,
    session: S,
    private val message: (String) -> String,
    private val undoLabel: () -> String,
    private val clearedMessage: () -> String,
    private val commit: (uris: Set<String>, session: S) -> Job?,
) {
    private class Pending<S>(val uris: Set<String>, val session: S, val notice: FluidNotification)

    private var pending by mutableStateOf<Pending<S>?>(null)
    private var committed by mutableStateOf<Map<String, String>>(emptyMap())
    private var observedHistory = history
    private var observedSession = session
    val hasPending: Boolean get() = pending != null

    fun remove(entry: SearchHistoryEntry, session: S = observedSession) {
        remove(setOf(entry.uri), session, message(entry.title))
    }

    /** All of them, with the same way back (F-15): it was done at once and for good. */
    fun clear(session: S = observedSession) =
        remove(visible(observedHistory).mapTo(LinkedHashSet()) { it.uri }, session, clearedMessage())

    private fun remove(uris: Set<String>, session: S, said: String) {
        // Signed out, or a callback captured on a previous session (e.g. a track menu left open
        // across an account switch or re-login): ignore without touching the current session.
        if (session == null || session != observedSession || uris.isEmpty()) return
        // A second tap or swipe on the row already waiting for its Undo, in the same frame, is the
        // same request: it must neither save the first nor queue a second notice.
        if (pending?.uris == uris && pending?.session == session) return
        flush()
        val notice = FluidNotification(
            id = UUID.randomUUID().toString(),
            title = "",
            message = said,
            inlineActions = listOf(FluidNotificationAction(undoLabel()) {}),
            durationMillis = 5_000,
            replaceGroup = "recent-search-removal",
        )
        val removal = Pending<S>(uris, session, notice)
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

    /** Writes what is waiting, and takes away the notice whose «Undo» no longer has anything to undo. */
    fun settle() {
        val notice = pending?.notice ?: return
        flush()
        dismiss(notice)
    }

    fun flush() {
        val taken = pending ?: return
        val noticeId = taken.notice.id
        pending = null
        // Defensive local check: `sync` normally drops mismatches first, while a flush or dispose
        // arriving before recomposition after a session change is rejected by `commit` comparing
        // `Binding.lineage` and by `AccountLocalDataCoordinator.use`.
        if (taken.session == null || taken.session != observedSession) return
        // Gone already — cleared, or the list was replaced. Nothing to write, and nothing to hide.
        val uris = observedHistory.mapNotNullTo(LinkedHashSet()) { row -> row.uri.takeIf { it in taken.uris } }
        if (uris.isEmpty()) return
        committed = committed + uris.associateWith { noticeId }
        val job = commit(uris, taken.session)
        if (job == null) {
            committed = committed - uris
        } else {
            job.invokeOnCompletion { cause ->
                if (cause != null && cause !is CancellationException) {
                    // The kind of failure only: no URI, no session/account, no message text.
                    Log.w(TAG, "Recent search removal was not saved (${cause.javaClass.simpleName})")
                }
                if (cause != null) scope.launch {
                    // The same URI may have been removed again after a history refresh.
                    committed = committed.filterNot { (uri, by) -> uri in uris && by == noticeId }
                }
            }
        }
    }

    fun sync(history: List<SearchHistoryEntry>, session: S) {
        observedHistory = history
        if (session != observedSession) {
            observedSession = session
            // A removal started on the previous session is not carried over: its notice closes and
            // nothing is written. What was hidden belonged to the previous list.
            clearPending()
            if (committed.isNotEmpty()) committed = emptyMap()
            return
        }
        if (committed.isEmpty()) return
        val present = history.mapTo(HashSet(history.size)) { it.uri }
        val stillPresent = committed.filterKeys { it in present }
        if (stillPresent.size != committed.size) committed = stillPresent
    }

    fun visible(history: List<SearchHistoryEntry>): List<SearchHistoryEntry> {
        val waiting = pending?.uris.orEmpty()
        if (waiting.isEmpty() && committed.isEmpty()) return history
        return history.filterNot { it.uri in waiting || it.uri in committed }
    }

    private fun dismiss(notice: FluidNotification) {
        if (notifications.updateCurrent(notice)) notifications.dismissCurrent()
    }

    private companion object {
        const val TAG = "HistoryRemoval"
    }
}
