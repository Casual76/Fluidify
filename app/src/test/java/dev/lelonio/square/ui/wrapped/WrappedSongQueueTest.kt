package dev.lelonio.square.ui.wrapped

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.createComposeRule
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.lelonio.square.R
import dev.lelonio.square.data.wrapped.WrappedFeed
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The song at the foot of a story is added to the queue and the stories go on (Alessio, 4/12:
 * `WRAPPED_SONG_ADDS_TO_QUEUE`); the share button is there. Synthetic stories, no network, no audio.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h800dp-mdpi")
class WrappedSongQueueTest {
    @get:Rule val compose = createComposeRule()

    private val song = WrappedFeed.Song("spotify:track:fixture", "Fixture Song", "Fixture Band", null)
    private val story = WrappedFeed.Story(
        id = "intro-1",
        title = "Your top song",
        accent = null,
        blocks = listOf(WrappedFeed.Block.Line("Your top song", style = 3, color = null)),
        song = song,
    )

    @Test fun theSongAddsToTheQueueOnceAndTheStoriesStayOpen() {
        assertTrue(WRAPPED_SONG_ADDS_TO_QUEUE)
        val played = mutableListOf<WrappedFeed.Song>()
        var dismissed = false
        lateinit var finish: (Boolean) -> Unit
        // The stories and the aurora draw every frame: the clock moves only when asked.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                // As in SquareApp: the engine's story viewer lives in the modal host (F8.99).
                val ground = rememberGlassBackdrop()
                val host = rememberFluidGlassModalHostState()
                CompositionLocalProvider(LocalGlassBackdrop provides ground, LocalFluidGlassModalHostState provides host) {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().glassBackdropSource(ground))
                        WrappedStories(
                            visible = true,
                            stories = listOf(story),
                            year = 2026,
                            onPlaySong = {},
                            onQueueSong = { track, result -> played += track; finish = result },
                            onDismiss = { dismissed = true },
                        )
                        FluidGlassModalHost(host, ground)
                    }
                }
            }
        }
        // The viewer rises from the bottom: a second of frames brings it in.
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithContentDescription(word(R.string.wrapped_share)).assertExists()
        compose.onNodeWithContentDescription(word(R.string.wrapped_queue_song, "Fixture Song")).performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle {
            assertEquals(listOf(song), played)
            assertFalse(dismissed)
        }
        val add = compose.onNodeWithContentDescription(word(R.string.wrapped_queue_song, "Fixture Song"))
        add.assertIsNotEnabled()
        compose.onNodeWithContentDescription(word(R.string.wrapped_song_queued, "Fixture Song")).assertDoesNotExist()
        compose.runOnIdle { finish(false) }
        compose.mainClock.advanceTimeByFrame()
        add.assertIsEnabled().performClick()
        compose.runOnIdle { finish(true) }
        compose.mainClock.advanceTimeByFrame()
        // Once the queue confirms, the pill is announced and cannot add a duplicate.
        compose.onNodeWithContentDescription(word(R.string.wrapped_song_queued, "Fixture Song")).assertIsNotEnabled()
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle {
            assertEquals(listOf(song, song), played)
            assertFalse(dismissed)
        }
    }

    @Test fun inkReachesTextContrastAcrossTheFullGrayScale() {
        for (shade in 0..255) {
            val ground = Color(shade, shade, shade)
            val ink = wrappedStoryInk(ground)
            val bright = maxOf(ground.luminance(), ink.luminance()) + 0.05f
            val dark = minOf(ground.luminance(), ink.luminance()) + 0.05f
            assertTrue(bright / dark >= 4.5f)
        }
        assertEquals(Color.Black, wrappedStoryInk(Color(0xFF888888)))
    }

    @Test fun theSharedFileIsNamedByYearAndStoryOnly() {
        assertEquals("Wrapped-2026-intro-1.png", WrappedShare.fileName(2026, story))
        assertEquals("Wrapped-2026-story.png", WrappedShare.fileName(2026, story.copy(id = "///")))
        assertEquals(WrappedShare.MIME, "image/png")
    }

    private fun word(id: Int, vararg args: Any): String =
        RuntimeEnvironment.getApplication().getString(id, *args)
}
