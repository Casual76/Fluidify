package dev.lelonio.square.ui.library

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.ArtistRelease
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * L9 (Square f915b407, 658ba2b4): the full artist page draws what W1b already reads — latest
 * release, singles and EPs, artists like them, the biography, the monthly listeners — and L7/L8
 * on the album page: the "E" on a row and the day the record came out. Synthetic data only.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "w400dp-h2400dp-mdpi")
class L9ArtistPageUiTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var opened: SearchItem? = null

    private val artist = MainViewModel.PlaylistState(
        uri = "spotify:artist:x", name = "Artista", kind = MainViewModel.DetailKind.ARTIST,
        tracks = listOf(CatalogTrack("spotify:track:1", "Successo", "Artista", explicit = true)),
        singles = listOf(SearchItem("spotify:album:s", "Singolo", "EP • 2025", null)),
        latestRelease = ArtistRelease("spotify:album:new", "Disco nuovo", null, "ALBUM", "2026-11-20", 12),
        biography = "Una biografia lunga. ".repeat(40).trim(),
        monthlyListeners = 1_234_567,
        relatedArtists = listOf(SearchItem("spotify:artist:y", "Artista simile", "", null)),
    )

    private fun mount(state: MainViewModel.PlaylistState, fontScale: Float = 1f, dark: Boolean = false) {
        compose.setContent {
            SquareTheme(darkTheme = dark, amoled = false, systemBars = false) {
                val density = LocalDensity.current
                val backdrop = rememberGlassBackdrop()
                val modal = rememberFluidGlassModalHostState()
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale),
                    LocalGlassBackdrop provides backdrop,
                    LocalFluidGlassModalHostState provides modal,
                    LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        PlaylistScreen(
                            state = state, contentPadding = PaddingValues(0.dp), nowPlayingUri = null,
                            onBack = {}, onPlay = { _, _, _ -> }, onEnqueue = {},
                            shuffleOn = false, onToggleShuffle = {}, onAddToPlaylist = {}, onTrackMenu = {},
                            onOpenItem = { opened = it },
                        )
                        FluidGlassModalHost(modal, backdrop)
                    }
                }
            }
        }
    }

    private fun scrollTo(text: String) =
        compose.onNodeWithTag("playlist-track-list").performScrollToNode(hasText(text, substring = true))

    @Test fun theFullArtistPageShowsEverySection() {
        mount(artist)
        compose.onNodeWithText(context.getString(R.string.latest_release)).assertExists()
        compose.onNodeWithText("Disco nuovo").assertExists().performClick()
        compose.runOnIdle { assertEquals("spotify:album:new", opened?.uri) }
        compose.onNodeWithText("monthly listeners", substring = true).assertExists()
        scrollTo("Singolo"); compose.onNodeWithText("Singolo").assertIsDisplayed()
        scrollTo("Artista simile"); compose.onNodeWithText(context.getString(R.string.fans_also_like)).assertIsDisplayed()
        compose.onNodeWithText("Artista simile").performClick()
        compose.runOnIdle { assertEquals("spotify:artist:y", opened?.uri) }
        compose.onNodeWithTag("playlist-track-list").performScrollToNode(hasTestTag("artist-biography"))
        compose.onNodeWithText(context.getString(R.string.artist_about)).assertIsDisplayed()
    }

    @Test fun largeTextAndDarkThemeStillShowTheLatestRelease() {
        mount(artist, fontScale = 2f, dark = true)
        compose.onNodeWithText("Disco nuovo").assertExists()
        compose.onNodeWithTag("playlist-track-list").performScrollToNode(hasTestTag("artist-biography"))
    }

    @Test fun anArtistWithoutTheNewDataShowsNoEmptySections() {
        mount(artist.copy(latestRelease = null, biography = "", relatedArtists = emptyList()))
        compose.onNodeWithText(context.getString(R.string.latest_release)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.fans_also_like)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.artist_about)).assertDoesNotExist()
    }

    @Test fun anAlbumSaysItsDayAndMarksTheExplicitSong() {
        val album = MainViewModel.PlaylistState(
            uri = "spotify:album:a", name = "Album", kind = MainViewModel.DetailKind.ALBUM,
            tracks = listOf(CatalogTrack("spotify:track:1", "Brano", "Artista", explicit = true, releaseDate = "2019-03-08")),
        )
        mount(album)
        compose.onNodeWithText(releaseDateLabel("2019-03-08"), substring = true).assertExists()
        compose.onNodeWithContentDescription(context.getString(R.string.explicit_content)).assertExists()
    }
}
