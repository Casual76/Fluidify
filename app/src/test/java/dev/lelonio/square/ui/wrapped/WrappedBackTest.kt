package dev.lelonio.square.ui.wrapped

import android.app.Application
import android.content.res.Configuration
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidStoriesTags
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.lelonio.square.R
import dev.lelonio.square.data.wrapped.WrappedFeed
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w800dp-h1200dp-port-mdpi")
class WrappedBackTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun portraitWhilePlayingOrPaused() = assertBackClosesWrapped()

    @Test
    @Config(qualifiers = "w1200dp-h800dp-land-mdpi")
    fun landscapeWhilePlayingOrPaused() = assertBackClosesWrapped()

    @Test fun rotatedToLandscapeWhilePaused() = assertBackClosesWrapped(rotateWhilePaused = true)

    private fun assertBackClosesWrapped(rotateWhilePaused: Boolean = false) {
        val visible = mutableStateOf(false)
        var closed = 0
        var parentBacks = 0
        val stories = listOf(
            WrappedFeed.Story(id = "intro", title = "Wrapped", accent = null, blocks = emptyList(), song = null),
        )
        compose.mainClock.autoAdvance = false
        compose.setContent {
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                val host = rememberFluidGlassModalHostState()
                val navigation = rememberNavController()
                CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
                    Box(Modifier.fillMaxSize()) {
                        BackHandler { parentBacks++ }
                        FluidNavHost(navigation, startDestination = "home") {
                            composable("home") {
                                WrappedStories(
                                    visible = visible.value,
                                    stories = stories,
                                    year = 2026,
                                    onPlaySong = {},
                                    onDismiss = { closed++; visible.value = false },
                                )
                            }
                        }
                        FluidGlassModalHost(host, backdrop = null)
                    }
                }
            }
        }

        for (paused in listOf(false, true)) {
            compose.runOnIdle { visible.value = true }
            settle()
            val close = compose.onNodeWithTag(FluidStoriesTags.Close)
            close.assertExists()
            if (paused) {
                compose.onNodeWithTag(FluidStoriesTags.Pause).performClick()
                settle(32)
                if (rotateWhilePaused) rotateToLandscape()
                compose.onNodeWithContentDescription(compose.activity.getString(R.string.wrapped_resume)).assertExists()
            }
            val dispatcher = compose.activity.onBackPressedDispatcher
            compose.runOnIdle {
                dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 300f, 0f, BackEventCompat.EDGE_LEFT))
                dispatcher.dispatchOnBackProgressed(BackEventCompat(100f, 300f, .5f, BackEventCompat.EDGE_LEFT))
            }
            settle(32)
            compose.runOnIdle { dispatcher.dispatchOnBackCancelled() }
            settle(32)
            close.assertExists()
            compose.runOnIdle {
                if (paused) {
                    dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 300f, 0f, BackEventCompat.EDGE_LEFT))
                    dispatcher.dispatchOnBackProgressed(BackEventCompat(100f, 300f, .5f, BackEventCompat.EDGE_LEFT))
                }
                dispatcher.onBackPressed()
            }
            settle()
            assertEquals(if (paused) 2 else 1, closed)
            assertEquals(0, parentBacks)
            close.assertDoesNotExist()
        }
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(1, parentBacks)
    }

    private fun rotateToLandscape() {
        val activity = compose.activity
        val config = Configuration(activity.resources.configuration).apply {
            orientation = Configuration.ORIENTATION_LANDSCAPE
            val width = screenWidthDp
            screenWidthDp = screenHeightDp
            screenHeightDp = width
        }
        compose.runOnIdle {
            activity.onConfigurationChanged(config)
            activity.window.decorView.dispatchConfigurationChanged(config)
        }
        settle()
    }

    private fun settle(millis: Long = 1_000) {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(millis)
        compose.waitForIdle()
    }
}
