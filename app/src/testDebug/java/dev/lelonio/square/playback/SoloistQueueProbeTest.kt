// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.playback.soloist.SoloistMessages
import dev.lelonio.square.playback.soloist.SoloistPlayRequest
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [35])
class SoloistQueueProbeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun switchChangesOnlyTheNextInternalPlay() {
        val request = SoloistPlayRequest(listOf("spotify:track:one", "spotify:track:two"), 1, 12345, false)
        fun play() = SoloistMessages.connectPlay(request, SoloistQueueProbe.linkTrack)
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                CompositionLocalProvider(LocalGlassBackdrop provides rememberGlassBackdrop()) {
                    SoloistQueueProbe.Row()
                }
            }
        }
        val row = compose.onNodeWithText(RuntimeEnvironment.getApplication().getString(R.string.soloist_probe_track_link))
        assertTrue("context://spotify:track:two" in play())
        row.performClick()
        try {
            assertFalse("context://" in play())
            assertTrue("spotify:track:one" in play())
        } finally {
            row.performClick()
        }
        assertTrue("context://spotify:track:two" in play())
    }
}
