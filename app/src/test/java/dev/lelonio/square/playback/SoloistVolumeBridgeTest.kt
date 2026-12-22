// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Looper
import dev.lelonio.square.playback.soloist.SoloistAudio
import dev.lelonio.square.playback.soloist.SoloistMessages
import dev.lelonio.square.playback.soloist.SoloistVolume
import dev.lelonio.square.playback.soloist.SoloistVolumeBridge
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.AudioDeviceInfoBuilder

/** The phone's volume while Soloist plays, through the real bridge and the real engine. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, manifest = Config.NONE, sdk = [35])
class SoloistVolumeBridgeTest {
    @get:Rule val folder = TemporaryFolder()

    private val context get() = RuntimeEnvironment.getApplication()
    private val audio get() = context.getSystemService(AudioManager::class.java)
    private val max get() = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    private val index get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    private val main get() = shadowOf(Looper.getMainLooper())
    private lateinit var phone: SoloistTestEngine
    private lateinit var bridge: SoloistVolumeBridge

    /** Soloist plays on a loud loudspeaker, and knows it. */
    @Before fun loudspeaker() {
        phone = SoloistTestEngine(folder.newFolder())
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, max - 2, 0)
        bridge = SoloistVolumeBridge(context, phone.engine, SoloistAudio(context))
        bridge.start()
        waitFor("the bridge listens to Soloist") { phone.followed }
        waitFor("Soloist is told where the phone is") { told(max - 2) }
        pass(6)
        phone.sent.clear()
    }

    @After fun close() {
        bridge.stop()
        phone.close()
    }

    private fun percent(step: Int) = SoloistVolume.percentFor(step, max)
    private fun told(step: Int) = SoloistMessages.setVolume(percent(step)) in phone.sent
    private fun pass(seconds: Long) = main.idleFor(Duration.ofSeconds(seconds))

    private fun waitFor(what: String, done: () -> Boolean) {
        val limit = System.nanoTime() + 5_000_000_000
        while (!done()) {
            check(System.nanoTime() < limit) { "$what: ${phone.sent}, phone at $index" }
            main.idle()
            Thread.sleep(5)
        }
    }

    /** Soloist's words are followed on another thread: a while for it to have done whatever it does. */
    private fun soloistSays(json: String) {
        phone.says(json)
        Thread.sleep(200)
        main.idle()
    }

    private fun state(status: String) = """{"type":"playback_state","status":"$status","volume":${percent(max - 2)}}"""

    /** Android moves to the headphones' own volume, and tells nobody. */
    private fun headphones(step: Int) {
        shadowOf(audio).setStreamVolume(step)
        shadowOf(audio).addOutputDevice(
            AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_USB_HEADSET).build(), true)
    }

    /** C-1: paused on the loudspeaker, quiet headphones plugged in, Play. */
    @Test fun headphonesPluggedInDuringAPauseStayQuiet() {
        soloistSays(state("paused"))
        headphones(4)
        waitFor("Soloist is told of the headphones") { told(4) }
        pass(6)
        // What Soloist answers to a Play is its state, with the volume it remembers.
        soloistSays(state("playing"))
        assertEquals(4, index)
        pass(30)
        soloistSays(state("playing"))
        assertEquals("nor at the next song", 4, index)
    }

    /** The same before Soloist has been told anything of the headphones: a state read again is nobody's wish. */
    @Test fun whatSoloistRemembersMovesNothing() {
        shadowOf(audio).setStreamVolume(4)
        soloistSays(state("playing"))
        assertEquals(4, index)
    }

    /** D-4: turned down with the keys while Soloist is out for want of a network. It is told when it is back, and a PC
     * that turns down what it still shows does not turn the phone up. */
    @Test fun keysPressedWhileSoloistIsOutAreToldToItLater() {
        phone.online = false
        signedIn(false)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 4, 0)
        context.contentResolver.notifyChange(android.provider.Settings.System.CONTENT_URI, null)
        main.idle()
        assertFalse(told(4))
        phone.online = true
        signedIn(true)
        waitFor("Soloist is told of the keys") { told(4) }
        pass(8)
        soloistSays("""{"type":"volume_changed","volume":${percent(3)}}""")
        assertEquals(3, index)
    }

    private fun signedIn(on: Boolean) = soloistSays("""{"type":"auth_state","logged_in":$on,"is_active":true}""")

    /** Somebody turning it from a PC still moves the phone, headphones or not. */
    @Test fun aPcStillTurnsThePhoneUpAndDown() {
        headphones(4)
        waitFor("Soloist is told of the headphones") { told(4) }
        pass(8)
        soloistSays("""{"type":"volume_changed","volume":${percent(9)}}""")
        assertEquals(9, index)
        soloistSays("""{"type":"volume_changed","volume":${percent(2)}}""")
        assertEquals(2, index)
    }

    /** C-8: turned up from the PC for the loudspeaker, just as the headphones go in. */
    @Test fun aWordMeantForTheLoudspeakerDoesNotBlastTheHeadphones() {
        headphones(4)
        waitFor("Soloist is told of the headphones") { told(4) }
        soloistSays("""{"type":"volume_changed","volume":100}""")
        assertEquals(6, index)
        waitFor("the PC is told where it stopped") { told(6) }
    }
}
