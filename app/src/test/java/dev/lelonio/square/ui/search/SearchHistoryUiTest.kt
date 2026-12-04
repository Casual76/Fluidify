package dev.lelonio.square.ui.search

import android.app.Application
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.SearchHistoryEntry
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Recent searches with artists, albums and playlists among the songs (Alessio, 4/12). Synthetic data. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h800dp-mdpi")
class SearchHistoryUiTest {
    @get:Rule val compose = createComposeRule()

    private val first = CatalogTrack("spotify:track:1", "First Song", "Fixture Band")
    private val second = CatalogTrack("spotify:track:2", "Second Song", "Fixture Band")
    private val artist = SearchItem("spotify:artist:a", "Some Artist", "", null)
    private val album = SearchItem("spotify:album:b", "Some Album", "", null)
    private var played: Pair<List<CatalogTrack>, Int>? = null
    private var opened: SearchItem? = null

    private fun show(history: List<SearchHistoryEntry>, removed: SearchHistoryEntry? = null) {
        compose.setContent {
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                SearchScreen(
                    state = MainViewModel.SearchState(query = ""), webApi = MainViewModel.WebApiState(),
                    contentPadding = PaddingValues(0.dp), nowPlayingUri = null,
                    onClientIdChange = {}, onConnectWebApi = {},
                    onPlayTrack = { list, index -> played = list to index },
                    history = history, onClearHistory = {}, onEnqueue = {},
                    onTrackMenu = {}, onOpenContext = { opened = it },
                    removedHistory = removed,
                )
            }
        }
    }

    private val mixed = listOf(
        SearchHistoryEntry.of(artist),
        SearchHistoryEntry.of(first),
        SearchHistoryEntry.of(album),
        SearchHistoryEntry.of(second),
    )

    @Test fun pagesAreNamedByKindAndOpenAgain() {
        show(mixed)
        compose.onNodeWithText("Some Artist").assertIsDisplayed()
        compose.onNodeWithText(word(R.string.artist)).assertIsDisplayed()
        compose.onNodeWithText(word(R.string.album)).assertIsDisplayed()
        compose.onNodeWithText("Some Album").performClick()
        compose.runOnIdle {
            assertEquals(album, opened)
            assertNull(played)
        }
    }

    @Test fun aRecentSongPlaysWithTheOtherSongsOnlyAsItsQueue() {
        show(mixed)
        compose.onNodeWithText("Second Song").performClick()
        compose.runOnIdle {
            assertEquals(listOf(first, second) to 1, played)
            assertNull(opened)
        }
    }

    @Test fun aPageTakenOutOffersUndoWithItsName() {
        val removed = SearchHistoryEntry.of(artist)
        show(mixed - removed, removed)
        compose.onNodeWithText(word(R.string.removed_from_recent_searches, "Some Artist")).assertIsDisplayed()
    }

    private fun word(id: Int, vararg args: Any): String =
        RuntimeEnvironment.getApplication().getString(id, *args)
}
