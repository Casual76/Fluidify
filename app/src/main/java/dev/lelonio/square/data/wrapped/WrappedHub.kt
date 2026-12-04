package dev.lelonio.square.data.wrapped

import dev.lelonio.square.data.Catalog
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.HomeShelf
import org.json.JSONObject

/**
 * What sits under the Wrapped chip besides the stories: the account's own Wrapped playlists and
 * Spotify's browse page for the year, as shelves.
 *
 * The browse page is read like Square reads its browse pages (`SpotifyBrowse.kt`, Lelonio,
 * GPL-3.0-or-later; the Wrapped hub from `e5aff719`): forgivingly, a row with nothing Fluidify can
 * open is skipped rather than failed.
 */
object WrappedHub {

    /**
     * Spotify's browse page for the year ("Il 2026 in musica"), as Square found it in
     * December 2026. A page that answers nothing (next year's may have another address) only
     * leaves the hub with the stories and the playlists.
     */
    const val PAGE = "spotify:page:0JQ5DAqbMKFC7do0jUgBzi"

    /** The page's rows; empty when the answer is not a browse page or holds nothing playable. */
    fun parse(json: String): List<HomeShelf> = runCatching {
        val sections = JSONObject(json)
            .getJSONObject("data")
            .getJSONObject("browse")
            .getJSONObject("sections")
            .getJSONArray("items")
        (0 until sections.length()).mapNotNull { index -> shelf(sections.optJSONObject(index) ?: return@mapNotNull null) }
    }.getOrDefault(emptyList())

    private fun shelf(section: JSONObject): HomeShelf? {
        val data = section.optJSONObject("data") ?: return null
        val title = data.optJSONObject("title")?.optString("transformedLabel").orEmpty()
        if (title.isEmpty()) return null
        val items = section.optJSONObject("sectionItems")?.optJSONArray("items") ?: return null
        val entries = (0 until items.length()).mapNotNull { index -> entry(items.optJSONObject(index) ?: return@mapNotNull null) }
            .distinctBy { it.uri }
        return if (entries.isEmpty()) null else HomeShelf(title, entries)
    }

    /**
     * One card of a row: playlists and albums only. A browse page also links to other browse
     * pages, and those are a page Fluidify has no screen for.
     */
    private fun entry(item: JSONObject): CatalogPlaylist? {
        val uri = item.optString("uri")
        if (uri.isEmpty() || uri == Catalog.DJ_URI) return null
        val data = item.optJSONObject("content")?.optJSONObject("data") ?: return null
        return when (data.optString("__typename")) {
            "Playlist" -> CatalogPlaylist(
                uri = uri,
                name = data.optString("name"),
                artworkUrl = largest(data.optJSONObject("images")?.optJSONArray("items")?.optJSONObject(0)),
            )
            "Album" -> CatalogPlaylist(
                uri = uri,
                name = data.optString("name"),
                artworkUrl = largest(data.optJSONObject("coverArt")),
            )
            else -> null
        }?.takeIf { it.name.isNotBlank() }
    }

    /** The largest of the sizes offered, or the only one. */
    private fun largest(holder: JSONObject?): String? {
        val list = holder?.optJSONArray("sources") ?: return null
        var best: String? = null
        var bestWidth = -1
        for (index in 0 until list.length()) {
            val source = list.optJSONObject(index) ?: continue
            val url = source.optString("url").takeIf { it.isNotEmpty() } ?: continue
            val width = source.optInt("width", 0)
            if (best == null || width > bestWidth) {
                best = url
                bestWidth = width
            }
        }
        return best
    }

    /**
     * The account's own Wrapped playlists as tiles, with real names only: the answer's own
     * ([WrappedFeed.Playlist.name]), else the one the app already holds ([known]: the library, the
     * home's rows, the browse page), else a neutral one ([neutralName], given the tile's place
     * from 1) that says what it is without guessing what is in it.
     *
     * The picture is the one the app holds, if any; otherwise the tile draws its own.
     */
    fun ownPlaylists(
        found: List<WrappedFeed.Playlist>,
        known: List<CatalogPlaylist>,
        neutralName: (Int) -> String,
    ): List<CatalogPlaylist> {
        val byUri = known.filter { it.name.isNotBlank() }.associateBy { it.uri }
        return found.distinctBy { it.uri }.mapIndexed { index, playlist ->
            val held = byUri[playlist.uri]
            val name = playlist.name?.takeIf { it.isNotBlank() } ?: held?.name ?: neutralName(index + 1)
            held?.copy(name = name) ?: CatalogPlaylist(uri = playlist.uri, name = name)
        }
    }

    /**
     * The hub's shelves: the account's own playlists first, under [ownTitle], then the browse
     * page's rows without the playlists already shown above them.
     */
    fun shelves(own: List<CatalogPlaylist>, ownTitle: String, browse: List<HomeShelf>): List<HomeShelf> {
        val shown = own.map { it.uri }.toSet()
        val rest = browse.mapNotNull { shelf ->
            shelf.items.filterNot { it.uri in shown }.takeIf { it.isNotEmpty() }?.let { HomeShelf(shelf.title, it) }
        }
        return listOfNotNull(own.takeIf { it.isNotEmpty() }?.let { HomeShelf(ownTitle, it) }) + rest
    }
}
