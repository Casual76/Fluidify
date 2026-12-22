// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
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
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogPlaylist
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

/** The Library's long press, on every kind of tile of Home: it opened the menu there and nothing here. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// The real application: a playlist's cover asks it for the picture.
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "w440dp-h1000dp-mdpi")
class HomeLongPressTest {
    @get:Rule val compose = createComposeRule()
    private val done = mutableListOf<String>()
    private var opened = 0

    private fun menu(uri: String) = listOf(FluidContextAction("about $uri") { done += uri })

    private fun show() = compose.setContent {
        val ground = rememberGlassBackdrop()
        val modal = rememberFluidGlassModalHostState()
        SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
            CompositionLocalProvider(LocalGlassBackdrop provides ground, LocalFluidGlassModalHostState provides modal,
                LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                Box {
                    HomeScreen(
                        state = MainViewModel.UiState.Ready("Fixture", listOf(CatalogPlaylist(PLAYLIST, PLAYLIST))),
                        contentPadding = PaddingValues(0.dp), ground = ground, onLogIn = {}, onRetry = {},
                        onOpenPlaylist = { opened++ }, playlistOrder = emptyList(),
                        recent = listOf(CatalogTrack(TRACK, TRACK, "Band")),
                        onPlayRecent = { _, _ -> opened++ }, onPlayFeed = { _, _, _ -> opened++ },
                        onOpenItem = { opened++ }, onOpenSettings = {},
                        trackActions = { menu(it.uri) }, collectionActions = { menu(it.uri) },
                        feed = MainViewModel.FeedState(
                            topArtists = listOf(SearchItem(ARTIST, ARTIST, "", null)),
                            jumpBackIn = listOf(SearchItem(ALBUM, ALBUM, "Band", null)),
                            newReleases = listOf(SearchItem(RELEASE, RELEASE, "Band", null)),
                        ),
                    )
                    FluidGlassModalHost(modal, ground)
                }
            }
        }
    }

    @Test fun everyTileAnswersTheLongPressWithItsOwnMenu() {
        show()
        val all = listOf(ALBUM, PLAYLIST, RELEASE, ARTIST, TRACK)
        all.forEach { uri ->
            compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(uri))
            compose.onNodeWithText(uri).performTouchInput { longClick() }
            compose.onNodeWithText("about $uri").performClick()
            compose.waitForIdle()
        }
        compose.runOnIdle {
            assertEquals(all, done)
            assertEquals("a long press opened the page as well", 0, opened)
        }
    }

    private companion object {
        const val PLAYLIST = "spotify:playlist:p"
        const val ALBUM = "spotify:album:a"
        const val RELEASE = "spotify:album:new"
        const val ARTIST = "spotify:artist:r"
        const val TRACK = "spotify:track:t"
    }
}
