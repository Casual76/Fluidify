// SPDX-License-Identifier: GPL-3.0-or-later
// The FIFO protocol is Square's (pulse.c and SoloistAudio.kt, fa0666d7,
// 1e8b5716, 3e64d78e) with Fluidify's 'V' and encoding 3; the position on the
// music follows Square's idea (d9e9ae8e, 3e64d78e, 61e5ffa0). The conversions
// are Fluidify's: powers of two and rounding, where Square scaled by 2^n - 1
// and truncated (AudioOutput.writeFloat, SoloistAudio.toShorts).
package dev.lelonio.square.playback.soloist

import java.io.EOFException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** One packet from libsqpulse. */
sealed interface PcmPacket {
    /** A stream begins: [encoding] 1 s16, 2 float, 3 s32 (little-endian, interleaved). */
    data class Format(val rate: Int, val channels: Int, val encoding: Int) : PcmPacket

    /** PCM in the current format; [data] is valid from 0 until [length]. */
    class Audio(val data: ByteArray, val length: Int) : PcmPacket

    data object Pause : PcmPacket

    data object Resume : PcmPacket

    data object Flush : PcmPacket

    /** Music Soloist has given that is not heard yet, in ms. */
    data class Ahead(val ms: Int) : PcmPacket

    /** The stream volume, 0..65536: never applied to the samples. */
    data class Volume(val value: Int) : PcmPacket

    data class Unknown(val type: Char) : PcmPacket
}

/**
 * Reads [PcmPacket]s from the FIFO. A stream out of step (a write cut short by
 * a dying Soloist) is found again at the next `SQPC`; a length beyond
 * [maxPayload] is not believed.
 */
class PcmPacketReader(private val input: InputStream, private val maxPayload: Int = 4 * 1024 * 1024) {
    private val header = ByteArray(12)
    private var buffer = ByteArray(64 * 1024)

    /** The next packet; throws [EOFException] when Soloist has closed its end. */
    fun next(): PcmPacket {
        var length: Int
        do {
            readHeader()
            length = ByteBuffer.wrap(header, 8, 4).order(ByteOrder.LITTLE_ENDIAN).int
            // A length past belief is not a header after all: on to the next one.
        } while (length < 0 || length > maxPayload)
        val type = header[4].toInt().toChar()
        if (buffer.size < length) buffer = ByteArray(length)
        readFully(buffer, 0, length)
        val le = ByteBuffer.wrap(buffer, 0, length).order(ByteOrder.LITTLE_ENDIAN)
        return when (type) {
            'H' -> if (length >= 12) PcmPacket.Format(le.getInt(0), le.getInt(4), le.getInt(8)) else PcmPacket.Unknown(type)
            'A' -> PcmPacket.Audio(buffer, length)
            'P' -> PcmPacket.Pause
            'R' -> PcmPacket.Resume
            'F' -> PcmPacket.Flush
            'L' -> if (length >= 4) PcmPacket.Ahead(le.getInt(0)) else PcmPacket.Unknown(type)
            'V' -> if (length >= 4) PcmPacket.Volume(le.getInt(0).coerceIn(0, 65536)) else PcmPacket.Unknown(type)
            else -> PcmPacket.Unknown(type)
        }
    }

    private fun readHeader() {
        readFully(header, 0, 4)
        while (!(header[0] == 'S'.code.toByte() && header[1] == 'Q'.code.toByte() && header[2] == 'P'.code.toByte() && header[3] == 'C'.code.toByte())) {
            header.copyInto(header, 0, 1, 4)
            readFully(header, 3, 1)
        }
        readFully(header, 4, 8)
    }

    private fun readFully(into: ByteArray, at: Int, length: Int) {
        var done = 0
        while (done < length) {
            val n = input.read(into, at + done, length - done)
            if (n < 0) throw EOFException()
            done += n
        }
    }
}

/** What the output is written in (Android's AudioFormat encodings, by name, so this stays pure). */
enum class PcmEncoding(val bytesPerSample: Int) {
    S16(2),
    S24_PACKED(3),
    S32(4),
    FLOAT(4),
}

