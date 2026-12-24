// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.testing.OldDownloads
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.downloads.LegacyDownloadsChoiceContent
import dev.lelonio.square.ui.theme.SquareTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The downloads of before the accounts, where they are said: the line in the Settings and the question. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "it-rIT-w400dp-h900dp-mdpi", shadows = [SignedInApp::class])
class OldDownloadsUiTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    private val account = AccountLocalDataFixture()
    private val old by lazy { OldDownloads(app) }
    private val lists = mapOf("spotify:playlist:trip" to (1..12).toList())
    private var asked = 0
    private fun word(id: Int) = app.getString(id)

    @Before fun prepare() { SignedInApp.account = account; File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively() }
    @After fun nothingPending() = SettingsPageRequest.consume()

    private fun show(scale: Float = 1f, content: @Composable () -> Unit) {
        compose.setContent {
            val updates = dev.antigravity.fluidengine.ui.fluid.rememberFluidUpdateController(
                updater = app.updater, currentVersion = dev.lelonio.square.update.FluidifyUpdates.currentVersion)
            val ground = rememberGlassBackdrop()
            val modal = rememberFluidGlassModalHostState()
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                    CompositionLocalProvider(dev.lelonio.square.update.LocalUpdateController provides updates,
                        LocalGlassBackdrop provides ground, LocalFluidGlassModalHostState provides modal,
                        LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                        Box(Modifier.fillMaxSize()) { content(); FluidGlassModalHost(modal, ground) }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun settings(scale: Float = 1f) {
        runBlocking { app.downloads.ready() }
        SettingsPageRequest.request(SettingsPage.Playback)
        show(scale) {
            val ground = LocalGlassBackdrop.current!!
            SettingsScreen(
                state = MainViewModel.UiState.Ready("Alba", emptyList()), signedIn = true, webApi = MainViewModel.WebApiState(),
                contentPadding = PaddingValues(0.dp), ground = ground, deviceName = "Phone",
                onClientIdChange = {}, onConnectWebApi = {}, onDisconnectWebApi = {}, onLogOut = {}, onShowTutorial = {},
                language = "", onLanguage = {}, showLocalFiles = false, onShowLocalFiles = {}, onBack = {},
                onOldDownloads = { asked++ },
            )
        }
    }

    private fun reach(text: String): Boolean {
        val pages = compose.onAllNodes(hasScrollToNodeAction(), useUnmergedTree = true)
        return pages.fetchSemanticsNodes().indices.any {
            runCatching { pages[it].performScrollToNode(hasText(text, substring = true)) }.isSuccess
        }
    }

    private fun picture(name: String) {
        val file = File("build/vecchi-download/$name.png").apply { parentFile!!.mkdirs() }
        captureScreenRoboImage(file.path)
    }

    private fun waiting() {
        runBlocking { account.connect("alba") }
        old.betaWaiting(lists, own = mapOf("bruno" to mapOf("spotify:playlist:his" to listOf(90))))
    }

    @Test fun theLineSaysHowManyAndAsksAgain() {
        waiting(); settings()
        reach(word(R.string.old_downloads_row))
        compose.onNodeWithText(word(R.string.old_downloads_row), useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("12 brani, 12", substring = true, useUnmergedTree = true).assertIsDisplayed()
        picture("riga")
        compose.onNodeWithText(word(R.string.old_downloads_row), useUnmergedTree = true).performClick()
        compose.runOnIdle { assertEquals(1, asked) }
    }

    @Test fun theLineInLargeType() {
        waiting(); settings(2f)
        reach("12 brani, 12")
        compose.onNodeWithText("12 brani, 12", substring = true, useUnmergedTree = true).assertIsDisplayed()
        picture("riga-200")
    }

    @Test fun noLineWhenTheyAreAlreadyMine() {
        runBlocking { account.connect("alba") }
        old.twoPointZero(lists)
        settings()
        assertEquals("the downloads are on this page", true, reach(word(R.string.downloaded_tracks)))
        assertEquals(false, reach(word(R.string.old_downloads_row)))
    }

    @Test fun noLineWithNobodyInToAnswer() {
        old.twoPointZero(lists)
        settings()
        assertEquals(1, app.downloads.legacy.value.collections)
        assertEquals("the downloads are on this page", true, reach(word(R.string.downloaded_tracks)))
        assertEquals(false, reach(word(R.string.old_downloads_row)))
    }

    private fun question(name: String?, scale: Float = 1f, picture: String) {
        val said = mutableListOf<String>()
        show(scale) { LegacyDownloadsChoiceContent(name, { said += "mine" }, { said += "later" }) }
        val message = if (name == null) word(R.string.legacy_downloads_message_unnamed) else app.getString(R.string.legacy_downloads_message, name)
        for (text in listOf(word(R.string.legacy_downloads_title), message)) compose.onNodeWithText(text).assertIsDisplayed()
        picture(picture)
        compose.onNodeWithText(word(R.string.legacy_downloads_later)).assertIsDisplayed()
        compose.onNodeWithText(word(R.string.legacy_downloads_assign)).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("mine"), said) }
    }

    @Test fun theQuestionWithAName() = question("Alba", picture = "domanda")
    @Test fun theQuestionWithoutAName() = question(null, picture = "domanda-senza-nome")
    @Test fun theQuestionInLargeType() = question("Alba", 2f, "domanda-200")
}
