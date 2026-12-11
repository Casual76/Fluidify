// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.library

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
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
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Salto Estetico in the Library: the search opens its glass downwards with what it found, the
 * collections staying the page's own tiles and rows; the sort is the engine's select, saved where
 * it always was, with the direction as a switch beside it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "w400dp-h900dp-mdpi")
class SaltoLibrarySearchSortTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    private val context: Context get() = app
    private val rows = listOf(
        CatalogPlaylist("spotify:playlist:a", "Caffè"),
        CatalogPlaylist("spotify:playlist:b", "Estate"),
        CatalogPlaylist("spotify:playlist:c", "Caffè lungo"),
    )
    private val generation = mutableIntStateOf(0)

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

    private fun mount(grid: Boolean = false, order: String = "name", descending: Boolean = false) {
        app.libraryView.grid = grid
        app.libraryView.order = order
        app.libraryView.descending = descending
        compose.setContent {
            Host {
                // A new generation is a new visit to the screen: what it shows comes from the store.
                key(generation.intValue) {
                    LibraryScreen(
                        MainViewModel.UiState.Ready("Synthetic", rows),
                        PaddingValues(top = 24.dp, bottom = 80.dp), rememberGlassBackdrop(),
                        onLogIn = {}, onRetry = {}, onLogOut = {}, onOpenPlaylist = {},
                        playlistOrder = emptyList(),
                    )
                }
            }
        }
    }

    private val searchTag = "wf_i09_library_search"
    private fun field() = compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(searchTag)))
    private fun insideSearch(text: String) = hasText(text) and hasAnyAncestor(hasTestTag(searchTag))
    private fun items(count: Int) = context.resources.getQuantityString(R.plurals.item_count, count, count)

    @Test fun `the search opens with how many are left and closes when emptied`() {
        mount()
        compose.onNode(insideSearch(items(2))).assertDoesNotExist()

        field().performTextInput("caffe")
        compose.waitForIdle()
        // The answer opens inside the search's glass…
        compose.onNode(insideSearch(items(2))).assertExists()
        // …and the collections stay the page's own, with their covers and menus, outside it.
        compose.onNode(hasText("Caffè") and !hasAnyAncestor(hasTestTag(searchTag))).assertExists()
        compose.onNode(hasText("Caffè lungo") and !hasAnyAncestor(hasTestTag(searchTag))).assertExists()
        compose.onNodeWithText("Estate").assertDoesNotExist()

        // One left: the count follows the query.
        field().performTextInput(" lungo")
        compose.onNode(insideSearch(items(1))).assertExists()
        compose.onNodeWithText("Caffè lungo").assertExists()

        // Nothing: said once, inside the glass, politely for TalkBack.
        field().performTextClearance()
        field().performTextInput("nessuno")
        val none = compose.onNode(insideSearch(context.getString(R.string.wf_i09_no_results)))
        none.assertExists()
        assertTrue(SemanticsProperties.LiveRegion in none.fetchSemanticsNode().config)
        assertEquals(1, compose.onAllNodes(hasText(context.getString(R.string.wf_i09_no_results)))
            .fetchSemanticsNodes().size)

        // Emptied: the glass closes and every collection is back.
        field().performTextClearance()
        compose.waitForIdle()
        compose.onNode(insideSearch(context.getString(R.string.wf_i09_no_results))).assertDoesNotExist()
        compose.onNodeWithText("Estate").assertExists()
    }

    @Test fun `the search keeps its query in the grid as well`() {
        mount(grid = true)
        field().performTextInput("estate")
        compose.onNode(insideSearch(items(1))).assertExists()
        compose.onNodeWithText("Estate").assertExists()
        compose.onNodeWithText("Caffè").assertDoesNotExist()
    }

    @Test fun `the sort is a select named Sort, and the choice is saved`() {
        mount(order = "name")
        val select = compose.onNodeWithTag("library-sort-select")
        val trigger = compose.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(context.getString(R.string.sort))),
        )
        trigger.assertExists()
        // The criterion in use is said with the name, not left to be guessed.
        val stateNow = trigger.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        assertTrue(stateNow, stateNow.contains(context.getString(R.string.name)))
        select.assertExists()

        trigger.performClick()
        compose.waitForIdle()
        compose.onNode(hasText(context.getString(R.string.spotify_order))).performClick()
        compose.waitForIdle()
        assertEquals("added", app.libraryView.order)
        val stateAfter = trigger.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        assertTrue(stateAfter, stateAfter.contains(context.getString(R.string.spotify_order)))

        // Back on the screen later: the select shows what was saved.
        compose.runOnIdle { generation.intValue++ }
        compose.waitForIdle()
        val restored = compose.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(context.getString(R.string.sort))),
        ).fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        assertTrue(restored, restored.contains(context.getString(R.string.spotify_order)))
    }

    @Test fun `the direction is a switch beside the select, saved as well`() {
        mount(descending = false)
        val direction = compose.onNodeWithTag("library-sort-direction")
        direction.assertIsOff()
        assertEquals(
            listOf(context.getString(R.string.sort_descending)),
            direction.fetchSemanticsNode().config[SemanticsProperties.ContentDescription],
        )
        direction.performClick()
        direction.assertIsOn()
        compose.runOnIdle { assertTrue(app.libraryView.descending) }

        compose.runOnIdle { generation.intValue++ }
        compose.waitForIdle()
        compose.onNodeWithTag("library-sort-direction").assertIsOn().performClick()
        compose.onNodeWithTag("library-sort-direction").assertIsOff()
        compose.runOnIdle { assertFalse(app.libraryView.descending) }
    }

    // ---- Salto Estetico review ---------------------------------------------------------------------

    @Test fun `while searching the number under the title is the number the search says`() {
        // «All» with artists: two collections and three artists match, and both lines say five.
        assertEquals(2, libraryHeaderCount(collections = 2, matches = 5, query = ""))
        assertEquals(5, libraryHeaderCount(collections = 2, matches = 5, query = "caffe"))

        mount()
        val count = compose.onNodeWithTag("library-count")
        count.assertTextEquals(items(3))
        field().performTextInput("caffe")
        compose.waitForIdle()
        count.assertTextEquals(items(2))
        compose.onNode(insideSearch(items(2))).assertExists()
        field().performTextClearance()
        compose.waitForIdle()
        count.assertTextEquals(items(3))
    }

    @Test fun `an account without playlists says so once, and a search says only its own answer`() {
        val noPlaylists = context.getString(R.string.no_playlists_in_account)
        val noResults = context.getString(R.string.wf_i09_no_results)
        val state = MainViewModel.AddToPlaylistState(open = true, trackUri = "spotify:track:t", trackTitle = "Track")
        compose.setContent { Host { dev.lelonio.square.ui.player.PlaylistPicker(state, onSelect = {}) } }
        compose.onNodeWithText(noPlaylists).assertExists()
        compose.onNodeWithText(noResults).assertDoesNotExist()

        compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("wf_i09_picker_search"))).performTextInput("x")
        compose.waitForIdle()
        compose.onNodeWithText(noPlaylists).assertDoesNotExist()
        assertEquals(1, compose.onAllNodes(hasText(noResults)).fetchSemanticsNodes().size)
    }
}
