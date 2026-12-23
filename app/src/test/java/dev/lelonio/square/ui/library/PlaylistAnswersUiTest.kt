// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasContentDescription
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
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.SquareAppPlayerTest
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// The real application: a page's cover asks it for the picture.
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "w400dp-h900dp-mdpi",
    shadows = [SquareAppPlayerTest.NoStartup::class])
class PlaylistAnswersUiTest {
    @get:Rule val compose = createComposeRule()
    private var played = 0
    private val held = mutableListOf<String>()

    private fun mount(state: MainViewModel.PlaylistState, offline: Boolean) = mount(mutableStateOf(state), offline)

    private fun mount(shown: State<MainViewModel.PlaylistState>, offline: Boolean) = compose.setContent {
        val state = shown.value
        val backdrop = rememberGlassBackdrop()
        val modal = rememberFluidGlassModalHostState()
        SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
            CompositionLocalProvider(LocalGlassBackdrop provides backdrop, LocalFluidGlassModalHostState provides modal,
                LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                Box {
                    PlaylistScreen(
                        state = state, contentPadding = PaddingValues(0.dp), nowPlayingUri = null,
                        onBack = {}, onPlay = { _, _, _ -> played++ }, onEnqueue = {},
                        shuffleOn = false, onToggleShuffle = {}, onAddToPlaylist = {}, offline = offline,
                        itemActions = { item -> listOf(FluidContextAction("about ${item.uri}") { held += item.uri }) },
                    )
                    FluidGlassModalHost(modal, backdrop)
                }
            }
        }
    }

    private fun reach(text: String) = compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(text))

    /** F-11, G1-22: a tap on a song that is not on the phone did nothing at all without a connection. */
    @Test fun aSongThatNeedsTheNetworkSaysSoWhenItIsTapped() {
        mount(MainViewModel.PlaylistState(uri = "spotify:playlist:a", name = "A",
            tracks = listOf(CatalogTrack("spotify:track:a", "Far Song", "Band"))), offline = true)
        reach("Far Song")
        compose.onNodeWithText("Far Song").performClick()
        val said = RuntimeEnvironment.getApplication().getString(R.string.track_not_on_phone)
        compose.runOnIdle {
            assertEquals(0, played)
            assertEquals(said, ShadowToast.getTextOfLatestToast())
        }
        assertEquals("and TalkBack says it before the tap", RuntimeEnvironment.getApplication().getString(R.string.lettore_not_offline),
            compose.onNodeWithText("Far Song").fetchSemanticsNode().config[SemanticsProperties.StateDescription])
    }

    /** CA-5: Liked Songs shared «open.spotify.com/user/collection», which opens nothing. */
    @Test fun onlyAPageOfSpotifysHasALinkToShare() {
        val shown = mutableStateOf(MainViewModel.PlaylistState())
        mount(shown, offline = false)
        val share = RuntimeEnvironment.getApplication().getString(R.string.action_share)
        for ((uri, links) in listOf("spotify:playlist:a" to 1, "spotify:user:x:collection" to 0,
            "downloads:tracks" to 0, "local:library" to 0, "spotify:album:a" to 1)) {
            compose.runOnIdle { shown.value = MainViewModel.PlaylistState(uri = uri, name = "A",
                tracks = listOf(CatalogTrack("spotify:track:a", "Song", "Band"))) }
            compose.waitForIdle()
            assertEquals(uri, links, compose.onAllNodes(hasContentDescription(share)).fetchSemanticsNodes()
                .count { it.layoutInfo.isPlaced })
        }
    }

    /** The records of an artist's page answer the long press as everywhere else. */
    @Test fun aRecordOfTheArtistsPageRaisesItsMenu() {
        mount(MainViewModel.PlaylistState(uri = "spotify:artist:a", name = "A", kind = MainViewModel.DetailKind.ARTIST,
            tracks = listOf(CatalogTrack("spotify:track:a", "Song", "Band")),
            albums = listOf(SearchItem("spotify:album:b", "Record", "2020", null))), offline = false)
        reach("Record")
        compose.onNodeWithText("Record").performTouchInput { longClick() }
        compose.onNodeWithText("about spotify:album:b").performClick()
        compose.runOnIdle { assertEquals(listOf("spotify:album:b"), held) }
    }

    /** D-10: and the last one they put out, which stands on its own above the songs. */
    @Test fun theLatestReleaseRaisesTheMenuOfTheSameRecord() {
        mount(MainViewModel.PlaylistState(uri = "spotify:artist:a", name = "A", kind = MainViewModel.DetailKind.ARTIST,
            tracks = listOf(CatalogTrack("spotify:track:a", "Song", "Band")),
            latestRelease = dev.lelonio.square.data.ArtistRelease("spotify:album:n", "Newest", null, "ALBUM", "2026-11-20", 12)),
            offline = false)
        reach("Newest")
        compose.onNodeWithText("Newest").performTouchInput { longClick() }
        compose.onNodeWithText("about spotify:album:n").performClick()
        compose.runOnIdle { assertEquals(listOf("spotify:album:n"), held) }
    }
}
