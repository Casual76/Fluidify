package dev.lelonio.square.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/**
 * PRESTAZIONI, revisione (gravi 3 e 4): the messages that replaced the system's toasts are said once, and
 * they always reach the person.
 *
 * - Said once: the old toast's one sentence went into both the title and the text of the card, so it was
 *   drawn twice and read twice.
 * - In the background the toast is the answer: the relay was listening for as long as the activity
 *   existed, so a message said with the app behind another one went into a host that cannot show it.
 * - The relay never waits for a card: it used to hand one message at a time to a host that answers only
 *   when the card is on screen, so the others piled up behind it and, past the buffer, became toasts with
 *   the app open.
 * - The same error said again takes the place of the one before instead of queueing behind it.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h800dp-mdpi")
class AppNoticesTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    /** The activity's lifecycle as the relay reads it, moved by the test. */
    private class Activity : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }

    private fun relayOnly(activity: Activity) {
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides activity) {
                NoticeRelay(rememberFluidNotificationHostState())
            }
        }
        compose.waitForIdle()
    }

    private fun relayAndHost() {
        compose.setContent {
            val notices = rememberFluidNotificationHostState()
            Box(Modifier.fillMaxSize()) {
                NoticeRelay(notices)
                FluidNotificationHost(notices, Modifier.align(Alignment.TopCenter))
            }
        }
        compose.waitForIdle()
    }

    private fun shown(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size

    @Test fun aMessageIsSaidOnce() {
        relayAndHost()
        compose.runOnIdle { AppNotices.say(context, "Album non trovato") }
        compose.mainClock.advanceTimeBy(900)
        assertEquals("the same words as a title and as the text", 1, shown("Album non trovato"))
        assertEquals(0, ShadowToast.shownToastCount())
    }

    @Test fun inTheBackgroundTheToastSaysIt() {
        val activity = Activity()
        relayOnly(activity)
        // Another app in front: the activity is paused, and nothing of it can be seen.
        compose.runOnIdle { activity.registry.currentState = Lifecycle.State.STARTED }
        compose.waitForIdle()
        compose.runOnIdle { AppNotices.say(context, "La riproduzione non è partita", FluidNotificationTone.Error) }
        compose.waitForIdle()
        assertEquals("La riproduzione non è partita", ShadowToast.getTextOfLatestToast())
    }

    @Test fun backInFrontTheAppSaysItAgain() {
        val activity = Activity()
        relayOnly(activity)
        compose.runOnIdle { activity.registry.currentState = Lifecycle.State.STARTED }
        compose.waitForIdle()
        compose.runOnIdle { activity.registry.currentState = Lifecycle.State.RESUMED }
        compose.waitForIdle()
        compose.runOnIdle { AppNotices.say(context, "Immagine salvata") }
        compose.waitForIdle()
        assertEquals(0, ShadowToast.shownToastCount())
    }

    @Test fun manyMessagesNeverWaitForTheCardBeforeThem() {
        // No host on screen yet (the first frame of a cold start): no card is presented, ever.
        relayOnly(Activity())
        repeat(12) { index ->
            compose.runOnIdle { AppNotices.say(context, "Avviso $index") }
            compose.waitForIdle()
        }
        assertEquals("a message became a toast with the app open", 0, ShadowToast.shownToastCount())
    }

    @Test fun theSameErrorAgainTakesThePlaceOfTheOneBefore() {
        relayAndHost()
        repeat(3) {
            compose.runOnIdle { AppNotices.say(context, "Errore di rete", FluidNotificationTone.Error) }
            compose.waitForIdle()
        }
        compose.mainClock.advanceTimeBy(900)
        assertTrue("the error is on screen", shown("Errore di rete") > 0)
        // One card's reading time and its exit, not three of them in a row.
        compose.mainClock.advanceTimeBy(9_000)
        assertEquals("the repeated error was still queued", 0, shown("Errore di rete"))
    }
}
