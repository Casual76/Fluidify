package dev.lelonio.square.playback

import android.app.Application
import android.content.Context
import android.media.AudioFocusRequest
import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/**
 * A play asked for while another sound holds the focus for a while (a call, the Wrapped stories'
 * music) asks Android again instead of believing the focus is still the player's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
@LooperMode(LooperMode.Mode.PAUSED)
class AudioFocusTakeBackTest {
    private class Rig(initiallyPlaying: Boolean) {
        var intended = initiallyPlaying
        var resumes = 0
        val controller = AudioFocusController(
            RuntimeEnvironment.getApplication(),
            onPause = { intended = false },
            onResume = { resumes++; intended = true },
            onDuck = {},
            isPlaybackIntended = { intended },
        )
        private val request = AudioFocusController::class.java.getDeclaredField("request")
            .apply { isAccessible = true }.get(controller) as AudioFocusRequest
        fun change(value: Int) = requireNotNull(
            org.robolectric.util.ReflectionHelpers.callInstanceMethod<AudioManager.OnAudioFocusChangeListener>(
                request,
                "getOnAudioFocusChangeListener",
            ),
        ).onAudioFocusChange(value)
        fun held() = AudioFocusController::class.java.getDeclaredField("holdsFocus")
            .apply { isAccessible = true }.getBoolean(controller)
    }

    private fun audio() = shadowOf(RuntimeEnvironment.getApplication().getSystemService(Context.AUDIO_SERVICE) as AudioManager)

    @Test fun aPlayDuringATransientLossTakesTheFocusBack() {
        val r = Rig(true)
        try {
            assertTrue(r.controller.requestFocus())
            r.change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            assertTrue(r.controller.isPlaybackSuppressed)

            // The listener presses play on the notification, the headset or the watch.
            assertTrue(r.controller.requestFocus())
            assertFalse(r.controller.isPlaybackSuppressed)
            assertTrue(r.held())
            // The play took the place of the resume: the focus coming back changes nothing.
            r.change(AudioManager.AUDIOFOCUS_GAIN)
            assertEquals(0, r.resumes)
        } finally { r.controller.release() }
    }

    @Test fun aPauseAfterThePlayIsNotUndoneWhenTheFocusComesBack() {
        val r = Rig(true)
        try {
            assertTrue(r.controller.requestFocus())
            r.change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            assertTrue(r.controller.requestFocus())
            r.intended = false
            r.controller.onPlaybackPaused()
            assertFalse(r.held())
            r.change(AudioManager.AUDIOFOCUS_GAIN)
            assertEquals(0, r.resumes)
            assertFalse(r.intended)
        } finally { r.controller.release() }
    }

    @Test fun duringACallThePlayIsRefusedAndTheResumeKept() {
        val r = Rig(true)
        try {
            assertTrue(r.controller.requestFocus())
            r.change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            audio().setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
            assertFalse(r.controller.requestFocus())
            assertTrue(r.controller.isPlaybackSuppressed)
            assertTrue(r.held())
            // The call ends: the music that was playing comes back once.
            r.change(AudioManager.AUDIOFOCUS_GAIN)
            assertEquals(1, r.resumes)
        } finally { r.controller.release() }
    }

    @Test fun focusAlreadyHeldAndNotTakenIsNotAskedAgain() {
        val r = Rig(true)
        try {
            assertTrue(r.controller.requestFocus())
            audio().setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
            // Ours and not suppressed: no second request, so the refusal above is never seen.
            assertTrue(r.controller.requestFocus())
            assertFalse(r.controller.isPlaybackSuppressed)
        } finally { r.controller.release() }
    }
}
