package dev.lelonio.square.ui.search

import android.app.Application
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.VerbatimTtsAnnotation
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.SearchHistoryEntry
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.data.SearchResults
import dev.lelonio.square.ui.BarSearchField
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.components.AddFriendField
import dev.lelonio.square.ui.theme.SquareTheme
import java.io.IOException
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog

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
    private val commitAccounts = mutableListOf<String?>()
    private lateinit var removal: HistoryRemoval<String?>
    /** The activity's lifecycle, moved by the test. */
    private val activity = object : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }

    private fun show(
        history: List<SearchHistoryEntry>,
        informationalNotice: Boolean = false,
        entriesState: androidx.compose.runtime.MutableState<List<SearchHistoryEntry>>? = null,
        onCommit: ((String) -> Job?)? = null,
        accountState: androidx.compose.runtime.MutableState<String?>? = null,
        search: MainViewModel.SearchState = MainViewModel.SearchState(),
        bottomBar: @Composable BoxScope.() -> Unit = {
            FluidFloatingTabBar(
                selectedTabKey = "search",
                scrollConnection = rememberFluidFloatingTabBarScrollConnection(),
                modifier = Modifier.align(Alignment.BottomCenter),
                expandedAccessory = { modifier, _ ->
                    Box(modifier.fillMaxWidth().height(48.dp).testTag("mini-player"))
                },
            ) {
                tab(key = "search", title = {}, icon = {}, onClick = {})
            }
        },
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides activity) { SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                val notices = rememberFluidNotificationHostState()
                val entriesHolder = remember { entriesState ?: mutableStateOf(history) }
                val entries = entriesHolder.value
                val accountHolder = remember { accountState ?: mutableStateOf<String?>("account-a") }
                val currentSession = accountHolder.value
                removal = rememberHistoryRemoval(notices, entries, currentSession, commitAll = { uris, owner ->
                    commitAccounts += owner
                    entriesHolder.value = entriesHolder.value.filterNot { it.uri in uris }
                    Job().apply { complete() }
                }) { uri, owner ->
                    commitAccounts += owner
                    if (onCommit != null) onCommit(uri)
                    else {
                        entriesHolder.value = entriesHolder.value.filterNot { it.uri == uri }
                        Job().apply { complete() }
                    }
                }
                CompositionLocalProvider(LocalFluidNotificationHostState provides notices) {
                    Box(Modifier.fillMaxSize().testTag("window")) {
                        SearchScreen(
                            state = search, webApi = MainViewModel.WebApiState(),
                            contentPadding = PaddingValues(0.dp), nowPlayingUri = null,
                            onClientIdChange = {}, onConnectWebApi = {},
                            onPlayTrack = { list, index -> played = list to index },
                            history = removal.visible(entries),
                            historySession = currentSession,
                            onClearHistory = { removal.clear(currentSession) }, onEnqueue = {},
                            onOpenContext = { opened = it },
                            onRemoveHistory = { removal.remove(it, currentSession) },
                            hasPendingHistoryRemoval = removal.hasPending,
                        )
                        bottomBar()
                        FluidNotificationHost(notices, Modifier.align(Alignment.TopCenter))
                    }
                }
                if (informationalNotice) LaunchedEffect(notices) {
                    notices.show(FluidNotification(id = "info", title = "", message = "Information"))
                }
            } }
        }
    }

    private val mixed = listOf(
        SearchHistoryEntry.of(artist),
        SearchHistoryEntry.of(first),
        SearchHistoryEntry.of(album),
        SearchHistoryEntry.of(second),
    )

    /** F-15: «Clear» emptied the list at once and for good. */
    @Test fun clearingEverythingCanBeUndoneAndASearchMadeMeanwhileStays() {
        val entries = androidx.compose.runtime.mutableStateOf(mixed)
        show(mixed, entriesState = entries)
        compose.onNodeWithText(word(R.string.clear)).performClick()
        compose.onNodeWithText("Some Artist").assertDoesNotExist()
        compose.runOnIdle { assertTrue(commitAccounts.isEmpty()) }
        compose.onNodeWithText(word(R.string.undo)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Some Artist").assertIsDisplayed()
        compose.runOnIdle { assertEquals(mixed, entries.value) }

        compose.onNodeWithText(word(R.string.clear)).performClick()
        val meanwhile = SearchHistoryEntry.of(first.copy(uri = "spotify:track:new", name = "Meanwhile"))
        compose.runOnIdle { entries.value = listOf(meanwhile) + entries.value }
        compose.mainClock.advanceTimeBy(6_000)
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(listOf(meanwhile), entries.value)
            assertEquals(listOf<String?>("account-a"), commitAccounts)
        }
    }

    /**
     * CA-6: «Clear», the phone locked at once, the app closed by Android: the searches came back, after «Recent
     * searches cleared». Going out of sight writes it, and the notice does not wait there with a dead «Undo».
     */
    @Test fun clearingIsWrittenWhenTheAppGoesOutOfSight() {
        val entries = androidx.compose.runtime.mutableStateOf(mixed)
        show(mixed, entriesState = entries)
        compose.onNodeWithText(word(R.string.clear)).performClick()
        compose.mainClock.advanceTimeBy(900)
        compose.runOnIdle { assertEquals("still to be undone", mixed, entries.value) }
        compose.runOnUiThread { activity.registry.currentState = Lifecycle.State.STARTED }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals("a dialog over it is not out of sight", mixed, entries.value) }
        compose.runOnUiThread { activity.registry.currentState = Lifecycle.State.CREATED }
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue(entries.value.isEmpty())
            assertEquals(listOf<String?>("account-a"), commitAccounts)
        }
        compose.runOnUiThread { activity.registry.currentState = Lifecycle.State.RESUMED }
        compose.mainClock.advanceTimeBy(1_500)
        compose.onNodeWithText(word(R.string.undo)).assertDoesNotExist()
        compose.runOnIdle { assertEquals("written once", 1, commitAccounts.size) }
    }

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

    @OptIn(ExperimentalTextApi::class)
    @Test fun theExplicitMarkIsBesideTheArtistInsteadOfTheMenu() {
        show(listOf(SearchHistoryEntry.of(first.copy(explicit = true))))
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(first.artist, substring = true, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val text = layout.layoutInput.text
        val mark = text.text.indexOf('E')
        val name = text.text.indexOf(first.artist)
        assertTrue(mark in 0 until name)
        assertEquals(0, layout.getLineForOffset(name))
        assertTrue(layout.getBoundingBox(mark).right <= layout.getBoundingBox(name).left)
        assertEquals(VerbatimTtsAnnotation(word(R.string.explicit_content)),
            text.getTtsAnnotations(mark, mark + 1).single().item)
        compose.onNodeWithText(first.name).performClick()
        compose.runOnIdle { assertEquals(first.uri, played?.first?.first()?.uri) }
    }

    @Test fun lyricMatchesHaveTheSamePlaceWithAndWithoutARating() {
        val tracks = listOf(first.copy(explicit = true), second.copy(name = first.name))
        show(emptyList(), search = MainViewModel.SearchState(query = "words",
            results = SearchResults(tracks = tracks, lyricMatches = setOf(first.uri, second.uri))))
        fun bounds(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.boundsInRoot }.sortedBy { it.top }
        val titles = bounds(first.name)
        val labels = bounds(word(R.string.lyrics_match))
        assertEquals(2, titles.size)
        assertEquals(2, labels.size)
        assertEquals(labels[0].left, labels[1].left, 1f)
        assertEquals(labels[0].top - titles[0].top, labels[1].top - titles[1].top, 1f)
    }

    @Test fun aRecentSongPlaysWithTheOtherSongsOnlyAsItsQueue() {
        show(mixed)
        compose.onNodeWithText("Second Song").performClick()
        compose.runOnIdle {
            assertEquals(listOf(first, second) to 1, played)
            assertNull(opened)
        }
    }

    @Test fun aPageTakenOutOffersUndoAboveTheMiniPlayer() {
        show(mixed)
        val action = compose.onNodeWithText("Some Artist").fetchSemanticsNode()
            .config[SemanticsActions.CustomActions].single { it.label == word(R.string.remove) }
        compose.runOnIdle { assertTrue(action.action()) }
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithText("Some Artist").assertDoesNotExist()
        compose.onNodeWithText(word(R.string.removed_from_recent_searches, "Some Artist")).assertIsDisplayed()
        val card = noticeBounds()
        val window = compose.onNodeWithTag("window").fetchSemanticsNode().boundsInRoot
        val miniPlayer = compose.onNodeWithTag("mini-player").fetchSemanticsNode().boundsInRoot
        assertTrue("The notice should be in the lower half", card.top > window.center.y)
        assertTrue("The notice should clear the mini player", card.bottom <= miniPlayer.top)
        compose.onNodeWithText(word(R.string.undo)).performClick()
        compose.onNodeWithText("Some Artist").assertIsDisplayed()
    }

    @Test fun anInformationalNoticeAppearsAtTheTop() {
        show(mixed, informationalNotice = true)
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithText("Information").assertIsDisplayed()
        val window = compose.onNodeWithTag("window").fetchSemanticsNode().boundsInRoot
        assertTrue(noticeBounds().bottom < window.center.y)
    }

    @Config(qualifiers = "it-w900dp-h400dp-land-mdpi")
    @Test fun undoClearsTheFocusedBarSearchFieldWithTheKeyboardOpen() {
        lateinit var root: View
        var searchOpen by mutableStateOf(false)
        show(mixed) {
            root = LocalView.current
            if (searchOpen) {
                // Exercise the custom field's own focus reporting over the whole search capsule,
                // without the tab bar's avoidance area masking it.
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding()) {
                    BarSearchField(
                        query = "",
                        onQuery = {},
                        onSubmit = {},
                        modifier = Modifier.fillMaxWidth().height(56.dp).testTag("search-capsule"),
                    )
                }
            }
        }
        // W3 sequence: remove a recent search first while the keyboard is closed, so the undo
        // notice is already visible when the search field opens and the keyboard rises.
        compose.runOnIdle { removal.remove(SearchHistoryEntry.of(artist)) }
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithText("Some Artist").assertDoesNotExist()
        compose.onNodeWithText("Annulla").assertIsDisplayed()

        compose.runOnIdle {
            searchOpen = true
            val keyboardHeight = (160 * root.resources.displayMetrics.density).toInt()
            ViewCompat.dispatchApplyWindowInsets(
                root,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboardHeight))
                    .setVisible(WindowInsetsCompat.Type.ime(), true)
                    .build(),
            )
        }
        compose.mainClock.advanceTimeBy(900)
        val field = compose.onNode(hasSetTextAction())
        field.assertIsFocused()
        val undo = compose.onNodeWithText("Annulla").assertIsDisplayed()
        val density = root.resources.displayMetrics.density
        val window = compose.onNodeWithTag("window").fetchSemanticsNode().boundsInRoot
        val capsuleBounds = compose.onNodeWithTag("search-capsule").fetchSemanticsNode().boundsInRoot
        val notice = noticeBounds()
        val keyboardTop = window.bottom - 160 * density
        assertTrue("The focused search capsule should be above the keyboard", capsuleBounds.bottom <= keyboardTop + 1)
        assertTrue(
            "The notice should clear the whole search capsule with its 8 dp gap (notice=$notice, capsule=$capsuleBounds)",
            notice.bottom <= capsuleBounds.top - 7f * density,
        )
        assertTrue(
            "The notice should switch to its compact single-row form above the keyboard (height=${notice.height / density} dp)",
            notice.height <= 76f * density,
        )
        undo.performClick()
        compose.onNodeWithText("Some Artist").assertIsDisplayed()
    }

    @Config(qualifiers = "it-w900dp-h400dp-land-mdpi")
    @Test fun undoClearsTheFullAddFriendFieldPillWithTheKeyboardOpen() {
        lateinit var root: View
        show(mixed) {
            root = LocalView.current
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding()) {
                AddFriendField(state = MainViewModel.AddFriend.IDLE, onAdd = {})
            }
        }
        val field = compose.onNode(hasSetTextAction())
        field.performClick()
        field.assertIsFocused()
        compose.runOnIdle {
            val keyboardHeight = (160 * root.resources.displayMetrics.density).toInt()
            ViewCompat.dispatchApplyWindowInsets(
                root,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboardHeight))
                    .setVisible(WindowInsetsCompat.Type.ime(), true)
                    .build(),
            )
            removal.remove(SearchHistoryEntry.of(artist))
        }
        compose.mainClock.advanceTimeBy(900)
        val undo = compose.onNodeWithText("Annulla").assertIsDisplayed()
        val density = root.resources.displayMetrics.density
        val window = compose.onNodeWithTag("window").fetchSemanticsNode().boundsInRoot
        val pillBounds = field.fetchSemanticsNode().boundsInRoot
        val notice = noticeBounds()
        val keyboardTop = window.bottom - 160 * density
        assertTrue("The AddFriendField pill should be above the keyboard", pillBounds.bottom <= keyboardTop + 1)
        assertTrue(
            "The notice should clear the full AddFriendField pill including its padding (notice=$notice, pill=$pillBounds)",
            notice.bottom <= pillBounds.top - 7f * density,
        )
        undo.performClick()
        compose.onNodeWithText("Some Artist").assertIsDisplayed()
    }

    @Test fun undoAfterTwoRapidRemovalsRestoresOnlyTheLatestEntry() {
        show(mixed)
        compose.runOnIdle {
            removal.remove(SearchHistoryEntry.of(artist))
            removal.remove(SearchHistoryEntry.of(album))
        }
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithText(word(R.string.removed_from_recent_searches, "Some Album")).assertIsDisplayed()
        compose.onNodeWithText(word(R.string.undo)).performClick()
        compose.onNodeWithText("Some Album").assertIsDisplayed()
        compose.onNodeWithText("Some Artist").assertDoesNotExist()
    }

    @Test fun removedEntryDoesNotFlickerBackWhileAsyncCommitIsInFlight() {
        val entries = mutableStateOf(mixed)
        val committed = mutableListOf<String>()
        val save = Job()
        show(mixed, entriesState = entries, onCommit = {
            committed += it
            save
        })
        compose.runOnIdle { removal.remove(SearchHistoryEntry.of(artist)) }
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithText("Some Artist").assertDoesNotExist()
        // Let the 5 s undo notice expire while the store has not emitted the deletion yet.
        compose.mainClock.advanceTimeBy(6_000)
        compose.runOnIdle { assertEquals(listOf(artist.uri), committed) }
        compose.onNodeWithText("Some Artist").assertDoesNotExist()
        compose.runOnIdle { removal.clearPending() }
        compose.onNodeWithText("Some Artist").assertDoesNotExist()
        // Once the store emits the list without the deleted URI, searching it again shows it.
        compose.runOnIdle {
            entries.value = entries.value.filterNot { it.uri == artist.uri }
            save.complete()
        }
        compose.waitForIdle()
        compose.onNodeWithText("Some Artist").assertDoesNotExist()
        compose.runOnIdle { entries.value = listOf(SearchHistoryEntry.of(artist)) + entries.value }
        compose.onNodeWithText("Some Artist").assertIsDisplayed()
    }

    @Test fun recentEntryReturnsWhenThereIsNoAccountToSaveTo() {
        val committed = mutableListOf<String>()
        show(mixed, onCommit = {
            committed += it
            null
        })
        compose.runOnIdle { removal.remove(mixed.first()) }
        compose.onNodeWithText("Some Artist").assertDoesNotExist()
        compose.runOnIdle {
            removal.flush()
            assertEquals(listOf(artist.uri), committed)
        }
        compose.onNodeWithText("Some Artist").assertIsDisplayed()
    }

    @Test fun recentEntryReturnsAfterAnAsynchronousSaveFailure() {
        val save = Job()
        show(mixed, onCommit = { save })
        compose.runOnIdle {
            removal.remove(mixed.first())
            removal.flush()
        }
        compose.onNodeWithText("Some Artist").assertDoesNotExist()
        // Complete from the test thread, as a job may complete away from the UI.
        save.completeExceptionally(IOException("Could not save search history"))
        compose.onNodeWithText("Some Artist").assertIsDisplayed()
    }

    @Test fun flushingAnEntryMissingFromTheCurrentAccountDoesNotHideItsNextOccurrence() {
        val entries = mutableStateOf(mixed)
        val save = Job()
        val committed = mutableListOf<String>()
        show(mixed, entriesState = entries, onCommit = {
            committed += it
            save
        })
        compose.runOnIdle {
            removal.remove(mixed.first())
            entries.value = mixed.drop(1)
        }
        compose.waitForIdle()
        compose.runOnIdle {
            removal.flush()
            // Already gone from the list: nothing is written for it.
            assertEquals(emptyList<String>(), committed)
        }
        compose.runOnIdle { entries.value = mixed }
        compose.onNodeWithText("Some Artist").assertIsDisplayed()
        save.complete()
    }

    @Test fun aRemovalStartedOnOneAccountIsNeverSavedOnTheNext() {
        val entries = mutableStateOf(mixed)
        val account = mutableStateOf<String?>("account-a")
        val committed = mutableListOf<String>()
        show(mixed, entriesState = entries, accountState = account, onCommit = {
            committed += it
            Job().apply { complete() }
        })
        compose.runOnIdle { removal.remove(SearchHistoryEntry.of(artist)) }
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithText(word(R.string.removed_from_recent_searches, "Some Artist")).assertIsDisplayed()
        // Account B signs in with its own history, which also has the artist, inside the 5 s.
        compose.runOnIdle { account.value = "account-b" }
        compose.waitForIdle()
        compose.runOnIdle { assertTrue(!removal.hasPending) }
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithText(word(R.string.removed_from_recent_searches, "Some Artist")).assertDoesNotExist()
        compose.onNodeWithText("Some Artist").assertIsDisplayed()
        // The notice's own timeout and any later flush write nothing.
        compose.mainClock.advanceTimeBy(6_000)
        compose.runOnIdle {
            removal.flush()
            assertEquals(emptyList<String>(), committed)
        }
        // A removal on B is saved, and saved for B.
        compose.runOnIdle {
            removal.remove(SearchHistoryEntry.of(album))
            removal.flush()
            assertEquals(listOf(album.uri), committed)
            assertEquals(listOf<String?>("account-b"), commitAccounts)
        }
    }

    @Test fun signingOutDuringUndoDropsTheRemovalUnsaved() {
        val account = mutableStateOf<String?>("account-a")
        val committed = mutableListOf<String>()
        show(mixed, accountState = account, onCommit = {
            committed += it
            Job().apply { complete() }
        })
        compose.runOnIdle { removal.remove(SearchHistoryEntry.of(artist)) }
        compose.runOnIdle { account.value = null }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(7_000)
        compose.runOnIdle {
            removal.flush()
            assertTrue(!removal.hasPending)
            assertEquals(emptyList<String>(), committed)
        }
    }

    @Test fun removingTheSameEntryTwiceInOneFrameIsOneRequest() {
        val committed = mutableListOf<String>()
        show(mixed, onCommit = {
            committed += it
            Job().apply { complete() }
        })
        compose.runOnIdle {
            removal.remove(SearchHistoryEntry.of(artist))
            removal.remove(SearchHistoryEntry.of(artist))
            // The second call neither saved the first nor started over.
            assertEquals(emptyList<String>(), committed)
            assertTrue(removal.hasPending)
        }
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithText(word(R.string.undo)).performClick()
        compose.onNodeWithText("Some Artist").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(!removal.hasPending)
            assertEquals(emptyList<String>(), committed)
        }
    }

    @Test fun aFailedSaveIsLoggedWithoutTheEntry() {
        ShadowLog.clear()
        val save = Job()
        show(mixed, onCommit = { save })
        compose.runOnIdle {
            removal.remove(mixed.first())
            removal.flush()
        }
        save.completeExceptionally(IOException("spotify:artist:a could not be saved"))
        compose.onNodeWithText("Some Artist").assertIsDisplayed()
        val logs = ShadowLog.getLogsForTag("HistoryRemoval")
        assertEquals(1, logs.size)
        assertEquals(android.util.Log.WARN, logs.single().type)
        assertTrue(logs.single().msg.contains("IOException"))
        assertTrue("No URI in the log", !logs.single().msg.contains("spotify:"))
        assertNull("No exception attached, so no message text", logs.single().throwable)
    }

    @Test fun aCancelledSaveRestoresTheRowWithoutAWarning() {
        ShadowLog.clear()
        val save = Job()
        show(mixed, onCommit = { save })
        compose.runOnIdle {
            removal.remove(mixed.first())
            removal.flush()
        }
        save.cancel()
        compose.onNodeWithText("Some Artist").assertIsDisplayed()
        assertEquals(0, ShadowLog.getLogsForTag("HistoryRemoval").size)
    }

    @Test fun aMenuCallbackCapturedOnSessionACannotRemoveSessionBsMatchingEntry() {
        val entries = mutableStateOf(mixed)
        val session = mutableStateOf<String?>("lineage-a")
        val committed = mutableListOf<String>()
        show(mixed, entriesState = entries, accountState = session, onCommit = {
            committed += it
            Job().apply { complete() }
        })
        // Simulate opening a track menu on session A and keeping its callback across a switch to B,
        // where B's recent searches happen to contain the exact same URI.
        val capturedSession = session.value
        val staleMenuCallback = { removal.remove(SearchHistoryEntry.of(artist), capturedSession) }
        compose.runOnIdle { session.value = "lineage-b" }
        compose.waitForIdle()
        compose.runOnIdle { staleMenuCallback() }
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithText("Some Artist").assertIsDisplayed()
        compose.onNodeWithText(word(R.string.removed_from_recent_searches, "Some Artist")).assertDoesNotExist()
        compose.mainClock.advanceTimeBy(6_000)
        compose.runOnIdle {
            removal.flush()
            assertTrue(!removal.hasPending)
            assertEquals(emptyList<String>(), committed)
        }
    }

    @Test fun signingBackIntoTheSameAccountWithANewLineageDropsPendingRemoval() {
        val entries = mutableStateOf(mixed)
        val session = mutableStateOf<String?>("lineage-a-1")
        val committed = mutableListOf<String>()
        show(mixed, entriesState = entries, accountState = session, onCommit = {
            committed += it
            Job().apply { complete() }
        })
        compose.runOnIdle { removal.remove(SearchHistoryEntry.of(artist), session.value) }
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithText(word(R.string.removed_from_recent_searches, "Some Artist")).assertIsDisplayed()
        // Logout + re-login to the same account while paused (skipping null) produces a new lineage.
        compose.runOnIdle { session.value = "lineage-a-2" }
        compose.waitForIdle()
        compose.runOnIdle { assertTrue(!removal.hasPending) }
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithText(word(R.string.removed_from_recent_searches, "Some Artist")).assertDoesNotExist()
        compose.onNodeWithText("Some Artist").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(6_000)
        compose.runOnIdle {
            removal.flush()
            assertEquals(emptyList<String>(), committed)
        }
    }

    @Test fun onDisposeBeforeRecompositionAfterSessionChangeRejectsStaleCommit() {
        val mounted = mutableStateOf(true)
        var liveAuthoritySession: String? = "lineage-a-1"
        val written = mutableListOf<Pair<String, String?>>()
        lateinit var localRemoval: HistoryRemoval<String?>
        compose.setContent {
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                val notices = rememberFluidNotificationHostState()
                if (mounted.value) {
                    localRemoval = rememberHistoryRemoval(notices, mixed, "lineage-a-1") { uri, owner ->
                        // Mirrors MainViewModel.forgetSearchPlay checking live Binding.lineage.
                        if (owner == null || owner != liveAuthoritySession) return@rememberHistoryRemoval null
                        written += uri to owner
                        Job().apply { complete() }
                    }
                }
            }
        }
        compose.runOnIdle { localRemoval.remove(SearchHistoryEntry.of(artist), "lineage-a-1") }
        // Authority revokes and signs back into A (new lineage) before Compose recomposes, then the
        // composable disposes and triggers flush() with the stale observed session.
        compose.runOnIdle {
            liveAuthoritySession = "lineage-a-2"
            mounted.value = false
        }
        compose.waitForIdle()
        assertEquals(emptyList<Pair<String, String?>>(), written)
    }

    @Test fun anOpenSwipeCapsuleOnSessionAClosesWhenSessionBHasTheSameEntry() {
        val entries = mutableStateOf(mixed)
        val session = mutableStateOf<String?>("lineage-a")
        val committed = mutableListOf<String>()
        show(mixed, entriesState = entries, accountState = session, onCommit = {
            committed += it
            Job().apply { complete() }
        })
        fun openStartCapsule(index: Int) {
            compose.onAllNodesWithTag("search-history-row")[index].performTouchInput {
                down(center)
                repeat(5) { moveBy(androidx.compose.ui.geometry.Offset(18f, 0f)) }
                advanceEventTime(160)
                up()
            }
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
        }
        // Control on session A: the drag opens the start capsule without committing, and tapping
        // the revealed left action zone removes the row.
        openStartCapsule(0)
        compose.runOnIdle { assertTrue(!removal.hasPending) }
        compose.onAllNodesWithTag("search-history-row")[0].performTouchInput {
            click(androidx.compose.ui.geometry.Offset(32.dp.toPx(), centerY))
        }
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithText("Some Artist").assertDoesNotExist()
        compose.onNodeWithText(word(R.string.undo)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Some Artist").assertIsDisplayed()

        // Repeat the exact same open-capsule drag on session A, then switch to session B while B
        // has the same URI at the same position.
        opened = null
        openStartCapsule(0)
        compose.runOnIdle { assertTrue(!removal.hasPending) }
        compose.runOnIdle { session.value = "lineage-b" }
        compose.waitForIdle()

        // Tapping the exact same left zone where A's Remove capsule sat must NOT remove B's entry.
        compose.onAllNodesWithTag("search-history-row")[0].performTouchInput {
            click(androidx.compose.ui.geometry.Offset(32.dp.toPx(), centerY))
        }
        compose.mainClock.advanceTimeBy(6_000)
        compose.runOnIdle {
            removal.flush()
            assertTrue(!removal.hasPending)
            assertEquals(emptyList<String>(), committed)
            assertEquals(artist, opened)
        }
        compose.onNodeWithText("Some Artist").assertIsDisplayed()
    }

    private fun noticeBounds() = compose.onNode(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle) and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion),
    ).fetchSemanticsNode().boundsInRoot

    private fun word(id: Int, vararg args: Any): String =
        RuntimeEnvironment.getApplication().getString(id, *args)
}
