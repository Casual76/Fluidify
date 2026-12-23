package dev.lelonio.square.playback

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.nio.ByteBuffer

/**
 * PCM output for the native engine.
 *
 * The Rust sink calls [write] from librespot's playback thread with interleaved
 * little-endian 16-bit samples. Writes are blocking, which is deliberate: the
 * track's own buffer is the only queue in the pipeline, and blocking on it is
 * what paces the decoder. Adding a queue here would just move the underrun.
 *
 * Every method is called from native code and must keep its name and signature
 * in step with `native/src/sink.rs`.
 */
class AudioOutput {

    private var track: AudioTrack? = null
    private var airPodsOutputGeneration = 0L
    private val airPodsRoutingObservers = java.util.concurrent.CopyOnWriteArraySet<() -> Unit>()
    private val airPodsRouteListener = android.media.AudioRouting.OnRoutingChangedListener {
        airPodsRoutingObservers.forEach { runCatching { it() } }
    }

    internal fun observeAirPodsRouting(changed: () -> Unit): java.io.Closeable {
        airPodsRoutingObservers.add(changed)
        return java.io.Closeable { airPodsRoutingObservers.remove(changed) }
    }

    /** Actual renderer routing only. Empty never means the default Bluetooth device. */
    internal fun readAirPodsRoute(): AirPodsOutputRoute = synchronized(this) {
        val output = track
        val devices = if (output == null) emptyList() else runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 36) output.routedDevices
            else listOfNotNull(output.routedDevice)
        }.getOrDefault(emptyList())
        AirPodsOutputRoute(airPodsOutputGeneration, devices.map {
            AirPodsRoutedDevice(it.id, it.type,
                if (android.os.Build.VERSION.SDK_INT >= 28) it.address else null)
        }, output?.playState == AudioTrack.PLAYSTATE_PLAYING)
    }

    private var configuredSampleRate = 0
    private var configuredChannels = 0

    /** Where the fade currently is, so a new ramp starts from it. */
    @Volatile
    private var currentGain = 1f

    /**
     * Whether the sink has been told to play.
     *
     * Kept because [start] can arrive before there is an AudioTrack to start —
     * the sink is started when playback begins, and the track is built by the
     * first packet that follows. Without this the track was created silent and
     * nothing ever raised it until a track change ran start() again, this time
     * with a track present.
     */
    @Volatile
    private var playing = false

    /**
     * Drops incoming PCM instead of writing it.
     *
     * Set while a track change is in flight. Fading the volume down and flushing
     * the buffer is not enough on its own: librespot's decoder keeps pushing the
     * *old* track's packets for as long as it takes the load to take effect on
     * its side, and those land in the freshly emptied buffer and play at full
     * level the moment the fade-in starts. That is the fragment of the previous
     * song heard after the silence. Discarding at the door is the only place
     * that can tell the two apart, because by the time audio is in the track's
     * buffer it is just samples.
     */
    @Volatile
    private var discarding = false

    /**
     * Runs fade-ins off the caller's thread.
     *
     * Fade-*outs* deliberately block instead: they have to finish before the
     * track is flushed.
     */
    private val fadeExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
        Thread(task, "SpotFade").apply { isDaemon = true }
    }

    /** Called by the sink when playback begins. */
    @Suppress("unused")
    fun start() {
        // A gate left closed by a load that never got its fade-in — a track
        // loaded paused, say — would otherwise silence the next play outright.
        discarding = false
        playing = true
        val output = synchronized(this) {
            track?.takeIf { it.state == AudioTrack.STATE_INITIALIZED }
        } ?: return

        runCatching {
            output.setVolume(0f)
            output.play()
        }
        fadeExecutor.execute { ramp(output, 1f, FADE_IN_MS) }
    }

    /**
     * Called by the sink when playback stops; fades out, then drops anything
     * still buffered.
     *
     * The fade is run here, on the caller's thread, and finishes before the
     * track is flushed — the whole point is that the last samples are quiet
     * before they are thrown away. It is the librespot playback thread, and
     * holding it for the length of a fade is exactly the delay being asked for.
     */
    @Suppress("unused")
    fun stop() {
        discarding = false
        playing = false
        val output = synchronized(this) {
            track?.takeIf { it.state == AudioTrack.STATE_INITIALIZED }
        }

        if (output != null) {
            ramp(output, 0f, FADE_OUT_MS)
            runCatching {
                output.pause()
                output.flush()
            }
        }

    }

    /**
     * Fades out, then runs [action] — used when the player is about to load a
     * different track.
     *
     * librespot does not stop the sink on every transition, so [stop] alone
     * would leave skips as hard cuts. Off the caller's thread because this is
     * called from the main looper.
     */
    fun fadeOutThen(action: () -> Unit) {
        fadeOutThen(SKIP_FADE_OUT_MS, action)
    }

    fun fadeOutThen(durationMs: Long, action: () -> Unit) {
        val output = synchronized(this) {
            track?.takeIf { it.state == AudioTrack.STATE_INITIALIZED }
        }
        if (output == null) {
            action()
            return
        }
        val generation = fadeGeneration.incrementAndGet()
        fadeExecutor.execute {
            ramp(output, 0f, durationMs, generation)
            // Order matters: the gate closes before the buffer is emptied, so
            // nothing can slip back in between the two.
            if (fadeGeneration.get() == generation) {
                discarding = true
                discardBuffered(output)
            }
            action()
        }
    }

    /** Brings the level back up after a load. */
    fun fadeIn() {
        val output = synchronized(this) {
            track?.takeIf { it.state == AudioTrack.STATE_INITIALIZED }
        } ?: return
        val generation = fadeGeneration.incrementAndGet()
        fadeExecutor.execute {
            // Whatever arrived while the gate was closing is still old audio.
            discardBuffered(output)
            discarding = false
            ramp(output, 1f, FADE_IN_MS, generation)
        }
    }

    /**
     * Which fade is the current one.
     *
     * Fades run one at a time on a single thread, and a fade-in takes a quarter
     * of a second: a skip during one used to wait for it to finish before its
     * own fade could even start, which is a quarter of a second between the tap
     * and the engine hearing about it. A ramp now stops as soon as a later one
     * is asked for, and the later one begins immediately.
     */
    private val fadeGeneration = java.util.concurrent.atomic.AtomicLong(0)

    /**
     * Empties the track's buffer and leaves it as it was.
     *
     * `flush` is only honoured on a paused track, and the track has to be put
     * back into play afterwards or every following write blocks forever. Not
     * while the sink is closed: nothing is written then, [start] plays it, and
     * a paused phone was left with a track started on nothing.
     */
    private fun discardBuffered(output: AudioTrack) {
        runCatching {
            output.pause()
            output.flush()
            if (playing) output.play()
        }
    }

    /**
     * Walks the track's volume to [target].
     *
     * A volume ramp rather than a gain applied to the samples: it costs nothing
     * per frame, and it reaches the audio already queued in the track's buffer —
     * scaling the PCM on the way in would leave whatever is already buffered
     * playing at full level after the fade had supposedly finished.
     */
    private fun ramp(
        output: AudioTrack,
        target: Float,
        durationMs: Long,
        /** Which fade this is; see [fadeGeneration]. Zero means "cannot be superseded". */
        generation: Long = 0,
    ) {
        val steps = (durationMs / FADE_STEP_MS).toInt().coerceAtLeast(1)
        val start = currentGain
        for (step in 1..steps) {
            if (generation != 0L && fadeGeneration.get() != generation) return
            val gain = start + (target - start) * step / steps
            currentGain = gain
            if (runCatching { output.setVolume(gain) }.isFailure) return
            try {
                Thread.sleep(FADE_STEP_MS)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                return
            }
        }
        currentGain = target
    }

    /**
     * Writes one packet of PCM.
     *
     * @param data direct buffer owned by the caller, valid only for this call
     * @param sizeInBytes bytes to consume from [data]
     */
    @Suppress("unused")
    fun write(data: ByteBuffer, sizeInBytes: Int, sampleRate: Int, channels: Int) {
        // Returning rather than blocking: the sink is being told this audio is
        // unwanted, and holding the decoder here would only delay the load that
        // closed the gate in the first place.
        if (discarding) return

        val output = synchronized(this) { ensureTrack(sampleRate, channels) } ?: return

        // Takes the middle of the stage away; see CentreExtractor.
        val karaoke = AudioEffects.karaoke.value
        if (karaoke > 0f) {
            vocals.apply(data, sizeInBytes, channels, sampleRate, karaoke)
        }

        writeAll(output, data, sizeInBytes)
    }

    /** Takes the middle of the stage away; see [CentreExtractor]. */
    private val vocals = CentreExtractor()

    private var lightTrack: AudioTrack? = null
    private var lightFramesWritten = 0L
    private fun writeAll(output: AudioTrack, buffer: ByteBuffer, sizeInBytes: Int) {
        // Only with the music light on: the head position is a call into the
        // audio server, and this runs for every packet of every song.
        if (AudioReactive.isEnabled) {
            val head = output.playbackHeadPosition.toLong() and 0xffffffffL
            if (lightTrack !== output || lightFramesWritten < head || lightFramesWritten - head > output.sampleRate * 2L) {
                lightTrack = output
                lightFramesWritten = head
            }
            AudioReactive.capture(
                buffer,
                sizeInBytes,
                output.sampleRate,
                output.channelCount,
                queuedMs = (lightFramesWritten - head) * 1000 / output.sampleRate,
            )
        }
        var written = 0
        while (written < sizeInBytes) {
            // WRITE_BLOCKING returns short only on error or when the track is
            // stopped, so a non-positive result must break the loop or this
            // spins.
            val result = output.write(buffer, sizeInBytes - written, AudioTrack.WRITE_BLOCKING)
            if (result < 0) {
                dropDeadTrack(output, result)
                return
            }
            if (result == 0) return
            lightFramesWritten += result / (output.channelCount * 2)
            written += result
        }
    }

    /**
     * Lets go of a track the audio server has stopped accepting writes on.
     *
     * `ERROR_DEAD_OBJECT` is what a write returns after the audio server restarted or the route
     * was torn down under the track (a Bluetooth headset dropping mid-song). Kept, that track
     * answered every later write with the same error: silence for the rest of the session, and a
     * decoder that ran flat out because nothing blocked it any more. Forgotten, the next packet
     * builds a new one through [ensureTrack], which also restores the fade.
     */
    private fun dropDeadTrack(output: AudioTrack, error: Int) {
        synchronized(this) {
            if (track !== output) return
            android.util.Log.w(TAG, "AudioTrack write failed ($error); building a new one")
            runCatching { output.removeOnRoutingChangedListener(airPodsRouteListener) }
            runCatching { output.release() }
            track = null
            airPodsOutputGeneration++
            airPodsRoutingObservers.forEach { runCatching { it() } }
            configuredSampleRate = 0
            configuredChannels = 0
        }
    }

    fun release() {
        synchronized(this) {
            track?.run {
                runCatching { pause() }
                runCatching { flush() }
                removeOnRoutingChangedListener(airPodsRouteListener)
                release()
            }
            track = null
            airPodsOutputGeneration++
            airPodsRoutingObservers.forEach { runCatching { it() } }
            configuredSampleRate = 0
            configuredChannels = 0
        }
    }

    /** Rebuilds the track when the stream format changes, otherwise reuses it. */
    private fun ensureTrack(sampleRate: Int, channels: Int): AudioTrack? {
        val existing = track
        if (existing != null &&
            configuredSampleRate == sampleRate &&
            configuredChannels == channels
        ) {
            return existing
        }

        existing?.run {
            removeOnRoutingChangedListener(airPodsRouteListener)
            runCatching { pause() }
            release()
        }
        track = null
        airPodsOutputGeneration++
        airPodsRoutingObservers.forEach { runCatching { it() } }

        val channelMask = if (channels == 1) {
            AudioFormat.CHANNEL_OUT_MONO
        } else {
            AudioFormat.CHANNEL_OUT_STEREO
        }

        val minBuffer = AudioTrack.getMinBufferSize(
            sampleRate,
            channelMask,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) {
            android.util.Log.e(TAG, "unsupported output format: $sampleRate Hz, $channels ch")
            track = null
            return null
        }

        // Four times the reported minimum. The minimum is the point at which the
        // track underruns if anything at all is late, and decoding competes with
        // the UI and the network on a phone; the extra latency is irrelevant for
        // music playback and buys enough slack to stop the dropouts.
        val bufferSize = minBuffer * BUFFER_MULTIPLIER

        val created = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(channelMask)
                    .build(),
            )
            .setBufferSizeInBytes(bufferSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        if (created.state != AudioTrack.STATE_INITIALIZED) {
            android.util.Log.e(TAG, "AudioTrack failed to initialise")
            created.release()
            track = null
            return null
        }

        android.util.Log.i(
            TAG,
            "AudioTrack ready: $sampleRate Hz, $channels ch, buffer ${bufferSize}B " +
                "(min ${minBuffer}B)",
        )

        // Silent until something fades it up, so the first track of a session
        // arrives the same way every later one does — and if playback has
        // already started, that something is here: `start` may well have run
        // before this track existed.
        runCatching { created.setVolume(0f) }
        currentGain = 0f
        created.play()
        if (playing) {
            fadeExecutor.execute { ramp(created, 1f, FADE_IN_MS) }
        }
        track = created
        airPodsOutputGeneration++
        created.addOnRoutingChangedListener(airPodsRouteListener, android.os.Handler(android.os.Looper.getMainLooper()))
        airPodsRoutingObservers.forEach { runCatching { it() } }
        configuredSampleRate = sampleRate
        configuredChannels = channels
        return created
    }

    private companion object {
        const val TAG = "SpotAudio"
        const val BUFFER_MULTIPLIER = 4

        /**
         * Fade lengths. Long enough to soften the edge, short enough that
         * pressing pause still feels like it happened when you pressed it —
         * past about a quarter of a second the control starts to feel laggy
         * rather than smooth.
         */
        const val FADE_IN_MS = 260L
        const val FADE_OUT_MS = 200L

        /**
         * The fade before a skip, which is shorter than the one before a pause.
         *
         * It is time the listener waits between asking for the next track and
         * hearing it, and a skip is a request to be somewhere else now. A pause
         * has no such hurry, so it keeps the longer, softer fade.
         */
        const val SKIP_FADE_OUT_MS = 70L
        const val FADE_STEP_MS = 10L
    }
}
