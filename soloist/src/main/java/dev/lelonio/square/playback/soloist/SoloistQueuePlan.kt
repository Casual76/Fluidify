// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import kotlinx.serialization.json.*
import java.io.File
import java.util.UUID

private const val OWNER = "fluidify-s2-"
private const val LIMIT = 80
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
    val truncated get() = next.size >= LIMIT
    val currentUri get() = current.uri

    fun manual(book: SoloistQueueBook) = next.filter { it.queued && !book.owns(it) }.map { it.uri }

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
    }
}

/** Per account and renderer, shared by successive players. Only the command
 * worker reads/writes the file. Store fingerprints, never raw account or track
 * data. A rewritten qN only identifies an occurrence together with its URI.
 * Save the proposed order before dispatch, so even the first read after a
 * restart can identify the result. No second write while delivery is unknown. */
internal class SoloistQueueBook(private val file: File) {
    private var owned = emptySet<String>()
    private var expected = emptyList<String>()
    private var userCount = 0
    private var loaded = false
    private var before: String? = null
    private fun signature(rows: List<JsonObject>) = digest(rows.joinToString("\u0000") { it.uid + "\u0000" + it.uri })

    @Synchronized fun observe(snapshot: QueueSnapshot): Boolean {
        val firstRead = !loaded
        if (firstRead) {
            val lines = if (file.exists()) file.readLines() else emptyList()
            owned = lines.filter { it.startsWith("+") }.map { it.drop(1) }.toSet()
            expected = lines.filter { it.startsWith("?") }.map { it.drop(1) }
            userCount = lines.firstOrNull()?.toIntOrNull() ?: 0
            before = lines.firstOrNull { it.startsWith("=") }?.drop(1)
            loaded = true
        }
        if (before == null) return true
        fun pending(): Boolean {
            // A proposal from a previous process can identify its result,
            // but an ignored command must not veto a new renderer forever.
            if (firstRead) rejected()
            return firstRead
        }
        val rows = snapshot.next
        if (before == signature(rows)) return pending()
        // Search the sent sequence only after a write. Before it, a user
        // occurrence of B next to C is still the user's, even on A-B-C.
        val hashes = rows.map { digest(it.uri) }
        val offset = if (expected.isEmpty()) 0 else hashes.windowed(expected.size).indexOf(expected)
        val candidates = when {
            offset >= 0 -> rows.drop(offset)
            snapshot.current.queued && digest(snapshot.current.uri) == expected.first() &&
                hashes.take(expected.size - 1) == expected.drop(1) -> listOf(snapshot.current) + rows
            else -> return pending()
        }
        val auto = candidates.drop(userCount).take(expected.size - userCount)
        // A PC append changes the revision too. It does not acknowledge
        // removal of old occurrences, including rewritten ones.
        if (rows.any { owns(it) && it !in auto }) return pending()
        if (auto.any { it.uid.isBlank() || !it.queued && !it.uid.startsWith(OWNER) }) return pending()
        owned = auto.filter { it in rows }.map { it.identity }.toSet()
        expected = emptyList()
        before = null
        save()
        return true
    }

    @Synchronized fun owns(row: JsonObject) =
        row.uid.startsWith(OWNER) || row.uid.isNotBlank() && row.identity in owned

    @Synchronized fun begin(snapshot: QueueSnapshot, rows: List<JsonObject>, users: Int, generated: Int): Boolean {
        if (before != null) return false
        before = signature(snapshot.next)
        expected = rows.take(users + generated).map { digest(it.uri) }
        userCount = users
        save()
        return true
    }

