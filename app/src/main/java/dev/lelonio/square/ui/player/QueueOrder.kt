// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.antigravity.fluidengine.ui.fluid.fluidMoved

/**
 * The order of the queue while a row is in somebody's hand, told by the rows' keys.
 *
 * The engine's reordering ([dev.antigravity.fluidengine.ui.fluid.FluidReorderState]) moves the held row at
 * every neighbour it passes, which is right for the list on screen and wrong for the queue under it: that
 * one is the player's, sometimes another device's, and ten rows crossed were ten commands sent, each
 * answered when the finger was already somewhere else. So the rows are moved here, at once, and the queue is
 * asked for one move, when the row is put down.
 *
 * And the queue goes on changing meanwhile: a song ends, another is added or taken out from a PC. The held
 * row then keeps its neighbours, not its number ([follow]); if it is the one that went, there is nothing
 * left to hold. Nor is there if it is the one that has started playing (B-1): put down where the finger was,
 * under the songs that were after it, it took them all behind the music and the queue ended with it.
 */
@Stable
internal class QueueOrder {
    /** Null when the queue itself is what is on screen, which is nearly always. */
    private var local by mutableStateOf<List<String>?>(null)
    private var held: String? = null

    /** The queue the local order was made from. */
    private var base: List<String> = emptyList()

    /** How many rows at the top nothing can pass: one, the song that is playing. */
    var fixed: Int = 0

    /** How many times a row has passed another. */
    var moves: Int = 0
        private set

    /** A row is in the hand, or has been put down and the queue has not said so yet. */
    val pending: Boolean get() = local != null

    /** What to draw for a queue made of [rows]. Only ever rows that are in it, and all of them. */
    fun shown(rows: List<String>): List<String> {
        val order = local ?: return rows
        if (playing(rows)) return rows
        if (order.size == rows.size && order.toHashSet() == rows.toHashSet()) return order
        return reconciled(order, rows) ?: rows
    }

    /** The held row passed another: from and to are places among [shown]. */
    fun move(rows: List<String>, from: Int, to: Int) {
        val now = shown(rows)
        if (from !in fixed..now.lastIndex || to !in fixed..now.lastIndex) return
        held = now[from]
        base = rows
        local = now.fluidMoved(from, to)
        moves++
    }

    /** [rows] is the queue now. */
    fun follow(rows: List<String>) {
        val order = local ?: return
        // The same queue in another list (a name or a cover filled in meanwhile) says nothing new.
        if (rows == base) return
        base = rows
        // Put down: whatever the queue has become, it is its answer.
        local = if (held == null) null else reconciled(order, rows)
        if (local == null) held = null
    }

    /**
     * The row was put down. The one move to ask of a queue made of [rows], or null when it is back where it
     * was. The order stays on screen until the queue answers ([follow]) or is given up on ([forget]).
     */
    fun drop(rows: List<String>): Pair<Int, Int>? {
        val row = held
        held = null
        val from = rows.indexOf(row)
        // What was on screen, before the row stops being the held one.
        val order = local?.takeIf { it.size == rows.size && it.toHashSet() == rows.toHashSet() }
            ?: local?.let { reconciled(it, rows, row) } ?: rows
        val to = order.indexOf(row)
        if (row == null || from < fixed || to < 0 || from == to) {
            local = null
            return null
        }
        // A copy of a song past another copy of it: the queue will answer with the same songs in the same
        // places, which is no answer at all to whoever only sees their keys. There is nothing to wait for.
        if (order.map(::song) == rows.map(::song)) local = null
        return from to to
    }

    /** The song of a row's key, without the number that tells its copies apart. */
    private fun song(key: String): String = key.substringBeforeLast('#')

    /** The queue never answered: back to what it says. */
    fun forget() {
        if (held == null) local = null
    }

    /** The held row is the one playing by now, or one above it. */
    private fun playing(rows: List<String>): Boolean = held?.let { rows.indexOf(it) in 0 until fixed } == true

    /**
     * [rows] with the [row] in the hand after the neighbour it has in [order], or before the one under it when
     * those above are gone. Null when the row itself is gone, or is playing; and when none of its neighbours is
     * there any more (B-16): that is another queue, and where the row stood in the old one says nothing of it.
     */
    private fun reconciled(order: List<String>, rows: List<String>, row: String? = held): List<String>? {
        if (row == null || rows.indexOf(row) < fixed) return null
        val others = rows - row
        val place = order.indexOf(row).coerceAtLeast(0)
        val before = order.subList(0, place).lastOrNull { it in others }
        val after = order.drop(place + 1).firstOrNull { it in others }
        val at = when {
            before != null -> others.indexOf(before) + 1
            after != null -> others.indexOf(after)
            else -> return null
        }
        return others.toMutableList().apply { add(at.coerceAtLeast(minOf(fixed, others.size)), row) }
    }
}
