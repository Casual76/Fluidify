// SPDX-License-Identifier: GPL-3.0-or-later
// Follows Square's SoloistPlayer.kt (fa0666d7, 6fb47fa4, d9e9ae8e, 3e64d78e,
// 61e5ffa0) in what it shows and how it commands: Soloist's WebSocket for
// what it says and for quick commands, Connect (through librespot) to start a
// queue. Written again, much smaller: no effects, no dissolves, no DJ or mix
// (S7), no Jam.
package dev.lelonio.square.playback.soloist

import android.net.Uri
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Starts a queue on Soloist: Spotify Connect's `play`, sent through the app's
 * own Spotify session (librespot) to Soloist's device, since Soloist's
 * WebSocket plays one URI and no list. Blocking (network): called off the main
 * thread. False when it could not be sent.
 */
fun interface SoloistQueueSender {
    fun play(request: SoloistPlayRequest): Boolean
}

/** A queue to play on Soloist. */
data class SoloistPlayRequest(
    val uris: List<String>,
    val index: Int,
    val positionMs: Long,
    val paused: Boolean,
    /** The Spotify context the list comes from (a playlist, an album), if it is one. */
    val contextUri: String? = null,
)

/**
 * Soloist as the session's player (Media3), for the playback service.
 *
 * What it shows comes from Soloist's WebSocket ([SoloistEngine.events]): the
 * song, the queue around it, playing or not, shuffle and repeat; the position
 * from Soloist's word on it, carried on by the music actually heard
 * ([SoloistAudio.positionNow]), so the lyrics stay on the music.
 *
 * **No effects.** It offers no speed or pitch command, and the audio never
 * passes through Fluidify's effects chain (Alessio, D2): Soloist plays
 * untouched. [EFFECTS_OFF] is what the player screen reads (S6) to hide them.
 */
