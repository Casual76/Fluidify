// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import dev.lelonio.square.playback.soloist.SoloistEvent
import dev.lelonio.square.playback.soloist.SoloistMessages
import org.json.JSONObject

/** S25, 16 December. This device only knows its Connect JSON and socket commands. */
internal class FixtureSoloist {
    var positionMs = 0L
    var uri: String? = null
    var queue = emptyList<String>()
    private var index = 0

    fun play(body: String): SoloistEvent {
        val command = JSONObject(body).getJSONObject("command")
        val context = command.getJSONObject("context")
        val link = context.optString("uri")
        val tracks = context.getJSONArray("pages").getJSONObject(0).getJSONArray("tracks")
        val options = command.getJSONObject("options")
        val page = List(tracks.length()) { tracks.getJSONObject(it).getString("uri") }
        index = options.getJSONObject("skip_to").getInt("track_index")
        queue = when {
            link.isEmpty() -> emptyList()
            context.optString("url") != "context://$link" -> return SoloistEvent.Error("playback_error")
            link.startsWith("spotify:playlist:") -> page
            link == page[index] -> {
                index = 0
                if (page.size > 1) List(3) { link } else listOf(link)
            }
            else -> return SoloistEvent.Error("playback_error")
        }
        uri = queue.getOrNull(index)
        positionMs = options.getLong("seek_to")
        return state()
    }

    fun socket(body: String): String {
        val message = JSONObject(body)
        return when (message.getString("command")) {
            "add_to_queue" -> {
                val track = message.getString("uri")
                require(uri != null && track.startsWith("spotify:track:"))
                queue = queue + track
                """{"type":"command_result","command":"add_to_queue"}"""
            }
            "get_queue" -> {
                val entries = queue.drop(index + 1).joinToString(",") { """{"source":"queue","item":{"uri":"$it"}}""" }
                """{"type":"queue_changed","upcoming":[$entries]}"""
            }
            else -> error("unexpected command")
        }
    }

    fun advance(): String {
        uri = queue[++index]
        positionMs = 0
        return snapshot()
    }

    fun state(): SoloistEvent = requireNotNull(SoloistMessages.parse(snapshot()))
    fun snapshot() = if (uri == null) """{"type":"playback_state","status":"idle","item":{"uri":""}}"""
        else """{"type":"playback_state","status":"playing","item":{"uri":"$uri"},"position":{"position_ms":$positionMs,"speed":1.0,"timestamp_ms":${System.currentTimeMillis()}}}"""
}
