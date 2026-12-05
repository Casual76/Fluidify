package dev.lelonio.square.ui.wrapped

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import androidx.core.view.WindowCompat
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
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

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

    @Test
    @Config(sdk = [35])
    fun bothBarsReturnToTheDarkTheme() = checkStoryBars(darkTheme = true, ground = 0xFF888888)

    @Test
    @Config(sdk = [35])
    fun bothBarsReturnToTheLightTheme() = checkStoryBars(darkTheme = false, ground = GROUND_FALLBACK)

    private fun checkStoryBars(darkTheme: Boolean, ground: Long) {
        val activity = compose.activity
        val seed = mutableStateOf<Color?>(null)
        val visible = mutableStateOf(true)
        val stories = listOf(story.copy(ground = ground))
        val close = compose.onNodeWithContentDescription(word(R.string.wrapped_close))
        compose.runOnUiThread { activity.enableEdgeToEdge() }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            SquareTheme(seed = seed.value, darkTheme = darkTheme, amoled = false) {
                val backdrop = rememberGlassBackdrop()
                val host = rememberFluidGlassModalHostState()
                CompositionLocalProvider(LocalGlassBackdrop provides backdrop, LocalFluidGlassModalHostState provides host) {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().glassBackdropSource(backdrop))
                        WrappedStories(
                            visible = visible.value,
                            stories = stories,
                            year = 2026,
                            onPlaySong = {},
                            onDismiss = { visible.value = false },
                        )
                        FluidGlassModalHost(host, backdrop)
                    }
                }
            }
        }

        fun checkBars(viewerOpen: Boolean) {
            // The portal needs a layout pass before its entrance animation can run.
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(1_000)
            if (viewerOpen) close.assertExists() else close.assertDoesNotExist()
            val darkIcons = if (viewerOpen) darkTheme else !darkTheme
            compose.runOnIdle {
                val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                assertEquals("Status bar", darkIcons, bars.isAppearanceLightStatusBars)
                assertEquals("Navigation bar", darkIcons, bars.isAppearanceLightNavigationBars)
            }
        }

        checkBars(viewerOpen = true)
        // A new artwork accent recomposes SquareTheme while the story still covers the page.
        compose.runOnIdle { seed.value = Color.Red }
        checkBars(viewerOpen = true)
        close.performClick()
        checkBars(viewerOpen = false)
    }

    @Test fun theSharedFileIsNamedByYearAndStoryOnly() {
        assertEquals("Wrapped-2026-intro-1.png", WrappedShare.fileName(2026, story))
        assertEquals("Wrapped-2026-story.png", WrappedShare.fileName(2026, story.copy(id = "///")))
        assertEquals(WrappedShare.MIME, "image/png")
    }

    private fun word(id: Int, vararg args: Any): String =
        RuntimeEnvironment.getApplication().getString(id, *args)
}
