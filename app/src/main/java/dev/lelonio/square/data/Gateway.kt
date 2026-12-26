package dev.lelonio.square.data

import dev.lelonio.square.nativecore.NativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive

/**
 * Track lists read from Spotify's own GraphQL gateway.
 *
 * The endpoint the web player uses, and the reason to prefer it: the Web API
 * meters every request against an application the listener has to register for
 * themselves, and the access point answers a context with URIs that then cost
 * a round trip each to turn into names. This answers with whole tracks, two
 * hundred at a time, for anyone who is logged in.
 *
 * What it asks in return is that nothing here be relied on. A persisted query
 * is addressed by the hash of a query Spotify already knows, and those are
 * retired whenever its web client is rebuilt, so every read here can come back
 * with nothing and every caller has to have somewhere else to go. See
 * [PathfinderKeys] for how the hashes are kept current, and
 * native/src/pathfinder.rs for the request itself.
 */
class Gateway(private val keys: PathfinderKeys) {

    /** One page of the account's saved tracks; see [SavedTracks]. */
    suspend fun savedTracks(offset: Int): GatewayPage? = SavedTracks.parse(
        query(
            operation = "getLikedSongs",
            hash = keys.likedSongs,
            variables = """{"offset":$offset,"limit":$PAGE}""",
        ),
    )

    /**
     * How many people listened to this artist in the last month, or null.
     *
     * Read from the same page as everything else about the artist
     * ([artistOverview]); null when the gateway will not answer, when Spotify
     * has retired the hash, or when the artist has no figure. The caller shows
     * nothing then, which is why none of them is logged as a failure.
     */
    suspend fun monthlyListeners(artistUri: String): Int? =
        artistOverview(artistUri)?.let { ArtistOverview.parse(it)?.monthlyListeners }

