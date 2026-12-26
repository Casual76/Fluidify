// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.playlist

import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.playlistAddedInstant

/**
 * Which copy of a song was touched: the one [number], from zero, [of] those the page shows, put in at [added], in
 * milliseconds and 0 when it is not known. [others] are a few more rows of the page, by song and date, from which the
 * engine sees whether its dates can be compared with these.
 *
 * Not its place in the page. The page leaves out podcasts, local files, songs not to be had in this country and songs
 * with no title, and it can be older than the playlist: its places are not the playlist's. The engine finds this copy
 * in the list as it is now, or removes nothing (native/src/playlist_remove_rules.rs).
 */
internal data class SongCopy(val number: Int, val of: Int, val added: Long, val others: List<Pair<String, Long>>)

/** The copy at [index] of the page; null when there is no such row. */
internal fun songCopy(page: List<CatalogTrack>, index: Int): SongCopy? {
    val uri = page.getOrNull(index)?.uri ?: return null
    val copies = page.indices.filter { page[it].uri == uri }
    fun added(at: Int) = page[at].playlistAddedInstant()?.toEpochMilli() ?: 0L
    val others = page.indices.asSequence().filter { it != index }.map { page[it].uri to added(it) }.filter { it.second > 0 }
    return SongCopy(copies.indexOf(index), copies.size, added(index), others.take(8).toList())
}
