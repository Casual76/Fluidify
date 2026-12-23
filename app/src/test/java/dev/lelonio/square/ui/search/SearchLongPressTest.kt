// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.search

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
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
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Holding a song in Cerca raises the menu of a playlist's rows, and plays nothing. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h800dp-mdpi")
class SearchLongPressTest {
    @get:Rule val compose = createComposeRule()
    private val song = CatalogTrack("spotify:track:fixture", "Fixture Song", "Fixture Band",
        artists = listOf(CatalogArtist("Fixture Band", "spotify:artist:fixture")))
    private var played = 0
    private val done = mutableListOf<String>()

    private fun actions(track: CatalogTrack, page: String? = null, albumPage: Boolean = false, forget: (() -> Unit)? = null,
        remove: (() -> Unit)? = null) =
        trackContextActions(
            track = track, word = { id, name -> if (name == null) word(id) else word(id, name) },
            page = page, albumPage = albumPage, kept = false,
            onPlay = { done += "play" }, onQueue = { done += "queue" }, onAddToPlaylist = { done += "add" },
            onOpen = { it: CatalogPlaylist -> done += "open ${it.uri}" }, onFindAlbum = { done += "find album" },
            onDownload = { done += "download" }, onShare = { done += "share" }, onCopyLink = { done += "link" },
            onRemoveFromHistory = forget, onRemove = remove,
        )

    private fun show(state: MainViewModel.SearchState, history: List<SearchHistoryEntry> = emptyList()) = compose.setContent {
        SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
            val backdrop = rememberGlassBackdrop()
            val modal = rememberFluidGlassModalHostState()
            CompositionLocalProvider(LocalGlassBackdrop provides backdrop, LocalFluidGlassModalHostState provides modal,
                LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                Box {
                    SearchScreen(state = state, webApi = MainViewModel.WebApiState(),
                        contentPadding = PaddingValues(0.dp), nowPlayingUri = null,
                        onClientIdChange = {}, onConnectWebApi = {}, onPlayTrack = { _, _ -> played++ },
                        history = history, onClearHistory = {}, onEnqueue = {},
                        trackActions = { actions(it) },
                        historyTrackActions = { actions(it, forget = { done += "forget" }) },
                        itemActions = { item -> listOf(FluidContextAction("about ${item.uri}") { done += item.uri }) }, onOpenContext = {})
                    FluidGlassModalHost(modal, backdrop)
                }
            }
        }
    }

    private fun holds() {
        compose.onNodeWithText(song.name).performTouchInput { longClick() }
        compose.onNodeWithText(word(R.string.add_to_queue)).assertIsDisplayed()
        compose.onNodeWithText(word(R.string.go_to_artist)).assertIsDisplayed()
        compose.onNodeWithText(word(R.string.add_to_queue)).performClick()
        compose.runOnIdle {
            assertEquals(0, played)
            assertEquals(listOf("queue"), done)
        }
    }

    @Test fun holdingAResultOpensTheMenuOfAPlaylist() {
        show(MainViewModel.SearchState(query = "Fixture", results = SearchResults(tracks = listOf(song))))
        holds()
    }

    @Test fun holdingARecentSongOpensItToo() {
        show(MainViewModel.SearchState(), listOf(SearchHistoryEntry.of(song)))
        holds()
    }

    /** The three of G1-01 and G1-20: the dots raise the very list of the long press, and all of it can be reached. */
    @Test fun theDotsRaiseTheSameMenu() {
        show(MainViewModel.SearchState(query = "Fixture", results = SearchResults(tracks = listOf(song))))
        compose.onNodeWithContentDescription(word(R.string.pagine_more_for, song.name)).performClick()
        actions(song).forEach { compose.onNodeWithText(it.label).assertExists() }
        compose.onNodeWithText(word(R.string.add_to_queue)).performClick()
        compose.runOnIdle { assertEquals(listOf("queue"), done); assertEquals(0, played) }
    }

    @Config(qualifiers = "w780dp-h360dp-land-mdpi")
    @Test fun theLastEntryIsReachedWithThePhoneOnItsSide() {
        val three = song.copy(artists = (1..3).map { CatalogArtist("Artist $it", "spotify:artist:$it") })
        show(MainViewModel.SearchState(query = "Fixture", results = SearchResults(tracks = listOf(three))))
        compose.onNodeWithContentDescription(word(R.string.pagine_more_for, song.name)).performClick()
        compose.onNodeWithText(word(R.string.copy_link)).performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("link"), done) }
    }

    @Test fun theDotsOfARecentSongCanTakeItOut() {
        show(MainViewModel.SearchState(), listOf(SearchHistoryEntry.of(song)))
        compose.onNodeWithContentDescription(word(R.string.pagine_more_for, song.name)).performClick()
        compose.onNodeWithText(word(R.string.remove_from_recent_searches)).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("forget"), done) }
    }

    /** The second improvement of the review: an artist, an album or a playlist answers the long press too. */
    @Test fun holdingAnArtistAnAlbumOrAPlaylistRaisesItsMenu() {
        val found = listOf("spotify:artist:a", "spotify:album:b", "spotify:playlist:c").map { SearchItem(it, "Found $it", "", null) }
        show(MainViewModel.SearchState(query = "Fixture", results = SearchResults(
            artists = listOf(found[0]), albums = listOf(found[1]), playlists = listOf(found[2]))))
        found.forEach { item ->
            compose.onNodeWithText(item.title).performTouchInput { longClick() }
            compose.onNodeWithText("about ${item.uri}").performClick()
            compose.waitForIdle()
        }
        compose.runOnIdle { assertEquals(found.map { it.uri }, done) }
    }

    @Test fun theTapStillPlays() {
        show(MainViewModel.SearchState(query = "Fixture", results = SearchResults(tracks = listOf(song))))
        compose.onNodeWithText(song.name).performClick()
        compose.runOnIdle { assertEquals(1, played) }
    }

    @Test fun aListOffersWhatIsRightOnItsPage() {
        val common = listOf(R.string.play, R.string.add_to_queue, R.string.add_to_playlist)
        val rest = listOf(R.string.download, R.string.action_share, R.string.copy_link)
        fun labels(vararg ids: List<Int>) = ids.toList().flatten().map { word(it) }
        assertEquals(labels(common, listOf(R.string.go_to_album, R.string.go_to_artist), rest), actions(song).map { it.label })
        assertEquals(labels(common, listOf(R.string.go_to_artist), rest), actions(song, "spotify:album:a", albumPage = true).map { it.label })
        assertEquals(labels(common, listOf(R.string.go_to_album), rest), actions(song, "spotify:artist:fixture").map { it.label })
        assertEquals(labels(common, listOf(R.string.go_to_album, R.string.go_to_artist), rest, listOf(R.string.remove_from_playlist)),
            actions(song, "spotify:playlist:p") {}.map { it.label })
    }

    private fun word(id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().getString(id, *args)
}
