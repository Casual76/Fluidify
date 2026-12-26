package dev.lelonio.square.data

import dev.lelonio.square.nativecore.NativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * A track as shown in the UI.
 *
 * Deliberately flat and free of Web API shapes: it is produced by the native
 * catalogue, and nothing above this layer should care which transport supplied
 * it.
 */
@Serializable
data class CatalogTrack(
    val uri: String,
    val name: String,
    val artist: String,
    /** The first artist's own uri, when the source gives one; see catalog.rs. */
    val artistUri: String? = null,
    /**
     * Every artist credited, named and addressed.
     *
     * [artist] is these names run together for the places that show one line;
     * this is what makes each of them its own way into the app.
     */
    val artists: List<CatalogArtist> = emptyList(),
    val album: String = "",
    /** The album's own uri, when the source gives one; see catalog.rs. */
    val albumUri: String? = null,
    /**
     * The day the record came out, as precisely as the source knows it: a
     * whole date, a year and month, or only the year (L8, from Square
     * 0975aabb). Empty where the source does not say.
     */
    val releaseDate: String = "",
    val durationMs: Long = 0,
    val explicit: Boolean = false,
    val artworkUrl: String? = null,
    /**
     * When the track was added to the playlist it was read from, ISO-8601.
     *
     * Only the Web API knows this — the access point's context has no such
     * field — so it is null for anything resolved through the fallback path,
     * and sorting by it then leaves the list in playlist order.
     */
    val addedAt: String? = null,
    /**
     * The address the list it was read from has it at, when [uri] is another: Spotify gives the copy licensed here in
     * place of the one that was put in. Of that list alone, like [addedAt].
     */
    val listedAs: String? = null,
) {
    /** What the list calls it: a change to the list has to say this one. */
    val listed: String get() = listedAs ?: uri
}

/**
 * One line of lyrics.
 *
 * @param startTimeMs when the line begins, or null for unsynced lyrics — the
 *   distinction decides whether the view can highlight along with playback.
 */
data class LyricLine(
    val startTimeMs: Long?,
    val text: String,
    /**
     * When each word of this line is sung, where the source says so.
     *
     * Empty for everything that only times whole lines, which is most of what
     * exists: Spotify's own lyrics and LrcLib both stop at the line. See
     * Ttml for the one that does not.
     */
    val words: List<LyricWord> = emptyList(),
    /**
     * The same line in the listener's language, where the source carries it.
     *
     * Only TTML has this, and only for a song worth translating: an Apple
     * document ships the subtitle track a label had made, so it is a real
     * translation rather than a machine's guess, and it is missing far more
     * often than not. Null means the view has nothing to show under the line.
     */
    val translation: String? = null,
)

/** One word, and the moment it belongs to. */
data class LyricWord(val startMs: Long, val endMs: Long, val text: String)

data class Lyrics(val lines: List<LyricLine>, val synced: Boolean)

/**
 * A track's Canvas.
 *
 * @param isVideo false for the handful of canvases that are a still image; those
 *   are shown as a picture rather than handed to a video surface.
 */
data class CanvasClip(val url: String, val isVideo: Boolean)

/**
 * What the player's Info panel says about an artist.
 *
 * Two sources, and neither is optional in practice: the access point serves the
 * portrait and the biography, the Web API serves the follower count and the
 * genres, and no single one of them serves all four. Every field is allowed to
 * be missing, so a page assembled from whichever half answered is still a page.
 */
data class ArtistInfo(
    val uri: String,
    val name: String,
    val imageUrl: String? = null,
    val biography: String = "",
    /** Spotify's own 0..100 score, which is not a listener count; see below. */
    val popularity: Int = 0,
    /**
     * Last month's listeners, when the gateway will say.
     *
     * Null far more often than not, and the page is written for that: see
     * Gateway.monthlyListeners for why this is the one figure here that has no
     * durable source.
     */
    val monthlyListeners: Int? = null,
    val followers: Int = 0,
    val genres: List<String> = emptyList(),
)

/** A playlist owned by the logged-in account. */
@Serializable
data class CatalogPlaylist(
    val uri: String,
    val name: String,
    /** Null when the playlist has no custom cover; the UI draws a tile instead. */
    val artworkUrl: String? = null,
    /** The account that owns it; null when the access point did not say. */
    val owner: String? = null,
    /**
     * Whether this account may add tracks to it: false for a playlist it only follows. Null when
     * unknown; add-to-playlist screens require true before offering a destination.
     */
    @kotlinx.serialization.SerialName("canEdit")
    val editable: Boolean? = null,
)

/** One credited artist: what to write, and where it leads. */
@Serializable
data class CatalogArtist(val name: String, val uri: String? = null)

/**
 * Catalogue reads over the Spotify access point.
 *
 * This exists instead of [SpotifyApi] because `api.spotify.com` meters requests
 * per application, and the client id librespot uses is shared with every other
 * user of it — so the quota runs out regardless of how this app behaves. The
 * access point returns the same data for the logged-in user without that limit.
 *
 * Every call blocks on native code, so all are confined to [Dispatchers.IO].
 */
