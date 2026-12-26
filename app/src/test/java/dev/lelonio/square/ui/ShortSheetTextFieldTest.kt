// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidPromptAlert
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.FriendListen
import dev.lelonio.square.ui.airpods.AirPodsSettingsPage
import dev.lelonio.square.ui.airpods.AirPodsSettingsPages
import dev.lelonio.square.ui.airpods.uiFixture
import dev.lelonio.square.ui.components.FriendsPanel
import dev.lelonio.square.ui.player.AddToPlaylistSheet
import dev.lelonio.square.ui.settings.I10WebApiAccess
import dev.lelonio.square.ui.settings.I10WebApiRequest
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Engine 4.0.1 single-line clearable text fields (`FluidTextField` and `FluidExpandableSearch`)
 * throw `IllegalArgumentException` if their container leaves less height than their minimum height
 * (40 dp / 48 dp) instead of scrolling — e.g. at 200% font scale or when the keyboard opens on a
 * short window (`imePadding()` inside `FluidGlassModalHost` / `FluidGlassSheet`).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [36],
    application = SquareApplication::class,
    qualifiers = "it-rIT-w360dp-h480dp-mdpi",
    shadows = [SquareAppPlayerTest.NoStartup::class],
)
class ShortSheetTextFieldTest {
    @get:Rule val compose = createComposeRule()

    private val friends = List(4) {
        FriendListen("u$it", "Amico $it", null, "spotify:track:$it", "Canzone $it", "Banda $it", null, "", 0L)
    }
    private val playlists = List(6) {
        CatalogPlaylist("spotify:playlist:$it", "Playlist $it", editable = true)
    }

