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
class SoloistOutput(context: Context) {
    private val audio = context.applicationContext.getSystemService(AudioManager::class.java)
    private var track: AudioTrack? = null
    private var bitPerfectDevice: Int? = null
    private var scratch = ByteArray(0)
    private val dither = PcmConvert.Dither()

    var rate = 0
        private set
    var channels = 0
        private set
    var source = PcmEncoding.FLOAT
        private set
    var output = PcmEncoding.FLOAT
        private set
    val bitPerfect get() = bitPerfectDevice != null

    /** The track's audio session, for whoever follows it (the AirPods bridge, in S4). */
    val audioSessionId: Int get() = track?.audioSessionId ?: 0

    private val media: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    /** A stream begins: a track for its rate, channels and encoding. */
    @Synchronized
    fun configure(rate: Int, channels: Int, encoding: Int) {
        val from = when (encoding) {
            1 -> PcmEncoding.S16
            3 -> PcmEncoding.S32
            else -> PcmEncoding.FLOAT
        }
        if (track != null && rate == this.rate && channels == this.channels && from == source) return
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
            .also { it.play() }
        playedBase = 0L
        lastHead = 0L
    }

    /** Writes Soloist's PCM, converted exactly if the output takes another format; blocks while the track is full. Returns frames. */
    fun write(data: ByteArray, length: Int): Long {
        val out = synchronized(this) { track } ?: return 0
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
        // A ByteBuffer: the byte[] write refuses float tracks. Native order, as the FIFO's.
        val buffer = java.nio.ByteBuffer.wrap(bytes, 0, count).order(java.nio.ByteOrder.nativeOrder())
        while (buffer.hasRemaining()) {
            if (out.write(buffer, buffer.remaining(), AudioTrack.WRITE_BLOCKING) <= 0) break
        }
        return (buffer.position() / (output.bytesPerSample * channels.coerceAtLeast(1))).toLong()
    }

    @Synchronized
    fun pause() {
        track?.pause()
    }

    @Synchronized
    fun play() {
        track?.play()
    }

    /** Drops what is buffered (a seek, a skip): the head starts again from 0. */
    @Synchronized
    fun flush() {
        track?.let {
            it.pause()
            it.flush()
            it.play()
        }
        playedBase = 0L
        lastHead = 0L
    }

    private var playedBase = 0L
    private var lastHead = 0L

    /** Music played out of this track since it was made or flushed, in ms (the 32-bit head wraps; counted on). */
    @Synchronized
    fun playedMs(): Double {
        val out = track ?: return 0.0
        val head = out.playbackHeadPosition.toLong() and 0xffffffffL
        if (head < lastHead) playedBase += 1L shl 32
        lastHead = head
        return if (rate > 0) (playedBase + head) * 1000.0 / rate else 0.0
    }

    @Synchronized
    fun release() {
        track?.let { runCatching { it.pause(); it.flush(); it.release() } }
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
