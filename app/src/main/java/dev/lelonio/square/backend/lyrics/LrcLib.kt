package dev.lelonio.square.backend.lyrics

import dev.lelonio.square.data.LyricLine
import dev.lelonio.square.data.Lyrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lyrics from LRCLIB, for songs the other sources have none for (T1).
 *
 * An open, unauthenticated database of synced lyrics built for exactly this,
 * so a song Spotify has no lyrics for, or only unsynced ones, often has them
 * here. Asked last, after the word-timed archives and Spotify's own; see
 * SpotifyBackend.lyrics. Square `fd06eae6` (cleaned titles, the lead artist,
 * the search when the exact lookup misses).
 *
 * A miss is the ordinary case for a lot of the catalogue, so everything here
 * answers null rather than raising.
 */
object LrcLib {

    /** Short: this is the last of several sources, and the lyrics view is waiting. */
    private val http = OkHttpClient.Builder()
        .connectTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
        .callTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    /**
     * @param durationMs used to tell versions apart — a single, an album cut and
     *   a live take share a title and an artist, and the length is what
     *   distinguishes them. LRCLIB matches it within a couple of seconds.
     */
    suspend fun lyrics(title: String, artist: String, durationMs: Long): Lyrics? =
        withContext(Dispatchers.IO) {
            val cleaned = title.lyricsTitle()
            if (cleaned.isBlank()) return@withContext null
            val lead = artist.leadArtist()

            // The exact lookup, as precisely as it can be asked and then less
            // so: the duration of an upload or a relinked copy can be off by
            // more than LRCLIB's couple of seconds.
            val exact = get(url(cleaned, artist, durationMs))
                ?: lead.takeIf { it != artist }?.let { get(url(cleaned, it, durationMs)) }
                ?: get(url(cleaned, lead, durationMs = null))
            exact?.let { parseRecord(it, durationMs) }?.let { return@withContext it }

            // And the search, which forgives a title written differently.
            get(searchUrl(cleaned, lead))?.let { pickFromSearch(it, durationMs) }
        }

    private fun url(title: String, artist: String, durationMs: Long?): String = buildString {
        append("https://lrclib.net/api/get?track_name=")
        append(java.net.URLEncoder.encode(title, "UTF-8"))
        append("&artist_name=")
        append(java.net.URLEncoder.encode(artist, "UTF-8"))
        if (durationMs != null && durationMs > 0) {
            append("&duration=").append(durationMs / 1000)
        }
    }

    private fun searchUrl(title: String, artist: String): String =
        "https://lrclib.net/api/search?track_name=" + java.net.URLEncoder.encode(title, "UTF-8") +
            "&artist_name=" + java.net.URLEncoder.encode(artist, "UTF-8")

