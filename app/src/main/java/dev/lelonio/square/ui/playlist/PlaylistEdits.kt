package dev.lelonio.square.ui.playlist

import dev.lelonio.square.data.AccountLocalDataCoordinator
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.nativecore.WriteFailure
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.requests.I07RequestProof
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class PlaylistEditFeedback(
    val id: Long,
    val operation: Operation,
    val name: String,
    val reason: Reason,
    /** The playlist a song was to come out of: it is told apart from the page, which may be another one by now. */
    val place: String = "",
) {
    enum class Operation { CREATE, RENAME, DELETE, REMOVE }
    enum class Reason {
        UNCONFIRMED, UNAVAILABLE, SELECTION_CHANGED,
        /** The song is not in the playlist, or not under the address the page has for it. */
        NOT_FOUND,
        /** The playlist could not be read as it is now, so nothing was sent. */
        UNCHECKED,
        /** Spotify said no. */
        REFUSED,
    }
}

/** A song asked out of a playlist and not gone yet: the row [index] of [tracks], as the removals before it have left them. */
internal class PlaylistRemoval(val id: Long, val tracks: List<CatalogTrack>, val index: Int)

internal interface PlaylistEditService {
    suspend fun create(name: String): CatalogPlaylist
    suspend fun rename(uri: String, name: String)
    suspend fun delete(uri: String)
    /**
     * Takes out the [copy] that was touched, or throws; [WriteFailure] reads what is known of it then. Answers the songs
     * of the playlist it was found in, itself included: see [apart].
     */
    suspend fun remove(uri: String, trackUri: String, copy: SongCopy): List<String>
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
    private val onlineAllowed: () -> Boolean = { true },
    /** A change was sent and its answer did not come; true when nobody knows how it went, and that has been said. */
    private val inDoubt: (AccountLocalDataCoordinator.Access, uri: String?) -> Boolean = { _, _ -> false },
    private val logFailure: (Exception) -> Unit = {},
    /** The one [access] was for is still who is signed in, with or without a connection. */
    private val sameSignIn: (AccountLocalDataCoordinator.Access) -> Boolean = { access ->
        accounts.capture()?.let { I07RequestProof.ownerOf(it) == I07RequestProof.ownerOf(access) } == true
    },
    private val networkService: ((AccountLocalDataCoordinator.Access, SpotifyNetworkPolicy.Permit) -> PlaylistEditService)? = null,
    private val currentDetail: () -> MutableStateFlow<MainViewModel.PlaylistState> = { detail },
) {
    private val detail get() = currentDetail()
    private val mutableFeedback = MutableStateFlow<List<PlaylistEditFeedback>>(emptyList())
    val feedback = mutableFeedback.asStateFlow()
    private val mutableRemovals = MutableStateFlow<List<PlaylistRemoval>>(emptyList())
    /** The songs on their way out, for their rows to say so. */
    val removals = mutableRemovals.asStateFlow()
    private var session = accounts.capture()
    /** Who the last session was of: the connection that goes makes another session, and not another person. */
    private var lastIn = session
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
    /** What sets a playlist apart from its page even when it has just been read: that does not make the page an old one. */
    private val knownApart = mutableMapOf<String, Set<String>>()

    init {
        scope.launch { accounts.access.collect { syncAccount() } }
    }

    private fun syncAccount() {
        val current = accounts.capture()
        if (current === session) return
        session = current
        if (lastIn?.let(sameSignIn) == false) mutableFeedback.value = emptyList()
        if (current != null) lastIn = current
        changes.clear()
        letGo.clear()
        order.clear()
        knownApart.clear()
        latest.clear()
        revision++
        destinationChanged()
    }

    /** What was said of the page goes with it. Not of a song asked out of a playlist: that one is answered for anywhere. */
    fun destinationChanged() {
        presentation++
        mutableFeedback.value = mutableFeedback.value.filter { it.operation == PlaylistEditFeedback.Operation.REMOVE }
    }

    fun detailOpened() { detailGeneration++; destinationChanged() }
    fun dismiss(id: Long) { mutableFeedback.value = mutableFeedback.value.filterNot { it.id == id } }
    fun readVersion(): Long { syncAccount(); return revision }
    /**
     * The page of [uri] has just been read, and has what is [shown]. These [songs] of the playlist are not on it, being not
     * to be had here or with no name: [all] of them, if it was read whole. What was known from before goes, for a song that
     * can be had by now, or as soon as the reading can say it all.
     */
    fun leftOut(uri: String, songs: List<String>, shown: List<CatalogTrack> = emptyList(), all: Boolean = false) {
        val there = shown.mapTo(mutableSetOf()) { it.listed }
        knownApart[uri] = (if (all) emptySet<String>() else knownApart[uri].orEmpty() - there) + songs
    }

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

    /**
     * [then] is given the very playlist that was made, once it is confirmed, and is not called otherwise: looked for by
     * name after a creation that failed, it was another one of that name, and the song went in there.
     */
    fun create(name: String, then: (CatalogPlaylist) -> Unit = {}): Job {
        val trimmed = name.trim()
        return write(PlaylistEditFeedback.Operation.CREATE, null, trimmed, valid = trimmed.isNotEmpty(),
            action = { it.create(trimmed) }, then = then,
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
        // Whether this row can be chosen is judged at the tap. From there on it is this song out of this playlist, which
        // the page has no more part in: it can be left, or opened again, and what was asked for is done or said not to be.
        val now = detail.value
        val chosen = generation == detailGeneration && now.uri == uri && page.tracks.getOrNull(at)?.uri == track.uri &&
            page.editable == true && now.editable == true && page.mine == true && now.mine == true &&
            now.tracks === page.tracks && !now.loading && !now.loadingMore && !page.loading && !page.loadingMore
        // On its way already. Its row is there until Spotify answers, and asked for twice it was the other copy that went.
        if (chosen && mutableRemovals.value.any { it.tracks === page.tracks && it.index == at }) return Job().apply { complete() }
        val id = ++sequence
        if (chosen) mutableRemovals.update { it + PlaylistRemoval(id, page.tracks, at) }
        fun asked() = mutableRemovals.value.first { it.id == id }
        var old = false
        return write(PlaylistEditFeedback.Operation.REMOVE, uri, track.name, place = page.name,
            valid = uri.startsWith("spotify:playlist:") && (access == null || sameSignIn(access)),
            prepare = {
                val listed = (library.value as? MainViewModel.UiState.Ready)?.playlists?.firstOrNull { it.uri == uri }
                if (!chosen || listed?.editable == false) throw SelectionChanged()
                // No pre-write reader may put its old rows back after the receipt.
                stopDetailRead(uri)
            },
            // Said as the copy that was touched, and never as its place in this page: see [SongCopy].
            action = { spotify -> asked().let { spotify.remove(uri, it.tracks[it.index].listed, checkNotNull(songCopy(it.tracks, it.index))) } },
            // The reading this one stopped starts again, and another try from the playlist as it is.
            unconfirmed = { if (detail.value.uri == uri) readAgain(uri) },
            then = { if (old && detail.value.uri == uri) readAgain(uri) },
        ) { listed ->
            val gone = asked()
            val left = gone.tracks.filterIndexed { index, _ -> index != gone.index }
            // Those chosen from the same rows and still waiting follow theirs, which may have moved up by one.
            mutableRemovals.update { all -> all.map {
                if (it.id == id || it.tracks !== gone.tracks) it
                else PlaylistRemoval(it.id, left, if (it.index > gone.index) it.index - 1 else it.index)
            } }
            if (detail.value.uri != uri) return@write
            if (detail.value.tracks !== gone.tracks) { old = true; return@write } // a newer content reader owns the rows now
            // It was found in the playlist as it is now. A page of before, whose reading this may have stopped, is read
            // again, and until then it is not the whole playlist to whoever copies it.
            val uneven = apart(listed, gone.tracks)
            // A page can leave a song out for good, but never have one more of it than the playlist: that row is of before.
            val leftOver = uneven.orEmpty().filterTo(mutableSetOf()) { song ->
                gone.tracks.count { it.listed == song } > listed.count { it == song }
            }
            old = detail.value.incomplete || uneven == null || leftOver.isNotEmpty() ||
                !knownApart[uri].orEmpty().containsAll(uneven)
            if (uneven != null) knownApart[uri] = knownApart[uri].orEmpty() + (uneven - leftOver)
            detail.value = detail.value.copy(tracks = left, loading = false, loadingMore = false, incomplete = old)
        }.also { job -> job.invokeOnCompletion { mutableRemovals.update { all -> all.filterNot { it.id == id } } } }
    }

    /** The open page is read again. It is the same page: what has just been said of it stays, a menu on its old rows does not. */
    private fun readAgain(uri: String) {
        val said = mutableFeedback.value
        val shown = presentation
        reloadDetail(uri)
        presentation = shown
        mutableFeedback.value = said
    }

    private fun updateLibrary(change: (List<CatalogPlaylist>) -> List<CatalogPlaylist>) {
        val current = library.value as? MainViewModel.UiState.Ready ?: return
        library.value = current.copy(playlists = change(current.playlists))
    }

    private fun label(uri: String): String =
        (library.value as? MainViewModel.UiState.Ready)?.playlists?.firstOrNull { it.uri == uri }?.name
            ?: detail.value.takeIf { it.uri == uri }?.name.orEmpty()

    private class SelectionChanged : Exception()

    private fun <T> write(
        operation: PlaylistEditFeedback.Operation,
        uri: String?,
        name: String,
        valid: Boolean = true,
        place: String = "",
        prepare: () -> Unit = {},
        action: suspend (PlaylistEditService) -> T,
        /** It was asked for and not confirmed, and that has been said. */
        unconfirmed: () -> Unit = {},
        /** After the confirmation, and out of the account's lock. */
        then: (T) -> Unit = {},
        commit: (T) -> Unit,
    ): Job {
        syncAccount()
        val network = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull()
        val access = session?.takeIf { accounts.isOnlineCurrent(it) }
        val id = ++sequence
        val key = uri ?: "create:$id"
        val shownAt = presentation
        val startedAt = revision
        val target = if (access != null && network != null) {
            networkService?.invoke(access, network) ?: service(access)
        } else null // original backend and original lease, never a later source
        val previous = latest.put(key, id)
        // A song asked out of a playlist ends one way or the other, and both are seen: the row goes, or this is said.
        // Wherever the listener is by then, whatever was asked for next, with the connection or without it.
        val always = operation == PlaylistEditFeedback.Operation.REMOVE
        mutableFeedback.value = mutableFeedback.value.filterNot {
            it.id == previous && it.operation != PlaylistEditFeedback.Operation.REMOVE
        }
        val lock = if (uri == null) Mutex() else locks.getOrPut(key) { Mutex() }
        return scope.launch {
            if (!valid) return@launch
            fun report(reason: PlaylistEditFeedback.Reason) {
                if (!always && (shownAt != presentation || latest[key] != id)) return
                mutableFeedback.value += PlaylistEditFeedback(id, operation, name, reason, place)
            }
            if (access == null || network == null || !onlineAllowed()) {
                report(PlaylistEditFeedback.Reason.UNAVAILABLE)
                return@launch
            }
            // Of a song it is said here, by its name and its playlist's: what is said of a change of the library in doubt
            // names nothing, and looks again at the page that is open by then, which may be another one.
            fun heard(access: AccountLocalDataCoordinator.Access, doubt: Boolean) = if (always) sameSignIn(access)
                else !(doubt && inDoubt(access, uri)) && accounts.isOnlineCurrent(access)
            var confirmed: (() -> Unit)? = null
            lock.withLock {
                var dispatched = false
                try {
                    currentCoroutineContext().ensureActive()
                    network.check()
                    accounts.requireOnline(access)
                    if (!onlineAllowed()) throw CancellationException("Offline source")
                    if (changes[uri]?.let { it.deleted && it.revision > startedAt } == true) throw SelectionChanged()
                    prepare()
                    if (uri != null) invalidate(uri, access)
                    dispatched = true
                    val result = action(checkNotNull(target))
                    network.check()
                    currentCoroutineContext().ensureActive()
                    accounts.requireOnline(access)
                    if (!onlineAllowed()) throw CancellationException("Offline source")
                    accounts.use(access) { network.check(); commit(result) }
                    confirmed = { then(result) }
                } catch (_: SpotifyNetworkPolicy.Offline) {
                    // Revocation cannot confirm a dispatched write. Keep its uncertain outcome
                    // visible to the same account/destination, without replaying or committing it.
                    if (heard(access, doubt = dispatched)) {
                        report(if (dispatched) PlaylistEditFeedback.Reason.UNCONFIRMED
                            else PlaylistEditFeedback.Reason.UNAVAILABLE)
                        if (dispatched) unconfirmed()
                    }
                } catch (cancelled: CancellationException) {
                    // The access went away under the question, and not whoever was asking.
                    if (currentCoroutineContext().isActive && heard(access, doubt = dispatched) && always) {
                        report(if (dispatched) PlaylistEditFeedback.Reason.UNCONFIRMED else PlaylistEditFeedback.Reason.UNAVAILABLE)
                        if (dispatched) unconfirmed()
                    }
                    throw cancelled
                } catch (failure: Exception) {
                    currentCoroutineContext().ensureActive()
                    // Nobody is in doubt of what the engine says did not happen.
                    val why = WriteFailure.of(failure)
                    val online = accounts.isOnlineCurrent(access)
                    if (heard(access, doubt = dispatched && why == WriteFailure.UNKNOWN) && (always || dispatched || onlineAllowed())) {
                        if (failure !is SelectionChanged) logFailure(failure)
                        report(when {
                            failure is SelectionChanged || why == WriteFailure.CHANGED -> PlaylistEditFeedback.Reason.SELECTION_CHANGED
                            why == WriteFailure.MISSING -> PlaylistEditFeedback.Reason.NOT_FOUND
                            why == WriteFailure.REFUSED -> PlaylistEditFeedback.Reason.REFUSED
                            why == WriteFailure.UNSENT -> if (always && online && onlineAllowed()) PlaylistEditFeedback.Reason.UNCHECKED
                                else PlaylistEditFeedback.Reason.UNAVAILABLE
                            else -> PlaylistEditFeedback.Reason.UNCONFIRMED
                        })
                        if (dispatched) unconfirmed()
                    }
                } finally {
                    // Even a timeout/cancellation can have reached Spotify. Invalidate, never retry.
                    if (dispatched && uri != null && accounts.isCurrent(access)) invalidate(uri, access)
                }
            }
            confirmed?.invoke()
        }
    }
}
