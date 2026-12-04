// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import android.app.Application
import android.media.AudioFocusRequest
import android.media.AudioManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/**
 * INT-3 («Da guardare»): Soloist's echo (it says by itself that it plays) does
 * not take back a focus suspended by a call, navigation or the Wrapped
 * stories, as librespot's echo; the listener's play does. With the real
 * AudioFocusController, through SoloistLink's [soloistFocusRequest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
@LooperMode(LooperMode.Mode.PAUSED)
class SoloistFocusEchoTest {
    private var intended = true
    private var resumes = 0
    private val controller = AudioFocusController(
        RuntimeEnvironment.getApplication(),
        onPause = { intended = false },
        onResume = { resumes++; intended = true },
        onDuck = {},
        isPlaybackIntended = { intended },
    )

    private fun change(value: Int) {
        val request = AudioFocusController::class.java.getDeclaredField("request")
            .apply { isAccessible = true }.get(controller) as AudioFocusRequest
        requireNotNull(
            org.robolectric.util.ReflectionHelpers.callInstanceMethod<AudioManager.OnAudioFocusChangeListener>(
                request,
                "getOnAudioFocusChangeListener",
            ),
        ).onAudioFocusChange(value)
    }

    @Test
    fun soloistsEchoDoesNotTakeASuspendedFocusBack() {
        try {
            assertTrue(soloistFocusRequest(controller, takeBack = true))
            change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            assertTrue(controller.isPlaybackSuppressed)

            // A PC presses play on the phone, or a late state of Soloist says «playing».
            assertFalse(soloistFocusRequest(controller, takeBack = false))
            assertTrue(controller.isPlaybackSuppressed)

            // The other sound ends: the focus comes back, and the music resumes by itself.
            change(AudioManager.AUDIOFOCUS_GAIN)
            assertFalse(controller.isPlaybackSuppressed)
            assertTrue(resumes == 1)
            assertTrue(soloistFocusRequest(controller, takeBack = false))
        } finally {
            controller.release()
        }
    }

    @Test
    fun theListenersPlayTakesASuspendedFocusBack() {
        try {
            assertTrue(soloistFocusRequest(controller, takeBack = true))
            change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            assertTrue(controller.isPlaybackSuppressed)

            // The listener presses play (the app, the notification, a headset, the watch).
            assertTrue(soloistFocusRequest(controller, takeBack = true))
            assertFalse(controller.isPlaybackSuppressed)
        } finally {
            controller.release()
        }
    }

    @Test
    fun anEchoWithNoOtherSoundTakesTheFocus() {
        try {
            // Soloist started from a PC with nothing else playing: it may play.
            assertTrue(soloistFocusRequest(controller, takeBack = false))
            assertFalse(controller.isPlaybackSuppressed)
        } finally {
            controller.release()
        }
    }
}
