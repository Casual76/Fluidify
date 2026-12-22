package dev.lelonio.square.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import dev.lelonio.square.data.CatalogArtist
import dev.lelonio.square.playback.creditedArtists
import dev.lelonio.square.ui.EXTRA_ARTIST_MEDIA_ID
import dev.lelonio.square.ui.EXTRA_ARTIST_NAMES
import dev.lelonio.square.ui.EXTRA_ARTIST_URI
import dev.lelonio.square.ui.EXTRA_CONTEXT_LABEL
import kotlinx.coroutines.delay

/**
 * Everything the player UI draws **except** the playback position.
 *
 * Position is deliberately kept out: it changes several times a second, and
 * anything that reads it recomposes at that rate. Keeping it in this class would
 * drag the whole screen — including a hundred-row list — along with the seek
 * bar, which is enough jank to make the audio stutter. See [rememberPositionMs].
 */
data class PlaybackState(
    val hasItem: Boolean = false,
    /** Spotify URI of the current track, for highlighting it in lists. */
    val mediaId: String? = null,
    val title: String = "",
    val artist: String = "",
    val artworkUrl: String? = null,
    val isPlaying: Boolean = false,
    /**
     * What the listener asked for, which is not always what is happening.
     *
     * A track being fetched is not playing yet, and the play button read that
     * as "still paused": every tap during a load meant play again, so the load
     * could not be called off and the button that says pause never appeared.
     * The glyph and the tap both follow this; [isPlaying] stays the fact, for
     * the things that follow the sound rather than the intent.
     */
    val wantsPlay: Boolean = false,
    val transportAvailable: Boolean = true,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    /** Tempo, 1.0 being the track as recorded. */
    val speed: Float = 1f,
    /** Pitch, independent of [speed]. */
    val pitch: Float = 1f,
    /**
     * Where this queue came from, ready to read: "Playlist · Estate 2025".
     *
     * Carried on the media item rather than derived here, because by the time
     * the player sees a track the only thing left of the tap that started it is
     * a URI, and a URI does not say whether it was reached from a playlist, an
     * album, an artist or a search.
     */
    val source: String = "",
    /**
     * Where the line under the title leads, when it leads anywhere.
     *
     * Both are null on a queue that came from somewhere with no page of its
     * own: a handful of search results, a track handed over by another device.
     * The labels are then plain text, which is what they have always been.
     */
    val artistUri: String? = null,
    /**
     * Each credited artist separately, so a line naming two of them opens the
     * one that was pressed. Empty when the source gave only the joined names.
     */
    val artists: List<dev.lelonio.square.data.CatalogArtist> = emptyList(),
    val contextUri: String? = null,
    /** The record the track is from, where the queue knows it (L1); see EXTRA_ALBUM_URI. */
    val albumUri: String? = null,
    /** Whether the source rates this track as explicit (L7); see EXTRA_EXPLICIT. */
    val explicit: Boolean = false,
    val lyricsTrack: LyricsTrack? = null,
) {
    // A prepared, paused queue can stay BUFFERING indefinitely without a play request.
    val waitingForPlay: Boolean get() = wantsPlay && isBuffering
    val canGoPrevious: Boolean get() = hasPrevious || hasItem
}

internal fun Player.seekToPreviousOrRestart() {
    if (mediaItemCount == 0) return
    if (hasPreviousMediaItem()) seekToPreviousMediaItem() else seekTo(0)
}

/**
 * The same picture, drawn from another device's playback.
 *
 * The player UI does not need to know where the music is: it is the same track,
 * the same artwork and the same buttons, and only the thing on the other end of
 * the buttons changes. [source] carries the device's name, where the screen
 * already draws the line about where a queue came from.
 *
 * `hasNext` and `hasPrevious` are simply true. The cluster does not say, and a
 * skip button greyed out on a device that would have obeyed is worse than one
 * that occasionally does nothing.
 */
fun dev.lelonio.square.data.RemotePlayback.asPlaybackState(on: String) = PlaybackState(
    hasItem = uri.isNotEmpty(),
    mediaId = uri,
    title = title,
    artist = artist,
    artworkUrl = coverUrl.ifEmpty { null },
    isPlaying = playing,
    // The one the buttons read. `isPlaying` drives the Canvas, which is why a
    // track playing in the next room animated here while both play/pause
    // buttons still showed Play: the screen was being told the music was going
    // and, in the same breath, that nobody had asked for it.
    wantsPlay = playing,
    durationMs = durationMs,
    lyricsTrack = uri.takeIf(String::isNotEmpty)?.let { LyricsTrack(it, title, artist, durationMs) },
    hasNext = true,
    hasPrevious = true,
    shuffleEnabled = shuffle,
    repeatMode = when {
        repeatTrack -> Player.REPEAT_MODE_ONE
        repeatContext -> Player.REPEAT_MODE_ALL
        else -> Player.REPEAT_MODE_OFF
    },
    source = on,
)

