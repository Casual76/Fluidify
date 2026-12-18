// SPDX-License-Identifier: GPL-3.0-or-later
// Soloist's local WebSocket API as Spotify documents it
// (developer.spotify.com/documentation/soloist/reference/websocket-api, read
// 3 December 2026). The events Square reads (SoloistEngine.onEvent, fa0666d7,
// 73158056, 6de91320) are the same.
package dev.lelonio.square.playback.soloist

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** Where a song is, as Soloist reckons it: [positionMs] at [timestampMs] (epoch), moving at [speed] (0: still). */
data class SoloistPosition(val positionMs: Long, val timestampMs: Long, val speed: Double)

/** A track, an episode, a playlist… as Soloist names it. */
data class SoloistEntity(
    val uri: String,
    val type: String,
    val name: String?,
    val durationMs: Long?,
    val coverUrl: String?,
    val artists: List<String>,
    val album: String?,
    /** One for each of [artists], null where Soloist doesn't say it. */
    val artistUris: List<String?> = emptyList(),
    val albumUri: String? = null,
)

data class SoloistOptions(val shuffle: Boolean?, val repeat: String?, val smartShuffle: Boolean?)

/** One entry of Soloist's queue; [provider] is Spotify's mark (Smart Shuffle's recommendations, S7). */
data class SoloistQueueEntry(val uid: String?, val source: String?, val item: SoloistEntity?, val provider: String? = null)

/** One message from Soloist's WebSocket. Unknown types are [Other], never an error. */
sealed interface SoloistEvent {
    data class AuthState(val loggedIn: Boolean, val active: Boolean?, val deviceName: String?) : SoloistEvent

    data class PlaybackState(
        val status: String?,
        val item: SoloistEntity?,
        val context: SoloistEntity?,
        val position: SoloistPosition?,
        /** 0..100 */
        val volume: Int?,
        val active: Boolean?,
        val options: SoloistOptions?,
    ) : SoloistEvent

    data class TrackChanged(val item: SoloistEntity?) : SoloistEvent

    data class PlaybackChanged(val status: String) : SoloistEvent

    data class VolumeChanged(val volume: Int) : SoloistEvent

    data class DeviceChanged(val active: Boolean?, val deviceName: String?) : SoloistEvent

    data class ContextChanged(val context: SoloistEntity?) : SoloistEvent

    data class OptionsChanged(val options: SoloistOptions) : SoloistEvent

    data class PositionSync(val position: SoloistPosition) : SoloistEvent

    data class QueueChanged(val previous: List<SoloistQueueEntry>, val upcoming: List<SoloistQueueEntry>) : SoloistEvent

    data class CommandResult(val command: String) : SoloistEvent

    data class Error(val message: String) : SoloistEvent

    data class Other(val type: String) : SoloistEvent
}

object SoloistMessages {
    private val json = Json { ignoreUnknownKeys = true }

    /** The event in [text]; null when it is not a JSON object with a type. */
    fun parse(text: String): SoloistEvent? {
        val root = runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
        val type = root.str("type") ?: return null
        return when (type) {
            "auth_state" -> SoloistEvent.AuthState(root.bool("logged_in") ?: false, root.bool("is_active"), root.str("device_name"))
            "playback_state" -> SoloistEvent.PlaybackState(
                status = root.str("status"),
                item = root.obj("item")?.let(::entity)?.takeIf { it.uri.isNotBlank() },
                context = root.obj("context")?.let(::entity),
                position = root.obj("position")?.let(::position),
                volume = root.num("volume")?.toInt()?.coerceIn(0, 100),
                active = root.bool("is_active"),
                options = root.obj("options")?.let(::options),
            )
            "track_changed" -> SoloistEvent.TrackChanged(root.obj("item")?.let(::entity)?.takeIf { it.uri.isNotBlank() })
            "playback_changed" -> SoloistEvent.PlaybackChanged(root.str("status") ?: "idle")
            "volume_changed" -> root.num("volume")?.let { SoloistEvent.VolumeChanged(it.toInt().coerceIn(0, 100)) }
                ?: SoloistEvent.Other(type)
            "device_changed" -> SoloistEvent.DeviceChanged(root.bool("is_active"), root.str("device_name"))
            "context_changed" -> SoloistEvent.ContextChanged(root.obj("context")?.let(::entity))
            "options_changed" -> root.obj("options")?.let { SoloistEvent.OptionsChanged(options(it)) } ?: SoloistEvent.Other(type)
            "position_sync" -> root.obj("position")?.let(::position)?.let { SoloistEvent.PositionSync(it) } ?: SoloistEvent.Other(type)
            "queue_changed" -> SoloistEvent.QueueChanged(entries(root["previous"]), entries(root["upcoming"]))
            "command_result" -> SoloistEvent.CommandResult(root.str("command") ?: "")
            "error" -> SoloistEvent.Error(root.str("message") ?: "")
            else -> SoloistEvent.Other(type)
        }
    }

