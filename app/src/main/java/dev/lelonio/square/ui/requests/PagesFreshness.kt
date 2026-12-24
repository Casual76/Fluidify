// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.requests

/**
 * What of the account's pages has been read whole, and since when Spotify cannot be asked.
 *
 * A lift or a doorway is not a reason to read Home and the Library again: what was read stays good, and only what the
 * hole cut in half is asked for once more. After a longer one everything is, once. Main thread.
 */
internal class PagesFreshness(private val now: () -> Long) {
    enum class Part { LIBRARY, ALBUMS, ARTISTS, SHELVES, DOWNLOADS }

    private val read = mutableSetOf<Part>()
    private var away: Long? = null

    /** Spotify cannot be asked. Counts from the first time it is said. */
    fun away() { if (away == null) away = now() }

    /** It can again. True after a hole long enough for things to have changed: nothing counts as read any more. */
    fun back(): Boolean {
        val since = away ?: return false
        away = null
        if (now() - since < SHORT_HOLE_MS) return false
        read.clear()
        return true
    }

    fun arrived(part: Part) { read += part }
    fun reading(part: Part) { read -= part }
    fun has(part: Part): Boolean = part in read

    /** Another account. */
    fun forget() { read.clear(); away = null }

    internal companion object {
        /** «A few seconds», with room for the engine to notice and come back. */
        const val SHORT_HOLE_MS = 60_000L
    }
}
