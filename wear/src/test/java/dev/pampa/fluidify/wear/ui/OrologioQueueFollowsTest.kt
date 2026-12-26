package dev.pampa.fluidify.wear.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.link.LinkStatus
import dev.pampa.fluidify.wear.link.ReceivedSnapshot
import dev.pampa.fluidify.wear.playback.NowPlaying
import dev.pampa.fluidify.wear.protocol.PlaybackSnapshot
import dev.pampa.fluidify.wear.protocol.QueueEntry
import dev.pampa.fluidify.wear.protocol.QueueWindow
import dev.pampa.fluidify.wear.screenshots.FakeControls
import dev.pampa.fluidify.wear.screenshots.Now
import dev.pampa.fluidify.wear.screenshots.Watch44
import dev.pampa.fluidify.wear.screenshots.WatchFrame
import dev.pampa.fluidify.wear.screenshots.sampleSnapshot
import dev.pampa.fluidify.wear.ui.sheets.QueueScreen
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The queue left open on the watch while the songs go by. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "it-$Watch44")
class OrologioQueueFollowsTest {
    @get:Rule val compose = createComposeRule()
    private val app: WearApp get() = ApplicationProvider.getApplicationContext()

    private val songs = listOf("Alba", "Brezza", "Corrente")
    private var at = 0
    private var phoneAnswers = true
    /** Where the phone's queue is, when it is behind what the watch already shows. */
    private var phoneAt: Int? = null
    private var empty = false
    private var reads = 0
    /** Every row is of the same song, on the watch's own player: only the row says which one plays. */
    private var copies = false
    private fun uri(row: Int) = if (copies) "spotify:track:0" else "spotify:track:$row"

    private fun snapshot(positionMs: Long = 0): PlaybackSnapshot = sampleSnapshot().let {
        it.copy(track = it.track!!.copy(uri = uri(at), title = songs[at]), positionMs = positionMs)
    }
    private val controls = FakeControls(snapshot())

    /** The phone's window: the song that plays, one before it, and what comes after. */
    private fun window(): QueueWindow {
        if (empty) return QueueWindow(currentIndex = -1, total = 0, items = emptyList())
        val at = phoneAt ?: at
        return QueueWindow(currentIndex = at, total = songs.size,
            items = songs.indices.filter { it >= at - 1 }.map { QueueEntry(it, uri(it), songs[it], "Artista") })
    }

    private fun open() {
        compose.setContent {
            WatchFrame {
                QueueScreen(controls, app.art, onPlayed = {}, load = {
                    reads++
                    if (phoneAnswers) Result.success(window()) else Result.failure(IllegalStateException("unreachable"))
                })
            }
        }
        compose.waitForIdle()
    }

    private fun publish(positionMs: Long = 0) {
        compose.runOnIdle {
            (controls.nowPlaying as MutableStateFlow<NowPlaying>).value =
                NowPlaying(ReceivedSnapshot(snapshot(positionMs), Now), LinkStatus.CONNECTED, queueIndex = at.takeIf { copies })
        }
        compose.waitForIdle()
    }

    private fun selected(title: String): Boolean? {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(title))
        compose.waitForIdle()
        return compose.onNode(hasText(title)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected)
    }

    @Test fun theNextSongIsTheOnePlayingAndTheOldOneIsGone() {
        open()
        assertEquals(true, selected("Alba"))
        at = 1
        publish()
        assertEquals(true, selected("Brezza"))
        compose.onNodeWithText("Alba").assertDoesNotExist()
        assertEquals(null, selected("Corrente"))
        // The same song going on is not another question for the phone.
        val asked = reads
        publish(positionMs = 30_000)
        assertEquals(asked, reads)
    }

    /** Two copies of a song in a row: the queue left open went on pointing at the first. */
    @Test fun theSecondOfTwoCopiesIsTheOnePlaying() {
        copies = true
        publish()
        open()
        assertEquals(true, selected("Alba"))
        at = 1
        publish()
        assertEquals(true, selected("Brezza"))
        compose.onNodeWithText("Alba").assertDoesNotExist()
        val asked = reads
        publish(positionMs = 30_000)
        assertEquals(asked, reads)
    }

    /** A skip: the watch shows the next song at once, and the phone makes it a moment later. */
    @Test fun aQueueAskedForBeforeThePhoneHasSkippedIsAskedForAgain() {
        open()
        phoneAt = 0
        at = 1
        compose.mainClock.autoAdvance = false
        publish()
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
        phoneAt = null
        // The phone says the same song, which is no news.
        publish(positionMs = 700)
        compose.mainClock.advanceTimeBy(1_000)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(true, selected("Brezza"))
        compose.onNodeWithText("Alba").assertDoesNotExist()
        val asked = reads
        compose.mainClock.advanceTimeBy(5_000)
        assertEquals("once they agree it is not asked for again", asked, reads)
    }

    /** Another device's song, that the phone's queue does not have: a few times and no more. */
    @Test fun aQueueThatNeverAgreesIsNotAskedForForEver() {
        phoneAt = 0
        at = 1
        publish()
        open()
        compose.mainClock.advanceTimeBy(20_000)
        compose.waitForIdle()
        assertEquals(5, reads)
        compose.onNodeWithText(app.getString(R.string.not_updated)).assertExists()
    }

    private fun assertNotSaidToBeEmpty() = compose.onNodeWithText(app.getString(R.string.queue_empty)).assertDoesNotExist()

    /** The phone's player is still to come, or to take the songs: a song plays, and its queue was said to be empty. */
    @Test fun anEmptyQueueIsAskedForAgainWhileASongPlays() {
        empty = true
        compose.mainClock.autoAdvance = false
        open()
        compose.mainClock.advanceTimeBy(100)
        assertNotSaidToBeEmpty()
        empty = false
        compose.mainClock.advanceTimeBy(1_000)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(true, selected("Alba"))
        assertEquals(null, selected("Brezza"))
        compose.onNodeWithText(app.getString(R.string.not_updated)).assertDoesNotExist()
    }

    /** And if it stays empty, that is not known to be the answer: nor for ever is it asked for. */
    @Test fun anEmptyQueueThatStaysSoWhileASongPlaysIsSaidToBeOld() {
        empty = true
        open()
        compose.mainClock.advanceTimeBy(20_000)
        compose.waitForIdle()
        assertEquals(5, reads)
        assertNotSaidToBeEmpty()
        compose.onNodeWithText(app.getString(R.string.not_updated)).assertExists()
    }

    private fun nothingPlays() {
        (controls.nowPlaying as MutableStateFlow<NowPlaying>).value = NowPlaying(null, LinkStatus.CONNECTED)
    }

    @Test fun anEmptyQueueThatCouldNotBeReadAgainIsNotSaidToBeEmpty() {
        empty = true
        nothingPlays()
        open()
        compose.onNodeWithText(app.getString(R.string.queue_empty)).assertExists()
        assertEquals("with nothing playing it is the answer", 1, reads)
        phoneAnswers = false
        at = 1
        publish()
        assertNotSaidToBeEmpty()
        compose.onNodeWithText(app.getString(R.string.not_updated)).assertExists()
    }

    @Test fun aQueueThatCouldNotBeReadAgainStaysAndSaysItIsOld() {
        open()
        phoneAnswers = false
        at = 1
        publish()
        compose.onNodeWithText(app.getString(R.string.not_updated)).assertExists()
        assertEquals(true, selected("Alba"))
    }
}