/**
 * The position of a track playing somewhere else.
 *
 * Counted here rather than asked for: the cluster says where the track was at a
 * given moment and arrives only when something changes, so between updates the
 * only honest way to draw a moving bar is to move it.
 */
@Composable
fun rememberRemotePositionMs(remote: dev.lelonio.square.data.RemotePlayback?): State<Long> {
    val position = remember { mutableLongStateOf(0L) }

    LaunchedEffect(remote?.uri, remote?.positionMs, remote?.playing) {
        val current = remote ?: run {
            position.longValue = 0
            return@LaunchedEffect
        }
        position.longValue = current.positionMs.coerceAtLeast(0)
        if (!current.playing) return@LaunchedEffect

        // Never past the end of the song: the other device goes on to the next one when it
        // pleases, and until it says so the clock here went on counting (G2-52).
        val end = current.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE
        position.longValue = position.longValue.coerceAtMost(end)
        while (position.longValue < end) {
            delay(250)
            position.longValue = (position.longValue + 250).coerceAtMost(end)
        }
    }

    return position
}

internal data class PlaybackCredit(
    val name: String = "",
    val uri: String? = null,
    val artists: List<CatalogArtist> = emptyList(),
) {
    fun containsLink(link: String?) = !link.isNullOrBlank() && (uri == link || artists.any { it.uri == link })
}

private fun MediaMetadata.credit(): PlaybackCredit? {
    val names = extras?.getStringArrayList(EXTRA_ARTIST_NAMES)?.filter(String::isNotBlank).orEmpty()
    val name = artist?.toString()?.takeIf(String::isNotBlank)
        ?: names.joinToString(", ").takeIf(String::isNotBlank)
        ?: albumArtist?.toString()?.takeIf(String::isNotBlank) ?: return null
    val artists = creditedArtists(extras).filter { it.name.isNotBlank() }
    return PlaybackCredit(name, extras?.getString(EXTRA_ARTIST_URI) ?: artists.firstOrNull()?.uri, artists)
}

/** The queue item has a known identity. Media3's merged metadata can lag behind
 * across several callbacks, including callbacks that only change playback controls. */
internal class PlaybackCredits(seed: PlaybackState) {
    private var id = seed.mediaId
    private var title = seed.title
    private var previousTitle = ""
    private var current = PlaybackCredit(seed.artist, seed.artistUri, seed.artists)
    private var lastMerged: PlaybackCredit? = null
    private var prior = emptyList<PlaybackCredit>()

    fun read(item: MediaItem?, metadata: MediaMetadata): PlaybackCredit {
        val nextId = item?.mediaId
        val merged = metadata.credit()
        if (nextId != id) {
            if (!id.isNullOrBlank()) {
                prior = listOfNotNull(current, lastMerged)
                previousTitle = title
            }
            id = nextId
            current = PlaybackCredit()
        }
        title = item?.mediaMetadata?.title?.toString().orEmpty()
        val own = item?.mediaMetadata?.credit()
        val creditId = metadata.extras?.getString(EXTRA_ARTIST_MEDIA_ID)
        val fresh = merged?.let { candidate ->
            if (creditId != null) return@let candidate.takeIf { creditId == nextId }
            // Media3 may switch titles before replacing the previous scalar URI.
            val newTitle = title.isNotBlank() && title != previousTitle && title == metadata.title?.toString()
            if (!newTitle && prior.any { it.name == candidate.name }) return@let null
            fun reused(uri: String?) = prior.any { it.containsLink(uri) }
            val primary = metadata.extras?.getString(EXTRA_ARTIST_URI)
            val named = candidate.artists
            // A complete, title-matched list can carry a shared artist even when
            // this source has no track ID. Never graft stale extras onto a new name.
            val coherent = named.isNotEmpty() && (candidate.name == named.joinToString(", ") { it.name } ||
                candidate.name == named.first().name)
            // «A, X» then «X»: nothing here is new but the credit itself, which did change with
            // the title. The same name again could still be a homonym under old links.
            val changed = newTitle && primary == named.firstOrNull()?.uri &&
                prior.none { it.name == candidate.name || it.artists == named }
            val validList = coherent && (named.any { !reused(it.uri) } || (newTitle && primary == null) || changed)
            val artists = if (!validList) emptyList() else named.filter { artist ->
                !reused(artist.uri) || (newTitle && prior.any { artist in it.artists })
            }
            val uri = candidate.uri?.takeIf { link ->
                !reused(link) || artists.firstOrNull()?.let { it == named.first() && it.uri == link } == true
            }
            if (uri == null && artists.isEmpty() && current.name == candidate.name) current
            else PlaybackCredit(candidate.name, uri, artists)
        }
        current = when {
            item == null -> PlaybackCredit()
            own != null -> {
                // A name-only queue entry need not discard confirmed links on a
                // later partial update. The queue retains precedence on conflict.
                // Without a track ID, the title and the name must both be this entry's.
                val supplement = fresh?.takeIf { if (creditId != null) creditId == nextId
                    else title.isNotBlank() && title == metadata.title?.toString() &&
                        it.name == own.name && (it.uri != null || it.artists.isNotEmpty()) }
                    ?: current.takeIf { it.name == own.name }
                if (supplement == null || (supplement.name != own.name && supplement.artists.firstOrNull()?.name != own.name))
                    own
                else own.copy(uri = own.uri ?: supplement.uri, artists = own.artists.ifEmpty { supplement.artists })
            }
            fresh != null -> fresh
            !nextId.isNullOrBlank() -> current
            else -> PlaybackCredit()
        }
        lastMerged = merged
        return current
    }
}

