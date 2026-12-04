package dev.lelonio.square.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import dev.lelonio.square.backend.PlaybackHost
import dev.lelonio.square.data.LocalLibrary

/**
 * The player for music that is already on the phone.
 *
 * Nothing to fetch and nothing to decrypt, so this is ExoPlayer as it comes,
 * reading a file through the content resolver. The only piece of plumbing is
 * the resolver below.
 */
@OptIn(UnstableApi::class)
object LocalPlayerFactory {

    fun create(host: PlaybackHost): Player {
        val renderers = renderers(host)
        return ExoPlayer.Builder(host.context, renderers)
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(
                ResolvingDataSource.Factory(
                    DefaultDataSource.Factory(host.context),
                    // The queue carries `local:track:<id>`, which is an
                    // identity rather than a location: it survives being
                    // written to disk and read back next week, where a
                    // `content://` URI is only meaningful while the row it
                    // points at still exists. The location is worked out here,
                    // at the moment of opening the file.
                    ResolvingDataSource.Resolver { spec ->
                        val uri = spec.uri.toString()
                        if (LocalLibrary.isLocal(uri)) {
                            spec.buildUpon().setUri(LocalLibrary.contentUri(uri)).build()
                        } else {
                            spec
                        }
                    },
                ),
            ),
        )
        .setHandleAudioBecomingNoisy(true)
        // Ducks and pauses for whatever else wants the speaker, as the YouTube
        // player does; the Spotify path gets this from its own output.
        .setAudioAttributes(
            androidx.media3.common.AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            /* handleAudioFocus = */ false,
        )
        .setLooper(host.looper)
        .build().let { trackFocus(it, host.context, renderers) }
    }

    /**
     * The sink, with the app's own vocoder in its chain.
     *
     * Speed and pitch otherwise fall to the platform's stretcher, which is
     * built for speech and sounds like it on music — and the same song altered
     * the same amount would sound worse from the phone than from Spotify. See
     * BungeeAudioProcessor.
     */
    internal fun trackFocus(player: ExoPlayer, context: android.content.Context, renderers: AirPodsRenderersFactory): ExoPlayer =
        AirPodsFocusedExoPlayer(player, context, renderers.airPodsOutput).also {
            AirPodsExoOutputs.bind(it, renderers.airPodsOutput)
        }

    internal fun renderers(host: PlaybackHost) = AirPodsRenderersFactory(host)

    internal class AirPodsRenderersFactory(host: PlaybackHost) : androidx.media3.exoplayer.DefaultRenderersFactory(host.context) {
            val airPodsOutput = AirPodsExoOutput()
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): androidx.media3.exoplayer.audio.AudioSink {
                val light = AudioLightProcessor()
                val sink = androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                // Media3 1.11 (C24) hands the provider a context as well.
                .setAudioTrackProvider { config, attributes, sessionId, trackContext ->
                    androidx.media3.exoplayer.audio.DefaultAudioSink.AudioTrackProvider.DEFAULT
                        .getAudioTrack(config, attributes, sessionId, trackContext).also(airPodsOutput::trackCreated)
                }
                // The hardware path applies speed itself, below the processors,
                // which would leave the vocoder with nothing to do and the
                // platform doing it after all.
                .setEnableAudioTrackPlaybackParams(false)
                .setAudioProcessorChain(BungeeProcessorChain(light = light))
                .build()
                return object : androidx.media3.exoplayer.audio.ForwardingAudioSink(sink) {
                    override fun play() { super.play(); airPodsOutput.played() }
                    override fun pause() { super.pause(); airPodsOutput.paused() }
                    override fun flush() { airPodsOutput.reset(); super.flush() }
                    override fun reset() { airPodsOutput.reset(); super.reset() }
                    override fun setVolume(volume: Float) {
                        airPodsOutput.focusMultiplier = volume
                        super.setVolume(volume)
                    }
                    override fun handleBuffer(buffer: java.nio.ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
                        // How long this buffer will wait before it is heard, for the light to show
                        // it at that moment. Only asked with the light on: it is a call into the
                        // sink for every buffer of every song.
                        if (AudioReactive.isEnabled) {
                            val audible = sink.getCurrentPositionUs(false)
                            light.queuedMs = if (audible == androidx.media3.exoplayer.audio.AudioSink.CURRENT_POSITION_NOT_SET) {
                                0
                            } else {
                                ((presentationTimeUs - audible) / (1000 * sink.playbackParameters.speed)).toLong().coerceIn(0, 1500)
                            }
                        }
                        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
                    }
                }
            }
        }
}
