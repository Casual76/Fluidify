// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.components

import androidx.annotation.StringRes
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Export
import com.adamglin.phosphoricons.regular.LinkSimple
import com.adamglin.phosphoricons.regular.MinusCircle
import com.adamglin.phosphoricons.regular.PencilSimple
import com.adamglin.phosphoricons.regular.Plus
import com.adamglin.phosphoricons.regular.PlusCircle
import com.adamglin.phosphoricons.regular.PushPin
import com.adamglin.phosphoricons.regular.Queue
import com.adamglin.phosphoricons.regular.Trash
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.ui.playlistOwnedBy

/** What a page is, told from its address alone: a tile in Home knows nothing else about it. */
internal enum class CollectionKind {
    PLAYLIST, ALBUM, ARTIST,

    /** Liked Songs, the phone's own files, the downloaded songs: shelves of the app, not pages of Spotify's. */
    FIXTURE,

    /** Anything else Spotify names (a station): a link, and nothing to keep. */
    OTHER;

    companion object {
        fun of(uri: String): CollectionKind = when {
            uri.endsWith(":collection") || !uri.startsWith("spotify:") -> FIXTURE
            uri.startsWith("spotify:playlist:") -> PLAYLIST
            uri.startsWith("spotify:album:") -> ALBUM
            uri.startsWith("spotify:artist:") -> ARTIST
            else -> OTHER
        }
    }
}

/**
 * What the app knows of a playlist, an album or an artist when its menu opens.
 *
 * Null is «not known», and then the entry that depends on it is left out: an action offered on a guess
 * is the one that does the wrong thing.
 */
internal data class CollectionStanding(
    /** In the account's library; for an artist, followed. */
    val saved: Boolean? = null,
    /** The account's own playlist. */
    val mine: Boolean? = null,
    val pinned: Boolean = false,
    /** The library can be written to now: a source that allows it, and a connection. */
    val writable: Boolean = false,
    /** It could be, and Spotify cannot be asked: the same entries, spent, and these words are why. */
    @StringRes val waiting: Int? = null,
) {
    /**
     * With what the open page knows of itself on top. Where the page knows nothing the library's word stands:
     * the same playlist had two menus, one in the library and a shorter one on its own page (CA-4).
     */
    fun onPage(saved: Boolean?, mine: Boolean?): CollectionStanding =
        copy(saved = saved ?: this.saved, mine = mine ?: this.mine)
}

/**
 * What the library says of [uri]. Whose a playlist is comes from its row there; one that is not there is not
 * kept and not the account's, whose own playlists always are.
 *
 * A list nobody has read says nothing: an album already saved was offered «Add to library» (CA-3).
 */
internal fun collectionStandingOf(
    uri: String,
    accountId: String,
    /** The playlists of the library; null until they have arrived. */
    playlists: List<CatalogPlaylist>?,
    /** False when [playlists] is only what is downloaded, standing in for the library. */
    whole: Boolean = true,
    /** Whether the saved albums, or the followed artists, hold it; null until they have been read. */
    album: Boolean?,
    artist: Boolean?,
    pinned: Boolean,
    writable: Boolean,
    @StringRes waiting: Int? = null,
): CollectionStanding {
    val row = playlists?.firstOrNull { it.uri == uri }
    val known = playlists != null && (whole || row != null)
    return CollectionStanding(
        saved = when (CollectionKind.of(uri)) {
            CollectionKind.PLAYLIST -> if (known) row != null else null
            CollectionKind.ALBUM -> album
            CollectionKind.ARTIST -> artist
            CollectionKind.FIXTURE, CollectionKind.OTHER -> null
        },
        mine = when {
            !known -> null
            row == null -> false
            else -> playlistOwnedBy(row.owner, accountId)
        },
        pinned = pinned,
        writable = writable,
        waiting = waiting,
    )
}

/**
 * What can be done with a playlist, an album or an artist: the one list, in the one order, for the long
 * press everywhere and for the page's own menu (F-7, F-8).
 *
 * Only the account's own playlists are renamed and deleted. Somebody else's is taken out of the library,
 * which is all that deleting it ever did.
 */
internal fun collectionContextActions(
    uri: String,
    standing: CollectionStanding,
    word: (id: Int) -> String,
    /** Only from the page, once its whole list has arrived. */
    onQueue: (() -> Unit)? = null,
    onAddAll: (() -> Unit)? = null,
    onLibrary: (keep: Boolean) -> Unit,
    onShare: () -> Unit,
    onCopyLink: () -> Unit,
    onPin: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
): List<FluidContextAction> = buildList {
    val kind = CollectionKind.of(uri)
    val album = kind == CollectionKind.ALBUM
    fun entry(id: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, destructive: Boolean = false, enabled: Boolean = true, act: () -> Unit) =
        add(FluidContextAction(label = word(id), icon = icon, destructive = destructive, enabled = enabled,
            disabledReason = standing.waiting?.takeIf { !enabled }?.let(word), onClick = act))
    // What has to reach Spotify is there with no network too, but spent: the menu does not change shape under the finger.
    val changes = standing.writable || standing.waiting != null

    if (onQueue != null) {
        entry(if (album) R.string.wf_root_enqueue_album else R.string.wf_root_enqueue_collection, PhosphorIcons.Regular.Queue, act = onQueue)
    }
    if (onAddAll != null) {
        entry(if (album) R.string.add_album_to_playlist else R.string.add_playlist_to_playlist, PhosphorIcons.Regular.Plus, enabled = standing.waiting == null, act = onAddAll)
    }
    val saved = standing.saved
    // Deleted with its page still open it is not in the library any more: there is nothing to rename there (D-11).
    val editable = kind == CollectionKind.PLAYLIST && standing.mine == true && saved != false && changes
    // Not for the account's own playlist, where taking it out of the library is deleting it.
    val keepable = when (kind) {
        CollectionKind.ALBUM, CollectionKind.ARTIST -> true
        CollectionKind.PLAYLIST -> standing.mine == false || saved == false
        CollectionKind.FIXTURE, CollectionKind.OTHER -> false
    }
    if (keepable && saved != null && changes) {
        entry(
            when {
                kind == CollectionKind.ARTIST -> if (saved) R.string.action_unfollow else R.string.follow
                saved -> R.string.remove_from_library
                else -> R.string.add_to_library
            },
            if (saved) PhosphorIcons.Regular.MinusCircle else PhosphorIcons.Regular.PlusCircle,
            enabled = standing.writable,
        ) { onLibrary(!saved) }
    }
    if (kind != CollectionKind.FIXTURE) {
        entry(R.string.action_share, PhosphorIcons.Regular.Export, act = onShare)
        entry(R.string.copy_link, PhosphorIcons.Regular.LinkSimple, act = onCopyLink)
    }
    // Pinning is about where a row sits in the library, so it is offered for what is in it. Artists
    // stand in a shelf of their own there, in the order of their names.
    val inLibrary = kind == CollectionKind.FIXTURE || saved == true && kind != CollectionKind.ARTIST
    if (standing.pinned || inLibrary) {
        entry(if (standing.pinned) R.string.unpin else R.string.pin, PhosphorIcons.Regular.PushPin, act = onPin)
    }
    if (editable) {
        entry(R.string.rename, PhosphorIcons.Regular.PencilSimple, enabled = standing.writable, act = onRename)
        entry(R.string.delete, PhosphorIcons.Regular.Trash, destructive = true, enabled = standing.writable, act = onDelete)
    }
}
