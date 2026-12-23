// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.playlist

/**
 * The order the rows of a list stood in, those let go included: where «Undo» puts one back.
 *
 * Not its number. With two rows let go one after the other, the number of the second is of a list that no longer
 * has the first, and undone in the order they appear, A, B, C came back as B, A, C (D-5). Beside its neighbours
 * alone is not enough either: they can be the ones let go. Not thread safe: each list guards its own.
 */
internal class RowOrder {
    private var order = emptyList<String>()

    /** One of [rows] is about to go. Those that went before keep the place they had among the others. */
    fun leaving(rows: List<String>) {
        val here = rows.toSet()
        val before = order
        order = before.filter { it !in here }.fold(rows) { all, gone -> all.toMutableList().apply { add(placeIn(before, gone, all) ?: size, gone) } }
    }

    /** Where [uri] goes in [rows]; the first place for one that never stood there. */
    fun placeOf(uri: String, rows: List<String>): Int = placeIn(order, uri, rows) ?: 0

    fun clear() { order = emptyList() }

    /** After the nearest that came before it, or before the nearest that came after; null when none of them is there. */
    private fun placeIn(order: List<String>, uri: String, rows: List<String>): Int? {
        val at = order.indexOf(uri)
        if (at < 0) return null
        val places = rows.withIndex().associate { (place, row) -> row to place }
        for (before in at - 1 downTo 0) places[order[before]]?.let { return it + 1 }
        for (after in at + 1..order.lastIndex) places[order[after]]?.let { return it }
        return null
    }
}
