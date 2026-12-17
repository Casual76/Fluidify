// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import dev.lelonio.square.playback.ConnectName
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Every line from Soloist, scrubbed and kept in a private file: **test builds only**
 * (14/12). Its page shows its words cleaned ([SoloistScrub]); this is what
 * tells, at the next try on a phone, why something did not happen:
 *
 *     adb shell run-as dev.pampa.fluidify.e4 cat files/soloist/soloist.log
 *
 * Only a debuggable `.e4` build writes it ([allowed]): `run-as` reads nothing
 * from any other build, and a release build never has the file (the engine
 * deletes one it finds). Forgetting the pairing,
 * signing out or changing account deletes it too. The Connect trace only
 * includes playback fields; a song is `#1`, `#2`… in the order the log met it,
 * never a title or an identifier. Past one megabyte the file becomes
 * `soloist.log.1` and a new one starts.
 */
class SoloistFullLog(private val home: File, private val maxBytes: Long = MAX_BYTES) {
    private var out: FileOutputStream? = null
    private var size = 0L

    /** Moved on by [delete]: what a run started before writes after it is dropped (review of 14/12). */
    private var epoch = 0L

    val file: File get() = File(home, NAME)
    val previous: File get() = File(home, "$NAME.1")

    /** The current epoch, for a run to write with: see [line]. */
    @Synchronized
    fun epoch(): Long = epoch

    // Build the trace from typed playback fields. Never copy a raw socket
    // response, a personal collection URI, user-supplied names or error text.
    private val media = Regex("spotify:(track|episode):[a-zA-Z0-9]+")
    private val names = HashMap<String, String>()
    @Synchronized
    private fun publicUri(uri: String) =
        if (media.matches(uri)) names.getOrPut(uri) { "#${names.size + 1}" } else "[hidden]"

    /** Its kind, and a number as a song's: enough to tell our list from another. */
    private fun publicContext(uri: String): String {
        val kind = uri.split(':').firstOrNull { it in listOf("station", "playlist", "album", "artist", "track", "episode", "show", "collection") }
        return "${kind ?: "other"} " + names.getOrPut(uri) { "#${names.size + 1}" }
    }

    internal fun play(request: SoloistPlayRequest, link: Boolean, since: Long) {
        val safe = request.copy(
            uris = request.uris.map(::publicUri),
            contextUri = SoloistContexts.spotifyContext(request.contextUri)?.let(::publicUri),
        )
        val variant = if (SoloistContexts.spotifyContext(request.contextUri) != null) "context" else if (link) "ON" else "OFF"
        mark("S2 Play $variant index=${request.index} size=${request.uris.size} " +
            SoloistMessages.connectPlay(safe, link), since)
    }

    internal fun reply(event: SoloistEvent, since: Long) {
        val body = buildJsonObject {
            fun status(value: String?) {
                if (value in listOf("playing", "paused", "idle", "buffering")) put("status", value)
            }
            fun tracks(entries: List<SoloistQueueEntry>) =
                JsonArray(entries.map { JsonPrimitive(publicUri(it.item?.uri.orEmpty())) })
            when (event) {
                is SoloistEvent.PlaybackState -> {
                    put("type", "playback_state")
                    status(event.status)
                    event.active?.let { put("is_active", it) }
                    event.position?.let { put("position_ms", it.positionMs) }
                    event.item?.let { put("uri", publicUri(it.uri)) }
                    event.context?.uri?.takeIf { it.isNotEmpty() }?.let { put("context", publicContext(it)) }
                }
                is SoloistEvent.QueueChanged -> {
                    put("type", "queue_changed")
                    put("previous", tracks(event.previous))
                    put("upcoming", tracks(event.upcoming))
                    put("sources", JsonArray(event.upcoming.map {
                        JsonPrimitive(it.source?.takeIf { value -> value in listOf("context", "queue", "autoplay") } ?: "unknown")
                    }))
                }
                is SoloistEvent.TrackChanged -> {
                    put("type", "track_changed")
                    event.item?.let { put("uri", publicUri(it.uri)) }
                }
                is SoloistEvent.PlaybackChanged -> {
                    put("type", "playback_changed")
                    status(event.status)
                }
                is SoloistEvent.Error -> {
                    put("type", "error")
                    listOf("playback_error", "failed to parse playlist link", "rejecting play request")
                        .firstOrNull { it in event.message }?.let { put("reason", it) }
                }
                is SoloistEvent.CommandResult -> {
                    if (event.command !in listOf("play", "get_state", "get_queue", "seek", "pause", "add_to_queue")) return
                    put("type", "command_result")
                    put("command", event.command)
                }
                // Never seen on the S25: that it came at all is worth a line, once.
                else -> {
                    val type = when (event) {
                        is SoloistEvent.PositionSync -> "position_sync"
                        is SoloistEvent.OptionsChanged -> "options_changed"
                        is SoloistEvent.ContextChanged -> "context_changed"
                        is SoloistEvent.DeviceChanged -> "device_changed"
                        is SoloistEvent.VolumeChanged -> "volume_changed"
                        is SoloistEvent.Other -> event.type.takeIf { it.matches(Regex("[a-z_]{1,40}")) } ?: "unknown"
                        else -> return
                    }
                    if (!rare.add(type)) return
                    put("type", type)
                }
            }
        }
        mark("S2 Soloist $body", since)
    }
    private val rare = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** A line of the app's own, between Soloist's: a start, an exit. Dropped if [since] is an epoch before a [delete]. */
    @Synchronized
    fun mark(text: String, since: Long? = null) {
        if (since == null || since == epoch) write("==== ${stamp()} $text")
    }

    /**
     * One of Soloist's lines. Dropped if [since] is an epoch before a [delete]: the reader of a
     * Soloist being stopped still has lines in hand when «Forget» deletes the file, and they must
     * not bring it back. The check and the write are one step, under the same lock as [delete].
     */
    @Synchronized
    fun line(text: String, since: Long? = null) {
        if (since == null || since == epoch) write(text)
    }

    @Synchronized
    fun close() {
        runCatching { out?.close() }
        out = null
    }

    @Synchronized
    fun delete() {
        epoch++
        names.clear()
        close()
        deleteIn(home)
    }

    private fun write(text: String) {
        runCatching {
            val bytes = (text + "\n").toByteArray(Charsets.UTF_8)
            if (out == null) open()
            if (size > 0 && size + bytes.size > maxBytes) {
                close()
                previous.delete()
                file.renameTo(previous)
                open()
            }
            val target = requireNotNull(out)
            target.write(bytes)
            target.flush()
            size += bytes.size
        }
    }

    private fun open(): FileOutputStream {
        home.mkdirs()
        val target = file
        size = if (target.isFile) target.length() else 0L
        return FileOutputStream(target, true).also { out = it }
    }

    private fun stamp(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())

    companion object {
        const val NAME = "soloist.log"
        const val MAX_BYTES = 1L * 1024 * 1024

        /** A debuggable test build (debug, `.e4`): never `release`, never `dev` (not debuggable, so no `run-as`). */
        fun allowed(debuggable: Boolean, packageName: String): Boolean =
            debuggable && ConnectName.isTestBuild(packageName)

        fun deleteIn(home: File) {
            File(home, NAME).delete()
            File(home, "$NAME.1").delete()
        }
    }
}
