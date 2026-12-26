package dev.lelonio.square.ui.playlist

import dev.lelonio.square.data.AccountLocalDataCoordinator
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.TrackList
import dev.lelonio.square.ui.MainViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class PlaylistEditFeedback(
    val id: Long,
    val operation: Operation,
    val name: String,
    val reason: Reason,
) {
    enum class Operation { CREATE, RENAME, DELETE, REMOVE }
    enum class Reason { UNCONFIRMED, UNAVAILABLE, SELECTION_CHANGED, HIDDEN_ENTRIES, UNCHECKED }
}

internal interface PlaylistEditService {
    suspend fun create(name: String): CatalogPlaylist
    suspend fun rename(uri: String, name: String)
    suspend fun delete(uri: String)
    suspend fun remove(uri: String, trackUri: String, index: Int)
}

/**
 * Main-thread consumer of playlist write receipts. Data changes only on confirmation: there is no
 * saved list to roll back over another edit. Writes to one playlist are FIFO; other playlists and
 * independent creates can finish in either order. A failed/ambiguous write is never replayed.
 */
internal class PlaylistEdits(
    private val scope: CoroutineScope,
    private val accounts: AccountLocalDataCoordinator,
    private val library: MutableStateFlow<MainViewModel.UiState>,
    detail: MutableStateFlow<MainViewModel.PlaylistState>,
    private val service: (AccountLocalDataCoordinator.Access) -> PlaylistEditService,
    private val invalidate: (String, AccountLocalDataCoordinator.Access) -> Unit,
    private val stopDetailRead: (String) -> Unit,
    private val reloadDetail: (String) -> Unit,
    /** The playlist as Spotify has it now, null when it could not be read. A song is taken out by its place in it. */
    private val readAgain: suspend (String) -> TrackList?,
    private val onlineAllowed: () -> Boolean = { true },
    /** A change was sent and its answer did not come; true when nobody knows how it went, and that has been said. */
    private val inDoubt: (AccountLocalDataCoordinator.Access, uri: String?) -> Boolean = { _, _ -> false },
    private val logFailure: (Exception) -> Unit = {},
    private val networkService: ((AccountLocalDataCoordinator.Access, SpotifyNetworkPolicy.Permit) -> PlaylistEditService)? = null,
    private val currentDetail: () -> MutableStateFlow<MainViewModel.PlaylistState> = { detail },
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private val detail get() = currentDetail()
    private val mutableFeedback = MutableStateFlow<List<PlaylistEditFeedback>>(emptyList())
    val feedback = mutableFeedback.asStateFlow()
    private var session = accounts.capture()
    private var presentation = 0L
    private var detailGeneration = 0L
    private var sequence = 0L
    private var revision = 0L
    private val latest = mutableMapOf<String, Long>()
    private val locks = mutableMapOf<String, Mutex>()

    // Only changed fields, never an old library snapshot. Retained for reads that began before a
    // receipt; reads begun afterwards can observe subsequent changes made outside this app.
    private data class Change(
        val revision: Long,
        val created: CatalogPlaylist? = null,
        val name: String? = null,
        val deleted: Boolean = false,
    )
    private val changes = mutableMapOf<String, Change>()
    /** What was let go, and where it stood, for «Undo». */
    private val letGo = mutableMapOf<String, CatalogPlaylist>()
    private val order = RowOrder()
    /**
     * Each playlist as it was before a removal was sent, and until when that is remembered. Spotify may go on giving
     * it for a while, to the page and to the check alike, and they would agree on places that are no more. It is
     * forgotten because a song put back can make the playlist that again, and by time alone: the connection that
     * falls before the answer comes back with another access, and that is when this is needed.
     */
    private val gone = mutableMapOf<String, List<Pair<List<String>, Long>>>()
    private fun gone(uri: String) = gone[uri].orEmpty().filter { it.second > clock() }

    init {
        scope.launch { accounts.access.collect { syncAccount() } }
    }

    private fun syncAccount() {
        val current = accounts.capture()
        if (current === session) return
        session = current
        changes.clear()
        letGo.clear()
        order.clear()
        latest.clear()
        revision++
        destinationChanged()
    }

    fun destinationChanged() {
        presentation++
        mutableFeedback.value = emptyList()
    }

    fun detailOpened() { detailGeneration++; destinationChanged() }
    fun dismiss(id: Long) { mutableFeedback.value = mutableFeedback.value.filterNot { it.id == id } }
    fun readVersion(): Long { syncAccount(); return revision }

    fun mergeLibraryRead(rows: List<CatalogPlaylist>, startedAt: Long): List<CatalogPlaylist> {
        syncAccount()
        var result = rows
        changes.forEach { (uri, change) ->
            if (change.revision <= startedAt) return@forEach
            result = when {
                change.deleted -> result.filterNot { it.uri == uri }
                else -> {
                    val withCreated = if (change.created != null && result.none { it.uri == uri }) {
                        result.with(change.created)
                    } else result
                    withCreated.map { if (it.uri == uri && change.name != null) it.copy(name = change.name) else it }
                }
            }
        }
        return result
    }

    fun mergeDetailRead(page: MainViewModel.PlaylistState, startedAt: Long): MainViewModel.PlaylistState {
        syncAccount()
        val change = changes[page.uri]?.takeIf { it.revision > startedAt }
        val ready = library.value as? MainViewModel.UiState.Ready
        val row = ready?.playlists?.firstOrNull { it.uri == page.uri }
        val saved = if (ready != null && !ready.offline && page.uri?.startsWith("spotify:playlist:") == true) {
            row != null
        } else if (change?.deleted == true) false else page.saved
        return page.copy(name = row?.name ?: change?.name ?: page.name, saved = saved)
    }

    /** A later explicit read may observe an external edit or resolve an ambiguous write. */
    fun publishLibraryRead(ready: MainViewModel.UiState.Ready, startedAt: Long) {
        library.value = ready.copy(playlists = mergeLibraryRead(ready.playlists, startedAt))
        detail.value = mergeDetailRead(detail.value, startedAt)
    }

    fun create(name: String): Job {
        val trimmed = name.trim()
        return write(PlaylistEditFeedback.Operation.CREATE, null, trimmed, valid = trimmed.isNotEmpty(),
            action = { it.create(trimmed) },
        ) { created ->
            changes[created.uri] = Change(++revision, created = created, name = created.name)
            updateLibrary { listOf(created) + it.filterNot { row -> row.uri == created.uri } }
        }
    }

    fun rename(uri: String, name: String): Job {
        val trimmed = name.trim()
        return write(PlaylistEditFeedback.Operation.RENAME, uri, label(uri),
            valid = trimmed.isNotEmpty() && uri.startsWith("spotify:playlist:"),
            action = { it.rename(uri, trimmed) },
        ) {
            val old = changes[uri]
            changes[uri] = Change(++revision, created = old?.created?.copy(name = trimmed), name = trimmed,
                deleted = old?.deleted == true)
            updateLibrary { rows -> rows.map { if (it.uri == uri) it.copy(name = trimmed) else it } }
            if (detail.value.uri == uri) detail.value = detail.value.copy(name = trimmed)
        }
    }

    fun delete(uri: String): Job = write(PlaylistEditFeedback.Operation.DELETE, uri, label(uri),
        valid = uri.startsWith("spotify:playlist:"),
        action = { it.delete(uri) },
    ) {
        takeOut(uri)
        if (detail.value.uri == uri) {
            stopDetailRead(uri)
            detail.value = detail.value.copy(saved = false, loading = false, loadingMore = false)
        }
    }

    /**
     * Keeps somebody else's playlist in the library, or lets it go: only its row moves, and a library read
     * that began before does not undo it (CA-2). Returns the row as it now stands, null when it is gone.
     *
     * Throws what [write] threw: whoever asked says so, with an «Undo» or without. FIFO with every other
     * write to this playlist, so an «Undo» never overtakes the removal it undoes.
     */
    suspend fun keep(row: CatalogPlaylist, keep: Boolean, access: AccountLocalDataCoordinator.Access,
        write: suspend () -> Unit): CatalogPlaylist? {
        syncAccount()
        val uri = row.uri
        return locks.getOrPut(uri) { Mutex() }.withLock {
            accounts.requireOnline(access)
            write()
            accounts.use(access) { if (keep) putIn(row) else { takeOut(uri); null } }
        }
    }

    /** What the rootlist says of a playlist that was kept from a tile, which knew only its name. */
    fun know(row: CatalogPlaylist) {
        val change = changes[row.uri]?.takeIf { !it.deleted } ?: return
        val named = row.copy(name = change.name ?: row.name, artworkUrl = row.artworkUrl ?: change.created?.artworkUrl)
        changes[row.uri] = change.copy(created = change.created?.let { named })
        updateLibrary { rows -> rows.map { if (it.uri == row.uri) named else it } }
    }

    private fun takeOut(uri: String) {
        val rows = (library.value as? MainViewModel.UiState.Ready)?.playlists.orEmpty()
        rows.firstOrNull { it.uri == uri }?.let { row ->
            letGo[uri] = row
            order.leaving(rows.map { it.uri })
        }
        changes[uri] = Change(++revision, name = changes[uri]?.name, deleted = true)
        updateLibrary { it.filterNot { row -> row.uri == uri } }
    }

    private fun putIn(row: CatalogPlaylist): CatalogPlaylist {
        val known = letGo.remove(row.uri) ?: row
        changes[row.uri] = Change(++revision, created = known, name = changes[row.uri]?.name)
        updateLibrary { it.with(known) }
        return (library.value as? MainViewModel.UiState.Ready)?.playlists?.firstOrNull { it.uri == row.uri } ?: known
    }

    private fun List<CatalogPlaylist>.with(row: CatalogPlaylist): List<CatalogPlaylist> =
        if (any { it.uri == row.uri }) this else toMutableList().apply { add(order.placeOf(row.uri, map { it.uri }), row) }

    fun removalAction(page: MainViewModel.PlaylistState, track: CatalogTrack, index: Int): () -> Job {
        val generation = detailGeneration
        val access = accounts.capture()
        return { remove(track, index, page, generation, access) }
    }

    fun remove(track: CatalogTrack, index: Int): Job = removalAction(detail.value, track, index).invoke()

    private fun remove(track: CatalogTrack, index: Int, page: MainViewModel.PlaylistState,
        generation: Long, access: AccountLocalDataCoordinator.Access?): Job {
        val uri = page.uri.orEmpty()
        // Legacy callers may omit the index only when there is exactly one possible occurrence.
        val at = if (index >= 0) index else page.tracks.indices.singleOrNull { page.tracks[it].uri == track.uri } ?: -1
        return write(PlaylistEditFeedback.Operation.REMOVE, uri, track.name,
            valid = uri.startsWith("spotify:playlist:"),
            prepare = {
                fun check() {
                    if (access == null || !accounts.isOnlineCurrent(access)) throw CancellationException("Replaced account")
                    val current = detail.value
                    val row = (library.value as? MainViewModel.UiState.Ready)?.playlists?.firstOrNull { it.uri == uri }
                    if (generation != detailGeneration || current.uri != uri ||
                        page.editable != true || current.editable != true || row?.editable == false ||
                        page.mine != true || current.mine != true ||
                        current.tracks !== page.tracks || current.loading || current.loadingMore || page.loading || page.loadingMore ||
                        at < 0 || page.tracks.getOrNull(at)?.uri != track.uri) throw Refused()
                    // No pre-write reader may put its old rows back after the receipt.
                    stopDetailRead(uri)
                }
                check()
                // The page leaves out podcasts, local files and songs not to be had here, and may be an old copy:
                // the place of a row in it is its place in the playlist only if the two are the same, row by row.
                val now = try { readAgain(uri) } catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) { logFailure(failure); null }
                check() // it took a while: the page, the account or the songs may be others by now
                when {
                    now?.inFull == null -> throw Refused(PlaylistEditFeedback.Reason.UNCHECKED)
                    now.inFull == false -> throw Refused(PlaylistEditFeedback.Reason.HIDDEN_ENTRIES)
                    gone(uri).any { (rows, _) -> rows == now.rows.map { it.uri } } ->
                        throw Refused(PlaylistEditFeedback.Reason.UNCHECKED)
                    now.rows.map { it.uri } != page.tracks.map { it.uri } -> throw Refused(oldCopy = true)
                }
            },
            action = {
                // Without an answer too: it may have been done all the same.
                try { it.remove(uri, track.uri, at) }
                finally { gone[uri] = gone(uri) + (page.tracks.map { row -> row.uri } to clock() + OLD_LIST_MS) }
            },
        ) {
            if (generation == detailGeneration && detail.value.uri == uri) {
                if (detail.value.tracks === page.tracks) {
                    detail.value = detail.value.copy(
                        tracks = page.tracks.filterIndexed { position, _ -> position != at },
                        loading = false, loadingMore = false,
                    )
                } else reloadDetail(uri) // a newer content reader owns the rows now
            }
        }
    }

    private fun updateLibrary(change: (List<CatalogPlaylist>) -> List<CatalogPlaylist>) {
        val current = library.value as? MainViewModel.UiState.Ready ?: return
        library.value = current.copy(playlists = change(current.playlists))
    }

    private fun label(uri: String): String =
        (library.value as? MainViewModel.UiState.Ready)?.playlists?.firstOrNull { it.uri == uri }?.name
            ?: detail.value.takeIf { it.uri == uri }?.name.orEmpty()

    /** Nothing was sent. [oldCopy]: the page is not what Spotify has, and is to be read again. */
    private class Refused(val reason: PlaylistEditFeedback.Reason = PlaylistEditFeedback.Reason.SELECTION_CHANGED,
        val oldCopy: Boolean = false) : Exception()

    private fun <T> write(
        operation: PlaylistEditFeedback.Operation,
        uri: String?,
        name: String,
        valid: Boolean = true,
        prepare: suspend () -> Unit = {},
        action: suspend (PlaylistEditService) -> T,
        commit: (T) -> Unit,
    ): Job {
        syncAccount()
        val network = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull()
        val access = session?.takeIf { accounts.isOnlineCurrent(it) }
        val id = ++sequence
        val key = uri ?: "create:$id"
        var shownAt = presentation
        val startedAt = revision
        val target = if (access != null && network != null) {
            networkService?.invoke(access, network) ?: service(access)
        } else null // original backend and original lease, never a later source
        val previous = latest.put(key, id)
        mutableFeedback.value = mutableFeedback.value.filterNot { it.id == previous }
        val lock = if (uri == null) Mutex() else locks.getOrPut(key) { Mutex() }
        return scope.launch {
            if (!valid) return@launch
            fun report(reason: PlaylistEditFeedback.Reason) {
                if (shownAt != presentation || latest[key] != id) return
                mutableFeedback.value += PlaylistEditFeedback(id, operation, name, reason)
            }
            if (access == null || network == null || !onlineAllowed()) {
                report(PlaylistEditFeedback.Reason.UNAVAILABLE)
                return@launch
            }
            suspend fun ensureAllowed() {
                currentCoroutineContext().ensureActive()
                network.check()
                accounts.requireOnline(access)
                if (!onlineAllowed()) throw CancellationException("Offline source")
            }
            lock.withLock {
                var dispatched = false
                try {
                    ensureAllowed()
                    if (changes[uri]?.let { it.deleted && it.revision > startedAt } == true) throw Refused()
                    prepare()
                    ensureAllowed() // preparing may have waited for an answer
                    if (uri != null) invalidate(uri, access)
                    dispatched = true
                    val result = action(checkNotNull(target))
                    network.check()
                    currentCoroutineContext().ensureActive()
                    accounts.requireOnline(access)
                    if (!onlineAllowed()) throw CancellationException("Offline source")
                    accounts.use(access) { network.check(); commit(result) }
                } catch (_: SpotifyNetworkPolicy.Offline) {
                    // Revocation cannot confirm a dispatched write. Keep its uncertain outcome
                    // visible to the same account/destination, without replaying or committing it.
                    if (!(dispatched && inDoubt(access, uri)) && accounts.isOnlineCurrent(access)) {
                        report(if (dispatched) PlaylistEditFeedback.Reason.UNCONFIRMED
                            else PlaylistEditFeedback.Reason.UNAVAILABLE)
                    }
                } catch (cancelled: CancellationException) {
                    // The access went away under the question, and not whoever was asking.
                    if (dispatched && currentCoroutineContext().isActive) inDoubt(access, uri)
                    throw cancelled
                } catch (failure: Exception) {
                    currentCoroutineContext().ensureActive()
                    val refused = failure as? Refused
                    if (!(dispatched && inDoubt(access, uri)) && accounts.isOnlineCurrent(access) &&
                        (dispatched || refused != null || onlineAllowed())) {
                        if (refused == null) logFailure(failure)
                        // Opening the page again clears what was said of it: first that, then the reason.
                        val seen = shownAt == presentation && latest[key] == id
                        if (seen && refused?.oldCopy == true && uri != null) {
                            invalidate(uri, access)
                            reloadDetail(uri)
                            shownAt = presentation
                        }
                        report(refused?.reason ?: PlaylistEditFeedback.Reason.UNCONFIRMED)
                    }
                } finally {
                    // Even a timeout/cancellation can have reached Spotify. Invalidate, never retry.
                    if (dispatched && uri != null && accounts.isCurrent(access)) invalidate(uri, access)
                }
            }
        }
    }

    private companion object { const val OLD_LIST_MS = 2 * 60_000L }
}