/** How long an empty freshly connected player is given before it is believed. */
private const val EMPTY_PLAYER_GRACE_MS = 4_000L

/**
 * Mirrors the slow-changing part of a [Player] into Compose state.
 *
 * The one place in this file that touches Media3's unstable API: the duration the metadata
 * carries (`MediaMetadata.durationMs`), which is the only way to know a track's length before the
 * player has loaded it. The opt-in is here and not on the file, where it covered everything else.
 */
@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun rememberPlaybackState(
    player: Player?,
    /**
     * What to report until the media controller connects.
     *
     * Connecting takes a few hundred milliseconds, and the whole player is left
     * uncomposed while there is no item, so without this the app came back from
     * the launcher showing the home page underneath until the controller
     * landed. Read from the saved session, which already holds the track.
     */
    seed: PlaybackState? = null,
): State<PlaybackState> {
    val state = remember { mutableStateOf(seed ?: PlaybackState()) }
    // Whether a live player has ever answered. Once one has, the saved session
    // is out of date by definition — going back to it when the controller drops
    // is what made the player flash the previous track on the way back into the
    // app.
    val seenLive = remember { mutableStateOf(false) }
    // Whether a live player has ever had a track in it.
    //
    // Connecting and being ready are not the same thing. The controller answers
    // in a few tens of milliseconds, but when the service had been stopped the
    // player behind it is empty for another second and a half while the engine
    // reconnects and the queue is restored. Answering "no track" during that
    // window is not news, it is the service still getting dressed, and taking
    // it at its word is what made the mini player vanish on the way back in and
    // reappear a moment later.
    val seenItem = remember { mutableStateOf(false) }
    val credits = remember { PlaybackCredits(state.value) }

    DisposableEffect(player) {
        if (player == null) {
            if (!seenLive.value) state.value = seed ?: PlaybackState()
            return@DisposableEffect onDispose {}
        }
        seenLive.value = true

        fun snapshot() {
            val item = player.currentMediaItem
            val metadata = player.mediaMetadata
            val credit = credits.read(item, metadata)
            val next = PlaybackState(
                hasItem = item != null,
                mediaId = item?.mediaId,
                title = metadata.title?.toString().orEmpty(),
                artist = credit.name,
                artworkUrl = metadata.artworkUri?.toString(),
                isPlaying = player.isPlaying,
                wantsPlay = player.playWhenReady,
                transportAvailable = player.isCommandAvailable(Player.COMMAND_PLAY_PAUSE),
                isBuffering = player.playbackState == Player.STATE_BUFFERING,
                durationMs = metadata.durationMs ?: player.duration.coerceAtLeast(0),
                hasNext = player.hasNextMediaItem(),
                hasPrevious = player.hasPreviousMediaItem(),
                shuffleEnabled = player.shuffleModeEnabled,
                repeatMode = player.repeatMode,
                speed = player.playbackParameters.speed,
                pitch = player.playbackParameters.pitch,
                source = metadata.extras?.getString(EXTRA_CONTEXT_LABEL).orEmpty(),
                artistUri = credit.uri,
                artists = credit.artists,
                contextUri = metadata.extras?.getString(dev.lelonio.square.ui.EXTRA_CONTEXT_URI),
                albumUri = metadata.extras?.getString(dev.lelonio.square.ui.EXTRA_ALBUM_URI),
                explicit = metadata.extras?.getBoolean(dev.lelonio.square.ui.EXTRA_EXPLICIT) == true,
                // The merged player metadata can still describe the previous item.
                lyricsTrack = item?.lyricsTrack(),
            )
            if (next.hasItem) {
                seenItem.value = true
            } else if (!seenItem.value && state.value.hasItem) {
                // Still getting dressed: keep what is on screen rather than
                // clearing it. Bounded by seenItem, so the first real track
                // ends this for good, and by the timeout below, so a queue that
                // genuinely is empty does not leave a stale track behind for
                // the life of the screen.
                return
            }
            // Equality check, not blind assignment: the player emits events far
            // more often than these fields actually change.
            if (next != state.value) state.value = next
        }

        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = snapshot()
        }
        player.addListener(listener)
        snapshot()

        onDispose { player.removeListener(listener) }
    }

    // The end of the grace period above. Long enough for a cold service to
    // restore its queue, measured at about 1.6 seconds, and short enough that
    // an empty player really is empty by the time it expires.
    LaunchedEffect(player) {
        if (player == null || seenItem.value) return@LaunchedEffect
        delay(EMPTY_PLAYER_GRACE_MS)
        if (!seenItem.value && player.currentMediaItem == null) {
            seenItem.value = true
            state.value = PlaybackState()
        }
    }

    return state
}

