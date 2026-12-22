// SPDX-License-Identifier: GPL-3.0-or-later
// The bridge follows Square's SoloistAudio.kt (fa0666d7, 1e8b5716, 3e64d78e,
// 61e5ffa0): a FIFO made for libsqpulse, read on a thread of its own, paced
// by the output. Not taken: the effects (karaoke, speed, pitch, reverb), the
// dissolves and the 16-bit fallback.
package dev.lelonio.square.playback.soloist

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.system.Os
import android.system.OsConstants
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the audio bridge knows, for the player (S4) and the Soloist page (S6). */
data class SoloistAudioState(
    val rate: Int = 0,
    val channels: Int = 0,
    /** What Soloist gives: "float", "s16", "s32", or "unsupported". */
    val source: String? = null,
    /** What goes to Android. */
    val output: String? = null,
    val bitPerfect: Boolean = false,
    val playing: Boolean = false,
    /** Music Soloist has given that is not heard yet (its 'L'), in ms. */
    val aheadMs: Int = 0,
    /** The lattice test: "16-bit" or "24-bit" when every sample sits on that grid. */
    val lattice: String? = null,
    /** The stream volume libsqpulse last said ('V'), for the diagnostics only: never obeyed. */
    val pulseVolume: Int? = null,
)

/**
 * Soloist's audio, from libsqpulse's FIFO to [SoloistOutput], untouched.
 *
 * Read on a thread of its own: the output's blocking writes pace it, and
 * through the FIFO they pace Soloist. When Soloist exits the FIFO ends; the
 * thread waits for the next run on the same FIFO until [close]. A packet that
 * cannot be handled is dropped, never the FIFO: closed while Soloist writes,
 * it would kill Soloist (SIGPIPE).
 */
