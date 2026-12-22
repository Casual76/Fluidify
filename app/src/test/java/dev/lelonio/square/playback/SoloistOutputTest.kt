// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import android.app.Application
import android.media.AudioTrack
import dev.lelonio.square.playback.soloist.SoloistOutput
import java.nio.ByteBuffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowAudioTrack
import org.robolectric.util.ReflectionHelpers

/** Soloist's AudioTrack through the orders that come with a pause, a seek and a skip. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, manifest = Config.NONE, shadows = [SoloistOutputTest.SmallTrack::class])
class SoloistOutputTest {
    /** As Android's: while it does not play it takes [ROOM] bytes and no more, and does not wait. */
    @Implements(AudioTrack::class)
    class SmallTrack : ShadowAudioTrack() {
        @RealObject private lateinit var track: AudioTrack
        private var held = 0

        @Implementation
        fun write(data: ByteBuffer, size: Int, mode: Int): Int {
            val playing = track.playState == AudioTrack.PLAYSTATE_PLAYING
            val taken = if (playing) size else minOf(size, ROOM - held)
            held = if (playing) 0 else held + taken
            data.position(data.position() + taken)
            return taken
        }
    }

    private val output = SoloistOutput(RuntimeEnvironment.getApplication())
    private val told = mutableListOf<String>()
    private val tracks = mutableListOf<AudioTrack>()
    private val sounding get() = ReflectionHelpers.getField<AudioTrack>(output, "track").playState == AudioTrack.PLAYSTATE_PLAYING

    @Before fun setup() {
        output.watcher = object : SoloistOutput.TrackWatcher {
            override fun created(track: AudioTrack) { tracks += track }
            override fun played() { told += "played" }
            override fun paused() { told += "paused" }
            override fun reset() { told += "reset" }
        }
        output.configure(48_000, 2, 1)
        assertTrue(sounding)
        told.clear()
    }

    @After fun release() = output.release()

    private fun music(bytes: Int) = assertEquals("all of it goes out", bytes / 4L, output.write(ByteArray(bytes), bytes) { true })

    @Test fun pausedAndEmptiedItStaysStill() {
        output.pause()
        output.flush()
        assertFalse("a track that plays nothing is another app's music for whoever asks Android", sounding)
        assertEquals(listOf("paused"), told)
        output.play()
        assertTrue(sounding)
        assertEquals(listOf("paused", "played"), told)
    }

    @Test fun playingAndEmptiedItGoesOn() {
        output.flush()
        assertTrue("silence after a seek", sounding)
        music(ROOM * 3)
        assertEquals(emptyList<String>(), told)
    }

    /** A seek made while paused: the music of the new place is ready, and is heard with the word to resume. */
    @Test fun theMusicOfTheNewPlaceWaitsForTheWordToResume() {
        output.pause()
        output.flush()
        music(ROOM)
        assertFalse(sounding)
        output.play()
        assertTrue(sounding)
        assertEquals(listOf("paused", "played"), told)
    }

    /** A skip that ends the pause with no such word: more music than fits can only be music that plays. */
    @Test fun musicThatKeepsComingStartsItByItself() {
        output.pause()
        output.flush()
        music(ROOM * 3)
        assertTrue("silence after a skip", sounding)
        assertEquals("the same track, with what it held", 1, tracks.size)
        assertEquals(listOf("paused", "played"), told)
    }

    private companion object { const val ROOM = 4_096 }
}