    private fun entity(o: JsonObject): SoloistEntity {
        val decorations = o.obj("decorations")
        val covers = (decorations?.obj("visual_identity")?.get("cover") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val cover = listOf("large", "xlarge", "default", "small").firstNotNullOfOrNull { size ->
            covers.firstOrNull { it.str("size") == size }?.str("url")
        } ?: covers.firstOrNull()?.str("url")
        val creators = (decorations?.get("creators") as? JsonArray).orEmpty().mapNotNull { creator ->
            (creator as? JsonObject)?.let { c ->
                (c.obj("identity")?.str("name") ?: c.obj("decorations")?.obj("identity")?.str("name") ?: c.str("name"))?.let { it to c.str("uri") }
            }
        }
        return SoloistEntity(
            uri = o.str("uri").orEmpty(),
            type = o.str("entity_type") ?: "unknown",
            name = decorations?.obj("identity")?.str("name"),
            durationMs = decorations?.obj("playback")?.num("duration_ms")?.toLong(),
            coverUrl = cover,
            artists = creators.map { it.first },
            album = decorations?.obj("parent")?.obj("entity")?.let {
                it.obj("decorations")?.obj("identity")?.str("name") ?: it.obj("identity")?.str("name")
            },
            artistUris = creators.map { it.second }.takeIf { uris -> uris.any { it != null } }.orEmpty(),
            albumUri = decorations?.obj("parent")?.obj("entity")?.str("uri"),
        )
    }

    private fun position(o: JsonObject): SoloistPosition? {
        val at = o.num("position_ms") ?: return null
        return SoloistPosition(at.toLong(), o.num("timestamp_ms")?.toLong() ?: 0L, o.num("speed") ?: 1.0)
    }

    private fun options(o: JsonObject): SoloistOptions = SoloistOptions(
        shuffle = o.bool("shuffle"),
        repeat = o.str("repeat"),
        smartShuffle = o.obj("modes")?.str("context_enhancement")?.let { it == "RECOMMENDATION" },
    )

    private fun entries(element: JsonElement?): List<SoloistQueueEntry> =
        (element as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.map {
            SoloistQueueEntry(it.str("uid"), it.str("source"), it.obj("item")?.let(::entity), it.obj("metadata")?.str("provider"))
        }

    // ------------------------------------------------------------ commands

    private fun command(name: String, fields: JsonObject.() -> JsonObject = { this }): String = buildJsonObject {
        put("type", "command")
        put("command", name)
    }.let { base -> JsonObject(base + fields(JsonObject(emptyMap()))) }.toString()

    fun getAuthState() = command("get_auth_state")
    fun getState() = command("get_state")

    /** The whole queue ([limit] 0), not the ten a broadcast carries. */
    fun getQueue(limit: Int = 0) = command("get_queue") { field("limit", JsonPrimitive(limit.coerceAtLeast(0))) }
    fun play(uri: String? = null) = command("play") { if (uri != null) field("uri", JsonPrimitive(uri)) else this }
    fun pause() = command("pause")
    fun skipNext() = command("skip_next")
    fun skipPrevious() = command("skip_prev")
    fun seek(positionMs: Long) = command("seek") { field("position_ms", JsonPrimitive(positionMs.coerceAtLeast(0))) }

    /** [volume] 0..100, Soloist's scale. */
    fun setVolume(volume: Int) = command("set_volume") { field("volume", JsonPrimitive(volume.coerceIn(0, 100))) }
    fun setShuffle(enabled: Boolean) = command("set_shuffle") { field("enabled", JsonPrimitive(enabled)) }

    /** Spotify's three repeat modes as Soloist's two switches, in the documented order. */
    fun setRepeat(mode: String): List<String> = when (mode) {
        "context" -> listOf(repeatTrack(false), repeatContext(true))
        "track" -> listOf(repeatContext(false), repeatTrack(true))
        else -> listOf(repeatTrack(false), repeatContext(false))
    }

    private fun repeatTrack(on: Boolean) = command("set_repeat_track") { field("enabled", JsonPrimitive(on)) }
    private fun repeatContext(on: Boolean) = command("set_repeat_context") { field("enabled", JsonPrimitive(on)) }

    /**
     * Spotify Connect's `play` for Soloist's device, sent through librespot
     * (Square's SoloistEngine.playBody, fa0666d7): the list as the context's
     * one page, the song to start at, where, and whether paused. For an
     * internal queue use the selected track as the link for this command
     * only. A track link resolves to that track regardless of the page on
     * Soloist. The player replaces the managed tail via Connect after
     * the selected track is confirmed. Commands come from
     * Fluidify (`feature_identifier`), as the plan chose: honest, not passed
     * off as Spotify's own apps.
     */
    fun connectPlay(request: SoloistPlayRequest, linkInternalTrack: Boolean = request.linkInternalTrack): String {
        val selected = request.index.coerceIn(0, request.uris.lastIndex.coerceAtLeast(0))
        val track = request.uris.getOrNull(selected)
        val real = SoloistContexts.spotifyContext(request.contextUri)
        val single = real == null && linkInternalTrack
        val context = real ?: requireNotNull(track?.takeIf { it.isNotBlank() }) {
            "Missing Soloist play context and track"
        }.takeIf { single }
        val tracks = if (single) listOfNotNull(track) else request.uris
        val index = if (single) 0 else selected
        return buildJsonObject {
            put("command", buildJsonObject {
                put("endpoint", "play")
                put("context", buildJsonObject {
                    if (context != null) {
                        put("uri", context)
                        put("url", "context://$context")
                    }
                    put("metadata", buildJsonObject {})
                    put("pages", JsonArray(listOf(buildJsonObject {
                        put("tracks", JsonArray(tracks.map { uri -> buildJsonObject { put("uri", uri) } }))
                    })))
                })
                put("play_origin", buildJsonObject {
                    put("feature_identifier", "fluidify")
                    put("feature_version", "1")
                })
                put("options", buildJsonObject {
                    put("skip_to", buildJsonObject {
                        put("track_index", index)
                        // Connect prefers a URI, which would pick the first copy after an edit.
                        if (track != null && tracks.indexOf(track) == tracks.lastIndexOf(track)) {
                            put("track_uri", track)
                        }
                    })
                    put("seek_to", request.positionMs.coerceAtLeast(0))
                    put("initially_paused", request.paused)
                    // A missing flag retains the previous device setting. In
                    // particular, context repeat loops a one-track page forever.
                    val repeat = request.orderedRepeat ?: request.repeatMode
                    put("player_options_override", buildJsonObject {
                        put("shuffling_context", real != null && request.orderedRepeat == null && request.shuffleContext)
                        put("repeating_context", (!single || request.uris.size == 1) && repeat == androidx.media3.common.Player.REPEAT_MODE_ALL)
                        put("repeating_track", repeat == androidx.media3.common.Player.REPEAT_MODE_ONE)
                    })
                })
            })
        }.toString()
    }

    fun addToQueue(uri: String) = command("add_to_queue") { field("uri", JsonPrimitive(uri)) }
    fun activate() = command("activate")
    fun deactivate() = command("deactivate")

    private fun JsonObject.field(key: String, value: JsonElement) = JsonObject(this + (key to value))
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
    private fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.let { it.longOrNull?.toDouble() ?: it.doubleOrNull }
    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
}
