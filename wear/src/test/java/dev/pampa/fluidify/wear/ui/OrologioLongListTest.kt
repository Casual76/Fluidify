package dev.pampa.fluidify.wear.ui

import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.downloads.WatchDownloadAuthority
import dev.pampa.fluidify.wear.protocol.AccountState
import dev.pampa.fluidify.wear.protocol.ContextPage
import dev.pampa.fluidify.wear.protocol.LibraryItem
import dev.pampa.fluidify.wear.protocol.LibraryKind
import dev.pampa.fluidify.wear.screenshots.Watch44
import dev.pampa.fluidify.wear.screenshots.WatchFrame
import dev.pampa.fluidify.wear.ui.browse.ContextScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A list longer than the hundred songs the phone gives at a time: the rest is there too, or it is said that it did not come. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "it-$Watch44")
class OrologioLongListTest {
    @get:Rule val compose = createComposeRule()
    private val app: WearApp get() = ApplicationProvider.getApplicationContext()

    private val list = "spotify:playlist:lunga"
    private val songs = List(130) { LibraryItem("spotify:track:$it", "Brano numero $it", "Artista", LibraryKind.TRACK) }
    private val asked = mutableListOf<Int>()
    private var phoneAnswers = true

    private fun page(from: Int) = ContextPage(list, "Lunga", tracks = songs.drop(from).take(100), total = songs.size, rows = songs.size)

    private fun open(first: ContextPage = page(0)) {
        app.link.accountSessions.accept(AccountState(true, "synthetic-preview", System.currentTimeMillis(), "synthetic-session",
            WatchDownloadAuthority.namespace("synthetic-preview")))
        app.library.seed(contexts = listOf(first))
        compose.setContent {
            WatchFrame {
                ContextScreen(app, list, "Lunga", onPlaying = {}, songsFrom = { from ->
                    asked += from
                    if (phoneAnswers) Result.success(page(from)) else Result.failure(IllegalStateException("unreachable"))
                })
            }
        }
        compose.waitForIdle()
    }

    private fun scrollTo(text: String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))
        compose.waitForIdle()
    }

    @Test fun theSongsAfterTheHundredthAreThereToo() {
        open()
        assertEquals("not before the end is in sight", emptyList<Int>(), asked)
        scrollTo("Brano numero 99")
        assertEquals(listOf(100), asked)
        scrollTo("Brano numero 129")
        compose.onNodeWithText("Brano numero 129").assertExists()
        assertEquals("and that is all of them", listOf(100), asked)
    }

    @Test fun songsThatDoNotComeAreSaidAndAskedForAgain() {
        phoneAnswers = false
        open()
        scrollTo("Brano numero 99")
        assertEquals("once, and not over and over", listOf(100), asked)
        scrollTo(app.getString(R.string.couldnt_load))
        val before = asked.size
        phoneAnswers = true
        // The one at the end: the row over the list, for the copy kept on the watch, says it as well.
        compose.onAllNodesWithText(app.getString(R.string.retry)).onLast().performClick()
        compose.waitForIdle()
        assertEquals(before + 1, asked.size)
        assertEquals(100, asked.last())
        scrollTo("Brano numero 129")
        compose.onNodeWithText("Brano numero 129").assertExists()
    }

    /** A phone of before 3.0 counts them in the total. */
    @Test fun anOlderPhonesCountIsTheTotal() {
        open(page(0).copy(rows = null))
        scrollTo("Brano numero 99")
        assertEquals(listOf(100), asked)
    }
}
