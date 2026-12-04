package dev.lelonio.square.ui.search

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.data.SearchResultKind
import dev.lelonio.square.data.SearchResults
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.requests.SearchRequestCoordinator
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * L10: the list asks for the next page of the kind under the chosen chip, and only that kind;
 * a kind that has ended asks nothing while another one still pages.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "w400dp-h900dp-mdpi")
class L10SearchPagingUiTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    private val results = SearchResults(
        tracks = (1..2).map { CatalogTrack("spotify:track:$it", "Brano $it", "Artista") },
        artists = (1..2).map { SearchItem("spotify:artist:$it", "Artista $it", "", null) },
    )

    private fun state(ended: Set<SearchResultKind>) = MainViewModel.SearchState(
        query = "q", results = results,
        paging = SearchRequestCoordinator.Snapshot(query = "q", results = results, pages = 1, exhaustedKinds = ended),
    )

    @Test fun onlyTheChosenKindPagesAndAnEndedKindAsksNothing() {
        val shown = mutableStateOf(state(setOf(SearchResultKind.TRACKS)))
        val asked = mutableListOf<SearchResultKind>()
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                val backdrop = rememberGlassBackdrop()
                val modal = rememberFluidGlassModalHostState()
                CompositionLocalProvider(
                    LocalGlassBackdrop provides backdrop,
                    LocalFluidGlassModalHostState provides modal,
                    LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        SearchScreen(
                            state = shown.value, webApi = MainViewModel.WebApiState(),
                            contentPadding = PaddingValues(0.dp), nowPlayingUri = null,
                            onClientIdChange = {}, onConnectWebApi = {}, onPlayTrack = { _, _ -> },
                            history = emptyList(), onClearHistory = {}, onEnqueue = {}, onTrackMenu = {},
                            onOpenContext = {}, onLoadMore = { asked += it },
                        )
                        FluidGlassModalHost(modal, backdrop)
                    }
                }
            }
        }
        // The combined page never pages.
        compose.waitForIdle()
        assertEquals(emptyList<SearchResultKind>(), asked)
        // The songs have ended: their chip asks nothing.
        compose.onAllNodesWithText(context.getString(R.string.tracks)).onFirst().performClick()
        compose.waitForIdle()
        assertEquals(emptyList<SearchResultKind>(), asked)
        // The artists have not: their chip asks for artists, once.
        compose.onAllNodesWithText(context.getString(R.string.artists)).onFirst().performClick()
        compose.waitForIdle()
        assertEquals(listOf(SearchResultKind.ARTISTS), asked)
    }
}
