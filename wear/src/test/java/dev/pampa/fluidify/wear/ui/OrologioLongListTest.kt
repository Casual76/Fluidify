package dev.pampa.fluidify.wear.ui

import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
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
import org.junit.Assert.assertThrows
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
    private fun songs(size: Int) = List(size) { LibraryItem("spotify:track:$it", "Brano numero $it", "Artista", LibraryKind.TRACK) }

    /** The list as the phone has it now. */
    private var onPhone = songs(130)
    private val asked = mutableListOf<Int>()
    private var phoneAnswers = true

    private fun page(from: Int) = ContextPage(list, "Lunga", tracks = onPhone.drop(from).take(100), total = onPhone.size, rows = onPhone.size)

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

    /** Put there, and not by a hand: nothing is asked for this alone. */
    private fun scrollTo(text: String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))
        compose.waitForIdle()
    }

    private fun swipe() {
        compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp() }
        compose.waitForIdle()
    }

    private fun reachTheEnd(last: Int) { scrollTo("Brano numero $last"); swipe() }

    private fun isThere(number: Int) {
        scrollTo("Brano numero $number")
        compose.onNodeWithText("Brano numero $number").assertExists()
    }

    @Test fun theSongsAfterTheHundredthAreThereToo() {
        open()
        swipe()
        assertEquals("not before the end is in sight", emptyList<Int>(), asked)
        reachTheEnd(99)
        assertEquals("a little before the end, to find the place again", listOf(90), asked)
        isThere(100)
        isThere(129)
        swipe()
        assertEquals("and that is all of them", listOf(90), asked)
    }

    /** One page for one arrival: with thousands of songs the others stay where they are until somebody gets there. */
    @Test fun aVeryLongListIsNotReadByItself() {
        onPhone = songs(3_000)
        open()
        reachTheEnd(99)
        repeat(5) { compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle() }
        assertEquals(listOf(90), asked)
        isThere(189)
        assertEquals("nor by the list moving without a hand", listOf(90), asked)
        swipe()
        assertEquals(listOf(90, 180), asked)
    }

    /** A song taken out on the phone between the two pages: the hundredth was skipped, for being ninety-ninth by now. */
    @Test fun aListThatChangedMeanwhileSkipsNoSong() {
        open()
        onPhone = onPhone.filterIndexed { index, _ -> index != 40 }
        reachTheEnd(99)
        assertEquals(listOf(90), asked)
        isThere(100)
        isThere(101)
        isThere(129)
    }

    /** And with some put in at the top none comes twice. */
    @Test fun norDoesItSayOneTwice() {
        open()
        onPhone = List(5) { LibraryItem("spotify:track:new$it", "Nuovo $it", "Artista", LibraryKind.TRACK) } + onPhone
        reachTheEnd(99)
        isThere(100)
        scrollTo("Brano numero 99")
        assertEquals(1, compose.onAllNodesWithText("Brano numero 99").fetchSemanticsNodes().size)
        assertEquals(1, compose.onAllNodesWithText("Brano numero 98").fetchSemanticsNodes().size)
    }

    /** The song the page was found by, there twice: taken out here, the other copy is not where the list goes on. */
    @Test fun theOtherCopyOfTheLastSongIsNotItsPlace() {
        onPhone = songs(200).toMutableList().also { it[150] = it[99] }
        open()
        onPhone = onPhone.filterIndexed { index, _ -> index != 99 }
        reachTheEnd(99)
        assertEquals(listOf(90), asked)
        isThere(100)
        isThere(149)
    }

    /** So many taken out that the page begins after the last song here: nobody knows where it goes on. */
    @Test fun withNoPlaceToGoOnFromNothingIsLeftOut() {
        onPhone = songs(200).toMutableList().also { it[150] = it[99] }
        open()
        onPhone = onPhone.drop(12)
        reachTheEnd(99)
        assertEquals(listOf(90), asked)
        isThere(99)
        assertThrows("the songs from the hundredth to there are left out", AssertionError::class.java) { scrollTo("Brano numero 151") }
    }

    /** A list that has not changed goes on, whatever it has twice. */
    @Test fun aSongThereTwiceDoesNotStopAListThatIsTheSame() {
        onPhone = songs(100) + songs(100).takeLast(10) + songs(130).drop(100)
        open()
        reachTheEnd(99)
        assertEquals(listOf(90), asked)
        isThere(129)
    }

    @Test fun songsThatDoNotComeAreSaidAndWaitForTheRetry() {
        phoneAnswers = false
        open()
        reachTheEnd(99)
        assertEquals(listOf(90), asked)
        phoneAnswers = true
        // Going away and coming back to the end is not asking again.
        scrollTo("Brano numero 80")
        reachTheEnd(99)
        assertEquals("asked again without the button", listOf(90), asked)
        scrollTo(app.getString(R.string.couldnt_load))
        // The one at the end: the row over the list, for the copy kept on the watch, says it as well.
        compose.onAllNodesWithText(app.getString(R.string.retry)).onLast().performClick()
        compose.waitForIdle()
        assertEquals(listOf(90, 90), asked)
        isThere(129)
    }

    /** A phone of before 3.0 counts them in the total. */
    @Test fun anOlderPhonesCountIsTheTotal() {
        open(page(0).copy(rows = null))
        reachTheEnd(99)
        assertEquals(listOf(90), asked)
    }
}
