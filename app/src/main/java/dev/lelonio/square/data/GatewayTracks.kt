package dev.lelonio.square.data

import org.json.JSONObject

/**
 * One track as Spotify's gateway writes it, whatever list it came out of.
 *
 * The library's saved tracks and a playlist's contents are different queries
 * answering different shapes, but the track inside them is the same object with
 * the same fields, so reading it belongs in one place.
 *
 * Forgiving on purpose, like everything else that reads this gateway: an item
 * with a shape nobody recognises is skipped rather than treated as a failure.
 */
internal object GatewayTracks {

    /**
     * Null for anything that is not a playable track: a podcast episode, a
     * local file, something this market has no licensed copy of. Keeping those
     * would put items in the queue that the engine could only skip.
     */
    fun track(data: JSONObject?, addedAt: String?): CatalogTrack? {
        if (data == null) return null
        val uri = data.optString("uri").takeIf { it.startsWith("spotify:track:") } ?: return null
        if (data.optJSONObject("playability")?.optBoolean("playable", true) == false) return null
        // Its address and nothing else: a row with no title, and in a download the title it had would go.
        if (data.optString("name").isBlank()) return null

        val artists = data.optJSONObject("artists")?.optJSONArray("items")
        val credited = buildList {
            for (index in 0 until (artists?.length() ?: 0)) {
                val artist = artists?.optJSONObject(index) ?: continue
                val name = artist.optJSONObject("profile")?.optString("name").orEmpty()
                if (name.isEmpty()) continue
                add(CatalogArtist(name, artist.optString("uri").takeIf { it.isNotEmpty() }))
            }
        }

        val album = data.optJSONObject("albumOfTrack")

        return CatalogTrack(
            uri = uri,
            name = data.optString("name"),
            artist = credited.joinToString(", ") { it.name },
            artistUri = credited.firstOrNull()?.uri,
            artists = credited,
            album = album?.optString("name").orEmpty(),
            // L1: so "Go to album" and the player's title need no lookup.
            albumUri = album?.optString("uri")?.takeIf { it.startsWith("spotify:album:") },
            // L8: the record's day, where this answer carries it.
            releaseDate = gatewayDate(album?.opt("date")),
            // The library calls it `duration` and a playlist calls it
            // `trackDuration`, for the same number.
            durationMs = (data.optJSONObject("duration") ?: data.optJSONObject("trackDuration"))
                ?.optLong("totalMilliseconds") ?: 0L,
            explicit = data.optJSONObject("contentRating")?.optString("label") == "EXPLICIT",
            artworkUrl = cover(album),
            addedAt = addedAt,
        )
    }

    /**
     * One entry of a list, [wrapper] being what holds the song: with its address even when there is no song to give, for
     * one that is not played in this country, or that came with no data. Null for what is no song, a podcast or a local
     * file. [NAMELESS] when there is no telling what it is.
     */
    fun row(wrapper: JSONObject?, addedAt: String?): TrackRow? {
        val data = wrapper?.optJSONObject("data")
        val address = listOf(data?.optString("uri"), wrapper?.optString("_uri"), wrapper?.optString("uri"), data?.optString("_uri"))
            .firstOrNull { !it.isNullOrEmpty() }
        // The song's own address can be the one of the copy licensed here: the entry's is what the list has.
        val entry = listOf(wrapper?.optString("_uri"), wrapper?.optString("uri"))
            .firstOrNull { it != null && it != address && it.startsWith("spotify:track:") }
        val kind = wrapper?.optString("__typename").orEmpty() + data?.optString("__typename").orEmpty()
        return when {
            address != null -> if (address.startsWith("spotify:track:")) TrackRow(address, track(data, addedAt)?.copy(listedAs = entry), also = entry) else null
            OTHER_KINDS.any { it in kind } -> null
            else -> NAMELESS
        }
    }

    val NAMELESS = TrackRow("", null)
    private val OTHER_KINDS = listOf("Episode", "Chapter", "Local")

    /**
     * The middle cover, or whatever there is.
     *
     * Three sizes come back, in no particular order. A row shows a thumbnail,
     * so this takes the 300px one when it is there rather than the first named.
     */
    private fun cover(album: JSONObject?): String? {
        val sources = album?.optJSONObject("coverArt")?.optJSONArray("sources") ?: return null
        var fallback: String? = null
        for (index in 0 until sources.length()) {
            val source = sources.optJSONObject(index) ?: continue
            val url = source.optString("url").takeIf { it.isNotEmpty() } ?: continue
            if (source.optInt("width") == PREFERRED_COVER) return url
            if (fallback == null) fallback = url
        }
        return fallback
    }

    /** What the rows are drawn at; see [cover]. */
    private const val PREFERRED_COVER = 300
}

/**
 * A page of a list read from the gateway.
 *
 * @param nextOffset where the next page starts, or null when this was the last.
 * @param total how many the list says it holds, songs or not; null when it does not say.
 * @param rows the songs, those that came with no more than an address included.
 * @param entries how many entries came, songs or not.
 * @param nameless how many of them came without even an address.
 * @param offset where the answer says it starts, when it does.
 */
data class GatewayPage(
    val tracks: List<CatalogTrack>,
    val nextOffset: Int?,
    val total: Int?,
    val rows: List<TrackRow> = tracks.map { TrackRow(it.uri, it) },
    val entries: Int = rows.size,
    val nameless: Int = 0,
    val offset: Int? = null,
) {
    companion object {
        /** [read]: each entry of the page as [GatewayTracks.row] gives it. */
        internal fun of(read: List<TrackRow?>, nextOffset: Int?, total: Int?, offset: Int?): GatewayPage {
            val rows = read.filter { it != null && it !== GatewayTracks.NAMELESS }.filterNotNull()
            return GatewayPage(rows.mapNotNull { it.track }, nextOffset, total, rows, read.size,
                read.count { it === GatewayTracks.NAMELESS }, offset)
        }
    }
}

/**
 * A gateway date as the app writes dates: `"1985"`, `"1985-03"` or
 * `"1985-03-08"`, never more precise than the answer says it is (L8).
 *
 * The gateway writes `{"isoString": …}`, `{"year": …, "month": …, "day": …}`,
 * either with a `precision` of `YEAR`, `MONTH` or `DAY`, or a bare string. An
 * ISO string is always a whole day, even for a record known only by its year,
 * so the precision decides how much of it is true.
 */
internal fun gatewayDate(value: Any?): String {
    val full = when (value) {
        is JSONObject -> value.optString("isoString").takeIf { it.length >= 4 }?.take(10)
            ?: value.optInt("year").takeIf { it > 0 }?.let { year ->
                val month = value.optInt("month").takeIf { it in 1..12 }
                val day = value.optInt("day").takeIf { it in 1..31 }
                when {
                    month != null && day != null -> String.format(java.util.Locale.ROOT, "%04d-%02d-%02d", year, month, day)
                    month != null -> String.format(java.util.Locale.ROOT, "%04d-%02d", year, month)
                    else -> String.format(java.util.Locale.ROOT, "%04d", year)
                }
            }
            ?: ""
        is String -> value.takeIf { it.length >= 4 && it.take(4).all(Char::isDigit) }?.take(10).orEmpty()
        else -> ""
    }
    return when ((value as? JSONObject)?.optString("precision")?.uppercase()) {
        "YEAR" -> full.take(4)
        "MONTH" -> full.take(7)
        else -> full
    }
}
