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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the audio bridge knows, for the player (S4) and the Soloist page (S6). */
data class SoloistAudioState(
    val rate: Int = 0,
    val channels: Int = 0,
    /** What Soloist gives: "float", "s16", "s32". */
    val source: String? = null,
    /** What goes to Android. */
    val output: String? = null,
    val bitPerfect: Boolean = false,
    val playing: Boolean = false,
    /** Music Soloist has given that is not heard yet (its 'L'), in ms. */
    val aheadMs: Int = 0,
    /** The lattice test: "16-bit" or "24-bit" when every sample sits on that grid. */
    val lattice: String? = null,
)

/**
 * Soloist's audio, from libsqpulse's FIFO to [SoloistOutput], untouched.
 *
 * Read on a thread of its own: the output's blocking writes pace it, and
 * through the FIFO they pace Soloist. When Soloist exits the FIFO ends; the
 * thread waits for the next run on the same FIFO until [close].
 */
class SoloistAudio(
    private val context: Context,
    private val output: SoloistOutput = SoloistOutput(context),
    private val now: () -> Long = System::currentTimeMillis,
) : SoloistAudioPort {
    private val fifo = File(context.cacheDir, "soloist-pcm")
    private var reader: Thread? = null

    @Volatile
    private var open = false

    val clock = MusicClock(now)
    private val lattice = PcmLattice()
    private var toldAt = 0L

    private val _state = MutableStateFlow(SoloistAudioState())
    val state: StateFlow<SoloistAudioState> = _state.asStateFlow()

    /**
     * A cheap level of the music (its peak, 0..1), for the lights that follow
     * it: read from what goes out, never changing it. Null: nobody listens and
     * nothing is computed.
     */
    @Volatile
    var level: ((Float) -> Unit)? = null

    /** Soloist's stream volume ('V', 0..100): see [SoloistVolumeBridge]. */
    @Volatile
    var onVolume: ((Int) -> Unit)? = null

    val audioSessionId get() = output.audioSessionId

    @Synchronized
    override fun open(): File? {
        if (open) return fifo
        fifo.delete()
        runCatching { Os.mkfifo(fifo.path, OsConstants.S_IRUSR or OsConstants.S_IWUSR) }.onFailure { return null }
        open = true
        reader = thread(name = "soloist-audio", isDaemon = true) { readLoop() }
        return fifo
    }

    @Synchronized
    override fun close() {
        if (!open) return
        open = false
        // A reader waiting in open() for a writer is let go by a writer that comes and goes.
        runCatching { Os.close(Os.open(fifo.path, OsConstants.O_WRONLY or OsConstants.O_NONBLOCK, 0)) }
        reader?.interrupt()
        reader = null
        output.release()
        fifo.delete()
        _state.value = SoloistAudioState()
    }

    /** The music heard so far, brought up to date with the output's head (for the position). */
    fun heardMs(): Double {
        clock.onPlayed(output.playedMs())
        return clock.heard()
    }

    /** The place heard now, from Soloist's word on it. */
    fun positionNow(position: SoloistPosition): Long {
        heardMs()
        return clock.positionNow(position)
    }

    private fun readLoop() {
        while (open) {
            try {
                FileInputStream(fifo).use { input ->
                    val packets = PcmPacketReader(input.buffered(64 * 1024))
                    while (open) handle(packets.next())
                }
            } catch (_: EOFException) {
                // Soloist has gone; the next run opens the FIFO again.
                output.pause()
                _state.update { it.copy(playing = false) }
            } catch (_: Exception) {
                if (!open) return
                Thread.sleep(200)
            }
        }
    }

    private fun handle(packet: PcmPacket) {
        when (packet) {
            is PcmPacket.Format -> {
                output.configure(packet.rate, packet.channels, packet.encoding)
                lattice.reset()
                _state.update {
                    it.copy(
                        rate = packet.rate, channels = packet.channels,
                        source = output.source.label(), output = output.output.label(),
                        bitPerfect = output.bitPerfect, lattice = null,
                    )
                }
            }
            is PcmPacket.Audio -> {
                level?.let { it(PcmLevel.peak(packet.data, packet.length, output.source)) }
                lattice.count(packet.data, packet.length, output.source)
                val frames = output.write(packet.data, packet.length)
                clock.onWritten(frames, output.rate)
                clock.onPlayed(output.playedMs())
                val t = now()
                if (!_state.value.playing || t - toldAt >= 500) {
                    toldAt = t
                    _state.update { it.copy(playing = true, lattice = lattice.verdict()) }
                }
            }
            PcmPacket.Pause -> {
                output.pause()
                _state.update { it.copy(playing = false) }
            }
            PcmPacket.Resume -> {
                output.play()
                _state.update { it.copy(playing = true) }
            }
            PcmPacket.Flush -> {
                output.flush()
                clock.onFlush()
            }
            is PcmPacket.Ahead -> _state.update { it.copy(aheadMs = packet.ms) }
            is PcmPacket.Volume -> onVolume?.invoke(SoloistVolume.percentOfPulse(packet.value))
            is PcmPacket.Unknown -> Unit
        }
    }

    private fun PcmEncoding.label() = when (this) {
        PcmEncoding.FLOAT -> "float"
        PcmEncoding.S16 -> "s16"
        PcmEncoding.S24_PACKED -> "s24"
        PcmEncoding.S32 -> "s32"
    }
}

/**
 * Keeps Soloist's volume and Android's media volume as one while Soloist runs
 * (see [SoloistVolume]): a PC that turns the phone down moves Android's
 * volume, the phone's keys move Soloist's. Soloist's samples are never scaled.
 */
class SoloistVolumeBridge(
    private val context: Context,
    private val engine: SoloistEngine,
    private val audio: SoloistAudio,
) {
    private val manager = context.applicationContext.getSystemService(AudioManager::class.java)
    private val volume = SoloistVolume(System::currentTimeMillis)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private var observer: ContentObserver? = null

    fun start() {
        if (job != null || manager == null) return
        volume.reset()
        audio.onVolume = { onSoloist(it) }
        job = scope.launch {
            engine.events.collect { event ->
                when (event) {
                    is SoloistEvent.VolumeChanged -> onSoloist(event.volume)
                    is SoloistEvent.PlaybackState -> event.volume?.let(::onSoloist)
                    else -> Unit
                }
            }
        }
        observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                val m = manager ?: return
                perform(volume.onAndroid(m.getStreamVolume(AudioManager.STREAM_MUSIC), m.getStreamMaxVolume(AudioManager.STREAM_MUSIC)))
            }
        }.also { context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, it) }
    }

    fun stop() {
        job?.cancel()
        job = null
        audio.onVolume = null
        observer?.let { context.contentResolver.unregisterContentObserver(it) }
        observer = null
    }

    private fun onSoloist(percent: Int) {
        val m = manager ?: return
        perform(volume.onSoloist(percent, m.getStreamVolume(AudioManager.STREAM_MUSIC), m.getStreamMaxVolume(AudioManager.STREAM_MUSIC)))
    }

    private fun perform(action: SoloistVolume.Action) {
        when (action) {
            is SoloistVolume.Action.SetAndroid -> runCatching { manager?.setStreamVolume(AudioManager.STREAM_MUSIC, action.index, 0) }
            is SoloistVolume.Action.SetSoloist -> engine.send(SoloistMessages.setVolume(action.percent))
            SoloistVolume.Action.None -> Unit
        }
    }
}
