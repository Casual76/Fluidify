package dev.lelonio.square.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * C14 (Square 2993ad55): Spotify can list the same playlist, album or artist twice, and the
 * library keys every row on its address. Before the fix the lazy list threw as it laid out.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "w400dp-h2000dp-mdpi")
class C14LibraryDuplicatesTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()

    private val twice = CatalogPlaylist("spotify:playlist:twice", "Doppia")
    private val other = CatalogPlaylist("spotify:playlist:other", "Altra")
    private val album = CatalogPlaylist("spotify:album:a", "Album doppio")
    private val artist = SearchItem("spotify:artist:x", "Artista doppio", "", null)

    @Test fun rowsOnceKeepsTheFirstCopyAndTheOrder() {
        val renamed = twice.copy(name = "Doppia (seconda copia)")
        assertEquals(listOf(twice, other), listOf(twice, other, renamed).libraryRowsOnce())
        assertEquals("pl_spotify:playlist:twice", libraryRowKey(twice))
    }

    @Composable private fun Host(content: @Composable () -> Unit) {
        SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
            val backdrop = rememberGlassBackdrop()
            val modal = rememberFluidGlassModalHostState()
            CompositionLocalProvider(
                LocalGlassBackdrop provides backdrop,
                LocalFluidGlassModalHostState provides modal,
                LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
            ) {
                Box(Modifier.fillMaxSize()) { content(); FluidGlassModalHost(modal, backdrop) }
            }
        }
    }

    private fun duplicatedLibraryDraws(grid: Boolean) {
        app.libraryView.grid = grid
        app.libraryView.order = "name"
        app.libraryView.descending = false
        compose.setContent {
            Host {
                LibraryScreen(
                    MainViewModel.UiState.Ready("Synthetic", listOf(twice, other, twice)),
                    PaddingValues(top = 24.dp, bottom = 80.dp), rememberGlassBackdrop(),
                    onLogIn = {}, onRetry = {}, onLogOut = {}, onOpenPlaylist = {},
                    playlistOrder = emptyList(),
                    artists = listOf(artist, artist),
                    albums = listOf(album, album),
                )
            }
        }
        compose.onAllNodesWithText("Doppia").assertCountEquals(1)
        compose.onAllNodesWithText("Album doppio").assertCountEquals(1)
        compose.onAllNodesWithText("Artista doppio").assertCountEquals(1)
    }

    @Test fun gridWithDuplicatesDraws() = duplicatedLibraryDraws(grid = true)
    @Test fun listWithDuplicatesDraws() = duplicatedLibraryDraws(grid = false)
}
