package dev.lelonio.square.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * The account's own listening as the gateway answers it, for the home: its
 * most played artists and songs (`userTopContent`) and what it played lately
 * (`recents`). The Web API has the same, but only for the application a
 * listener registers; this answers anyone signed in. Shapes read as Square
 * 2.12 reads them (`53e50d63`), forgivingly: a row of another kind is skipped.
 */
object GatewayProfile {

    /** One answer of `userTopContent`: the artists and the songs. */
    data class TopContent(val artists: List<SearchItem>, val tracks: List<CatalogTrack>)

    /** Null when the answer was not the account's profile (a retired hash, a refusal). */
    fun parseTopContent(json: String): TopContent? = runCatching {
        val profile = JSONObject(json).getJSONObject("data").getJSONObject("me").getJSONObject("profile")
        val artistItems = profile.optJSONObject("topArtists")?.optJSONArray("items") ?: JSONArray()
        val artists = (0 until artistItems.length()).mapNotNull { i ->
            val data = artistItems.optJSONObject(i)?.optJSONObject("data") ?: return@mapNotNull null
            if (data.optString("__typename") != "Artist") return@mapNotNull null
            val uri = data.optString("uri").takeIf { it.startsWith("spotify:artist:") } ?: return@mapNotNull null
            val name = data.optJSONObject("profile")?.optString("name").orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            SearchItem(
                uri = uri,
                title = name,
                subtitle = "",
                artworkUrl = ArtistOverview.largest(
                    data.optJSONObject("visuals")?.optJSONObject("avatarImage")?.optJSONArray("sources"),
                ),
            )
        }.distinctBy { it.uri }
        val trackItems = profile.optJSONObject("topTracks")?.optJSONArray("items") ?: JSONArray()
        val tracks = (0 until trackItems.length()).mapNotNull { i ->
            GatewayTracks.track(trackItems.optJSONObject(i)?.optJSONObject("data"), null)
        }.distinctBy { it.uri }
        TopContent(artists, tracks)
    }.getOrNull()

    /**
     * The recent list, newest first: albums, playlists and artists, named, with
     * their artists run together as the subtitle when the answer gives them.
     * Null when the answer was not the list.
     */
    fun parseRecents(json: String): List<SearchItem>? = runCatching {
        val list = JSONObject(json).getJSONObject("data").getJSONArray("lists").getJSONObject(0)
        if (list.optString("__typename") != "List") return null
        val items = list.getJSONObject("items").getJSONArray("items")
        (0 until items.length()).mapNotNull { i ->
            val entity = items.optJSONObject(i)?.optJSONObject("entity") ?: return@mapNotNull null
            val uri = entity.optString("_uri").takeIf { found -> RECENT_KINDS.any { found.startsWith(it) } }
                ?: return@mapNotNull null
            val identity = entity.optJSONObject("data")?.optJSONObject("identityTrait")
            val name = identity?.optString("name").orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            val contributors = identity?.optJSONArray("contributors")
            val by = (0 until (contributors?.length() ?: 0)).mapNotNull { k ->
                contributors?.optJSONObject(k)?.optString("name")?.takeIf { it.isNotEmpty() }
            }.joinToString(", ")
            SearchItem(
                uri = uri,
                title = name,
                subtitle = by,
                artworkUrl = widestImage(entity.optJSONObject("data")?.optJSONObject("visualIdentityTrait")),
            )
        }.distinctBy { it.uri }
    }.getOrNull()

    /** The kinds of the recent list the home can open. */
    private val RECENT_KINDS = listOf("spotify:album:", "spotify:playlist:", "spotify:artist:")

    /** The widest picture anywhere under [node], by its "url" and "width"/"maxWidth". */
    private fun widestImage(node: Any?): String? {
        var best: String? = null
        var bestWidth = -1
        fun walk(value: Any?) {
            when (value) {
                is JSONObject -> {
                    val url = value.optString("url")
                    if (url.startsWith("https://")) {
                        val width = maxOf(value.optInt("maxWidth"), value.optInt("width"))
                        if (width > bestWidth) {
                            best = url
                            bestWidth = width
                        }
                    }
                    value.keys().forEach { walk(value.opt(it)) }
                }
                is JSONArray -> for (i in 0 until value.length()) walk(value.opt(i))
            }
        }
        walk(node)
        return best
    }
}