/**
 * The upcoming tracks, taken from the player's timeline.
 *
 * Rebuilt only when the timeline or the current item changes, not on every
 * event: walking a hundred media items is not something to do four times a
 * second.
 */
@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun rememberQueue(player: Player?): State<List<QueueEntry>> {
    val queue = remember { mutableStateOf(emptyList<QueueEntry>()) }

    DisposableEffect(player) {
        if (player == null) {
            queue.value = emptyList()
            return@DisposableEffect onDispose {}
        }

        fun rebuild() {
            val current = player.currentMediaItemIndex
            // From the playing track onwards. What has already been heard is
            // not a queue — it is history, and it pushed what comes next off
            // the bottom of the panel on any list longer than a screen.
            queue.value = (current until player.mediaItemCount).map { index ->
                val metadata = player.getMediaItemAt(index).mediaMetadata
                QueueEntry(
                    index = index,
                    uri = player.getMediaItemAt(index).mediaId,
                    title = metadata.title?.toString().orEmpty(),
                    artist = metadata.artist?.toString().orEmpty(),
                    artworkUrl = metadata.artworkUri?.toString(),
                    queued = metadata.extras
                        ?.getBoolean(dev.lelonio.square.ui.EXTRA_PLAY_NEXT) == true,
                    isCurrent = index == current,
                    recommended = metadata.extras?.getBoolean(
                        dev.lelonio.square.playback.soloist.SoloistContexts.RECOMMENDED_EXTRA,
                    ) == true,
                    durationMs = metadata.durationMs ?: 0L,
                    explicit = metadata.extras?.getBoolean(dev.lelonio.square.ui.EXTRA_EXPLICIT) == true,
                )
            }
        }

        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(
                        Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                    )
                ) {
                    rebuild()
                }
            }
        }
        player.addListener(listener)
        rebuild()

        onDispose { player.removeListener(listener) }
    }

    return queue
}

/**
 * Playback position, observed on discontinuities and polled while playing.
 *
 * Separate from [PlaybackState] so only the seek bar reads it. The engine
 * reports position once a second, which on screen would advance in visible
 * steps; polling four times a second smooths it out and costs nothing when
 * paused, because the loop simply does not run.
 */
@Composable
fun rememberPositionMs(player: Player?, isPlaying: Boolean): State<Long> {
    val position = remember(player) { mutableLongStateOf(0L) }

    DisposableEffect(player) {
        if (player == null) return@DisposableEffect onDispose {}
        var active = true
        val listener = object : Player.Listener {
            override fun onEvents(source: Player, events: Player.Events) {
                if (active && source === player) position.longValue = source.currentPosition.coerceAtLeast(0L)
            }
        }
        player.addListener(listener)
        onDispose { active = false; player.removeListener(listener) }
    }

    LaunchedEffect(player, isPlaying) {
        if (player == null) {
            position.longValue = 0
            return@LaunchedEffect
        }
        position.longValue = player.currentPosition.coerceAtLeast(0)
        if (!isPlaying) return@LaunchedEffect

        while (true) {
            delay(250)
            position.longValue = player.currentPosition.coerceAtLeast(0)
        }
    }

    return position
}
