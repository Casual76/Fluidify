package dev.lelonio.square.ui.player

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import dev.lelonio.square.R
import dev.lelonio.square.ui.theme.PictureTone
import dev.lelonio.square.ui.theme.pictureToneOf

/**
 * The track's Canvas: a few seconds of video, looping behind the player.
 *
 * A second player instance, deliberately. The audio still comes from librespot —
 * this one is muted and only ever renders pictures. Feeding the clip through the
 * media session's player instead would mean the notification, the lock screen
 * and the queue all thought a video was the current item.
 *
 * Rendered into a TextureView, which is the whole reason this is inflated from a
 * layout instead of built in code — `surface_type` has no setter.
 *
 * A SurfaceView, the default, does render the clip: that much was checked, and
 * an earlier note here recorded it as proof that the surface type did not
 * matter. It does. A SurfaceView is composited by the system in its own window,
 * beneath the app's, and is therefore invisible to anything that records the
 * view hierarchy into a graphics layer — which is exactly what the glass panes
 * sample. They were refracting an empty layer, so they came out as flat
 * translucent rectangles with the video showing through them rather than in
 * them. A TextureView draws like any other view and can be recorded.
 *
 * Follows [isPlaying] so pausing the music stills the picture too; a clip that
 * keeps looping over a paused track reads as the app having lost track of
 * itself.
 */
@UnstableApi
@Composable
fun CanvasSurface(
    url: String,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    /**
     * Called when there is actually a picture on the surface.
     *
     * Between `prepare()` and the first decoded frame a TextureView is empty,
     * and on a slow connection that is a second or more of nothing where the
     * cover used to be. The caller keeps the cover up until this fires.
     */
    onFirstFrame: () -> Unit = {},
    /**
     * The clip's shape, as width over height, once the decoder knows it.
     *
     * Canvases are nine by sixteen almost without exception, and the caller that
     * needs this — the now-playing panel, which grows its slot to fit the clip —
     * assumes that until this says otherwise. It is reported rather than
     * assumed because "almost" is not "always", and a square clip in a slot cut
     * for a tall one is a cropped picture with two empty bands.
     */
    onAspectRatio: (Float) -> Unit = {},
    /**
     * How bright and how dark the clip gets, as far as it has been seen; see [PictureTone].
     *
     * For the glass standing on it. Looked at three times and then never again, see [ClipLooks]: what is told
     * only ever widens, so the glass over a flickering clip does not flicker with it.
     */
    onTone: (PictureTone) -> Unit = {},
) {
    val context = LocalContext.current
    val surface = remember(url) { arrayOfNulls<PlayerView>(1) }

    // Whether this clip has ever put a picture on screen. Until it has, the
    // player is allowed to run whatever the music is doing: a decoder asked to
    // stay paused from the first frame never renders one, so opening the player
    // on a paused track showed nothing at all. Muted from the start, so the
    // moment of motion this costs is silent and lasts one frame.
    var shown by remember(url) { mutableStateOf(false) }

    val sourceOwner = remember(url) { java.util.concurrent.atomic.AtomicBoolean(true) }
    val exoPlayer = remember(url) {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(context)
                .setDataSourceFactory(dev.lelonio.square.playback.SpotifyMediaDataSource.factory(context, ownerCurrent = { sourceOwner.get() })))
            .build().apply {
            // Canvases ship with an audio track often enough to matter, and it
            // is not enough to turn it down.
            //
            // At volume zero the audio renderer is still selected, still
            // decoded, and still given an AudioTrack of its own — a second
            // output opened underneath the one librespot is writing into, on
            // every song that has a Canvas. That is the moment the log shows
            // the primary track underrunning, and it is why a song with a
            // Canvas was slow to start and sometimes did not start. Refusing
            // the track type means the renderer is never enabled and no output
            // is ever opened; the volume stays at zero as well, because a
            // second belt costs nothing.
            trackSelectionParameters = trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build()
            volume = 0f
            setMediaItem(MediaItem.fromUri(url))
            repeatMode = Player.REPEAT_MODE_ONE
            prepare()
        }
    }

    LaunchedEffect(exoPlayer, isPlaying, shown) {
        exoPlayer.playWhenReady = isPlaying || !shown
    }

    val ready = rememberUpdatedState(onFirstFrame)
    val shape = rememberUpdatedState(onAspectRatio)
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) {
                if (size.width <= 0 || size.height <= 0) return
                // The pixels are not always square: the ratio the decoder
                // reports is the one that turns stored pixels into displayed
                // ones, and leaving it out is how a clip comes out subtly
                // stretched on the one device that needed it.
                val width = size.width * size.pixelWidthHeightRatio
                shape.value(width / size.height)
            }

            override fun onRenderedFirstFrame() {
                // The picture exists now, so the clip goes back to following
                // the music — and rewinds, since what it played to get here is
                // a moment nobody asked to watch.
                if (!shown) {
                    shown = true
                    exoPlayer.seekTo(0L)
                }
                ready.value()
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    DisposableEffect(exoPlayer) {
        onDispose { sourceOwner.set(false); exoPlayer.release() }
    }

    val tone = rememberUpdatedState(onTone)
    val looks = remember(exoPlayer) {
        ClipLooks(
            look = {
                // Sixteen dots a side are enough for a patch, and small for the wait there is in this: the frame
                // is read back from the graphics chip, on this thread, which is why there are three and no more.
                val texture = surface[0]?.videoSurfaceView as? android.view.TextureView
                val frame = runCatching { texture?.takeIf { it.isAvailable }?.getBitmap(16, 16) }.getOrNull()
                // Nothing at all in it, not even black: the first frame is on its way there still.
                val there = frame != null && (0 until 16).any { frame.getPixel(it, it) != 0 }
                (if (there) frame?.let(::pictureToneOf) else null).also { frame?.recycle() }
            },
            tell = { tone.value(it) },
        )
    }
    LaunchedEffect(looks, shown, isPlaying) { if (shown) looks.go(isPlaying) }

    AndroidView(
        factory = { ctx ->
            // Cropping to fill and the transparent shutter come from the layout;
            // canvases are 9:16 and the screen rarely is, so the alternative to
            // cropping is bars.
            val view = android.view.LayoutInflater.from(ctx)
                .inflate(R.layout.canvas_surface, null) as PlayerView
            view.player = exoPlayer
            surface[0] = view
            view
        },
        // Nothing here changes with recomposition; the player is swapped by
        // remember(url) when the track does.
        update = {},
        modifier = modifier,
    )
}