    @Synchronized fun rejected() {
        expected = emptyList()
        before = null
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
 * Keep manual rows first. A full window is ambiguous even at exactly 80. */
internal class SoloistQueuePlan(
    val current: String,
    private val single: Boolean,
    val tail: List<String>,
    private val manual: List<String>,
    private val removed: List<String> = emptyList(),
    private val added: List<String> = emptyList(),
    private val keepWindow: Boolean = false,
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
    )

    // Confined to the serial command worker. Re-reading is safe even if the
    // renderer ignores revisions. Retrying an accepted write is not.
    @Volatile var residues: Set<String> = emptySet()
        private set
    private var sent = false
    private var seenUsers = manual
    enum class Result { WAIT, SENT, CONFIRMED, REWRITTEN, REJECTED, TRUNCATED, CONFLICT }
    data class Report(val result: Result, val users: List<String>, val generated: Int, val received: Int)

    fun poll(engine: SoloistEngine, sender: SoloistQueueSender, valid: () -> Boolean): Report? {
        val device = engine.status.value.deviceId ?: return null
        fun read() = QueueSnapshot.read(sender.queueForEdit(), device)
        fun current() = valid() && device == engine.status.value.deviceId
        if (!current()) return null
        val snapshot = read() ?: run {
            if (current()) engine.send(SoloistMessages.getQueue())
            return null
        }
        if (snapshot.currentUri != this.current || snapshot.current.uid.startsWith("$OWNER$id-")) return null
        val book = engine.queueBook(device)
        if (!book.observe(snapshot)) {
            // A PC can append during an outstanding write. Remember what we
            // actually saw even if the receiver subsequently overwrites it.
            if (!sent) return null
            val observed = snapshot.manual(book)
            if (observed.size > seenUsers.size && observed.take(seenUsers.size) == seenUsers) {
                seenUsers = observed
            }
            return Report(Result.WAIT, seenUsers, 0, snapshot.next.size)
        }
        val edit = inspect(snapshot, book)
        fun report(result: Result) = Report(result, seenUsers, edit.generated, snapshot.next.size)
        if (sent && edit.users != seenUsers) {
            if (edit.users.take(seenUsers.size) != seenUsers) return report(Result.CONFLICT)
        }
        seenUsers = edit.users
        if (edit.unsafe) return report(Result.TRUNCATED)
        val rows = edit.rows ?: return report(if (edit.rewritten) Result.REWRITTEN else Result.CONFIRMED)
        if (sent) return report(Result.WAIT)
        // The cluster may have advanced during serialization. A revision
        // alone is insufficient on receivers that hash just the URIs.
        val body = snapshot.replace(rows)
        if (read() != snapshot || !current()) return report(Result.WAIT)
        if (!book.begin(snapshot, rows, edit.users.size, edit.generated)) return null
        if (!current() || !runCatching { sender.replaceQueue(device, body) }.getOrDefault(false)) {
            book.rejected()
            return report(Result.REJECTED)
        }
        sent = true
        engine.queueResult("set_queue", edit.generated, snapshot.next.size)
        if (!current()) return null
        engine.send(SoloistMessages.getQueue())
        val after = read()
        if (after != null && after.currentUri == this.current && book.observe(after)) {
            val result = inspect(after, book)
            if (result.rows == null && !result.unsafe && result.users == seenUsers) {
                return Report(if (result.rewritten) Result.REWRITTEN else Result.CONFIRMED,
                    result.users, result.generated, after.next.size)
            }
        }
        return report(Result.SENT)
    }

    private fun inspect(snapshot: QueueSnapshot, book: SoloistQueueBook): Edit {
        val next = snapshot.next
        val (ours, rest) = next.partition(book::owns)
        if (!sent) residues = ours.map { it.uri }.toSet()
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
        val remaining = context.filterNot { single && it.string("provider") == "context" && it.uri == current }
        // Leave slack for a new PC addition before the next observation.
        val size = if (keepWindow && ours.isNotEmpty()) minOf(tail.size, ours.size) else tail.size
        val count = minOf(size, (LIMIT - 2 - users.size - remaining.size).coerceAtLeast(0))
        val desired = tail.take(count)
        val unchanged = users == queued && ours.map { it.uri } == desired && next == users + ours + remaining
        if (unchanged && (tail.isEmpty() || count > 0)) {
            return Edit(userUris, count, rewritten = ours.any { !it.uid.startsWith(OWNER) })
        }
        if (snapshot.truncated || users.size + remaining.size >= LIMIT || tail.isNotEmpty() && count == 0) {
            return Edit(userUris, count, unsafe = true)
        }
        val generated = desired.mapIndexed { i, uri -> row(uri, "$OWNER$id-$i") }
        return Edit(userUris, count, users + generated + remaining)
    }
}
