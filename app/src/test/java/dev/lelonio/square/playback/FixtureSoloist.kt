// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import dev.lelonio.square.playback.soloist.SoloistEvent
import dev.lelonio.square.playback.soloist.SoloistMessages
import org.json.JSONArray
import org.json.JSONObject

/**
 * Device state is derived solely from wire messages. No access to the app timeline.
 *
 * As the real one of 17/12: `set_queue` is accepted with the UIDs it carries,
 * the queue by hand outlives every Play, a context is resolved from Spotify's
 * own list ([catalog]) and not from the page sent with it, a song that list
 * lacks starts its first one, Connect's picture stops at 80 rows and comes
 * [lagMs] late, repeating the context of a single song fills it with copies,
 * and [live] never says the place by itself.
 */
internal class FixtureSoloist(
    private val contextCopies: Int = 1,
    var repeatContext: Boolean = false,
    var repeatTrack: Boolean = false,
    var shuffle: Boolean = false,
    private val acceptUnlinked: Boolean = false,
    var delayed: Boolean = false,
    var rejections: Int = 0,
    var setQueue: SetQueue = SetQueue.ACCEPT,
    var checkRevision: Boolean = true,
    var active: Boolean = false,
    /** Spotify's own choices after the last song: 58 after a single one, on the S25. */
    private val autoplay: Int = 0,
    var lagMs: Long = 0L,
    private val durationMs: Long = 200_000L,
    /** Spotify's version of a playlist is the one the app sends. Otherwise it has a song more, as a Mix made anew. */
    var asSent: Boolean = false,
    /** How long its next words take to arrive. They arrive in order. */
    var replyMs: () -> Long = { 0L },
    /** What it calls a context it is given, in its state. */
    var calls: (String) -> String = { it },
    /** The UIDs of the songs queued by hand. */
    val codes: Codes = Codes.NEW,
    /** The rows of its queue it tells by itself: ten, on the S25. */
    private val told: Int = 10,
    /** How long an accepted `set_queue` takes to reach it. */
    var writeMs: () -> Long = { 0L },
) {
    enum class SetQueue { ACCEPT, REJECT }
    enum class Codes {
        /** Never the same twice. */
        NEW,
        /** The first free one, which may have been that of a song heard already. */
        REUSED,
        /** As [NEW], and the ones sent with `set_queue` are not kept, but for those of a list of the app's. */
        REWRITTEN,
    }

    /** Whatever it is asked to play, this is what starts. */
    var stubborn: String? = null

    /** Spotify's version of a playlist, where it isn't the one the app sends. */
    val catalog = mutableMapOf<String, List<String>>()
    private var link = ""
    private val random = kotlin.random.Random(17)
    private var pictures = listOf<Pair<Long, String>>()
    private var paused = false
    private data class Row(val uri: String, val uid: String, val source: String, val metadata: JSONObject? = null) {
        fun wire() = JSONObject().put("source", source).put("uid", uid).put("item", JSONObject().put("uri", uri))
        fun connect() = JSONObject().put("provider", source).put("uid", uid).put("uri", uri).put("metadata", metadata)
    }

    var positionMs = 0L
    private var repeated: String? = null
    /** The songs of the playlist or album in front, to continue past the window. */
    private var page = emptyList<String>()
    private val cycles get() = repeatContext && page.isNotEmpty()
    private var revision = 0
    private var uid = 0
    private val past = mutableListOf<Row>()
    private var current: Row? = null
    private val upcoming = mutableListOf<Row>()
    private val pending = mutableListOf<() -> Unit>()
    val uri get() = current?.uri
    val targets = mutableListOf<String>()
    val future get() = upcoming.map { it.uri }
    val queue get() = (past + listOfNotNull(current) + upcoming).map { it.uri }
    val replies = mutableListOf<String>()
    val replacements = mutableListOf<String>()
    val device = "0123456789abcdef"
    var visibleDevice = device
    private fun row(uri: String, source: String) = Row(uri, if (source != "queue" || codes != Codes.REUSED) "device-${++uid}"
        else generateSequence(0) { it + 1 }.map { "q$it" }.first { free -> upcoming.none { it.uid == free } }, source)

    /** [fromApp]: sent by the app, whose copy of a playlist may not be Spotify's. A PC's is. */
    fun play(body: String, fromApp: Boolean = false): SoloistEvent {
        val command = JSONObject(body).getJSONObject("command")
        val context = command.getJSONObject("context")
        val link = context.optString("uri")
        val tracks = context.getJSONArray("pages").getJSONObject(0).getJSONArray("tracks")
        val options = command.getJSONObject("options")
        paused = options.optBoolean("initially_paused")
        // Soloist keeps the preceding context's settings unless overridden.
        options.optJSONObject("player_options_override")?.let {
            shuffle = it.optBoolean("shuffling_context", shuffle)
            repeatContext = it.optBoolean("repeating_context", repeatContext)
            repeatTrack = it.optBoolean("repeating_track", repeatTrack)
        }
        repeated = link.takeIf { repeatContext && it.startsWith("spotify:track:") }
        val sent = List(tracks.length()) { tracks.getJSONObject(it).getString("uri") }
        var index = options.getJSONObject("skip_to").getInt("track_index")
        val real = link.startsWith("spotify:playlist:") || link.startsWith("spotify:album:")
        if (real && fromApp && !asSent) catalog.getOrPut(link) { sent + THEIRS }
        val theirs = catalog[link]
        val asked = sent[index]
        if (theirs != null) index = theirs.indexOf(asked).coerceAtLeast(0)
        var page = theirs ?: sent
        val missing = asked !in page
        val ofContext = real
        if (ofContext && shuffle) {
            page = listOf(page[index]) + (page - page[index]).shuffled(random)
            index = 0
        }
        this.link = link
        val resolved = when {
            link.isEmpty() -> if (acceptUnlinked) page else emptyList()
            context.optString("url") != "context://$link" -> return SoloistEvent.Error("playback_error")
            ofContext -> page
            link == page[index] -> {
                index = 0
                List(contextCopies) { link }
            }
            else -> return SoloistEvent.Error("playback_error")
        }.map { row(it, "context") }
        this.page = if (ofContext) page else emptyList()
        past.clear()
        past += resolved.take(index)
        current = stubborn?.let { row(it, "context") } ?: resolved.getOrNull(index)
        upcoming.removeAll { it.source != "queue" }
        upcoming += resolved.drop(index + 1)
        if (!repeatContext) upcoming += List(autoplay) { row("spotify:track:auto$it", "autoplay") }
        changed()
        if (current != null) positionMs = if (missing) 0 else options.getLong("seek_to")
        return state()
    }

    // A broadcast can show the new additions alone, then a later window
    // fills up with the repeating track. The full answer reaches 80 rows.
    private fun upcomingRows(limit: Int, fill: Boolean): List<Row> {
        if (cycles) {
            val size = if (limit == 0) 80 else limit
            val from = afterLastContextRow()
            return upcoming + List((size - upcoming.size).coerceAtLeast(0)) {
                Row(page[(from + it) % page.size], "repeat-${from + it}", "context")
            }
        }
        val link = repeated ?: return upcoming
        val size = when {
            limit == 0 -> 80
            upcoming.isEmpty() -> minOf(3, limit)
            else -> limit
        }
        val copies = if (fill) (size - upcoming.size).coerceAtLeast(0) else 0
        return upcoming + List(copies) { Row(link, "repeat-$it", "context") }
    }

    private fun afterLastContextRow() = (past + listOfNotNull(current) + upcoming)
        .lastOrNull { it.source == "context" }?.let { page.indexOf(it.uri) + 1 } ?: 0

    /** One row taken out or moved, as RemoteConnect's edit does on the published queue. */
    fun edit(op: String, uid: String, before: String?): Boolean {
        val row = upcoming.firstOrNull { it.uid == uid } ?: return false
        val expected = revision
        written {
            if (expected != revision) return@written
            upcoming.remove(row)
            if (op == "move") upcoming.add(
                upcoming.indexOfFirst { it.uid == before }.takeIf { it >= 0 } ?: upcoming.size, row)
            changed()
        }
        return true
    }

    /** At once, or [writeMs] from now. */
    private fun written(change: () -> Unit) {
        val wait = writeMs()
        if (wait > 0) onTheirWay += (android.os.SystemClock.elapsedRealtime() + wait) to change else change()
    }

    private fun changed() {
        revision++
        if (!frozen) pictured()
    }

    private fun pictured() {
        val now = android.os.SystemClock.elapsedRealtime()
        pictures = (pictures + (now to picture())).takeLast(50)
    }

    /** Connect hears nothing of the device, as with no network: its picture is the last one it had. */
    var frozen = false
        set(value) {
            field = value
            pictured()
        }

    /** What Connect shows, [lagMs] behind the device. */
    fun cluster(): String {
        if (frozen) return pictures.last().second
        if (lagMs == 0L) return picture()
        val seen = android.os.SystemClock.elapsedRealtime() - lagMs
        return pictures.lastOrNull { it.first <= seen }?.second ?: pictures.firstOrNull()?.second ?: picture()
    }

    private fun picture(): String = JSONObject().put("device", visibleDevice).put("current", current?.connect())
        .put("queue_revision", revision.toString()).put("prev_tracks", JSONArray(past.map { it.connect() }))
        .put("next_tracks", JSONArray(upcomingRows(0, true).take(80).map { it.connect() })).toString()

    fun replace(target: String, body: String): Boolean {
        targets += target
        require(target == device)
        replacements += body
        val command = JSONObject(body).getJSONObject("command")
        require(command.getString("endpoint") == "set_queue")
        val expected = command.getString("queue_revision")
        if (setQueue == SetQueue.REJECT) return false
        if (rejections > 0) {
            rejections--
            return false
        }
        fun rows(name: String): List<Row> {
            val rows = command.getJSONArray(name)
            return List(rows.length()) {
                val entry = rows.getJSONObject(it)
                val provider = entry.getString("provider")
                val given = entry.getString("uid")
                Row(entry.getString("uri"), if (codes == Codes.REWRITTEN && provider == "queue" && !given.startsWith("fluidify-s2-"))
                    "device-${++uid}" else given, provider, entry.optJSONObject("metadata"))
            }
        }
        val change = {
            if (!checkRevision || expected == revision.toString()) {
                past.clear()
                past += rows("prev_tracks")
                upcoming.clear()
                upcoming += rows("next_tracks")
                // Connect carries a window. The context goes on after its last row.
                if (!cycles && upcoming.lastOrNull()?.source == "context" && page.isNotEmpty()) {
                    page.drop(afterLastContextRow()).forEach { upcoming += row(it, "context") }
                }
                changed()
            }
        }
        if (delayed) pending += change else written(change)
        return true
    }

    private val onTheirWay = mutableListOf<Pair<Long, () -> Unit>>()

    /** The writes that reach it now ([writeMs]), and what it says of them. */
    fun arrivals(): List<String> {
        val now = onTheirWay.filter { it.first <= android.os.SystemClock.elapsedRealtime() }.ifEmpty { return emptyList() }
        onTheirWay -= now.toSet()
        now.forEach { it.second() }
        return listOf(window())
    }

    fun flush() {
        pending.toList().forEach { it() }
        pending.clear()
    }

    fun enqueue(uri: String) {
        upcoming.add(upcoming.indexOfFirst { it.source != "queue" }.takeIf { it >= 0 } ?: upcoming.size, row(uri, "queue"))
        changed()
    }

    fun window(limit: Int = told, fill: Boolean = true): String {
        fun entries(rows: List<Row>) = JSONArray(rows.take(if (limit == 0) 80 else limit.coerceAtMost(80)).map { it.wire() })
        return JSONObject().put("type", "queue_changed").put("previous", entries(past.asReversed()))
            .put("upcoming", entries(upcomingRows(limit, fill))).toString()
    }

    fun socket(body: String): String {
        val message = JSONObject(body)
        return when (message.getString("command")) {
            "add_to_queue" -> {
                val track = message.getString("uri")
                require(uri != null && track.startsWith("spotify:track:"))
                if (rejections > 0) {
                    rejections--
                    return """{"type":"error","message":"rejected"}"""
                }
                if (delayed) pending += { enqueue(track) } else enqueue(track)
                """{"type":"command_result","command":"add_to_queue"}"""
            }
            "skip_next" -> advance()
            "skip_prev" -> {
                current?.let { upcoming.add(0, it) }
                if (past.isNotEmpty()) current = past.removeAt(past.lastIndex)
                changed()
                snapshot()
            }
            "get_queue" -> window(message.optInt("limit"))
            "get_state" -> snapshot()
            else -> error("unexpected command")
        }
    }

    fun advance(): String {
        current?.let { past += it }
        val next = if (cycles) page[afterLastContextRow() % page.size] else repeated
        current = if (upcoming.isNotEmpty()) upcoming.removeAt(0) else next?.let { row(it, "context") }
        changed()
        positionMs = 0
        return snapshot()
    }

    // ------------------------------------------------------------ as the real one

    /** What happens on the socket after a Connect Play. Nothing about the place. */
    fun startLive(body: String, fromApp: Boolean = false): List<String> {
        active = true
        return if (play(body, fromApp) is SoloistEvent.Error) listOf("""{"type":"error","message":"playback_error"}""")
        else listOf(track(), changedTo("buffering"), changedTo("playing".takeUnless { paused } ?: "paused"), window())
    }

    private fun track() = """{"type":"track_changed","item":${item()}}"""
    private fun changedTo(status: String) = """{"type":"playback_changed","status":"$status"}"""
    private fun item() = uri?.let { """{"uri":"$it","decorations":{"identity":{"name":"Their ${it.substringAfterLast(':')}"},"playback":{"duration_ms":$durationMs}}}""" } ?: """{"uri":""}"""
    private val repeat get() = if (repeatTrack) "track" else if (repeatContext) "context" else "off"

    private fun fullState(): String {
        val status = if (uri == null) "idle" else if (paused) "paused" else "playing"
        return """{"type":"playback_state","status":"$status","is_active":$active,"item":${item()},"context":{"uri":"${calls(link)}"},""" +
            """"options":{"shuffle":$shuffle,"repeat":"$repeat"},"position":{"position_ms":$positionMs,""" +
            """"speed":${if (status == "playing") 1.0 else 0.0},"timestamp_ms":${System.currentTimeMillis()}}}"""
    }

    /** One command, answered with the events seen on the S25. */
    fun live(body: String): List<String> {
        val message = JSONObject(body)
        val command = message.getString("command")
        val result = """{"type":"command_result","command":"$command"}"""
        return when (command) {
            "get_state" -> listOf(fullState())
            // Only the first ten have a name, however many it is asked for.
            "get_queue" -> listOf(JSONObject(window(message.optInt("limit"))).also { all ->
                for (side in listOf("previous", "upcoming")) all.getJSONArray(side).let { rows ->
                    for (i in 0 until minOf(rows.length(), 10)) rows.getJSONObject(i).getJSONObject("item").let { song ->
                        song.put("decorations", JSONObject().put("identity", JSONObject().put("name", "Their ${song.getString("uri").substringAfterLast(':')}")))
                    }
                }
            }.toString())
            "get_auth_state" -> emptyList()
            "pause", "play" -> {
                paused = command == "pause"
                if (uri == null) listOf(result) else listOf(result, changedTo(if (paused) "paused" else "playing"))
            }
            "seek" -> {
                positionMs = message.getLong("position_ms")
                listOf(result)
            }
            "set_repeat_track", "set_repeat_context" -> {
                val on = message.getBoolean("enabled")
                if (command == "set_repeat_track") repeatTrack = on else repeatContext = on
                repeated = link.takeIf { repeatContext && it.startsWith("spotify:track:") }
                // Spotify's choices come after the end, and a repeating list has none.
                upcoming.removeAll { it.source == "autoplay" }
                if (!repeatContext) upcoming += List(autoplay) { row("spotify:track:auto$it", "autoplay") }
                changed()
                listOf(result, fullState())
            }
            "set_shuffle" -> {
                shuffle = message.getBoolean("enabled")
                reorder()
                listOf(result, fullState())
            }
            "add_to_queue" -> listOf(socket(body), window())
            "skip_next", "skip_prev" -> {
                socket(body)
                listOf(result) + moved()
            }
            else -> listOf(result)
        }
    }

    private fun moved() = if (uri == null) listOf("""{"type":"track_changed","item":null}""", changedTo("idle"))
        else listOf(track(), window())

    private fun reorder() {
        if (page.isEmpty()) return
        val now = current?.takeIf { it.source == "context" }?.uri ?: return
        val theirs = catalog[link] ?: page.sorted()
        page = if (shuffle) listOf(now) + (theirs - now).shuffled(random) else theirs
        val rest = upcoming.filter { it.source == "queue" }
        val tail = upcoming.filter { it.source == "autoplay" }
        upcoming.clear()
        upcoming += rest + page.drop(page.indexOf(now) + 1).map { row(it, "context") } + tail
        changed()
    }

    /** Somebody chooses [uris] on a PC, which says nothing of shuffle and repeat. */
    fun pcPlays(uris: List<String>, link: String = "spotify:playlist:pc", at: Int = 0): List<String> {
        catalog[link] = uris
        val (repeatedAll, shuffled) = repeatContext to shuffle
        val play = dev.lelonio.square.playback.soloist.SoloistPlayRequest(uris, at, 0, false, link)
        val body = JSONObject(SoloistMessages.connectPlay(play))
        body.getJSONObject("command").getJSONObject("options").remove("player_options_override")
        return startLive(body.toString()).also { check(repeatContext == repeatedAll && shuffle == shuffled) }
    }

    /** Somebody takes [uri] out of the queue from another device. */
    fun takeOut(uri: String): List<String> {
        upcoming.removeAt(upcoming.indexOfFirst { it.uri == uri })
        changed()
        return listOf(window())
    }

    val sounding get() = !paused && uri != null

    /** [ms] of music: the song ends by itself, and what follows is in the queue or nowhere. */
    fun tick(ms: Long): List<String> {
        if (paused || uri == null) return emptyList()
        positionMs += ms
        if (positionMs < durationMs) return emptyList()
        if (repeatTrack) {
            positionMs -= durationMs
            return emptyList()
        }
        advance()
        return moved()
    }

    fun state(): SoloistEvent = requireNotNull(SoloistMessages.parse(snapshot()))
    fun start(body: String, receive: (String) -> Unit) {
        val old = positionMs
        play(body, fromApp = true)
        receive("""{"type":"playback_state","status":"idle","is_active":$active,"position":{"position_ms":$old}}""")
        if (uri == null) return
        receive("""{"type":"track_changed","item":{"uri":"$uri"}}""")
        receive("""{"type":"playback_changed","status":"buffering"}""")
        receive(snapshot())
        receive(window())
    }

    fun snapshot() = if (uri == null) """{"type":"playback_state","status":"idle","is_active":$active,"item":{"uri":""},"position":{"position_ms":$positionMs,"speed":0.0}}"""
        else """{"type":"playback_state","status":"${if (paused) "paused" else "playing"}","is_active":$active,"item":{"uri":"$uri"},"position":{"position_ms":$positionMs,"speed":${if (paused) 0.0 else 1.0},"timestamp_ms":${System.currentTimeMillis()}}}"""

    companion object {
        /** In every playlist of Spotify's that the app's copy is without. */
        const val THEIRS = "spotify:track:lost9999"
    }
}