class SoloistAudio internal constructor(
    private val fifo: File,
    private val output: SoloistAudioSink,
    private val now: () -> Long,
    private val paceSleep: ((Long) -> Unit)? = null,
) : SoloistAudioPort {
    constructor(
        context: Context,
        output: SoloistOutput = SoloistOutput(context),
        now: () -> Long = System::currentTimeMillis,
    ) : this(
        fifo = File(context.cacheDir, "soloist-pcm"),
        output = output,
        now = now,
        paceSleep = null,
    )

    private var reader: Thread? = null
    private val paceLock = java.util.concurrent.locks.ReentrantLock()
    private val paceCondition = paceLock.newCondition()
    @Volatile
    private var testPacer: Pair<Long, UnconfirmedPacerState>? = null

    internal class UnconfirmedPacerState(var remainderMs: Double = 0.0)

    @Volatile
    private var open = false

    val clock = MusicClock(now).also { output.onTrackMade = it::onTrackMade }
    private val lattice = PcmLattice()
    private var toldAt = 0L

    private val _state = MutableStateFlow(SoloistAudioState())
    val state: StateFlow<SoloistAudioState> = _state.asStateFlow()
    private val renderedPackets = java.util.concurrent.atomic.AtomicLong()
    val audioWriteRevision: Long get() = renderedPackets.get()

    /** When the last of them went out. */
    @Volatile private var renderedAt = android.os.SystemClock.elapsedRealtime()

    /** For how long no music has gone out. */
    val quietMs: Long get() = android.os.SystemClock.elapsedRealtime() - renderedAt

    /**
     * A cheap level of the music (its peak, 0..1), for the lights that follow
     * it: read from what goes out, never changing it. Null: nobody listens and
     * nothing is computed.
     */
    @Volatile
    var level: ((Float) -> Unit)? = null

    /**
     * A read-only tap of the music, for the lights that follow it (S6): the
     * app hands it to its own analyser. The bytes are lent for the call, never
     * kept or changed; float and 16-bit streams only. Null: nothing is done.
     */
    @Volatile
    var pcm: SoloistPcmTap? = null

    /** A stream begins (see [SoloistVolume.onStream]). */
    @Volatile
    var onStream: (() -> Unit)? = null

    /** Something went wrong on the way (for the diagnostics). */
    @Volatile
    var onProblem: ((String) -> Unit)? = null

    @Volatile
    internal var accountConfirmed: () -> Boolean = { false }

    val audioSessionId get() = output.audioSessionId

    /** Follows Soloist's AudioTrack (the AirPods bridge reads its route from it). */
    fun watchTrack(watcher: SoloistOutput.TrackWatcher?) {
        output.watcher = watcher
    }

    /** Lowers (or restores) the music while another app speaks over it (audio focus). */
    fun duck(on: Boolean) = output.duck(on)

    /** Turns the output down on the way to a sleep timer's end (R-20), or back up. Bit-perfect output ignores it. */
    fun gain(level: Float) = output.gain(level)

    // Loss is synchronous on the main thread. The FIFO stays open and paced even
    // without a control socket. A later grant never revives a partially written packet.
    // Account confirmation may precede the session player (a transfer from a PC).
    // Only the owner of an actual Android grant opens this output.
    @Volatile private var focusBlocked = true
    @Volatile private var focusGeneration = 0L

    internal fun blockForFocusLoss() {
        focusBlocked = true
        focusGeneration++
        synchronized(output) {
            output.release() // pause and discard queued PCM, including on bit-perfect routes
            clock.onFlush()
            formatPending = true
            _state.update { it.copy(playing = false) }
        }
    }

    internal fun allowPlayback() {
        if (!focusBlocked) return
        focusBlocked = false
        wakePacer()
    }

    @Volatile private var feedGeneration = 0L
    @Volatile private var formatPending = true
    private var lastFormat: PcmPacket.Format? = null

    @Synchronized
    override fun open(): File? {
        if (open) return fifo
        fifo.delete()
        runCatching { Os.mkfifo(fifo.path, OsConstants.S_IRUSR or OsConstants.S_IWUSR) }.onFailure { return null }
        open = true
        val feed = ++feedGeneration
        lastFormat = null
        formatPending = true
        reader = thread(name = "soloist-audio", isDaemon = true) { readLoop(feed) }
        return fifo
    }

    @Synchronized
    internal fun openForTest(): Long {
        open = true
        lastFormat = null
        formatPending = true
        val feed = ++feedGeneration
        testPacer = feed to UnconfirmedPacerState()
        return feed
    }

    private fun testPacerFor(feed: Long): UnconfirmedPacerState {
        val current = testPacer
        if (current != null && current.first == feed) return current.second
        return UnconfirmedPacerState().also { testPacer = feed to it }
    }

    internal fun wakePacer() {
        paceLock.lock()
        try {
            paceCondition.signalAll()
        } finally {
            paceLock.unlock()
        }
    }

    @Synchronized
    override fun close() {
        if (!open) return
        open = false
        feedGeneration++
        testPacer = null
        wakePacer()
        // A reader waiting in open() for a writer is let go by a writer that comes and goes.
        runCatching { Os.close(Os.open(fifo.path, OsConstants.O_WRONLY or OsConstants.O_NONBLOCK, 0)) }
        reader?.interrupt()
        reader = null
        output.release()
        fifo.delete()
        _state.value = SoloistAudioState()
    }

    /** Soloist's word on the place, tied to the music as it comes ([MusicClock.place]). */
    fun place(position: SoloistPosition): MusicPlace = clock.place(position)

    /** [MusicClock.held], on the music heard now. */
    fun held(place: MusicPlace, moving: Boolean): MusicPlace {
        heard()
        return clock.held(place, moving)
    }

    /** The place heard now. */
    fun positionNow(place: MusicPlace): Long {
        heard()
        return clock.positionNow(place)
    }

    /** The head read and told as one: between the two, another thread could tell a later one, or the track could change. */
    private fun heard(): Double = synchronized(output) { output.playedMs().also(clock::onPlayed) }

    private fun readLoop(feed: Long) {
        val pacer = UnconfirmedPacerState()
        while (open && feedGeneration == feed) {
            try {
                FileInputStream(fifo).use { input ->
                    // A small pipe: what waits in it is music Soloist counts as
                    // played and nobody has heard (64 KB by default, a fifth of
                    // a second of float stereo). Not buffered here either.
                    runCatching { Os.fcntlInt(input.fd, F_SETPIPE_SZ, PIPE_BYTES) }
                    val packets = PcmPacketReader(input)
                    while (open && feedGeneration == feed) {
                        val packet = packets.next()
                        try {
                            if (feedGeneration == feed) handle(packet, feed, pacer)
                        } catch (e: Exception) {
                            onProblem?.invoke("audio packet dropped: ${e.javaClass.simpleName}: ${e.message}")
                        }
                    }
                }
            } catch (_: EOFException) {
                // Soloist has gone; the next run opens the FIFO again.
                pacer.remainderMs = 0.0
                if (feedGeneration != feed) return
                runCatching { output.pause() }
                _state.update { it.copy(playing = false) }
            } catch (e: Exception) {
                pacer.remainderMs = 0.0
                if (!open || feedGeneration != feed) return
                onProblem?.invoke("audio reader: ${e.javaClass.simpleName}: ${e.message}")
                runCatching { Thread.sleep(200) }
            }
        }
    }

    internal fun handle(packet: PcmPacket, feed: Long, pacer: UnconfirmedPacerState = testPacerFor(feed)) {
        if (packet is PcmPacket.Format) {
            lastFormat = packet
            formatPending = true
            pacer.remainderMs = 0.0
        }
        val grant = focusGeneration
        if (focusBlocked || !accountConfirmed()) {
            when (packet) {
                is PcmPacket.Audio -> paceUnconfirmed(packet, feed, pacer)
                PcmPacket.Flush -> pacer.remainderMs = 0.0
                else -> Unit
            }
            return
        }
        pacer.remainderMs = 0.0
        fun allowed() = !focusBlocked && focusGeneration == grant && feedGeneration == feed && accountConfirmed()
        if (formatPending) synchronized(output) {
            if (!allowed()) return
            lastFormat?.let { configure(it) }
        }
        when (packet) {
            is PcmPacket.Format -> Unit
            is PcmPacket.Audio -> {
                val frames = packet.length / (output.source.bytesPerSample * output.channels.coerceAtLeast(1))
                clock.onReceived(frames.toLong(), output.rate)
                level?.let { it(PcmLevel.peak(packet.data, packet.length, output.source)) }
                pcm?.let { tap ->
                    val float = output.source == PcmEncoding.FLOAT
                    if (float || output.source == PcmEncoding.S16) {
                        tap.onPcm(packet.data, packet.length, output.rate, output.channels, float, clock.latencyMs().toLong())
                    }
                }
                lattice.count(packet.data, packet.length, output.source)
                val beforeWriteMs = output.playedMs()
                val written = output.write(packet.data, packet.length, ::allowed)
                if (!allowed()) return
                val playedMs = heard()
                if (written > 0 && playedMs > beforeWriteMs) {
                    renderedAt = android.os.SystemClock.elapsedRealtime()
                    renderedPackets.incrementAndGet()
                }
                val t = now()
                if (!_state.value.playing || t - toldAt >= 500) {
                    toldAt = t
                    _state.update { if (allowed()) it.copy(playing = true, lattice = lattice.verdict()) else it }
                }
            }
            PcmPacket.Pause -> {
                output.pause()
                _state.update { it.copy(playing = false) }
            }
            PcmPacket.Resume -> synchronized(output) {
                if (!allowed()) return
                output.play()
                _state.update { it.copy(playing = true) }
            }
            PcmPacket.Flush -> synchronized(output) {
                if (!allowed()) return
                output.flush()
                clock.onFlush()
            }
            is PcmPacket.Ahead -> _state.update { it.copy(aheadMs = packet.ms) }
            is PcmPacket.Volume -> _state.update { it.copy(pulseVolume = SoloistVolume.percentOfPulse(packet.value)) }
            is PcmPacket.Unknown -> Unit
        }
    }

    private fun configure(packet: PcmPacket.Format) {
        formatPending = false
        onStream?.invoke()
        lattice.reset()
        if (packet.encoding !in 1..3) {
            // libsqpulse sends nothing for it and paces Soloist by the clock.
            output.release()
            onProblem?.invoke("stream format not supported (encoding ${packet.encoding})")
            _state.update { it.copy(rate = packet.rate, channels = packet.channels, source = "unsupported", output = null, lattice = null) }
            return
        }
        // A new track drops what the old one held: counted as heard.
        if (output.configure(packet.rate, packet.channels, packet.encoding)) clock.onFlush()
        _state.update {
            it.copy(
                rate = packet.rate, channels = packet.channels,
                source = output.source.label(), output = output.output.label(),
                bitPerfect = output.bitPerfect, lattice = null,
            )
        }
    }

    private fun PcmEncoding.label() = when (this) {
        PcmEncoding.FLOAT -> "float"
        PcmEncoding.S16 -> "s16"
        PcmEncoding.S24_PACKED -> "s24"
        PcmEncoding.S32 -> "s32"
    }

    private fun shouldPaceUnconfirmed(feed: Long): Boolean =
        open && feedGeneration == feed && (focusBlocked || !accountConfirmed())

    private fun unconfirmedFormat(): Triple<Int, Int, Int>? {
        val fmt = lastFormat
        if (fmt != null) {
            val bytesPerSample = when (fmt.encoding) {
                1 -> PcmEncoding.S16.bytesPerSample
                2 -> PcmEncoding.FLOAT.bytesPerSample
                3 -> PcmEncoding.S32.bytesPerSample
                else -> return null
            }
            return if (fmt.rate in MIN_PACE_RATE_HZ..MAX_PACE_RATE_HZ && fmt.channels in 1..MAX_PACE_CHANNELS) {
                Triple(fmt.rate, fmt.channels, bytesPerSample)
            } else null
        }
        val rate = output.rate
        val channels = output.channels
        val bytesPerSample = output.source.bytesPerSample
        return if (rate in MIN_PACE_RATE_HZ..MAX_PACE_RATE_HZ && channels in 1..MAX_PACE_CHANNELS && bytesPerSample > 0) {
            Triple(rate, channels, bytesPerSample)
        } else null
    }

    private fun paceUnconfirmed(packet: PcmPacket.Audio, feed: Long, pacer: UnconfirmedPacerState) {
        if (!shouldPaceUnconfirmed(feed) || packet.length <= 0) {
            pacer.remainderMs = 0.0
            return
        }
        val (rate, channels, bytesPerSample) = unconfirmedFormat() ?: return
        val frameBytes = bytesPerSample.toLong() * channels.toLong()
        if (frameBytes <= 0L) return
        val frames = packet.length.toLong() / frameBytes
        if (frames <= 0L) return
        clock.onDropped(frames, rate)
        val packetMs = (frames * 1000.0 / rate).coerceAtMost(MAX_UNCONFIRMED_PACKET_WAIT_MS.toDouble())
        val totalMs = pacer.remainderMs + packetMs
        var remainingMs = totalMs.toLong().coerceAtMost(MAX_UNCONFIRMED_PACKET_WAIT_MS)
        pacer.remainderMs = if (totalMs >= MAX_UNCONFIRMED_PACKET_WAIT_MS) 0.0 else totalMs - remainingMs
        if (remainingMs <= 0L) return
        while (remainingMs > 0L && shouldPaceUnconfirmed(feed)) {
            val slice = minOf(remainingMs, UNCONFIRMED_PACE_STEP_MS)
            if (!waitSlice(slice, feed)) {
                pacer.remainderMs = 0.0
                return
            }
            remainingMs -= slice
        }
        if (!shouldPaceUnconfirmed(feed)) {
            pacer.remainderMs = 0.0
        }
    }

    private fun waitSlice(ms: Long, feed: Long): Boolean {
        val custom = paceSleep
        if (custom != null) {
            return try {
                custom(ms)
                true
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                false
            }
        }
        var leftNs = ms * 1_000_000L
        paceLock.lock()
        try {
            while (leftNs > 0L && shouldPaceUnconfirmed(feed)) {
                leftNs = try {
                    paceCondition.awaitNanos(leftNs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return false
                }
            }
            return leftNs <= 0L && shouldPaceUnconfirmed(feed)
        } finally {
            paceLock.unlock()
        }
    }

    private companion object {
        /** Linux's F_SETPIPE_SZ (not in OsConstants). */
        const val F_SETPIPE_SZ = 1031

        /** 16 KB: under 50 ms of float stereo at 44.1 kHz. */
        const val PIPE_BYTES = 16 * 1024

        /** Short interruptible step while pacing audio dropped before account confirmation. */
        const val UNCONFIRMED_PACE_STEP_MS = 10L

        /** Bounds preventing malformed headers from stalling the FIFO reader. */
        const val MIN_PACE_RATE_HZ = 8_000
        const val MAX_PACE_RATE_HZ = 768_000
        const val MAX_PACE_CHANNELS = 8
        const val MAX_UNCONFIRMED_PACKET_WAIT_MS = 2_000L
    }
}

/**
 * Keeps Soloist's volume and Android's media volume as one while Soloist runs
 * (see [SoloistVolume]): a PC that turns the phone down moves Android's
 * volume, the phone's keys move Soloist's. Soloist's samples are never scaled.
 * The phone is moved only by somebody turning Soloist now, never by what
 * Soloist says of itself when asked (C-1), and Soloist is told again when the
 * output changes, as the account is with librespot (ConnectPhoneVolume).
 */
class SoloistVolumeBridge(
    private val context: Context,
    private val engine: SoloistEngine,
    private val audio: SoloistAudio,
) {
    private val manager = context.applicationContext.getSystemService(AudioManager::class.java)
    private val volume = SoloistVolume(android.os.SystemClock::elapsedRealtime)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var jobs: List<Job> = emptyList()
    private var observer: ContentObserver? = null
    private var outputs: AudioOutputs? = null

    @Synchronized
    fun start() {
        val m = manager ?: return
        if (jobs.isNotEmpty()) return
        volume.reset()
        audio.onStream = { volume.onStream() }
        jobs = listOf(
            scope.launch {
                engine.events.collect { event -> if (event is SoloistEvent.VolumeChanged) onSoloist(event.volume) }
            },
            // Restore Android's volume after the connection confirms the account.
            scope.launch {
                engine.status.map { engine.accountConfirmed() }.distinctUntilChanged().collect { confirmed ->
                    if (confirmed) {
                        audio.wakePacer()
                        sync()
                    }
                }
            },
        )
        val handler = Handler(Looper.getMainLooper())
        outputs = AudioOutputs(m, handler) {
            volume.onOutput()
            sync()
        }.also { it.start() }
        observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                perform(volume.onAndroid(m.getStreamVolume(AudioManager.STREAM_MUSIC), m.getStreamMaxVolume(AudioManager.STREAM_MUSIC)))
            }
        }.also { context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, it) }
    }

    @Synchronized
    fun stop() {
        jobs.forEach { it.cancel() }
        jobs = emptyList()
        audio.onStream = null
        observer?.let { context.contentResolver.unregisterContentObserver(it) }
        observer = null
        outputs?.stop()
        outputs = null
    }

    private fun sync() {
        val m = manager ?: return
        perform(volume.sync(m.getStreamVolume(AudioManager.STREAM_MUSIC), m.getStreamMaxVolume(AudioManager.STREAM_MUSIC)))
    }

    private fun onSoloist(percent: Int) {
        if (!engine.accountConfirmed()) return
        val m = manager ?: return
        val max = m.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val action = volume.onSoloist(percent, m.getStreamVolume(AudioManager.STREAM_MUSIC), max)
        perform(action)
        if (action is SoloistVolume.Action.SetAndroid) perform(volume.cut(percent, m.getStreamVolume(AudioManager.STREAM_MUSIC), max))
    }

    private fun perform(action: SoloistVolume.Action) {
        if (!engine.accountConfirmed()) {
            // Not told: it is to be, before a word of Soloist's is believed. A PC that turned down what it still showed
            // would turn the phone up (D-4).
            if (action is SoloistVolume.Action.SetSoloist) volume.sent(false)
            return
        }
        when (action) {
            is SoloistVolume.Action.SetAndroid -> runCatching { manager?.setStreamVolume(AudioManager.STREAM_MUSIC, action.index, 0) }
            is SoloistVolume.Action.SetSoloist -> volume.sent(engine.send(SoloistMessages.setVolume(action.percent)))
            SoloistVolume.Action.None -> Unit
        }
    }
}

/** See [SoloistAudio.pcm]. */
fun interface SoloistPcmTap {
    /** [queuedMs]: how long until this music is heard (written to the output, not played yet). */
    fun onPcm(data: ByteArray, length: Int, rate: Int, channels: Int, float: Boolean, queuedMs: Long)
}
