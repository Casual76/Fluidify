package dev.lelonio.square.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * One record on an artist's page, said the way the page says it.
 *
 * Its own type rather than a [SearchItem] because the page's newest-release
 * card leads with the date and counts the songs, and the shelves need to tell a
 * single from an EP; none of that fits in a subtitle line. The screen turns it
 * into a row with its own words (see MainViewModel).
 */
data class ArtistRelease(
    val uri: String,
    val title: String,
    val artworkUrl: String?,
    /** `ALBUM`, `SINGLE`, `EP` or `COMPILATION`, as Spotify files it; empty when it does not say. */
    val type: String,
    /** ISO-8601 as precise as Spotify gives it: a day, a month, or only a year. Empty when unknown. */
    val releaseDate: String,
    val trackCount: Int,
    /** The credited artists, run together; empty when the answer does not name them. */
    val artists: String = "",
) {
    /** The year alone, or 0. */
    val year: Int get() = releaseDate.take(4).toIntOrNull() ?: 0

    /** Spotify files EPs under singles; more than one song is what makes one an EP. */
    val isEp: Boolean get() = type == "EP" || (type == "SINGLE" && trackCount > 1)
}

/**
 * An artist's page as Spotify's own web player reads it, from the gateway's
 * `queryArtistOverview` (see Gateway.artistOverview).
 *
 * Since March 2026 Spotify no longer gives the applications listeners register
 * an artist's top tracks, nor their followers, and files their records without
 * saying which shelf each belongs on; this one answer has all of it, for anyone
 * signed in. Every field is allowed to be missing, so a page built from part of
 * it is still a page.
 *
 * Square `f915b407`, `53e50d63`, `658ba2b4`; rewritten for Fluidify's types.
 */