object Catalog {

    private val json = Json { ignoreUnknownKeys = true }

    internal var nativeRequest: (String, String) -> String = { operation, argument ->
        when (operation) {
            "context" -> NativeBridge.contextTracks(argument)
            "tracks" -> NativeBridge.tracksMetadata(argument)
            "lyrics" -> NativeBridge.lyrics(argument)
            "artist" -> NativeBridge.artist(argument)
            "canvas" -> NativeBridge.canvas(argument)
            "playlists" -> NativeBridge.rootlist()
            "cover" -> NativeBridge.playlistCover(argument)
            "name" -> NativeBridge.playlistName(argument)
            else -> error("Unknown catalogue operation: $operation")
        }
    }

    private suspend fun <T> read(block: (SpotifyNetworkPolicy.Permit?) -> T): T {
        // Capture before scheduling IO; ON then OFF must not revive an old queued read.
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull()
        return withContext(Dispatchers.IO) { block(permit) }
    }

    private fun request(permit: SpotifyNetworkPolicy.Permit?, operation: String, argument: String = ""): String =
        (permit ?: throw SpotifyNetworkPolicy.Offline()).dispatch { nativeRequest(operation, argument) }

    suspend fun username(): String = withContext(Dispatchers.IO) {
        NativeBridge.username()
    }

    /** Track URIs in a playlist, album, or the account's Liked Songs. */
    suspend fun contextTrackUris(contextUri: String): List<String> = read { permit ->
        json.decodeFromString<List<String>>(request(permit, "context", contextUri))
    }

    suspend fun tracks(uris: List<String>): List<CatalogTrack> = read { permit -> tracksNow(uris, permit) }

    suspend fun tracks(uris: List<String>, permit: SpotifyNetworkPolicy.Permit): List<CatalogTrack> =
        withContext(Dispatchers.IO) { tracksNow(uris, permit) }

    private fun tracksNow(uris: List<String>, permit: SpotifyNetworkPolicy.Permit?): List<CatalogTrack> {
        if (uris.isEmpty()) return emptyList()
        val urisJson = json.encodeToString(ListSerializer(String.serializer()), uris)
        return json.decodeFromString<List<CatalogTrack>>(request(permit, "tracks", urisJson))
    }

    /**
     * Lyrics for a track, or null when Spotify has none.
     *
     * Most of the catalogue has no lyrics, so absence is an ordinary answer
     * rather than a failure; the native side already turns a missing-lyrics
     * response into a null instead of an error.
     */
    suspend fun lyrics(trackUri: String): Lyrics? = read { permit ->
        // Kept on the way past for a downloaded track, and read back only when
        // the request cannot be made. See DownloadExtras: online the fresh
        // answer always wins, because lyrics get corrected.
        val raw = runCatching { request(permit, "lyrics", trackUri) }
            .onSuccess { dev.lelonio.square.download.DownloadExtras.rememberLyrics(trackUri, it) }
            .getOrElse {
                dev.lelonio.square.download.DownloadExtras.lyrics(trackUri)
                    ?: return@read null
            }
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: return@read null
        val body = root as? JsonObject ?: return@read null
        val lyrics = body["lyrics"] as? JsonObject ?: return@read null

        // "LINE_SYNCED" means every line carries a timestamp; anything else is
        // a plain block of text.
        val synced = lyrics["syncType"]?.jsonPrimitive?.content == "LINE_SYNCED"

        val lines = (lyrics["lines"] as? JsonArray).orEmpty().mapNotNull { element ->
            val line = element as? JsonObject ?: return@mapNotNull null
            val words = line["words"]?.jsonPrimitive?.content.orEmpty()
            if (words.isBlank()) return@mapNotNull null
            LyricLine(
                startTimeMs = line["startTimeMs"]?.jsonPrimitive?.content?.toLongOrNull()
                    ?.takeIf { synced },
                text = words,
            )
        }

        lines.takeIf { it.isNotEmpty() }?.let { Lyrics(it, synced) }
    }

