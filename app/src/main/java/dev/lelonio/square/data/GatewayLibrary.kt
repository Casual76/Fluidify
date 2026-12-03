package dev.lelonio.square.data

import org.json.JSONObject

/**
 * The account's library as the gateway's `libraryV3` lists it, one kind at a
 * time: the artists it follows, the albums it saved.
 *
 * The Web API still lists both, but only to the application a listener
 * registers, and against that application's quota; this answers anyone signed
 * in. Forgiving in the same way [PlaylistContents] is: a row of another kind,
 * or one that would not resolve, is left out rather than failing the page.
 *
 * Square `314ec10a` (followed artists), `53e50d63` (saved albums).
 */
object GatewayLibrary {

    /**
     * One page: what was read from it, how many rows it had (of any kind, so
     * the caller knows when to stop), and how many the library holds in all.
     */
    data class Page<T>(val items: List<T>, val rows: Int, val total: Int)

    fun parseArtists(json: String): Page<SearchItem>? = parse(json) { data ->
        if (data.optString("__typename") != "Artist") return@parse null
        val uri = data.optString("uri").takeIf { it.startsWith("spotify:artist:") } ?: return@parse null
        SearchItem(
            uri = uri,
            title = data.optJSONObject("profile")?.optString("name").orEmpty(),
            subtitle = "",
            artworkUrl = ArtistOverview.largest(
                data.optJSONObject("visuals")?.optJSONObject("avatarImage")?.optJSONArray("sources"),
            ),
        )
    }

    fun parseAlbums(json: String): Page<CatalogPlaylist>? = parse(json) { data ->
        if (data.optString("__typename") != "Album") return@parse null
        val uri = data.optString("uri").takeIf { it.startsWith("spotify:album:") } ?: return@parse null
        CatalogPlaylist(
            uri = uri,
            name = data.optString("name"),
            artworkUrl = ArtistOverview.largest(data.optJSONObject("coverArt")?.optJSONArray("sources")),
        )
    }

    private fun <T : Any> parse(json: String, read: (JSONObject) -> T?): Page<T>? = runCatching {
        val library = JSONObject(json).getJSONObject("data")
            .getJSONObject("me")
            .getJSONObject("libraryV3")
        if (library.optString("__typename") != "LibraryPage") return null
        val rows = library.optJSONArray("items") ?: org.json.JSONArray()
        val items = (0 until rows.length()).mapNotNull { index ->
            rows.optJSONObject(index)?.optJSONObject("item")?.optJSONObject("data")?.let(read)
        }
        Page(items, rows.length(), library.optInt("totalCount", items.size))
    }.getOrNull()
}

/** What the gateway's answers to a change mean. */
object GatewayAnswers {

    /**
     * `areEntitiesInLibrary`'s answer, one yes or no per thing asked, in order.
     *
     * Null rather than a guess when any entry has no `saved` boolean, or the
     * answer is about a different number of things: a missing answer read as
     * "no" is what put a plus on everything, and null lets the caller ask
     * somewhere else.
     */
    fun libraryLookup(json: String, expected: Int): List<Boolean>? = runCatching {
        val lookup = JSONObject(json).getJSONObject("data").getJSONArray("lookup")
        if (lookup.length() != expected) return null
        (0 until lookup.length()).map { index ->
            lookup.optJSONObject(index)?.optJSONObject("data")?.opt("saved") as? Boolean ?: return null
        }
    }.getOrNull()

    /**
     * Whether a mutation took: an answer with data and no `errors`.
     *
     * The gateway answers 200 to almost everything, a retired hash and a
     * refusal included, and says so in `errors`; an empty or unreadable body
     * is not a yes either.
     */
    fun accepted(json: String): Boolean = runCatching {
        val body = JSONObject(json)
        val errors = body.optJSONArray("errors")
        (errors == null || errors.length() == 0) && body.has("data") && !body.isNull("data")
    }.getOrDefault(false)
}

/**
 * Spotify's own browse pages, as the gateway's `browsePage` answers them.
 *
 * Only what the home's row of new releases needs: the records on the page, in
 * its order, named with their artists. Square reads the same page for its New
 * tab (`SpotifyBrowse`).
 */
object GatewayBrowse {

    /** The new-releases page, by the URI the web player itself links to. */
    const val NEW_RELEASES = "spotify:page:0JQ5DAqbMKFz6FAsUtgAab"

    /** Null when the answer was not a browse page; empty when it had no records. */
    fun releases(json: String): List<SearchItem>? = runCatching {
        val sections = JSONObject(json).getJSONObject("data")
            .getJSONObject("browse")
            .getJSONObject("sections")
            .getJSONArray("items")
        val found = mutableListOf<SearchItem>()
        for (i in 0 until sections.length()) {
            val cards = sections.optJSONObject(i)?.optJSONObject("sectionItems")?.optJSONArray("items") ?: continue
            for (j in 0 until cards.length()) {
                val card = cards.optJSONObject(j) ?: continue
                val data = card.optJSONObject("content")?.optJSONObject("data") ?: continue
                if (data.optString("__typename") != "Album") continue
                val uri = card.optString("uri").ifEmpty { data.optString("uri") }
                    .takeIf { it.startsWith("spotify:album:") } ?: continue
                val artists = data.optJSONObject("artists")?.optJSONArray("items")
                val by = (0 until (artists?.length() ?: 0)).mapNotNull { k ->
                    artists?.optJSONObject(k)?.optJSONObject("profile")?.optString("name")?.takeIf { it.isNotEmpty() }
                }.joinToString(", ")
                found += SearchItem(
                    uri = uri,
                    title = data.optString("name"),
                    subtitle = by,
                    artworkUrl = ArtistOverview.largest(data.optJSONObject("coverArt")?.optJSONArray("sources")),
                )
            }
        }
        found.distinctBy { it.uri }
    }.getOrNull()
}
