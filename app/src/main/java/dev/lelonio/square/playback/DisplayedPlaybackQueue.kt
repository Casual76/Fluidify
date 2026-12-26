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
import androidx.media3.session.MediaController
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

/** A song taken out of the queue: its name, for the notice, and the way back; see [QueuePutBack]. */
internal class RemovedQueueItem(val title: String, val remote: Boolean, val putBack: suspend () -> QueuePutBack)

/** The rows and their command destination are captured together, including the account boundary. */
internal class DisplayedPlaybackQueue(
    private val sessionPlayer: Player?,
    private val videoOwner: VideoQueueOwner? = VideoPlaybackQueue.owner.value,
    private val epoch: Long = PlaybackService.mediaAccountEpoch,
    private val currentEpoch: () -> Long = { PlaybackService.mediaAccountEpoch },
    private val currentVideoOwner: () -> VideoQueueOwner? = { VideoPlaybackQueue.owner.value },
    /**
     * Whether what plays cannot take a song out of its queue now, or move it: Soloist while its
     * channel is down (R-7). The command is not sent then. Sent, the row went away or jumped at
     * once, by the controller's own guess, and came back with the answer.
     */
    private val refusesEdits: () -> Boolean = { SoloistFront.refusesEdits() },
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
                index == currentIndex,
                recommended = metadata.extras?.getBoolean(
                    dev.lelonio.square.playback.soloist.SoloistContexts.RECOMMENDED_EXTRA) == true,
                durationMs = metadata.durationMs ?: 0L,
                explicit = metadata.extras?.getBoolean(dev.lelonio.square.ui.EXTRA_EXPLICIT) == true))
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

    /**
     * The song of a row, with the album and the artists the queue knows it by. Read when a row's menu opens and
     * not for every row: a queue can be hundreds of songs. A row the queue has moved on from is what it says it is.
     */
    fun song(entry: QueueEntry): dev.lelonio.square.data.CatalogTrack {
        val metadata = owner?.takeIf { isCurrent() && entry.index < it.mediaItemCount }
            ?.getMediaItemAt(entry.index)?.takeIf { it.mediaId == entry.uri }?.mediaMetadata
        val extras = metadata?.extras
        return dev.lelonio.square.data.CatalogTrack(
            uri = entry.uri, name = entry.title, artist = entry.artist,
            artistUri = extras?.getString(dev.lelonio.square.ui.EXTRA_ARTIST_URI),
            artists = creditedArtists(extras),
            album = metadata?.albumTitle?.toString().orEmpty(),
            albumUri = extras?.getString(dev.lelonio.square.ui.EXTRA_ALBUM_URI),
            durationMs = entry.durationMs, explicit = entry.explicit, artworkUrl = entry.artworkUrl,
        )
    }

    fun select(index: Int) {
        if (!isCurrent() || entries.none { it.index == index }) return
        if (videoOwner != null) videoOwner.select(this, index) else owner?.seekTo(index, 0L)
    }

    /**
     * «Play» of a row's menu: goes to it, and the music starts, where a tap on the row of a paused queue leaves it
     * paused (D-2).
     *
     * The queue may have gone on with the menu open, or its rows moved: the song is looked for where it is now, and
     * false is said when it is not there any more, or when nobody can tell which of its copies was meant (C-5).
     */
    fun play(entry: QueueEntry): Boolean {
        if (isCurrent()) {
            if (entries.none { it.index == entry.index }) return false
            select(entry.index)
            // Behind a video the choice starts the music by itself.
            if (videoOwner == null) owner?.play()
            return true
        }
        val now = owner?.takeIf { videoOwner == null && currentEpoch() == epoch && currentVideoOwner() == null } ?: return false
        val places = (0 until now.mediaItemCount).filter { now.getMediaItemAt(it).mediaId == entry.uri }
        now.seekTo(entry.index.takeIf { it in places } ?: places.singleOrNull() ?: return false, 0L)
        now.play()
        return true
    }

    /** Takes a row out and hands back the way to put it where it was (F-15); null when nothing was taken out. */
    fun remove(index: Int): RemovedQueueItem? {
        val from = owner ?: return null
        if (!isCurrent() || entries.none { it.index == index && !it.isCurrent } || videoOwner == null && refusesEdits()) return null
        val item = from.getMediaItemAt(index)
        val speaker = dev.lelonio.square.data.RemoteConnect.projection.value.takeIf { videoOwner == null && it.elsewhere }
        val uid = speaker?.queue?.items?.getOrNull(index)?.takeIf { it.uri == item.mediaId }?.uid
        if (speaker != null && (speaker.activeDeviceId.isNullOrEmpty() || uid.isNullOrEmpty())) return null
        fun idAt(at: Int) = if (at in 0 until from.mediaItemCount) from.getMediaItemAt(at).mediaId else null
        val row = QueueRow(item, index, before = idAt(index - 1), after = idAt(index + 1), epoch = epoch,
            copies = (0 until from.mediaItemCount).count { idAt(it) == item.mediaId }, device = speaker?.activeDeviceId, uid = uid)
        from.removeMediaItem(index)
        videoOwner?.changed?.invoke()
        return RemovedQueueItem(item.mediaMetadata.title?.toString().orEmpty(), speaker != null) {
            if (currentEpoch() != epoch || currentVideoOwner() !== videoOwner) QueuePutBack.GONE
            // The service, with the player itself in hand. Behind a video the player is here already.
            else if (from is MediaController) from.putBack(row)
            else {
                val answer = putBackInto(from, row)
                videoOwner?.changed?.invoke()
                answer()
            }
        }
    }

    /** Neither the song that is playing nor its place: a move there would take the next songs behind the music. */
    fun move(from: Int, to: Int) {
        if (!isCurrent() || entries.none { it.index == from && !it.isCurrent } ||
            entries.none { it.index == to && !it.isCurrent } || videoOwner == null && refusesEdits()) return
        owner?.moveMediaItem(from, to)
        videoOwner?.changed?.invoke()
    }
}

/**
 * Whether a song can be taken out of the queue on screen now, or moved: the answer [DisplayedPlaybackQueue.remove] and
 * [DisplayedPlaybackQueue.move] will give, for whoever draws the two buttons. Behind a video the queue is the app's own.
 */
@Composable
internal fun queueTakesEdits(): Boolean {
    val video by VideoPlaybackQueue.owner.collectAsStateWithLifecycle()
    val refused by SoloistFront.editsRefused.collectAsStateWithLifecycle(remember { SoloistFront.refusesEdits() })
    return video != null || !refused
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
