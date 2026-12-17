// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import android.os.SystemClock
import kotlinx.serialization.json.*
import java.io.File
import java.util.UUID

private const val OWNER = "fluidify-s2-"
private const val LIMIT = 80

/** How long a delivered replacement may take to show up in Connect's picture. */
private const val REPLY_MS = 5_000L
private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
private val JsonObject.uri get() = string("uri").orEmpty()
private val JsonObject.uid get() = string("uid").orEmpty()
private val JsonObject.queued get() = string("provider") == "queue" ||
    (get("metadata") as? JsonObject)?.string("is_queued") == "true"
private fun digest(value: String) =
    java.security.MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).toHexString()
private val JsonObject.identity get() = digest("$uid\u0000$uri")

/** One immutable Connect read. Never infer completeness from a socket window. */
internal data class QueueSnapshot(
    val device: String,
    val current: JsonObject,
    val previous: JsonArray,
    val next: List<JsonObject>,
    val revision: String,
) {
    /** The user's queue comes before the context. With a context row at the
     * end of a full window every queued row is in sight, and 80 rows are what
     * a long or repeating playlist always has. Only a window that is full of
     * queued rows may hide others. */
    val cut get() = next.size >= LIMIT && next.last().queued
    val currentUri get() = current.uri

    fun manual(book: SoloistQueueBook) = next.filter { it.queued && !book.owns(it) }.map { it.uri }

    /** Connect follows the device with some delay: rows up to [playing], the
     * song really in front, have been played already. */
    fun after(playing: String?): QueueSnapshot {
        if (playing == currentUri) return this
        return copy(next = next.drop(next.indexOfFirst { it.uri == playing } + 1))
    }

    fun replace(rows: List<JsonObject>) = buildJsonObject {
        put("command", buildJsonObject {
            put("endpoint", "set_queue")
            put("queue_revision", revision)
            put("prev_tracks", previous)
            put("next_tracks", JsonArray(rows))
            put("logging_params", buildJsonObject {})
        })
    }.toString()

    companion object {
        fun read(raw: String?, device: String?): QueueSnapshot? {
            if (raw == null || device.isNullOrBlank()) return null
            val obj = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
            if (obj.string("device") != device) return null
            return QueueSnapshot(device, obj["current"] as? JsonObject ?: return null,
                obj["prev_tracks"] as? JsonArray ?: return null,
                (obj["next_tracks"] as? JsonArray)?.map { it as? JsonObject ?: return null } ?: return null,
                obj.string("queue_revision") ?: return null)
        }

        /** Why [read] makes nothing of [raw], in words for the private log. */
        fun problem(raw: String?, device: String): String {
            if (raw == null) return "no picture"
            val obj = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            val active = obj?.string("device")
            return when {
                obj != null && obj.isEmpty() -> "no song on any device"
                active == null || active == device -> "unreadable picture"
                active.isEmpty() -> "no active device"
                else -> "another device is active"
            }
        }
    }
}

/** The rows of a write, to be found in the window the WebSocket shows. */
internal class QueueRows(rows: List<JsonObject>, queued: Int) {
    private val queue = queued > 0
    private val uris = (if (queue) rows.take(queued) else rows).map { it.uri }

    /** The queued rows ahead are exactly those written. A window full of them
     * may hide others: 10 rows in a broadcast, 80 in an answer. */
    fun shownBy(window: List<SoloistQueueEntry>): Boolean {
        val ahead = window.takeWhile { it.source == "queue" || it.provider == "queue" }
        if (queue) return ahead.map { it.item?.uri } == uris && (window.size > ahead.size || window.size !in listOf(10, LIMIT))
        return ahead.isEmpty() && window.isEmpty() == uris.isEmpty() && window.zip(uris).all { (row, uri) -> row.item?.uri == uri }
    }
}

