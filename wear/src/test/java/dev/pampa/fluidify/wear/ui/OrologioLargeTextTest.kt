package dev.pampa.fluidify.wear.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.link.LinkStatus
import dev.pampa.fluidify.wear.playback.ActivePlayback
import dev.pampa.fluidify.wear.playback.VolumeControl
import dev.pampa.fluidify.wear.protocol.AckErrors
import dev.pampa.fluidify.wear.screenshots.FakeControls
import dev.pampa.fluidify.wear.screenshots.WatchFrame
import dev.pampa.fluidify.wear.screenshots.sampleSnapshot
import dev.pampa.fluidify.wear.ui.common.ErrorMessages
import dev.pampa.fluidify.wear.ui.common.WatchNotice
import dev.pampa.fluidify.wear.ui.player.PlayerScreen
import dev.pampa.fluidify.wear.ui.sheets.VolumeScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import kotlin.math.roundToInt

/**
 * The three places with a fixed room and nothing to scroll, at large text (second review, 6): the
 * volume's disc, the volume's page at work and the player's capsule. In German, whose words are the longest.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class OrologioLargeTextTest(private val size: Int, private val scale: Float) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}dp-{1}")
        fun all() = listOf(192, 216, 240).flatMap { size -> listOf(1f, 1.3f, 2f).map { arrayOf<Any>(size, it) } }
    }

    @get:Rule(order = 0) val device = object : ExternalResource() {
        override fun before() {
            RuntimeEnvironment.setQualifiers("de-w${size}dp-h${size}dp-small-notlong-round-watch-xhdpi-keyshidden-nonav")
            RuntimeEnvironment.setFontScale(scale)
        }
    }
    @get:Rule(order = 1) val compose = createComposeRule()

    private val app: WearApp get() = ApplicationProvider.getApplicationContext()

    private fun layout(node: SemanticsNode): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single()
    }

    private fun text(words: String): SemanticsNode =
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
            .single { it.layoutInfo.isPlaced && it.boundsInRoot.height > 0 && layout(it).layoutInput.text.text == words }

    /** Every corner of the ink's box is within [reach] of the middle of the screen, in dp, and no glyph is left out. */
    private fun assertInside(words: String, reach: Float) {
        val node = text(words)
        val result = layout(node)
        assertFalse("$words is cut", result.hasVisualOverflow || result.isLineEllipsized(0))
        val box = node.boundsInRoot
        val left = box.left + result.getLineLeft(0)
        val right = box.left + result.getLineRight(0)
        // The line's box is taller than its letters by a fifth at either end.
        val top = box.top + box.height * 0.2f
        val bottom = box.bottom - box.height * 0.2f
        for (x in listOf(left, right)) for (y in listOf(top, bottom)) {
            val far = hypot(x - size, y - size) / 2
            assertTrue("$words reaches $far of $reach", far <= reach)
        }
    }

    @Test fun theVolumesDiscHoldsItsNumberAndTheDevicesName() {
        val controls = FakeControls(sampleSnapshot())
        val volume = VolumeControl(CoroutineScope(Dispatchers.Unconfined), controls).apply { sync(0.5f) }
        compose.mainClock.autoAdvance = false
        compose.setContent { WatchFrame { PlayerScreen(controls, app.art, onQueue = {}, onOutput = {}, onEssentials = {}, volume = volume) } }
        compose.mainClock.advanceTimeBy(1_200)
        compose.runOnUiThread { volume.turn(2) }
        compose.mainClock.advanceTimeBy(900)
        val disc = size * 0.58f / 2
        assertInside(app.getString(R.string.volume_percent, (volume.level.value * 100).roundToInt()), disc)
        assertInside(sampleSnapshot().device!!.name, disc)
    }

    @Test fun theVolumesPageKeepsItsWordsOffTheArc() {
        val controls = FakeControls(sampleSnapshot())
        val volume = VolumeControl(CoroutineScope(Dispatchers.Unconfined), controls).apply { sync(0.62f) }
        compose.setContent { WatchFrame { VolumeScreen(controls, volume) } }
        compose.waitForIdle()
        val arc = size / 2 - 8f
        assertInside(app.getString(R.string.volume), arc)
        assertInside(app.getString(R.string.volume_percent, 62), arc)
        assertInside(sampleSnapshot().device!!.name, arc)
    }

    /** Every short notice is read to its end, but for the two about Spotify refusing the songs: too long at any size. */
    @Test fun aShortNoticeIsReadToItsEnd() {
        val res = app.resources
        val said = (AckErrors::class.java.fields.filter { it.type == String::class.java }.map { it.get(null) as String } +
            listOf(ActivePlayback.NO_OUTPUT, ActivePlayback.ENGINE_NEEDS_PHONE, ActivePlayback.ENGINE_SIGNED_OUT, ActivePlayback.ENGINE_PREMIUM, ActivePlayback.ENGINE_FAILED,
                ActivePlayback.NOTHING_PLAYABLE, ActivePlayback.MUSIC_ELSEWHERE, ActivePlayback.NOT_ON_WATCH))
            .map { res.getString(ErrorMessages.textFor(it)) }.distinct() +
            res.getString(R.string.orologio_no_volume) +
            res.getString(R.string.headphone_picker_unavailable) + res.getString(R.string.orologio_added_to_queue, "Un titolo molto lungo che n\u2026")
        assertTrue(said.size > 15)
        var message by mutableStateOf<String?>(null)
        compose.setContent { WatchFrame { WatchNotice(message) } }
        val cut = said.filter { words ->
            message = words
            compose.waitForIdle()
            layout(text(words)).hasVisualOverflow
        }
        assertEquals(emptyList<String>(), cut)
    }

    private fun assertWholeInHeight(words: String) {
        val node = text(words)
        val result = layout(node)
        // Asked of the line itself: a text given less room than it needs is as tall as the room.
        assertTrue("$words is ${result.multiParagraph.height} px high in ${node.boundsInRoot.height}", result.multiParagraph.height <= node.boundsInRoot.height + 1f)
    }

    @Test fun theCapsuleIsAsTallAsTheSongsTitle() {
        compose.mainClock.autoAdvance = false
        compose.setContent { WatchFrame { PlayerScreen(FakeControls(sampleSnapshot()), app.art, onQueue = {}, onOutput = {}, onEssentials = {}) } }
        compose.mainClock.advanceTimeBy(1_200)
        val title = sampleSnapshot().track!!.title
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
            .filter { it.layoutInfo.isPlaced && it.boundsInRoot.height > 0 && layout(it).layoutInput.text.text == title }
            .also { assertTrue(it.isNotEmpty()) }
            .forEach { assertTrue("${layout(it).multiParagraph.height} in ${it.boundsInRoot.height}", layout(it).multiParagraph.height <= it.boundsInRoot.height + 1f) }
    }

    @Test fun theCapsuleIsAsTallAsWhatItSays() {
        val notice = app.getString(R.string.engine_premium)
        compose.mainClock.autoAdvance = false
        compose.setContent { WatchFrame { PlayerScreen(FakeControls(null, LinkStatus.CONNECTED), app.art, onQueue = {}, onOutput = {}, onEssentials = {}, status = notice) } }
        compose.mainClock.advanceTimeBy(1_200)
        assertWholeInHeight(notice)
    }
}
