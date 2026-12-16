// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

/**
 * One replacement of the *upcoming* queue. A track URI is not an occurrence
 * identifier. Each Play has its own UID namespace, retained across retries.
 * A new Play can find our remaining rows even if the player was recreated.
 * Never remove an untagged user row, even one with the same URI.
 */
internal class SoloistQueuePlan(
    private val current: String,
    private val single: Boolean,
    private val tail: List<String>,
) {
    private val prefix = OWNER + UUID.randomUUID().toString() + "-"
    private val rows = tail.mapIndexed { index, uri ->
        buildJsonObject {
            put("uri", uri)
            put("uid", prefix + index)
            put("provider", "queue")
            put("metadata", buildJsonObject { put("is_queued", "true") })
        }
    }

    private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.content

    data class Edit(val device: String, val body: String?, val received: Int)

    /**
     * Null means the cluster is still on a different device or selection.
     * A null body means the cluster itself confirms the complete replacement.
     * WebSocket broadcasts cannot certify this, even for short lists.
     */
    fun inspect(raw: String?, device: String?): Edit? {
        if (raw == null || device.isNullOrBlank()) return null
        val snapshot = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
        if (snapshot.string("device") != device) return null
        val now = snapshot["current"] as? JsonObject ?: return null
        // The cluster may advance before the socket announces the second
        // A in A-A-B. Do not put that already consumed A back in front.
        if (now.string("uri") != current || now.string("uid")?.startsWith(prefix) == true) return null
        val revision = snapshot.string("queue_revision") ?: return null
        val previous = snapshot["prev_tracks"] as? JsonArray ?: return null
        val next = (snapshot["next_tracks"] as? JsonArray)?.map { it as? JsonObject ?: return null } ?: return null
        val other = next.filterNot {
            it.string("uid")?.startsWith(OWNER) == true ||
                single && it.string("provider") == "context" && it.string("uri") == current &&
                (it["metadata"] as? JsonObject)?.string("is_queued") != "true"
        }
        // Some devices regenerate trailing context copies. Only our own
        // occurrences and their order certify a non-empty tail.
        val expectedSize = if (rows.isEmpty()) other.size == next.size
            else next.count { it.string("uid")?.startsWith(OWNER) == true } == rows.size
        val matches = expectedSize && rows.indices.all { i ->
            next[i].string("uid") == prefix + i && next[i].string("uri") == tail[i]
        }
        if (matches) return Edit(device, null, next.size)
        val command = buildJsonObject {
            put("command", buildJsonObject {
                put("endpoint", "set_queue")
                put("queue_revision", revision)
                put("prev_tracks", previous)
                put("next_tracks", JsonArray(rows + other))
                put("logging_params", buildJsonObject {})
            })
        }
        return Edit(device, command.toString(), next.size)
    }

    private companion object {
        const val OWNER = "fluidify-s2-"
    }
}
