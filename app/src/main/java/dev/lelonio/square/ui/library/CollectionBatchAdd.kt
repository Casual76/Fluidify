package dev.lelonio.square.ui.library

import android.content.res.Resources
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.nativecore.NativeBridge
import dev.lelonio.square.nativecore.WriteFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * L5: a whole album or playlist into another playlist (from Square 08efc670 by
 * Lelonio, adapted: Fluidify writes through the access point, a hundred songs
 * to a change, checked and never sent twice blind; see native/src/playlists.rs
 * add_tracks. No Web API app is needed).
 */

/**
 * The songs a whole album or playlist adds: Spotify songs only (a local file or
 * an episode has nowhere to go in a Spotify playlist), each once, in the order
 * Spotify lists them.
 */
internal fun batchTrackUris(tracks: List<CatalogTrack>): List<String> =
    tracks.asSequence().map { it.uri }.filter { it.startsWith("spotify:track:") }.distinct().toList()

/**
 * What to say when a batch stops part-way. The write goes through the account's session, not
 * through the personal key, so a refusal is never the key's to mend.
 */
internal fun batchFailureText(resources: Resources, batch: BatchAdd): String =
    // With some in doubt the number is of those confirmed: «100 of 150 added» was read as all there is, and there may be 150.
    resources.getString(if (batch.inDoubt) R.string.batch_confirmed else R.string.batch_partial,
        batch.added, batch.total, batch.destination.name) + "\n" + when {
        !batch.inDoubt -> resources.getString(R.string.add_failed, batch.destination.name)
        batch.resumable -> resources.getString(R.string.batch_unconfirmed)
        else -> resources.getString(R.string.batch_unknown, batch.destination.name)
    }

/**
 * How a chunk that did not simply go in ended. Its first [added] songs are in; the others are not, unless nobody knows
 * ([inDoubt]): then [mark] is what the engine needs to look for them, null when it can no longer tell.
 */
data class ChunkEnd(val added: Int, val inDoubt: Boolean = false, val mark: String? = null)

/** What [failure] says of a chunk for [destination]. [mark]: a doubt from before, which only an answer about it clears. */
internal fun chunkEnd(failure: Throwable, destination: String, mark: String?): ChunkEnd {
    val partial = generateSequence(failure) { it.cause }.firstNotNullOfOrNull { it as? NativeBridge.PartialAdd }
    val added = partial?.added ?: 0
    // A song is in Liked Songs once, however many times it is put there: sending it again does no harm.
    if (destination.endsWith(":collection")) return ChunkEnd(added)
    return when (WriteFailure.of(partial ?: failure)) {
        WriteFailure.UNKNOWN -> ChunkEnd(added, inDoubt = true, mark = partial?.mark)
        // This time nothing was sent, which says nothing of the time before.
        WriteFailure.UNSENT -> if (added == 0 && mark != null) ChunkEnd(0, inDoubt = true, mark = mark) else ChunkEnd(added)
        else -> ChunkEnd(added)
    }
}

/** One whole album or playlist on its way into [destination]. */
data class BatchAdd(
    val destination: CatalogPlaylist,
    /** Every song to add, in order; the first [added] are confirmed in. */
    val uris: List<String>,
    val added: Int = 0,
    val running: Boolean = true,
    /** Why it stopped part-way, already written for the listener. */
    val error: String? = null,
    /** The listener pressed Stop. */
    val stopped: Boolean = false,
    /** The account it was started for; another account never sees it. */
    val accountSession: String? = null,
    /** The songs after the first [added] were sent, and nobody said whether they went in. */
    val inDoubt: Boolean = false,
    /** What the engine needs to look for them, null when it can no longer tell; see [ChunkEnd]. */
    val mark: String? = null,
) {
    val total: Int get() = uris.size
    val finished: Boolean get() = !running && error == null && !stopped && added >= total

    /**
     * It can carry on from [added]: it stopped or failed with songs left. With some in doubt, only if it can be seen
     * first whether they are there: sent again blind, they would be there twice.
     */
    val resumable: Boolean get() = !running && (error != null || stopped) && added < total && (!inDoubt || mark != null)

    /** It stopped half way, and nobody can tell any more how far it got: only from the start again, if the listener says so. */
    val lost: Boolean get() = !running && !finished && !resumable
}

/**
 * Runs at most one [BatchAdd] at a time, outside any screen (L5).
 *
 * Closing the sheet does not stop it: it carries on and says so when it is
 * done ([onFinished]). [stop] cancels it between two chunks; a second batch is
 * refused while one runs, so two taps never send the same songs twice. A
 * failure part-way keeps the count of what is in, and [resume] carries on from
 * there rather than from the start. A chunk nobody answered for is neither in
 * nor out: [resume] hands its mark back, and it is looked for before being sent.
 * What stopped half way is remembered for as long as the sign-in lasts, whatever
 * is copied after it.
 *
 * @param write adds one chunk to a destination, for the account the batch was
 *   started for, and answers how many went in; the mark is of a chunk in doubt,
 *   null otherwise. A failure part-way throws, and [ended] reads how it left it.
 * @param confirm records the songs confirmed in (the "in a playlist" marks,
 *   Liked Songs), chunk by chunk.
 */
