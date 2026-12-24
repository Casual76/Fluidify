// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

/**
 * One song of a list: its address, and the song itself unless it could not be read, or is not to be had here.
 *
 * @param also the same song's other address, where a source gives the copy licensed here in place of the listed one.
 */
data class TrackRow(val uri: String, val track: CatalogTrack?, val also: String? = null)

/**
 * The songs of a list as its source gave them, those with no more than an address included: what plays and what is drawn
 * is [tracks]; what a download follows is all of it.
 *
 * [whole] is what lets a download lose a song ([dev.pampa.fluidify.wear.protocol.logic.songsAfterReading]). It takes
 * every page read, as many entries as the source says there are (podcasts and local files counted, though they are no
 * songs), and an address for each. A source that does not say how many there are cannot give one.
 */
class TrackList(val rows: List<TrackRow>, val whole: Boolean) {
    val tracks: List<CatalogTrack> get() = rows.mapNotNull { it.track }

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
                same[uri]?.let { TrackRow(it.uri, it, also = uri) } ?: TrackRow(uri, named[uri])
            } + (if (same.isEmpty()) others.map { TrackRow(it.uri, it) } else emptyList()), whole = false)
        }
    }
}
