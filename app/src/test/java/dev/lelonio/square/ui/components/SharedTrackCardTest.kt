// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.components

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** D-1: the card of a shared song shows both its answers, whole, in every window and at every size of text. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class SharedTrackCardTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var title by mutableStateOf(SHORT)
    private var text by mutableStateOf(1f)
    private val pressed = mutableListOf<String>()

    private fun show() = compose.setContent {
        SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
            val backdrop = rememberGlassBackdrop()
            val modal = rememberFluidGlassModalHostState()
            CompositionLocalProvider(LocalGlassBackdrop provides backdrop, LocalFluidGlassModalHostState provides modal,
                LocalFluidMotionPolicy provides FluidMotionPolicy(0f), LocalDensity provides Density(1f, text)) {
                Box(Modifier.fillMaxSize()) {
                    SharedTrackCard(true, CatalogTrack("spotify:track:1", title, "Artista", album = "Album"),
                        onPlay = { pressed += "play" }, onAddToPlaylist = { pressed += "add" }, onDismiss = {})
                    FluidGlassModalHost(modal, backdrop)
                }
            }
        }
    }

    private fun bothWhole() {
        show()
        for (scale in listOf(1f, 1.3f, 2f)) for (name in listOf(SHORT, LONG)) {
            compose.runOnIdle { text = scale; title = name }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(1_500)
            compose.waitForIdle()
            val at = "text $scale, «$name»"
            val window = compose.onAllNodes(isRoot()).fetchSemanticsNodes().first().boundsInRoot
            for (id in listOf(R.string.play, R.string.add_to_playlist)) {
                val button = compose.onNode(hasText(context.getString(id)) and hasClickAction()).fetchSemanticsNode()
                // What is seen of it, and what there is of it.
                assertEquals("$at: seen of ${context.getString(id)}", button.size.height.toFloat(), button.boundsInRoot.height, 1f)
                assertTrue("$at: ${button.size}", button.size.height >= 48)
                assertTrue("$at: ${button.boundsInRoot} in $window",
                    button.boundsInRoot.top >= window.top && button.boundsInRoot.bottom <= window.bottom)
            }
            assertTrue("$at: no cover", compose.onNodeWithTag("shared-cover").fetchSemanticsNode().size.height >= 96)
            // The words that do not fit are a scroll away, and the answers stay.
            compose.onNodeWithText("Album").performScrollTo()
        }
        for (id in listOf(R.string.play, R.string.add_to_playlist)) compose.onNodeWithText(context.getString(id)).performClick()
        compose.runOnIdle { assertEquals(listOf("play", "add"), pressed) }
    }

    @Test @Config(qualifiers = "it-w360dp-h780dp-mdpi") fun aPhone() = bothWhole()
    @Test @Config(qualifiers = "it-w384dp-h832dp-mdpi") fun aTallerPhone() = bothWhole()
    @Test @Config(qualifiers = "it-w780dp-h360dp-land-mdpi") fun aPhoneLyingDown() = bothWhole()
    @Test @Config(qualifiers = "it-w1280dp-h800dp-land-mdpi") fun aTablet() = bothWhole()

    /** Only as much as it has to: with the room for it the cover is as wide as the card, as it was. */
    @Test @Config(qualifiers = "it-w412dp-h915dp-mdpi") fun withTheRoomForItTheCoverIsWhole() {
        show()
        compose.waitForIdle()
        val cover = compose.onNodeWithTag("shared-cover").fetchSemanticsNode().size
        val button = compose.onNode(hasText(context.getString(R.string.play)) and hasClickAction()).fetchSemanticsNode().size
        assertEquals(button.width, cover.width)
        assertEquals(cover.width, cover.height)
    }

    private companion object {
        const val SHORT = "Titolo"
        const val LONG = "Una canzone dal titolo piuttosto lungo"
    }
}