/**
 * Exact conversions from what Soloist gives to what the output takes.
 *
 * Integers are scaled by powers of two (2^15, 2^23, 2^31) and rounded, so a
 * sample decoded from a 16- or 24-bit FLAC comes out as the very integer it
 * was: float holds 24 bits exactly. Going down to 16 bits (a DAC that takes
 * nothing better), a sample already on the 16-bit grid passes as it is, and
 * one that is not (a 24-bit master) is dithered (TPDF, one LSB), so the lost
 * bits become a little noise rather than distortion.
 */
object PcmConvert {
    private const val TWO_15 = 32768.0
    private const val TWO_23 = 8388608.0
    private const val TWO_31 = 2147483648.0

    /** [input] (little-endian [from]) written as [to] into [out]; returns the bytes written. */
    fun convert(input: ByteArray, length: Int, from: PcmEncoding, to: PcmEncoding, out: ByteArray, dither: Dither = Dither()): Int {
        val samples = length / from.bytesPerSample
        val src = ByteBuffer.wrap(input, 0, length).order(ByteOrder.LITTLE_ENDIAN)
        val dst = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        if (from == to) {
            System.arraycopy(input, 0, out, 0, samples * from.bytesPerSample)
            return samples * from.bytesPerSample
        }
        for (i in 0 until samples) {
            val v = read(src, from, i)
            write(dst, to, i, v, dither)
        }
        return samples * to.bytesPerSample
    }

    /** The sample as a double in [-1, 1). */
    private fun read(src: ByteBuffer, encoding: PcmEncoding, i: Int): Double = when (encoding) {
        PcmEncoding.FLOAT -> src.getFloat(i * 4).toDouble()
        PcmEncoding.S32 -> src.getInt(i * 4) / TWO_31
        PcmEncoding.S16 -> src.getShort(i * 2) / TWO_15
        PcmEncoding.S24_PACKED -> {
            val at = i * 3
            val raw = (src.get(at).toInt() and 0xff) or ((src.get(at + 1).toInt() and 0xff) shl 8) or (src.get(at + 2).toInt() shl 16)
            raw / TWO_23
        }
    }

    private fun write(dst: ByteBuffer, encoding: PcmEncoding, i: Int, v: Double, dither: Dither) {
        when (encoding) {
            PcmEncoding.FLOAT -> dst.putFloat(i * 4, v.toFloat())
            PcmEncoding.S32 -> dst.putInt(i * 4, clamp(round(v * TWO_31), TWO_31).toInt())
            PcmEncoding.S24_PACKED -> {
                val x = clamp(round(v * TWO_23), TWO_23).toInt()
                dst.put(i * 3, x.toByte()); dst.put(i * 3 + 1, (x shr 8).toByte()); dst.put(i * 3 + 2, (x shr 16).toByte())
            }
            PcmEncoding.S16 -> {
                val scaled = v * TWO_15
                val exact = round(scaled)
                val x = if (scaled == exact) exact else round(scaled + dither.next())
                dst.putShort(i * 2, clamp(x, TWO_15).toInt().toShort())
            }
        }
    }

    private fun clamp(x: Double, full: Double): Double = x.coerceIn(-full, full - 1)

    /** Triangular dither of ±1 LSB from a cheap generator (xorshift): never the same twice in a row. */
    class Dither(private var state: Long = 0x2545F4914F6CDD1DL) {
        private fun uniform(): Double {
            state = state xor (state shl 13)
            state = state xor (state ushr 7)
            state = state xor (state shl 17)
            return (state ushr 11) * (1.0 / (1L shl 53))
        }

        fun next(): Double = uniform() - uniform()
    }
}

/**
 * The lattice test of the plan (5.3): how many samples sit exactly on the
 * 16-bit and 24-bit grids. A FLAC decoded gives 100 % on one of them; a lossy
 * stream decoded gives almost none. Counted on what reaches the output, so it
 * also shows that nothing on the way changed the music.
 */
class PcmLattice {
    var samples = 0L
        private set
    var on16 = 0L
        private set
    var on24 = 0L
        private set

