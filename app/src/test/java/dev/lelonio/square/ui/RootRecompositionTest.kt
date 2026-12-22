package dev.lelonio.square.ui

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.ui.airpods.host.AirPodsHostBinding
import dev.lelonio.square.ui.airpods.host.AirPodsHostQuick
import dev.lelonio.square.ui.airpods.host.rememberAirPodsHostBinding
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowTrace

/**
 * P0.e (docs/piano-4.0/ricontrollo-14-12/PRESTAZIONI.md): opening a menu does not recompose the root.
 *
 * The harness is built like `SquareApp`: the menus' state is held in the body that stands for the root
 * ([RootMenus], the earbuds' host binding, the modal host's «something is open» flag behind a
 * [ReadGate]) and the menus are the real ones the app draws (the alert that deletes a playlist, the earbuds'
 * quick pane on the real `rememberAirPodsHostBinding`). The body carries the same counter as the app's
 * root ([RecompositionMark]); every test opens something and asserts the body ran once, at the start.
 *
 * [rootThatReadsTheMenuIsCounted] is the control: the same harness with the old pattern (the body reads
 * the open menu) must count a second run, or the counter would be proving nothing.
 *
 * Not the whole `SquareApp`: no test in the app composes it (it needs a live view model, the playback
 * service and the account), and the counts on the phone are in the dev build's log (FluidifyTrace).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w420dp-h900dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RootRecompositionTest {
    @get:Rule val compose = createComposeRule()

    private val playlist = CatalogPlaylist("spotify:playlist:fixture", "Fixture playlist")
    private lateinit var menus: RootMenus
    private lateinit var airPods: AirPodsHostBinding
    private var deleted = 0

    @Before fun reset() {
        FluidifyTrace.resetCounts()
        ShadowTrace.reset()
    }

    @After fun noTrace() {
        ShadowTrace.setEnabled(false)
        ShadowTrace.reset()
    }

    private fun root(readsMenuInBody: Boolean = false) {
        compose.setContent {
            val modal = rememberFluidGlassModalHostState()
            val ground = rememberGlassBackdrop()
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                CompositionLocalProvider(
                    LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
                    LocalGlassBackdrop provides ground,
                    LocalFluidGlassModalHostState provides modal,
                ) {
                    // The body standing for the root: everything below is read where SquareApp reads it.
                    RecompositionMark(RootRecompositionName)
                    menus = remember { RootMenus() }
                    airPods = rememberAirPodsHostBinding(notices = null)
                    val playerBack = remember { derivedStateOf { !modal.isPresenting } }
                    if (readsMenuInBody) Text("open: ${menus.deleting.value?.name}")
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().glassBackdropSource(ground))
                        Column {
                            Text("Open", Modifier.testTag("open-delete").clickable { menus.askDelete(playlist) })
                            ReadGate({ playerBack.value }) { enabled ->
                                RecompositionMark("gate")
                                Text(if (enabled) "player back on" else "player back off")
                            }
                        }
                        DeletePlaylistAlert(menus, onDelete = { deleted++ })
                        AirPodsHostQuick(airPods) {}
                        FluidGlassModalHost(modal, ground)
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** The alert's own words about one playlist, and the button that says yes. */
    private fun question(name: String = "Fixture playlist") =
        compose.onAllNodesWithText(label(dev.lelonio.square.R.string.delete_playlist_message, name))
    private fun deleteButton() = compose.onAllNodesWithText(label(dev.lelonio.square.R.string.delete)).onFirst()

    private fun rootRuns() = FluidifyTrace.count(RootRecompositionName)

    @Test fun openingAnAlertDoesNotRecomposeTheRoot() {
        root()
        assertEquals("the root composed once", 1, rootRuns())
        compose.onNodeWithTag("open-delete").performClick()
        compose.waitForIdle()
        question().onFirst().assertIsDisplayed()
        // The modal host's flag changed, and only its gate woke for it.
        compose.onNodeWithText("player back off").assertIsDisplayed()
        assertTrue("the gate ran again", FluidifyTrace.count("gate") >= 2)
        assertEquals("opening the alert ran the root again", 1, rootRuns())
        // And closing it.
        compose.runOnIdle { menus.deleting.value = null }
        compose.waitForIdle()
        compose.onNodeWithText("player back on").assertIsDisplayed()
        assertEquals(1, rootRuns())
    }

    @Test fun openingTheEarbudsQuickPaneDoesNotRecomposeTheRoot() {
        root()
        val quickBefore = FluidifyTrace.count("airpods-quick")
        compose.runOnIdle { airPods.binding.openQuick() }
        compose.waitForIdle()
        compose.onNodeWithTag("airpods-all-settings").assertIsDisplayed()
        assertTrue("the pane's own scope read the flag", FluidifyTrace.count("airpods-quick") > quickBefore)
        assertEquals("opening the earbuds' pane ran the root again", 1, rootRuns())
        compose.runOnIdle { airPods.dismissQuick() }
        compose.waitForIdle()
        assertEquals(1, rootRuns())
    }

    @Test fun theEarbudsBindingIsOneObjectForTheLifeOfTheHost() {
        root()
        val first = airPods
        compose.runOnIdle { first.binding.openQuick() }
        compose.waitForIdle()
        compose.runOnIdle { first.dismissQuick() }
        compose.waitForIdle()
        assertTrue("a new binding would make Home, the player and the capsule recompose", first === airPods)
    }

    /**
     * The trace really starts at the tap, and ends only once the host has drawn the menu (revisione: it
     * closed at the start of the host's frame, before anything of the menu was composed or drawn, and the
     * old test looked only at the end, where «nothing open» is also what a trace that never started says).
     */
    @Test fun theOpeningIsTracedFromTheTapToTheMenusFirstDrawnFrame() {
        ShadowTrace.setEnabled(true)
        root()
        val section = FluidifyTrace.sectionName(RootMenus.DELETE)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("open-delete").performClick()
        // Before any frame: the section is open and the counts of what wakes are kept.
        assertNotNull("the section did not start at the tap", FluidifyTrace.sinceOpening(RootMenus.DELETE, "root"))
        assertTrue("no section in the trace", ShadowTrace.getCurrentAsyncSections().any { it.sectionName == section })
        // Frame by frame, up to the one in which the host composes the menu: not drawn yet, still open.
        var frames = 0
        while (question().fetchSemanticsNodes().isEmpty()) {
            compose.mainClock.advanceTimeByFrame()
            assertTrue("the menu never came", ++frames < 20)
        }
        assertTrue("closed before the host's frame was drawn", FluidifyTrace.isOpen(RootMenus.DELETE))
        // And closed once that frame has been drawn.
        repeat(3) { if (FluidifyTrace.isOpen(RootMenus.DELETE)) compose.mainClock.advanceTimeByFrame() }
        compose.mainClock.autoAdvance = true
        assertFalse("still open after the menu's first frame", FluidifyTrace.isOpen(RootMenus.DELETE))
        assertEquals(null, FluidifyTrace.sinceOpening(RootMenus.DELETE, "root"))
        assertTrue(ShadowTrace.getCurrentAsyncSections().none { it.sectionName == section })
        assertEquals(1, ShadowTrace.getPreviousAsyncSections().count { it.sectionName == section })
    }

    /** A menu opened again while it is on screen (another track over the first) is an opening of its own. */
    @Test fun aSecondOpeningOfAMenuAlreadyOnScreenIsClosedToo() {
        ShadowTrace.setEnabled(true)
        root()
        val section = FluidifyTrace.sectionName(RootMenus.DELETE)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("open-delete").performClick()
        framesUntilClosed(RootMenus.DELETE)
        val other = CatalogPlaylist("spotify:playlist:other", "Other playlist")
        compose.runOnIdle { menus.askDelete(other) }
        assertTrue(FluidifyTrace.isOpen(RootMenus.DELETE))
        framesUntilClosed(RootMenus.DELETE)
        compose.mainClock.autoAdvance = true
        question("Other playlist").onFirst().assertIsDisplayed()
        assertTrue("the second opening was left open", ShadowTrace.getCurrentAsyncSections().none { it.sectionName == section })
        assertEquals(2, ShadowTrace.getPreviousAsyncSections().count { it.sectionName == section })
    }

    /**
     * Frame by frame (the clock held), until the section of [menu] is closed; a bound, not a wait. After each
     * frame the test lets what that frame started run (effects launched, layout), without moving the clock.
     */
    private fun framesUntilClosed(menu: String) {
        var frames = 0
        compose.waitForIdle()
        while (FluidifyTrace.isOpen(menu)) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            assertTrue("the section of $menu never closed", ++frames < 30)
        }
    }

    /** A row of a menu on its way out does nothing: the first tap closed it (revisione, medio). */
    @Test fun aMenuOnItsWayOutIgnoresTheSecondTap() {
        root()
        compose.onNodeWithTag("open-delete").performClick()
        compose.waitForIdle()
        val delete = deleteButton()
        compose.mainClock.autoAdvance = false
        delete.performClick()
        // The pane is still there, sliding out: a second tap on the same row.
        delete.performClick()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals("deleted twice", 1, deleted)
    }

    private fun label(id: Int, vararg args: Any) =
        androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>().getString(id, *args)

    /**
     * The same playlist's alert opened a second time (ricontrollo, grave). The app makes a new request for every
     * opening, equal to the one before but not the same object; the engine's portal keeps the item it had when
     * the new one is equal, so the rows were handed the old request while the state held the new one, and a
     * check by identity made every row of the reopened menu do nothing. Each action must run, and close it.
     */
    @Test fun theSameAlertOpenedAgainStillActs() {
        root()
        val first = playlist.copy()
        compose.runOnIdle { menus.askDelete(first) }
        compose.waitForIdle()
        deleteButton().performClick()
        compose.waitForIdle()
        assertEquals(1, deleted)
        assertEquals("the first tap closes the menu", null, menus.deleting.value)
        // Gone from the screen, then opened again on the same track: equal, and a new object.
        val second = playlist.copy()
        assertTrue(second == first && second !== first)
        compose.runOnIdle { menus.askDelete(second) }
        compose.waitForIdle()
        deleteButton().performClick()
        compose.waitForIdle()
        assertEquals("the reopened menu's row did nothing", 2, deleted)
        assertEquals("the reopened menu did not close", null, menus.deleting.value)
    }

    /** And the double tap stays stopped on the reopened menu too: the second tap is on a menu on its way out. */
    @Test fun theReopenedMenuStillIgnoresTheSecondTap() {
        root()
        compose.runOnIdle { menus.askDelete(playlist.copy()) }
        compose.waitForIdle()
        deleteButton().performClick()
        compose.waitForIdle()
        compose.runOnIdle { menus.askDelete(playlist.copy()) }
        compose.waitForIdle()
        val delete = deleteButton()
        compose.mainClock.autoAdvance = false
        delete.performClick()
        delete.performClick()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals("once for each opening, not twice for the second", 2, deleted)
    }

    @Test fun rootThatReadsTheMenuIsCounted() {
        root(readsMenuInBody = true)
        compose.onNodeWithTag("open-delete").performClick()
        compose.waitForIdle()
        assertTrue("the control must see the root run again (${rootRuns()})", rootRuns() >= 2)
    }
}
