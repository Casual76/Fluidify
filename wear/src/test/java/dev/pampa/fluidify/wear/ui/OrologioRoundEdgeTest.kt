package dev.pampa.fluidify.wear.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.protocol.AccountState
import dev.pampa.fluidify.wear.protocol.LibraryItem
import dev.pampa.fluidify.wear.protocol.LibraryPage
import dev.pampa.fluidify.wear.protocol.LibrarySection
import dev.pampa.fluidify.wear.protocol.LibraryShelf
import dev.pampa.fluidify.wear.protocol.SleepInfo
import dev.pampa.fluidify.wear.screenshots.FakeControls
import dev.pampa.fluidify.wear.screenshots.Now
import dev.pampa.fluidify.wear.screenshots.WatchFrame
import dev.pampa.fluidify.wear.screenshots.sampleSnapshot
import dev.pampa.fluidify.wear.ui.browse.SearchScreen
import dev.pampa.fluidify.wear.ui.browse.SectionScreen
import dev.pampa.fluidify.wear.ui.browse.WatchDownloadsScreen
import dev.pampa.fluidify.wear.ui.common.WatchList
import dev.pampa.fluidify.wear.ui.common.WatchRow
import dev.pampa.fluidify.wear.ui.common.failedRow
import dev.pampa.fluidify.wear.ui.common.staleRow
import dev.pampa.fluidify.wear.ui.more.CellularScreen
import dev.pampa.fluidify.wear.ui.more.MoreScreen
import dev.pampa.fluidify.wear.ui.player.UnlikeDialog
import dev.pampa.fluidify.wear.ui.sheets.EssentialsScreen
import dev.pampa.fluidify.wear.ui.sheets.SleepScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.hypot

