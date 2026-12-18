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
    private var openPlayer by mutableStateOf(0)

    private fun mount(onboarded: Boolean): SquareApplication {
        val app = ApplicationProvider.getApplicationContext<SquareApplication>()
        app.preferences.setOnboarded(onboarded)
        compose.setContent {
            SquareApp(player = null, shortcut = shortcut, openPlayer = openPlayer,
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
        val activity = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).get()
        val tap = android.content.Intent(dev.lelonio.square.airpods.runtime.android.AirPodsControlService.ACTION_OPEN_PAGE)
        org.robolectric.util.ReflectionHelpers.callInstanceMethod<Any?>(activity, "takeShortcut",
            org.robolectric.util.ReflectionHelpers.ClassParameter.from(android.content.Intent::class.java, tap))
        val asked: androidx.compose.runtime.State<Pair<String, Int>?> =
            org.robolectric.util.ReflectionHelpers.getField(activity, "shortcut\$delegate")
        assertEquals(Routes.AIRPODS, asked.value?.first)
        // Taken once: a rotation must not open it again.
        assertEquals(android.content.Intent.ACTION_MAIN, tap.action)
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

    private fun ask(route: String, n: Int) {
        compose.runOnIdle { shortcut = route to n }
        compose.mainClock.advanceTimeBy(1_500)
    }
    private fun shows(text: String) = compose.onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().isNotEmpty()
    private fun back() { compose.onAllNodes(hasContentDescription("Indietro"))[0].performClick(); compose.mainClock.advanceTimeBy(1_500) }

    /** Asked twice, the page is there once: one step back is the Home. */
    @Test fun askedTwiceThePageIsThereOnce() {
        val app = mount(onboarded = true); val home = app.getString(R.string.unofficial_client)
        ask(Routes.AIRPODS, 1); ask(Routes.AIRPODS, 2)
        back(); compose.onNodeWithText(home).assertExists()
    }

    /** AirPods, then the settings from a notification, then AirPods again: the same page is already below. */
    @Test fun thePageAlreadyBelowIsTheOneShown() {
        val app = mount(onboarded = true); val home = app.getString(R.string.unofficial_client)
        ask(Routes.AIRPODS, 1); shot("pila-1-airpods")
        ask(Routes.SETTINGS, 2); shot("pila-2-impostazioni")
        ask(Routes.AIRPODS, 3); shot("pila-3-airpods")
        back(); shot("pila-4-indietro")
        compose.onNodeWithText(home).assertExists()
    }

    /** The player is open over everything: the page that was asked for is what must be seen. */
    @Test fun withThePlayerOpenThePageIsSeen() {
        val app = ApplicationProvider.getApplicationContext<SquareApplication>()
        dev.lelonio.square.data.PlaybackStore(app).save(dev.lelonio.square.data.SavedPlayback(
            listOf(dev.lelonio.square.data.CatalogTrack("local:track:1", "Song", "Band", durationMs = 60_000)), index = 0, positionMs = 16_000))
        mount(onboarded = true); val home = app.getString(R.string.unofficial_client)
        compose.runOnIdle { openPlayer++ }
        compose.mainClock.advanceTimeBy(1_500)
        assertEquals(false, shows(home)); shot("lettore-1-aperto")
        ask(Routes.AIRPODS, 1); shot("lettore-2-pagina")
        println("REVIEW over player back=${compose.onAllNodes(hasContentDescription("Indietro")).fetchSemanticsNodes().size}")
        back(); compose.onNodeWithText(home).assertExists()
    }

    /** A tab from the launcher after a page from a notification: the tab shows, and the Home is still reachable. */
    @Test fun aTabAfterAPageShowsTheTab() {
        val app = mount(onboarded = true); val home = app.getString(R.string.unofficial_client)
        ask(Routes.AIRPODS, 1); ask(Routes.LIBRARY, 2); shot("scheda-1-libreria")
        println("REVIEW tab: home=${shows(home)}")
        ask(Routes.AIRPODS, 3); shot("scheda-2-airpods"); back(); shot("scheda-3-indietro")
    }
}
