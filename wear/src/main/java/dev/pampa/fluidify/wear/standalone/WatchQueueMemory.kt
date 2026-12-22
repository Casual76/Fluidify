@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.pampa.fluidify.wear.standalone

import dev.lelonio.square.playback.LibrespotPlayer
import dev.lelonio.square.playback.PlayQueue

/**
 * The watch's queue between one [WatchPlaybackService] and the next: a watch paused for a while lets
 * its service go, and the service that comes back finds here what the last one was playing.
 *
 * Handed from service to service rather than through the session's controller, which only sees the
 * list as it is being played. Given back that way with shuffle on, it was shuffled again — a song
 * put up next could end last — and the shuffled list became "the playlist's own order", so turning
 * shuffle off put nothing back. In memory only: an app the system closes meanwhile starts empty.
 *
 * Main thread only, like the player.
 */
class WatchQueueMemory {
    /** The queue of the service that is up; null when none is. */
    private var live: PlayQueue? = null

    /** What the last service left, until the next one has taken it. */
    var saved: SavedQueue? = null
        private set

    /** A service is up, with its new and empty [player]: it takes over what was left, if anything. */
    fun serviceUp(player: LibrespotPlayer, queue: PlayQueue) {
        live = queue
        saved?.restoreInto(player)
    }

    fun serviceDown(queue: PlayQueue) {
        if (live === queue) live = null
    }

    /** Keeps the queue of the service that is about to go. False when it holds nothing. */
    fun save(positionMs: Long, repeatMode: Int, shuffle: Boolean): Boolean {
        saved = live?.takeIf { it.items.isNotEmpty() }?.let { SavedQueue(it, positionMs, repeatMode, shuffle) }
        return saved != null
    }

    fun forget() {
        saved = null
    }
}

/** A queue at rest: the list in its own order, the order it was being played in, and the place in it. */
class SavedQueue(queue: PlayQueue, private val positionMs: Long, private val repeatMode: Int, shuffle: Boolean) {
    private val original = queue.originalTracks.toList()

    // Shuffle can be on over a list that was never reordered here: one that came from the phone is
    // already in the phone's shuffled order. Its order is then the one it has.
    private val order = queue.shuffleOrder?.toList() ?: original.indices.toList().takeIf { shuffle }
    private val cycleAnchor = queue.cycleAnchorIndex
    private val contextUri = queue.contextUri
    private val contextIsOrdered = queue.contextIsOrdered
    private val contextLabel = queue.contextLabel

    /** The songs in the order they play. */
    val tracks: List<PlayQueue.Track> = queue.items.toList()
    val index: Int = queue.currentIndex

    /** Paused where it was. The engine is given it by [LibrespotPlayer.handOverToEngine], once it is up. */
    fun restoreInto(player: LibrespotPlayer) = player.restore(
        tracks = original,
        shuffleOrder = order,
        index = index,
        positionMs = positionMs,
        repeatMode = repeatMode,
        contextUri = contextUri,
        contextIsOrdered = contextIsOrdered,
        contextLabel = contextLabel,
        handOverNow = false,
        cycleAnchorIndex = cycleAnchor,
        // They keep their mark, which is what keeps them in order; but a list picked next is a new queue.
        manualQueueOutlives = false,
    )
}
