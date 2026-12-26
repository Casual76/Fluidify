// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.playlist

import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.playlistAddedInstant

/**
 * Which copy of a song was touched, by the address the playlist has it at ([CatalogTrack.listed]), which is not always
 * the one that plays: the one [number], from zero, [of] those the page shows, put in at [added], in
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
    val song = page.getOrNull(index)?.listed ?: return null
    val copies = page.indices.filter { page[it].listed == song }
    fun added(at: Int) = page[at].playlistAddedInstant()?.toEpochMilli() ?: 0L
    val others = page.indices.asSequence().filter { it != index }.map { page[it].listed to added(it) }.filter { it.second > 0 }
    return SongCopy(copies.indexOf(index), copies.size, added(index), others.take(8).toList())
}

/**
 * The songs that are not as many in the playlist [list] as on its [page], which leaves out those not to be had here;
 * null when the others are not in the same order.
 */
internal fun apart(list: List<String>, page: List<CatalogTrack>): Set<String>? {
    val shown = page.map { it.listed }
    val there = list.groupingBy { it }.eachCount()
    val here = shown.groupingBy { it }.eachCount()
    val uneven = (there.keys + here.keys).filterTo(mutableSetOf()) { there[it] != here[it] }
    return uneven.takeIf { list.filter { it !in uneven } == shown.filter { it !in uneven } }
}
