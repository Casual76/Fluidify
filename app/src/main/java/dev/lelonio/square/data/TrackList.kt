// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

/**
 * One song of a list: its address, and the song itself unless it could not be read, or is not to be had here.
 *
 * @param also the same song's other address, where a source gives the copy licensed here in place of the listed one.
 */
data class TrackRow(val uri: String, val track: CatalogTrack?, val also: String? = null,
    /** With no [track] because the name was not read this time, and not because Spotify has none to give. */
    val unread: Boolean = false)

/**
 * The songs of a list as its source gave them, those with no more than an address included: what plays and what is drawn
 * is [tracks]; what a download follows is all of it.
 *
 * [whole] is what lets a download lose a song ([dev.pampa.fluidify.wear.protocol.logic.songsAfterReading]). It takes
 * every page read, as many entries as the source says there are (podcasts and local files counted, though they are no
 * songs), and an address for each. A source that does not say how many there are cannot give one.
 *
 * @param atOnce it came in one answer. One read page after page can change on the way: a song moved to the top while the
 *   second page is asked for is in neither, and the count is right all the same. See [sure].
 */
class TrackList(val rows: List<TrackRow>, val whole: Boolean, val atOnce: Boolean = true) {
    val tracks: List<CatalogTrack> get() = rows.mapNotNull { it.track }

    /** What a page shows of it. [kept]: a song that is on this phone, for one that came with no name. */
    fun shown(kept: (uri: String) -> CatalogTrack?): List<CatalogTrack> = rows.mapNotNull { row ->
        // The date and the listed address it has on the phone are of another list.
        row.track ?: kept(row.uri)?.copy(addedAt = null, listedAs = row.also)
    }

    /** The addresses the list has of the songs that [shown] has nothing to show for. */
    fun leftOut(kept: (uri: String) -> CatalogTrack?): List<String> =
        rows.filter { it.track == null && kept(it.uri) == null }.map { it.also ?: it.uri }

    /** What was read, to be told from another reading. */
    val print: String get() = java.security.MessageDigest.getInstance("SHA-256")
        .digest(rows.joinToString("\n") { it.uri }.toByteArray()).joinToString("") { "%02x".format(it) }

    /**
     * Whether what is not in it can be taken for gone: whole, and in one answer or the same as the reading before
     * ([lastPrint]). One that changed half way is not read the same twice.
     */
    fun sure(lastPrint: String?): Boolean = whole && (atOnce || print == lastPrint)

    companion object {
        /** Songs from a source that cannot say whether there are more. */
        fun some(tracks: List<CatalogTrack>) = TrackList(tracks.map { TrackRow(it.uri, it) }, whole = false)

        /**
         * The songs of a context, whose addresses the engine gives ([asked]) and whose names it then looks up one by
         * one, leaving out in silence those it could not read ([read]). It gives no count to check the addresses
         * against, so it is never whole.
         */
        fun ofContext(asked: List<String>, read: List<CatalogTrack>): TrackList {
            val songs = asked.filter { it.startsWith("spotify:track:") }
            val named = read.associateBy { it.uri }
            val unnamed = songs.filter { it !in named }
            // It may answer for a song under another address. As many as those with no answer, and in order: they are those.
            val others = read.filter { it.uri !in songs.toSet() }
            val same = if (others.size == unnamed.size) unnamed.zip(others).toMap() else emptyMap()
            return TrackList(songs.map { uri ->
                same[uri]?.let { TrackRow(it.uri, it.copy(listedAs = uri), also = uri) } ?: TrackRow(uri, named[uri], unread = uri !in named)
            } + (if (same.isEmpty()) others.map { TrackRow(it.uri, it) } else emptyList()), whole = false)
        }
    }
}
