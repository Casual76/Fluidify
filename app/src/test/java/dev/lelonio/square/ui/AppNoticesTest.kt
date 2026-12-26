package dev.lelonio.square.ui

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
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

    /** The relay and the host, both on [activity]'s lifecycle and on a window whose focus is [focused]. */
    private fun relayAndHost(activity: Activity, focused: androidx.compose.runtime.State<Boolean>? = null) {
        compose.setContent {
            val real = LocalWindowInfo.current
            val window = remember(real, focused) {
                if (focused == null) real else object : WindowInfo by real {
                    override val isWindowFocused: Boolean get() = focused.value
                }
            }
            CompositionLocalProvider(LocalLifecycleOwner provides activity, LocalWindowInfo provides window) {
                val notices = rememberFluidNotificationHostState()
                Box(Modifier.fillMaxSize()) {
                    NoticeRelay(notices)
                    FluidNotificationHost(notices, Modifier.align(Alignment.TopCenter))
                }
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

    /** CB-4: something half done can be gone on with, from the notice that says so. */
    @Test fun aNoticeWithARetryGoesOnFromWhereItStopped() {
        relayAndHost()
        var again = 0
        compose.runOnIdle { AppNotices.say(context, "Aggiunti 4 brani su 14", FluidNotificationTone.Warning, retry = { again++ }) }
        compose.mainClock.advanceTimeBy(900)
        assertEquals(1, shown("Aggiunti 4 brani su 14"))
        compose.onNodeWithText(context.getString(dev.lelonio.square.R.string.retry), useUnmergedTree = true).performClick()
        compose.mainClock.advanceTimeBy(900)
        compose.runOnIdle { assertEquals(1, again) }
    }

    @Test fun theWatchNoticeOffersSignInDirectly() {
        relayAndHost()
        val label = context.getString(dev.lelonio.square.R.string.web_api_expired_action)
        var opened = 0
        compose.runOnIdle {
            AppNotices.say(context, context.getString(dev.lelonio.square.R.string.watch_songs_sign_in_again),
                retryLabel = label) { opened++ }
        }
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithText(label, useUnmergedTree = true).performClick()
        compose.mainClock.advanceTimeBy(900)
        compose.runOnIdle { assertEquals(1, opened) }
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

    /**
     * Back in front, the card says it, on a real host (ricontrollo: the old test mounted the relay alone and only
     * counted no toast, which a message lost on the way also gives).
     */
    @Test fun backInFrontTheAppSaysItAgain() {
        val activity = Activity()
        relayAndHost(activity)
        compose.runOnIdle { activity.registry.currentState = Lifecycle.State.STARTED }
        compose.waitForIdle()
        compose.runOnIdle { activity.registry.currentState = Lifecycle.State.RESUMED }
        compose.waitForIdle()
        compose.runOnIdle { AppNotices.say(context, "Immagine salvata") }
        compose.mainClock.advanceTimeBy(900)
        assertEquals(0, ShadowToast.shownToastCount())
        assertEquals("the card did not come", 1, shown("Immagine salvata"))
        // And it goes in its time: the host's clock runs.
        compose.mainClock.advanceTimeBy(9_000)
        assertEquals(0, shown("Immagine salvata"))
    }

    /**
     * Resumed without the window's focus (split screen with the focus on the other app, the shade, a dialog of the
     * system; ricontrollo, medio): the host's clock does not run there, and a card handed to it stayed on screen
     * and held every card after it. The toast says it; with the focus back, the card does again.
     */
    @Test fun withoutTheWindowsFocusTheToastSaysIt() {
        val activity = Activity()
        val focused = mutableStateOf(true)
        relayAndHost(activity, focused)
        compose.runOnIdle { focused.value = false }
        compose.waitForIdle()
        compose.runOnIdle { AppNotices.say(context, "La riproduzione non è partita", FluidNotificationTone.Error) }
        compose.mainClock.advanceTimeBy(900)
        assertEquals("La riproduzione non è partita", ShadowToast.getTextOfLatestToast())
        assertEquals("a card for a host whose clock does not run", 0, shown("La riproduzione non è partita"))
        compose.runOnIdle { focused.value = true }
        compose.waitForIdle()
        compose.runOnIdle { AppNotices.say(context, "Album non trovato") }
        compose.mainClock.advanceTimeBy(900)
        assertEquals(1, ShadowToast.shownToastCount())
        assertEquals(1, shown("Album non trovato"))
    }

    /**
     * A result from another activity (the Wrapped saver's file picker) comes before the app is resumed and focused
     * again (ricontrollo, minore): it waits a moment for the relay and is a card, not a toast.
     */
    @Test fun aResultFromThePickerWaitsForTheAppToBeInFront() {
        val activity = Activity().apply { registry.currentState = Lifecycle.State.STARTED }
        relayAndHost(activity)
        val main = CoroutineScope(Dispatchers.Main)
        val said = main.launch { AppNotices.sayOnReturn(context, "Immagine salvata") }
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("said before the app was in front", said.isCompleted)
        compose.runOnIdle { activity.registry.currentState = Lifecycle.State.RESUMED }
        compose.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(900)
        assertTrue(said.isCompleted)
        assertEquals("a toast with the app about to be in front", 0, ShadowToast.shownToastCount())
        assertEquals(1, shown("Immagine salvata"))
    }

    /** And if the app does not come back in front, it is the toast, a moment later. */
    @Test fun aResultFromThePickerWithTheAppBehindIsAToast() {
        val activity = Activity().apply { registry.currentState = Lifecycle.State.STARTED }
        relayAndHost(activity)
        CoroutineScope(Dispatchers.Main).launch { AppNotices.sayOnReturn(context, "Immagine salvata") }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, ShadowToast.shownToastCount())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(AppNotices.ReturnMillis + 100))
        assertEquals("Immagine salvata", ShadowToast.getTextOfLatestToast())
    }

    @Test fun switchingAccountWhileWaitingSuppressesTheOldNotice() {
        val activity = Activity().apply { registry.currentState = Lifecycle.State.STARTED }
        relayAndHost(activity)
        var current = true
        val said = CoroutineScope(Dispatchers.Main).launch {
            AppNotices.sayOnReturn(context, "Download ripristinati") { current }
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(said.isCompleted)
        current = false
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(AppNotices.ReturnMillis + 100))
        assertTrue(said.isCompleted)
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
