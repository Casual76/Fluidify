@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.lelonio.square.playback

import android.app.Application
import android.content.Context
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Looper
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.exoplayer.audio.DefaultAudioSink
import dev.lelonio.square.backend.PlaybackHost
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
class AirPodsFocusAndPinnedSinkTest {
    // Pinned on purpose: a Media3 change is reviewed against the AirPods sink (C24 moved it
    // from 1.5.1 to 1.11.1, where the provider also receives a Context; see LocalPlayerFactory).
    @Test fun pinned1111ProvidesPublicDefaultTrackFactoryNoReflectionContract() {
        assertEquals("1.11.1", MediaLibraryInfo.VERSION)
        assertNotNull(DefaultAudioSink.Builder::class.java.getMethod("setAudioTrackProvider",
            DefaultAudioSink.AudioTrackProvider::class.java))
        assertNotNull(DefaultAudioSink.AudioTrackProvider.DEFAULT)
    }
    @Test fun localAndVideoUseSameFactorySeamWithoutConstructingAnotherPlayer() {
        val host = object : PlaybackHost {
            override val context: Context = RuntimeEnvironment.getApplication()
            override val looper = Looper.getMainLooper()
        }
        val local = LocalPlayerFactory.renderers(host)
        val video = LocalPlayerFactory.renderers(host)
        assertNotSame(local.airPodsOutput, video.airPodsOutput)
        assertFalse(local.airPodsOutput.read().active)
        assertTrue(video.airPodsOutput.read().devices.isEmpty())
        // No decoder, playback restart, or second renderer is constructed by a route read/reset.
        local.airPodsOutput.reset()
        assertTrue(local.airPodsOutput.read().devices.isEmpty())
    }
    /** F-4: a controller can still ask an ExoPlayer for another speed, and nothing in the app could put it back. */
    @Test fun filesAndVideoPlayAsTheyWereRecordedWhateverSpeedIsAsked() {
        val slow = androidx.media3.common.PlaybackParameters(0.5f, 2f)
        assertEquals(androidx.media3.common.PlaybackParameters.DEFAULT, AppAudioProcessorChain().applyPlaybackParameters(slow))
        val host = object : PlaybackHost {
            override val context: Context = RuntimeEnvironment.getApplication()
            override val looper = Looper.getMainLooper()
        }
        // The sink both of them get, with a buffer in it: that is when it takes the speed it was asked for.
        val build = LocalPlayerFactory.AirPodsRenderersFactory::class.java.getDeclaredMethod("buildAudioSink",
            Context::class.java, Boolean::class.java, Boolean::class.java).apply { isAccessible = true }
        for (hardware in listOf(false, true)) {
            val sink = build.invoke(LocalPlayerFactory.renderers(host), host.context, false, hardware) as androidx.media3.exoplayer.audio.AudioSink
            sink.configure(androidx.media3.common.Format.Builder().setSampleMimeType(androidx.media3.common.MimeTypes.AUDIO_RAW)
                .setPcmEncoding(androidx.media3.common.C.ENCODING_PCM_16BIT).setChannelCount(2).setSampleRate(44_100).build(), 0, null)
            sink.playbackParameters = slow
            sink.handleBuffer(java.nio.ByteBuffer.allocateDirect(4_096).order(java.nio.ByteOrder.nativeOrder()), 0, 1)
            assertEquals("hardware=$hardware", androidx.media3.common.PlaybackParameters.DEFAULT, sink.playbackParameters)
            sink.reset()
        }
    }
    @Test fun actualLocalAndVideoFactoryBindExistingPlayerAndRouteReadsDoNotResetDecoder() {
        val host = object : PlaybackHost {
            override val context: Context = RuntimeEnvironment.getApplication()
            override val looper = Looper.getMainLooper()
        }
        val local = LocalPlayerFactory.create(host)
        val videoRenderers = LocalPlayerFactory.renderers(host)
        val videoRaw = androidx.media3.exoplayer.ExoPlayer.Builder(host.context, videoRenderers)
            .setLooper(host.looper).build()
        val video = LocalPlayerFactory.trackFocus(videoRaw, host.context, videoRenderers)
        try {
            assertNotNull(AirPodsExoOutputs.get(local))
            assertSame(videoRenderers.airPodsOutput, AirPodsExoOutputs.get(video))
            val state = video.playbackState
            repeat(3) { AirPodsExoOutputs.get(video)!!.read() }
            assertEquals(state, video.playbackState)
            assertEquals(0, video.mediaItemCount)
        } finally { local.release(); video.release() }
    }
    @Test fun realFocusedExoPublishesEveryDelegatedSeekIntentWithoutMedia() {
        val host = object : PlaybackHost {
            override val context: Context = RuntimeEnvironment.getApplication()
            override val looper = Looper.getMainLooper()
        }
        val player = LocalPlayerFactory.create(host)
        val output = requireNotNull(AirPodsExoOutputs.get(player))
        var commands = 0
        val observation = output.observeCommand { commands++ }
        try {
            player.seekBack(); player.seekForward()
            player.seekToDefaultPosition(); player.seekToDefaultPosition(0)
            assertEquals(4, commands)
            assertEquals(0, player.mediaItemCount)
        } finally { observation.close(); player.release() }
    }
    @Test fun normalAbandonDoesNotEmitForeignLossButDuckHasOneObservableOwner() {
        val context = RuntimeEnvironment.getApplication()
        var pauses = 0; var resumes = 0; var signals = 0
        val ducks = mutableListOf<Boolean>()
        val focus = AudioFocusController(context, { pauses++ }, { resumes++ }, { ducks.add(it) })
        val observation = focus.observeAirPodsFocus { signals++ }
        val request = AudioFocusController::class.java.getDeclaredField("request").apply { isAccessible = true }
            .get(focus) as AudioFocusRequest
        assertTrue(request.willPauseWhenDucked()) // platform sends CAN_DUCK instead of automatic duck
        fun change(event: Int) = org.robolectric.Shadows.shadowOf(context.getSystemService(AudioManager::class.java))
            .lastAudioFocusRequest.listener.onAudioFocusChange(event)
        try {
            focus.requestFocus(); val before = signals
            focus.abandonFocus(); assertEquals(before, signals)
            assertTrue(focus.requestFocus())
            change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
            assertTrue(focus.foreignAttenuationActive); assertEquals(listOf(true), ducks)
            assertEquals(0, pauses)
            change(AudioManager.AUDIOFOCUS_GAIN)
            assertFalse(focus.foreignAttenuationActive); assertEquals(listOf(true, false), ducks)
            change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            assertEquals(1, pauses)
            change(AudioManager.AUDIOFOCUS_GAIN)
            assertEquals(1, resumes)
        } finally { observation.close(); focus.release() }
    }
}
