// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.components

import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.ArrowCircleDown
import com.adamglin.phosphoricons.fill.Play
import com.adamglin.phosphoricons.regular.ArrowCircleDown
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
 * What the long press on a song offers, on a list's page and in Cerca alike.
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
    onCopyLink: () -> Unit,
    /** Only where there is something to take it out of. */
    onRemove: (() -> Unit)? = null,
): List<FluidContextAction> = buildList {
    add(FluidContextAction(label = word(R.string.play, null), icon = PhosphorIcons.Fill.Play) { onPlay() })
    add(FluidContextAction(label = word(R.string.add_to_queue, null), icon = PhosphorIcons.Regular.Queue) { onQueue() })
    add(FluidContextAction(label = word(R.string.add_to_playlist, null), icon = PhosphorIcons.Regular.Plus) { onAddToPlaylist() })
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
            label = word(if (kept) R.string.remove_download else R.string.download, null),
            icon = if (kept) PhosphorIcons.Fill.ArrowCircleDown else PhosphorIcons.Regular.ArrowCircleDown,
        ) { onDownload() })
    }
    add(FluidContextAction(label = word(R.string.copy_link, null), icon = PhosphorIcons.Regular.LinkSimple) { onCopyLink() })
    if (onRemove != null) {
        add(FluidContextAction(
            label = word(R.string.remove_from_playlist, null),
            icon = PhosphorIcons.Regular.Trash,
            destructive = true,
        ) { onRemove() })
    }
}
