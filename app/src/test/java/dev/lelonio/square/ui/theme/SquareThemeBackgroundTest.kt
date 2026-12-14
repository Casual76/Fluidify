package dev.lelonio.square.ui.theme

import android.app.Application
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Queue
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeAction
import dev.antigravity.fluidengine.ui.fluid.fluidSwipeActions
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSwipeState
import dev.lelonio.square.captureForPixels
import java.io.File
import org.junit.Assert.assertEquals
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
     * The queue row lays no paint of its own: whatever stands behind it — here a stand-in for the
     * blurred cover — still shows across the row, rather than the theme's now-opaque floor.
     */
    @Test fun swipeToQueueRowDoesNotPaintTheOpaqueBackground() {
        val cover = Color(0xFFE0305A)
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                Box(
                    Modifier
                        .size(200.dp, 60.dp)
                        .testTag("stage")
                        .background(cover),
                ) {
                    val swipe = rememberFluidSwipeState()
                    val queueAction = FluidSwipeAction(
                        label = "Queue",
                        icon = PhosphorIcons.Regular.Queue,
                        color = MaterialTheme.colorScheme.primary,
                    ) {}
                    Box(
                        Modifier
                            .fillMaxSize()
                            .fluidSwipeActions(
                                state = swipe,
                                endAction = queueAction,
                                fill = Color.Transparent,
                            ),
                    ) { Text("") }
                }
            }
        }
        compose.waitForIdle()
        val file = File("build/fluidify-fy56/swipe-to-queue-row.png")
        file.parentFile!!.mkdirs()
        compose.onNodeWithTag("stage").captureForPixels(file.path)
        val bitmap = requireNotNull(BitmapFactory.decodeFile(file.path))
        try {
            // The middle of the row, and a point near its start: both are the cover, not the floor.
            assertEquals(cover.toArgb(), bitmap.getPixel(bitmap.width / 2, bitmap.height / 2))
            assertEquals(cover.toArgb(), bitmap.getPixel(bitmap.width / 8, bitmap.height / 2))
        } finally {
            bitmap.recycle()
        }
    }
}
