package dev.lelonio.square.data.wrapped

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * The year's Wrapped, as Spotify's own app reads it: the request and the answer.
 *
 * Taken from Square by Lelonio (`SpotifyWrapped.kt`, commit `e5aff719`, GPL-3.0-or-later),
 * kept to its reading of the answer and split from the network so it can be tested on the
 * computer. Changes for Fluidify: no Rive animations (Fluidify draws its own backgrounds with
 * the engine, see `ui/wrapped`), a depth limit on the walk through the answer, and the
 * playlists read from the answer rather than from a string the whole answer was turned into.
 *
 * Spotify's app asks the watch feed for the feed called "wrapped" and gets back every story as
 * one protobuf answer: each a scene of styled lines, covers and the song that plays under it.
 * Nothing here knows the schema by name. A line of text is a message with a string in field 1
 * and a type style in field 9 (and its colour in field 2); a sentence with blanks is a line whose
 * text holds "$1" followed by the lines that fill it. The few parts that are interactive in
 * Spotify's app (a quiz, a "try again") are left out by where they sit, which is what the paths
 * in [SKIPPED] are.
 *
 * Pure Kotlin on purpose: no Android, no network, no log. A private interface that changes
 * without notice is read forgivingly, and anything unrecognised is skipped rather than failed.
 */
object WrappedFeed {

    /** One story, as Fluidify shows it. */
    data class Story(
        val id: String,
        /** Spotify's own one-line description of it, read out by TalkBack. */
        val title: String,
        /** The story's colour: the one its words are written in. */
        val accent: Long?,
        val blocks: List<Block>,
        /** The song Spotify plays under it, when there is one. */
        val song: Song?,
        /** The colour of the page under it. */
        val ground: Long? = null,
        /**
         * What plays under it: the stretch of its song Spotify picked (the song's 30-second
         * preview), or a sound of the Wrapped's own. Always an `https` address.
         */
        val audio: String? = null,
    )

    sealed interface Block {
        /**
         * [style] is Spotify's: 1 the largest, 9 the smallest. [weight] is its font's weight
         * (400 plain, 800 for a title); [box] the pill it sits on, if any.
         */
        data class Line(
            val text: String,
            val style: Int,
            val color: Long?,
            val weight: Int = 400,
            val width: Int = 100,
            val centered: Boolean = true,
            val box: Pill? = null,
        ) : Block

        /** A ranked row: a place, a name and what it is by. */
        data class Row(val rank: String, val name: String, val detail: String?, val box: Pill? = null) : Block

        /** A number counted up, such as the minutes listened. */
        data class Count(val value: Long) : Block

        data class Covers(val urls: List<String>) : Block
    }

    /** The pill Spotify sets a line on: colour, corner, padding (dp). */
    data class Pill(val color: Long, val radius: Int, val horizontal: Int, val vertical: Int)

    data class Song(val uri: String, val name: String, val artist: String, val cover: String?)

    /** The feed's own address on spclient. */
    const val PATH = "/watch-feed-view/v1/feed"

    /** The answer's type for a story; anything else in the feed is not one. */
    private const val LAYOUT = "type.googleapis.com/spotify.wrapped.v1.WrappedLayout"

    /** Deeper than any story nests; past it the answer is not what this reads. */
    private const val MAX_DEPTH = 32

    /**
     * The request Spotify's app sends for the start of its Wrapped: the feed's id, the story to
     * open at, and an empty page token. Without the page the feed answers 400.
     */
    fun request(): ByteArray {
        val out = ByteArrayOutputStream()
        fun varint(value: Int) {
            var v = value
            while (v >= 0x80) {
                out.write((v and 0x7f) or 0x80)
                v = v ushr 7
            }
            out.write(v)
        }
        fun field(number: Int, bytes: ByteArray) {
            varint(number shl 3 or 2)
            varint(bytes.size)
            out.write(bytes)
        }
        fun entry(key: String, value: String): ByteArray {
            val inner = ByteArrayOutputStream()
            for ((n, text) in listOf(1 to key, 2 to value)) {
                val bytes = text.toByteArray(StandardCharsets.UTF_8)
                inner.write(n shl 3 or 2)
                inner.write(bytes.size)
                inner.write(bytes)
            }
            return inner.toByteArray()
        }
        field(1, "wrapped".toByteArray(StandardCharsets.UTF_8))
        field(99, entry("itemId", "intro-1"))
        field(101, ByteArray(0))
        return out.toByteArray()
    }

