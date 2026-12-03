package dev.lelonio.square.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * The identifiers Spotify's GraphQL gateway wants, kept where they can be
 * changed without an app release.
 *
 * A persisted query is addressed by the sha256 of a query Spotify already
 * knows, and it retires those hashes whenever its web client is rebuilt. Built
 * into the binary, that means the personalised home stops working one day and
 * stays broken until everyone installs a new version, for the sake of a
 * sixty-four character string. So the strings live in a file in this app's own
 * repository, and the binary carries only the last ones known to work.
 *
 * The same goes for the client version the gateway is told about, which ages
 * for the same reason and is fixed the same way.
 *
 * Nothing here is a secret and nothing here is trusted: the file names
 * queries, and a wrong value costs the pages those queries serve — the
 * personalised home, and Liked Songs, which has the Web API to fall back on.
 */
class PathfinderKeys(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
    /**
     * Short timeouts: this runs before the watch's Home and before a playlist is read, and with
     * the default ten seconds a slow or blocked host spent most of the watch's patience on a file
     * that only ever refreshes what is already known.
     */
    private val client = OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_S, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_S, java.util.concurrent.TimeUnit.SECONDS)
        .callTimeout(TIMEOUT_S * 2, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    /** When a read last failed: tried again only after [RETRY_AFTER_FAILURE_MS], not on every request. */
    @Volatile private var failedAt = 0L

    /** The hash for the `home` query, freshest first. */
    val home: String get() = prefs.getString(KEY_HOME, null) ?: DEFAULT_HOME

    /** The same for `getLikedSongs`; see SavedTracks. */
    val likedSongs: String get() = prefs.getString(KEY_LIKED, null) ?: DEFAULT_LIKED

    /** And for `fetchPlaylistContents`; see PlaylistContents. */
    val playlist: String get() = prefs.getString(KEY_PLAYLIST, null) ?: DEFAULT_PLAYLIST

    /** And for `areEntitiesInLibrary`, which answers the heart on a track. */
    val library: String get() = prefs.getString(KEY_LIBRARY, null) ?: DEFAULT_LIBRARY

    /** And for `searchDesktop`, which is what the search box asks. */
    val search: String get() = prefs.getString(KEY_SEARCH, null) ?: DEFAULT_SEARCH

    /**
     * The hash for `queryArtistOverview`: an artist's whole page as the web
     * player reads it — top songs, albums, singles and EPs, the newest release,
     * the playlists built around them, listeners, followers and biography.
     *
     * Once nullable and empty, when it served only the monthly listener count.
     * Since Spotify took the artist's top tracks away from the Web API (March
     * 2026) it is the artist page itself, so it ships with the last value known
     * to work like every other key here. Upstream publishes it in its file
     * (Square `f915b407`); this fork's own file can still override it.
     */
    val artistOverview: String
        get() = prefs.getString(KEY_FORK_ARTIST, null)
            ?: prefs.getString(KEY_ARTIST, null)
            ?: DEFAULT_ARTIST_OVERVIEW

    /** And for `queryArtistDiscography*`, an artist's shelves past their first page. */
    val artistDiscography: String
        get() = prefs.getString(KEY_DISCOGRAPHY, null) ?: DEFAULT_ARTIST_DISCOGRAPHY

    /** And for `libraryV3`, the account's library by kind: followed artists, saved albums. */
    val libraryContents: String
        get() = prefs.getString(KEY_LIBRARY_CONTENTS, null) ?: DEFAULT_LIBRARY_CONTENTS

    /** And for `addToLibrary` / `removeFromLibrary`, one document for both. */
    val libraryEdit: String
        get() = prefs.getString(KEY_LIBRARY_EDIT, null) ?: DEFAULT_LIBRARY_EDIT

    /** And for `followUsers` / `unfollowUsers`: adding a friend. */
    val followUsers: String
        get() = prefs.getString(KEY_FOLLOW_USERS, null) ?: DEFAULT_FOLLOW_USERS

    /** And for `userTopContent`: the account's most played artists and songs, for the home. */
    val userTopContent: String
        get() = prefs.getString(KEY_USER_TOP_CONTENT, null) ?: DEFAULT_USER_TOP_CONTENT

    /** And for `recents`: what the account played lately, on any device, for "Jump back in". */
    val recents: String
        get() = prefs.getString(KEY_RECENTS, null) ?: DEFAULT_RECENTS

    /**
     * And for `browsePage`, one of Spotify's own browse pages; the home's row of
     * new releases reads the new-releases page with it. Upstream's file does not
     * carry it, so this fork's file can, and the binary has the last known one.
     */
    val browsePage: String
        get() = prefs.getString(KEY_BROWSE_PAGE, null) ?: DEFAULT_BROWSE_PAGE

    /** The web client version the gateway is told about. */
    val appVersion: String get() = prefs.getString(KEY_VERSION, null) ?: DEFAULT_VERSION

    /**
     * Reads the file, at most once a day.
     *
     * Failure is silent and cheap: what is already known stays, and that is
     * either yesterday's copy or what shipped in the binary. This runs before
     * the home page is asked for, and the page is drawn either way.
     */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        val last = prefs.getLong(KEY_CHECKED, 0)
        val now = System.currentTimeMillis()
        if (now - last < INTERVAL_MS) return@withContext
        if (now - failedAt < RETRY_AFTER_FAILURE_MS) return@withContext

        runCatching {
            val request = Request.Builder().url(URL).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                val body = JSONObject(response.body?.string().orEmpty())
                val edit = prefs.edit().putLong(KEY_CHECKED, System.currentTimeMillis())
                body.optString("home").takeIf { it.length == HASH_LENGTH }
                    ?.let { edit.putString(KEY_HOME, it) }
                body.optString("likedSongs").takeIf { it.length == HASH_LENGTH }
                    ?.let { edit.putString(KEY_LIKED, it) }
                body.optString("playlist").takeIf { it.length == HASH_LENGTH }
                    ?.let { edit.putString(KEY_PLAYLIST, it) }
                body.optString("library").takeIf { it.length == HASH_LENGTH }
                    ?.let { edit.putString(KEY_LIBRARY, it) }
                body.optString("search").takeIf { it.length == HASH_LENGTH }
                    ?.let { edit.putString(KEY_SEARCH, it) }
                body.optString("artistOverview").takeIf { it.length == HASH_LENGTH }
                    ?.let { edit.putString(KEY_ARTIST, it) }
                body.optString("artistDiscography").takeIf { it.length == HASH_LENGTH }
                    ?.let { edit.putString(KEY_DISCOGRAPHY, it) }
                body.optString("libraryContents").takeIf { it.length == HASH_LENGTH }
                    ?.let { edit.putString(KEY_LIBRARY_CONTENTS, it) }
                body.optString("libraryEdit").takeIf { it.length == HASH_LENGTH }
                    ?.let { edit.putString(KEY_LIBRARY_EDIT, it) }
                body.optString("followUsers").takeIf { it.length == HASH_LENGTH }
                    ?.let { edit.putString(KEY_FOLLOW_USERS, it) }
                body.optString("browsePage").takeIf { it.length == HASH_LENGTH }
                    ?.let { edit.putString(KEY_BROWSE_PAGE, it) }
                body.optString("userTopContent").takeIf { it.length == HASH_LENGTH }
                    ?.let { edit.putString(KEY_USER_TOP_CONTENT, it) }
                body.optString("recents").takeIf { it.length == HASH_LENGTH }
                    ?.let { edit.putString(KEY_RECENTS, it) }
                body.optString("appVersion").takeIf { it.isNotEmpty() }
                    ?.let { edit.putString(KEY_VERSION, it) }
                edit.apply()
            }
        }.onFailure {
            failedAt = System.currentTimeMillis()
            android.util.Log.i(TAG, "keeping the known query hashes: $it")
        }

        // The fork's own file, read after upstream's and never instead of it.
        //
        // Two files rather than one because they answer to different people.
        // Upstream stays the authority on the five hashes this app already had
        // and keeps them fresh for free; this one carries only what upstream
        // does not have. Merged into one, the five would have to be maintained
        // here by hand, one release behind, for the sake of a sixth.
        runCatching {
            val request = Request.Builder().url(FLUIDIFY_URL).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                val body = JSONObject(response.body?.string().orEmpty())
                val edit = prefs.edit()
                // An empty value takes back an override: upstream's hash, or
                // the one in the binary, is then what is asked with again.
                body.optString("artistOverview").let { hash ->
                    if (hash.length == HASH_LENGTH) edit.putString(KEY_FORK_ARTIST, hash)
                    else edit.remove(KEY_FORK_ARTIST)
                }
                body.optString("browsePage").takeIf { it.length == HASH_LENGTH }
                    ?.let { edit.putString(KEY_BROWSE_PAGE, it) }
                edit.apply()
            }
        }.onFailure { android.util.Log.i(TAG, "no fork hashes today: $it") }
    }

    private companion object {
        const val TAG = "PathfinderKeys"
        const val FILE_NAME = "square_pathfinder"
        const val KEY_HOME = "home"
        const val KEY_LIKED = "liked_songs"
        const val KEY_PLAYLIST = "playlist"
        const val KEY_LIBRARY = "library"
        const val KEY_SEARCH = "search"
        const val KEY_VERSION = "app_version"
        /** Upstream's hash. Kept apart from the fork's own so each file can change only its own. */
        const val KEY_ARTIST = "artist_overview_upstream"
        /** The fork's override; the key the empty file used to write, so an old value is still read. */
        const val KEY_FORK_ARTIST = "artist_overview"
        const val KEY_DISCOGRAPHY = "artist_discography"
        const val KEY_LIBRARY_CONTENTS = "library_contents"
        const val KEY_LIBRARY_EDIT = "library_edit"
        const val KEY_FOLLOW_USERS = "follow_users"
        const val KEY_BROWSE_PAGE = "browse_page"
        const val KEY_USER_TOP_CONTENT = "user_top_content"
        const val KEY_RECENTS = "recents"
        const val KEY_CHECKED = "checked_at"

        /** Once a day: these change with Spotify's releases, not with ours. */
        const val INTERVAL_MS = 24 * 60 * 60 * 1000L

        /** After a failed read: an hour, then again. */
        const val RETRY_AFTER_FAILURE_MS = 60 * 60 * 1000L
        const val TIMEOUT_S = 4L

        /** A sha256 in hex, and a way to notice a file that says something else. */
        const val HASH_LENGTH = 64

        /**
         * Deliberately upstream, not this fork. The file holds Spotify's
         * GraphQL hashes, which rot with Spotify's releases and are kept
         * current by Square's author — pointing the fork at its own copy would
         * only mean maintaining the same hashes by hand, one release behind.
         * App updates come from the Pampa Store manifest instead; see Updater.
         */
        const val PATHFINDER_REPO = "Lelonio/Square"

        const val URL =
            "https://raw.githubusercontent.com/$PATHFINDER_REPO/master/pathfinder.json"

        /**
         * The fork's own file, for hashes upstream has no reason to carry, and
         * for overriding one of upstream's when Fluidify needs a different one
         * first. Empty values are a complete state: they leave upstream's.
         */
        const val FLUIDIFY_URL =
            "https://raw.githubusercontent.com/Casual76/Fluidify/master/pathfinder-fluidify.json"

        /** What was true when this version was built; see the note above. */
        const val DEFAULT_HOME =
            "76243c78b0e20ecdbe41b794dec8cbe73f75e585b0a7201b8d2e84578412847a"
        const val DEFAULT_LIKED =
            "c2c53c28f71da143c0753c22dc84d98b315cb4275472ea5a597c29338ae20b23"
        /** Square `b785e156`: the playlist query was rebuilt and the old hash retired. */
        const val DEFAULT_PLAYLIST =
            "8964e8eafb21aa992a7d951d256d83285c04be2105d209262901de70cb97584a"
        const val DEFAULT_LIBRARY =
            "134337999233cc6fdd6b1e6dbf94841409f04a946c5c7b744b09ba0dfe5a85ed"
        const val DEFAULT_SEARCH =
            "db61238974d27839a136c9dc02bfdbe3fab7635f21cf85976ebff9a1ee281345"
        /** The rest from upstream's pathfinder.json at Square 2.12.0. */
        const val DEFAULT_ARTIST_OVERVIEW =
            "eafb1620d783ece118e72fbfede2b0064483e029d3c1aafafa1c2de0e25a89e7"
        const val DEFAULT_ARTIST_DISCOGRAPHY =
            "5e07d323febb57b4a56a42abbf781490e58764aa45feb6e3dc0591564fc56599"
        const val DEFAULT_LIBRARY_CONTENTS =
            "390c78e5b951029bad359785e69b07b536a509c581cbcd0aded5e5067f187455"
        const val DEFAULT_LIBRARY_EDIT =
            "896ebcb47815681340860d121cb5d494e157e2a78d3950385cd54e0393c67148"
        const val DEFAULT_FOLLOW_USERS =
            "c00e0cb6c7766e7230fc256cf4fe07aec63b53d1160a323940fce7b664e95596"
        const val DEFAULT_USER_TOP_CONTENT =
            "61b7353d3625780022dbc63d459eb64cd609e7e5e2a820f9160d65030efe2e15"
        const val DEFAULT_RECENTS =
            "94be830be40f0f3759ef83a4ea6e4dd1bef1f6108f7502c11ee1fa7fb1bb1658"
        /** Compiled into Square 2.12.0 (PathfinderKeys.DEFAULT_BROWSE_PAGE); not in its file. */
        const val DEFAULT_BROWSE_PAGE =
            "f5c4e6d668f5716464a231c1cc8b22c1cbf6ad68b09929fd7de813a30581298b"
        const val DEFAULT_VERSION = "1.2.97.155.g5dd0dcaf-development"
    }
}
