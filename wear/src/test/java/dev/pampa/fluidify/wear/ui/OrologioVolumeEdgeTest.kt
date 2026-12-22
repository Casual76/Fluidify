package dev.pampa.fluidify.wear.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.WearApp
import dev.pampa.fluidify.wear.link.LinkStatus
import dev.pampa.fluidify.wear.playback.VolumeControl
import dev.pampa.fluidify.wear.protocol.DeviceInfo
import dev.pampa.fluidify.wear.protocol.DeviceKind
import dev.pampa.fluidify.wear.screenshots.FakeControls
import dev.pampa.fluidify.wear.screenshots.WatchFrame
import dev.pampa.fluidify.wear.screenshots.sampleSnapshot
import dev.pampa.fluidify.wear.ui.player.PlayerScreen
import dev.pampa.fluidify.wear.ui.sheets.VolumeScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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

/** The volume where it cannot be turned, on the smallest watch and in French, whose notice is the longest. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class OrologioVolumeEdgeTest(private val scale: Float) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun all() = listOf(1f, 1.3f, 2f).map { arrayOf<Any>(it) }
    }

    private val size = 192

    @get:Rule(order = 0) val device = object : ExternalResource() {
        override fun before() {
            RuntimeEnvironment.setQualifiers("fr-w${size}dp-h${size}dp-small-notlong-round-watch-xhdpi-keyshidden-nonav")
            RuntimeEnvironment.setFontScale(scale)
        }
    }
    @get:Rule(order = 1) val compose = createComposeRule()

    private val app: WearApp get() = ApplicationProvider.getApplicationContext()
    private fun text(id: Int) = app.getString(id)

    /** The longest notice there is, in French: four lines on the smallest watch (review, 8). */
    @Test fun theVolumesReasonAndItsButtonsAreReadWhole() {
        val controls = FakeControls(sampleSnapshot(), LinkStatus.SIGNATURE_MISMATCH)
        val volume = VolumeControl(CoroutineScope(Dispatchers.Unconfined), controls).apply { sync(0.62f) }
        compose.setContent { WatchFrame { VolumeScreen(controls, volume) } }
        compose.waitForIdle()
        val radius = size.toFloat()
        val reason = compose.onNodeWithText(text(R.string.signature_mismatch)).fetchSemanticsNode()
        // At twice the size it is read by scrolling, as the buttons under it are reached.
        if (scale < 2f) assertEquals(reason.size.height.toFloat(), reason.boundsInRoot.height, 1f)
        repeat(5) { compose.onNode(hasScrollAction()).performTouchInput { swipeUp(durationMillis = 80) } }
        compose.waitForIdle()
        for (name in listOf(R.string.volume_down, R.string.volume_up)) {
            val disc = compose.onNodeWithContentDescription(text(name)).fetchSemanticsNode().boundsInRoot
            // Its farthest point from the middle: a circle inside a circle.
            val reach = hypot(disc.center.x - radius, disc.center.y - radius) + 24 * 2
            assertTrue("${text(name)} at $disc reaches $reach of $radius", reach <= radius)
        }
    }

    /** On the player there is no page to say it: the bezel does, as a notice, and moves nothing. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun turningTheBezelOnAFixedVolumeIsAnswered() {
        val controls = FakeControls(sampleSnapshot(device = DeviceInfo("spk", "Cassa cucina", DeviceKind.SPEAKER, volume = 0.5f, canSetVolume = false)))
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val volume = VolumeControl(scope, controls)
        var answered = 0
        scope.launch { volume.refused.collect { answered++ } }
        compose.mainClock.autoAdvance = false
        compose.setContent { WatchFrame { PlayerScreen(controls, app.art, onQueue = {}, onOutput = {}, onEssentials = {}, volume = volume) } }
        compose.mainClock.advanceTimeBy(1_200)
        compose.onRoot().performRotaryScrollInput { rotateToScrollVertically(200f) }
        compose.mainClock.advanceTimeBy(300)
        assertTrue("the bezel said nothing", answered > 0)
        assertFalse("no level is drawn for a volume that did not move", volume.visible.value)
    }
}