    fun count(data: ByteArray, length: Int, encoding: PcmEncoding) {
        val buffer = ByteBuffer.wrap(data, 0, length).order(ByteOrder.LITTLE_ENDIAN)
        when (encoding) {
            PcmEncoding.FLOAT -> for (i in 0 until length / 4) {
                val v = buffer.getFloat(i * 4).toDouble()
                samples++
                val s16 = v * 32768.0
                if (s16 == round(s16)) on16++
                val s24 = v * 8388608.0
                if (s24 == round(s24)) on24++
            }
            PcmEncoding.S16 -> {
                samples += length / 2; on16 += length / 2; on24 += length / 2
            }
            PcmEncoding.S32 -> for (i in 0 until length / 4) {
                val x = buffer.getInt(i * 4)
                samples++
                if (x and 0xffff == 0) on16++
                if (x and 0xff == 0) on24++
            }
            PcmEncoding.S24_PACKED -> {
                samples += length / 3; on24 += length / 3
            }
        }
    }

    /** "16-bit", "24-bit" or null, from the share of samples on each grid (above 99.9 %). */
    fun verdict(): String? = when {
        samples < 44_100 -> null
        on16 * 1000 >= samples * 999 -> "16-bit"
        on24 * 1000 >= samples * 999 -> "24-bit"
        else -> null
    }

    fun reset() {
        samples = 0; on16 = 0; on24 = 0
    }
}

/**
 * Soloist's word on the position, tied to the music instead of the clock: at
 * [atMs] when [mark] ms of music had been written. It stays good for as long as
 * the music goes on, which is what Soloist needs: it speaks of the position
 * only when its state changes, and says nothing more for the rest of the song.
 */
class MusicPlace(val atMs: Long, val mark: Double, val moving: Boolean, val known: Boolean = true)

/**
 * Where the song is, on the music heard rather than on a clock.
 *
 * Soloist's word on the position (`playback_state`: a place at a moment) is
 * about the music it has handed over, which reaches the ear later by what the
 * FIFO and Android's track still hold. So the clock counts two things: the
 * music written to the output and the music played out of it. The word is tied
 * to the music once, when it comes ([place]); the place heard now is that place
 * plus what has been heard since. Paused, nothing is heard and the place stops;
 * flushed (a seek, a skip), what was dropped counts as heard.
 */
class MusicClock(private val now: () -> Long, private val historyMs: Long = 8_000L) {
    private var writtenMs = 0.0
    private var heardMs = 0.0
    private var flushedMs = 0.0
    private var lastPlayedMs = 0.0
    /** The music written before the last packet. */
    private var packetAtMs = 0.0
    private val history = ArrayDeque<Pair<Long, Double>>()
    private var trimmed = false

    /**
     * [frames] taken from the FIFO, counted as they are read and before they
     * are written (the write blocks while the track is full): Soloist's word
     * on the position is about what it has handed to the FIFO, and the pipe
     * itself is kept small (SoloistAudio), so this is as close as it gets.
     */
    @Synchronized
    fun onReceived(frames: Long, rate: Int) {
        if (rate <= 0) return
        packetAtMs = writtenMs
        writtenMs += frames * 1000.0 / rate
        val t = now()
        history.addLast(t to writtenMs)
        while (history.size > 2 && history.first().first < t - historyMs) {
            history.removeFirst()
            trimmed = true
        }
    }

    /** Music read and thrown away (no focus, the account not confirmed yet): the song goes on all the same. */
    @Synchronized
    fun onDropped(frames: Long, rate: Int) {
        onReceived(frames, rate)
        onFlush()
    }

    /** [playedMs]: the output's own count of music played since its track was
     * made or flushed (its head position). It only grows: less than before is
     * a reading that comes late. */
    @Synchronized
    fun onPlayed(playedMs: Double) {
        if (playedMs < lastPlayedMs) return
        lastPlayedMs = playedMs
        heardMs = (flushedMs + playedMs).coerceAtMost(writtenMs)
    }

    /** Another track has taken the place of the last one in the middle of a
     * write (a route lost, the audio server restarted), from the packet being
     * written. What the old one still held is gone, and the count starts from 0. */
    @Synchronized
    fun onTrackMade() {
        flushedMs = maxOf(heardMs, packetAtMs)
        heardMs = flushedMs
        lastPlayedMs = 0.0
    }

