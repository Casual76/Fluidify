package dev.lelonio.square.ui.home

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidSkeletonDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Ricontrollo dei componenti (minore): the home page's shared breath, mounted. [SkeletonBreathTest] checks only the
 * curve; this checks the loop behind it: it holds still at the engine's resting opacity with animations off, and it
 * stops when the last placeholder leaves the screen, so nothing keeps the render thread awake.
 *
 * The level comes off the wall clock, so it is not compared between frames: the loop is seen at work by a value it
 * can never write (a sentinel) being written over on the next frame, and seen stopped by the sentinel staying.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h800dp-mdpi")
class SkeletonBreathComposeTest {
    @get:Rule val compose = createComposeRule()

    private val motion = mutableStateOf(FluidMotionPolicy.Default)
    private val sections = mutableStateOf(2)
    private lateinit var breath: SkeletonBreath

    @Before fun holdTheClock() {
        // The loop is endless while it runs: with the clock moving on its own the test would never be idle.
        compose.mainClock.autoAdvance = false
    }

    private fun show() {
        compose.setContent {
            CompositionLocalProvider(LocalFluidMotionPolicy provides motion.value) {
                breath = rememberSkeletonBreath()
                Column {
                    repeat(sections.value) {
                        SkeletonSection(breath, tileWidth = 40.dp, tileHeight = 40.dp)
                    }
                }
            }
        }
        frames()
    }

    /** Frame by frame, idle after each: `advanceTimeByFrame` alone does not recompose after a change in `runOnIdle`. */
    private fun frames(count: Int = 6) = repeat(count) {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    /** Whether the loop is writing the level: a value it never writes, and a few frames. */
    private fun breathing(): Boolean {
        compose.runOnIdle { breath.level = Sentinel }
        frames()
        return compose.runOnIdle { breath.level != Sentinel }
    }

    @Test fun itBreathesWhileAPlaceholderIsOnScreen() {
        show()
        assertTrue("no breath with two sections on screen", breathing())
        val level = compose.runOnIdle { breath.level }
        assertTrue("level $level outside the breath", level in 0f..1f)
    }

    @Test fun withAnimationsOffItHoldsStillAtTheRestingOpacity() {
        motion.value = FluidMotionPolicy(durationScale = 0f)
        show()
        assertEquals(-1f, compose.runOnIdle { breath.level }, 0f)
        assertEquals(FluidSkeletonDefaults.RestAlpha, skeletonAlphaAt(compose.runOnIdle { breath.level }), 0f)
        assertTrue("breathing with animations off", !breathing())
    }

    @Test fun turningAnimationsOffStopsABreathAlreadyGoing() {
        show()
        assertTrue(breathing())
        compose.runOnIdle { motion.value = FluidMotionPolicy(durationScale = 0f) }
        frames()
        assertEquals("not back at rest", FluidSkeletonDefaults.RestAlpha, skeletonAlphaAt(compose.runOnIdle { breath.level }), 0f)
        assertTrue("still breathing with animations off", !breathing())
    }

    @Test fun itStopsWhenTheLastPlaceholderLeaves() {
        show()
        assertTrue(breathing())
        compose.runOnIdle { sections.value = 1 }
        frames()
        assertEquals(1, compose.runOnIdle { breath.users })
        assertTrue("one section left on screen, and no breath", breathing())
        compose.runOnIdle { sections.value = 0 }
        frames()
        assertEquals(0, compose.runOnIdle { breath.users })
        assertTrue("breathing with nothing on screen", !breathing())
        // And it starts again with a placeholder back.
        compose.runOnIdle { sections.value = 1 }
        frames()
        assertTrue("no breath for the placeholder back on screen", breathing())
    }

    private companion object {
        const val Sentinel = 7f
    }
}