    // ---- reading the answer -------------------------------------------------

    private class Field(val number: Int, val varint: Long, val bytes: ByteArray?)

    /** The message's fields, or null when [bytes] is not one. */
    private fun fields(bytes: ByteArray): List<Field>? {
        val out = ArrayList<Field>()
        var i = 0
        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                if (i >= bytes.size || shift > 63) throw IllegalStateException()
                val b = bytes[i++].toInt() and 0xff
                result = result or ((b and 0x7f).toLong() shl shift)
                if (b < 0x80) return result
                shift += 7
            }
        }
        return try {
            while (i < bytes.size) {
                val key = varint()
                val number = (key ushr 3).toInt()
                if (number <= 0) return null
                when ((key and 7).toInt()) {
                    0 -> out += Field(number, varint(), null)
                    1 -> {
                        i += 8
                        if (i > bytes.size) return null
                    }
                    5 -> {
                        i += 4
                        if (i > bytes.size) return null
                    }
                    2 -> {
                        val length = varint()
                        if (length < 0 || length > bytes.size - i) return null
                        out += Field(number, 0, bytes.copyOfRange(i, i + length.toInt()))
                        i += length.toInt()
                    }
                    else -> return null
                }
            }
            out
        } catch (_: IllegalStateException) {
            null
        }
    }

    private fun text(bytes: ByteArray?): String? {
        if (bytes == null) return null
        val decoded = runCatching {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        }.getOrNull() ?: return null
        return decoded.takeIf { s -> s.all { !Character.isISOControl(it) || it == '\n' } }
    }

    /** "#RRGGBB" or "#AARRGGBB" as an ARGB number; null for anything else. */
    internal fun color(hex: String?): Long? {
        if (hex == null || !hex.startsWith('#')) return null
        val digits = hex.drop(1)
        if (digits.any { Character.digit(it, 16) < 0 }) return null
        val value = digits.toLongOrNull(16) ?: return null
        return when (digits.length) {
            6 -> 0xFF000000L or value
            8 -> value
            else -> null
        }
    }

    private data class Run(
        val text: String,
        val style: Int,
        val color: Long?,
        val weight: Int,
        val width: Int,
        val centered: Boolean = true,
        val box: Pill? = null,
    )

    /**
     * A line of text: a string in 1, a style in 9, maybe a colour in 2, and in 5 the font's
     * weight (4) and width (5), absent for plain body text.
     */
    private fun run(message: List<Field>): Run? {
        val string = text(message.firstOrNull { it.number == 1 }?.bytes) ?: return null
        val style = message.firstOrNull { it.number == 9 && it.bytes == null } ?: return null
        val hex = text(message.firstOrNull { it.number == 2 }?.bytes)
        val font = message.firstOrNull { it.number == 5 }?.bytes?.let(::fields).orEmpty()
        val weight = font.firstOrNull { it.number == 4 && it.bytes == null }?.varint?.toInt() ?: 400
        val width = font.firstOrNull { it.number == 5 && it.bytes == null }?.varint?.toInt() ?: 100
        return Run(string, style.varint.toInt(), color(hex), weight, width)
    }

    /** A pill: colour in 1, corner in 3, padding across in 4 and down in 5. */
    private fun pill(message: List<Field>): Pill? {
        val fill = color(text(message.firstOrNull { it.number == 1 }?.bytes)) ?: return null
        fun n(number: Int) =
            message.firstOrNull { it.number == number && it.bytes == null }?.varint?.toInt()?.coerceIn(0, 64) ?: 0
        return Pill(fill, n(3), n(4), n(5))
    }

    /**
     * The parts of a scene that are a game in Spotify's app, or what it shows when a story fails
     * to load, by the scene's kind and the field under it.
     */
    private val SKIPPED: Set<String> = setOf(
        // The listening-age quiz: the guess, not the answer.
        "30/1",
        // The song journey's "couldn't load this story".
        "14/3/6",
        // The listening place's "try again".
        "33/10", "33/11", "33/12",
        // The minutes' cheers, one of which the animation picks.
        "21/3",
        // "people have opened their Wrapped", whose number is animated.
        "29/3",
    )

    /** Scenes that are only a game, told again plainly in the next one. */
    private val SKIPPED_SCENES = setOf(
        // The top artists' cards to rip open.
        16,
        // The crate of albums to dig through.
        2,
    )

    /** The stories in the feed's answer, in order; empty when it holds none. */
    fun parse(bytes: ByteArray): List<Story> {
        val stories = ArrayList<Story>()
        for (item in fields(bytes).orEmpty()) {
            if (item.number != 2) continue
            val wrapper = fields(item.bytes ?: continue) ?: continue
            val type = text(wrapper.firstOrNull { it.number == 1 }?.bytes)
            if (type != LAYOUT) continue
            val layout = fields(wrapper.firstOrNull { it.number == 2 }?.bytes ?: continue) ?: continue
            story(layout)?.let { stories += it }
        }
        return stories
    }

    /** One of the account's own Wrapped playlists, with its name when the answer gives one. */
    data class Playlist(val uri: String, val name: String?)

    /**
     * The account's own Wrapped playlists the stories point to, in the order they first appear,
     * read from every string in the answer wherever it sits.
     *
     * The name is the answer's own when the message holding the link has one in field 1, where a
     * track has its name ([song]); otherwise null, and the app names the tile itself. Never a
     * guess from the order ("the first one is the top songs").
     */
    fun playlists(bytes: ByteArray): List<Playlist> {
        val found = LinkedHashMap<String, String?>()
        fun look(message: ByteArray, depth: Int) {
            if (depth > MAX_DEPTH) return
            val parsed = fields(message) ?: return
            for (field in parsed) {
                val child = field.bytes ?: continue
                // A link can sit inside a longer string (a deep link, a uri with a suffix).
                val inString = text(child)?.let { string -> PLAYLIST.findAll(string).map { it.value }.toList() }
                if (!inString.isNullOrEmpty()) {
                    val name = parsed.firstOrNull { it.number == 1 && it !== field }?.bytes?.let(::text)
                        ?.trim()?.takeIf(::readsAsAName)
                    for (uri in inString) {
                        if (found[uri] == null) found[uri] = name
                    }
                    continue
                }
                look(child, depth + 1)
            }
        }
        look(bytes, 0)
        return found.map { (uri, name) -> Playlist(uri, name) }
    }

    /** Words a person could have named a playlist with: not a link, not a code, not blank. */
    private fun readsAsAName(text: String): Boolean =
        text.length in 1..120 &&
            text.any { it.isLetter() } &&
            !text.contains("://") &&
            !text.startsWith("spotify:") &&
            !text.contains('\n')

    /**
     * The year the answer is the Wrapped of, read from the answer itself ("wrapped-2026" in the
     * addresses of its pictures and animations, "Wrapped 2026" in its words): the one named most
     * often. Null when it names none.
     *
     * The phone's clock only says which season it is; a feed that still serves last year's
     * stories (before the new ones are out) must not be shown under this year's title.
     */
    fun year(bytes: ByteArray): Int? {
        val counts = HashMap<Int, Int>()
        fun look(message: ByteArray, depth: Int) {
            if (depth > MAX_DEPTH) return
            for (field in fields(message).orEmpty()) {
                val child = field.bytes ?: continue
                val string = text(child)
                if (string != null) {
                    for (match in YEAR.findAll(string)) {
                        val year = match.groupValues[1].toInt()
                        counts[year] = (counts[year] ?: 0) + 1
                    }
                    if (fields(child) == null || string.contains(' ')) continue
                }
                look(child, depth + 1)
            }
        }
        look(bytes, 0)
        return counts.maxWithOrNull(compareBy<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })?.key
    }

    private val YEAR = Regex("(?i)wrapped[-_ ]?(20\\d{2})(?!\\d)")

    private val PLAYLIST = Regex("spotify:playlist:[A-Za-z0-9]{22}(?![A-Za-z0-9])")

    private fun story(layout: List<Field>): Story? {
        val id = text(layout.firstOrNull { it.number == 1 }?.bytes) ?: return null
        val scene = layout.firstOrNull { it.number == 6 }?.bytes?.let(::fields) ?: return null
        val title = text(scene.firstOrNull { it.number == 3 }?.bytes).orEmpty()
        val background = color(text(scene.firstOrNull { it.number == 4 }?.bytes))
        val body = scene.firstOrNull { it.number == 2026 }?.bytes?.let(::fields) ?: return null
        val kind = body.firstOrNull()?.takeIf { it.bytes != null } ?: return null
        if (kind.number in SKIPPED_SCENES) return null

        val runs = ArrayList<Run>()
        val covers = LinkedHashSet<String>()
        var count: Long? = null
        val content = fields(kind.bytes!!) ?: return null
        // The minutes: the one number a scene carries bare, as its first field.
        if (kind.number == 21) count = content.firstOrNull { it.number == 1 && it.bytes == null }?.varint
        for (field in content) walk(field, "${kind.number}", runs, covers, 0)

        val seen = HashSet<String>()
        val lines = runs.filter { run ->
            val c = run.color
            run.style != 0 &&
                // Instructions for gestures Fluidify does not have, in white.
                c != 0xFFFFFFFFL &&
                // Hidden under the story's own background.
                c != background && c != 0xFF1F1F1FL && c != 0xFF121212L &&
                // The pieces of a clock drawn one digit at a time; the whole time is said again
                // in a sentence.
                !(run.style <= 3 && run.text.trim().length <= 2) &&
                run.text.isNotBlank() &&
                seen.add(run.text)
        }
        if (lines.isEmpty() && count == null) return null

        val blocks = ArrayList<Block>()
        count?.let { blocks += Block.Count(it) }
        var place = 1
        var i = 0
        while (i < lines.size) {
            val run = lines[i]
            val next = lines.getOrNull(i + 1)
            // Badges for places the next lines hold: "n. 1", "n. 2"...
            if (rankOf(run.text) != null && next != null && rankOf(next.text) != null) {
                i++
                continue
            }
            // "1", "a song", "an artist": a place in a ranking and what holds it, counted from
            // one so a bare number elsewhere is not taken for one.
            if (run.text.trim() == place.toString() && next != null && rankOf(next.text) == null) {
                val after = lines.getOrNull(i + 2)
                val detail = after?.takeIf {
                    it.style >= next.style && rankOf(it.text) == null && it.text.length < 60
                }
                blocks += Block.Row(place.toString(), next.text, detail?.text, next.box)
                place++
                i += if (detail != null) 3 else 2
                continue
            }
            blocks += Block.Line(run.text, run.style, run.color, run.weight, run.width, run.centered, run.box)
            i++
        }
        // A handful of covers is a picture of the story; dozens are a collage that only works
        // animated, and the song's own cover says it better.
        if (covers.size in 1..6) blocks += Block.Covers(covers.toList())

        return Story(
            id = id,
            title = title,
            accent = lines.firstNotNullOfOrNull { it.color },
            blocks = blocks,
            song = song(layout),
            ground = background,
            audio = layout.firstOrNull { it.number == 7 }?.bytes?.let(::fields)
                ?.firstOrNull { it.number == 1 }?.bytes?.let(::text)
                ?.takeIf { it.startsWith("https://") },
        )
    }

    private val BLANK = Regex("\\$(\\d+)")

    /** The number in "1", "#1", "n. 1" or "N. 1", or null. */
    internal fun rankOf(text: String): Int? =
        RANK.find(text.trim())?.groupValues?.get(1)?.toIntOrNull()

    private val RANK = Regex("^(?:#|[nN]\\.\\s?)?(\\d{1,2})$")

    private fun walk(
        field: Field,
        parent: String,
        runs: MutableList<Run>,
        covers: MutableSet<String>,
        depth: Int,
    ) {
        if (depth > MAX_DEPTH) return
        val path = "$parent/${field.number}"
        if (path in SKIPPED) return
        val bytes = field.bytes ?: return
        text(bytes)?.let { string ->
            if (string.startsWith("https://i.scdn.co/image/")) {
                covers += string
                return
            }
            // A plain string that also parses as a message is still a string when it reads as
            // words; short ASCII can look like either.
            if (fields(bytes) == null || string.length > 3 && string.contains(' ')) return
        }
        val message = fields(bytes) ?: return
        if (message.isEmpty()) return
        // A sentence with blanks, and the words that fill them.
        val template = message.firstOrNull { it.number == 1 }?.bytes?.let(::fields)?.let(::run)
        if (template != null && template.text.contains("$1")) {
            val parts = message.filter { it.number == 2 }.mapNotNull { it.bytes?.let(::fields)?.let(::run) }
            // Each blank once, by its whole number: "$1" does not eat the start of "$10".
            val sentence = BLANK.replace(template.text) { blank ->
                parts.getOrNull(blank.groupValues[1].toInt() - 1)?.text ?: blank.value
            }
            // Its alignment in 3: 3 centred, the rest from the start.
            val align = message.firstOrNull { it.number == 3 && it.bytes == null }?.varint
            runs += template.copy(text = sentence, centered = align == null || align == 3L)
            return
        }
        // A line in its frame: alignment in 4 (2 centred, 1 from the start), the pill behind it
        // in 7.
        if (template != null) {
            val align = message.firstOrNull { it.number == 4 && it.bytes == null }?.varint
            val box = message.firstOrNull { it.number == 7 }?.bytes?.let(::fields)?.let(::pill)
            runs += template.copy(centered = align != 1L, box = box)
            return
        }
        run(message)?.let {
            runs += it
            return
        }
        for (child in message) walk(child, path, runs, covers, depth + 1)
    }

    private fun song(layout: List<Field>): Song? {
        val playback = layout.firstOrNull { it.number == 7 }?.bytes?.let(::fields) ?: return null
        val track = playback.firstOrNull { it.number == 7 }?.bytes?.let(::fields) ?: return null
        val uri = text(track.firstOrNull { it.number == 3 }?.bytes) ?: return null
        if (!uri.startsWith("spotify:track:")) return null
        return Song(
            uri = uri,
            name = text(track.firstOrNull { it.number == 1 }?.bytes).orEmpty(),
            artist = text(track.firstOrNull { it.number == 2 }?.bytes).orEmpty(),
            cover = text(track.firstOrNull { it.number == 4 }?.bytes)?.takeIf { it.startsWith("https://") },
        )
    }

    /**
     * What TalkBack reads for a story: its own description, then every line in order. The
     * minutes come already written out by the caller ([count]), in the phone's own numbers.
     */
    fun spoken(story: Story, count: (Long) -> String): String = buildList {
        story.title.takeIf { it.isNotBlank() }?.let(::add)
        for (block in story.blocks) {
            when (block) {
                is Block.Count -> add(count(block.value))
                is Block.Line -> add(block.text)
                is Block.Row -> add(listOfNotNull("${block.rank}.", block.name, block.detail).joinToString(" "))
                is Block.Covers -> Unit
            }
        }
        story.song?.let { song -> add(listOf(song.name, song.artist).filter { it.isNotBlank() }.joinToString(", ")) }
    }.joinToString(". ")
}