data class ArtistOverview(
    val uri: String,
    val name: String,
    /** The round portrait. */
    val avatarUrl: String?,
    /** The wide picture above the page, when the artist has one. */
    val headerUrl: String?,
    /** As prose: the anchors Spotify writes into it are taken out, their words kept. */
    val biography: String,
    val followers: Int?,
    val monthlyListeners: Int?,
    /** Whether the account follows them; null when the answer does not say. */
    val following: Boolean?,
    /** In Spotify's order, which is the point of asking here. */
    val topTracks: List<CatalogTrack>,
    val latest: ArtistRelease?,
    val albums: List<ArtistRelease>,
    val albumsTotal: Int,
    /** Singles and EPs together, as Spotify keeps them; see [ArtistRelease.isEp]. */
    val singles: List<ArtistRelease>,
    val singlesTotal: Int,
    val compilations: List<ArtistRelease>,
    val compilationsTotal: Int,
    /** Somebody else's records with them on it. */
    val appearsOn: List<ArtistRelease>,
    /** The playlists Spotify built around them, "This Is" first. */
    val playlists: List<SearchItem>,
    val relatedArtists: List<SearchItem>,
) {
    /** True when there is something to draw a page from. */
    val hasContent: Boolean
        get() = latest != null || topTracks.isNotEmpty() || albums.isNotEmpty() || singles.isNotEmpty() ||
            compilations.isNotEmpty() || appearsOn.isNotEmpty()

    /** Prefer Spotify's featured release. If it is absent, use the newest dated album or single we fetched. */
    internal fun latestOrFromDiscography(
        artistAlbums: List<ArtistRelease>,
        artistSingles: List<ArtistRelease>,
    ): ArtistRelease? = latest ?: (artistAlbums.asSequence() + artistSingles.asSequence())
        .filter { it.year > 0 && it.title.isNotBlank() }
        .maxByOrNull { it.releaseDate }

    companion object {

        /**
         * Null when the answer was not an artist's page: a retired query hash
         * (`PersistedQueryNotFound`), a refusal, or `NotFound`.
         */
        fun parse(json: String): ArtistOverview? = runCatching {
            val artist = JSONObject(json).getJSONObject("data").getJSONObject("artistUnion")
            if (artist.optString("__typename") != "Artist") return null
            val uri = artist.optString("uri")
            val profile = artist.optJSONObject("profile")
            val stats = artist.optJSONObject("stats")
            val visuals = artist.optJSONObject("visuals")
            val discography = artist.optJSONObject("discography")
            val related = artist.optJSONObject("relatedContent")

            ArtistOverview(
                uri = uri,
                name = profile?.optString("name").orEmpty(),
                avatarUrl = largest(visuals?.optJSONObject("avatarImage")?.optJSONArray("sources")),
                headerUrl = largest(visuals?.optJSONObject("headerImage")?.optJSONArray("sources")),
                biography = plainText(
                    profile?.optJSONObject("biography")?.optString("text")
                        ?.takeIf { it != "null" }.orEmpty(),
                ),
                followers = stats?.positiveInt("followers"),
                monthlyListeners = stats?.positiveInt("monthlyListeners"),
                // Only a plain yes or no: `"saved": null` is "not said", not "no".
                following = artist.opt("saved") as? Boolean,
                topTracks = topTracks(discography?.optJSONObject("topTracks")?.optJSONArray("items")),
                latest = discography?.optJSONObject("latest")?.let(::release),
                albums = shelf(discography?.optJSONObject("albums")),
                albumsTotal = discography?.optJSONObject("albums")?.optInt("totalCount") ?: 0,
                singles = shelf(discography?.optJSONObject("singles")),
                singlesTotal = discography?.optJSONObject("singles")?.optInt("totalCount") ?: 0,
                compilations = shelf(discography?.optJSONObject("compilations")),
                compilationsTotal = discography?.optJSONObject("compilations")?.optInt("totalCount") ?: 0,
                appearsOn = shelf(related?.optJSONObject("appearsOn")),
                playlists = playlists(related?.optJSONObject("featuringV2")?.optJSONArray("items")),
                relatedArtists = relatedArtists(related?.optJSONObject("relatedArtists")?.optJSONArray("items")),
            )
        }.getOrNull()

        /**
         * One page of a discography shelf from `queryArtistDiscography*` (see
         * Gateway.artistDiscography), and how many the shelf holds in all.
         * [shelf] is the key in the answer: "albums", "singles", "compilations".
         */
        fun parseDiscography(json: String, shelf: String): Pair<List<ArtistRelease>, Int>? = runCatching {
            val artist = JSONObject(json).getJSONObject("data").getJSONObject("artistUnion")
            if (artist.optString("__typename") != "Artist") return null
            val section = artist.optJSONObject("discography")?.optJSONObject(shelf) ?: return null
            shelf(section) to section.optInt("totalCount")
        }.getOrNull()

        /**
         * The releases of one shelf, newest first, one per record.
         *
         * Spotify groups the editions of one record (a release per market, a
         * deluxe, a reissue) and the web player shows a group as one card: its
         * first release, which is what is read here. Told apart by address, not
         * by title, so two different records with the same name both stay.
         */
        private fun shelf(section: JSONObject?): List<ArtistRelease> {
            val groups = section?.optJSONArray("items") ?: return emptyList()
            val found = mutableListOf<ArtistRelease>()
            for (i in 0 until groups.length()) {
                val group = groups.optJSONObject(i) ?: continue
                // Some rows carry the release directly rather than a group.
                val releases = group.optJSONObject("releases")?.optJSONArray("items")
                val first = if (releases == null) release(group)
                else (0 until releases.length()).firstNotNullOfOrNull { j -> releases.optJSONObject(j)?.let(::release) }
                first?.let { found += it }
            }
            return found
                .distinctBy { it.uri }
                .sortedByDescending { it.releaseDate }
        }

        private fun release(node: JSONObject): ArtistRelease? {
            val uri = node.optString("uri").takeIf { it.startsWith("spotify:album:") } ?: return null
            return ArtistRelease(
                uri = uri,
                title = node.optString("name"),
                artworkUrl = largest(node.optJSONObject("coverArt")?.optJSONArray("sources")),
                type = node.optString("type").uppercase(),
                releaseDate = date(node.opt("date")),
                trackCount = node.optJSONObject("tracks")?.optInt("totalCount") ?: 0,
                artists = names(node.optJSONObject("artists")?.optJSONArray("items")),
            )
        }

        /** `{"isoString": …}`, `{"year": …, "month": …, "day": …}`, or a bare string. */
        private fun date(value: Any?): String = when (value) {
            is JSONObject -> value.optString("isoString").takeIf { it.length >= 4 }?.take(10)
                ?: value.optInt("year").takeIf { it > 0 }?.let { year ->
                    val month = value.optInt("month").takeIf { it in 1..12 }
                    val day = value.optInt("day").takeIf { it in 1..31 }
                    when {
                        // Always Latin digits: these are compared as text to sort.
                        month != null && day != null -> String.format(java.util.Locale.ROOT, "%04d-%02d-%02d", year, month, day)
                        month != null -> String.format(java.util.Locale.ROOT, "%04d-%02d", year, month)
                        else -> String.format(java.util.Locale.ROOT, "%04d", year)
                    }
                }
                ?: ""
            is String -> value.takeIf { it.length >= 4 && it.take(4).all(Char::isDigit) }?.take(10).orEmpty()
            else -> ""
        }

        private fun topTracks(items: JSONArray?): List<CatalogTrack> {
            if (items == null) return emptyList()
            return (0 until items.length()).mapNotNull { i ->
                val track = items.optJSONObject(i)?.optJSONObject("track") ?: return@mapNotNull null
                val uri = track.optString("uri").takeIf { it.startsWith("spotify:track:") }
                    ?: return@mapNotNull null
                // A song Spotify will not play here is listed greyed out on the
                // web; a list to play from is better without it.
                if (track.optJSONObject("playability")?.optBoolean("playable", true) == false) {
                    return@mapNotNull null
                }
                val credited = credits(track.optJSONObject("artists")?.optJSONArray("items"))
                val album = track.optJSONObject("albumOfTrack")
                CatalogTrack(
                    uri = uri,
                    name = track.optString("name"),
                    artist = credited.joinToString(", ") { it.name },
                    artistUri = credited.firstOrNull()?.uri,
                    artists = credited,
                    album = album?.optString("name").orEmpty(),
                    albumUri = album?.optString("uri")?.takeIf { it.startsWith("spotify:album:") },
                    durationMs = track.optJSONObject("duration")?.optLong("totalMilliseconds")
                        ?.takeIf { it > 0 } ?: 0L,
                    explicit = track.optJSONObject("contentRating")?.optString("label") == "EXPLICIT",
                    artworkUrl = largest(album?.optJSONObject("coverArt")?.optJSONArray("sources")),
                )
            }.distinctBy { it.uri }
        }

        private fun credits(items: JSONArray?): List<CatalogArtist> {
            if (items == null) return emptyList()
            return (0 until items.length()).mapNotNull { i ->
                val artist = items.optJSONObject(i) ?: return@mapNotNull null
                val name = artist.optJSONObject("profile")?.optString("name").orEmpty()
                if (name.isEmpty()) return@mapNotNull null
                CatalogArtist(name, artist.optString("uri").takeIf { it.startsWith("spotify:artist:") })
            }
        }

        private fun names(items: JSONArray?): String = credits(items).joinToString(", ") { it.name }

        private fun playlists(items: JSONArray?): List<SearchItem> {
            if (items == null) return emptyList()
            return (0 until items.length()).mapNotNull { i ->
                val data = items.optJSONObject(i)?.optJSONObject("data") ?: return@mapNotNull null
                // The row mixes in what it could not resolve as "GenericError".
                if (data.optString("__typename") != "Playlist") return@mapNotNull null
                val uri = data.optString("uri").takeIf { it.startsWith("spotify:playlist:") }
                    ?: return@mapNotNull null
                val name = data.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                SearchItem(
                    uri = uri,
                    title = name,
                    subtitle = plainText(data.optString("description").takeIf { it != "null" }.orEmpty()),
                    artworkUrl = data.optJSONObject("images")?.optJSONArray("items")
                        ?.optJSONObject(0)?.optJSONArray("sources")?.let(::largest),
                )
            }
                .distinctBy { it.uri }
                // "This Is" first when the row did not already put it there: it
                // is the one everybody means by "the artist's playlist".
                .sortedBy { if (it.title.lowercase().startsWith("this is")) 0 else 1 }
        }

        private fun relatedArtists(items: JSONArray?): List<SearchItem> {
            if (items == null) return emptyList()
            return (0 until items.length()).mapNotNull { i ->
                val other = items.optJSONObject(i) ?: return@mapNotNull null
                val uri = other.optString("uri").takeIf { it.startsWith("spotify:artist:") }
                    ?: return@mapNotNull null
                val name = other.optJSONObject("profile")?.optString("name").orEmpty()
                if (name.isEmpty()) return@mapNotNull null
                SearchItem(
                    uri = uri,
                    title = name,
                    subtitle = "",
                    artworkUrl = largest(other.optJSONObject("visuals")?.optJSONObject("avatarImage")?.optJSONArray("sources")),
                )
            }.distinctBy { it.uri }
        }

        private fun JSONObject.positiveInt(key: String): Int? =
            if (has(key) && !isNull(key)) optLong(key).takeIf { it > 0 }?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt()
            else null

        /**
         * The largest of the prints offered, or the only one.
         *
         * Covers arrive in three sizes of the same picture; the tiles on a
         * phone are drawn on a screen dense enough that the small one blurs.
         */
        internal fun largest(sources: JSONArray?): String? {
            if (sources == null) return null
            var best: String? = null
            var bestWidth = -1
            for (i in 0 until sources.length()) {
                val source = sources.optJSONObject(i) ?: continue
                val url = source.optString("url").takeIf { it.startsWith("https://") } ?: continue
                val width = maxOf(source.optInt("width"), source.optInt("maxWidth"))
                if (width > bestWidth) {
                    best = url
                    bestWidth = width
                }
            }
            return best
        }

        /**
         * A biography or a description as prose rather than a fragment of a
         * web page: Spotify writes them for its own client, with anchors to
         * other artists in them. The words inside the anchors are part of the
         * sentence and stay; the markup around them does not.
         */
        internal fun plainText(raw: String): String {
            if (raw.isEmpty()) return raw
            val text = StringBuilder(raw.length)
            var index = 0
            while (index < raw.length) {
                val char = raw[index]
                val close = if (char == '<') raw.indexOf('>', index) else -1
                if (close < 0) {
                    text.append(char)
                    index++
                } else {
                    index = close + 1
                }
            }
            return ENTITIES.entries
                .fold(text.toString()) { acc, (name, value) -> acc.replace(name, value) }
                .replace(Regex("""[ \t]+"""), " ")
                .replace(Regex("""\n{3,}"""), "\n\n")
                .trim()
        }

        private val ENTITIES = linkedMapOf(
            "&quot;" to "\"",
            "&#39;" to "'",
            "&#x27;" to "'",
            "&apos;" to "'",
            "&nbsp;" to " ",
            "&lt;" to "<",
            "&gt;" to ">",
            // Last, so "&amp;lt;" reads as the text "&lt;" rather than "<".
            "&amp;" to "&",
        )
    }
}
