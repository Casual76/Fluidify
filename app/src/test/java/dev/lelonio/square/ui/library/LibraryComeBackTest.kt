// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.library

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.page.FluidPageHostState
import dev.antigravity.fluidengine.ui.page.rememberFluidPageHostState
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.navigation.fluidifyComposable
import dev.lelonio.square.ui.theme.SquareTheme
import dev.lelonio.square.ui.theme.pageFloor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The library, an artist, one of their albums, and back twice: the host keeps two pages composed, and the library is the third. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "w400dp-h900dp-mdpi")
class LibraryComeBackTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    private lateinit var nav: NavHostController
    private lateinit var motion: FluidPageHostState
    private var composed = false

    /** Who is in, by the real authority; the page is told as the app tells it. */
    private val account = AccountLocalDataFixture()
    private val session = mutableStateOf<String?>(null)
    private fun signIn(id: String) { runBlocking { account.connect(id) }; hear() }
    private fun hear() { session.value = account.accounts.capture()?.binding?.lineage }

    private fun mount(grid: Boolean) {
        app.libraryView.grid = grid
        app.libraryView.order = "name"
        app.libraryView.descending = false
        compose.mainClock.autoAdvance = false
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                CompositionLocalProvider(LocalGlassBackdrop provides rememberGlassBackdrop(),
                    LocalFluidGlassModalHostState provides rememberFluidGlassModalHostState(),
                    LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                    nav = rememberNavController()
                    motion = rememberFluidPageHostState()
                    FluidNavHost(nav, startDestination = "library", state = motion, pageColor = pageFloor) {
                        fluidifyComposable("library") {
                            DisposableEffect(Unit) { composed = true; onDispose { composed = false } }
                            LibraryScreen(
                                MainViewModel.UiState.Ready("Synthetic", listOf(CatalogPlaylist("spotify:playlist:a", "Alba"))),
                                PaddingValues(top = 24.dp, bottom = 80.dp), rememberGlassBackdrop(),
                                onLogIn = {}, onRetry = {}, onOpenPlaylist = {}, playlistOrder = emptyList(),
                                artists = listOf(SearchItem("spotify:artist:a", "Marea", "", null),
                                    SearchItem("spotify:artist:b", "Aurora", "", null)),
                                pageMemory = viewModel<LibraryPageMemories>().of(session.value),
                            )
                        }
                        fluidifyComposable("artist") { Text("The artist") }
                        fluidifyComposable("album") { Text("The album") }
                    }
                }
            }
        }
        settle()
    }

    private fun frame() { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
    private fun settle() {
        repeat(3) { frame() }
        repeat(180) {
            frame()
            if (compose.runOnIdle { !motion.isMoving }) {
                repeat(20) { frame() }
                if (compose.runOnIdle { !motion.isMoving }) return
            }
        }
        fail("Fluid transition did not settle")
    }

    private fun field() = compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("wf_i09_library_search")))
    private fun tile(name: String) = compose.onNode(hasText(name) and !hasAnyAncestor(hasTestTag("wf_i09_library_search")))

    /** «Artists», «mar» in the search, and two pages over it. */
    private fun leaveItUnderTwoPages(grid: Boolean) {
        signIn("a")
        mount(grid)
        // The chip, and not the shelf of the same name under «All».
        compose.onNode(hasText(app.getString(R.string.artists)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        settle()
        field().performTextInput("mar")
        settle()
        tile("Marea").assertExists()
        tile("Aurora").assertDoesNotExist()

        compose.runOnIdle { nav.navigate("artist") }; settle()
        compose.runOnIdle { nav.navigate("album") }; settle()
        compose.runOnIdle { assertFalse("the case is that of a library no longer composed", composed) }
    }

    private fun comeBack() {
        compose.runOnIdle { nav.popBackStack() }; settle()
        compose.runOnIdle { nav.popBackStack() }; settle()
        compose.runOnIdle { assertTrue(composed) }
    }

    private fun isAsItWas() {
        field().assert(hasText("mar"))
        tile("Marea").assertExists()
        tile("Aurora").assertDoesNotExist()
        // Not «All», which has the playlists: emptied, the search leaves the artists.
        field().performTextClearance()
        settle()
        tile("Aurora").assertExists()
        tile("Alba").assertDoesNotExist()
    }

    @Test fun theListComesBackWithItsFilterAndItsSearch() { leaveItUnderTwoPages(grid = false); comeBack(); isAsItWas() }
    @Test fun theGridToo() { leaveItUnderTwoPages(grid = true); comeBack(); isAsItWas() }

    /** Out from the settings, and somebody else in, with the library covered all the while. */
    @Test fun somebodyElseFindsNothingOfWhoWasInBefore() {
        leaveItUnderTwoPages(grid = false)
        compose.runOnIdle { account.logout(); hear(); signIn("b") }
        settle()
        comeBack()
        compose.onAllNodes(hasText("mar")).fetchSemanticsNodes().let { assertTrue("the words of the other", it.isEmpty()) }
        // «All», with its playlists and every artist.
        tile("Alba").assertExists()
        tile("Aurora").assertExists()
    }

    /** With nobody seen in between either: it is compared by who, and not by whether there is somebody. */
    @Test fun norWhenTheOtherComesInAtOnce() {
        leaveItUnderTwoPages(grid = false)
        compose.runOnIdle { signIn("b") }
        settle()
        comeBack()
        tile("Alba").assertExists()
    }

    /** The network going and coming back is the same person, who finds what they had left. */
    @Test fun theNetworkGoingAndComingBackChangesNothing() {
        leaveItUnderTwoPages(grid = false)
        compose.runOnIdle { account.nativeReady = false; hear() }
        settle()
        compose.runOnIdle {
            account.nativeReady = true
            runBlocking { check(account.accounts.verifyNativeAccount()) }
            hear()
        }
        settle()
        comeBack()
        isAsItWas()
    }
}
