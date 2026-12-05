package dev.lelonio.square.ui.wrapped

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import dev.lelonio.square.data.SpotifyNetworkPolicy
import dev.lelonio.square.data.wrapped.SpotifyWrapped
import dev.lelonio.square.ui.wrapped.WrappedFocusPolicy.Held
import dev.lelonio.square.ui.wrapped.WrappedFocusPolicy.Step
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * The music under the stories, without touching the listener's queue.
 *
 * Each story names the stretch of its song Spotify plays under it (the song's 30-second preview,
 * or a sound of the Wrapped's own). Square plays it with a `MediaPlayer` of its own that holds the
 * audio focus while the stories are open (`StoryAudio`, `e5aff719`, Lelonio, GPL-3.0-or-later).
 * Fluidify holds the focus **only while the preview really sounds** ([WrappedFocusPolicy]): its own
 * player (`AudioFocusController` in `core`) pauses on a transient loss and resumes where it was when
 * the focus comes back, so the song that was playing stops at its second, the queue and the
 * position stay as they were, and as soon as the stories are silent (paused, muted, a story
 * without music, a preview still loading or failed) the song is free to play again.
 *
 * Also Fluidify's: the preview is fetched through the app's network policy (manual offline mode
 * stops it) with one shared client, and played from memory; asked during a call, the focus comes
 * when the call ends (delayed gain); a permanent loss (another player, Fluidify's own included)
 * stops it for good; the song pill hands the focus to Fluidify's player ([handOver]).
 *
 * Main thread only, like the composition that owns it.
 */
internal class WrappedAudio(
    context: Context,
    private val scope: CoroutineScope,
    focusRequestAllowed: Boolean,
) {

    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes)
        .setAcceptsDelayedFocusGain(true)
        .setOnAudioFocusChangeListener(::onFocusChange, handler)
        .build()

    private var state = WrappedFocusPolicy.State(music = false, ready = false, focusRequestAllowed = focusRequestAllowed)

    private var player: MediaPlayer? = null
    private var wanted: String? = null
    private var loadJob: Job? = null
    private var fades = 0

    /** Bumped by [stopNow]: a fetch that lands afterwards is dropped, not kept. */
    private var generation = 0

    /** The previews fetched in this opening of the stories, so going back does not fetch again. */
    private val kept = object : LinkedHashMap<String, ByteArray>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?) = size > KEPT
    }

    /** Fetches on their way, so a prefetch and a play of the same preview fetch it once. */
    private val inFlight = HashMap<String, Deferred<ByteArray?>>()

    private val handOverTimeout = Runnable { finishHandOver() }

    /** The stretch for the story on screen; null for a story without music. */
    fun play(url: String?) {
        if (url == wanted) return
        wanted = url
        loadJob?.cancel()
        fadeOutAndRelease()
        state = state.copy(music = url != null, ready = false)
        settle()
        if (url == null || state.lost || state.handingOver) return
        val at = generation
        loadJob = scope.launch {
            val bytes = bytesFor(url)
            if (at != generation || wanted != url) return@launch
            if (bytes == null) {
                state = state.copy(music = false)
                settle()
                return@launch
            }
            prepare(bytes)
        }
    }

    /** Fetches the next story's stretch while this one is read. */
    fun prefetch(url: String?) {
        if (url == null || state.lost || state.handingOver || url in kept || url in inFlight) return
        scope.launch { bytesFor(url) }
    }

    fun setPaused(value: Boolean) {
        if (state.paused == value) return
        state = state.copy(paused = value)
        settle()
    }

    fun setMuted(value: Boolean) {
        if (state.muted == value) return
        state = state.copy(muted = value)
        settle()
    }

    fun setFocusRequestAllowed(value: Boolean) {
        if (state.focusRequestAllowed == value) return
        state = state.copy(focusRequestAllowed = value)
        settle()
    }

    /** The stories are closing: everything stops and the focus goes back to whoever had it. */
    fun release() {
        stopNow()
        if (!state.handingOver) settle()
    }

    /**
     * The song pill was tapped: Fluidify's own player is about to play the song. The music stops
     * now and the focus stays until Fluidify's player takes it back (a permanent loss here), which
     * it does when it plays; given back at once, the song from before the stories would resume for
     * the moment the new queue takes to arrive. If nothing takes it (the song went to another
     * device, or did not start) it is given back after [HANDOVER_TIMEOUT_MS].
     */
    fun handOver() {
        stopNow()
        if (state.held == Held.NONE) {
            settle()
            return
        }
        state = state.copy(handingOver = true)
        handler.postDelayed(handOverTimeout, HANDOVER_TIMEOUT_MS)
    }

    private fun finishHandOver() {
        handler.removeCallbacks(handOverTimeout)
        if (!state.handingOver) return
        state = state.copy(handingOver = false, music = false, ready = false)
        settle()
    }

    /** Does what the focus rules say, then plays or pauses the preview to match. */
    private fun settle() {
        val step = WrappedFocusPolicy.step(state)
        if (step == Step.REQUEST) request()
        player?.let { current ->
            runCatching {
                if (WrappedFocusPolicy.audible(state)) {
                    if (!current.isPlaying) current.start()
                } else if (current.isPlaying) {
                    current.pause()
                }
            }
        }
        if (step == Step.ABANDON) abandon()
    }

    private fun request() {
        val result = audioManager?.requestAudioFocus(focusRequest)
        state = state.copy(
            held = when (result) {
                AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> Held.HELD
                AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> Held.WAITING
                else -> Held.NONE
            },
            interrupted = false,
        )
    }

    private fun abandon() {
        audioManager?.abandonAudioFocusRequest(focusRequest)
        state = state.copy(held = Held.NONE, interrupted = false)
    }

    private fun onFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (state.held == Held.NONE) return
                state = state.copy(held = Held.HELD, interrupted = false)
            }
            // Another player for good, Fluidify's own included (the song pill plays the song).
            AudioManager.AUDIOFOCUS_LOSS -> {
                handler.removeCallbacks(handOverTimeout)
                stopNow()
                state = state.copy(lost = true, held = Held.NONE, handingOver = false, interrupted = false)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
            -> state = state.copy(interrupted = true)
        }
        settle()
    }

    private fun prepare(bytes: ByteArray) {
        val next = MediaPlayer()
        player = next
        runCatching {
            next.setAudioAttributes(attributes)
            next.setDataSource(BytesSource(bytes))
            next.isLooping = true
            next.setVolume(STORY_VOLUME, STORY_VOLUME)
            next.setOnPreparedListener { prepared ->
                if (player !== prepared) return@setOnPreparedListener
                state = state.copy(ready = true)
                settle()
            }
            next.setOnErrorListener { failed, _, _ ->
                if (player === failed) {
                    player = null
                    state = state.copy(music = false, ready = false)
                    settle()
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
                state = state.copy(music = false, ready = false)
                settle()
            }
        }
    }

    /** Out over a third of a second, rather than cut; the focus stays until it is out. */
    private fun fadeOutAndRelease() {
        val old = player ?: return
        player = null
        if (!runCatching { old.isPlaying }.getOrDefault(false)) {
            runCatching { old.release() }
            return
        }
        fades++
        state = state.copy(fading = true)
        scope.launch {
            try {
                for (step in FADE_STEPS - 1 downTo 0) {
                    val volume = STORY_VOLUME * step / FADE_STEPS
                    runCatching { old.setVolume(volume, volume) }
                    delay(FADE_STEP_MS)
                }
            } finally {
                runCatching { old.release() }
                fades--
                if (fades == 0) {
                    state = state.copy(fading = false)
                    settle()
                }
            }
        }
    }

    private fun stopNow() {
        generation++
        loadJob?.cancel()
        player?.let { runCatching { it.release() } }
        player = null
        wanted = null
        kept.clear()
        inFlight.clear()
        state = state.copy(music = false, ready = false)
    }

    private suspend fun bytesFor(url: String): ByteArray? {
        kept[url]?.let { return it }
        val at = generation
        val job = inFlight.getOrPut(url) { scope.async { fetch(url) } }
        val bytes = try {
            job.await()
        } finally {
            if (job.isCompleted && inFlight[url] === job) inFlight.remove(url)
        }
        if (bytes != null && at == generation) kept[url] = bytes
        return bytes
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
                SpotifyWrapped.http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val body = response.body ?: return@use null
                    if (body.contentLength() > MAX_PREVIEW) return@use null
                    body.bytes().takeIf { it.size in 1..MAX_PREVIEW }
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                android.util.Log.i(TAG, "story music not fetched: ${failure.javaClass.simpleName}")
                null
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
        /** The longest the focus waits for Fluidify's player to take it after the song pill. */
        const val HANDOVER_TIMEOUT_MS = 4_000L
        const val TAG = "FluidifyWrapped"
    }
}
