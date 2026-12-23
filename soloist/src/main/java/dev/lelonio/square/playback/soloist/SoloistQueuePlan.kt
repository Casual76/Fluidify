// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import android.os.SystemClock
import kotlinx.serialization.json.*
import java.util.UUID

/** Soloist keeps the UIDs it is given (S25, 17/12), through a restart too: ours say so themselves. */
private const val OWNER = "fluidify-s2-"

/** Connect's picture of a queue stops here. */
private const val LIMIT = 80
private const val WRITES = 3

/** Reads left aside because the WebSocket says otherwise. */
private const val BEHIND = 2

/** A song given to `add_to_queue` shows up within a second, or it never will. */
private const val ADD_MS = 5_000L
private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
private val JsonObject.uri get() = string("uri").orEmpty()
private val JsonObject.uid get() = string("uid").orEmpty()
private val JsonObject.queued get() = string("provider") == "queue" ||
    (get("metadata") as? JsonObject)?.string("is_queued") == "true"
private val JsonObject.ours get() = uid.startsWith(OWNER)

/** One immutable Connect read. Never infer completeness from a socket window. */
internal data class QueueSnapshot(
    val device: String,
    val current: JsonObject,
    val previous: JsonArray,
    val next: List<JsonObject>,
    val revision: String,
) {
    /** The user's queue comes before the context. Only a window full of
     * queued rows, with one of the user's at the end, may hide others. */
    val cut get() = next.size >= LIMIT && next.last().let { it.queued && !it.ours }
    val currentUri get() = current.uri

    /** The context's songs still to come: not Spotify's own choices after its end, nor its separators. */
    val context get() = next.filter {
        !it.queued && it.string("provider") != "autoplay" && (it["metadata"] as? JsonObject)?.string("hidden") != "true" &&
            (it.uri.startsWith("spotify:track:") || it.uri.startsWith("spotify:episode:"))
    }.map { it.uri }

    /** Where a row put in front of [before] goes. One that has begun meanwhile is no row any more: it goes first, and
     * not last, which is where a row in front of nothing goes. A name heard before may be that of a new row (D-6). */
    fun anchor(uid: String, before: String?) =
        if (before == null || next.any { it.uid == before } || before != current.uid && previous.none { (it as? JsonObject)?.uid == before }) before
        else next.firstOrNull { it.uid != uid }?.uid

    /** Nothing follows what is in sight. */
    val whole get() = next.size < LIMIT - 1 || next.any { it.string("provider") == "autoplay" }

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

/** A song put in the queue by hand, and what is known of its row on the device. */
internal data class ManualRow(val uid: String, val uri: String, val state: State = State.KEPT, val sentAt: Long = 0L) {
    enum class State {
        /** From before (librespot, a restart): the device may have it, under a UID of its own. If not, it is given it. */
        KEPT,
        /** Added here: the device is still to be given it, under this UID. */
        NEW,
        /** Given to `add_to_queue`: the device chooses its UID. */
        SENT,
        /** Seen there. When it goes, it has been played or taken out. */
        SEEN,
    }
}

/** A song given to the device, [at] a time. [uid] is its row there, once it has been seen: `add_to_queue` lets the
 * device choose it. */
internal class Handed(
    val at: Long,
    val uid: String? = null,
    /** Connect's picture at that time. */
    val over: QueueSnapshot? = null,
    /** By `set_queue`, under the UID it has here. */
    val written: Boolean = false,
) {
    /** Not seen there yet, and not to be given up: see [ADD_MS]. */
    val onItsWay get() = uid == null && SystemClock.elapsedRealtime() - at < ADD_MS
}

/** What Soloist itself has last said of its queue, [at] a time: the songs queued by hand in it, and their UIDs. */
internal class Said(val at: Long, val queued: List<String>, val names: List<String?>)

/** A row taken out here and perhaps still there. Without [uid], the last one of that song; [Handed] and not seen yet,
 * the first that is not another one on its way. */
internal class GoneRow(val uid: String?, val uri: String) {
    /** A queue without it was accepted. */
    @Volatile var written = false

    /** And it went: another of the same song, with the same name, is a new one. */
    @Volatile var done = false
}

/**
 * One check of the device's queue against the list shown, repeated until they
 * are the same: a read of Connect's picture, at most [WRITES] `set_queue`.
 *
 * - **The songs queued by hand come first** and belong to the device: what it
 *   has and what it has lost since are right, but for what was just changed
 *   here ([manual] not seen there yet, [gone], [reordered]).
 * - **A list of the app's** ([managed]) has its songs put after them, as
 *   queued rows with a UID of ours: [tail]. Otherwise none of ours may be left.
 */
internal class SoloistQueuePlan(
    val current: String,
    private val managed: Boolean,
    private val tail: List<String>,
    private val manual: List<ManualRow>,
    private val gone: List<GoneRow> = emptyList(),
    private val reordered: Boolean = false,
    /** Something changed here since the last check: the device is put right. Otherwise it is the one that is right. */
    private val changed: Boolean = true,
    /** The one song a list of the app's was given as: the only one of its own the device's context has. */
    private val linked: String? = null,
    /** The songs given to it, by the UID they have in [manual] or in [gone]. It outlives this check: the next one,
     * begun before this could say so, would give them again. */
    private val given: MutableMap<String, Handed> = HashMap(),
    private val said: () -> Said? = { null },
    /** The song in front is not one of the list's: only to see whose it is. */
    val look: Boolean = false,
) {
    private val id = UUID.randomUUID().toString()

    /** Confined to the command worker. */
    private var writes = 0

    /** The rows of [gone] that were there at the last read. */
    private val taken = mutableListOf<GoneRow>()
    private var added = false
    private var behind = 0

    /** What the WebSocket has just said is to come: Connect's picture follows within a second. */
    @Volatile var window: List<String>? = null
    private var trace: SoloistQueueTrace? = null

    /** Why the last read was of no use. */
    @Volatile var problem: String? = null
        private set

    /** Where a row of [users] comes from: the UID it had in [manual], null for one the device had on its own. */
    class User(val was: String?, val row: ManualRow)

    class Report(
        val users: List<User>,
        /** Our rows on the device. */
        val generated: Int,
        /** Everything is in its place. */
        val settled: Boolean,
        /** What the device has to come instead of the songs shown, to be compared; null when not its turn to say. */
        val order: List<String>? = null,
        val whole: Boolean = true,
        /** The song in front is one of the context's own, not a queued one or Spotify's choice. */
        val inContext: Boolean = false,
        /** It is a song of somebody else's context. */
        val theirs: Boolean = false,
        val failure: String? = null,
    )

    private fun row(uri: String, uid: String) = buildJsonObject {
        put("uri", uri)
        put("uid", uid)
        put("provider", "queue")
        put("metadata", buildJsonObject { put("is_queued", "true") })
    }

    fun poll(engine: SoloistEngine, sender: SoloistQueueSender, valid: () -> Boolean): Report? {
        val device = engine.status.value.deviceId ?: return null
        if (!valid()) return null
        val trace = trace ?: SoloistQueueTrace(engine).also { trace = it }
        val raw = sender.queueForEdit()
        val snapshot = QueueSnapshot.read(raw, device)
        problem = when {
            snapshot == null -> QueueSnapshot.problem(raw, device)
            snapshot.currentUri.isEmpty() -> "no song in front"
            snapshot.currentUri != this.current -> "another song in front"
            snapshot.current.uid.startsWith("$OWNER$id-") -> "a later copy in front"
            snapshot == engine.writtenOver -> "still the picture before the last set_queue"
            behind < BEHIND && window?.let { it != snapshot.next.take(it.size).map { row -> row.uri } } == true ->
                "older than the device's own window".also { behind++ }
            else -> null
        }
        problem?.let { trace.discarded(it); return null }
        trace.read(snapshot!!, said()?.names.orEmpty())
        val inContext = snapshot.current.string("provider") == "context"
        val theirs = managed && inContext && current != linked && !snapshot.current.ours
        if (look || theirs) return Report(emptyList(), 0, settled = false, theirs = theirs)
        val queued = snapshot.next.filter { it.queued && !it.ours }
        val ours = snapshot.next.filter { it.ours }
        // Soloist fills its window with copies of a single track: they are not the context's.
        val context = snapshot.next.filterNot { it.queued || managed && it.uri == current }
        val placed = users(queued, snapshot)
        val users = placed.map { it.first }
        val rows = placed.mapNotNull { it.second }
        val count = minOf(tail.size, (LIMIT - 2 - rows.size).coerceAtLeast(0))
        fun report(settled: Boolean, failure: String? = null, users: List<User> = placed.map { it.first }) =
            Report(users, ours.size, settled, inContext = inContext, failure = failure)

        val extra = rows.size - queued.size
        // Taken out here just after it was given: it is still to show up there, and to be taken out.
        val late = gone.any { row -> !row.done && row.uid?.let(given::get)?.let { it.uid == null && (it.onItsWay || stands(row.uri, it, queued, snapshot)) } == true }
        // One moved here to the end of those queued may be past some of the context's: the order shown was another.
        val first = !changed || snapshot.next.take(queued.size) == queued
        if (!managed && ours.isEmpty() && rows.take(queued.size) == queued && first) {
            // Only additions to a real context: they go after those already queued, by Soloist's own command.
            if (extra > 0 && !added) {
                added = true
                // The next read finds them there under a UID of the device's own. Still taken for songs to be given,
                // each was there twice, and given again at every change of song, for ever (C-1).
                val sent = rows.drop(queued.size).takeWhile { row ->
                    (valid() && engine.send(SoloistMessages.addToQueue(row.uri))).also {
                        if (it) given[row.uid] = Handed(SystemClock.elapsedRealtime(), over = snapshot)
                    }
                }
                return report(settled = false, users = users.map { User(it.was, known(it.row)) }, failure = if (sent.size < extra) "add_to_queue not sent" else null)
            }
            return Report(users, 0, settled = !late && (snapshot.cut || placed.all { it.second != null }), order = snapshot.context, whole = snapshot.whole,
                inContext = inContext)
        }
        val uris = ours.map { it.uri }
        val inPlace = rows.size == queued.size && snapshot.next.take(rows.size + ours.size) == rows + ours
        // A repeating list is filled again at half: never a write at each song.
        if (inPlace && uris == tail.take(uris.size) && (uris.size >= count || !changed && uris.size * 2 > count) &&
            (tail.isEmpty() || uris.isNotEmpty())
        ) return report(settled = !late)
        // Nothing changed here: somebody took out or moved songs of ours from another device.
        if (managed && !changed && inPlace && uris.isNotEmpty() && uris != tail.take(uris.size)) {
            return Report(users, ours.size, settled = false, order = uris, whole = uris.size < LIMIT - 2 - rows.size)
        }
        if (snapshot.cut || tail.isNotEmpty() && count == 0) return report(false, "80 queued songs, maybe more out of sight")
        // Their order is written once they are all there.
        if (reordered && placed.any { it.second == null }) return report(false)
        if (writes == WRITES) return report(false, "the queue keeps changing")
        writes++
        val generated = tail.take(count).mapIndexed { i, uri -> row(uri, "$OWNER$id-$writes-$i") }
        val body = snapshot.replace((rows + generated + context).take(LIMIT))
        engine.writtenOver = snapshot
        if (generated.isNotEmpty()) engine.holdsOurs = true
        trace.sending(snapshot, generated, rows.size)
        val accepted = valid() && runCatching { sender.replaceQueue(device, body) }.getOrDefault(false)
        trace.delivered(accepted, sender)
        if (!accepted) {
            engine.writtenOver = null
            if (writes == WRITES) return report(false, "set_queue refused, ${sender.refusal() ?: "unknown"}")
        } else {
            taken.forEach { it.written = true }
            for ((user, row) in placed) {
                // Should the device give them names of its own, they are not songs still to be given (D-6).
                if (row != null && user.row.state <= ManualRow.State.NEW) given[row.uid] = Handed(SystemClock.elapsedRealtime(), written = true)
            }
        }
        return report(false)
    }

    /** [row], given to the device or not. One written there is looked for as it is, and written again if it is not. */
    private fun known(row: ManualRow) = given[row.uid]?.takeIf { row.state <= ManualRow.State.NEW && !it.written }?.let {
        if (it.uid != null) row.copy(state = ManualRow.State.SEEN) else row.copy(state = ManualRow.State.SENT, sentAt = it.at)
    } ?: row

    /**
     * [song] was given a while ago and is not in the picture, and it is there all the same: Soloist itself says so. If
     * it has said nothing since, the picture may still be the one of then, as with no network. And a full picture has
     * no room for others. Taken for heard, it went from the screen, and whoever added it again heard it twice (D-3).
     */
    private fun stands(song: String, was: Handed, queued: List<JsonObject>, snapshot: QueueSnapshot): Boolean {
        val word = said()?.takeIf { it.at >= was.at } ?: return snapshot.cut || was.over == snapshot
        return snapshot.cut || word.queued.count { it == song } > queued.count { it.uri == song }
    }

    /** The queue by hand as it should be, each with its row there (null while `add_to_queue` is on its way). */
    private fun users(queued: List<JsonObject>, snapshot: QueueSnapshot): List<Pair<User, JsonObject?>> {
        val manual = manual.map(::known)
        val there = queued.toMutableList()
        // The song too: the name of one that has gone may be another's by now (D-6).
        fun its(uid: String?, uri: String) = { row: JsonObject -> row.uid == uid && row.uri == uri }
        fun free(uri: String) = { row: JsonObject -> row.uri == uri && manual.none { it.uid == row.uid && it.uri == uri } }
        // Of these the UID there is not known yet, or it has been given another: they are found by their song.
        fun bySong(row: ManualRow) = (row.state != ManualRow.State.NEW || given[row.uid]?.written == true) && queued.none(its(row.uid, row.uri))
        taken.clear()
        for (row in gone) {
            if (row.done) continue
            val was = row.uid?.let(given::get)
            val at = if (row.uid == null) there.indexOfLast(free(row.uri))
                else there.indexOfFirst(its(was?.uid ?: row.uid, row.uri)).takeIf { it >= 0 }
                    // Another of the same song, on its way too, is not the one taken out.
                    ?: there.indexOfFirst(free(row.uri)).takeIf {
                        there.count(free(row.uri)) > manual.count { it.uri == row.uri && bySong(it) }
                    } ?: -1
            if (at < 0) {
                row.done = row.written
                continue
            }
            taken += row
            val found = there.removeAt(at)
            if (row.uid != null && was != null) given[row.uid] = Handed(was.at, found.uid)
        }
        val left = there.toMutableList()
        val now = SystemClock.elapsedRealtime()
        val mine = manual.mapNotNull { known ->
            val at = left.indexOfFirst(its(known.uid, known.uri)).takeIf { it >= 0 }
                ?: if (bySong(known)) left.indexOfFirst(free(known.uri)) else -1
            when {
                at >= 0 -> left.removeAt(at).let { row ->
                    User(known.uid, ManualRow(row.uid, known.uri, ManualRow.State.SEEN)) to row
                }
                known.state <= ManualRow.State.NEW -> User(known.uid, known) to row(known.uri, known.uid)
                known.state == ManualRow.State.SENT && (now - known.sentAt < ADD_MS ||
                    given[known.uid]?.let { stands(known.uri, it, there, snapshot) } == true) -> User(known.uid, known) to null
                else -> null
            }
        }
        val others = left.map { User(null, ManualRow(it.uid, it.uri, ManualRow.State.SEEN)) to it }
        if (reordered) return mine + others
        // The device's order, then what it is still to be given.
        val known = mine + others
        return there.mapNotNull { row -> known.firstOrNull { it.second === row } } + known.filter { (_, row) -> there.none { it === row } }
    }
}

/** What becomes of a `set_queue`, in the private
 * log of a test build: counts, kinds and times, never a song or an identifier. */
private class SoloistQueueTrace(private val engine: SoloistEngine) {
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

    private fun kinds(names: List<String?>) = names.groupingBy(::nameKind).eachCount().entries
        .sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" }.ifEmpty { "none" }

    /** [told]: the names Soloist itself has said they have. */
    fun read(snapshot: QueueSnapshot, told: List<String?>) {
        if (!engine.tracing) return
        val rows = snapshot.next
        say(buildString {
            append("queue read connect=${rows.size} ws=${engine.socketRows} last=${rows.lastOrNull()?.kind ?: "none"}")
            append(" owned=${rows.count { it.ours }}")
            // Whose names the songs queued by hand have, and never which: the rules above count on it (D-6).
            val added = rows.filter { it.queued && !it.ours }.map { it.uid }
            if (added.isNotEmpty() || told.isNotEmpty()) {
                append(" added=${added.size} names=${kinds(added)} ws_names=${kinds(told)}")
                val heard = snapshot.previous.mapNotNullTo(HashSet()) { (it as? JsonObject)?.uid } + snapshot.current.uid
                append(" old_names=${added.count { it.isNotEmpty() && it in heard }}")
            }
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

    fun sending(snapshot: QueueSnapshot, generated: List<JsonObject>, users: Int) {
        ours = generated
        revision = snapshot.revision
        since = SystemClock.elapsedRealtime()
        engine.queueNote("set_queue sending ours=${generated.size} manual=$users")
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
        else -> nameKind(row.uid)
    }

    private fun nameKind(uid: String?) = when {
        uid.isNullOrEmpty() -> "empty"
        uid.startsWith("fluidify-user-") -> "ours"
        uid.matches(Regex("q\\d+")) -> "qN"
        uid.all(Char::isDigit) -> "numeric"
        else -> "other"
    }
    private companion object { val flags = listOf("true", "false") }
}
