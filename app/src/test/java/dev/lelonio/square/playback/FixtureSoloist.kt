// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import dev.lelonio.square.playback.soloist.SoloistEvent
import dev.lelonio.square.playback.soloist.SoloistMessages
import org.json.JSONArray
import org.json.JSONObject

/** Device state is derived solely from wire messages. No access to the app timeline. */
internal class FixtureSoloist(
    private val keepUserQueue: Boolean = true,
    private val contextCopies: Int = 1,
    var repeatContext: Boolean = false,
    var repeatTrack: Boolean = false,
    var shuffle: Boolean = false,
    private val acceptUnlinked: Boolean = false,
    var delayed: Boolean = false,
    var rejections: Int = 0,
    var rewriteUids: Boolean = false,
    var setQueue: SetQueue = SetQueue.ACCEPT,
    var checkRevision: Boolean = true,
    var active: Boolean = false,
) {
    enum class SetQueue { ACCEPT, REJECT, IGNORE }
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
    private fun row(uri: String, source: String) = Row(uri, "device-${++uid}", source)

    fun play(body: String): SoloistEvent {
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
        val page = List(tracks.length()) { tracks.getJSONObject(it).getString("uri") }
        var index = options.getJSONObject("skip_to").getInt("track_index")
        val resolved = when {
            link.isEmpty() -> if (acceptUnlinked) page else emptyList()
            context.optString("url") != "context://$link" -> return SoloistEvent.Error("playback_error")
            link.startsWith("spotify:playlist:") || link.startsWith("spotify:album:") -> page
            link == page[index] -> {
                index = 0
                List(contextCopies) { link }
            }
            else -> return SoloistEvent.Error("playback_error")
        }.map { row(it, "context") }
        this.page = if (link.startsWith("spotify:playlist:") || link.startsWith("spotify:album:")) page else emptyList()
        past.clear()
        past += resolved.take(index)
        current = resolved.getOrNull(index)
        upcoming.removeAll { !keepUserQueue || it.source != "queue" }
        upcoming += resolved.drop(index + 1)
        revision++
        if (current != null) positionMs = options.getLong("seek_to")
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
        upcoming.remove(row)
        if (op == "move") upcoming.add(
            upcoming.indexOfFirst { it.uid == before }.takeIf { it >= 0 } ?: upcoming.size, row)
        revision++
        return true
    }

    fun cluster(): String = JSONObject().put("device", visibleDevice).put("current", current?.connect())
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
        if (setQueue == SetQueue.IGNORE) return true
        if (rejections > 0) {
            rejections--
            return false
        }
        fun rows(name: String): List<Row> {
            val rows = command.getJSONArray(name)
            return List(rows.length()) {
                val entry = rows.getJSONObject(it)
                val provider = entry.getString("provider")
                val id = if (rewriteUids && provider == "queue") "q${++uid}" else entry.getString("uid")
                Row(entry.getString("uri"), id, provider, entry.optJSONObject("metadata"))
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
                revision++
            }
        }
        if (delayed) pending += change else change()
        return true
    }

    fun flush() {
        pending.toList().forEach { it() }
        pending.clear()
    }

    fun enqueue(uri: String) {
        upcoming.add(upcoming.indexOfFirst { it.source != "queue" }.takeIf { it >= 0 } ?: upcoming.size, row(uri, "queue"))
        revision++
    }

    fun window(limit: Int = 10, fill: Boolean = true): String {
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
                revision++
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
        revision++
        positionMs = 0
        return snapshot()
    }

    fun state(): SoloistEvent = requireNotNull(SoloistMessages.parse(snapshot()))
    fun start(body: String, receive: (String) -> Unit) {
        val old = positionMs
        play(body)
        receive("""{"type":"playback_state","status":"idle","is_active":$active,"position":{"position_ms":$old}}""")
        if (uri == null) return
        receive("""{"type":"track_changed","item":{"uri":"$uri"}}""")
        receive("""{"type":"playback_changed","status":"buffering"}""")
        receive(snapshot())
        receive(window())
    }

    fun snapshot() = if (uri == null) """{"type":"playback_state","status":"idle","is_active":$active,"item":{"uri":""},"position":{"position_ms":$positionMs,"speed":0.0}}"""
        else """{"type":"playback_state","status":"${if (paused) "paused" else "playing"}","is_active":$active,"item":{"uri":"$uri"},"position":{"position_ms":$positionMs,"speed":${if (paused) 0.0 else 1.0},"timestamp_ms":${System.currentTimeMillis()}}}"""
}
