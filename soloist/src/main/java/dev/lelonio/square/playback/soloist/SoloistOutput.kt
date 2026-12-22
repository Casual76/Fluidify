// SPDX-License-Identifier: GPL-3.0-or-later
// The bit-perfect USB path is Square's HiFi.kt (1e8b5716), adapted: chosen per
// stream here, and never released for an effect, since none applies to
// Soloist in Fluidify.
package dev.lelonio.square.playback.soloist

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.AudioTrack
import android.os.Build

/**
 * Soloist's own output: an AudioTrack fed with Soloist's PCM as it is, no
 * effect on the way (Alessio's D2: no speed, pitch, reverb, karaoke or
 * crossfade of Fluidify's with Soloist).
 *
 * Not Fluidify's AudioOutput, which is 16-bit and carries the effects: a
 * 24-bit FLAC would lose its last 8 bits there. Here the music goes out as
 * float through Android's mixer, or, with a USB DAC from Android 14,
 * bit-perfect in the best format the DAC takes at the song's own rate:
 * Android neither mixes, resamples nor changes its volume.
 */
internal interface SoloistAudioSink {
    var watcher: SoloistOutput.TrackWatcher?

    /** A write has made another track, its own lock held: the count of [playedMs] starts again. */
    var onTrackMade: () -> Unit
    val audioSessionId: Int
    val rate: Int
    val channels: Int
    val source: PcmEncoding
    val output: PcmEncoding
    val bitPerfect: Boolean
    fun duck(on: Boolean)
    /** The way down to silence of a sleep timer, 1 to 0; multiplied with the duck. */
    fun gain(level: Float) = Unit
    fun configure(rate: Int, channels: Int, encoding: Int): Boolean
    fun write(data: ByteArray, length: Int, allowed: () -> Boolean): Long
    fun pause()
    fun play()
    fun flush()
    fun playedMs(): Double
    fun release()
}

class SoloistOutput(context: Context) : SoloistAudioSink {
    private val audio = context.applicationContext.getSystemService(AudioManager::class.java)
    private var track: AudioTrack? = null

    /**
     * The track's own gain while another app speaks over the music (navigation,
     * a notification: audio focus "may duck"). Not the samples: the mixer's
     * volume, back to 1 when the other app is done. Bit-perfect output ignores
     * it, as Android does.
     */
    @Volatile
    private var duckVolume = 1f

    override fun duck(on: Boolean) {
        duckVolume = if (on) DUCK_VOLUME else 1f
        runCatching { track?.setVolume(duckVolume * gain) }
    }

    @Volatile
    private var gain = 1f

    override fun gain(level: Float) {
        gain = level.coerceIn(0f, 1f)
        runCatching { track?.setVolume(duckVolume * gain) }
    }
    private var bitPerfectDevice: Int? = null
    private var scratch = ByteArray(0)
    private val dither = PcmConvert.Dither()

    override var rate = 0
        private set
    override var channels = 0
        private set
    override var source = PcmEncoding.FLOAT
        private set
    override var output = PcmEncoding.FLOAT
        private set
    override val bitPerfect get() = bitPerfectDevice != null

    /**
     * Who follows the track (the AirPods bridge): told when one is made, plays,
     * pauses and goes. Called on the audio thread.
     */
    interface TrackWatcher {
        fun created(track: AudioTrack)
        fun played()
        fun paused()
        fun reset()
    }

    @Volatile
    override var watcher: TrackWatcher? = null

    @Volatile
    override var onTrackMade: () -> Unit = {}

    /** The track's audio session, for whoever follows it (the AirPods bridge, in S4). */
    override val audioSessionId: Int get() = track?.audioSessionId ?: 0

