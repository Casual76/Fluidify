// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Salto Estetico in the player: the two views of the panel as the engine's glass tabs, and the
 * track's own commands (radio, queue, playlist) as one glass group.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w400dp-h800dp-mdpi")
class SaltoPlayerControlsTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Composable private fun Host(fontScale: Float = 1f, content: @Composable () -> Unit) {
        SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
            val backdrop = rememberGlassBackdrop()
            val density = androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(
                LocalGlassBackdrop provides backdrop,
                LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
                androidx.compose.ui.platform.LocalDensity provides
                    androidx.compose.ui.unit.Density(density.density, fontScale),
            ) {
                Box(Modifier.requiredSize(400.dp, 800.dp)) { content() }
            }
        }
    }

    private fun tab(label: String) = compose.onNode(
        hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and
            hasAnyAncestor(hasTestTag("player-panel-tabs")),
    )

    private fun mountPanel(start: PlayerPanel, fontScale: Float = 1f): MutableList<PlayerPanel> {
        val panel = mutableStateOf(start)
        val chosen = mutableListOf<PlayerPanel>()
        compose.setContent {
            Host(fontScale) {
                PlayerPanelSection(
                    panel = panel.value,
                    onSelect = { chosen += it; panel.value = it },
                    queue = emptyList(),
                    lyrics = null,
                    lyricsLoading = false,
                    positionMs = androidx.compose.runtime.remember { mutableStateOf(0L) },
                    onPlayQueueItem = {},
                    onSeek = {},
                )
            }
        }
        return chosen
    }

    @Test fun `the two views are glass tabs, named by their words, and switch`() {
        val chosen = mountPanel(PlayerPanel.NONE)
        val cover = context.getString(R.string.cover)
        val lyrics = context.getString(R.string.lyrics)
        tab(cover).assertIsSelected()
        tab(lyrics).assertIsNotSelected()
        // The glyph beside the word has no name of its own: TalkBack reads the word once.
        assertEquals(listOf(lyrics), tab(lyrics).fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text })
        assertEquals(false, SemanticsProperties.ContentDescription in tab(lyrics).fetchSemanticsNode().config)

        tab(lyrics).performClick()
        compose.runOnIdle { assertEquals(listOf(PlayerPanel.LYRICS), chosen) }
        tab(lyrics).assertIsSelected()
        tab(cover).assertIsNotSelected()

        // The view already shown does nothing, as with the segmented control before.
        tab(lyrics).performClick()
        compose.runOnIdle { assertEquals(listOf(PlayerPanel.LYRICS), chosen) }

        tab(cover).performClick()
        compose.runOnIdle { assertEquals(listOf(PlayerPanel.LYRICS, PlayerPanel.NONE), chosen) }
        tab(cover).assertIsSelected()
    }

    @Test fun `Info has the only selection while credits are open`() {
        val chosen = mountPanel(PlayerPanel.NONE)
        val info = tab(context.getString(R.string.info_panel))
        info.assertIsNotSelected().performClick()
        compose.runOnIdle { assertEquals(listOf(PlayerPanel.INFO), chosen) }
        tab(context.getString(R.string.cover)).assertIsNotSelected()
        info.assertIsSelected()
        tab(context.getString(R.string.cover)).performClick()
        compose.runOnIdle { assertEquals(listOf(PlayerPanel.INFO, PlayerPanel.NONE), chosen) }
        info.assertIsNotSelected()
    }

    /** Where the words do not fit the glyphs stay alone (G2-42), and the words stay their names. */
    @Test fun `the tabs keep their names at twice the text size`() {
        mountPanel(PlayerPanel.LYRICS, fontScale = 2f)
        fun named(label: Int) = compose.onNode(
            (androidx.compose.ui.test.hasContentDescription(context.getString(label)) or hasText(context.getString(label))) and
                SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab),
        )
        named(R.string.lyrics).assertIsSelected()
        named(R.string.cover).assertIsNotSelected()
        named(R.string.info_panel).assertIsNotSelected()
    }

    @Test fun `the track's commands are one group, and the two that open a panel are switches`() {
        val queueOpen = mutableStateOf(false)
        val playlistOpen = mutableStateOf(false)
        var radios = 0
        compose.setContent {
            Host {
                TrackActionsGroup(
                    onRadio = { radios++ },
                    queueOpen = queueOpen.value,
                    onToggleQueue = { queueOpen.value = !queueOpen.value },
                    playlistEditAvailable = true,
                    playlistOpen = playlistOpen.value,
                    inLikedSongs = false,
                    alreadySaved = false,
                    onTogglePlaylist = { playlistOpen.value = !playlistOpen.value },
                )
            }
        }
        fun item(label: Int) = compose.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(context.getString(label))) and
                hasAnyAncestor(hasTestTag("player-track-actions")),
        )
        item(R.string.radio).performClick()
        compose.runOnIdle { assertEquals(1, radios) }
        // A plain command, not a switch.
        assertEquals(false, SemanticsProperties.ToggleableState in item(R.string.radio).fetchSemanticsNode().config)

        item(R.string.queue).assertIsOff().performClick()
        item(R.string.queue).assertIsOn()
        // A second press closes the panel it opened.
        item(R.string.queue).performClick()
        item(R.string.queue).assertIsOff()

        item(R.string.add_to_playlist).assertIsOff().performClick()
        item(R.string.add_to_playlist).assertIsOn()
    }

    @Test fun `the playlist command says where the track already is, and the radio can be missing`() {
        val liked = mutableStateOf(true)
        compose.setContent {
            Host {
                TrackActionsGroup(
                    onRadio = null,
                    queueOpen = false,
                    onToggleQueue = {},
                    playlistEditAvailable = true,
                    playlistOpen = false,
                    inLikedSongs = liked.value,
                    alreadySaved = !liked.value,
                    onTogglePlaylist = {},
                )
            }
        }
        compose.onNodeWithContentDescription(context.getString(R.string.radio)).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.liked_songs)).assertExists()
        compose.runOnIdle { liked.value = false }
        compose.onNodeWithContentDescription(context.getString(R.string.in_a_playlist)).assertExists()
    }
}
