package dev.lelonio.square.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.lelonio.square.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * PRESTAZIONI, revisione (medio): the expired session's card follows the session both ways. It goes when
 * the session is back, and it comes back while the session stays expired after going unanswered.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h800dp-mdpi")
class SessionNoticeTest {
    @get:Rule val compose = createComposeRule()

    private val expired = mutableStateOf(true)
    private val title get() = ApplicationProvider.getApplicationContext<Application>().getString(R.string.web_api_expired_title)

    private fun show() {
        compose.setContent {
            val notices = rememberFluidNotificationHostState()
            Box(Modifier.fillMaxSize()) {
                SessionExpiredNotice(expired.value, notices, onReconnect = {}, onDismiss = { expired.value = false })
                FluidNotificationHost(notices, Modifier.align(Alignment.TopCenter))
            }
        }
    }

    private fun cards() = compose.onAllNodesWithText(title, useUnmergedTree = true).fetchSemanticsNodes().size

    @Test fun theCardGoesWhenTheSessionIsBack() {
        show()
        compose.mainClock.advanceTimeBy(900)
        assertEquals(1, cards())
        compose.runOnIdle { expired.value = false }
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals("«Reconnect» still offered to a session that is back", 0, cards())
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
}
