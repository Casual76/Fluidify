// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import android.app.Application
import android.media.AudioTrack
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * librespot's track while the music is paused. On the S25 (17/12) it was still
 * listed as started, with no device, minutes after Soloist had handed the
 * paused music back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
class AudioOutputPausedTest {
    private val output = AudioOutput()
    private fun <T> field(name: String): T =
        @Suppress("UNCHECKED_CAST") (AudioOutput::class.java.getDeclaredField(name).apply { isAccessible = true }.get(output) as T)
    private val state get() = field<AudioTrack>("track").playState

    /** Until the fades asked for so far are over. */
    private fun settle() { field<ExecutorService>("fadeExecutor").submit {}.get(5, TimeUnit.SECONDS) }

    private fun playAndPause() {
        output.start()
        output.write(ByteBuffer.allocateDirect(1_024), 1_024, 44_100, 2)
        settle()
        assertEquals(AudioTrack.PLAYSTATE_PLAYING, state)
        output.stop()
        assertEquals(AudioTrack.PLAYSTATE_PAUSED, state)
    }

    @After fun release() = output.release()

    /** Soloist has gone while everything is paused: PlaybackService.swapPlayerApplied. */
    @Test fun comingBackFromSoloistInPauseStartsNothing() {
        playAndPause()
        output.fadeIn()
        settle()
        assertEquals(AudioTrack.PLAYSTATE_PAUSED, state)
        // And the next play is heard.
        output.start()
        settle()
        assertEquals(AudioTrack.PLAYSTATE_PLAYING, state)
        assertEquals(1f, field<Float>("currentGain"), 0f)
    }

    @Test fun anotherSongChosenInPauseStartsNothing() {
        playAndPause()
        var loaded = false
        output.fadeOutThen { loaded = true }
        settle()
        assertEquals(true, loaded)
        assertEquals(AudioTrack.PLAYSTATE_PAUSED, state)
        output.fadeIn()
        settle()
        assertEquals(AudioTrack.PLAYSTATE_PAUSED, state)
    }

    @Test fun aSkipWhileItPlaysGoesOnPlaying() {
        playAndPause()
        output.start()
        output.fadeOutThen {}
        output.fadeIn()
        settle()
        assertEquals(AudioTrack.PLAYSTATE_PLAYING, state)
        assertEquals(1f, field<Float>("currentGain"), 0f)
    }
}
