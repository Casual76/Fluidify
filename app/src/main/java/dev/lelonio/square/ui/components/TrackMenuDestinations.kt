package dev.lelonio.square.ui.components

import dev.lelonio.square.data.CatalogArtist
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack

/**
 * Where a song's menu can take you (L1, from Square 067fe5d5 and 25b4f31b).
 *
 * The record the song is on, and each credited artist with a page of their own.
 * A Spotify song that came without the album's address can still offer the
 * album: the catalogue is asked when the row is pressed ([lookUpAlbum]). A song
 * from the phone's own files, or a row with nowhere to go, offers nothing, so
 * the menu never shows an action that can only fail.
 */
internal data class TrackMenuDestinations(
    val album: CatalogPlaylist?,
    val lookUpAlbum: Boolean,
    val artists: List<CatalogArtist>,
) {
    val offersAlbum: Boolean get() = album != null || lookUpAlbum
}

internal fun trackMenuDestinations(track: CatalogTrack): TrackMenuDestinations {
    val spotifyTrack = track.uri.startsWith("spotify:track:")
    val album = track.albumUri
        ?.takeIf { it.startsWith("spotify:album:") }
        ?.let { CatalogPlaylist(uri = it, name = track.album, artworkUrl = track.artworkUrl) }
    val credited = track.artists
        .filter { it.uri?.startsWith("spotify:artist:") == true }
        .distinctBy { it.uri }
    val artists = credited.ifEmpty {
        listOfNotNull(
            track.artistUri?.takeIf { it.startsWith("spotify:artist:") }
                ?.let { CatalogArtist(track.artist.substringBefore(", ").trim(), it) },
        )
    }
    return TrackMenuDestinations(
        album = album,
        lookUpAlbum = album == null && spotifyTrack,
        artists = artists,
    )
}

/**
 * The second line of a song's menu: the artists, and the day the record came
 * out where the source says (L8, Square 0975aabb). [dateLabel] is already
 * written for the listener; empty leaves the line as it was.
 */
internal fun trackMenuSubtitle(artist: String, dateLabel: String): String =
    listOf(artist, dateLabel).filter { it.isNotBlank() }.joinToString(" · ")
