@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.ListenableFuture
import dev.lelonio.square.data.LocalLibrary
import dev.lelonio.square.ui.EXTRA_QUEUE_CYCLE_ANCHOR
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withTimeoutOrNull

/** Correlation only: service admission must still check its current account authority. */
internal const val I06_REQUEST_SESSION = "wf_i06_request_session"
internal const val I06_ENQUEUE_CONFIRMED = "dev.lelonio.square.ENQUEUE_CONFIRMED"
/** In the reply: how many of the block are in the queue. */
internal const val I06_QUEUE_ADDED = "added"
/** Every item of the block, in order; see [i06QueueArgs]. */
private const val I06_QUEUE_ITEMS = "items"
private const val I06_QUEUE_RECEIPT = "receipt"
// Connect allows up to 5 s to start dispatch and 30 s for the native request.
internal const val I06_ENQUEUE_REPLY_TIMEOUT_MS = 40_000L
// Another device takes a block one song at a time.
internal const val I06_ENQUEUE_REPLY_PER_ITEM_MS = 2_000L
/** The longest one song can take on another device, with a second for the reply. */
private const val I06_ONE_SONG_MS = 36_000L
internal const val I06_WIDGET_TRANSPORT = "dev.lelonio.square.WIDGET_TRANSPORT"
internal const val I06_WIDGET_ACTION = "action"
internal const val I06_WIDGET_ACCOUNT_EPOCH = "accountEpoch"

/** How many of the [items] the service put in the queue. */
internal suspend fun i06AwaitEnqueueReply(reply: ListenableFuture<SessionResult>, items: Int = 1): Int =
    withTimeoutOrNull(i06ReplyTimeout(items)) { reply.await() }
        ?.takeIf { it.resultCode == SessionResult.RESULT_SUCCESS }?.extras?.getInt(I06_QUEUE_ADDED, items) ?: 0

private fun i06ReplyTimeout(items: Int) = I06_ENQUEUE_REPLY_TIMEOUT_MS + (items - 1) * I06_ENQUEUE_REPLY_PER_ITEM_MS

/**
 * One song after the other, and how many went: at the first that fails the rest stay, so that asking again can
 * begin from it. All or nothing left the first four behind and said to try again, which doubled them (CB-4).
 *
 * It ends before whoever asked has given up: past that, songs went on arriving after «couldn't add».
 */
internal suspend fun i06AddInOrder(
    count: Int,
    clock: () -> Long = android.os.SystemClock::elapsedRealtime,
    send: suspend (index: Int) -> Boolean,
): Int {
    val lastStart = clock() + i06ReplyTimeout(count) - I06_ONE_SONG_MS
    for (at in 0 until count) {
        if (at > 0 && clock() > lastStart) return at
        val sent = try {
            send(at)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            false
        } catch (_: Exception) {
            false
        }
        if (!sent) return at
    }
    return count
}

/** The block as the command carries it: through Media3's own list binder, which a long album does not outgrow. */
internal fun i06QueueArgs(items: List<MediaItem>, receipt: I06QueueReceipt? = null) = android.os.Bundle().apply {
    putBinder(I06_QUEUE_ITEMS, androidx.media3.common.BundleListRetriever(items.map(MediaItem::toBundle)))
    receipt?.let { putString(I06_QUEUE_RECEIPT, it.id) }
}

/**
 * The service's answer to an addition, for when the controller that asked is gone: it goes with the activity out of
 * sight, and the addition does not (CB-8). The service and the activity share the process.
 */
internal class I06QueueReceipt private constructor(val id: String) {
    private val taken = CompletableDeferred<Int>()

    suspend fun await(items: Int): Int = try {
        withTimeoutOrNull(i06ReplyTimeout(items)) { taken.await() } ?: 0
    } finally {
        waiting.remove(id)
    }

    companion object {
        /** The last few: most are answered by the controller, and never asked for here. */
        private val waiting = object : LinkedHashMap<String, I06QueueReceipt>() {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, I06QueueReceipt>?) = size > 16
        }.let { java.util.Collections.synchronizedMap(it) }

        fun open() = I06QueueReceipt(java.util.UUID.randomUUID().toString()).also { waiting[it.id] = it }

        fun answer(args: android.os.Bundle, reply: ListenableFuture<SessionResult>) {
            val receipt = args.getString(I06_QUEUE_RECEIPT)?.let(waiting::get) ?: return
            reply.addListener({
                receipt.taken.complete(runCatching { reply.get().extras.getInt(I06_QUEUE_ADDED) }.getOrDefault(0))
            }, com.google.common.util.concurrent.MoreExecutors.directExecutor())
        }
    }
}

internal fun i06QueueItems(args: android.os.Bundle): List<MediaItem> =
    args.getBinder(I06_QUEUE_ITEMS)?.let(androidx.media3.common.BundleListRetriever::getList)
        ?.map(MediaItem::fromBundle).orEmpty()

/** The service was asked to add to the queue and did not. */
internal class I06EnqueueRejected(cause: Throwable? = null) : IllegalStateException("Queue addition rejected", cause)