    /** What was written and not heard is gone. The output's own count starts again from 0. */
    @Synchronized
    fun onFlush() {
        flushedMs = writtenMs
        heardMs = writtenMs
        lastPlayedMs = 0.0
    }

    /** Music written and not heard yet: the output's latency, in ms. */
    @Synchronized
    fun latencyMs(): Double = writtenMs - heardMs

    /** The music written by the moment [atMs] (wall clock). Before the history
     * kept here, as much earlier as the clock says: Soloist was already playing. */
    private fun writtenAt(atMs: Long): Double {
        history.lastOrNull { it.first <= atMs }?.let { return it.second }
        val first = history.firstOrNull()?.takeIf { trimmed } ?: return 0.0
        return first.second - (first.first - atMs)
    }

    /** Soloist's [position] tied to the music: done as it comes, while its moment is at hand. */
    @Synchronized
    fun place(position: SoloistPosition): MusicPlace =
        MusicPlace(position.positionMs, writtenAt(position.timestampMs.takeIf { it > 0 }?.coerceAtMost(now()) ?: now()),
            position.speed != 0.0)

    /** The same place stopped, or going again from where it stopped. */
    @Synchronized
    fun held(place: MusicPlace, moving: Boolean): MusicPlace =
        if (place.moving == moving) place else MusicPlace(positionNow(place), heardMs, moving, place.known)

    /** The place heard now. */
    @Synchronized
    fun positionNow(place: MusicPlace): Long =
        if (!place.moving) place.atMs else (place.atMs + heardMs - place.mark).roundToLong().coerceAtLeast(0)
}

/**
 * Soloist's volume and Android's, kept as one: a phone's volume moved from a
 * PC moves Android's media volume, never Soloist's samples (which would end a
 * bit-perfect path), and the phone's keys move Soloist's (so the PC shows it).
 *
 * One source for Soloist's side: `volume_changed` on its WebSocket, 0..100,
 * which is somebody turning it now. Not the `volume` of `playback_state`: that
 * is what Soloist remembers, read again at every play, song and connection, and
 * headphones plugged in during a pause were turned up to what the loudspeaker
 * had been at (C-1, 22/12). Nor libsqpulse's 'V', which is only for the
 * diagnostics: every new stream starts at full volume there, and taken as
 * the listener's word it put the phone at full volume at each song.
 *
 * Guards against a loud surprise:
 * - until Android's volume has been told to Soloist (a send that went
 *   through: [sent]), Soloist's word is not obeyed, it is answered with
 *   Android's;
 * - for the first seconds of a stream ([onStream]), a word of Soloist's
 *   raises Android's volume by at most [capSteps] steps (lowering is free);
 * - what the cap cut off is taken back ([cut]): the other side is told where
 *   the phone stopped, or it went on asking for the rest of it later;
 * - the echo of a change made here is not taken for a new one, nor that of
 *   the one before it, when the keys are pressed fast;
 * - with another output ([onOutput]) all of it starts afresh.
 */