/** Per account and renderer, shared by successive players. Only the command
 * worker reads/writes the file. Store fingerprints, never raw account or track
 * data. A rewritten qN only identifies an occurrence together with its URI.
 * Save the proposed order before dispatch, so even the first read after a
 * restart can identify the result. No second write while delivery is unknown,
 * which lasts [REPLY_MS] from the end of the write: after that the proposal
 * only serves to recognize a late result, and stops nobody. */
internal class SoloistQueueBook(
    private val file: File,
    private val now: () -> Long = SystemClock::elapsedRealtime,
) {
    private var owned = emptySet<String>()
    private var expected = emptyList<String>()
    private var userCount = 0
    private var loaded = false
    private var before: String? = null
    private var writtenOver: QueueSnapshot? = null
    private var waitsUntil = 0L
    private val settled get() = before == null || now() >= waitsUntil
    private fun signature(rows: List<JsonObject>) = digest(rows.joinToString("\u0000") { it.uid + "\u0000" + it.uri })

    private fun load() {
        if (loaded) return
        val lines = if (file.exists()) file.readLines() else emptyList()
        owned = lines.filter { it.startsWith("+") }.map { it.drop(1) }.toSet()
        expected = lines.filter { it.startsWith("?") }.map { it.drop(1) }
        userCount = lines.firstOrNull()?.toIntOrNull() ?: 0
        before = lines.firstOrNull { it.startsWith("=") }?.drop(1)
        loaded = true
    }

    /** False while the outcome of the last write is unknown. */
    @Synchronized fun observe(snapshot: QueueSnapshot): Boolean {
        load()
        if (before == null) return true
        val rows = snapshot.next
        if (before == signature(rows)) return settled
        // Search the sent sequence only after a write. Before it, a user
        // occurrence of B next to C is still the user's, even on A-B-C.
        val hashes = rows.map { digest(it.uri) }
        val offset = if (expected.isEmpty()) 0 else hashes.windowed(expected.size).indexOf(expected)
        val candidates = when {
            offset >= 0 -> rows.drop(offset)
            snapshot.current.queued && digest(snapshot.current.uri) == expected.first() &&
                hashes.take(expected.size - 1) == expected.drop(1) -> listOf(snapshot.current) + rows
            else -> return settled
        }
        val auto = candidates.drop(userCount).take(expected.size - userCount)
        // A PC append changes the revision too. It does not acknowledge
        // removal of old occurrences, including rewritten ones.
        if (rows.any { owns(it) && it !in auto }) return settled
        if (auto.any { it.uid.isBlank() || !it.queued && !it.uid.startsWith(OWNER) }) return settled
        owned = auto.filter { it in rows }.map { it.identity }.toSet()
        rejected()
        return true
    }

    /** The last write has been recognized in the device's queue. */
    @Synchronized fun recognized() = before == null

    @Synchronized fun owns(row: JsonObject) =
        row.uid.startsWith(OWNER) || row.uid.isNotBlank() && row.identity in owned

    /** Connect still shows what it showed at the last write, which the device
     * may well have applied: nothing to write over again. */
    @Synchronized fun stale(snapshot: QueueSnapshot) = snapshot == writtenOver

    /** Whether songs of ours may be waiting on the device, when Connect has no picture of it. */
    @Synchronized fun mayHold(): Boolean {
        load()
        return owned.isNotEmpty() || before != null
    }

    /** None of our songs is left there. */
    @Synchronized fun cleaned() {
        if (owned.isEmpty()) return
        owned = emptySet()
        save()
    }

    @Synchronized fun begin(snapshot: QueueSnapshot, rows: List<JsonObject>, users: Int, generated: Int): Boolean {
        if (!settled) return false
        before = signature(snapshot.next)
        writtenOver = snapshot
        expected = rows.take(users + generated).map { digest(it.uri) }
        userCount = users
        waitsUntil = Long.MAX_VALUE
        save()
        return true
    }

    /** Connect has taken the write. */
    @Synchronized fun delivered() {
        waitsUntil = now() + REPLY_MS
    }

    @Synchronized fun rejected() {
        expected = emptyList()
        before = null
        writtenOver = null
        save()
    }

    private fun save() {
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.bufferedWriter().use { out ->
            out.appendLine(userCount.toString())
            before?.let { out.appendLine("=$it") }
            owned.forEach { out.appendLine("+$it") }
            expected.forEach { out.appendLine("?$it") }
        }
        check(temp.renameTo(file))
    }
}

