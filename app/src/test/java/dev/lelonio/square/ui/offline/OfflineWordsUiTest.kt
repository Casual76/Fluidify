// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.offline

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.playback.OfflineMode
import dev.lelonio.square.playback.OfflineMode.Reason
import dev.lelonio.square.ui.MainViewModel.FeedState
import dev.lelonio.square.ui.MainViewModel.UiState
import dev.lelonio.square.ui.SquareAppPlayerTest
import dev.lelonio.square.ui.components.OfflineNotice
import dev.lelonio.square.ui.components.PagesLine
import dev.lelonio.square.ui.components.pagesLine
import dev.lelonio.square.ui.components.rememberPagesLine
import dev.lelonio.square.ui.home.HomeScreen
import dev.lelonio.square.ui.library.LibraryScreen
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What Home and the Library say of the network, what they offer, and that saying it moves nothing. The real pages. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "it-rIT-w400dp-h800dp-mdpi",
    shadows = [SquareAppPlayerTest.NoStartup::class])
class OfflineWordsUiTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    private val rows = (1..40).map { CatalogPlaylist("spotify:playlist:$it", "Lista $it") }
    private val live = UiState.Ready("Alba", rows)
    private var state by mutableStateOf<UiState>(live)
    private var reason by mutableStateOf<Reason?>(null)
    private var network by mutableStateOf(true)
    private val done = mutableListOf<String>()

    private fun text(id: Int) = app.getString(id)
    private fun assertThere(id: Int) = compose.onNodeWithText(text(id), useUnmergedTree = true).assertIsDisplayed()
    private fun assertNotThere(id: Int) = compose.onNodeWithText(text(id), useUnmergedTree = true).assertDoesNotExist()

    private fun show(library: Boolean, signedIn: Boolean = true) {
        app.libraryView.grid = false
        compose.setContent {
            val ground = rememberGlassBackdrop()
            val line = rememberPagesLine(state, reason, network)
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                CompositionLocalProvider(LocalGlassBackdrop provides ground, LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                    if (library) LibraryScreen(state = state, signedIn = signedIn, contentPadding = PaddingValues(0.dp), ground = ground,
                        onLogIn = { done += "log in" }, onRetry = { done += "retry" }, onOpenPlaylist = {}, playlistOrder = emptyList(),
                        networkLine = line, onLeaveOffline = { done += "online" }, network = network)
                    else HomeScreen(state = state, signedIn = signedIn, contentPadding = PaddingValues(0.dp), ground = ground,
                        onLogIn = { done += "log in" }, onRetry = { done += "retry" }, onOpenPlaylist = {}, playlistOrder = emptyList(),
                        recent = emptyList(), onPlayRecent = { _, _ -> }, onPlayFeed = { _, _, _ -> }, feed = FeedState(),
                        onOpenItem = {}, onOpenSettings = {}, networkLine = line, onLeaveOffline = { done += "online" }, network = network)
                }
            }
        }
        compose.waitForIdle()
    }

    @Test fun oneLineForEachReasonAndNoneWhenAllIsWell() {
        val stale = live.copy(stale = true)
        val downloads = live.copy(offline = true)
        assertNull(pagesLine(live))
        assertEquals("no network at all, whatever the engine believes", PagesLine.LAST_SEEN, pagesLine(live, network = false))
        assertEquals(PagesLine.LAST_SEEN, pagesLine(live, Reason.SLOW, network = false))
        assertEquals(PagesLine.LAST_SEEN, pagesLine(stale, Reason.NO_SESSION, network = false))
        assertEquals("a network, and nobody at the other end", PagesLine.SILENT, pagesLine(stale, Reason.NO_SESSION))
        assertEquals(PagesLine.SLOW, pagesLine(stale, Reason.SLOW))
        assertEquals(PagesLine.DOWNLOADS, pagesLine(downloads, Reason.NO_SESSION, network = false))
        for (page in listOf(live, stale, downloads)) for (up in listOf(true, false)) {
            assertEquals("chosen by hand, whatever else", PagesLine.MANUAL, pagesLine(page, Reason.MANUAL, up))
        }
        for (page in listOf(UiState.Loading, UiState.Connecting, UiState.LoggedOut, UiState.Failed("no"))) {
            assertNull("those pages say it themselves", pagesLine(page, Reason.NO_SESSION, network = false))
        }
    }

    /** As the model does it: all together, and seen by the page at its next frame. */
    private fun without(noNetwork: Boolean) = compose.runOnUiThread {
        Snapshot.withMutableSnapshot {
            network = !noNetwork
            state = live.copy(stale = noNetwork)
            reason = Reason.NO_SESSION.takeIf { noNetwork }
        }
        Snapshot.sendApplyNotifications()
    }

    private fun goes() = without(true)
    private fun comes() = without(false)

    private fun aDoorwaySaysNothing(library: Boolean) {
        show(library)
        compose.mainClock.autoAdvance = false
        goes()
        compose.mainClock.advanceTimeBy(1_000)
        assertNotThere(R.string.senza_rete_ultima)
        comes()
        compose.mainClock.advanceTimeBy(5_000)
        assertNotThere(R.string.senza_rete_ultima)
        goes()
        compose.mainClock.advanceTimeBy(4_000)
        assertThere(R.string.senza_rete_ultima)
        assertNotThere(R.string.retry)
        comes()
        compose.mainClock.advanceTimeBy(3_000)
        assertNotThere(R.string.senza_rete_ultima)
    }
    @Test fun homeSaysItAfterAMomentAndTakesItBack() = aDoorwaySaysNothing(library = false)
    @Test fun theLibraryToo() = aDoorwaySaysNothing(library = true)

    /** Android's word comes back first, and the engine's session seconds later: that is not Spotify being silent. */
    private fun theNetworkComesBackAndNothingIsSaidOfSpotify(library: Boolean) {
        show(library)
        compose.mainClock.autoAdvance = false
        goes()
        compose.mainClock.advanceTimeBy(4_000)
        assertThere(R.string.senza_rete_ultima)
        fun androidOnly() = compose.runOnUiThread { Snapshot.withMutableSnapshot { network = true }; Snapshot.sendApplyNotifications() }
        androidOnly()
        compose.mainClock.advanceTimeBy(1_000)
        assertNotThere(R.string.senza_rete_ultima)
        assertNotThere(R.string.senza_rete_non_risponde)
        compose.mainClock.advanceTimeBy(5_000)
        assertNotThere(R.string.senza_rete_non_risponde)
        comes()
        compose.mainClock.advanceTimeBy(10_000)
        assertNotThere(R.string.senza_rete_non_risponde)
        // And if it really is silent, it is said then.
        goes()
        compose.mainClock.advanceTimeBy(4_000)
        androidOnly()
        compose.mainClock.advanceTimeBy(7_500)
        assertNotThere(R.string.senza_rete_non_risponde)
        compose.mainClock.advanceTimeBy(1_500)
        assertThere(R.string.senza_rete_non_risponde)
    }
    @Test fun homeDoesNotBlameSpotifyWhenTheNetworkComesBack() = theNetworkComesBackAndNothingIsSaidOfSpotify(library = false)
    @Test fun norDoesTheLibrary() = theNetworkComesBackAndNothingIsSaidOfSpotify(library = true)

    /** The page of a playlist says what the Library says, when it says it. */
    @Test fun anOpenPlaylistSaysTheSame() {
        var kept by mutableStateOf(true)
        var incomplete by mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(LocalGlassBackdrop provides rememberGlassBackdrop(), LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                    OfflineNotice(network = network, kept = kept, incomplete = incomplete, onTurnOff = { done += "online" }, onRetry = { done += "retry" })
                }
            }
        }
        compose.mainClock.autoAdvance = false
        fun now(up: Boolean, why: Reason?, songs: Boolean = true, half: Boolean = false) {
            compose.runOnUiThread {
                Snapshot.withMutableSnapshot { network = up; kept = songs; incomplete = half }
                OfflineMode.setManual(why == Reason.MANUAL); OfflineMode.setNoSession(why == Reason.NO_SESSION); OfflineMode.setSlow(why == Reason.SLOW)
                Snapshot.sendApplyNotifications()
            }
            compose.mainClock.advanceTimeBy(1_000)
        }
        try {
            now(up = false, why = Reason.NO_SESSION)
            assertNotThere(R.string.senza_rete_ultima)
            compose.mainClock.advanceTimeBy(2_000)
            assertThere(R.string.senza_rete_ultima)
            now(up = true, why = Reason.NO_SESSION)
            assertNotThere(R.string.senza_rete_ultima)
            assertNotThere(R.string.senza_rete_non_risponde)
            compose.mainClock.advanceTimeBy(8_000)
            assertThere(R.string.senza_rete_non_risponde)
            compose.onNodeWithText(text(R.string.retry), useUnmergedTree = true).performClick()
            now(up = false, why = Reason.NO_SESSION, half = true)
            assertThere(R.string.senza_rete_incompleto)
            // The engine has not noticed yet, and Android has.
            now(up = false, why = null)
            compose.mainClock.advanceTimeBy(2_000)
            assertThere(R.string.senza_rete_ultima)
            now(up = false, why = Reason.NO_SESSION, songs = false)
            compose.mainClock.advanceTimeBy(9_000)
            assertNotThere(R.string.senza_rete_ultima)
            now(up = true, why = Reason.MANUAL)
            assertThere(R.string.offline_banner_manual)
            compose.onNodeWithText(text(R.string.senza_rete_torna_online), useUnmergedTree = true).performClick()
            compose.runOnUiThread { assertEquals(listOf("retry", "online"), done) }
        } finally { now(up = true, why = null) }
    }

    /** «In attesa della rete» is the music's, and the music may be playing from the phone. */
    @Test fun thePagesNeverSpeakForTheMusic() {
        val music = dev.lelonio.square.playback.NetworkWait.Line.entries.map { app.getString(it.words) }
        for (line in PagesLine.entries) assertEquals(line.name, emptyList<String>(), music.filter { it in app.getString(line.words) })
        assertEquals(emptyList<String>(), music.filter { it in text(R.string.senza_rete_prima_volta) })
    }

    private fun byHand(library: Boolean) {
        reason = Reason.MANUAL
        state = live.copy(stale = true)
        show(library)
        assertThere(R.string.offline_banner_manual)
        compose.onNodeWithText(text(R.string.senza_rete_torna_online), useUnmergedTree = true).performClick()
        compose.runOnIdle { assertEquals(listOf("online"), done) }
    }
    @Test fun offlineByHandSaysWhoseChoiceItWasAndHowToUndoIt() = byHand(library = false)
    @Test fun andSoDoesTheLibrary() = byHand(library = true)

    /** The search, and the place in the list, are the page's own: nothing the network does may take them. */
    @Test fun theSearchAndThePlaceInTheLibraryStay() {
        show(library = true)
        val list = compose.onAllNodes(hasScrollToNodeAction()).onFirst()
        list.performScrollToNode(hasText("Lista 30"))
        compose.onNodeWithText("Lista 30").assertIsDisplayed()
        for (next in listOf(live.copy(stale = true), live, live.copy(stale = true), live.copy(playlists = rows.map { it.copy() }))) {
            network = !next.stale; reason = Reason.NO_SESSION.takeIf { next.stale }; state = next
            compose.mainClock.advanceTimeBy(6_000)
            compose.waitForIdle()
            compose.onNodeWithText("Lista 30").assertIsDisplayed()
        }
    }

    private fun out(library: Boolean) {
        state = UiState.LoggedOut
        show(library, signedIn = false)
        assertNotThere(R.string.senza_rete_accesso)
        network = false
        compose.waitForIdle()
        assertThere(R.string.senza_rete_accesso)
        assertThere(R.string.log_in_with_spotify)
        assertNotThere(R.string.retry)
    }
    @Test fun signedOutWithNoNetworkItSaysThatOneIsNeeded() = out(library = false)
    @Test fun andTheLibraryToo() = out(library = true)

    private fun nothingYet(library: Boolean) {
        state = UiState.Failed(text(R.string.senza_rete_prima_volta))
        show(library)
        assertThere(R.string.senza_rete_prima_volta)
        assertThere(R.string.retry)
        assertNotThere(R.string.log_in_with_spotify)
        // By hand, trying again would do nothing: the switch is the way.
        state = UiState.Failed(text(R.string.offline_banner_manual), leaveOffline = true)
        compose.waitForIdle()
        assertNotThere(R.string.retry)
        compose.onNodeWithText(text(R.string.senza_rete_torna_online), useUnmergedTree = true).performClick()
        compose.runOnIdle { assertEquals(listOf("online"), done) }
    }
    @Test fun inWithNothingToShowItIsSaidWithTheRightWayOut() = nothingYet(library = false)
    @Test fun theLibraryWithNothingToShow() = nothingYet(library = true)
}
