// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.ui.holdsFiles
import dev.lelonio.square.ui.theme.SquareTheme
import dev.pampa.fluidify.wear.protocol.WatchDownloadOwner
import dev.pampa.fluidify.wear.protocol.WatchDownloads
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F-14, G3-04: what a second tap cannot put back asks first. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h800dp-mdpi")
class AskedActionsUiTest {
    @get:Rule val compose = createComposeRule()
    private var confirmed = 0

    private fun show() = compose.setContent {
        val backdrop = rememberGlassBackdrop()
        val modal = rememberFluidGlassModalHostState()
        SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
            CompositionLocalProvider(LocalGlassBackdrop provides backdrop, LocalFluidGlassModalHostState provides modal,
                LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                Box {
                    AskedActionRow(label = "Leave", question = "Really?", what = "This is lost.") { confirmed++ }
                    FluidGlassModalHost(modal, backdrop)
                }
            }
        }
    }

    @Test fun theFirstTapAsksAndSaysWhatIsLost() {
        show()
        compose.onNodeWithText("Leave").performClick()
        compose.onNodeWithText("Really?").assertIsDisplayed()
        compose.onNodeWithText("This is lost.").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, confirmed) }
        compose.onNodeWithText(androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
            .getString(dev.lelonio.square.R.string.cancel)).performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(0, confirmed) }
        compose.onNodeWithText("Really?").assertDoesNotExist()
    }

    @Test fun theSecondTapDoesItOnce() {
        show()
        compose.onNodeWithText("Leave").performClick()
        compose.waitForIdle()
        val yes = compose.onAllNodes(androidx.compose.ui.test.hasText("Leave"))[1]
        yes.performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(1, confirmed) }
    }

    @Test fun theWatchIsAskedAboutOnlyWhenItAlreadyHasSongs() {
        val watch = WatchDownloads(owners = listOf(
            WatchDownloadOwner("spotify:playlist:full", "Full", tracks = 24, done = 24),
            WatchDownloadOwner("spotify:playlist:waiting", "Waiting", tracks = 24, done = 0),
        ))
        assertTrue(holdsFiles(watch, "spotify:playlist:full"))
        assertFalse(holdsFiles(watch, "spotify:playlist:waiting"))
        assertFalse(holdsFiles(watch, "spotify:playlist:other"))
        assertFalse(holdsFiles(null, "spotify:playlist:full"))
    }
}
