@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import dev.lelonio.square.ui.player.QueueEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Process-local ownership of the Spotify queue parked behind a music video. Main looper only. */
internal object VideoPlaybackQueue {
    private val state = MutableStateFlow<VideoQueueOwner?>(null)
    val owner = state.asStateFlow()
    fun show(owner: VideoQueueOwner) { state.value = owner }
    fun clear() { state.value = null }
}

internal class VideoQueueOwner(
    val player: Player,
    val accountEpoch: Long,
    private val handOver: (DisplayedPlaybackQueue, (Player) -> Unit) -> Unit,
    val changed: () -> Unit,
) {
    fun select(snapshot: DisplayedPlaybackQueue, index: Int) {
        handOver(snapshot) { active ->
            if (active === player) {
                active.seekTo(index, 0L)
                active.play()
                changed()
            }
        }
    }
}

/** A song taken out of the queue: its name, for the notice, and [putBack], which answers false if the queue is another. */
internal class RemovedQueueItem(val title: String, val putBack: () -> Boolean)

/** The rows and their command destination are captured together, including the account boundary. */
internal class DisplayedPlaybackQueue(
    private val sessionPlayer: Player?,
    private val videoOwner: VideoQueueOwner? = VideoPlaybackQueue.owner.value,
    private val epoch: Long = PlaybackService.mediaAccountEpoch,
    private val currentEpoch: () -> Long = { PlaybackService.mediaAccountEpoch },
    private val currentVideoOwner: () -> VideoQueueOwner? = { VideoPlaybackQueue.owner.value },
) {
    private val owner = videoOwner?.player ?: sessionPlayer
    private val timeline = owner?.currentTimeline ?: Timeline.EMPTY
    private val currentIndex = owner?.currentMediaItemIndex ?: 0
    val hasNext: Boolean = owner?.hasNextMediaItem() == true
    val hasPrevious: Boolean = owner?.hasPreviousMediaItem() == true
    private val repeatMode = owner?.repeatMode
    private val shuffle = owner?.shuffleModeEnabled
    private val speed = owner?.playbackParameters?.speed
    val timing: PlaybackQueueTiming?
    val entries: List<QueueEntry>

    init {
        // Share the timeline walk with the duration and cycle-anchor snapshot.
        val first = currentIndex.coerceAtLeast(0)
        val rows = ArrayList<QueueEntry>((timeline.windowCount - first).coerceAtLeast(0))
        fun add(index: Int, item: androidx.media3.common.MediaItem) {
            if (index < first) return
            val metadata = item.mediaMetadata
            rows.add(QueueEntry(index, item.mediaId, metadata.title?.toString().orEmpty(),
                metadata.artist?.toString().orEmpty(), metadata.artworkUri?.toString(),
                metadata.extras?.getBoolean(dev.lelonio.square.ui.EXTRA_PLAY_NEXT) == true,
                index == currentIndex))
        }
        timing = owner?.let { PlaybackQueueTiming.capture(it, ::add) }
        // A player may publish its rows before it has a current occurrence.
        if (owner != null && rows.isEmpty()) {
            for (index in first until owner.mediaItemCount) add(index, owner.getMediaItemAt(index))
        }
        entries = rows
    }

    /** Close the gap between composition and listener registration without rebuilding a stable queue. */
    fun stillMatchesSource(): Boolean = owner == null || (
        owner.currentTimeline === timeline && isCurrent() && repeatMode == owner.repeatMode &&
            shuffle == owner.shuffleModeEnabled && speed == owner.playbackParameters.speed &&
            hasNext == owner.hasNextMediaItem() && hasPrevious == owner.hasPreviousMediaItem()
        )

    fun isCurrent(): Boolean = owner != null && currentEpoch() == epoch &&
        (videoOwner == null || videoOwner.accountEpoch == epoch) &&
        currentVideoOwner() === videoOwner && owner.currentTimeline == timeline &&
        owner.currentMediaItemIndex == currentIndex

    fun select(index: Int) {
        if (!isCurrent() || entries.none { it.index == index }) return
        if (videoOwner != null) videoOwner.select(this, index) else owner?.seekTo(index, 0L)
    }

    /** Takes a row out and hands back the way to put it where it was (F-15); null when nothing was taken out. */
    fun remove(index: Int): RemovedQueueItem? {
        val from = owner ?: return null
        if (!isCurrent() || entries.none { it.index == index && !it.isCurrent }) return null
        val item = from.getMediaItemAt(index)
        fun idAt(at: Int) = if (at in 0 until from.mediaItemCount) from.getMediaItemAt(at).mediaId else null
        val before = idAt(index - 1)
        val after = idAt(index + 1)
        from.removeMediaItem(index)
        videoOwner?.changed?.invoke()
        return RemovedQueueItem(item.mediaMetadata.title?.toString().orEmpty()) {
            if (currentEpoch() != epoch || currentVideoOwner() !== videoOwner) return@RemovedQueueItem false
            val at = placeAgain(from, index, before, after) ?: return@RemovedQueueItem false
            insert(from, at, item)
            videoOwner?.changed?.invoke()
            true
        }
    }

    /**
     * Where a row goes back: before the song that followed it, or after the one that came first, wherever the
     * two are by now (the music has gone on, rows have been moved). Neither there: it is another queue.
     */
    private fun placeAgain(player: Player, index: Int, before: String?, after: String?): Int? {
        fun nearest(id: String?, around: Int) = (0 until player.mediaItemCount)
            .filter { player.getMediaItemAt(it).mediaId == id }.minByOrNull { kotlin.math.abs(it - around) }
        val at = nearest(after, index) ?: nearest(before, index - 1)?.plus(1) ?: return null
        return at.coerceIn(player.currentMediaItemIndex + 1, player.mediaItemCount.coerceAtLeast(player.currentMediaItemIndex + 1))
    }

    /** A song that was queued by hand asks to play next, and the queue then chooses the place: it is moved back. */
    private fun insert(player: Player, at: Int, item: androidx.media3.common.MediaItem) {
        fun ids() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
        val before = ids()
        player.addMediaItem(at, item)
        val now = ids()
        if (now.size != before.size + 1) return // another device's queue: it answers later, and puts it next.
        val landed = now.indices.firstOrNull { now[it] != before.getOrNull(it) } ?: now.lastIndex
        if (landed != at && now[landed] == item.mediaId) player.moveMediaItem(landed, at)
    }

    fun move(from: Int, to: Int) {
        if (!isCurrent() || entries.none { it.index == from } || entries.none { it.index == to }) return
        owner?.moveMediaItem(from, to)
        videoOwner?.changed?.invoke()
    }
}

/** Observe the same player the captured actions address, even while the session hosts a video. */
@Composable
internal fun rememberDisplayedPlaybackQueue(sessionPlayer: Player?): DisplayedPlaybackQueue {
    val videoOwner by VideoPlaybackQueue.owner.collectAsStateWithLifecycle()
    val source = videoOwner?.player ?: sessionPlayer
    val snapshot = remember(sessionPlayer, videoOwner) {
        mutableStateOf(DisplayedPlaybackQueue(sessionPlayer, videoOwner))
    }
    DisposableEffect(source, sessionPlayer, videoOwner) {
        fun refresh() { snapshot.value = DisplayedPlaybackQueue(sessionPlayer, videoOwner) }
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                        Player.EVENT_PLAYBACK_PARAMETERS_CHANGED)) refresh()
            }
        }
        source?.addListener(listener)
        if (!snapshot.value.stillMatchesSource()) refresh()
        onDispose { source?.removeListener(listener) }
    }
    return snapshot.value
}