    /**
     * An artist's whole page as the web player reads it, as raw JSON: top songs
     * in Spotify's order, albums, singles and EPs, the newest release, the
     * playlists built around them, listeners, followers and biography; see
     * [ArtistOverview.parse].
     *
     * The artist page's first road since Spotify took `artists/{id}/top-tracks`
     * away from the applications listeners register (March 2026). It answers
     * anyone signed in, through the engine's own session, so it works with
     * librespot alone. Null when the gateway will not answer.
     *
     * Square `f915b407`, `53e50d63`.
     */
    suspend fun artistOverview(artistUri: String): String? {
        if (!artistUri.startsWith("spotify:artist:")) return null
        if (SpotifyNetworkPolicy.manual.value) return null
        keys.refresh()
        // The web player's own variables. Its locale is a path segment, which
        // English does without.
        val language = java.util.Locale.getDefault().language
        val locale = if (language == "en" || language.isEmpty()) "" else "intl-$language"
        return runCatching {
            query(
                operation = "queryArtistOverview",
                hash = keys.artistOverview,
                variables = """{"uri":"$artistUri","locale":"$locale","preReleaseV2":true,""" +
                    """"includeMusicVideoPreviews":false}""",
            )
        }
            .onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                android.util.Log.i(TAG, "artist page unavailable: ${it.message}")
            }
            .getOrNull()
    }

    /**
     * One page of an artist's discography, newest first: [shelf] is "Albums",
     * "Singles" or "Compilations", as the web player's own shelves are asked.
     * The raw answer, or null when the gateway will not give it; see
     * [ArtistOverview.parseDiscography].
     */
    suspend fun artistDiscography(artistUri: String, shelf: String, offset: Int, limit: Int): String? {
        if (SpotifyNetworkPolicy.manual.value) return null
        keys.refresh()
        return runCatching {
            query(
                operation = "queryArtistDiscography$shelf",
                hash = keys.artistDiscography,
                variables = """{"uri":"$artistUri","offset":$offset,"limit":$limit,"order":"DATE_DESC"}""",
            )
        }
            .onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                android.util.Log.i(TAG, "discography unavailable: ${it.message}")
            }
            .getOrNull()
    }

    /**
     * How many songs the album at [albumUri] has, as its artist's discography says: not from the album's own list, which
     * says no number. Null when it is not found there (another edition of a record, a record of many artists).
     */
    suspend fun albumSize(albumUri: String, artistUri: String): Int? {
        for (shelf in listOf("Albums", "Singles", "Compilations")) {
            val answer = artistDiscography(artistUri, shelf, 0, DISCOGRAPHY_PAGE) ?: return null
            val (albums, _) = ArtistOverview.parseDiscography(answer, shelf.lowercase(java.util.Locale.ROOT)) ?: continue
            albums.firstOrNull { it.uri == albumUri }?.let { return it.trackCount.takeIf { count -> count > 0 } }
        }
        return null
    }

    /**
     * Puts [uris] in the account's library, or takes them out: albums, artists
     * (which is following them) and songs, as the web player keeps them. True
     * when the gateway took it.
     *
     * Not playlists: the gateway refuses them, and Spotify's own clients keep a
     * playlist in the rootlist instead (NativeBridge.setInRootlist).
     *
     * [admission] is whoever asked ([onlyFor]), looked at again as the change
     * leaves, which then goes with the engine's session of that moment and no
     * other: the keys are read first, and with a bad network that is time
     * enough for another account to have signed in.
     *
     * Square `53e50d63`.
     */
    suspend fun setInLibrary(uris: List<String>, keep: Boolean, admission: ((() -> Unit) -> Unit)? = null): Boolean {
        if (uris.isEmpty()) return true
        if (SpotifyNetworkPolicy.manual.value) return false
        keys.refresh()
        val list = uris.joinToString(",") { org.json.JSONObject.quote(it) }
        return runCatching {
            val answer = query(
                operation = if (keep) "addToLibrary" else "removeFromLibrary",
                hash = keys.libraryEdit,
                variables = if (keep) {
                    """{"libraryItemUris":[$list],"interactionId":null}"""
                } else {
                    """{"libraryItemUris":[$list]}"""
                },
                admission = admission,
            )
            GatewayAnswers.accepted(answer)
        }
            .onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                android.util.Log.i(TAG, "library edit refused: ${it.message}")
            }
            .getOrDefault(false)
    }

    /** Follows or unfollows people by username, as the web player does; true when it took. [admission] as in [setInLibrary]. */
    suspend fun followUsers(usernames: List<String>, follow: Boolean, admission: ((() -> Unit) -> Unit)? = null): Boolean {
        if (usernames.isEmpty()) return true
        if (SpotifyNetworkPolicy.manual.value) return false
        keys.refresh()
        val list = usernames.joinToString(",") { org.json.JSONObject.quote(it) }
        return runCatching {
            GatewayAnswers.accepted(
                query(
                    operation = if (follow) "followUsers" else "unfollowUsers",
                    hash = keys.followUsers,
                    variables = """{"usernames":[$list]}""",
                    admission = admission,
                ),
            )
        }
            .onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                android.util.Log.i(TAG, "follow refused: ${it.message}")
            }
            .getOrDefault(false)
    }

    /**
     * The artists the account follows, all of them, as the web player's
     * "Artists" chip reads them from the library. Null when the gateway will
     * not answer, and the caller goes to the Web API then. Square `314ec10a`.
     */
    suspend fun followedArtists(most: Int = LIBRARY_MAX, cut: () -> Unit = {}): List<SearchItem>? =
        libraryPages("Artists", most, cut, GatewayLibrary::parseArtists)

    /** The albums the account has saved, all of them; the same way as [followedArtists]. */
    suspend fun savedAlbums(most: Int = LIBRARY_MAX, cut: () -> Unit = {}): List<CatalogPlaylist>? =
        libraryPages("Albums", most, cut, GatewayLibrary::parseAlbums)

    private suspend fun <T : Any> libraryPages(
        filter: String,
        most: Int,
        cut: () -> Unit,
        parse: (String) -> GatewayLibrary.Page<T>?,
    ): List<T>? {
        if (SpotifyNetworkPolicy.manual.value) return null
        keys.refresh()
        return gatherLibrary(LIBRARY_PAGE, most, cut) { offset ->
            runCatching {
                query(
                    operation = "libraryV3",
                    hash = keys.libraryContents,
                    variables = """{"filters":["$filter"],"order":null,"textFilter":"",""" +
                        """"features":["LIKED_SONGS","YOUR_EPISODES_V2","PRERELEASES","PRERELEASES_V2","CLIPS","EVENTS"],""" +
                        """"limit":$LIBRARY_PAGE,"offset":$offset,"flatten":false,"expandedFolders":[],""" +
                        """"folderUri":null,"includeFoldersWhenFlattening":true}""",
                )
            }
                .onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    android.util.Log.i(TAG, "library $filter unavailable: ${it.message}")
                }
                .getOrNull()?.let(parse)
        }
    }

    /**
     * The account's most played artists and songs over [timeRange]
     * ("SHORT_TERM", about a month; "LONG_TERM", years), as its profile page
     * shows them, raw; see [GatewayProfile.parseTopContent]. The home reads
     * them here without an application of the listener's own (Square
     * `53e50d63`). Null when the gateway will not answer.
     */
    suspend fun topContent(timeRange: String, artists: Int, tracks: Int): String? {
        if (SpotifyNetworkPolicy.manual.value) return null
        keys.refresh()
        return runCatching {
            query(
                operation = "userTopContent",
                hash = keys.userTopContent,
                variables = """{"includeTopArtists":${artists > 0},""" +
                    """"topArtistsInput":{"offset":0,"limit":${artists.coerceAtLeast(1)},"sortBy":"AFFINITY","timeRange":"$timeRange"},""" +
                    """"includeTopTracks":${tracks > 0},""" +
                    """"topTracksInput":{"offset":0,"limit":${tracks.coerceAtLeast(1)},"sortBy":"AFFINITY","timeRange":"$timeRange"}}""",
            )
        }
            .onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                android.util.Log.i(TAG, "top content unavailable: ${it.message}")
            }
            .getOrNull()
    }

    /**
     * What the account played lately, on any device, as the web player's
     * "Recents" list has it, raw; see [GatewayProfile.parseRecents]. Null when
     * the gateway will not answer.
     */
    suspend fun recents(limit: Int): String? {
        if (SpotifyNetworkPolicy.manual.value) return null
        keys.refresh()
        return runCatching {
            query(
                operation = "recents",
                hash = keys.recents,
                variables = """{"uris":["spotify:list:recents:page"],"offset":0,"limit":$limit}""",
            )
        }
            .onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                android.util.Log.i(TAG, "recents unavailable: ${it.message}")
            }
            .getOrNull()
    }

    /**
     * One of Spotify's own browse pages, as raw JSON; [uri] names the page (see
     * [GatewayBrowse.NEW_RELEASES]). Null when the gateway will not answer.
     *
     * The home's row of new releases reads it since Spotify took
     * `browse/new-releases` away from the applications listeners register.
     * Square reads the same page for its New tab.
     */
    suspend fun browsePage(uri: String): String? {
        if (SpotifyNetworkPolicy.manual.value) return null
        keys.refresh()
        return runCatching {
            query(
                operation = "browsePage",
                hash = keys.browsePage,
                // Exactly the shape the web player sends; see the note on search.
                variables = """{"pagePagination":{"offset":0,"limit":$BROWSE_SECTIONS},""" +
                    """"sectionPagination":{"offset":0,"limit":$BROWSE_ITEMS},""" +
                    """"uri":"$uri","browseEndUserIntegration":"INTEGRATION_WEB_PLAYER",""" +
                    """"includeEpisodeContentRatingsV2":true}""",
            )
        }
            .onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                android.util.Log.i(TAG, "browse page unavailable: ${it.message}")
            }
            .getOrNull()
    }

    /** One page of a playlist; see [PlaylistContents]. */
    suspend fun playlistTracks(uri: String, offset: Int): GatewayPage? = PlaylistContents.parse(
        query(
            operation = "fetchPlaylistContents",
            hash = keys.playlist,
            variables = """{"uri":"$uri","offset":$offset,"limit":$PAGE,""" +
                """"includeEpisodeContentRatingsV2":true}""",
        ),
    )

    /**
     * Whether each of these is in the account's library, in the order asked.
     *
     * One request for a handful of tracks rather than one request per track,
     * which is the shape that matters here as much as the count: a question
     * asked once a song, all day, is a pattern nothing but a machine makes.
     *
     * Null when the gateway will not answer, when it answers about a
     * different number of things than it was asked about, or when any of its
     * answers is not a plain yes or no; see [GatewayAnswers.libraryLookup].
     *
     * Not for playlists: this does not look in the rootlist, where a kept
     * playlist is, and says no for every one (Square `f915b407`).
     */
    suspend fun inLibrary(uris: List<String>): List<Boolean>? {
        if (uris.isEmpty()) return emptyList()
        if (SpotifyNetworkPolicy.manual.value) return null
        keys.refresh()
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        return runCatching {
            val raw = query(
                operation = "areEntitiesInLibrary",
                hash = keys.library,
                variables = """{"uris":[${uris.joinToString(",") { "\"$it\"" }}]}""",
            )
            GatewayAnswers.libraryLookup(raw, uris.size)
        }
            .onFailure { android.util.Log.i(TAG, "library lookup unavailable: ${it.message}") }
            .getOrNull()
    }

    /**
     * Everything the search box asks for, in one query.
     *
     * The reason to ask here rather than the Web API is not the quota this
     * time: Spotify's own search reads the words as a listener would, so a line
     * of a song finds the song. "Is this the real life" answers with Bohemian
     * Rhapsody, which no amount of matching titles and artist names will ever
     * do. It also means a search works for anyone signed in, with no registered
     * application of their own.
     *
     * Null when the gateway will not answer, and the Web API is where the
     * caller goes then; see SpotifyBackend.
     */
    suspend fun search(term: String, offset: Int = 0): String? = try {
        searchOrThrow(term, offset)
    } catch (error: Throwable) {
        if (error is kotlinx.coroutines.CancellationException) throw error
        android.util.Log.i(TAG, "gateway search unavailable: ${error.message}")
        null
    }

    /** Search-specific throwing path: callers can retain per-request provenance. */
    suspend fun searchOrThrow(term: String, offset: Int = 0): String? {
        if (term.isBlank()) return null
        SpotifyNetworkPolicy.checkAllowed()
        keys.refresh()
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        val quoted = org.json.JSONObject.quote(term)
        return query(
                operation = "searchDesktop",
                hash = keys.search,
                // Exactly what the web player asks, values included.
                //
                // Not a detail. A query nobody else sends — twenty of every
                // kind, audiobooks turned off, fields left out — is a caller
                // that stands out from every other caller of the same query,
                // and standing out is the one thing this app should never do
                // here. Ten and five is the web player's own page size, so an
                // hour of searching from this app reads like an hour of
                // searching from a browser tab.
                // L10 (Square a08d90bb): the offset is the next page of the
                // same search, as the web player asks for it while scrolling.
                variables = """{"searchTerm":$quoted,"offset":${offset.coerceAtLeast(0)},"limit":$SEARCH_LIMIT,""" +
                    """"numberOfTopResults":$TOP_RESULTS,"includeAudiobooks":true,""" +
                    """"includeArtistHasConcertsField":false,"includePreReleases":true,""" +
                    """"includeLocalConcertsField":false,"includeAlbumPreReleases":false,""" +
                    """"includeAuthors":false,"includeEpisodeContentRatingsV2":false}""",
            )
    }

    /**
     * Reads a list to its end.
     *
     * Null when the first page will not come back, and null part way through
     * as well: what this returns is cached and stamped as the list, so half a
     * playlist would be remembered as all of it.
     *
     * It is [TrackList.whole] when the entries that came are as many as every
     * page says there are, each with its address. A page that says «that is all»
     * before its time, or comes empty, is taken for what it is worth.
     *
     * @param addresses the list's songs by address alone, from somewhere else,
     *   asked only when some came without one. With the same songs in the same
     *   order and as many as there are here, it says which they are.
     * @param onPage called with everything read so far, and whether more is
     *   coming, so a screen can fill in as it arrives.
     */
    suspend fun readAll(
        onPage: ((List<CatalogTrack>, Boolean) -> Unit)? = null,
        addresses: (suspend () -> List<String>)? = null,
        page: suspend (offset: Int) -> GatewayPage?,
    ): TrackList? {
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull() ?: return null
        keys.refresh()
        kotlinx.coroutines.currentCoroutineContext().ensureActive()

        val loaded = mutableListOf<TrackRow>()
        val totals = mutableSetOf<Int?>()
        var entries = 0
        var nameless = 0
        var inPlace = true
        val came = mutableSetOf<List<String>>()
        var pages = 0
        var offset = 0
        while (true) {
            if (runCatching { permit.check() }.isFailure) return null
            val read = runCatching { page(offset) }
                .onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    android.util.Log.i(TAG, "gateway list unavailable: ${it.message}")
                }
                .getOrNull()
                ?: return null

            loaded += read.rows
            totals += read.total
            entries += read.entries
            nameless += read.nameless
            // Liked Songs do not say where a page begins: the same songs again are the same page, given twice.
            val same = !came.add(read.rows.map { it.uri }) && read.rows.isNotEmpty()
            pages++
            inPlace = inPlace && !same && (read.offset ?: offset) == offset
            val next = read.nextOffset
            onPage?.invoke(loaded.mapNotNull { it.track }, next != null)
            // Counted as well as followed: a page naming itself as its own
            // successor would otherwise be read for ever.
            if (next == null || next <= offset) {
                android.util.Log.i(TAG, "gateway list: $entries of ${read.total}, $nameless with no address")
                val all = inPlace && entries > 0 && totals.singleOrNull() == entries
                if (all && nameless > 0 && addresses != null) {
                    named(loaded, nameless, runCatching { addresses() }
                        .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull())?.let { return it }
                }
                return TrackList(loaded, whole = all && nameless == 0, atOnce = pages == 1,
                    inFull = if (all) loaded.size == entries && loaded.all { it.track != null } else null)
            }
            offset = next
        }
    }

    /** Two sources make this one, and the second may be behind the first: it counts as read in more than one answer. */
    private fun named(rows: List<TrackRow>, nameless: Int, addresses: List<String>?): TrackList? {
        val songs = addresses?.filter { it.startsWith("spotify:track:") } ?: return null
        if (songs.size != rows.size + nameless) return null
        // The same songs in the same order, as many times each: what is left over is what came without an address.
        val known = ArrayDeque(rows)
        val all = songs.map { if (known.firstOrNull()?.uri == it) known.removeFirst() else TrackRow(it, null) }
        return if (known.isEmpty()) TrackList(all, whole = true, atOnce = false) else null
    }

    private suspend fun query(operation: String, hash: String, variables: String,
        admission: ((() -> Unit) -> Unit)? = null): String {
        val permit = SpotifyNetworkPolicy.capture()
        return withContext(Dispatchers.IO) {
            permit.dispatchWithAdmission(admission ?: { it() }, requireNativeScope = admission != null) { NativeBridge.gatewayQuery(
                operation,
                hash,
                variables,
                java.util.Locale.getDefault().language,
                keys.appVersion,
            ) }
        }
    }

    private companion object {
        const val TAG = "SquareGateway"

        /**
         * What one request takes.
         *
         * Two hundred whole tracks came back in half a second on a phone, so a
         * collection of two thousand is ten requests. The Web API's own
         * maximum for the same lists is a hundred, and fifty for the library.
         */
        const val PAGE = 200

        /** The records of a shelf looked through for one album: what the artist page asks at a time. */
        const val DISCOGRAPHY_PAGE = 50

        /** What one page of each kind of search result holds, as the web player asks. */
        const val SEARCH_LIMIT = 10

        /** And how many of the best of everything it asks for; see [search]. */
        const val TOP_RESULTS = 5

        /** Library rows a page: the web player's own size for its chips. */
        const val LIBRARY_PAGE = 50

        /** And a ceiling, so a page that keeps answering cannot be read for ever. */
        const val LIBRARY_MAX = 5000

        /** Rows of a browse page, and cards of each, as the web player asks. */
        const val BROWSE_SECTIONS = 10
        const val BROWSE_ITEMS = 10
    }
}

/**
 * The library, [size] rows at a time and no more than [most]: null when a page of it is missing, since half of a
 * library is not the library. [cut] hears that it was not the first: Spotify does answer, and lost one on the way.
 */
internal suspend fun <T : Any> gatherLibrary(
    size: Int,
    most: Int,
    cut: () -> Unit = {},
    read: suspend (offset: Int) -> GatewayLibrary.Page<T>?,
): List<T>? {
    val gathered = mutableListOf<T>()
    var offset = 0
    while (true) {
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        val page = read(offset)
        if (page == null) {
            if (offset > 0) cut()
            return null
        }
        gathered += page.items
        offset += size
        if (page.rows == 0 || offset >= page.total || offset >= most) return gathered
    }
}
