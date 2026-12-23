package dev.lelonio.square.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer

/**
 * The same vocal removal, for the players that are not the Spotify engine.
 *
 * See [CentreExtractor].
 */
@OptIn(UnstableApi::class)
class VocalAudioProcessor : BaseAudioProcessor() {

    private val vocals = CentreExtractor()

    override fun onConfigure(
        inputAudioFormat: AudioProcessor.AudioFormat,
    ): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return

        val amount = AudioEffects.karaoke.value
        val out = replaceOutputBuffer(size)
        val start = out.position()
        out.put(inputBuffer)
        out.position(start)
        if (amount > 0f) {
            vocals.apply(
                out,
                size,
                inputAudioFormat.channelCount,
                inputAudioFormat.sampleRate,
                amount,
            )
        }
        out.position(start)
        out.limit(start + size)
    }
}

/**
 * What the players that are not the Spotify engine put a song through: karaoke, and the music light.
 *
 * It plays everything as it was recorded. Asked for another speed or pitch (a controller outside the app
 * can still ask an ExoPlayer), it answers with the normal ones, which the player then reports: there is
 * no control in the app that could put a slowed song right again (F-4).
 */
@OptIn(UnstableApi::class)
class AppAudioProcessorChain(
    private val light: AudioLightProcessor = AudioLightProcessor(),
) : DefaultAudioSink.AudioProcessorChain {

    private val vocals = VocalAudioProcessor()

    override fun getAudioProcessors(): Array<AudioProcessor> = arrayOf(vocals, light)

    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters =
        PlaybackParameters.DEFAULT

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean = false

    override fun getMediaDuration(playoutDuration: Long): Long = playoutDuration

    /** Nothing is dropped here; silence is skipped by nobody in this chain. */
    override fun getSkippedOutputFrameCount(): Long = 0
}