    private fun mount(fontScale: Float = 2f, content: @Composable () -> Unit): View {
        lateinit var root: View
        compose.setContent {
            root = LocalView.current
            val ground = rememberGlassBackdrop()
            val modal = rememberFluidGlassModalHostState()
            val density = LocalDensity.current
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                CompositionLocalProvider(
                    LocalGlassBackdrop provides ground,
                    LocalFluidGlassModalHostState provides modal,
                    LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
                    LocalDensity provides Density(density.density, fontScale),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        content()
                        FluidGlassModalHost(modal, ground)
                    }
                }
            }
        }
        compose.waitForIdle()
        return root
    }

    private fun setKeyboard(root: View, heightDp: Int) {
        compose.runOnIdle {
            val imePx = (heightDp * root.resources.displayMetrics.density).toInt()
            ViewCompat.dispatchApplyWindowInsets(
                root,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, imePx))
                    .setVisible(WindowInsetsCompat.Type.ime(), heightDp > 0)
                    .build(),
            )
        }
        compose.waitForIdle()
    }

    private fun openKeyboard(root: View, heightDp: Int) = setKeyboard(root, heightDp)

    /**
     * `FriendsPanel` with friends present on a 480 dp window (`lowWindow == false`) at 200% font
     * scale when the keyboard opens: without scrolling, `FluidTextField` gets < 40 dp and crashes.
     */
    @Test fun friendsPanelScrollsWhenKeyboardLeavesLittleRoomAt200Percent() {
        val root = mount(fontScale = 2f) {
            FriendsPanel(
                visible = true,
                friends = friends,
                onOpenTrack = {},
                onDismiss = {},
                addState = MainViewModel.AddFriend.ERROR,
            )
        }
        openKeyboard(root, heightDp = 280)
        compose.onNode(hasSetTextAction()).performScrollTo().performTextInput("marta")
    }

    /**
     * At 800 dp and 200% font scale, `FriendsPanel` starts with `whole == false` (~592 dp / 2 >= 280 dp)
     * and flips to `whole == true` when the keyboard rises (~358 dp / 2 < 280 dp), then back to `false`
     * when the keyboard closes. Keeping one call site for `AddFriendField` preserves both text and focus.
     */
    @Test
    @Config(qualifiers = "it-rIT-w360dp-h800dp-mdpi")
    fun friendsPanelKeepsTextAndFocusWhenKeyboardTogglesWholeScroll() {
        val root = mount(fontScale = 2f) {
            FriendsPanel(
                visible = true,
                friends = friends,
                onOpenTrack = {},
                onDismiss = {},
                addState = MainViewModel.AddFriend.IDLE,
            )
        }
        compose.onNode(hasSetTextAction()).performScrollTo().performClick()
        compose.onNode(hasSetTextAction()).performTextInput("marta")
        compose.onNode(hasSetTextAction()).assertIsFocused().assertTextContains("marta")

        setKeyboard(root, heightDp = 300)
        compose.onNode(hasSetTextAction()).assertIsFocused().assertTextContains("marta")

        setKeyboard(root, heightDp = 0)
        compose.onNode(hasSetTextAction()).assertIsFocused().assertTextContains("marta")
    }

    /**
     * Same threshold crossing on `AddToPlaylistSheet` at 800 dp and 200% font scale: `scrollWhole`
     * flips `false -> true -> false` across keyboard open and close without losing query text or focus.
     */
    @Test
    @Config(qualifiers = "it-rIT-w360dp-h800dp-mdpi")
    fun addToPlaylistSheetKeepsTextAndFocusWhenKeyboardTogglesWholeScroll() {
        val root = mount(fontScale = 2f) {
            AddToPlaylistSheet(
                state = MainViewModel.AddToPlaylistState(
                    open = true,
                    trackUri = "spotify:track:1",
                    trackTitle = "Una canzone dal titolo molto lungo",
                    playlists = playlists,
                ),
                onSelect = {},
                onDismiss = {},
                onCreate = {},
            )
        }
        compose.onNode(hasSetTextAction()).performScrollTo().performClick()
        compose.onNode(hasSetTextAction()).performTextInput("3")
        compose.onNode(hasSetTextAction()).assertIsFocused().assertTextContains("3")
        compose.onNodeWithText("Playlist 3").assertExists()
        compose.onNodeWithText("Playlist 0").assertDoesNotExist()

        setKeyboard(root, heightDp = 360)
        compose.onNode(hasSetTextAction()).assertIsFocused().assertTextContains("3")
        compose.onNodeWithText("Playlist 3").assertExists()
        compose.onNodeWithText("Playlist 0").assertDoesNotExist()

        setKeyboard(root, heightDp = 0)
        compose.onNode(hasSetTextAction()).assertIsFocused().assertTextContains("3")
        compose.onNodeWithText("Playlist 3").assertExists()
        compose.onNodeWithText("Playlist 0").assertDoesNotExist()
    }

    /**
     * `AddToPlaylistSheet` on a 480 dp window (`lowWindow == false`) at 200% font scale:
     * without scrolling (and at Medium detent), `FluidExpandableSearch` gets < 48 dp and crashes.
     */
    @Test fun addToPlaylistSheetScrollsAt200PercentAndWithKeyboard() {
        val root = mount(fontScale = 2f) {
            AddToPlaylistSheet(
                state = MainViewModel.AddToPlaylistState(
                    open = true,
                    trackUri = "spotify:track:1",
                    trackTitle = "Una canzone dal titolo molto lungo",
                    playlists = playlists,
                ),
                onSelect = {},
                onDismiss = {},
                onCreate = {},
            )
        }
        openKeyboard(root, heightDp = 280)
        compose.onNode(hasSetTextAction()).performScrollTo().performTextInput("3")
        compose.onNodeWithText("Playlist 3").assertExists()
        compose.onNodeWithText("Playlist 0").assertDoesNotExist()
    }

    /** Already-scrolling modals with single-line clearable fields also survive 200% + keyboard. */
    @Test fun otherModalsWithClearableFieldsSurvive200PercentAndKeyboard() {
        val root = mount(fontScale = 2f) {
            FluidPromptAlert(
                title = "Rinomina questa playlist",
                initialValue = "Estate",
                onConfirm = {},
                onDismissRequest = {},
            )
        }
        openKeyboard(root, heightDp = 280)
        compose.onNode(hasSetTextAction()).assertExists()
    }

    @Test fun webApiSheetSurvives200PercentAndKeyboard() {
        val root = mount(fontScale = 2f) {
            I10WebApiAccess(
                request = I10WebApiRequest(),
                state = MainViewModel.WebApiState(),
                onClientIdChange = {},
                onConnect = {},
                onCancel = {},
                onDismiss = {},
                onOpenArtist = {},
                onLogIn = {},
            )
        }
        openKeyboard(root, heightDp = 280)
        compose.onNode(hasSetTextAction()).performScrollTo()
    }

    @Test fun airPodsRenamePageSurvives200PercentAndKeyboard() {
        val root = mount(fontScale = 2f) {
            AirPodsSettingsPages(
                state = uiFixture(),
                dispatch = {},
                padding = PaddingValues(0.dp),
                backdrop = rememberGlassBackdrop(),
                onBack = {},
                start = AirPodsSettingsPage.Rename,
            )
        }
        openKeyboard(root, heightDp = 280)
        compose.onNode(hasSetTextAction()).performScrollTo()
    }
}