    private val media: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    /**
     * A stream begins: a track for its rate, channels and encoding. True when
     * a new track was made (what the old one held is gone: the music clock
     * counts it as heard).
     */
    @Synchronized
    override fun configure(rate: Int, channels: Int, encoding: Int): Boolean {
        val from = when (encoding) {
            1 -> PcmEncoding.S16
            3 -> PcmEncoding.S32
            else -> PcmEncoding.FLOAT
        }
        if (track != null && rate == this.rate && channels == this.channels && from == source) return false
        release()
        this.rate = rate
        this.channels = channels
        this.source = from
        output = bitPerfectEncoding(rate, channels) ?: when {
            from == PcmEncoding.S16 -> PcmEncoding.S16
            from == PcmEncoding.S32 && Build.VERSION.SDK_INT >= 31 -> PcmEncoding.S32
            else -> PcmEncoding.FLOAT
        }
        val androidEncoding = androidEncoding(output)
        val mask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val min = AudioTrack.getMinBufferSize(rate, mask, androidEncoding).coerceAtLeast(4096)
        val quarterSecond = rate / 4 * channels * output.bytesPerSample
        track = AudioTrack.Builder()
            .setAudioAttributes(media)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(mask).setEncoding(androidEncoding).build())
            .setBufferSizeInBytes(maxOf(min * 2, quarterSecond))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
            .also { it.setVolume(duckVolume * gain); it.play() }
        playedBase = 0L
        lastHead = 0L
        track?.let { made -> watcher?.run { created(made); played() } }
        return true
    }

    /** A track for the format already set, after the last one died (an audio server restart, a route lost). */
    @Synchronized
    private fun remake(allowed: () -> Boolean): AudioTrack? {
        if (!allowed() || rate <= 0) return null
        val (r, c, e) = Triple(rate, channels, source)
        runCatching { track?.release() }
        track = null
        return runCatching {
            configure(r, c, if (e == PcmEncoding.S16) 1 else if (e == PcmEncoding.S32) 3 else 2)
            onTrackMade()
            track
        }.getOrNull()
    }

    /**
     * Writes Soloist's PCM, converted exactly if the output takes another
     * format; blocks while the track is full, which is what paces Soloist.
     * Returns the frames that went out.
     *
     * A track that refuses the write (dead, or never made) is made again once;
     * if that fails too, the call still takes as long as the music would have
     * played, so Soloist is never let run through its songs in silence.
     */
    override fun write(data: ByteArray, length: Int, allowed: () -> Boolean): Long {
        val frameBytes = source.bytesPerSample * channels.coerceAtLeast(1)
        val frames = (length / frameBytes.coerceAtLeast(1)).toLong()
        val bytes: ByteArray
        val count: Int
        if (output == source) {
            bytes = data
            count = length
        } else {
            val need = length / source.bytesPerSample * output.bytesPerSample
            if (scratch.size < need) scratch = ByteArray(need)
            count = PcmConvert.convert(data, length, source, output, scratch, dither)
            bytes = scratch
        }
        val outFrameBytes = output.bytesPerSample * channels.coerceAtLeast(1)
        var written = 0
        for (attempt in 0..1) {
            if (!allowed()) break
            val out = synchronized(this) { track } ?: (if (attempt == 1) remake(allowed) else null) ?: continue
            // A ByteBuffer: the byte[] write refuses float tracks. Native order, as the FIFO's.
            val buffer = java.nio.ByteBuffer.wrap(bytes, written, count - written).order(java.nio.ByteOrder.nativeOrder())
            while (buffer.hasRemaining() && allowed()) {
                val taken = out.write(buffer, buffer.remaining(), AudioTrack.WRITE_BLOCKING)
                if (taken == 0 && startHeld(out)) continue
                if (taken <= 0) break
            }
            written = buffer.position()
            if (written >= count) break
            if (attempt == 0 && allowed()) remake(allowed)
        }
        val playedFrames = (written / outFrameBytes.coerceAtLeast(1)).toLong()
        val missing = frames - playedFrames
        if (missing > 0 && rate > 0) {
            // What could not be played still takes its time.
            runCatching { Thread.sleep(missing * 1000 / rate) }
        }
        return playedFrames
    }

    @Synchronized
    override fun pause() {
        track?.pause()
        watcher?.paused()
    }

    @Synchronized
    override fun play() {
        track?.play()
        watcher?.played()
    }

    /**
     * A paused track takes what fits and then no more. More music than that,
     * with no word to resume, is Soloist playing on after a skip: the track
     * starts, and nothing is lost of what it holds.
     */
    @Synchronized
    private fun startHeld(out: AudioTrack): Boolean {
        if (track !== out || out.playState == AudioTrack.PLAYSTATE_PLAYING) return false
        return runCatching { out.play() }.isSuccess.also { if (it) watcher?.played() }
    }

    /**
     * Drops what is buffered (a seek, a skip): the head starts again from 0.
     *
     * A track that was paused stays so, as [watcher] was told: started here, it
     * was a player of music that played nothing, and whoever asked Android
     * whether another app was sounding took it for one (the AirPods put back
     * in, 22/12). [play] or the music itself starts it.
     */
    @Synchronized
    override fun flush() {
        track?.let {
            val playing = it.playState == AudioTrack.PLAYSTATE_PLAYING
            it.pause()
            it.flush()
            if (playing) it.play()
        }
        playedBase = 0L
        lastHead = 0L
    }

    private var playedBase = 0L
    private var lastHead = 0L

    /** Music played out of this track since it was made or flushed, in ms (the 32-bit head wraps; counted on). */
    @Synchronized
    override fun playedMs(): Double {
        val out = track ?: return 0.0
        val head = out.playbackHeadPosition.toLong() and 0xffffffffL
        if (head < lastHead) playedBase += 1L shl 32
        lastHead = head
        return if (rate > 0) (playedBase + head) * 1000.0 / rate else 0.0
    }

    @Synchronized
    override fun release() {
        track?.let { runCatching { it.pause(); it.flush(); it.release() } }
        if (track != null) watcher?.reset()
        track = null
        releaseBitPerfect()
    }

    private fun androidEncoding(encoding: PcmEncoding): Int = when (encoding) {
        PcmEncoding.S16 -> AudioFormat.ENCODING_PCM_16BIT
        PcmEncoding.S24_PACKED -> AudioFormat.ENCODING_PCM_24BIT_PACKED
        PcmEncoding.S32 -> AudioFormat.ENCODING_PCM_32BIT
        PcmEncoding.FLOAT -> AudioFormat.ENCODING_PCM_FLOAT
    }

    /** The DAC's bit-perfect format at this rate, set as the preferred mixer; null where there is none. */
    private fun bitPerfectEncoding(rate: Int, channels: Int): PcmEncoding? {
        if (Build.VERSION.SDK_INT < 34 || audio == null) return null
        val dac = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE
        } ?: return null
        val mixer = runCatching { audio.getSupportedMixerAttributes(dac) }.getOrDefault(emptyList())
            .filter {
                it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
                    it.format.sampleRate == rate && it.format.channelCount == channels
            }
            .mapNotNull { mixer -> PREFERRED[mixer.format.encoding]?.let { it to mixer } }
            .minByOrNull { (encoding, _) -> ORDER.indexOf(encoding) } ?: return null
        val set = runCatching { audio.setPreferredMixerAttributes(media, dac, mixer.second) }.getOrDefault(false)
        if (!set) return null
        bitPerfectDevice = dac.id
        return mixer.first
    }

    private fun releaseBitPerfect() {
        val id = bitPerfectDevice ?: return
        bitPerfectDevice = null
        if (Build.VERSION.SDK_INT < 34 || audio == null) return
        val dac = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == id } ?: return
        runCatching { audio.clearPreferredMixerAttributes(media, dac) }
    }

    private companion object {
        /** About -14 dB, as Android's own ducking. */
        const val DUCK_VOLUME = 0.2f
        /** Best first: float and 32-bit carry a 24-bit FLAC whole, as does packed 24-bit. */
        val ORDER = listOf(PcmEncoding.FLOAT, PcmEncoding.S32, PcmEncoding.S24_PACKED, PcmEncoding.S16)
        val PREFERRED = mapOf(
            AudioFormat.ENCODING_PCM_FLOAT to PcmEncoding.FLOAT,
            AudioFormat.ENCODING_PCM_32BIT to PcmEncoding.S32,
            AudioFormat.ENCODING_PCM_24BIT_PACKED to PcmEncoding.S24_PACKED,
            AudioFormat.ENCODING_PCM_16BIT to PcmEncoding.S16,
        )
    }
}
