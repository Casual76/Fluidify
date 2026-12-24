package dev.lelonio.square.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.lelonio.square.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * PRESTAZIONI, revisione and ricontrollo (medi): the expired session's card follows the session both ways. It
 * goes when the session is back (on screen or still waiting for its turn, and without a new card being handed
 * over for a session that is fine), it comes back while the session stays expired after going unanswered, and it
 * is not drawn over the guide.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h800dp-mdpi")
class SessionNoticeTest {
    @get:Rule val compose = createComposeRule()

    private val expired = mutableStateOf(true)
    private var dismissed = 0
    private lateinit var notices: FluidNotificationHostState
    private lateinit var scope: CoroutineScope
    private val title get() = ApplicationProvider.getApplicationContext<Application>().getString(R.string.web_api_expired_title)

    private fun show() {
        compose.setContent {
            notices = rememberFluidNotificationHostState()
            scope = rememberCoroutineScope()
            Box(Modifier.fillMaxSize()) {
                SessionExpiredNotice(expired.value, notices, onReconnect = {}, onDismiss = { dismissed++; expired.value = false })
                FluidNotificationHost(notices, Modifier.align(Alignment.TopCenter))
            }
        }
    }

    /** A key that is somebody else's has not expired, and the card says what it is. */
    @Test fun aKeyThatIsNotUsedSaysWhy() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val why = app.getString(R.string.wf_i10_identity_mismatch)
        compose.setContent {
            notices = rememberFluidNotificationHostState()
            Box(Modifier.fillMaxSize()) {
                SessionExpiredNotice(true, notices, onReconnect = {}, onDismiss = {}, reason = why)
                FluidNotificationHost(notices, Modifier.align(Alignment.TopCenter))
            }
        }
        compose.mainClock.advanceTimeBy(900)
        assertEquals(0, cards())
        assertEquals(1, compose.onAllNodesWithText(why, useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(1, compose.onAllNodesWithText(app.getString(R.string.web_api_expired_action), useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    private fun cards() = compose.onAllNodesWithText(title, useUnmergedTree = true).fetchSemanticsNodes().size

    /**
     * With the clock held: frame by frame, letting the test go idle after each one. `advanceTimeBy` alone does not
     * recompose after a change made in `runOnIdle`, and the effect that closes the card would never run.
     */
    private fun frames(millis: Long) = repeat(((millis + 15) / 16).toInt()) {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }
    private fun others() = compose.onAllNodesWithText("Cuffie collegate", useUnmergedTree = true).fetchSemanticsNodes().size

    @Test fun theCardGoesWhenTheSessionIsBack() {
        show()
        compose.mainClock.advanceTimeBy(900)
        assertEquals(1, cards())
        compose.runOnIdle { expired.value = false }
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals("«Reconnect» still offered to a session that is back", 0, cards())
        assertEquals("the session coming back is not «Later»", 0, dismissed)
        // And nothing comes back for it: no card of a minute handed over to a session that is fine.
        compose.mainClock.advanceTimeBy(SessionNoticeAgainMillis + 62_000)
        assertEquals(0, cards())
    }

    /**
     * Back while the card still waits behind another notice (ricontrollo, medio): it goes as soon as its turn
     * comes, and no card is left on screen for its minute.
     */
    @Test fun aQueuedCardGoesWhenTheSessionIsBack() {
        expired.value = false
        show()
        compose.waitForIdle()
        // Another notice of the app is on screen, for five seconds.
        compose.runOnIdle {
            scope.launch {
                notices.show(FluidNotification(id = "earbuds", title = "", message = "Cuffie collegate", durationMillis = 5_000))
            }
        }
        compose.mainClock.advanceTimeBy(900)
        assertEquals(1, others())
        // The session expires: its card waits for its turn. Then it is back before that turn.
        compose.runOnIdle { expired.value = true }
        compose.mainClock.advanceTimeBy(500)
        assertEquals("queued, not on screen", 0, cards())
        compose.runOnIdle { expired.value = false }
        compose.mainClock.advanceTimeBy(500)
        // The other notice ends; the session's card, whose turn it is now, goes at once.
        compose.mainClock.advanceTimeBy(6_000)
        assertEquals(0, others())
        compose.mainClock.advanceTimeBy(1_500)
        assertEquals("a card of a minute for a session that is back", 0, cards())
        compose.mainClock.advanceTimeBy(60_000)
        assertEquals(0, cards())
        assertEquals(0, dismissed)
    }

    /**
     * Back and forth in a moment (a reconnection that fails at once, ricontrollo): one card, never two, and once the
     * session is back for good nothing is left, now or a minute later.
     *
     * Controllo finale (minore): really quick, with the clock held. The session expires again while the card the app
     * has just closed is still on its way out: that card was joined again, already answered `Dismissed`, and taken
     * for «Later», so the expired session was never said again. Red on `83714111`.
     */
    @Test fun aQuickBackAndForthLeavesOneCardAndThenNone() {
        show()
        compose.mainClock.advanceTimeBy(900)
        assertEquals(1, cards())
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { expired.value = false }
        // A few frames: the app has closed the card, which is leaving and still drawn.
        frames(48)
        assertEquals("the card left at once: nothing to race with", 1, cards())
        // Expired again within 100 ms, inside the card's exit.
        compose.runOnIdle { expired.value = true }
        frames(48)
        assertEquals("«Later» called for a card the app took away", 0, dismissed)
        frames(2_000)
        assertEquals("«Later» called for a card the app took away", 0, dismissed)
        assertEquals("the expired session is not said again", 1, cards())
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals("two cards for one session", 1, cards())
        compose.runOnIdle { expired.value = false }
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(0, cards())
        compose.mainClock.advanceTimeBy(SessionNoticeAgainMillis + 62_000)
        assertEquals("a card left for a session that is back", 0, cards())
        assertEquals(0, dismissed)
    }

    /**
     * The same moment after «Reconnect» (controllo finale, minore): the reconnection fails at once and the session is
     * expired again while the card is leaving. The joined card answered «Reconnect» already, and the session was left
     * without a card; now the card is handed over again.
     */
    @Test fun aReconnectionThatFailsAtOnceBringsTheCardBack() {
        var reconnects = 0
        compose.setContent {
            notices = rememberFluidNotificationHostState()
            Box(Modifier.fillMaxSize()) {
                SessionExpiredNotice(
                    expired.value, notices,
                    onReconnect = { reconnects++; expired.value = false },
                    onDismiss = { dismissed++; expired.value = false },
                )
                FluidNotificationHost(notices, Modifier.align(Alignment.TopCenter))
            }
        }
        compose.mainClock.advanceTimeBy(900)
        assertEquals(1, cards())
        compose.mainClock.autoAdvance = false
        val reconnect = ApplicationProvider.getApplicationContext<Application>().getString(R.string.web_api_expired_action)
        compose.onAllNodesWithText(reconnect, useUnmergedTree = true).onFirst().performClick()
        frames(48)
        assertEquals(1, reconnects)
        compose.runOnIdle { expired.value = true }
        frames(2_000)
        assertEquals("a session expired again and no card for it", 1, cards())
        assertEquals(0, dismissed)
        compose.mainClock.autoAdvance = true
    }

    @Test fun anUnansweredCardComesBackWhileTheSessionStaysExpired() {
        show()
        compose.mainClock.advanceTimeBy(900)
        assertEquals(1, cards())
        // Its minute goes by unanswered: the card leaves.
        compose.mainClock.advanceTimeBy(62_000)
        assertEquals(0, cards())
        // The session is still expired: it is said again.
        compose.mainClock.advanceTimeBy(SessionNoticeAgainMillis + 2_000)
        assertTrue("the card did not come back", cards() > 0)
    }

    /** The guide on screen (first launch, or opened again from Settings) takes the card away; closed, it is back. */
    @Test fun notOverTheGuide() {
        assertTrue(sessionNoticeWanted(expired = true, connecting = false, onboarded = true, guideOpen = false))
        assertFalse("over the guide opened from Settings", sessionNoticeWanted(true, false, onboarded = true, guideOpen = true))
        assertFalse("over the first launch's guide", sessionNoticeWanted(true, false, onboarded = false, guideOpen = false))
        assertFalse("while reconnecting", sessionNoticeWanted(true, connecting = true, onboarded = true, guideOpen = false))
        assertFalse(sessionNoticeWanted(false, false, true, false))
        val guide = mutableStateOf(false)
        compose.setContent {
            val host = rememberFluidNotificationHostState()
            Box(Modifier.fillMaxSize()) {
                SessionExpiredNotice(
                    sessionNoticeWanted(expired = true, connecting = false, onboarded = true, guideOpen = guide.value),
                    host, onReconnect = {}, onDismiss = { dismissed++ },
                )
                FluidNotificationHost(host, Modifier.align(Alignment.TopCenter))
            }
        }
        compose.mainClock.advanceTimeBy(900)
        assertEquals(1, cards())
        compose.runOnIdle { guide.value = true }
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals("the card covers the guide", 0, cards())
        compose.runOnIdle { guide.value = false }
        compose.mainClock.advanceTimeBy(900)
        assertEquals("back once the guide is closed", 1, cards())
        assertEquals(0, dismissed)
    }
}
