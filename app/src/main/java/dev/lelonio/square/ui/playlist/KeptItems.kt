// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.playlist

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One list of the account's library, the saved albums or the followed artists, changed a row at a time.
 *
 * [items] is null until the list has been read: «not known» is not «none», and a menu that took one for
 * the other offered to add an album that was already there (CA-3).
 *
 * A read that began before a change does not undo it, which is the protection [PlaylistEdits] gives the
 * playlists (CA-2). Synchronized because a change of account clears it from the credential watcher's thread.
 */
internal class KeptItems<T : Any>(
    private val uriOf: (T) -> String,
    /** The order the list is shown in, for one that has an order of its own. */
    private val ordered: (List<T>) -> List<T> = { it },
) {
    /** A row put in, or one taken out when [item] is null. */
    private class Change<T>(val revision: Long, val item: T?)

    private val mutable = MutableStateFlow<List<T>?>(null)
    val items = mutable.asStateFlow()

    private val mutableMissing = MutableStateFlow(false)
    /** Asked for and not had, by any road, with nothing read before to show: not while it is still being read. */
    val missing = mutableMissing.asStateFlow()
    private var revision = 0L
    private val changes = mutableMapOf<String, Change<T>>()
    /** What was let go, and where it stood, for «Undo». */
    private val letGo = mutableMapOf<String, T>()
    private val order = RowOrder()

    /** Whether [uri] is in the list; null while nobody has read it. */
    fun holds(uri: String): Boolean? = mutable.value?.any { uriOf(it) == uri }

    @Synchronized fun readVersion(): Long = revision

    /** Nobody would say. A list read before stays, and then nothing is missing. */
    @Synchronized fun unanswered() { mutableMissing.value = mutable.value == null }

    @Synchronized fun publish(read: List<T>, startedAt: Long) {
        mutableMissing.value = false
        mutable.value = changes.entries.fold(read) { rows, (uri, change) ->
            when {
                change.revision <= startedAt -> rows
                change.item == null -> rows.filterNot { uriOf(it) == uri }
                else -> rows.with(change.item)
            }
        }
    }

    /** The list as it was the last time the app was open, for want of a better one: never over one that has been read. */
    @Synchronized fun restore(rows: List<T>) { if (mutable.value == null) { mutable.value = rows; mutableMissing.value = false } }

    /** [item] may be a tile that knows little of itself: a row let go before comes back as it was. */
    @Synchronized fun keep(item: T) {
        val uri = uriOf(item)
        val row = letGo.remove(uri) ?: item
        changes[uri] = Change(++revision, row)
        mutable.value = mutable.value?.with(row)
    }

    @Synchronized fun letGo(uri: String) {
        val rows = mutable.value
        rows?.firstOrNull { uriOf(it) == uri }?.let { row ->
            letGo[uri] = row
            order.leaving(rows.map(uriOf))
        }
        changes[uri] = Change(++revision, null)
        mutable.value = rows?.filterNot { uriOf(it) == uri }
    }

    /** Another account: nothing of this one is known any more. */
    @Synchronized fun clear() {
        changes.clear()
        letGo.clear()
        order.clear()
        revision++
        mutable.value = null
        mutableMissing.value = false
    }

    private fun List<T>.with(item: T): List<T> =
        if (any { uriOf(it) == uriOf(item) }) this
        else ordered(toMutableList().apply { add(order.placeOf(uriOf(item), map(uriOf)), item) })
}
