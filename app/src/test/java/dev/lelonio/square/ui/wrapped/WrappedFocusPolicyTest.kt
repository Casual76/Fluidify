package dev.lelonio.square.ui.wrapped

import dev.lelonio.square.ui.wrapped.WrappedFocusPolicy.Held
import dev.lelonio.square.ui.wrapped.WrappedFocusPolicy.State
import dev.lelonio.square.ui.wrapped.WrappedFocusPolicy.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The stories hold the audio focus only while their music really sounds. */
class WrappedFocusPolicyTest {

    private val sounding = State(music = true, ready = true, held = Held.HELD)

    @Test fun aReadyPreviewAsksForTheFocusAndPlaysOnceItIsGiven() {
        val ready = State(music = true, ready = true)
        assertEquals(Step.REQUEST, WrappedFocusPolicy.step(ready))
        assertFalse(WrappedFocusPolicy.audible(ready))
        assertEquals(Step.NOTHING, WrappedFocusPolicy.step(sounding))
        assertTrue(WrappedFocusPolicy.audible(sounding))
    }

    @Test fun nothingIsAskedWhileThePreviewIsStillComing() {
        assertEquals(Step.NOTHING, WrappedFocusPolicy.step(State(music = true, ready = false)))
    }

    @Test fun reconnectWaitsToInterruptThePlayerUntilItCanPause() {
        val ready = State(music = true, ready = true, focusRequestAllowed = false)
        assertEquals(Step.NOTHING, WrappedFocusPolicy.step(ready))
        assertFalse(WrappedFocusPolicy.audible(ready))
        assertEquals(Step.ABANDON, WrappedFocusPolicy.step(ready.copy(held = Held.WAITING)))
        assertEquals(Step.REQUEST, WrappedFocusPolicy.step(ready.copy(focusRequestAllowed = true)))

        val alreadyPlaying = ready.copy(held = Held.HELD)
        assertEquals(Step.NOTHING, WrappedFocusPolicy.step(alreadyPlaying))
        assertTrue(WrappedFocusPolicy.audible(alreadyPlaying))
    }

    @Test fun silentForAnyReasonGivesTheFocusBack() {
        val silent = listOf(
            "paused" to sounding.copy(paused = true),
            "muted" to sounding.copy(muted = true),
            "a story without music" to sounding.copy(music = false, ready = false),
            "the next preview still loading" to sounding.copy(ready = false),
            "a preview that failed" to sounding.copy(music = false),
        )
        for ((why, state) in silent) {
            assertEquals(why, Step.ABANDON, WrappedFocusPolicy.step(state))
            assertFalse(why, WrappedFocusPolicy.audible(state))
        }
    }

    @Test fun theFocusStaysUnderTheFadeOfThePreviewThatWasPlaying() {
        val fading = sounding.copy(music = false, ready = false, fading = true)
        assertEquals(Step.NOTHING, WrappedFocusPolicy.step(fading))
        // ...and goes once the fade is over, if nothing is ready to sound.
        assertEquals(Step.ABANDON, WrappedFocusPolicy.step(fading.copy(fading = false)))
        // A preview ready under the fade keeps it, with nothing new to ask.
        assertEquals(Step.NOTHING, WrappedFocusPolicy.step(sounding.copy(fading = true)))
    }

    @Test fun aCallPausesTheMusicAndKeepsItsPlaceForAfterwards() {
        val inCall = sounding.copy(interrupted = true)
        assertEquals(Step.NOTHING, WrappedFocusPolicy.step(inCall))
        assertFalse(WrappedFocusPolicy.audible(inCall))
        // Paused by the listener during the call: given back, nothing resumes after it.
        assertEquals(Step.ABANDON, WrappedFocusPolicy.step(inCall.copy(paused = true)))
    }

    @Test fun aFocusAskedDuringACallWaitsForIt() {
        val waiting = sounding.copy(held = Held.WAITING)
        assertEquals(Step.NOTHING, WrappedFocusPolicy.step(waiting))
        assertFalse(WrappedFocusPolicy.audible(waiting))
        // Muted while waiting: the request is withdrawn.
        assertEquals(Step.ABANDON, WrappedFocusPolicy.step(waiting.copy(muted = true)))
    }

    @Test fun aFocusLostForGoodIsNeverAskedAgain() {
        val lost = State(music = true, ready = true, lost = true)
        assertEquals(Step.NOTHING, WrappedFocusPolicy.step(lost))
        assertFalse(WrappedFocusPolicy.audible(lost))
    }

    @Test fun handingOverWaitsForFluidifysPlayerToTakeIt() {
        val handing = State(music = false, ready = false, handingOver = true, held = Held.HELD)
        assertEquals(Step.NOTHING, WrappedFocusPolicy.step(handing))
        assertFalse(WrappedFocusPolicy.audible(handing))
        // The time runs out with nobody taking it: given back.
        assertEquals(Step.ABANDON, WrappedFocusPolicy.step(handing.copy(handingOver = false)))
    }
}
