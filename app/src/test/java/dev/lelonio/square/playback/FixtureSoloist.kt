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
) {
    private data class Row(val uri: String, val uid: String, val source: String) {
        fun wire() = JSONObject().put("source", source).put("uid", uid).put("item", JSONObject().put("uri", uri))
        fun connect() = JSONObject().put("provider", source).put("uid", uid).put("uri", uri)
    }

    var positionMs = 0L
    private var repeated: String? = null
    private var revision = 0
    private var uid = 0
    private val past = mutableListOf<Row>()
    private var current: Row? = null
    private val upcoming = mutableListOf<Row>()
    private val pending = mutableListOf<() -> Unit>()
    val uri get() = current?.uri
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
            link.startsWith("spotify:playlist:") -> page
            link == page[index] -> {
                index = 0
                List(contextCopies) { link }
            }
            else -> return SoloistEvent.Error("playback_error")
        }.map { row(it, "context") }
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
        val link = repeated ?: return upcoming
        val size = when {
            limit == 0 -> 80
            upcoming.isEmpty() -> minOf(3, limit)
            else -> limit
        }
        val copies = if (fill) (size - upcoming.size).coerceAtLeast(0) else 0
        return upcoming + List(copies) { Row(link, "repeat-$it", "context") }
    }

    fun cluster(): String = JSONObject().put("device", visibleDevice).put("current", current?.connect())
        .put("queue_revision", revision.toString()).put("prev_tracks", JSONArray(past.map { it.connect() }))
        .put("next_tracks", JSONArray(upcomingRows(0, true).take(80).map { it.connect() })).toString()

    fun replace(target: String, body: String): Boolean {
        require(target == device)
        replacements += body
        val command = JSONObject(body).getJSONObject("command")
        require(command.getString("endpoint") == "set_queue")
        val expected = command.getString("queue_revision")
        if (rejections > 0) {
            rejections--
            return false
        }
        val next = command.getJSONArray("next_tracks")
        val change = {
            if (expected == revision.toString()) {
                upcoming.clear()
                repeat(next.length()) {
                    val entry = next.getJSONObject(it)
                    upcoming += Row(entry.getString("uri"), entry.getString("uid"), entry.getString("provider"))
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
            "get_queue" -> window(message.optInt("limit"))
            "get_state" -> snapshot()
            else -> error("unexpected command")
        }
    }

    fun advance(): String {
        current?.let { past += it }
        current = if (upcoming.isNotEmpty()) upcoming.removeAt(0) else repeated?.let { row(it, "context") }
        revision++
        positionMs = 0
        return snapshot()
    }

    fun state(): SoloistEvent = requireNotNull(SoloistMessages.parse(snapshot()))
    fun snapshot() = if (uri == null) """{"type":"playback_state","status":"idle","is_active":true,"item":{"uri":""},"position":{"position_ms":$positionMs,"speed":0.0}}"""
        else """{"type":"playback_state","status":"playing","item":{"uri":"$uri"},"position":{"position_ms":$positionMs,"speed":1.0,"timestamp_ms":${System.currentTimeMillis()}}}"""
}
