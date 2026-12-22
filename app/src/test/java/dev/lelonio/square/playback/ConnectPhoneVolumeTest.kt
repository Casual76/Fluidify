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

    private fun volume(answers: Boolean = true) = ConnectPhoneVolume(context, CoroutineScope(Dispatchers.Unconfined),
        { raw -> told.offer(raw); answers }, SoloistVolume({ now }))

    private fun raw(steps: Int) = steps * 65_535 / max

    /** The word goes out on another thread, and counts once it has been said. */
    private fun ConnectPhoneVolume.up() {
        engineIsUp()
        checkNotNull(told.poll(5, TimeUnit.SECONDS))
        Thread.sleep(50)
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
        volume.close()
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
