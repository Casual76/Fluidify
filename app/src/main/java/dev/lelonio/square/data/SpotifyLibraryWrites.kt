package dev.lelonio.square.data

import retrofit2.HttpException

/**
 * Keeping something in the account's library, or letting it go: following an
 * artist or a person, saving an album or a song, keeping a playlist (C2, C3).
 *
 * In March 2026 Spotify took `PUT/DELETE me/following`, `me/albums`,
 * `me/tracks` and `playlists/{id}/followers` away from the applications
 * listeners register, and put `me/library` (by URI) in their place. So the
 * roads, in order:
 *
 * 1. Spotify's own, which need nothing but the engine's session and so work
 *    with librespot alone: the gateway's `addToLibrary` / `removeFromLibrary`
 *    for albums, artists and songs, `followUsers` for people, and the rootlist
 *    for a playlist, which the gateway refuses (Square `314ec10a`, `53e50d63`,
 *    `e7effb36`).
 * 2. The Web API's `me/library`, with whichever credential [writer] mints.
 * 3. The old address, for a credential it still answers (one that is not an
 *    application in development mode). If that fails too, the library's own
 *    refusal is what is reported.
 *
 * Throws when nothing took it. Each road is a separate function so this order
 * can be tested without a network; see SpotifyLibraryWritesTest.
 */
internal class SpotifyLibraryWrites(
    /** The gateway's library edit; true when it took. */
    private val gatewayKeep: suspend (uri: String, keep: Boolean) -> Boolean,
    /** The gateway's follow for people, by username; true when it took. */
    private val gatewayFollowUser: suspend (username: String, follow: Boolean) -> Boolean,
    /** The rootlist, for a playlist; true when it took. */
    private val rootlist: suspend (uri: String, keep: Boolean) -> Boolean,
    /** A Web API client able to write with [scopes]. */
    private val writer: suspend (scopes: String) -> SpotifyApi,
    /**
     * Whether the rootlist already holds this playlist; null when it could not
     * be read. Asked before a playlist is kept or let go, so a second tap, or
     * a tick that was wrong, never adds the playlist to the library twice. The
     * engine checks the same before it writes (native/src/playlists.rs).
     */
    private val rootlistHas: suspend (uri: String) -> Boolean? = { null },
) {

    suspend fun set(uri: String, keep: Boolean) {
        val kind = kindOf(uri) ?: throw IllegalArgumentException("not a Spotify URI: $uri")
        val id = uri.substringAfterLast(':')
        if (kind == "playlist" && rootlistHas(uri) == keep) {
            android.util.Log.i(TAG, "playlist already ${if (keep) "kept" else "gone"}; nothing to change")
            return
        }
        val own = when (kind) {
            "user" -> gatewayFollowUser(id, keep)
            "playlist" -> rootlist(uri, keep)
            else -> gatewayKeep(uri, keep)
        }
        if (own) return
        android.util.Log.i(TAG, "Spotify's own road refused $kind; trying the Web API")

        val api = writer(scopesFor(kind))
        try {
            if (keep) api.saveToLibrary(uri) else api.removeFromLibrary(uri)
        } catch (refused: HttpException) {
            if (refused.code() !in LEGACY_WORTH_TRYING) throw refused
            android.util.Log.i(TAG, "me/library refused $kind (${refused.code()}); trying the old address")
            try {
                legacy(api, kind, id, keep)
            } catch (old: Exception) {
                if (old is kotlinx.coroutines.CancellationException) throw old
                throw refused
            }
        }
    }

    private suspend fun legacy(api: SpotifyApi, kind: String, id: String, keep: Boolean) {
        when (kind) {
            "artist", "user" -> if (keep) api.followArtists(type = kind, ids = id) else api.unfollowArtists(type = kind, ids = id)
            "album" -> if (keep) api.saveAlbums(id) else api.removeAlbums(id)
            "track" -> if (keep) api.saveTracks(id) else api.removeSavedTracks(id)
            "playlist" -> if (keep) api.followPlaylist(id) else api.unfollowPlaylist(id)
            else -> throw IllegalArgumentException("nothing to keep: $kind")
        }
    }

    companion object {
        private const val TAG = "SpotifyLibrary"

        /** What a removed or refused address answers; anything else is a real error to report. */
        private val LEGACY_WORTH_TRYING = setOf(400, 403, 404, 405, 410)

        /**
         * The kind of a plain `spotify:kind:id`, and nothing else: a longer one
         * such as `spotify:user:X:playlist:Y` would otherwise read as "follow
         * the person Y".
         */
        fun kindOf(uri: String): String? = uri.split(':')
            .takeIf { it.size == 3 && it[0] == "spotify" && it[1].isNotEmpty() && it[2].isNotEmpty() }
            ?.get(1)

        fun scopesFor(kind: String): String = when (kind) {
            "playlist" -> PLAYLIST_EDIT_SCOPES
            "artist", "user" -> "user-follow-modify"
            else -> "user-library-modify"
        }
    }
}
