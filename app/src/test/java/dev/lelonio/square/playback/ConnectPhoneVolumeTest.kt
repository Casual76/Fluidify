// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import android.content.Context
import android.media.AudioManager
import dev.lelonio.square.playback.soloist.SoloistVolume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** R-11 (21/12): what a PC asks of this phone moves the phone's volume, with librespot as with Soloist. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, manifest = Config.NONE, sdk = [35])
class ConnectPhoneVolumeTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val audio get() = context.getSystemService(AudioManager::class.java)
    private val told = LinkedBlockingQueue<Int>()
    private var now = 100_000L
    private val max get() = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    private val index get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)

    private fun volume(answers: Boolean = true, fixed: Boolean = false) =
        ConnectPhoneVolume(context, CoroutineScope(Dispatchers.Unconfined),
            { raw -> told.offer(raw); answers }, SoloistVolume({ now }), { fixed })

    private fun raw(steps: Int) = steps * 65_535 / max

    /** The word goes out on another thread, and counts once it has been said. */
    private fun ConnectPhoneVolume.up() {
        engineIsUp()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        checkNotNull(told.poll(5, TimeUnit.SECONDS))
        Thread.sleep(50)
        told.clear()
        now += 10_000
    }

    @Test fun thePcTurnsThePhoneDownAndUp() {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0)
        val volume = volume()
        volume.up()
        volume.onConnect(raw(max / 3))
        assertEquals(max / 3, index)
        now += 10_000
        volume.onConnect(raw(max))
        assertEquals(max, index)
        volume.close()
    }

    @Test fun nothingIsObeyedBeforeTheAccountKnowsWhereThePhoneIs() {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 2, 0)
        val volume = volume(answers = false)
        volume.up()
        volume.onConnect(65_535)
        assertEquals(2, index)
        assertTrue(checkNotNull(told.poll(5, TimeUnit.SECONDS)) < 65_535 / 2)
        volume.close()
    }

    @Test fun aSongThatStartsIsNotTurnedUpAtOnce() {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 2, 0)
        val volume = volume()
        volume.up()
        volume.onPlaying()
        volume.onConnect(65_535)
        assertEquals(4, index)
        // B-2: and the PC is told where it stopped, or the rest came at the next connection.
        val said = checkNotNull(told.poll(5, TimeUnit.SECONDS))
        assertTrue("$said", said in raw(4) - 700..raw(4) + 700)
        volume.close()
    }

    /** B-2: every output has a volume of its own, and Android says nothing when the music changes output. */
    @Test fun headphonesPluggedInAreToldToTheAccount() {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, max - 1, 0)
        val volume = volume()
        volume.up()
        shadowOf(audio).setStreamVolume(3)
        val headphones = org.robolectric.shadows.AudioDeviceInfoBuilder.newBuilder()
            .setType(android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES).build()
        shadowOf(audio).addOutputDevice(headphones, true)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val said = checkNotNull(told.poll(5, TimeUnit.SECONDS))
        assertTrue("$said", said in raw(3) - 700..raw(3) + 700)
        assertEquals(3, index)
        // The music moves over a moment after the device appears: read again then.
        shadowOf(audio).setStreamVolume(5)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        val later = checkNotNull(told.poll(5, TimeUnit.SECONDS))
        assertTrue("$later", later in raw(5) - 700..raw(5) + 700)
        volume.close()
    }

    /** B-12: the last press of the keys is the last word, however slow the engine is. */
    @Test fun theLastWordIsTheLastOneSaid() {
        val gate = java.util.concurrent.CountDownLatch(1)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 1, 0)
        val volume = ConnectPhoneVolume(context, CoroutineScope(Dispatchers.Unconfined),
            { raw -> if (raw < raw(2)) gate.await(); told.offer(raw); true }, SoloistVolume({ now }))
        volume.engineIsUp()
        for (step in 2..max) {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0)
            context.contentResolver.notifyChange(android.provider.Settings.System.CONTENT_URI, null)
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        gate.countDown()
        var last = 0
        while (true) last = told.poll(500, TimeUnit.MILLISECONDS) ?: break
        assertEquals(65_535, last)
        volume.close()
    }

    /** B-13: a volume Android cannot move is the engine's to keep, so another device can still turn it down. */
    @Test fun aFixedVolumeStaysTheEngines() {
        val volume = volume(fixed = true)
        volume.engineIsUp()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(null, told.poll(300, TimeUnit.MILLISECONDS))
        volume.close()
    }

    /** B-6: this phone, in the app's own list of devices, is the slider the keys move, not the engine's samples. */
    @Test fun thisPhoneInTheListMovesTheSlider() {
        val samples = mutableListOf<Int>()
        ConnectPhoneVolume.moveThisPhone(context, raw(max / 3), samples::add)
        assertEquals(max / 3, index)
        assertEquals(emptyList<Int>(), samples)
    }

    @Test fun theKeysOfThePhoneAreToldToTheAccount() {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 2, 0)
        val volume = volume()
        volume.up()
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, max / 2, 0)
        context.contentResolver.notifyChange(android.provider.Settings.System.CONTENT_URI, null)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val said = checkNotNull(told.poll(5, TimeUnit.SECONDS))
        assertTrue("$said", said in raw(max / 2) - 700..raw(max / 2) + 700)
        volume.close()
    }
}