/**
 * The lists against the round edge, on the smallest and the largest watch and at three text sizes
 * (docs: G3-bis, G3b-01, 02, 03, 14 and 15): the last thing on a list can be brought where it is
 * read whole, and two things to press are never closer than a thumb.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class OrologioRoundEdgeTest(private val size: Int, private val scale: Float) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}dp-{1}")
        fun all() = listOf(192, 240).flatMap { size -> listOf(1f, 1.3f, 2f).map { arrayOf<Any>(size, it) } }
    }

    @get:Rule(order = 0) val device = object : ExternalResource() {
        override fun before() {
            RuntimeEnvironment.setQualifiers("it-w${size}dp-h${size}dp-small-notlong-round-watch-xhdpi-keyshidden-nonav")
            RuntimeEnvironment.setFontScale(scale)
        }
    }
    @get:Rule(order = 1) val compose = createComposeRule()

    private val app: WearApp get() = ApplicationProvider.getApplicationContext()
    private fun text(id: Int) = app.getString(id)
    private fun show(content: @Composable () -> Unit) {
        compose.setContent { WatchFrame { content() } }
        compose.waitForIdle()
    }

    private fun toTheEnd() {
        repeat(30) { compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp(durationMillis = 80) } }
        compose.waitForIdle()
    }

    private val laidOut = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)

    private fun texts(): List<SemanticsNode> = compose.onAllNodes(laidOut, useUnmergedTree = true).fetchSemanticsNodes()
        .filter { it.layoutInfo.isPlaced && it.boundsInRoot.height > 0 }

    private fun layout(node: SemanticsNode): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.runOnIdle { node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results) }
        return results.single()
    }

    /** At the end of its travel the last line of the list is inside the circle, first letter included. */
    private fun assertTheLastLineIsWhole() {
        toTheEnd()
        val radius = size.toFloat() // in px, at xhdpi
        val last = texts().maxBy { it.boundsInRoot.bottom }
        val bounds = last.boundsInRoot
        val line = layout(last).let { it.getLineBottom(it.lineCount - 1) - it.getLineTop(it.lineCount - 1) }
        // The line's baseline corner: the descent under it holds no letter's beginning.
        val bottom = bounds.bottom - line * 0.2f
        val corner = hypot(bounds.left - radius, bottom - radius)
        assertTrue("«${layout(last).layoutInput.text}» begins at (${bounds.left}, $bottom) px: $corner of $radius", corner <= radius)
    }

    private val sleeping get() = FakeControls(sampleSnapshot().copy(sleep = SleepInfo(endsAtEpochMs = Now + 25 * 60_000L)))

    @Test fun g3b_01_theTimersLastChoiceIsWhole() {
        show { SleepScreen(sleeping, onSet = {}) }
        assertTheLastLineIsWhole()
    }

    @Test fun g3b_01_notNowIsWhole() {
        show { CellularScreen {} }
        assertTheLastLineIsWhole()
        compose.onNodeWithText(text(R.string.not_now)).assertIsDisplayed()
    }

    @Test fun g3b_01_theDownloadsSwitchIsWholeAndClearOfTheScrollBar() {
        show { WatchDownloadsScreen(app.downloads, app.art, onOpen = { _, _ -> }) }
        assertTheLastLineIsWhole()
        val switch = compose.onNode(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.ToggleableState))
            .fetchSemanticsNode().boundsInRoot
        // Wear's bar is drawn in the last ten dp of the middle of the edge.
        assertTrue("the switch ends at ${switch.right} px", switch.right <= size * 2 - 14 * 2)
    }

    @Test fun g3b_01_theLastOfMoreIsWhole() {
        show { MoreScreen(FakeControls(sampleSnapshot()), onOutput = {}, standalone = app.standalone, surfaces = app.surfacePrefs) }
        assertTheLastLineIsWhole()
    }

    @Test fun g3b_02_twoRowsAreNeverCloserThanAThumb() {
        show { SleepScreen(sleeping, onSet = {}) }
        toTheEnd()
        // What answers the finger, before the list shrinks it on its way out.
        val heights = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }.map { it.size.height }
        assertTrue("$heights", heights.isNotEmpty() && heights.all { it >= 48 * 2 })
    }

    @Test fun g3b_03_bothAnswersCanBeReachedWhole() {
        compose.setContent { WatchFrame { UnlikeDialog(visible = true, title = "Un titolo molto lungo che non sta in una riga", onConfirm = {}, onDismiss = {}) } }
        compose.waitForIdle()
        // At the largest text the question fills the screen, and the answers are a scroll away.
        if (scale > 1.3f) repeat(5) { compose.onNode(hasScrollAction()).performTouchInput { swipeUp(durationMillis = 80) } }
        compose.waitForIdle()
        for (name in listOf(R.string.fluid_wear_cancel, R.string.fluid_wear_confirm)) {
            val node = compose.onNodeWithContentDescription(text(name)).fetchSemanticsNode()
            val seen = node.boundsInRoot
            assertEquals("cut by the bottom", node.size.height.toFloat(), seen.height, 1f)
            // The disc's lowest point, and its outer one, inside the circle.
            val radius = size.toFloat()
            assertTrue("${text(name)} at $seen", hypot(seen.center.x - radius, seen.bottom - radius) <= radius)
        }
        // One line for the song, whatever its name: it is there to be recognised.
        val song = texts().single { layout(it).layoutInput.text.startsWith("Un titolo") }
        assertEquals(1, layout(song).lineCount)
    }

    @Test fun g3b_15_closingTheKeyboardWithNothingWrittenLeavesNoEmptyPage() {
        // The system's input screen, closed at once.
        val closed = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                    dispatchResult(requestCode, Activity.RESULT_CANCELED, null as Intent?)
                }
            }
        }
        var left = 0
        show {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides closed) {
                SearchScreen(app, onOpen = { _, _ -> }, onPlaying = {}, onNothingAsked = { left++ })
            }
        }
        assertEquals(1, left)
    }

    /** Pulled down from the top, it is still at its top: "not updated" comes in under the title (second review, 4). */
    @Test fun aListPulledDownStaysOnItsTitleWhenThePhoneDoesNotAnswer() {
        app.link.accountSessions.accept(AccountState(true, "synthetic-preview", localDataSession = "s", localDataNamespace = "synthetic-preview"))
        app.library.seed(sections = mapOf(LibrarySection.PLAYLISTS to LibraryPage(listOf(LibraryShelf("",
            List(12) { LibraryItem("spotify:playlist:$it", "Elenco $it") })))))
        show { SectionScreen(app, LibrarySection.PLAYLISTS, "Le mie", onOpen = { _, _ -> }, onPlayTrack = {}) }
        fun said() = compose.onAllNodesWithText(text(R.string.not_updated)).fetchSemanticsNodes().isNotEmpty()
        compose.waitUntil(10_000) { said() }
        compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeDown(startY = height * 0.25f, endY = height * 0.95f, durationMillis = 400) }
        compose.waitForIdle()
        // Asked again, and again without an answer: the line goes, and comes back over the list.
        compose.waitUntil(10_000) { said() }
        compose.waitForIdle()
        val title = compose.onNodeWithText("Le mie").assertIsDisplayed().fetchSemanticsNode()
        assertTrue("the title at ${title.boundsInRoot}", title.boundsInRoot.top > size * 2 * 0.05f)
    }

    /** A list left further down by a hand is not taken away from it. */
    @Test fun aListLeftFurtherDownStaysThere() {
        show { WatchList("Titolo") { items((0 until 20).toList()) { WatchRow("Riga $it") } } }
        compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f, durationMillis = 800) }
        compose.waitForIdle()
        assertTrue(texts().none { layout(it).layoutInput.text.text == "Titolo" && it.boundsInRoot.top > size * 2 * 0.05f })
    }

    /** The two rows that ask again are as tall as a thumb with no icon beside them too (second review, 8). */
    @Test fun askingAgainIsAThumbHigh() {
        var asked = 0
        show { WatchList("Titolo") { staleRow("Vecchio", "Di nuovo") { asked++ }; failedRow("Non arriva", "Riprova") { asked++ } } }
        for (name in listOf("Vecchio", "Riprova")) {
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(name))
            compose.waitForIdle()
            val row = compose.onNodeWithText(name).fetchSemanticsNode()
            // Its own height: the round edge draws a row smaller, and that is not the row's doing.
            assertTrue("$name is ${row.layoutInfo.height / 2f} dp high", row.layoutInfo.height >= 48 * 2)
            compose.onNodeWithText(name).performClick()
        }
        assertEquals(2, asked)
    }

    @Test fun g3b_14_aListOpensOnItsTitleWhenThePhoneDoesNotAnswer() {
        app.link.accountSessions.accept(AccountState(true, "synthetic-preview", localDataSession = "s", localDataNamespace = "synthetic-preview"))
        app.library.seed(sections = mapOf(LibrarySection.PLAYLISTS to LibraryPage(listOf(LibraryShelf("",
            List(12) { LibraryItem("spotify:playlist:$it", "Elenco $it") })))))
        show { SectionScreen(app, LibrarySection.PLAYLISTS, "Le mie", onOpen = { _, _ -> }, onPlayTrack = {}) }
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text(R.string.not_updated)).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        val title = compose.onNodeWithText("Le mie").assertIsDisplayed().fetchSemanticsNode()
        assertTrue("the title at ${title.boundsInRoot}", title.boundsInRoot.top > size * 2 * 0.05f)
    }
}