/**
 * How bright a clip gets, in three looks at it.
 *
 * Each of them holds the thread the app draws on until the graphics chip has answered (A-15), so there are few and
 * none in the middle of the clip's coming up, where a lost frame would be seen. The first is as it begins to, with
 * nothing of it on the screen yet: later, a white clip came up light and was made darker a second time (review of
 * 22/12). It is taken of whatever is there, for a player opened on a paused song. The others are taken of a clip that moves:
 * nine looks at the same still frame were all there were for a song started a moment later, and a clip that went
 * from dark to white kept the glass of the dark one to its end (A-7).
 */
internal class ClipLooks(
    private val look: () -> PictureTone?,
    /** Told each time it turns out wider than it was. */
    private val tell: (PictureTone) -> Unit,
) {
    private var taken = 0
    private var tries = 0
    private var seen: PictureTone? = null

    /** From here on the clip is [playing], or is not. Cancelled and asked again when that changes. */
    suspend fun go(playing: Boolean) {
        // Said to be there a moment before it can be read back: asked again, for a moment.
        while (taken == 0) {
            kotlinx.coroutines.delay(FIRST_LOOK_MS)
            tries++
            if (take() || tries == FIRST_TRIES) taken = 1
        }
        while (playing && taken < LOOKS) {
            kotlinx.coroutines.delay(if (taken < LOOKS - 1) SECOND_LOOK_MS else LAST_LOOK_MS)
            taken++
            take()
        }
    }

    /** False when there was nothing to see. */
    private fun take(): Boolean {
        val now = look() ?: return false
        val whole = seen?.and(now) ?: now
        if (whole != seen) tell(whole)
        seen = whole
        return true
    }

    companion object {
        const val LOOKS = 3
        const val FIRST_LOOK_MS = 50L
        const val FIRST_TRIES = 4

        /** A Canvas is three to eight seconds: the second look is in the middle of the short ones… */
        const val SECOND_LOOK_MS = 1_700L

        /** …and the third near the end of the long ones, which can be white there and nowhere else (N-13). */
        const val LAST_LOOK_MS = 4_800L
    }
}
