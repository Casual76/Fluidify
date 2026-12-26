// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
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
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.testing.OldDownloads
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.ui.AppNotices
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.downloads.LegacyDownloadsChoiceContent
import dev.lelonio.square.ui.theme.SquareTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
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

    private fun show(scale: Float = 1f, dark: Boolean = true, content: @Composable () -> Unit) {
        compose.setContent {
            val updates = dev.antigravity.fluidengine.ui.fluid.rememberFluidUpdateController(
                updater = app.updater, currentVersion = dev.lelonio.square.update.FluidifyUpdates.currentVersion)
            val ground = rememberGlassBackdrop()
            val modal = rememberFluidGlassModalHostState()
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                SquareTheme(darkTheme = dark, amoled = false, systemBars = false) {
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

    private fun settings(scale: Float = 1f, dark: Boolean = true) {
        runBlocking { app.downloads.ready() }
        SettingsPageRequest.request(SettingsPage.Playback)
        show(scale, dark) {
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

    /** Songs that no list has and no card names: how many, and the way to be rid of them, even with nothing else there. */
    private fun strays(dark: Boolean, scale: Float, name: String) {
        runBlocking { account.connect("alba") }
        old.twoPointZero(lists); old.loseList("nowhere"); (1..12).forEach { old.loseCard(it) }
        settings(scale, dark)
        for (text in listOf(word(R.string.remove_all_downloads), word(R.string.old_downloads_strays))) assertTrue(text, reach(text))
        compose.onNodeWithText(word(R.string.old_downloads_strays), useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("12 brani, ", substring = true, useUnmergedTree = true).assertIsDisplayed()
        assertEquals("nothing to ask", false, reach(word(R.string.old_downloads_row)))
        reach(word(R.string.old_downloads_strays))
        picture(name)
    }

    @Test fun straysDark() = strays(true, 1f, "senza-elenco-scuro")
    @Test fun straysLight() = strays(false, 1f, "senza-elenco-chiaro")
    @Test @Config(qualifiers = "it-rIT-w320dp-h640dp-mdpi") fun straysOnANarrowPhoneInLargeType() = strays(false, 2f, "senza-elenco-stretto-200")

    private fun openClearConfirmation() {
        assertTrue(reach(word(R.string.remove_all_downloads)))
        compose.onNodeWithText(word(R.string.remove_all_downloads), useUnmergedTree = true).performClick()
        compose.onNodeWithText(word(R.string.remove_all_downloads_confirm), substring = true, useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test fun hiddenSongsAloneShowTheirSizeAndTheOtherAccountWarning() {
        runBlocking { account.connect("alba") }
        old.twoPointZero(lists)
        old.accounts.writeText("")
        settings()
        assertTrue(reach(word(R.string.old_downloads_strays)))
        compose.onNodeWithText("12 brani, ", substring = true, useUnmergedTree = true).assertIsDisplayed()
        assertTrue(reach(word(R.string.download_index_hidden_songs)))
        compose.onNodeWithText(word(R.string.download_index_hidden_songs), useUnmergedTree = true).assertIsDisplayed()
        openClearConfirmation()
        compose.onNodeWithText(word(R.string.download_clear_unassigned), substring = true, useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test fun onlyAnExistingLikedListNeedsANewChoice() {
        runBlocking { account.connect("alba") }
        old.betaLost(mapOf("alba" to mapOf(DownloadStore.LIKED to listOf(1))))
        settings()
        assertTrue(reach(word(R.string.download_liked_unknown)))
        assertTrue(reach(word(R.string.remove_download)))
        compose.onNodeWithText(word(R.string.remove_download), useUnmergedTree = true).performClick()
        compose.onNodeWithText(word(R.string.download_removal_title), useUnmergedTree = true).assertIsDisplayed()
        assertEquals(null, app.downloadSettings.likedChoice.value)
    }

    @Test fun spaceWaitsForAQuietHalfSecondAndNeverFlashesZeroOrAnotherAccountsSize() {
        val revision = androidx.compose.runtime.mutableStateOf(1)
        val who = androidx.compose.runtime.mutableStateOf("a")
        val counts = mutableListOf<Int>()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val current = revision.value
            val size = rememberDownloadSpace(who.value, current) {
                counts.add(current)
                current.toLong()
            }
            androidx.compose.material3.Text(size?.toString() ?: "…")
        }
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("…").assertExists()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("1").assertExists()
        for (next in 2..4) {
            compose.runOnIdle { revision.value = next }
            compose.mainClock.advanceTimeBy(250)
            compose.onNodeWithText("1").assertExists()
        }
        compose.mainClock.advanceTimeBy(350)
        compose.onNodeWithText("4").assertExists()
        assertEquals(listOf(1, 4), counts)
        compose.runOnIdle { who.value = "b" }
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("…").assertExists()
    }

    @Test fun forgottenExtrasAloneCanStillBeCleared() {
        runBlocking { account.connect("alba") }
        dev.lelonio.square.download.DownloadExtras.attach(old.root) { true }
        File(old.root, "extras/video/abcd.mp4").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(4096)) }
        settings()
        val size = android.text.format.Formatter.formatShortFileSize(app, 4096L)
        val label = app.getString(R.string.download_storage_used, size)
        assertTrue(reach(word(R.string.download_storage)))
        compose.mainClock.advanceTimeBy(600)
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText(label), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        openClearConfirmation()
        compose.onNodeWithText(word(R.string.download_clear_unassigned), substring = true, useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test fun noWarningWhenAllSongsAreAssigned() {
        runBlocking { account.connect("alba") }
        old.twoPointZero(lists)
        settings()
        assertEquals(false, reach(word(R.string.download_liked_unknown)))
        assertEquals(false, reach(word(R.string.download_index_hidden_songs)))
        openClearConfirmation()
        compose.onNodeWithText(word(R.string.download_clear_unassigned), substring = true, useUnmergedTree = true)
            .assertDoesNotExist()
    }

    /** The one notice for the songs found again, as the root draws it. */
    private fun found(songs: Int, dark: Boolean, scale: Float, name: String) {
        val words = app.resources.getQuantityString(R.plurals.old_downloads_found, songs, songs)
        show(scale, dark) {
            val host = rememberFluidNotificationHostState()
            LaunchedEffect(Unit) { host.show(AppNotices.notification(words, FluidNotificationTone.Info, null)) }
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                FluidNotificationHost(host, Modifier.align(Alignment.TopCenter))
            }
        }
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithText(words, useUnmergedTree = true).assertIsDisplayed()
        picture(name)
    }

    @Test fun foundDark() = found(300, true, 1f, "ritrovati-scuro")
    @Test fun foundLight() = found(300, false, 1f, "ritrovati-chiaro")
    @Test fun foundOne() = found(1, false, 1f, "ritrovato-uno")
    @Test @Config(qualifiers = "it-rIT-w320dp-h640dp-mdpi") fun foundOnANarrowPhoneInLargeType() = found(300, true, 2f, "ritrovati-stretto-200")
    @Test @Config(qualifiers = "de-rDE-w320dp-h640dp-mdpi") fun foundInTheLongestLanguage() = found(300, false, 2f, "ritrovati-tedesco-200")

    /** One song is one song, in every language, and the name of the list is the one it has in the Library. */
    @Test fun theWordsInEveryLanguage() {
        for (language in listOf("en", "it", "de", "es", "fr", "pt", "tr", "hi")) {
            val words = app.createConfigurationContext(android.content.res.Configuration(app.resources.configuration)
                .apply { setLocale(java.util.Locale.forLanguageTag(language)) }).resources
            val (one, many) = listOf(1, 300).map { words.getQuantityString(R.plurals.old_downloads_found, it, it) }
            val hidden = words.getString(R.string.download_index_hidden_songs)
            assertTrue(language, words.getString(R.string.downloaded_tracks) in hidden)
            println("$language | $one | $many | ${words.getString(R.string.old_downloads_strays)}")
            for (said in listOf(one, many)) assertTrue("$language: $said", words.getString(R.string.downloaded_tracks) in said)
            assertTrue(one, "1" in one && "300" !in one); assertTrue(many, "300" in many)
            if (language != "tr") assertNotEquals(language, one.replace("1", ""), many.replace("300", ""))
        }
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
