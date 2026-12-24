// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.offline

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogArtist
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.SearchHistoryEntry
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.data.SearchResults
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.components.trackContextActions
import dev.lelonio.square.ui.search.SearchScreen
import dev.lelonio.square.ui.theme.SquareTheme
import dev.lelonio.square.captureForPixels
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The menu of a song with nobody to ask: what needs Spotify is there, spent, and says why when it is touched, once, by
 * the entry; to TalkBack each says it. With letters twice as big too.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "it-rIT-w360dp-h800dp-xhdpi")
class SpentEntriesUiTest {
    @get:Rule val compose = createComposeRule()
    private val song = CatalogTrack("spotify:track:fixture", "Canzone", "Aurora Viola",
        artists = listOf(CatalogArtist("Aurora Viola", "spotify:artist:fixture")))
    private val done = mutableListOf<String>()
    private fun word(id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun actions(track: CatalogTrack, why: String?) = trackContextActions(
        track = track, word = { id, name -> if (name == null) word(id) else word(id, name) }, kept = false,
        onPlay = { done += "play" }, onQueue = { done += "queue" }, onAddToPlaylist = { done += "add" },
        onOpen = { it: CatalogPlaylist -> done += "open ${it.uri}" }, onFindAlbum = {},
        onDownload = { done += "download" }, onShare = {}, onCopyLink = {}, onRemove = { done += "remove" }, without = why)

    private fun spent(why: Int, scale: Float, name: String) {
        RuntimeEnvironment.setFontScale(scale)
        compose.setContent {
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                val backdrop = rememberGlassBackdrop()
                val modal = rememberFluidGlassModalHostState()
                CompositionLocalProvider(LocalGlassBackdrop provides backdrop, LocalFluidGlassModalHostState provides modal,
                    LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                    Box {
                        SearchScreen(state = MainViewModel.SearchState(query = "C", results = SearchResults(tracks = listOf(song))),
                            webApi = MainViewModel.WebApiState(), contentPadding = PaddingValues(0.dp), nowPlayingUri = null,
                            onClientIdChange = {}, onConnectWebApi = {}, onPlayTrack = { _, _ -> },
                            history = emptyList(), onClearHistory = {}, onEnqueue = {},
                            trackActions = { actions(it, word(why)) }, historyTrackActions = { emptyList() },
                            itemActions = { emptyList<FluidContextAction>() }, onOpenContext = {})
                        FluidGlassModalHost(modal, backdrop)
                    }
                }
            }
        }
        compose.onNodeWithText(song.name).performTouchInput { longClick() }
        compose.onNodeWithText(word(why)).assertDoesNotExist()
        for (entry in listOf(R.string.remove_from_playlist, R.string.download, R.string.add_to_playlist)) {
            // Only with big letters is the menu longer than the screen.
            if (scale > 1f) compose.onNodeWithText(word(entry)).performScrollTo()
            compose.onNodeWithText(word(entry)).assertIsNotEnabled().performTouchInput { click() }
            compose.waitForIdle()
            compose.onNodeWithText(word(why), useUnmergedTree = true).assertIsDisplayed()
        }
        compose.onAllNodes(isRoot()).onLast().captureForPixels("build/senza-rete/menu-$name.png")
        compose.runOnIdle { assertEquals(emptyList<String>(), done) }
    }

    @Test fun noNetwork() = spent(R.string.senza_rete_azione, 1f, "rete-100")
    @Test fun noNetworkTwiceAsBig() = spent(R.string.senza_rete_azione, 2f, "rete-200")
    @Test fun byHandTwiceAsBig() = spent(R.string.offline_banner_manual, 2f, "a-mano-200")
    @Test fun spotifySilentTwiceAsBig() = spent(R.string.cannot_connect, 2f, "spotify-200")
}
