// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.components

import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.ArrowCircleDown
import com.adamglin.phosphoricons.fill.Play
import com.adamglin.phosphoricons.regular.ArrowCircleDown
import com.adamglin.phosphoricons.regular.Export
import com.adamglin.phosphoricons.regular.LinkSimple
import com.adamglin.phosphoricons.regular.Plus
import com.adamglin.phosphoricons.regular.Queue
import com.adamglin.phosphoricons.regular.Trash
import com.adamglin.phosphoricons.regular.User
import com.adamglin.phosphoricons.regular.VinylRecord
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack

/**
 * What can be done with a song: the one list, in the one order, for the long press everywhere
 * (Home, Cerca, a list's page) and for the sheet of its dots (F-9).
 *
 * An entry that cannot work for this song is left out: a file of the phone has no page to share and
 * nothing to download, and only a track of Spotify's goes into a playlist.
 *
 * [page] is the list it is in: an album's own rows do not offer that album, an
 * artist's page does not offer that artist (L1, Square 067fe5d5).
 */
internal fun trackContextActions(
    track: CatalogTrack,
    word: (id: Int, name: String?) -> String,
    page: String? = null,
    albumPage: Boolean = false,
    /**
     * Kept in its own right. A track that is only here because its playlist is
     * still shows the mark in the row, but this entry is about pinning it for
     * itself, so it must not offer to remove what another owner is holding.
     */
    kept: Boolean,
    onPlay: () -> Unit,
    onQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onOpen: (CatalogPlaylist) -> Unit,
    /** The album is not known from here: to be looked up, then opened. */
    onFindAlbum: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onCopyLink: () -> Unit,
    /** Already on the phone because a list holds it: «download» would promise what is done (F-31). */
    downloaded: Boolean = false,
    /** No connection, and the song is not here: «Play» answers what a tap on the row does. */
    unavailable: Boolean = false,
    onUnavailable: () -> Unit = {},
    /** Spotify cannot be asked, and these words are why: the entries that need it are there, but spent. */
    without: String? = null,
    /** Only for a recent search. */
    onRemoveFromHistory: (() -> Unit)? = null,
    /** Only where there is something to take it out of. */
    onRemove: (() -> Unit)? = null,
): List<FluidContextAction> = buildList {
    add(FluidContextAction(label = word(R.string.play, null), icon = PhosphorIcons.Fill.Play) {
        if (unavailable) onUnavailable() else onPlay()
    })
    add(FluidContextAction(label = word(R.string.add_to_queue, null), icon = PhosphorIcons.Regular.Queue) { onQueue() })
    if (track.uri.startsWith("spotify:track:")) {
        add(FluidContextAction(label = word(R.string.add_to_playlist, null), icon = PhosphorIcons.Regular.Plus, enabled = without == null,
            disabledReason = without) { onAddToPlaylist() })
    }
    val destinations = trackMenuDestinations(track)
    val album = destinations.album
    if (destinations.offersAlbum && !albumPage && (album?.uri ?: "") != page) {
        add(FluidContextAction(label = word(R.string.go_to_album, null), icon = PhosphorIcons.Regular.VinylRecord) {
            if (album != null) onOpen(album) else onFindAlbum()
        })
    }
    destinations.artists.filter { it.uri != page }.forEach { credit ->
        add(FluidContextAction(
            label = if (destinations.artists.size == 1) word(R.string.go_to_artist, null)
                else word(R.string.go_to_named_artist, credit.name),
            icon = PhosphorIcons.Regular.User,
        ) { onOpen(CatalogPlaylist(credit.uri!!, credit.name)) })
    }
    // The only way to download one song. Deliberately not the mark in the row:
    // a fourteen-pixel target inside a list built to be scrolled would start
    // megabytes on a mis-tap.
    if (track.uri.startsWith("spotify:")) {
        add(FluidContextAction(
            label = word(when {
                kept -> R.string.remove_download
                downloaded -> R.string.action_keep_download
                else -> R.string.download
            }, null),
            icon = if (kept) PhosphorIcons.Fill.ArrowCircleDown else PhosphorIcons.Regular.ArrowCircleDown,
            // Giving one back, or keeping one that is already here, needs nobody.
            enabled = without == null || kept || downloaded,
            disabledReason = without,
        ) { onDownload() })
    }
    if (!dev.lelonio.square.data.LocalLibrary.isLocal(track.uri)) {
        add(FluidContextAction(label = word(R.string.action_share, null), icon = PhosphorIcons.Regular.Export) { onShare() })
        add(FluidContextAction(label = word(R.string.copy_link, null), icon = PhosphorIcons.Regular.LinkSimple) { onCopyLink() })
    }
    if (onRemoveFromHistory != null) {
        add(removeFromHistoryAction(word(R.string.remove_from_recent_searches, null), onRemoveFromHistory))
    }
    if (onRemove != null) {
        add(FluidContextAction(
            label = word(R.string.remove_from_playlist, null),
            icon = PhosphorIcons.Regular.Trash,
            destructive = true,
            enabled = without == null,
            disabledReason = without,
        ) { onRemove() })
    }
}

/** A song that needs the network when there is none. The phone's own files never came over it. */
internal fun trackUnavailable(uri: String, offline: Boolean, downloaded: Boolean): Boolean =
    offline && !downloaded && !dev.lelonio.square.data.LocalLibrary.isLocal(uri)

/** «Remove from recent searches», the same entry for a recent song, artist, album or playlist. */
internal fun removeFromHistoryAction(label: String, onRemove: () -> Unit) =
    FluidContextAction(label = label, icon = PhosphorIcons.Regular.Trash, onClick = onRemove)
