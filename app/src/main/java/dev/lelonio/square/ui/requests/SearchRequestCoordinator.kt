package dev.lelonio.square.ui.requests

import dev.lelonio.square.backend.SearchOutcome
import dev.lelonio.square.backend.SearchFailureKind
import dev.lelonio.square.backend.searchFailure
import dev.lelonio.square.data.SearchResults
import dev.lelonio.square.data.SearchResultKind
import dev.lelonio.square.data.countOf
import dev.lelonio.square.data.SearchResultScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The actual VM pipeline; injected readers make races reproducible without Android. */
class SearchRequestCoordinator(
    private val scope: CoroutineScope,
    private val local: (String) -> SearchResults,
    private val publish: (Snapshot) -> Unit,
    private val debounceMs: Long,
    private val onlineAllowed: () -> Boolean = { true },
    /** How far one page moves the offset; the gateway's own page size (L10). */
    private val pageSize: Int = 10,
) {
    data class Snapshot(
        val query: String = "", val loading: Boolean = false,
        val results: SearchResults = SearchResults(), val error: Throwable? = null,
        val needsSetup: Boolean = false,
        val resultScope: SearchResultScope = SearchResultScope.ONLINE,
        val retryAvailable: Boolean = false,
        /** L10: the next page of the same search is on its way. */
        val loadingMore: Boolean = false,
        /** L10: the kinds with nothing more to come (a short page, or nothing new). */
        val exhaustedKinds: Set<SearchResultKind> = emptySet(),
        /** L10: pages read for this search, the first included; at most [MAX_PAGES]. */
        val pages: Int = 0,
        /**
         * L10: the last page could not come (network, offline). Not an end:
         * scrolling to the end again asks again.
         */
        val moreFailed: Boolean = false,
        /** L10: where the next page starts. */
        val nextOffset: Int = 0,
    ) {
        /** Whether [kind] has more to come for this search, a page on its way or not. */
        fun mayPage(kind: SearchResultKind): Boolean =
            query.isNotBlank() && !loading && error == null && !needsSetup &&
                resultScope == SearchResultScope.ONLINE && !results.isEmpty &&
                kind !in exhaustedKinds && pages in 1 until MAX_PAGES

        /** Whether scrolling under [kind]'s chip may ask for another page now. */
        fun canLoadMore(kind: SearchResultKind): Boolean = mayPage(kind) && !loadingMore
    }
    private val ownership = RequestOwnership()
    private var job: Job? = null
    private var moreJob: Job? = null
    private var ticket: RequestOwnership.Ticket? = null
    private var state = Snapshot()
    private var currentPublication: ((Snapshot) -> Unit)? = null
    fun invalidate() {
        ownership.invalidate()
        job?.cancel()
        moreJob?.cancel()
        ticket = null
        currentPublication = null
        state = Snapshot() // index emissions after logout cannot resurrect the old query
    }
    private fun emit(value: Snapshot) { state = value; publish(value) }

    fun submit(query: String, offline: Boolean, online: suspend () -> SearchOutcome): Job? =
        submitWithAdmission(query, offline, { it() }, online)

    fun submitWithAdmission(
        query: String, offline: Boolean, admission: (() -> Unit) -> Unit,
        online: suspend () -> SearchOutcome,
    ): Job? {
        // What was found for the words typed so far stays on the page until there is an answer for these: it went at
        // every letter, before anything had even been asked (G1-09). Nothing of another account: `invalidate` forgets it.
        val before = state.takeIf { !offline && it.resultScope == SearchResultScope.ONLINE }?.results ?: SearchResults()
        invalidate()
        val ticket = ownership.begin()
        this.ticket = ticket
        fun emit(value: Snapshot) {
            try {
                admission {
                    ticket.ensureCurrent()
                    this@SearchRequestCoordinator.emit(value)
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                // Account revocation may race the last check without cancelling on the main looper yet.
            }
        }
        currentPublication = ::emit
        val pending = Snapshot(query = query, loading = query.isNotBlank(),
            resultScope = if (offline) SearchResultScope.DOWNLOADS else SearchResultScope.ONLINE)
        // Clears setup/error immediately, including the debounce period.
        emit(if (pending.loading) pending.copy(results = before) else pending)
        if (query.isBlank()) return null
        if (offline) {
            emit(pending.copy(loading = false, results = local(query)))
            return null
        }
        return scope.launch {
            delay(debounceMs)
            currentCoroutineContext().ensureActive()
            ticket.ensureCurrent()
            // Recheck at dispatch: MANUAL may have changed during the debounce.
            if (!onlineAllowed()) {
                emit(pending.copy(loading = false, results = local(query), resultScope = SearchResultScope.DOWNLOADS))
                return@launch
            }
            val outcome = try { online() } catch (error: Throwable) { searchFailure(error) }
            currentCoroutineContext().ensureActive()
            ticket.ensureCurrent()
            if (!onlineAllowed()) {
                emit(pending.copy(loading = false, results = local(query), resultScope = SearchResultScope.DOWNLOADS))
                return@launch
            }
            when (outcome) {
                is SearchOutcome.Success -> emit(pending.copy(loading = false, results = outcome.results,
                    nextOffset = pageSize, pages = 1,
                    exhaustedKinds = SearchResultKind.entries.filterTo(mutableSetOf()) {
                        outcome.results.countOf(it) < pageSize
                    }))
                SearchOutcome.NeedsSetup -> emit(pending.copy(loading = false, needsSetup = true))
                is SearchOutcome.Failure -> if (outcome.kind == SearchFailureKind.NETWORK) {
                    emit(pending.copy(loading = false, results = local(query), resultScope = SearchResultScope.DOWNLOADS_NETWORK_FALLBACK,
                        retryAvailable = true))
                } else emit(pending.copy(loading = false, error = outcome.cause, retryAvailable = true))
            }
        }.also { job = it }
    }

    /** A new invocation for the same text. The caller supplies today's policy and backend. */
    fun retry(offline: Boolean, online: suspend () -> SearchOutcome): Job? {
        return retryWithAdmission(offline, { it() }, online)
    }

    fun retryWithAdmission(
        offline: Boolean, admission: (() -> Unit) -> Unit, online: suspend () -> SearchOutcome,
    ): Job? {
        if (state.loading || state.query.isBlank()) return null
        return submitWithAdmission(state.query, offline, admission, online)
    }

    /**
     * The next page of the search on screen, for the rows under [kind]'s chip,
     * appended (L10, from Square a08d90bb).
     *
     * Only for an online answer that is still the current one: a page that
     * comes back after the box was retyped belongs to a question nobody is
     * asking, and the ticket of the first page says so. A kind ends when a page
     * brings fewer than a page of it, or nothing new; the search stops at
     * [MAX_PAGES] pages. A page that cannot come (network, offline) ends
     * nothing: it is asked for again when the list is scrolled to its end again.
     */
    fun loadMore(
        kind: SearchResultKind,
        admission: (() -> Unit) -> Unit,
        online: suspend (offset: Int) -> SearchOutcome,
    ): Job? {
        val owner = ticket ?: return null
        val current = state
        if (!current.canLoadMore(kind)) return null
        if (!owner.isCurrent()) return null
        fun publish(value: Snapshot) {
            try {
                admission {
                    owner.ensureCurrent()
                    this@SearchRequestCoordinator.emit(value)
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
            }
        }
        publish(current.copy(loadingMore = true, moreFailed = false))
        return scope.launch {
            val outcome = if (!onlineAllowed()) {
                null
            } else {
                try { online(current.nextOffset) } catch (error: Throwable) { searchFailure(error) }
            }
            currentCoroutineContext().ensureActive()
            if (!owner.isCurrent()) return@launch
            val now = state
            if (outcome is SearchOutcome.Success) {
                val page = outcome.results
                val grown = now.results + page
                val ended = SearchResultKind.entries.filterTo(now.exhaustedKinds.toMutableSet()) {
                    page.countOf(it) < pageSize || grown.countOf(it) == now.results.countOf(it)
                }
                publish(now.copy(loadingMore = false, results = grown, nextOffset = now.nextOffset + pageSize,
                    pages = now.pages + 1, exhaustedKinds = ended))
            } else {
                publish(now.copy(loadingMore = false, moreFailed = true))
            }
        }.also { moreJob = it }
    }

    companion object {
        /** L10: at most this many pages for one search, the first included. */
        const val MAX_PAGES = 10
    }

    /** Index changes update only a visible local result, never retry the network. */
    fun refreshLocal() {
        if (state.query.isNotBlank() && !state.loading && state.resultScope != SearchResultScope.ONLINE) {
            currentPublication?.invoke(state.copy(results = local(state.query)))
        }
    }
}