class SoloistVolume(
    private val now: () -> Long,
    private val echoMs: Long = 1_500L,
    private val capWindowMs: Long = 5_000L,
    private val capSteps: Int = 2,
) {
    private var lastSetIndex: Int? = null
    private var lastSetAt = Long.MIN_VALUE / 2
    private var lastSentPercent: Int? = null

    /** What was sent of late, and when: each of them comes back. */
    private val echoes = ArrayDeque<Pair<Int, Long>>()
    private var streamAt = Long.MIN_VALUE / 2
    private var synced = false

    sealed interface Action {
        data class SetAndroid(val index: Int) : Action

        data class SetSoloist(val percent: Int) : Action

        data object None : Action
    }

    /** A stream begins (a format packet): the cap applies for a few seconds. */
    @Synchronized
    fun onStream() {
        streamAt = now()
    }

    /** Android's volume, to tell Soloist when it has not been told yet (a new run, a new connection). */
    @Synchronized
    fun sync(androidIndex: Int, maxIndex: Int): Action =
        if (synced) Action.None else send(SoloistVolume.percentFor(androidIndex, maxIndex), force = true)

    /** How the last [Action.SetSoloist] went: only a send that went through counts as told. */
    @Synchronized
    fun sent(ok: Boolean) {
        if (ok) {
            synced = true
        } else {
            synced = false
            lastSentPercent = null
            echoes.clear()
        }
    }

    /** Soloist's volume changed ([percent] 0..100, from its WebSocket). */
    @Synchronized
    fun onSoloist(percent: Int, androidIndex: Int, maxIndex: Int): Action {
        if (!synced) return sync(androidIndex, maxIndex)
        val p = percent.coerceIn(0, 100)
        if (echoes.any { (sent, at) -> sent == p && now() - at < echoMs }) return Action.None
        var index = indexFor(p, maxIndex)
        if (index > androidIndex && now() - streamAt < capWindowMs) index = minOf(index, androidIndex + capSteps)
        if (index == androidIndex) return Action.None
        lastSetIndex = index
        lastSetAt = now()
        // What was sent last is no longer what the other side is at: going back there is news to it.
        lastSentPercent = null
        echoes.clear()
        return Action.SetAndroid(index)
    }

    /** Whether the phone, now at [androidIndex], stopped short of the [percent] asked for: then the other side is told. */
    @Synchronized
    fun cut(percent: Int, androidIndex: Int, maxIndex: Int): Action =
        if (indexFor(percent, maxIndex) == androidIndex) Action.None else send(percentFor(androidIndex, maxIndex), force = true)

    /** Android's media volume changed (keys, the system's slider). */
    @Synchronized
    fun onAndroid(index: Int, maxIndex: Int): Action {
        if (index == lastSetIndex && now() - lastSetAt < echoMs) return Action.None
        return send(percentFor(index, maxIndex), force = false)
    }

    /** A new run of Soloist: Android's volume is told to it again before anything is obeyed. */
    @Synchronized
    fun reset() {
        synced = false
        lastSentPercent = null
        echoes.clear()
    }

    /**
     * The music may have another output, with a volume of its own: the other side is told again before it is obeyed.
     * What it asks for in the next moments may have been meant for the output before: two steps up at most (C-8).
     * What it was told a moment ago still comes back, and is nobody's wish for the new one: [echoes] stay.
     */
    @Synchronized
    fun onOutput() {
        synced = false
        lastSentPercent = null
        onStream()
    }

    private fun send(percent: Int, force: Boolean): Action {
        if (!force && percent == lastSentPercent) return Action.None
        lastSentPercent = percent
        while (echoes.isNotEmpty() && now() - echoes.first().second >= echoMs) echoes.removeFirst()
        echoes += percent to now()
        return Action.SetSoloist(percent)
    }

    companion object {
        fun indexFor(percent: Int, maxIndex: Int): Int = (percent.coerceIn(0, 100) * maxIndex / 100.0).roundToInt()
        fun percentFor(index: Int, maxIndex: Int): Int = if (maxIndex <= 0) 0 else (index.coerceIn(0, maxIndex) * 100.0 / maxIndex).roundToInt()

        /** libsqpulse's 'V' (0..65536) as a percent, for the diagnostics. */
        fun percentOfPulse(value: Int): Int = (value.coerceIn(0, 65536) * 100.0 / 65536).roundToInt()
    }
}

/** A cheap level of the music for the lights that follow it: read, never changed. */
object PcmLevel {
    /** Peak of [data] in 0..1, looking at every [stride]th sample. */
    fun peak(data: ByteArray, length: Int, encoding: PcmEncoding, stride: Int = 8): Float {
        val buffer = ByteBuffer.wrap(data, 0, length).order(ByteOrder.LITTLE_ENDIAN)
        var peak = 0f
        val count = length / encoding.bytesPerSample
        var i = 0
        while (i < count) {
            val v = when (encoding) {
                PcmEncoding.FLOAT -> abs(buffer.getFloat(i * 4))
                PcmEncoding.S16 -> abs(buffer.getShort(i * 2).toFloat()) / 32768f
                PcmEncoding.S32 -> abs(buffer.getInt(i * 4).toFloat()) / 2147483648f
                PcmEncoding.S24_PACKED -> 0f
            }
            if (v > peak) peak = v
            i += stride
        }
        return peak.coerceAtMost(1f)
    }
}
