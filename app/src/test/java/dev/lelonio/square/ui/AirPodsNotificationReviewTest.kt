package dev.lelonio.square.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What the tap on the AirPods notification leads to (review of d960cf80, docs/piano-4.0/revisioni/MORPH-AIRPODS8.md). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "it-w440dp-h900dp-mdpi",
    shadows = [SquareAppPlayerTest.NoStartup::class])
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class AirPodsNotificationReviewTest {
    @get:Rule val compose = createComposeRule()
    private var shortcut by mutableStateOf<Pair<String, Int>?>(null)

    private fun mount(onboarded: Boolean): SquareApplication {
        val app = ApplicationProvider.getApplicationContext<SquareApplication>()
        app.preferences.setOnboarded(onboarded)
        compose.setContent {
            SquareApp(player = null, shortcut = shortcut,
                openSpotifyLogin = { _, _ -> null }, onPlay = { _, _, _, _, _, _ -> },
                onEnqueue = {}, onEnqueueAll = {}, onEnqueueWrapped = { _, _ -> })
        }
        compose.mainClock.advanceTimeBy(500)
        return app
    }

    private fun shot(name: String) {
        java.io.File("build/morph-revisione").mkdirs()
        compose.onRoot().captureRoboImage("build/morph-revisione/$name.png")
    }

    /** The action the notification carries is the one the activity turns into the page. */
    @Test fun theNotificationsActionIsTheAirPodsPage() {
        assertEquals(Routes.AIRPODS, PlainPages[dev.lelonio.square.airpods.runtime.android.AirPodsControlService.ACTION_OPEN_PAGE])
    }

    /** Finding 1. The page was the whole stack: its own back arrow took the last page away and left nothing. */
    @Test fun theBackArrowOfThePageOpenedFromTheNotificationLeadsSomewhere() {
        val app = mount(onboarded = true)
        val home = app.getString(R.string.unofficial_client)
        compose.onNodeWithText(home).assertExists()
        compose.runOnIdle { shortcut = Routes.AIRPODS to 1 }
        compose.mainClock.advanceTimeBy(1_500)
        shot("notifica-pagina")
        assertEquals(0, compose.onAllNodes(androidx.compose.ui.test.hasText(home)).fetchSemanticsNodes().size)
        val back = compose.onAllNodes(hasContentDescription("Indietro"))
        println("REVIEW back buttons ${back.fetchSemanticsNodes().size}")
        back[0].performClick()
        compose.mainClock.advanceTimeBy(1_500)
        shot("notifica-dopo-indietro")
        compose.onNodeWithText(home).assertExists()
    }
}