@UnstableApi
class SoloistPlayer(
    looper: Looper,
    private val engine: SoloistEngine,
    private val audio: SoloistAudio?,
    private val sender: SoloistQueueSender,
    private val io: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : SimpleBasePlayer(looper) {
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var status: String? = null
    private var current: SoloistEntity? = null
    private var previous: List<SoloistEntity> = emptyList()
    private var upcoming: List<SoloistEntity> = emptyList()
    private var position: SoloistPosition? = null
    private var shuffle = false
    private var repeat = "off"

    /** What the listener asked for last, shown until Soloist says otherwise. */
    private var wantPlaying: Boolean? = null

    init {
        main.launch {
            engine.events.collect { event ->
                if (apply(event)) invalidateState()
            }
        }
        // What Soloist already said, for a player made while it plays.
        io.launch { engine.send(SoloistMessages.getState()); engine.send(SoloistMessages.getQueue()) }
    }

    /** True when [event] changed what is shown. */
    private fun apply(event: SoloistEvent): Boolean {
        when (event) {
            is SoloistEvent.PlaybackState -> {
                status = event.status ?: status
                event.item?.let { if (it.uri != current?.uri) current = it }
                position = event.position ?: position
                event.options?.let { options ->
                    shuffle = options.shuffle ?: shuffle
                    repeat = options.repeat ?: repeat
                }
                wantPlaying = null
            }
            is SoloistEvent.TrackChanged -> {
                current = event.item
                position = SoloistPosition(0, System.currentTimeMillis(), if (status == "playing") 1.0 else 0.0)
                io.launch { engine.send(SoloistMessages.getQueue()) }
            }
            is SoloistEvent.PlaybackChanged -> {
                status = event.status
                wantPlaying = null
                position = position?.let { held(it, event.status) }
            }
            is SoloistEvent.PositionSync -> position = event.position
            is SoloistEvent.OptionsChanged -> {
                shuffle = event.options.shuffle ?: shuffle
                repeat = event.options.repeat ?: repeat
            }
            is SoloistEvent.QueueChanged -> {
                previous = event.previous.mapNotNull { it.item }.reversed()
                upcoming = event.upcoming.mapNotNull { it.item }
            }
            else -> return false
        }
        return true
    }

    /** A paused song's place stays where the music stopped; a playing one runs on. */
    private fun held(at: SoloistPosition, status: String): SoloistPosition {
        val now = System.currentTimeMillis()
        val placed = positionNow(at)
        return SoloistPosition(placed, now, if (status == "playing" || status == "buffering") 1.0 else 0.0)
    }

    private fun positionNow(at: SoloistPosition): Long {
        audio?.let { return it.positionNow(at) }
        if (at.speed == 0.0) return at.positionMs
        return at.positionMs + ((System.currentTimeMillis() - at.timestampMs) * at.speed).toLong().coerceAtLeast(0)
    }

    override fun getState(): State {
        val items = previous + listOfNotNull(current) + upcoming
        val index = if (current == null) C.INDEX_UNSET else previous.size
        val playing = wantPlaying ?: (status == "playing" || status == "buffering")
        val builder = State.Builder()
            .setAvailableCommands(COMMANDS)
            .setPlayWhenReady(playing, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(
                when {
                    current == null -> Player.STATE_IDLE
                    status == "buffering" -> Player.STATE_BUFFERING
                    else -> Player.STATE_READY
                },
            )
            .setShuffleModeEnabled(shuffle)
            .setRepeatMode(
                when (repeat) {
                    "track" -> Player.REPEAT_MODE_ONE
                    "context" -> Player.REPEAT_MODE_ALL
                    else -> Player.REPEAT_MODE_OFF
                },
            )
            .setPlaylist(items.mapIndexed { i, entity -> itemData(i, entity) })
        if (index != C.INDEX_UNSET) {
            val at = position
            builder.setCurrentMediaItemIndex(index)
                .setContentPositionMs { at?.let(::positionNow) ?: 0L }
        }
        return builder.build()
    }

    private fun itemData(index: Int, entity: SoloistEntity): MediaItemData {
        val metadata = MediaMetadata.Builder()
            .setTitle(entity.name)
            .setArtist(entity.artists.joinToString(", ").ifEmpty { null })
            .setAlbumTitle(entity.album)
            .setArtworkUri(entity.coverUrl?.let(Uri::parse))
            .build()
        val item = MediaItem.Builder().setMediaId(entity.uri).setMediaMetadata(metadata).build()
        return MediaItemData.Builder("$index ${entity.uri}")
            .setMediaItem(item)
            .setDurationUs(entity.durationMs?.let { it * 1000 } ?: C.TIME_UNSET)
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        wantPlaying = playWhenReady
        io.launch { engine.send(if (playWhenReady) SoloistMessages.play() else SoloistMessages.pause()) }
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val here = previous.size
        val target = if (mediaItemIndex == C.INDEX_UNSET) here else mediaItemIndex
        io.launch {
            when {
                target == here -> engine.send(SoloistMessages.seek(positionMs.coerceAtLeast(0)))
                target == here + 1 && positionMs <= 0 -> engine.send(SoloistMessages.skipNext())
                target == here - 1 && positionMs <= 0 -> engine.send(SoloistMessages.skipPrevious())
                else -> {
                    val uris = (previous + listOfNotNull(current) + upcoming).map { it.uri }
                    if (target in uris.indices) sender.play(SoloistPlayRequest(uris, target, positionMs.coerceAtLeast(0), paused = wantPlaying == false))
                }
            }
        }
        if (target == here) position = SoloistPosition(positionMs.coerceAtLeast(0), System.currentTimeMillis(), position?.speed ?: 0.0)
        return Futures.immediateVoidFuture()
    }

    override fun handleSetMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        val uris = mediaItems.map { it.mediaId }
        val index = if (startIndex == C.INDEX_UNSET) 0 else startIndex.coerceIn(0, (uris.size - 1).coerceAtLeast(0))
        val positionMs = if (startPositionMs == C.TIME_UNSET) 0L else startPositionMs
        // Shown at once (the queue as asked), corrected by Soloist's own word.
        val asked = mediaItems.map { item ->
            SoloistEntity(
                uri = item.mediaId,
                type = "track",
                name = item.mediaMetadata.title?.toString(),
                durationMs = item.mediaMetadata.durationMs,
                coverUrl = item.mediaMetadata.artworkUri?.toString(),
                artists = listOfNotNull(item.mediaMetadata.artist?.toString()),
                album = item.mediaMetadata.albumTitle?.toString(),
            )
        }
        previous = asked.take(index)
        current = asked.getOrNull(index)
        upcoming = asked.drop(index + 1)
        position = SoloistPosition(positionMs, System.currentTimeMillis(), 0.0)
        val paused = wantPlaying != true
        if (uris.isNotEmpty()) {
            io.launch {
                val context = mediaItems.firstOrNull()?.requestMetadata?.extras?.getString(CONTEXT_EXTRA)
                if (!sender.play(SoloistPlayRequest(uris, index, positionMs, paused, context))) {
                    // No Connect path (Soloist's device not known yet): its song alone, from the WebSocket.
                    engine.send(SoloistMessages.play(uris[index]))
                    if (positionMs > 0) engine.send(SoloistMessages.seek(positionMs))
                    if (paused) engine.send(SoloistMessages.pause())
                }
            }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> = Futures.immediateVoidFuture()

    override fun handleStop(): ListenableFuture<*> {
        wantPlaying = false
        io.launch { engine.send(SoloistMessages.pause()) }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
        shuffle = shuffleModeEnabled
        io.launch { engine.send(SoloistMessages.setShuffle(shuffleModeEnabled)) }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        repeat = when (repeatMode) {
            Player.REPEAT_MODE_ONE -> "track"
            Player.REPEAT_MODE_ALL -> "context"
            else -> "off"
        }
        io.launch { SoloistMessages.setRepeat(repeat).forEach(engine::send) }
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        main.cancel()
        return Futures.immediateVoidFuture()
    }

    companion object {
        /** A media item's request extra naming the Spotify context the queue comes from. */
        const val CONTEXT_EXTRA = "soloist.context"

        /** Soloist plays untouched: no speed, pitch, reverb, karaoke or crossfade of Fluidify's. */
        const val EFFECTS_OFF = true

        private val COMMANDS = Player.Commands.Builder()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_PREPARE,
                Player.COMMAND_STOP,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
                Player.COMMAND_SET_SHUFFLE_MODE,
                Player.COMMAND_SET_REPEAT_MODE,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_TIMELINE,
                Player.COMMAND_GET_METADATA,
                Player.COMMAND_SET_MEDIA_ITEM,
                Player.COMMAND_CHANGE_MEDIA_ITEMS,
            )
            .build()
    }
}
