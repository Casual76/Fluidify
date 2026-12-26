// SPDX-License-Identifier: GPL-3.0-or-later
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.os.Bundle
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import dev.lelonio.square.data.RemoteConnect
import dev.lelonio.square.playback.soloist.SoloistPlayer
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withTimeoutOrNull

/** What came of «Undo» in the queue. */
internal enum class QueuePutBack {
    /** Where it was, or where the songs beside it are now. */
    IN_PLACE,
    /** In the queue, among the songs queued by hand: another device, or Soloist on a playlist, chooses the place. */
    ELSEWHERE,
    /** Not now: Soloist's channel is down, or the player did not take it. Worth trying again. */
    NOT_NOW,
    /** It is another queue, or another account's. */
    GONE,
}

/** Two counts of the lists that are chosen, by whoever. One for the process, as there is one session. */
internal object QueueSelection {
    /** It moves on whenever one is asked for, found or not: of two, the last one asked for is played. */
    @Volatile var revision = 0L

    /**
     * Which queue is up: it moves on when another takes its place, and not for a title nobody has found. The same
     * playlist opened again has the same songs side by side, and a song put back into it was there twice (CB-6).
     */
    @Volatile var queue = 0L
}

/** A row taken out of the queue: the song, and where it stood. */
internal data class QueueRow(
    val item: MediaItem,
    val index: Int,
    val before: String?,
    val after: String?,
    val selection: Long = QueueSelection.queue,
    val epoch: Long = PlaybackService.mediaAccountEpoch,
    /** How many of that song the queue had, this one too: with as many again, it was never let go. */
    val copies: Int = Int.MAX_VALUE,
    val device: String? = null,
    val uid: String? = null,
    val removedAt: Long = System.nanoTime(),
) {
    fun sameOutput() = device == null || RemoteConnect.projection.value.let { it.elsewhere && it.activeDeviceId == device }

    fun missingOnSpeaker() = device == null || RemoteConnect.projection.value.let { current ->
        if (!current.elsewhere || current.activeDeviceId != device || current.queue.current == null) return@let false
        // Repeat can put the same uid in several laps, and a set_queue can renumber every uid.
        if (copies == Int.MAX_VALUE) current.queue.items.none { it.uid == uid }
        else current.queue.items.count { it.uri == item.mediaId } < copies
    }

    /** The controller guesses immediately. Wait for this occurrence to leave the speaker and its service mirror. */
    suspend fun awaitRemoval(player: () -> Player): Boolean {
        if (device == null) return true
        return withTimeoutOrNull(2_500L) {
            while (sameOutput() && selection == QueueSelection.queue && epoch == PlaybackService.mediaAccountEpoch) {
                if (missingOnSpeaker() && !neverLeft(player(), this@QueueRow)) break
                // Only a failed send of this swipe, with the original copies still in place, settles Undo early.
                if (RemoteConnect.removalFailed(device, uid, item.mediaId, removedAt) &&
                    !missingOnSpeaker() && neverLeft(player(), this@QueueRow)) break
                kotlinx.coroutines.delay(40)
            }
            true
        } == true
    }

    fun toArgs() = i06QueueArgs(listOf(item)).apply {
        putInt("index", index)
        putString("before", before)
        putString("after", after)
        putLong("selection", selection)
        putLong("epoch", epoch)
        putInt("copies", copies)
        putString("device", device)
        putString("uid", uid)
        putLong("removedAt", removedAt)
    }

    companion object {
        fun from(args: Bundle): QueueRow? = i06QueueItems(args).singleOrNull()?.let { item ->
            QueueRow(item, args.getInt("index", -1), args.getString("before"), args.getString("after"),
                args.getLong("selection", -1L), args.getLong("epoch", Long.MIN_VALUE),
                args.getInt("copies", Int.MAX_VALUE), args.getString("device"), args.getString("uid"),
                args.getLong("removedAt", Long.MAX_VALUE))
        }
    }
}

internal const val QUEUE_PUT_BACK = "dev.lelonio.square.QUEUE_PUT_BACK"
private const val QUEUE_PUT_BACK_ANSWER = "answer"
private const val PUT_BACK_REPLY_MS = 45_000L

internal fun QueuePutBack.toResult() =
    SessionResult(SessionResult.RESULT_SUCCESS, Bundle().apply { putString(QUEUE_PUT_BACK_ANSWER, name) })

