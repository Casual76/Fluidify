package dev.pampa.fluidify.wear.standalone

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioTrack
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** What the engine's audio thread hands over, down to the AudioTrack. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class WearAudioOutputTest {
    private val output = WearAudioOutput()
    private val sounded = AtomicInteger()
    private val listener = ShadowAudioTrack.OnAudioDataWrittenListener { _, data, _ -> sounded.addAndGet(data.size) }

    @Before fun listen() = ShadowAudioTrack.addAudioDataListener(listener)

    @After fun release() {
        output.release()
        ShadowAudioTrack.removeAudioDataListener(listener)
    }

    private fun packet() = output.write(ByteBuffer.allocateDirect(PACKET_BYTES), PACKET_BYTES, 44_100, 2)

    /** Not the first samples of a song before its pause, and the song does not run ahead for it. */
    @Test fun withNowhereToPlayNotOneSampleGoesOut() {
        packet()
        assertTrue("nothing is heard at all: the test says nothing", sounded.get() > 0)
        sounded.set(0)
        output.allowed = false
        val from = System.nanoTime()
        repeat(5) { packet() }
        assertEquals("the speaker sounds", 0, sounded.get())
        assertTrue("the song runs ahead", System.nanoTime() - from >= TimeUnit.MILLISECONDS.toNanos(80))
        output.allowed = true
        packet()
        assertTrue("the music does not come back", sounded.get() > 0)
    }

    private companion object {
        /** Twenty milliseconds of sound: stereo, sixteen bits. */
        const val PACKET_BYTES = 882 * 4
    }
}
