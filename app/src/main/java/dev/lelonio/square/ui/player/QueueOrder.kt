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
 * left to hold.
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

    /** A row is in the hand, or has been put down and the queue has not said so yet. */
    val pending: Boolean get() = local != null

    /** What to draw for a queue made of [rows]. Only ever rows that are in it, and all of them. */
    fun shown(rows: List<String>): List<String> {
        val order = local ?: return rows
        if (order.size == rows.size && order.toHashSet() == rows.toHashSet()) return order
        return reconciled(order, rows) ?: rows
    }

    /** The held row passed another: from and to are places among [shown]. */
    fun move(rows: List<String>, from: Int, to: Int) {
        val now = shown(rows)
        if (from !in now.indices || to !in now.indices) return
        held = now[from]
        base = rows
        local = now.fluidMoved(from, to)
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
        val order = shown(rows)
        val from = rows.indexOf(row)
        val to = order.indexOf(row)
        if (row == null || from < 0 || to < 0 || from == to) {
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

    /** [rows] with the held row after the neighbour it has in [order]; null when it is gone. */
    private fun reconciled(order: List<String>, rows: List<String>): List<String>? {
        val row = held ?: return null
        if (row !in rows) return null
        val others = rows - row
        val before = order.subList(0, order.indexOf(row).coerceAtLeast(0)).lastOrNull { it in others }
        val at = if (before == null) 0 else others.indexOf(before) + 1
        return others.toMutableList().apply { add(at.coerceAtLeast(minOf(fixed, others.size)), row) }
    }
}