/**
 * Asks the service. Never from here: a controller shows at once where it asked for the song, before the player has
 * chosen, and the move that puts it right was never sent (CB-2).
 */
internal suspend fun MediaController.putBack(row: QueueRow): QueuePutBack = withTimeoutOrNull(PUT_BACK_REPLY_MS) {
    val reply = sendCustomCommand(SessionCommand(QUEUE_PUT_BACK, Bundle.EMPTY), row.toArgs()).await()
    reply.extras.getString(QUEUE_PUT_BACK_ANSWER)?.let(QueuePutBack::valueOf)
} ?: QueuePutBack.NOT_NOW

/**
 * Puts [row] back into the player itself: added, and moved, in one go. The answer is what is waited for, outside
 * whatever lock this is called in.
 *
 * Every player puts a song added to the queue after the ones queued by hand, whatever index it is given.
 */
internal fun putBackInto(
    player: Player,
    row: QueueRow,
    /** The song in another device's queue, when that is what the player shows; null when it is not. */
    onRemote: (LibrespotPlayer) -> (suspend () -> Boolean)? = { null },
): suspend () -> QueuePutBack {
    if (row.selection != QueueSelection.queue || !row.sameOutput()) return { QueuePutBack.GONE }
    val at = placeAgain(player, row) ?: return { QueuePutBack.GONE }
    if (neverLeft(player, row)) return { QueuePutBack.IN_PLACE }
    var backend = player
    while (backend is ForwardingPlayer) backend = backend.wrappedPlayer
    (backend as? LibrespotPlayer)?.let(onRemote)?.let { sent ->
        return { if (sent()) QueuePutBack.ELSEWHERE else QueuePutBack.NOT_NOW }
    }
    if (row.device != null) return { QueuePutBack.GONE }
    val soloist = backend as? SoloistPlayer
    // Added alone it would stay next, with the move that puts it right refused.
    if (soloist?.reachable == false) return { QueuePutBack.NOT_NOW }
    fun ids() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
    val before = ids()
    val taken = soloist?.enqueue(listOf(row.item), at)
        ?: run { player.addMediaItem(at, row.item); null }
    val now = ids()
    if (now.size == before.size + 1) {
        val landed = now.indices.firstOrNull { now[it] != before.getOrNull(it) } ?: now.lastIndex
        if (landed != at && now[landed] == row.item.mediaId) player.moveMediaItem(landed, at)
    }
    val there = ids()
    val reached = when {
        there.size != before.size + 1 -> QueuePutBack.ELSEWHERE.takeIf { taken != null } ?: QueuePutBack.NOT_NOW
        there[at] == row.item.mediaId -> QueuePutBack.IN_PLACE
        else -> QueuePutBack.ELSEWHERE
    }
    if (taken == null) return { reached }
    return {
        val held = withTimeoutOrNull(SoloistPlayer.ADD_ANSWER_MS + 1_000) { taken.await() } ?: 0
        if (held > 0) reached else QueuePutBack.NOT_NOW
    }
}

/**
 * The device did not let it go (no way to Spotify, or its queue was another by then), and the row came back by itself
 * with the notice still on the screen: put back as well, the song was there twice (C-2). As many copies as there were,
 * and one of them still to come, beside a song it stood beside.
 */
private fun neverLeft(player: Player, row: QueueRow): Boolean {
    fun id(at: Int) = if (at in 0 until player.mediaItemCount) player.getMediaItemAt(at).mediaId else null
    val here = (0 until player.mediaItemCount).filter { id(it) == row.item.mediaId }
    return here.size >= row.copies && here.any {
        it > player.currentMediaItemIndex && (id(it - 1) == row.before || id(it + 1) == row.after)
    }
}

/**
 * Where a row goes back: before the song that followed it, or after the one that came first, wherever the
 * two are by now (the music has gone on, rows have been moved). Neither there: it is another queue.
 */
private fun placeAgain(player: Player, row: QueueRow): Int? {
    fun nearest(id: String?, around: Int) = (0 until player.mediaItemCount)
        .filter { player.getMediaItemAt(it).mediaId == id }.minByOrNull { kotlin.math.abs(it - around) }
    val at = nearest(row.after, row.index) ?: nearest(row.before, row.index - 1)?.plus(1) ?: return null
    return at.coerceIn(player.currentMediaItemIndex + 1, player.mediaItemCount.coerceAtLeast(player.currentMediaItemIndex + 1))
}
