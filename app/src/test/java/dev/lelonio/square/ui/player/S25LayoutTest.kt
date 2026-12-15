// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.*
import dev.lelonio.square.R
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.airpods.AirPodsUiBinding
import dev.lelonio.square.ui.airpods.uiFixture
import dev.lelonio.square.ui.canRemovePlaylistTrack
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36], qualifiers = "hi-w1100dp-h800dp-mdpi")
class S25LayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun batterySourceAndBadgeNeverSharePixels() {
        val width = mutableStateOf(320)
        val headphones = mutableStateOf(true)
        val badge = mutableStateOf(true)
        val name = mutableStateOf("Playlist · Daily Mix 3")
        val binding = AirPodsUiBinding(uiFixture(), {}, {})
        compose.setContent {
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                CompositionLocalProvider(LocalGlassBackdrop provides rememberGlassBackdrop(),
                    LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                    Box(Modifier.width(width.value.dp)) {
                        TopBar(PlayerPanel.NONE, name.value, {}, {}, {}, true, false, {}, false,
                            binding.takeIf { headphones.value }) {
                            if (badge.value) Text("FLAC", Modifier.testTag("badge"))
                        }
                    }
                }
            }
        }
        for (dp in listOf(320, 1000)) for (buds in listOf(true, false)) for (flac in listOf(true, false))
            for (source in listOf("Playlist · Daily Mix 3", "Album · " + "Long name ".repeat(20))) {
                compose.runOnIdle {
                    width.value = dp
                    headphones.value = buds
                    badge.value = flac
                    name.value = source
                }
                val title = compose.onNodeWithText(source).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                if (buds) {
                    val capsule = compose.onNodeWithTag("airpods-capsule-body", useUnmergedTree = true)
                        .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                    assertTrue("capsule=$capsule title=$title", capsule.bottom <= title.top)
                } else compose.onNodeWithTag("airpods-capsule-body", useUnmergedTree = true).assertDoesNotExist()
                if (flac) {
                    val chip = compose.onNodeWithTag("badge").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                    assertTrue("title=$title badge=$chip", title.bottom <= chip.top)
                } else compose.onNodeWithTag("badge").assertDoesNotExist()
            }
    }

    @Test fun hindiAppTitleFitsTheDockedBarAtPhoneWidth() {
        val text = RuntimeEnvironment.getApplication().getString(R.string.page_app)
        assertEquals("ऐप की सेटिंग", text)
        compose.setContent {
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                val title = stringResource(R.string.page_app)
                val list = rememberLazyListState(initialFirstVisibleItemIndex = 2)
                val collapse = rememberFluidTitleCollapse(title, list)
                val backdrop = rememberGlassBackdrop()
                Box(Modifier.size(360.dp, 600.dp).fluidTitleCollapseOrigin(collapse)) {
                    LazyColumn(Modifier.fillMaxSize(), state = list) {
                        item { FluidCollapsingTitle(title, collapse) }
                        items(30) { Spacer(Modifier.height(64.dp)) }
                    }
                    FluidCollapsingTopBar(title, collapse, backdrop = backdrop, onBack = {})
                }
            }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertFalse(layouts.single().isLineEllipsized(0))
    }

    @Test fun playlistMenuRequiresConfirmedOwnershipAndEditSupport() {
        val song = dev.lelonio.square.data.CatalogTrack(uri = "spotify:track:one", name = "song", artist = "artist")
        val mix = MainViewModel.PlaylistState(uri = "spotify:playlist:mix", tracks = listOf(song), mine = false)
        assertFalse(mix.canRemovePlaylistTrack(true, song.uri, 0))
        assertFalse(mix.copy(mine = null).canRemovePlaylistTrack(true, song.uri, 0))
        val mine = mix.copy(mine = true)
        assertTrue(mine.canRemovePlaylistTrack(true, song.uri, 0))
        assertTrue(mine.canRemovePlaylistTrack(true, song.uri, -1))
        assertFalse(mine.copy(loadingMore = true).canRemovePlaylistTrack(true, song.uri, 0))
        assertFalse(mine.copy(tracks = listOf(song, song)).canRemovePlaylistTrack(true, song.uri, -1))
        assertTrue(mine.copy(tracks = listOf(song, song)).canRemovePlaylistTrack(true, song.uri, 1))
        assertFalse(mine.canRemovePlaylistTrack(false, song.uri, 0))
        assertFalse(mine.copy(kind = MainViewModel.DetailKind.ALBUM).canRemovePlaylistTrack(true, song.uri, 0))
        assertFalse(mine.copy(uri = "spotify:user:me:collection").canRemovePlaylistTrack(true, song.uri, 0))
    }
}