class CollectionBatchController(
    private val scope: CoroutineScope,
    private val write: suspend (destination: String, chunk: List<String>, accountSession: String?, mark: String?) -> Int,
    private val ended: (failure: Throwable, destination: String, mark: String?) -> ChunkEnd,
    private val confirm: (destination: CatalogPlaylist, uris: List<String>) -> Unit,
    private val describe: (Throwable, BatchAdd) -> String,
    private val onFinished: (BatchAdd) -> Unit = {},
    private val chunkSize: Int = 100,
) {
    private val _state = MutableStateFlow<BatchAdd?>(null)

    /** The songs whose sheet is open, if any: how their batch ends is said there, and of any other by the app. */
    @Volatile var watched: List<String>? = null
    fun seen(batch: BatchAdd): Boolean = watched == batch.uris
    val state: StateFlow<BatchAdd?> = _state.asStateFlow()
    private var job: Job? = null
    /** Those that stopped half way, by playlist and songs. Another account's go from another thread ([revoke]). */
    private val halfway = java.util.concurrent.ConcurrentHashMap<Pair<String, List<String>>, BatchAdd>()
    private fun leftOf(batch: BatchAdd) = halfway[batch.destination.uri to batch.uris]?.takeIf { it.accountSession == batch.accountSession }

    val running: Boolean get() = _state.value?.running == true

    /**
     * Starts a batch; false (and nothing sent) while another one runs.
     *
     * The same songs for the same playlist, when they stopped half way, are that very batch: it carries on, or is shown
     * as it is if it can no longer be told how far it got ([restart]). From the start again, those already in were
     * there twice.
     */
    fun start(destination: CatalogPlaylist, uris: List<String>, accountSession: String?): Boolean {
        if (running || uris.isEmpty()) return false
        val asked = BatchAdd(destination, uris, accountSession = accountSession)
        val left = leftOf(asked)
        if (left == null) run(asked) else if (!resume(asked)) _state.value = left
        return running
    }

    /** Carries on with [batch] from the songs already in, after a failure or a stop, whatever was copied since. */
    fun resume(batch: BatchAdd? = _state.value): Boolean {
        val left = batch?.let(::leftOf)?.takeIf { it.resumable && !running } ?: return false
        run(left.copy(destination = batch.destination, running = true, error = null, stopped = false))
        return true
    }

    /** From the first song, those already in included: for one that is [BatchAdd.lost], and has been said to be. */
    fun restart(): Boolean {
        val left = _state.value?.takeIf { it.lost } ?: return false
        run(BatchAdd(left.destination, left.uris, accountSession = left.accountSession))
        return true
    }

    /** The Stop button: no further chunk is sent; the one on its way is counted. */
    fun stop() {
        if (running) job?.cancel()
    }

    /** No more to show of a batch that is over, once the listener has seen how it ended. */
    fun dismiss() {
        if (!running) _state.value = null
    }

    /** Another account, or none: the batch stops and is forgotten. */
    fun revoke(session: String?) {
        halfway.values.removeAll { it.accountSession != session }
        val current = _state.value ?: return
        if (current.accountSession == session) return
        job?.cancel()
        job = null
        _state.value = null
    }

    private fun run(initial: BatchAdd) {
        _state.value = initial
        // Lazy, so the run is known as the current one before its first line.
        val launched = scope.launch(start = CoroutineStart.LAZY) {
            val self = this.coroutineContext[Job]!!
            var added = initial.added
            var last = ChunkEnd(0, initial.inDoubt, initial.mark)
            try {
                while (added < initial.total) {
                    currentCoroutineContext().ensureActive()
                    val chunk = initial.uris.subList(added, minOf(added + chunkSize, initial.total))
                    // The chunk on its way is finished, counted and recorded
                    // even if Stop comes meanwhile: what went in must be known.
                    // Inside the block, because a cancelled caller would lose
                    // the answer the moment the block returned.
                    val failure = withContext(NonCancellable) {
                        val (end, failure) = try {
                            ChunkEnd(write(initial.destination.uri, chunk, initial.accountSession, last.mark)) to null
                        } catch (error: Throwable) {
                            ended(error, initial.destination.uri, last.mark) to error
                        }
                        last = end
                        val confirmed = end.added.coerceIn(0, chunk.size)
                        if (confirmed > 0 && job === self) confirm(initial.destination, chunk.subList(0, confirmed))
                        added += confirmed
                        publish(self) { it.copy(added = added, inDoubt = end.inDoubt, mark = end.mark) }
                        failure ?: if (confirmed < chunk.size) {
                            IllegalStateException("only $confirmed of ${chunk.size} went in")
                        } else {
                            null
                        }
                    }
                    if (failure != null) throw failure
                }
                end(self) { it.copy(added = added, running = false) }
                _state.value?.takeIf { it.finished && job === self }?.let(onFinished)
            } catch (failure: Throwable) {
                // Stopped by the listener, and only then: the account or the connection going away is a cancellation
                // too, and "stopped" would be said of songs that were sent and may be in.
                val stopped = failure is CancellationException && self.isCancelled && !last.inDoubt
                end(self) {
                    // An error first, for whether it can carry on is part of what is said.
                    val now = it.copy(added = added, running = false, stopped = stopped, error = if (stopped) null else "")
                    if (stopped) now else now.copy(error = describe(failure, now))
                }
                if (failure is CancellationException) throw failure
            }
        }
        job = launched
        launched.start()
    }

    /** Writes only while this run is the current one (not revoked or replaced). */
    private fun publish(owner: Job, change: (BatchAdd) -> BatchAdd) {
        if (job !== owner) return
        _state.update { current -> current?.let(change) }
    }

    /** The last word on this run, which is remembered if songs are left. */
    private fun end(owner: Job, change: (BatchAdd) -> BatchAdd) {
        publish(owner, change)
        val over = _state.value?.takeIf { job === owner } ?: return
        val key = over.destination.uri to over.uris
        if (over.finished) halfway.remove(key) else halfway[key] = over
    }
}