/** What to say of a playback request that failed: an addition used to be blamed on the connection (F-10). */
@androidx.annotation.StringRes
internal fun i06FailureMessage(failure: Throwable, currentUri: String? = null): Int = when (failure) {
    is I06QueueSourceMismatch -> i06SourceMismatchText(currentUri)
    is I06EnqueueRejected -> dev.lelonio.square.R.string.wf_root_queue_failed
    else -> dev.lelonio.square.R.string.wf_i06_connection_failed
}

internal fun MediaItem.i06ForRequest(session: String): MediaItem {
    val extras = android.os.Bundle(mediaMetadata.extras ?: android.os.Bundle.EMPTY)
    extras.putString(I06_REQUEST_SESSION, session)
    return buildUpon().setMediaMetadata(mediaMetadata.buildUpon().setExtras(extras).build()).build()
}

internal enum class I06PlaybackSource { Spotify, Local }

internal fun i06Source(uri: String): I06PlaybackSource = when {
    LocalLibrary.isLocal(uri) -> I06PlaybackSource.Local
    uri.startsWith("spotify:") -> I06PlaybackSource.Spotify
    else -> throw IllegalArgumentException("Unresolved or unsupported playback identity")
}

internal class I06QueueSourceMismatch : IllegalArgumentException("Queue source does not accept these tracks")

/** Why a song was not added, said with what is playing now, [currentUri] (R-24): the listener only sees that it was not. */
internal fun i06SourceMismatchText(currentUri: String?): Int =
    if (currentUri != null && dev.lelonio.square.data.LocalLibrary.isLocal(currentUri)) dev.lelonio.square.R.string.rete_coda_file_davanti
    else dev.lelonio.square.R.string.rete_coda_spotify_davanti

/** Enqueue never changes source or drops a subset of a block. */
internal fun i06RequireEnqueueSource(currentUri: String?, items: List<MediaItem>) {
    if (items.isEmpty()) return
    val wanted = i06Source(items.first().mediaId)
    if (items.any { i06Source(it.mediaId) != wanted } ||
        (currentUri != null && i06Source(currentUri) != wanted)) throw I06QueueSourceMismatch()
}

/** Attach and insert together. The caller waits for the timeline outside its routing lock. */
internal fun i06ObserveQueueAddition(
    player: Player, uris: List<String>, startsNewQueue: Boolean, insert: () -> Unit,
): suspend () -> Boolean {
    check(player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) { "Player cannot change its queue" }
    val wanted = uris.toSet()
    fun occurrences() = (0 until player.mediaItemCount).count { player.getMediaItemAt(it).mediaId in wanted }
    // The whole block, not the first of it: an addition is never confirmed by half.
    val after = (if (startsNewQueue) 0 else occurrences()) + uris.size
    val added = CompletableDeferred<Unit>()
    val listener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (occurrences() >= after) added.complete(Unit)
        }
    }
    player.addListener(listener)
    try {
        insert()
        if (occurrences() >= after) added.complete(Unit)
    } catch (failure: Throwable) {
        player.removeListener(listener)
        throw failure
    }
    return {
        try {
            withTimeoutOrNull(5_000) { added.await() } != null
        } finally {
            player.removeListener(listener)
        }
    }
}

internal data class I06PlaybackSelection(val items: List<MediaItem>, val index: Int) {
    val uri: String get() = items[index].mediaId
}

/**
 * A backend can play only its own source. Project the list around the selected occurrence,
 * remapping its index rather than letting a backend filter the list behind that index.
 */
internal fun i06PlaybackSelection(items: List<MediaItem>, requestedIndex: Int,
    markCycleAnchor: Boolean = true): I06PlaybackSelection {
    require(items.isNotEmpty()) { "No tracks selected" }
    val selected = if (requestedIndex == androidx.media3.common.C.INDEX_UNSET) 0 else requestedIndex
    require(selected in items.indices) { "Selected occurrence no longer exists" }
    val source = i06Source(items[selected].mediaId)
    val indices = items.indices.filter { i06Source(items[it].mediaId) == source }
    val index = indices.indexOf(selected)
    val projected = indices.mapIndexed { target, original ->
        val item = items[original]
        if (!markCycleAnchor) item else {
            val extras = android.os.Bundle(item.mediaMetadata.extras ?: android.os.Bundle.EMPTY)
            extras.putBoolean(EXTRA_QUEUE_CYCLE_ANCHOR, target == index)
            item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(extras).build()).build()
        }
    }
    return I06PlaybackSelection(projected, index)
}

/** Preserve an intent across local/online promotion, but never across revoked credential lineage. */
internal fun i06CurrentPlaybackAccess(
    accounts: dev.lelonio.square.data.AccountLocalDataCoordinator,
    original: dev.lelonio.square.data.AccountLocalDataCoordinator.Access,
    capturedEpoch: Long,
    currentEpoch: Long,
): dev.lelonio.square.data.AccountLocalDataCoordinator.Access? =
    accounts.capture()?.takeIf { capturedEpoch == currentEpoch && it.binding == original.binding }