    /** Null on anything but a 200, which includes LRCLIB's 404 for "no match". */
    private fun get(url: String): String? = runCatching {
        val request = Request.Builder()
            .url(url)
            // LRCLIB asks clients to identify themselves.
            .header("User-Agent", USER_AGENT)
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) null else response.body?.string()
        }
    }.getOrNull()

    /**
     * One record of `/api/get`: its synced lyrics, or its plain ones; null for
     * an instrumental, and null for another recording of the song when its
     * length is known (the lookup without a duration accepts any of them).
     */
    internal fun parseRecord(body: String, durationMs: Long = 0): Lyrics? {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        if (json.optBoolean("instrumental")) return null
        if (!sameLength(json.optDouble("duration", 0.0), durationMs)) return null
        json.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
            ?.let(::parseLrc)?.let { return it }
        return json.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }?.let(::parsePlain)
    }

    /**
     * The best of `/api/search`'s answers: synced lyrics whose length is
     * within a few seconds of the song's, the closest first; plain ones only
     * when nothing synced is that close. Songs of another length are left out
     * rather than shown with lines that would run out of time with the music.
     */
    internal fun pickFromSearch(body: String, durationMs: Long): Lyrics? {
        val array = runCatching { JSONArray(body) }.getOrNull() ?: return null
        val target = durationMs / 1000.0
        data class Candidate(val diff: Double, val synced: String?, val plain: String?)
        val candidates = (0 until minOf(array.length(), SEARCH_CONSIDERED)).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            if (item.optBoolean("instrumental")) return@mapNotNull null
            val synced = item.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
            val plain = item.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
            if (synced == null && plain == null) return@mapNotNull null
            val length = item.optDouble("duration", 0.0)
            if (!sameLength(length, durationMs)) return@mapNotNull null
            val diff = if (target > 0) kotlin.math.abs(length - target) else 0.0
            Candidate(diff, synced, plain)
        }.sortedBy { it.diff }
        candidates.firstNotNullOfOrNull { it.synced?.let(::parseLrc) }?.let { return it }
        return candidates.firstNotNullOfOrNull { it.plain?.let(::parsePlain) }
    }

    /**
     * Whether a record of [lengthS] seconds is the recording of [durationMs].
     * Unknown song length: any. Known: within a few seconds, and a record that
     * does not say its length is not taken on trust.
     */
    private fun sameLength(lengthS: Double, durationMs: Long): Boolean {
        if (durationMs <= 0) return true
        if (lengthS.isNaN() || lengthS <= 0) return false
        return kotlin.math.abs(lengthS - durationMs / 1000.0) <= MAX_LENGTH_DIFFERENCE_S
    }

    private fun parsePlain(plain: String): Lyrics? = plain.lines()
        .filter { it.isNotBlank() }
        .map { LyricLine(startTimeMs = null, text = it.trim()) }
        .takeIf { it.isNotEmpty() }
        ?.let { Lyrics(it, synced = false) }

    /**
     * `[mm:ss.xx] words` per line.
     *
     * Lines with no words are kept as timed blanks rather than dropped: they are
     * the instrumental gaps, and without them the view holds the previous line
     * highlighted through a stretch where nothing is being sung.
     */
    internal fun parseLrc(raw: String): Lyrics? {
        val lines = raw.lines().mapNotNull { line ->
            val match = LRC_LINE.find(line) ?: return@mapNotNull null
            val (minutes, seconds, fraction, text) = match.destructured
            val startMs = minutes.toLong() * 60_000 +
                seconds.toLong() * 1_000 +
                // Two digits are hundredths, three are milliseconds.
                fraction.padEnd(3, '0').take(3).toLong()
            LyricLine(startTimeMs = startMs, text = text.trim())
        }
        return lines.takeIf { it.isNotEmpty() }?.let { Lyrics(it, synced = true) }
    }

    private val LRC_LINE = Regex("\\[(\\d{1,3}):(\\d{2})[.:](\\d{2,3})\\](.*)")

    /** Search answers read, the best first as LRCLIB ranks them. */
    private const val SEARCH_CONSIDERED = 10

    /** How far a search answer's length may be from the song's and still be its lyrics. */
    private const val MAX_LENGTH_DIFFERENCE_S = 4.0

    private const val USER_AGENT = "Fluidify (https://github.com/Casual76/Fluidify)"
}

/**
 * The song's title as a lyrics database files it: [songTitle], and without the
 * guests and the edition, which LRCLIB keeps out of its titles ("Song (feat.
 * X)", "Song - 2011 Remaster"). A live take keeps its word: its lyrics are timed
 * to a different performance. Square `fd06eae6`.
 */
internal fun String.lyricsTitle(): String =
    songTitle()
        .replace(FEATURING, "")
        .replace(EDITION, "")
        .replace(Regex("\\s+"), " ")
        .trim()

/** The first credited artist, which is whom LRCLIB files a collaboration under. */
internal fun String.leadArtist(): String =
    split(',', '&', '/', ';')
        .firstOrNull { it.isNotBlank() }
        ?.replace(FEATURING_TRAILING, "")
        ?.trim()
        ?.ifEmpty { trim() }
        ?: trim()

private val FEATURING = Regex(
    "\\s*\\((?:feat|ft|with)\\.?\\s+[^)]+\\)|\\s*\\[(?:feat|ft|with)\\.?\\s+[^\\]]+\\]",
    RegexOption.IGNORE_CASE,
)

private val FEATURING_TRAILING = Regex("\\s+(?:feat|ft)\\.?\\s+.*", RegexOption.IGNORE_CASE)

private val EDITION = Regex(
    "\\s*-\\s*(?:(?:\\d{4}\\s+)?remaster(?:ed)?(?:\\s+\\d{4})?(?:\\s+version)?|anniversary(?:\\s+edition)?|" +
        "deluxe(?:\\s+edition)?|radio\\s+edit|single\\s+version|mono|stereo|bonus\\s+track)\\s*$",
    RegexOption.IGNORE_CASE,
)
