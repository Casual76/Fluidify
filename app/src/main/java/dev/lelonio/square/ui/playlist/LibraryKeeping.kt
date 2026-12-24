// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.playlist

import dev.lelonio.square.data.AccountLocalDataCoordinator
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.components.CollectionKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps a playlist, an album or an artist, or lets it go, wherever it is asked: a menu, the page's own
 * button, «Undo».
 *
 * Only the row moves (CA-2). Asking for the whole library again emptied the page being looked at, and with
 * it went the filter, the search and the place in the list; and an «Undo» taken while that reading was
 * still under way seemed to do nothing. Main thread, like [PlaylistEdits].
 */
internal class LibraryKeeping(
    private val scope: CoroutineScope,
    private val accounts: AccountLocalDataCoordinator,
    private val playlists: PlaylistEdits,
    private val albums: KeptItems<CatalogPlaylist>,
    private val artists: KeptItems<SearchItem>,
    /**
     * The pages of a playlist, an album or an artist, the ones under another page too: kept from the artist's page,
     * an album was still offered «Add» on its own page on the way back (D-7).
     */
    private val pages: (uri: String) -> List<MutableStateFlow<MainViewModel.PlaylistState>>,
    /** Asks Spotify, and fails when it refuses. */
    private val write: suspend (access: AccountLocalDataCoordinator.Access, uri: String, keep: Boolean) -> Unit,
    /** The rootlist's own row for a playlist; null when it cannot be had. */
    private val rowOf: suspend (uri: String) -> CatalogPlaylist?,
    /** The change was sent, and what became of it did not come back; true when that is all there is to say, and is said. */
    private val inDoubt: (AccountLocalDataCoordinator.Access, uri: String) -> Boolean = { _, _ -> false },
    private val logFailure: (Exception) -> Unit = {},
) {
    /** Sent, and nobody knows: neither done nor refused. */
    class NotKnown(cause: Throwable?) : Exception("The change was not answered", cause)

    private val locks = mutableMapOf<String, Mutex>()

    /**
     * The change one menu asked for, and its «Undo»: true once Spotify has taken it.
     *
     * Of the account the menu was opened with: an «Undo» left on screen never writes to the next one.
     */
    fun changeOf(item: CatalogPlaylist): suspend (keep: Boolean) -> Boolean {
        val change = outcomeOf(item)
        return { keep -> change(keep) == true }
    }

    /** [changeOf], null when nobody knows how it went: that has been said already. */
    fun outcomeOf(item: CatalogPlaylist): suspend (keep: Boolean) -> Boolean? {
        val owner = accounts.capture()?.namespace
        return change@{ keep ->
            val access = accounts.captureOnline()?.takeIf { it.namespace == owner } ?: return@change false
            try {
                set(access, item, keep)
                true
            } catch (unknown: NotKnown) {
                logFailure(unknown)
                null
            } catch (cancelled: CancellationException) {
                // The connection or the account went away under the question; the caller did not.
                currentCoroutineContext().ensureActive()
                false
            } catch (failure: Exception) {
                logFailure(failure)
                false
            }
        }
    }

    /** Throws whatever Spotify's refusal was. */
    suspend fun set(access: AccountLocalDataCoordinator.Access, item: CatalogPlaylist, keep: Boolean) {
        val uri = item.uri
        when (CollectionKind.of(uri)) {
            CollectionKind.ALBUM -> one(access, uri, keep) { if (keep) albums.keep(item) else albums.letGo(uri) }
            CollectionKind.ARTIST -> one(access, uri, keep) {
                if (keep) artists.keep(SearchItem(uri, item.name, "", item.artworkUrl)) else artists.letGo(uri)
            }
            else -> {
                val known = playlists.keep(item, keep, access) { send(access, uri, keep) }
                show(access, uri) { it.copy(saved = keep) }
                // A tile does not say whose the playlist is, and the menu goes by that.
                if (keep && known?.owner == null) details(access, uri)
            }
        }
    }

    private suspend fun one(access: AccountLocalDataCoordinator.Access, uri: String, keep: Boolean, publish: () -> Unit) {
        // In the order they were asked: an «Undo» never overtakes what it undoes.
        locks.getOrPut(uri) { Mutex() }.withLock {
            accounts.requireOnline(access)
            send(access, uri, keep)
            accounts.use(access) { publish() }
        }
        show(access, uri) {
            if (CollectionKind.of(uri) == CollectionKind.ARTIST) it.copy(following = keep) else it.copy(saved = keep)
        }
    }

    /**
     * Once, whatever happens. The network going under the question is not a refusal: it may have got there. An answer
     * that comes when the access is no longer that one is not taken either, and the library says what it was.
     */
    private suspend fun send(access: AccountLocalDataCoordinator.Access, uri: String, keep: Boolean) {
        val failure = try { write(access, uri, keep); null } catch (thrown: Exception) { thrown }
        currentCoroutineContext().ensureActive()
        if (failure == null && accounts.isOnlineCurrent(access)) return
        if (failure is retrofit2.HttpException && accounts.isOnlineCurrent(access)) throw failure
        if (inDoubt(access, uri)) throw NotKnown(failure)
        throw failure ?: NotKnown(null)
    }

    private fun show(
        access: AccountLocalDataCoordinator.Access,
        uri: String,
        change: (MainViewModel.PlaylistState) -> MainViewModel.PlaylistState,
    ) = accounts.use(access) { pages(uri).forEach { page -> page.update { if (it.uri == uri) change(it) else it } } }

    /** On its own: the change is done, and whoever asked for it is not kept waiting for a detail. */
    private fun details(access: AccountLocalDataCoordinator.Access, uri: String) = scope.launch {
        try {
            val row = rowOf(uri) ?: return@launch
            accounts.use(access) { playlists.know(row) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            // The playlist was kept: only its owner is still unknown, until the library is read again.
            logFailure(failure)
        }
    }
}
