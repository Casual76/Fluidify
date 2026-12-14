package dev.lelonio.square.ui.theme

import android.app.Application
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Queue
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeAction
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeState
import dev.antigravity.fluidengine.ui.fluid.fluidSwipeActions
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSwipeState
import dev.lelonio.square.captureForPixels
import dev.lelonio.square.ui.components.seeThroughSwipe
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * FY-56: `colorScheme.background` is what the engine's veils fade towards, so it has to be the
 * page's opaque floor on every side — a transparent value is RGB black and drew a grey band under
 * the top bar on the light side.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class SquareThemeBackgroundTest {
    @get:Rule val compose = createComposeRule()

    private fun backgroundAndFloor(darkTheme: Boolean, amoled: Boolean): Pair<Color, Color> {
        var background = Color.Unspecified
        var floor = Color.Unspecified
        compose.setContent {
            SquareTheme(darkTheme = darkTheme, amoled = amoled, systemBars = false) {
                background = MaterialTheme.colorScheme.background
                floor = pageFloor
            }
        }
        compose.waitForIdle()
        return background to floor
    }

    @Test fun lightBackgroundIsTheOpaquePaperFloor() {
        val (background, floor) = backgroundAndFloor(darkTheme = false, amoled = false)
        assertEquals(1f, background.alpha)
        assertEquals(floor, background)
        assertEquals(Color(0xFFF1F2F6), background)
    }

    @Test fun darkBackgroundIsTheOpaqueNearBlackFloor() {
        val (background, floor) = backgroundAndFloor(darkTheme = true, amoled = false)
        assertEquals(1f, background.alpha)
        assertEquals(floor, background)
        assertEquals(Color(0xFF0A0A0C), background)
    }

    @Test fun amoledBackgroundIsOpaqueTrueBlack() {
        val (background, floor) = backgroundAndFloor(darkTheme = true, amoled = true)
        assertEquals(1f, background.alpha)
        assertEquals(floor, background)
        assertEquals(Color.Black, background)
    }

    @Test fun amoledIsIgnoredOnTheLightSide() {
        val (background, floor) = backgroundAndFloor(darkTheme = false, amoled = true)
        assertEquals(floor, background)
        assertEquals(Color(0xFFF1F2F6), background)
    }

    @Test fun aSelfPaintedPageKeepsAnOpaqueFloorForItsOwnSide() {
        var background = Color.Unspecified
        var floor = Color.Unspecified
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                SelfPaintedPage(ground = Color(0xFF301A10)) {
                    background = MaterialTheme.colorScheme.background
                    floor = pageFloor
                }
            }
        }
        compose.waitForIdle()
        assertEquals(1f, background.alpha)
        assertEquals(floor, background)
        assertEquals(Color(0xFF0A0A0C), background)
    }

    /**
     * The queue row lays no paint of its own while it moves: whatever stands behind it — here a
     * stand-in for the blurred cover — still shows across the row, rather than the opaque surface
     * the engine gives a row of a list group.
     *
     * Read *during* a drag, the finger still down. At rest the engine draws no ground at all,
     * whatever the fill, so a still row proves nothing; and the row is the app's own
     * [seeThroughSwipe], the one the record pages and the search use, so taking its transparent fill
     * away turns this red. [theEngineDefaultFillIsOpaqueMidDrag] is the control: the same drag with
     * the engine's default fill must paint over the cover, or this drag never moved the row.
     */
    @Test fun swipeToQueueRowDoesNotPaintTheOpaqueBackground() {
        val pixel = rowPixelMidDrag { state, action -> Modifier.seeThroughSwipe(state, endAction = action) }
        // Only the held row's veil (7 % of the ink) between the eye and the cover.
        assertNear(cover, pixel, tolerance = 28)
    }

    @Test fun theEngineDefaultFillIsOpaqueMidDrag() {
        val pixel = rowPixelMidDrag { state, action -> Modifier.fluidSwipeActions(state, endAction = action) }
        val green = (pixel shr 8) and 0xFF
        // The cover's green is 0x30; the group's surface on the light side is near white.
        assertTrue("the default fill should cover the stage mid-drag, got #${Integer.toHexString(pixel)}", green > 0xB0)
    }

    private val cover = Color(0xFFE0305A)

    /** A row over [cover], dragged a fifth of its width towards the start and held: the colour a quarter in. */
    private fun rowPixelMidDrag(swipe: @Composable (FluidSwipeState, FluidSwipeAction) -> Modifier): Int {
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                Box(
                    Modifier
                        .size(200.dp, 60.dp)
                        .testTag("stage")
                        .background(cover),
                ) {
                    val state = rememberFluidSwipeState()
                    val queueAction = FluidSwipeAction(
                        label = "Queue",
                        icon = PhosphorIcons.Regular.Queue,
                        color = MaterialTheme.colorScheme.primary,
                    ) {}
                    Box(
                        Modifier
                            .fillMaxSize()
                            .testTag("row")
                            .then(swipe(state, queueAction)),
                    ) { Text("") }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("row").performTouchInput {
            down(center)
            // Past the touch slop and well short of the full swipe; the finger stays down.
            val step = width / 5f / 5f
            repeat(5) { moveBy(Offset(-step, 0f)) }
        }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        val file = File("build/fluidify-fy56/swipe-to-queue-row.png")
        file.parentFile!!.mkdirs()
        compose.onNodeWithTag("stage").captureForPixels(file.path)
        val bitmap = requireNotNull(BitmapFactory.decodeFile(file.path))
        try {
            return bitmap.getPixel(bitmap.width / 4, bitmap.height / 2)
        } finally {
            bitmap.recycle()
            compose.onNodeWithTag("row").performTouchInput { up() }
        }
    }

    private fun assertNear(expected: Color, actual: Int, tolerance: Int) {
        val want = expected.toArgb()
        for (shift in intArrayOf(16, 8, 0)) {
            val a = (want shr shift) and 0xFF
            val b = (actual shr shift) and 0xFF
            assertTrue(
                "expected about #${Integer.toHexString(want)}, got #${Integer.toHexString(actual)}",
                kotlin.math.abs(a - b) <= tolerance,
            )
        }
    }
}
