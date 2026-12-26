package dev.lelonio.square.ui.library

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.*
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.collectionQueueTracks
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Prepared only: NOT EXECUTED. Real IME visibility/TalkBack remain host/device checks. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w400dp-h900dp-mdpi")
class PlaylistSearchUiTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val tracks = (0 until 100).map {
        CatalogTrack(uri = "synthetic:$it", name = if (it == 77) "Caffè" else "Track $it", artist = "Artist")
    }
    private val detail = mutableStateOf(MainViewModel.PlaylistState(
        uri = "playlist:A", name = "A", tracks = tracks,
        artworkUrl = "android.resource://android/${android.R.drawable.ic_media_play}",
    ))
    private val direction = mutableStateOf(false)
    private var shuffled = false
    private var played: List<CatalogTrack> = emptyList()
    private val playingThis = mutableStateOf(false)
    private var primary = 0

    private fun mount(fontScale: Float = 1f, sort: TrackSort = TrackSort.ORIGINAL) {
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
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
                        state = detail.value, contentPadding = PaddingValues(0.dp), nowPlayingUri = null,
                        onBack = {}, onPlay = { list, _, _ -> played = list }, onEnqueue = {},
                        shuffleOn = shuffled, onPlayPrimary = { list, _ -> primary++; played = list }, onToggleShuffle = {}, onAddToPlaylist = {},
                        playingThis = playingThis.value,
                        storedSort = sort.name, storedSortDescending = direction.value,
                        onSortDescendingChange = { direction.value = it },
                    )
                    FluidGlassModalHost(modal, backdrop)
                    }
                }
            }
        }
    }

    private fun openFromDeepScroll() {
        // First collapse the separate hero through nested scroll, then move deep into the list.
        compose.onNodeWithTag("playlist-track-list").performTouchInput { swipeUp() }
        compose.onNodeWithTag("playlist-track-list").performScrollToIndex(80)
        compose.onNodeWithContentDescription(context.getString(R.string.search_in_tracks)).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("playlist-track-search").assertIsDisplayed()
        input().assertIsFocused()
    }

    private fun input() = compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("playlist-track-search")))

    @Test fun openingFromDeepScrollFocusesFiltersAccentsAndClosingClears() {
        mount()
        openFromDeepScroll()
        input().performTextInput("caffe")
        compose.onNodeWithText(context.resources.getQuantityString(R.plurals.playlist_search_loaded_count, 100, 1, 100)).assertIsDisplayed()
        compose.onNodeWithText("Caffè").assertIsDisplayed()
        // Open, the same button is the one that closes, and says so.
        compose.onNodeWithContentDescription(context.getString(R.string.search_in_tracks)).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.wf_i09_close)).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("playlist-track-search").assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.wf_i09_close)).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.search_in_tracks)).performClick()
        input().assert(SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.EditableText,
            androidx.compose.ui.text.AnnotatedString(""),
        ))
    }

    /** The song goes on while a word that is not there is looked for: its Pause was off, with the empty list. */
    @Test fun aSearchWithNothingFoundLeavesPauseToWhatIsPlaying() {
        playingThis.value = true
        mount()
        openFromDeepScroll()
        input().performTextInput("missing")
        compose.waitForIdle()
        compose.onNodeWithContentDescription(context.getString(R.string.pause)).assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, primary); playingThis.value = false }
        // Nothing there to start, though: the music of another page is not this one's to begin.
        compose.onNodeWithContentDescription(context.getString(R.string.play)).assertIsNotEnabled()
        compose.runOnIdle { assertEquals(1, primary) }
    }

    @Test fun largeFontSearchRemainsVisibleFocusedAndReportsPartialLoading() {
        compose.runOnIdle { detail.value = detail.value.copy(loadingMore = true) }
        mount(fontScale = 2f)
        openFromDeepScroll()
        compose.onNodeWithText(context.getString(R.string.playlist_search_loading_scope)).assertExists()
        input().performTextInput("missing")
        compose.onNodeWithText(context.resources.getQuantityString(R.plurals.playlist_search_loaded_count, 100, 0, 100)).assertExists()
    }

    @Test fun detailIdentityClearsSearchAndScrollWithoutResettingGlobalTitleDirection() {
        direction.value = true
        mount(sort = TrackSort.TITLE)
        openFromDeepScroll()
        input().performTextInput("caffe")
        compose.runOnIdle { detail.value = detail.value.copy(uri = "album:B", name = "B") }
        compose.waitForIdle()
        compose.onNodeWithTag("playlist-track-search").assertDoesNotExist()
        // Original list position is restored for the new detail, with the same persisted Z–A choice.
        compose.onNodeWithText("Track 99").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertTrue(direction.value)
            assertEquals("Track 99", played.first().name)
            assertEquals(100, played.size)
        }
        openFromDeepScroll()
        input().assert(SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.EditableText,
            androidx.compose.ui.text.AnnotatedString(""),
        ))
    }

    @Test fun addedDirectionsFeedTheVisiblePlaybackOrder() {
        val unknown = CatalogTrack("unknown", "Unknown", "Artist")
        val old = CatalogTrack("old", "Old", "Artist", addedAt = "2020-01-01T00:00:00Z")
        val recent = CatalogTrack("recent", "Recent", "Artist", addedAt = "2026-01-01T00:00:00Z")
        detail.value = detail.value.copy(tracks = listOf(unknown, old, recent))
        mount(sort = TrackSort.ADDED)
        compose.onNodeWithText("Recent").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(recent, old, unknown), played); direction.value = true }
        compose.onNodeWithText("Old").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(old, recent, unknown), played) }
    }

    @Test fun addedDirectionsThroughRealMenuFeedTheVisiblePlaybackOrder() {
        val unknown = CatalogTrack("unknown", "Unknown", "Artist")
        val old = CatalogTrack("old", "Old", "Artist", addedAt = "2020-01-01T00:00:00Z")
        val recent = CatalogTrack("recent", "Recent", "Artist", addedAt = "2026-01-01T00:00:00Z")
        detail.value = detail.value.copy(tracks = listOf(unknown, old, recent))
        mount(sort = TrackSort.ADDED)
        compose.onNodeWithText("Recent").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(recent, old, unknown), played) }
        compose.onNodeWithContentDescription(context.getString(R.string.sort)).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.playlist_added_oldest_first)).performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertTrue(direction.value) }
        compose.onNodeWithText("Old").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(old, recent, unknown), played) }
    }

    @Test fun allUnknownDatesExplainsPreservedOrder() {
        mount(sort = TrackSort.ADDED)
        compose.onNodeWithText(context.getString(R.string.playlist_added_dates_unavailable))
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Track 0").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(tracks, played) }
    }

    @Test fun titleAscendingStillUsesAToZ() {
        mount(sort = TrackSort.TITLE)
        compose.onNodeWithText("Track 0").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(tracks.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }), played)
        }
    }

    /** Half a playlist, searched and sorted, and then the rest of it: what was typed and chosen stays, and is true of all. */
    @Test fun halfAPlaylistIsSearchedSortedAndPlayedForWhatIsThereAndThenForAll() {
        val songs = (listOf("Mare blu", "Zattera") + (1..38).map { "Onda $it" } + listOf("Mare mosso", "Costa"))
            .mapIndexed { n, name -> CatalogTrack("synthetic:$n", name, "Artist") }
        fun sorted(some: List<CatalogTrack>) = some.map { it.name }.sortedWith(String.CASE_INSENSITIVE_ORDER)
        detail.value = detail.value.copy(tracks = songs.take(40), incomplete = true)
        mount(sort = TrackSort.TITLE)
        val half = context.getString(R.string.senza_rete_incompleto)
        fun saysHalf(yes: Boolean) = compose.onAllNodesWithText(half).fetchSemanticsNodes().let { assertEquals("$half: ${it.size}", yes, it.isNotEmpty()) }
        fun plays(tap: String, names: List<String>) {
            compose.onNodeWithText(tap).performClick()
            compose.runOnIdle { assertEquals(names, played.map { it.name }) }
        }
        compose.waitForIdle()
        saysHalf(true)
        compose.onNodeWithTag("playlist-track-list").performScrollToNode(hasText("Mare blu"))
        plays("Mare blu", sorted(songs.take(40)))
        compose.onNodeWithTag("playlist-track-list").performTouchInput { swipeUp() }
        compose.onNodeWithContentDescription(context.getString(R.string.search_in_tracks)).performClick()
        compose.waitForIdle()
        input().performTextInput("mosso")
        compose.waitForIdle()
        saysHalf(true) // under «no results» too: it may well be in the rest
        compose.onNodeWithText(context.getString(R.string.no_results_for, "mosso")).assertExists()
        // The rest comes, under the search.
        compose.runOnIdle { detail.value = detail.value.copy(tracks = songs, incomplete = false) }
        compose.waitForIdle()
        saysHalf(false)
        plays("Mare mosso", listOf("Mare mosso"))
        input().performTextClearance()
        input().performTextInput("mare")
        compose.waitForIdle()
        plays("Mare blu", listOf("Mare blu", "Mare mosso"))
        compose.onNodeWithContentDescription(context.getString(R.string.wf_i09_close)).performClick()
        compose.onNodeWithTag("playlist-track-list").performScrollToNode(hasText("Costa"))
        plays("Costa", sorted(songs))
    }

    /** In disorder it is the songs that are there: one that has not come is never promised to the player. */
    @Test fun shuffledHalfAPlaylistPlaysOnlyWhatHasCome() {
        detail.value = detail.value.copy(tracks = tracks.take(3), incomplete = true)
        shuffled = true
        mount()
        compose.onAllNodes(hasText(context.getString(R.string.play)) and hasClickAction()).onFirst().performClick()
        compose.runOnIdle { assertEquals(tracks.take(3), played) }
        assertNull("nor queued as if it were all", detail.value.copy(kind = MainViewModel.DetailKind.PLAYLIST, uri = "spotify:playlist:a").collectionQueueTracks())
    }

    @Test fun artistAboutItemDoesNotOffsetTheSearchTarget() {
        detail.value = detail.value.copy(kind = MainViewModel.DetailKind.ARTIST)
        mount()
        openFromDeepScroll()
        input().performTextInput("caffe")
        compose.onNodeWithText("Caffè").assertIsDisplayed()
    }

    /**
     * Engine R39.4 (M-215): a page that is covered lets go of the keyboard and does not take it back by itself. What was
     * written and what it had found are still there, and the field takes letters again at a tap.
     */
    @Test fun aSearchCoveredByAPageIsThereWhenItComesBack() {
        val stack = mutableStateOf(listOf("playlist"))
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                val backdrop = rememberGlassBackdrop()
                val modal = rememberFluidGlassModalHostState()
                CompositionLocalProvider(LocalGlassBackdrop provides backdrop, LocalFluidGlassModalHostState provides modal,
                    LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                    dev.lelonio.square.ui.navigation.FluidifyPageHost(stack.value, onBack = { stack.value = stack.value.dropLast(1) }) { page ->
                        if (page == "playlist") PlaylistScreen(
                            state = detail.value, contentPadding = PaddingValues(0.dp), nowPlayingUri = null,
                            onBack = {}, onPlay = { list, _, _ -> played = list }, onEnqueue = {},
                            shuffleOn = shuffled, onPlayPrimary = { list, _ -> played = list }, onToggleShuffle = {}, onAddToPlaylist = {},
                            storedSort = TrackSort.ORIGINAL.name, storedSortDescending = false, onSortDescendingChange = {},
                        ) else androidx.compose.material3.Text("Another page")
                    }
                }
            }
        }
        openFromDeepScroll()
        input().performTextInput("caffe")
        compose.runOnIdle { stack.value = listOf("playlist", "artist") }
        compose.waitForIdle()
        compose.onNodeWithText("Another page").assertIsDisplayed()
        compose.runOnIdle { stack.value = listOf("playlist") }
        compose.waitForIdle()
        input().assertIsNotFocused().assert(hasText("caffe"))
        compose.onNodeWithText("Caffè").assertIsDisplayed()
        input().performClick()
        compose.waitForIdle()
        input().assertIsFocused()
        input().performTextClearance()
        input().performTextInput("track 9")
        compose.onNodeWithText("Track 90").assertExists()
        compose.onNodeWithText("Caffè").assertDoesNotExist()
        // And the way out of the search is still one tap.
        compose.onNodeWithContentDescription(context.getString(R.string.wf_i09_close)).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("playlist-track-search").assertDoesNotExist()
    }

    /** The library's own, which stays on the page. */
    @Test fun theLibrarysSearchTakesLettersAgainAfterAPageOverIt() {
        val stack = mutableStateOf(listOf("library"))
        val query = mutableStateOf("")
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                val backdrop = rememberGlassBackdrop()
                CompositionLocalProvider(LocalGlassBackdrop provides backdrop, LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                    dev.lelonio.square.ui.navigation.FluidifyPageHost(stack.value, onBack = {}) { page ->
                        if (page == "library") I09CollectionSearch(query.value, { query.value = it }, matches = 3, matchesLabel = "3 playlists")
                        else androidx.compose.material3.Text("Another page")
                    }
                }
            }
        }
        val field = compose.onNode(hasSetTextAction())
        field.performClick(); field.performTextInput("jazz")
        field.assertIsFocused()
        for (next in listOf(listOf("library", "playlist"), listOf("library"))) {
            compose.runOnIdle { stack.value = next }
            compose.waitForIdle()
        }
        field.assertIsNotFocused().assert(hasText("jazz"))
        compose.onNodeWithText("3 playlists").assertExists()
        field.performClick()
        field.performTextInput("y")
        field.assertIsFocused()
        compose.runOnIdle { assertEquals("jazzy", query.value) }
    }
}
