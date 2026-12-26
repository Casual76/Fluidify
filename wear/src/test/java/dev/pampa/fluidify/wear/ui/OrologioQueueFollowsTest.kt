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
    private var reads = 0

    private fun snapshot(positionMs: Long = 0): PlaybackSnapshot = sampleSnapshot().let {
        it.copy(track = it.track!!.copy(uri = "spotify:track:$at", title = songs[at]), positionMs = positionMs)
    }
    private val controls = FakeControls(snapshot())

    /** The phone's window: the song that plays, one before it, and what comes after. */
    private fun window() = QueueWindow(currentIndex = at, total = songs.size,
        items = songs.indices.filter { it >= at - 1 }.map { QueueEntry(it, "spotify:track:$it", songs[it], "Artista") })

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
                NowPlaying(ReceivedSnapshot(snapshot(positionMs), Now), LinkStatus.CONNECTED)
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

    @Test fun aQueueThatCouldNotBeReadAgainStaysAndSaysItIsOld() {
        open()
        phoneAnswers = false
        at = 1
        publish()
        compose.onNodeWithText(app.getString(R.string.not_updated)).assertExists()
        assertEquals(true, selected("Alba"))
    }
}
