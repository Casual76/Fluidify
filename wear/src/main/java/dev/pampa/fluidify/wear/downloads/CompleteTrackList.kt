package dev.pampa.fluidify.wear.downloads

import dev.pampa.fluidify.wear.protocol.ContextPage

/** Incomplete or changing pagination must never remove an existing offline track. */
object CompleteTrackList {
    /**
     * @param whole the phone's word that nothing is missing from [tracks]. A phone of before 3.0 does not give it, and can
     *   be wrong with a list of the right length: from one of those the songs only come in.
     */
    class Read(val title: String?, val tracks: List<String>, val whole: Boolean, private val nameless: Set<String> = emptySet()) {
        /** For a list that has [had] on the disk: a song with no more than an address stays, and is not asked for if it is new. */
        fun after(had: List<String>): List<String> = tracks.filter { it !in nameless || it in had }
    }

    suspend fun read(maxTracks: Int, pageSize: Int, fetch: suspend (Int, Int) -> ContextPage?): Read? {
        val tracks = mutableListOf<String>()
        val nameless = mutableSetOf<String>()
        var offset = 0
        var total: Int? = null
        var title: String? = null
        var whole = true
        while (true) {
            val page = fetch(offset, pageSize) ?: return null
            if (page.unavailableReason != null) return null
            val rows = page.rows ?: page.total
            if (rows < 0 || rows > maxTracks || (total != null && rows != total)) return null
            total = rows
            whole = whole && page.whole
            title = title ?: page.title.takeIf { it.isNotEmpty() }
            tracks += page.tracks.map { it.uri }.filter { it.startsWith("spotify:track:") }
            nameless += page.tracks.filter { it.title.isBlank() }.map { it.uri }
            offset += page.tracks.size
            if (offset == total) return Read(title, tracks, whole, nameless)
            if (page.tracks.isEmpty() || offset > total) return null
        }
    }
}