    /**
     * An artist as the access point describes them.
     *
     * Deliberately not the GraphQL gateway. That one would add the monthly
     * listener count, and would want a persisted-query hash for it that Spotify
     * retires with every rebuild of its web client — the number would arrive for
     * a few weeks and then the whole page would stop, which is a bad trade for
     * one line. What the access point serves is what the player itself reads.
     */
    suspend fun artist(artistUri: String): Result<ArtistInfo> = read { permit ->
        runCatching {
            val answer = runCatching { request(permit, "artist", artistUri) }
                .onSuccess {
                    dev.lelonio.square.download.DownloadExtras.rememberArtist(artistUri, it)
                }
                .getOrElse {
                    dev.lelonio.square.download.DownloadExtras.artist(artistUri)
                        ?: throw it
                }
            val root = json.parseToJsonElement(answer) as JsonObject
            ArtistInfo(
                uri = artistUri,
                name = root["name"]?.jsonPrimitive?.content.orEmpty(),
                imageUrl = root["imageUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
                biography = plainText(root["biography"]?.jsonPrimitive?.content.orEmpty()),
                popularity = root["popularity"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
            )
        }
    }

    /**
     * A biography as prose rather than as a fragment of a web page.
     *
     * Spotify writes these for its own client, so they arrive with anchors in
     * them: `<a href="spotify:artist:6vWDO...">Beyonce</a>`. Shown raw, the
     * sentence about who somebody has worked with becomes a wall of hex. The
     * names inside the anchors are part of the sentence and are kept; the
     * markup around them is not, and neither are the handful of entities the
     * same writers use.
     *
     * Not a general HTML parser, and it should not become one: the input is one
     * publisher's prose with three or four tags in it, and a parser would be a
     * dependency to answer a question that is this size.
     */
    internal fun plainText(raw: String): String {
        if (raw.isEmpty()) return raw
        val text = StringBuilder(raw.length)
        var index = 0
        while (index < raw.length) {
            val char = raw[index]
            if (char == '<') {
                val close = raw.indexOf('>', index)
                // An unclosed bracket is a bracket the writer meant, not a tag.
                if (close < 0) {
                    text.append(char)
                    index++
                } else {
                    index = close + 1
                }
            } else {
                text.append(char)
                index++
            }
        }
        return ENTITIES.entries
            .fold(text.toString()) { acc, (name, value) -> acc.replace(name, value) }
            // Three blank lines where a paragraph was meant is still one break.
            .replace(Regex("""[ \t]+"""), " ")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    private val ENTITIES = mapOf(
        "&amp;" to "&",
        "&lt;" to "<",
        "&gt;" to ">",
        "&quot;" to "\"",
        "&#39;" to "'",
        "&apos;" to "'",
        "&nbsp;" to " ",
    )

    suspend fun canvas(trackUri: String): Result<CanvasClip?> = read { permit ->
        // Success-with-null and failure are different answers, and collapsing
        // them into one null is what made a Canvas that failed to arrive look
        // exactly like a track that has none: nothing to retry, because nothing
        // had gone wrong. Most tracks really do have none, so a caller that
        // retried both would spend three round trips per song asking about a
        // video that does not exist.
        runCatching {
            val raw = runCatching { request(permit, "canvas", trackUri) }
                .onSuccess {
                    dev.lelonio.square.download.DownloadExtras.rememberCanvas(trackUri, it)
                }
                .getOrElse {
                    dev.lelonio.square.download.DownloadExtras.canvas(trackUri)
                        ?: return@runCatching null
                }
            val root = json.parseToJsonElement(raw) as? JsonObject ?: return@runCatching null
            val url = root["url"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                ?: return@runCatching null
            val isVideo = root["isVideo"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: true
            val local = dev.lelonio.square.download.DownloadExtras
                .fileOf(url, if (isVideo) "video" else "art")?.toURI()?.toString()
            if (SpotifyNetworkPolicy.manual.value && local == null) return@runCatching null
            CanvasClip(
                // The copy kept beside the download, if there is one. Rewritten
                // here rather than at the player: the URL is what every caller
                // passes on, and offline the CDN one resolves to nothing.
                url = local ?: url,
                isVideo = isVideo,
            )
        }
    }

    /**
     * Spotify's DJ, which is not a playlist.
     *
     * The access point lists it among them, but it is a generated stream: it has
     * no track list to open, and opening it is the one thing a row in a library
     * promises. The same id for every account.
     */
    const val DJ_URI = "spotify:playlist:37i9dQZF1EYkqdzj48dyYq"

    /** The account's own playlists. */
    suspend fun playlists(): List<CatalogPlaylist> = read { permit ->
        json.decodeFromString<List<CatalogPlaylist>>(request(permit, "playlists"))
            .filterNot { it.uri == DJ_URI }
    }

    /**
     * The cover of one playlist, fetched on its own.
     *
     * Only worth calling for playlists the rootlist gave no artwork for — see
     * the note on the native side. Null both when Spotify has no cover and when
     * the lookup fails: a missing tile falls back to the generated one either
     * way, and a playlist list should not fail over an image.
     */
    suspend fun playlistCover(uri: String): String? = read { permit ->
        runCatching { json.decodeFromString<String?>(request(permit, "cover", uri)) }.getOrNull()
    }

    /** The title of a playlist the account does not follow; see the native side. */
    suspend fun playlistName(uri: String): String? = read { permit ->
        runCatching { json.decodeFromString<String?>(request(permit, "name", uri)) }
            .onFailure { if (it !is SpotifyNetworkPolicy.Offline) android.util.Log.w("SquareCatalog", "no name for $uri: $it") }
            .getOrNull()
    }
}
