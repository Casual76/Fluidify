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
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.ui.airpods.host.AirPodsHostBinding
import dev.lelonio.square.ui.airpods.host.AirPodsHostQuick
import dev.lelonio.square.ui.airpods.host.rememberAirPodsHostBinding
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * P0.e (docs/piano-4.0/ricontrollo-14-12/PRESTAZIONI.md): opening a menu does not recompose the root.
 *
 * The harness is built like `SquareApp`: the menus' state is held in the body that stands for the root
 * ([RootMenus], the earbuds' host binding, the modal host's «something is open» flag behind a
 * [ReadGate]) and the menus are the real ones the app draws (the track and playlist menus, the earbuds'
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

    private val track = CatalogTrack(uri = "spotify:track:fixture", name = "Fixture song", artist = "Fixture artist")
    private val playlist = CatalogPlaylist("spotify:playlist:fixture", "Fixture playlist")
    private lateinit var menus: RootMenus
    private lateinit var airPods: AirPodsHostBinding

    @Before fun reset() = FluidifyTrace.resetCounts()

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
                    if (readsMenuInBody) Text("open: ${menus.track.value?.track?.name}")
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().glassBackdropSource(ground))
                        Column {
                            Text("Track", Modifier.testTag("open-track").clickable {
                                menus.openTrack(TrackMenuRequest(track, removable = false))
                            })
                            Text("Playlist", Modifier.testTag("open-playlist").clickable { menus.openPlaylist(playlist) })
                            ReadGate({ playerBack.value }) { enabled ->
                                RecompositionMark("gate")
                                Text(if (enabled) "player back on" else "player back off")
                            }
                        }
                        RootTrackMenu(
                            menus = menus,
                            resolveReleaseDate = { null },
                            onPlay = {}, onEnqueue = {}, onAddToPlaylist = {},
                            onOpenAlbum = { _, _ -> }, onOpenArtist = {},
                        )
                        RootPlaylistMenu(menus, pinned = { emptySet() }, onTogglePinned = {})
                        AirPodsHostQuick(airPods) {}
                        FluidGlassModalHost(modal, ground)
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun rootRuns() = FluidifyTrace.count(RootRecompositionName)

    @Test fun openingTheTrackMenuDoesNotRecomposeTheRoot() {
        root()
        assertEquals("the root composed once", 1, rootRuns())
        compose.onNodeWithTag("open-track").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Fixture song").onFirst().assertIsDisplayed()
        // The modal host's flag changed, and only its gate woke for it.
        compose.onNodeWithText("player back off").assertIsDisplayed()
        assertTrue("the gate ran again", FluidifyTrace.count("gate") >= 2)
        assertEquals("opening the track menu ran the root again", 1, rootRuns())
        // And closing it.
        compose.runOnIdle { menus.track.value = null }
        compose.waitForIdle()
        compose.onNodeWithText("player back on").assertIsDisplayed()
        assertEquals(1, rootRuns())
    }

    @Test fun openingThePlaylistMenuDoesNotRecomposeTheRoot() {
        root()
        compose.onNodeWithTag("open-playlist").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Fixture playlist").onFirst().assertIsDisplayed()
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

    @Test fun theOpeningIsTracedFromTheTap() {
        root()
        compose.onNodeWithTag("open-track").performClick()
        // Between the tap and the first frame the counts are kept for the log line.
        compose.waitForIdle()
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        assertEquals("no menu still waiting for its first frame", null, FluidifyTrace.sinceOpening(RootMenus.TRACK, "root"))
    }

    @Test fun rootThatReadsTheMenuIsCounted() {
        root(readsMenuInBody = true)
        compose.onNodeWithTag("open-track").performClick()
        compose.waitForIdle()
        assertTrue("the control must see the root run again (${rootRuns()})", rootRuns() >= 2)
    }
}