/** Plan a single replacement or confirm one by rereading the cluster.
 * Keep manual rows first. [initial]: the first check of a selection, which also
 * carries the songs queued on the phone before the device had the song. Later
 * on they have gone already, and one missing there may have been taken out. */
internal class SoloistQueuePlan(
    val current: String,
    private val single: Boolean,
    val tail: List<String>,
    private val manual: List<String>,
    private val removed: List<String> = emptyList(),
    private val added: List<String> = emptyList(),
    private val keepWindow: Boolean = false,
    val initial: Boolean = false,
) {
    private val id = UUID.randomUUID().toString()
    private fun row(uri: String, uid: String) = buildJsonObject {
        put("uri", uri)
        put("uid", uid)
        put("provider", "queue")
        put("metadata", buildJsonObject { put("is_queued", "true") })
    }

    private data class Edit(
        val users: List<String>,
        val generated: Int,
        val rows: List<JsonObject>? = null,
        val unsafe: Boolean = false,
        val rewritten: Boolean = false,
        val append: List<String> = emptyList(),
    )

    // Confined to the serial command worker. Re-reading is safe even if the
    // renderer ignores revisions. Retrying an accepted write is not.
    private var sent = false
    private var appending: MutableList<String>? = null
    private var seenUsers = manual
    private var trace: SoloistQueueTrace? = null

    /** A replacement of this plan was recognized on the device: the protocol works here. */
    @Volatile var proven = false
        private set

    /** Why the last read was of no use. */
    @Volatile var problem: String? = null
        private set

    /** The rows last sent, and whether only the WebSocket showed them. */
    @Volatile var written: QueueRows? = null
        private set
    @Volatile var seenBySocket = false
        private set
    private var windowBefore: List<SoloistQueueEntry>? = null

    enum class Result { WAIT, SENT, CONFIRMED, REWRITTEN, REJECTED, UNSENT, IGNORED, TRUNCATED, CONFLICT }
    data class Report(val result: Result, val users: List<String>, val generated: Int)

    fun poll(engine: SoloistEngine, sender: SoloistQueueSender, valid: () -> Boolean): Report? {
        val device = engine.status.value.deviceId ?: return null
        fun read() = QueueSnapshot.read(sender.queueForEdit(), device)
        fun current() = valid() && device == engine.status.value.deviceId
        if (!current()) return null
        val book = engine.queueBook(device)
        val trace = trace ?: SoloistQueueTrace(engine, book).also { trace = it }
        val raw = sender.queueForEdit()
        val snapshot = QueueSnapshot.read(raw, device)
        problem = when {
            snapshot == null -> QueueSnapshot.problem(raw, device)
            snapshot.currentUri.isEmpty() -> "no song in front"
            snapshot.currentUri != this.current -> "another song in front"
            snapshot.current.uid.startsWith("$OWNER$id-") -> "a later copy in front"
            else -> null
        }
        problem?.let(trace::discarded)
        if (snapshot == null) {
            if (current()) engine.send(SoloistMessages.getQueue())
            return null
        }
        if (problem != null) return null
        val observed = book.observe(snapshot)
        trace.read(snapshot)
        if (!observed) {
            // A PC can append during an outstanding write. Remember what we
            // actually saw even if the receiver subsequently overwrites it.
            if (!sent) return null
            engine.send(SoloistMessages.getQueue())
            val users = snapshot.manual(book)
            if (users.size > seenUsers.size && users.take(seenUsers.size) == seenUsers) seenUsers = users
            return Report(Result.WAIT, seenUsers, 0)
        }
        val edit = inspect(snapshot, book)
        fun report(result: Result) = Report(result, seenUsers, edit.generated)
        if (sent && edit.users.take(seenUsers.size) != seenUsers) return report(Result.CONFLICT)
        seenUsers = edit.users
        if (edit.unsafe) return report(Result.TRUNCATED)
        // After the rows already queued and before the context, which is the
        // user's order, and it needs no replacement at all.
        val appending = appending ?: edit.append.toMutableList().also { appending = it }
        while (appending.isNotEmpty()) {
            if (!current() || !engine.send(SoloistMessages.addToQueue(appending.first()))) return null
            appending.removeAt(0)
        }
        proven = sent && book.recognized()
        if (edit.rows == null) {
            if (!single) book.cleaned()
            return report(if (edit.rewritten) Result.REWRITTEN else Result.CONFIRMED)
        }
        if (sent && !proven) {
            // Connect may take longer than Soloist itself to show the rows.
            val window = engine.socketQueue
            if (window == null || window === windowBefore || written?.shownBy(window) != true) return report(Result.IGNORED)
            proven = true
            seenBySocket = true
            return report(Result.CONFIRMED)
        }
        if (!sent && book.stale(snapshot)) {
            problem = "still the picture before the last set_queue"
            return null
        }
        // The cluster may have advanced during serialization. A revision
        // alone is insufficient on receivers that hash just the URIs.
        val body = snapshot.replace(edit.rows)
        if (read() != snapshot || !current()) return report(Result.WAIT)
        if (!book.begin(snapshot, edit.rows, edit.users.size, edit.generated)) return null
        trace.sending(snapshot, edit.rows, edit.users.size, edit.generated)
        written = QueueRows(edit.rows, edit.users.size + edit.generated)
        windowBefore = engine.socketQueue
        val accepted = current() && runCatching { sender.replaceQueue(device, body) }.getOrDefault(false)
        trace.delivered(accepted, sender)
        if (!accepted) {
            book.rejected()
            // An expired token, a device not listed yet, a queue changed in the
            // meantime, a slow network or a busy server say nothing about the
            // command itself.
            val status = sender.refusal()?.toIntOrNull()
            return report(if (status in 400..499 && status !in listOf(401, 404, 408, 409, 429)) Result.REJECTED else Result.UNSENT)
        }
        book.delivered()
        sent = true
        if (!current()) return null
        engine.send(SoloistMessages.getQueue())
        val after = read()
        if (after != null && after.currentUri == this.current && book.observe(after)) {
            trace.read(after)
            val result = inspect(after, book)
            if (result.rows == null && !result.unsafe && result.users == seenUsers) {
                proven = book.recognized()
                return Report(if (result.rewritten) Result.REWRITTEN else Result.CONFIRMED,
                    result.users, result.generated)
            }
        }
        return report(Result.SENT)
    }

    private fun inspect(snapshot: QueueSnapshot, book: SoloistQueueBook): Edit {
        val next = snapshot.next
        val (ours, rest) = next.partition(book::owns)
        val (queued, context) = rest.partition { it.queued }
        val users = queued.toMutableList()
        val copies = manual.toMutableList()
        if (!sent) for (uri in removed) {
            val index = users.indexOfFirst { it.uri == uri }
            if (index >= 0) users.removeAt(index)
        }
        // Multiset subtraction preserves deliberately repeated manual songs.
        if (!sent) added.forEach { copies.remove(it) }
        users.forEach { copies.remove(it.uri) }
        if (!sent) copies += added
        copies.forEachIndexed { index, uri -> users += row(uri, "fluidify-user-$id-$index") }
        val userUris = users.map { it.uri }
        // A real context with none of our songs needs no replacement: what is
        // missing is appended, once, and what the device has is left alone.
        if (!single && ours.isEmpty() && users.take(queued.size) == queued) {
            return Edit(userUris, 0, append = if (initial) copies else emptyList())
        }
        val remaining = context.filterNot { single && it.string("provider") == "context" && it.uri == current }
        // Leave slack for a new PC addition before the next observation.
        val size = if (keepWindow && ours.isNotEmpty()) minOf(tail.size, ours.size) else tail.size
        val count = minOf(size, (LIMIT - 2 - users.size).coerceAtLeast(0))
        val desired = tail.take(count)
        // Soloist can fill its window again with copies of the single track.
        // They follow our songs, and replacing them at each broadcast would never end.
        val unchanged = users == queued && ours.map { it.uri } == desired &&
            next.take(users.size + ours.size) == users + ours &&
            (sent || keepWindow || remaining.size == context.size)
        if (unchanged && (tail.isEmpty() || count > 0)) {
            return Edit(userUris, count, rewritten = ours.any { !it.uid.startsWith(OWNER) })
        }
        if (snapshot.cut || users.size >= LIMIT || tail.isNotEmpty() && count == 0) {
            return Edit(userUris, count, unsafe = true)
        }
        val generated = desired.mapIndexed { i, uri -> row(uri, "$OWNER$id-$i") }
        return Edit(userUris, count, (users + generated + remaining).take(LIMIT))
    }
}

