// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.offline

import dev.lelonio.square.SquareApplication
import dev.lelonio.square.testing.OldDownloads
import dev.lelonio.square.wear.WearLibrarySource
import dev.pampa.fluidify.wear.protocol.ContextPage
import dev.pampa.fluidify.wear.protocol.logic.songsAfterReading
import kotlinx.coroutines.runBlocking

/**
 * A watch that keeps [list], asking the real phone side: two hundred at a time, and with what it is left with in [has].
 *
 * @param before3 with 2.0.1's `CompleteTrackList.read` and `setTracks`, as they are at its tag; the beta's are the same.
 */
internal class WristWatch(private val app: SquareApplication, private val old: OldDownloads, private val before3: Boolean,
    private val list: String, var has: List<Int>) {
    /** A watch goes through its lists at night: each [refresh] is a day after the one before. */
    private var now = System.currentTimeMillis()
    private val phoneSide = WearLibrarySource(app, app.accountLocalData, stillEmpty = { has.isEmpty() }, clock = { now }, songsIn = { app.spotifyBackend.songsIn(it) })

    /** What happens on the phone while the watch waits for the next page. */
    var between: () -> Unit = {}

    /** Somebody opens the same list on the watch, to see it. */
    fun open() = runBlocking { phoneSide.context(app.accountLocalData.capture()!!, list, 0, 100) }

    private suspend fun page(offset: Int): ContextPage? =
        runCatching { if (offset > 0) between(); phoneSide.context(app.accountLocalData.capture()!!, list, offset, 200) }.getOrNull()

    fun refresh() = runBlocking {
        now += 24 * 60 * 60_000L
        val read = mutableListOf<String>()
        val had = has.map(old::uri)
        var offset = 0
        var total: Int? = null
        var whole = true
        while (true) {
            val page = page(offset) ?: return@runBlocking
            if (page.unavailableReason != null) return@runBlocking
            val count = if (before3) page.total else page.rows!!
            if (count < 0 || count > 2_000 || (total != null && count != total)) return@runBlocking
            total = count
            whole = whole && page.whole
            // 3.0's does not ask for a song it does not have and that came with no name.
            read += page.tracks.filter { before3 || it.title.isNotBlank() || it.uri in had }.map { it.uri }
            offset += page.tracks.size
            if (offset == total) break
            if (page.tracks.isEmpty() || offset > total) return@runBlocking
        }
        has = (if (before3) read else songsAfterReading(had, read, whole)).map { it.takeLast(3).toInt() }
    }
}
