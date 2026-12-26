package dev.lelonio.square.data

import android.content.Context
import java.lang.ref.WeakReference
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A queue and where playback had got to in it. */
@Serializable
data class SavedPlayback(
    /** In the queue's *original* order, before any shuffle. */
    val tracks: List<CatalogTrack>,
    /**
     * The shuffle permutation in force, or null when not shuffled.
     *
     * Saved as a permutation rather than a boolean because re-enabling shuffle
     * on restore would draw a new random order, losing the queue the user had.
     */
    val shuffleOrder: List<Int>? = null,
    /** Index into the *current* (possibly shuffled) order. */
    val index: Int,
    val positionMs: Long,
    val repeatMode: Int = 0,
    /** The playlist or album the queue came from, when it came from one. */
    val contextUri: String? = null,
    /** Whether the queue is that context in its own order. */
    val contextOrdered: Boolean = false,
    /** What the player shows as the source: "Playlist · Estate 2025". */
    val contextLabel: String = "",
    val listeningOccurrenceId: String? = null,
    val historyContinuity: String? = null,
    /** Occurrence that began the round, indexed in the saved effective playback order. */
    val cycleAnchorIndex: Int = 0,
    /** Occurrences, in the same original order as tracks. */
    val manualIndices: Set<Int> = emptySet(),
)

/** Continuity requires the explicit playback token and the still-valid history fence. */
fun SavedPlayback.restoredListeningOccurrence(continuity: String?): String? =
    listeningOccurrenceId?.takeIf { historyContinuity != null && historyContinuity == continuity }

/** Snapshot authorization plus a live validator reused by the service and producer integration tests. */
internal fun SavedPlayback.listeningRestoreAuthorization(history: ListeningRepository): Pair<String?, () -> Boolean> {
    val access = history.session.value.access
    val token = restoredListeningOccurrence(history.playbackContinuity())
    return token to {
        access != null && token != null && history.session.value.access == access &&
            restoredListeningOccurrence(history.playbackContinuity()) == token
    }
}

/**
 * Persists the playing queue so a restart resumes where the user left off.
 *
 * Deliberately never records that playback was *running*: an app that starts
 * playing music by itself when opened is worse than one that forgets. The
 * restored session is always paused, ready at the right position.
 */
class PlaybackStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    // A file of its own: Android writes the whole of one at every change, and the queue may be large.
    private val placePrefs = context.applicationContext
        .getSharedPreferences(PLACE_FILE_NAME, Context.MODE_PRIVATE)

    /**
     * Returns at once: the text of a queue of thousands of songs is made on a
     * thread of its own (R-25), and until it is there [load] answers with
     * [state] itself.
     */
    fun save(state: SavedPlayback) {
        if (state.tracks.isEmpty()) {
            clear()
            return
        }
        // This is the playback state, not a preview. Dropping the tail changes
        // both the selected occurrence and what comes next after a restart.
        // Copied: the caller's lists are its own to change once this returns.
        val kept = state.copy(tracks = state.tracks.toList(), shuffleOrder = state.shuffleOrder?.toList(),
            manualIndices = state.manualIndices.toSet())
        synchronized(cacheLock) {
            unwritten = Unwritten(prefs, kept)
            invalidate()
        }
        writer.execute(::sync)
    }

    /** Writes now, here, what [save] has left to its thread. For a service that is about to end. */
    fun sync() {
        while (true) {
            val next = synchronized(cacheLock) { unwritten } ?: return
            val text = json.encodeToString(SavedPlayback.serializer(), next.state)
            synchronized(cacheLock) {
                // Saved or cleared again meanwhile: the last word is the one to write.
                if (unwritten === next) {
                    next.prefs.edit().putString(KEY_STATE, text).putLong(KEY_REVISION, next.revision).apply()
                    unwritten = null
                    invalidate()
                    // What it reads back as, for as long as somebody else holds it.
                    decoded = Decoded(WeakReference(text), WeakReference(next.state))
                    return
                }
            }
        }
    }

    /** Where the song of the last [save] has got to; nothing else of it has changed. */
    fun savePlace(positionMs: Long) {
        val revision = unwritten()?.revision ?: prefs.getLong(KEY_REVISION, 0L)
        placePrefs.edit().putLong(KEY_REVISION, revision).putLong(KEY_PLACE, positionMs).apply()
    }

    fun load(): SavedPlayback? {
        val (state, revision) = unwritten()?.let { it.state to it.revision }
            ?: ((read() ?: return null) to prefs.getLong(KEY_REVISION, 0L))
        if (revision == 0L || placePrefs.getLong(KEY_REVISION, 0L) != revision) return state
        val place = placePrefs.getLong(KEY_PLACE, state.positionMs)
        return if (place == state.positionMs) state else state.copy(positionMs = place)
    }

    /** A damaged queue is not proof that no saved file:// cover is in use. */
    internal fun savedCovers(): List<String>? = load()?.tracks?.mapNotNull { it.artworkUrl }
        ?: if (prefs.contains(KEY_STATE)) null else emptyList()

    private fun unwritten(): Unwritten? = synchronized(cacheLock) { unwritten?.takeIf { it.prefs === prefs } }

    private fun read(): SavedPlayback? {
        val raw = prefs.getString(KEY_STATE, null) ?: return null
        // The mini player, local-file restore and service can all read the same
        // queue during startup. Check the actual prefs value every time. Neither
        // a slow old read nor a clear can supply another revision's queue.
        val read = synchronized(cacheLock) {
            decoded?.takeIf { it.source.get() === raw }?.value?.get()?.let { return it }
            loading?.takeIf { it.source === raw } ?: Read(raw).also { loading = it }
        }
        // The first reader decodes inline. Concurrent readers only share the
        // parse of these exact bytes. No prefs I/O or parsing under cacheLock.
        val result = read.result
        synchronized(cacheLock) {
            if (loading === read) {
                loading = null
                decoded = result?.let { Decoded(WeakReference(raw), WeakReference(it)) }
            }
        }
        return result
    }

    fun clear() {
        synchronized(cacheLock) {
            unwritten = null
            prefs.edit().remove(KEY_STATE).remove(KEY_REVISION).apply()
            placePrefs.edit().clear().apply()
            invalidate()
        }
    }

    private class Unwritten(val prefs: android.content.SharedPreferences, val state: SavedPlayback) {
        /** Ties the place saved on its own to this queue: never 0, and never the one before. */
        val revision = maxOf(System.currentTimeMillis(), lastRevision + 1).also { lastRevision = it }
    }

    // Nothing pins a large queue or its JSON after restore. A miss just
    // decodes again. Never cache the caller's potentially mutable save input.
    private class Decoded(val source: WeakReference<String>, val value: WeakReference<SavedPlayback>)

    private class Read(val source: String) {
        val result by lazy {
            runCatching { json.decodeFromString(SavedPlayback.serializer(), source) }
                .getOrNull()?.takeIf { it.tracks.isNotEmpty() }
        }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        val cacheLock = Any()
        var loading: Read? = null
        var decoded: Decoded? = null

        /** Saved and not written yet, for every store of the process: they share one file. Under [cacheLock]. */
        var unwritten: Unwritten? = null
        var lastRevision = 0L
        val writer: java.util.concurrent.Executor = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
            Thread(task, "square-playback-store").apply { isDaemon = true }
        }
        fun invalidate() = synchronized(cacheLock) {
            loading = null
            decoded = null
        }
        const val FILE_NAME = "square_playback"
        const val PLACE_FILE_NAME = "square_playback_place"
        const val KEY_REVISION = "revision"
        const val KEY_PLACE = "place"
        const val KEY_STATE = "state"
    }
}