/** What tells the four possible answers to `set_queue` apart, in the private
 * log of a test build: counts, kinds and times, never a song or an identifier. */
private class SoloistQueueTrace(private val engine: SoloistEngine, private val book: SoloistQueueBook) {
    private var said = ""
    private var revision: String? = null
    private var ours = emptyList<JsonObject>()
    private var since = 0L

    fun discarded(cause: String) {
        if (engine.tracing) say("queue picture discarded cause=\"$cause\"")
    }

    private fun say(line: String) {
        if (line == said) return
        said = line
        engine.queueNote(line + if (revision != null) " after_ms=${SystemClock.elapsedRealtime() - since}" else "")
    }

    fun read(snapshot: QueueSnapshot) {
        if (!engine.tracing) return
        val rows = snapshot.next
        say(buildString {
            append("queue read connect=${rows.size} ws=${engine.socketQueue?.size ?: -1} last=${rows.lastOrNull()?.kind ?: "none"}")
            append(" owned=${rows.count(book::owns)}")
            if (revision == null) return@buildString
            // Found by song, so that rewritten and unrecognized rows count too.
            val wanted = ours.map { it.uri }.toMutableList()
            val found = rows.sortedBy { it.kind == "context" }.filter { wanted.remove(it.uri) }
            fun kinds(of: (JsonObject) -> String) =
                found.groupingBy(of).eachCount().entries.joinToString(",") { "${it.key}:${it.value}" }.ifEmpty { "none" }
            append(" ours=${found.size}/${ours.size} uid=${kinds(::uid)} provider=${kinds { it.kind }}")
            append(" is_queued=${kinds { (it["metadata"] as? JsonObject)?.string("is_queued")?.takeIf { v -> v in flags } ?: "absent" }}")
            append(" revision=${if (snapshot.revision == revision) "same" else "changed"}")
        })
    }

    fun sending(snapshot: QueueSnapshot, rows: List<JsonObject>, users: Int, generated: Int) {
        ours = rows.drop(users).take(generated)
        revision = snapshot.revision
        since = SystemClock.elapsedRealtime()
        engine.queueNote("set_queue sending ours=$generated manual=$users rows=${rows.size}")
    }

    fun delivered(accepted: Boolean, sender: SoloistQueueSender) {
        val reason = if (accepted) "" else " reason=${sender.refusal() ?: "unknown"}"
        engine.queueNote("set_queue delivery=${if (accepted) "accepted" else "refused"} " +
            "ms=${SystemClock.elapsedRealtime() - since}$reason")
        since = SystemClock.elapsedRealtime()
    }

    private val JsonObject.kind get() = string("provider").takeIf { it in listOf("queue", "context", "autoplay") } ?: "other"
    private fun uid(row: JsonObject) = when {
        ours.any { it.uid == row.uid } -> "same"
        row.uid.matches(Regex("q\\d+")) -> "qN"
        row.uid.isNotEmpty() && row.uid.all(Char::isDigit) -> "numeric"
        row.uid.isEmpty() -> "empty"
        else -> "other"
    }
    private companion object { val flags = listOf("true", "false") }
}
