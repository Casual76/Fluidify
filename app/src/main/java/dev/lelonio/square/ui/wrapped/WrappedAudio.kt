package dev.lelonio.square.ui.wrapped

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import dev.lelonio.square.data.SpotifyMediaClient
import dev.lelonio.square.data.SpotifyNetworkPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * The music under the stories, without touching the listener's queue.
 *
 * Each story names the stretch of its song Spotify plays under it (the song's 30-second preview,
 * or a sound of the Wrapped's own). Square plays it with a `MediaPlayer` of its own that holds the
 * audio focus while the stories are open (`StoryAudio`, `e5aff719`, Lelonio, GPL-3.0-or-later);
 * Fluidify does the same, for the same reason: its own player ([AudioFocusController] in `core`)
 * pauses on a transient loss of focus and resumes where it was when the focus comes back. So the
 * song that was playing stops at its second, the queue and the position stay as they were, and
 * closing the stories gives the focus back, which lets it go on.
 *
 * Differences from Square: the preview is fetched through the app's network policy (manual
 * offline mode stops it, like every request to Spotify) and played from memory; the focus is
 * asked only when a story really has music; the user can mute it; a pause of the stories pauses
 * it; a permanent loss (another app, or Fluidify's own player started from the song pill) stops it
 * for good; a call pauses it and gives it back afterwards.
 *
 * Main thread only, like the composition that owns it.
 */
internal class WrappedAudio(context: Context, private val scope: CoroutineScope) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val http by lazy { SpotifyMediaClient.create() }

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener(::onFocusChange, Handler(Looper.getMainLooper()))
        .build()

    private var holdsFocus = false
    /** Given away for good: nothing here plays again until the stories are opened again. */
    private var focusLost = false
    /** Taken for a while (a call): back when the focus is. */
    private var focusPaused = false

    private var player: MediaPlayer? = null
    private var playing: String? = null
    private var wanted: String? = null
    private var loadJob: Job? = null
    private var fadeJob: Job? = null

    /** What the stories ask: paused by the user, or with the app out of sight. */
    private var paused = false
    private var muted = false

    /** The previews fetched in this opening of the stories, so going back does not fetch again. */
    private val kept = object : LinkedHashMap<String, ByteArray>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?) = size > KEPT
    }

    /** The stretch for the story on screen; null for a story without music. */
    fun play(url: String?) {
        if (url == wanted) return
        wanted = url
        loadJob?.cancel()
        fadeOutAndRelease()
        if (url == null || focusLost || handingOver) return
        loadJob = scope.launch {
            val bytes = kept[url] ?: fetch(url)?.also { kept[url] = it } ?: return@launch
            if (wanted != url) return@launch
            start(url, bytes)
        }
    }

    /** Fetches the next story's stretch while this one is read. */
    fun prefetch(url: String?) {
        if (url == null || url in kept || focusLost) return
        scope.launch { fetch(url)?.let { kept[url] = it } }
    }

    fun setPaused(value: Boolean) {
        paused = value
        apply()
    }

    fun setMuted(value: Boolean) {
        muted = value
        apply()
    }

    /** The stories are closing: everything stops and the focus goes back to whoever had it. */
    fun release() {
        stopNow()
        if (!handingOver) abandonFocus()
    }

    /**
     * The song pill was tapped: Fluidify's own player is about to play the song. The music stops
     * now, but the focus is given back a moment later, once the new queue has reached the player.
     *
     * Given back at once, Fluidify's player would take the focus back and resume the song it was
     * playing before the stories (it paused for them) for the moment the new queue takes to
     * arrive. Held a moment longer, the new queue arrives while the player is still paused for the
     * stories, and the returning focus starts the new song instead. If the player asks for the
     * focus itself in the meantime, it simply takes it ([onFocusChange], a permanent loss).
     */
    fun handOver() {
        stopNow()
        if (!holdsFocus || handingOver) return
        handingOver = true
        Handler(Looper.getMainLooper()).postDelayed({
            handingOver = false
            abandonFocus()
        }, HANDOVER_MS)
    }

    private var handingOver = false

    private fun stopNow() {
        loadJob?.cancel()
        fadeJob?.cancel()
        player?.let { runCatching { it.release() } }
        player = null
        playing = null
        wanted = null
        kept.clear()
    }

    private fun apply() {
        val current = player ?: return
        runCatching {
            if (paused || muted || focusPaused) {
                if (current.isPlaying) current.pause()
            } else if (!current.isPlaying && playing != null) {
                if (requestFocus()) current.start()
            }
        }
    }

    private fun start(url: String, bytes: ByteArray) {
        val next = MediaPlayer()
        player = next
        playing = url
        runCatching {
            next.setAudioAttributes(attributes)
            next.setDataSource(BytesSource(bytes))
            next.isLooping = true
            next.setVolume(STORY_VOLUME, STORY_VOLUME)
            next.setOnPreparedListener { prepared ->
                if (player !== prepared) return@setOnPreparedListener
                if (!paused && !muted && !focusPaused && requestFocus()) prepared.start()
            }
            next.setOnErrorListener { failed, _, _ ->
                if (player === failed) {
                    player = null
                    playing = null
                }
                runCatching { failed.release() }
                true
            }
            next.prepareAsync()
        }.onFailure {
            android.util.Log.i(TAG, "story music not played: ${it.javaClass.simpleName}")
            runCatching { next.release() }
            if (player === next) {
                player = null
                playing = null
            }
        }
    }

    /** Out over a third of a second, rather than cut. */
    private fun fadeOutAndRelease() {
        val old = player ?: return
        player = null
        playing = null
        fadeJob = scope.launch {
            try {
                if (runCatching { old.isPlaying }.getOrDefault(false)) {
                    for (step in FADE_STEPS - 1 downTo 0) {
                        val volume = STORY_VOLUME * step / FADE_STEPS
                        runCatching { old.setVolume(volume, volume) }
                        delay(FADE_STEP_MS)
                    }
                }
            } finally {
                runCatching { old.release() }
            }
        }
    }

    private suspend fun fetch(url: String): ByteArray? {
        if (!url.startsWith("https://")) return null
        val permit = runCatching { SpotifyNetworkPolicy.capture() }.getOrNull() ?: return null
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .tag(SpotifyNetworkPolicy.Permit::class.java, permit)
                    .build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val body = response.body ?: return@use null
                    if (body.contentLength() > MAX_PREVIEW) return@use null
                    val bytes = body.bytes()
                    bytes.takeIf { it.size in 1..MAX_PREVIEW }
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                android.util.Log.i(TAG, "story music not fetched: ${failure.javaClass.simpleName}")
                null
            }
        }
    }

    private fun requestFocus(): Boolean {
        if (focusLost) return false
        if (holdsFocus) return true
        val granted = audioManager?.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        holdsFocus = granted
        return granted
    }

    private fun abandonFocus() {
        if (!holdsFocus) return
        holdsFocus = false
        audioManager?.abandonAudioFocusRequest(focusRequest)
    }

    private fun onFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                focusPaused = false
                apply()
            }
            // Another player for good, Fluidify's own included (the song pill plays the song).
            AudioManager.AUDIOFOCUS_LOSS -> {
                focusLost = true
                holdsFocus = false
                loadJob?.cancel()
                player?.let { runCatching { it.release() } }
                player = null
                playing = null
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
            -> {
                focusPaused = true
                apply()
            }
        }
    }

    /** A preview held in memory, read by the platform player. */
    private class BytesSource(private val bytes: ByteArray) : MediaDataSource() {
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position >= bytes.size) return -1
            val count = minOf(size.toLong(), bytes.size - position).toInt()
            System.arraycopy(bytes, position.toInt(), buffer, offset, count)
            return count
        }

        override fun getSize(): Long = bytes.size.toLong()
        override fun close() = Unit
    }

    private companion object {
        /** The volume Spotify plays a story's music at (Square's measure). */
        const val STORY_VOLUME = 0.5f
        const val FADE_STEPS = 10
        const val FADE_STEP_MS = 35L
        /** A 30-second preview is about half a megabyte; anything far larger is not one. */
        const val MAX_PREVIEW = 3 * 1024 * 1024
        const val KEPT = 6
        /** About as long as a new queue takes to reach the player from a tap. */
        const val HANDOVER_MS = 800L
        const val TAG = "FluidifyWrapped"
    }
}
