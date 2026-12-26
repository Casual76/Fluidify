// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.SquareAppPlayerTest
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real settings, page by page: what the review of 21/12 found them not saying (F-14, F-19, F-23, F-24, F-28, F-35, F-36). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "w400dp-h900dp-mdpi",
    shadows = [SquareAppPlayerTest.NoStartup::class])
class SettingsPagesUiTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    private val asked = mutableListOf<String>()
    private var found: dev.antigravity.fluidengine.foundation.AvailableAppUpdate? = null
    /** The app's updater, that only notes which version it was asked to compare. */
    private val updater = object : dev.antigravity.fluidengine.foundation.AppUpdater {
        override suspend fun check(currentVersionName: String, channel: dev.antigravity.fluidengine.foundation.UpdateChannel, ignoredVersion: String) =
            Result.success(found).also { asked += currentVersionName }
        override fun install(update: dev.antigravity.fluidengine.foundation.AvailableAppUpdate) =
            kotlinx.coroutines.flow.emptyFlow<dev.antigravity.fluidengine.foundation.AppUpdateInstallState>()
    }
    private var left = 0
    private var disconnected = 0

    @After fun nothingPending() = SettingsPageRequest.consume()

    private var library by mutableStateOf<MainViewModel.UiState>(MainViewModel.UiState.Ready("Fixture", emptyList()))

    private fun show(
        page: SettingsPage,
        webApi: MainViewModel.WebApiState = MainViewModel.WebApiState(),
        signedIn: Boolean = true,
        onSignInAgain: (() -> Unit)? = null,
    ) {
        SettingsPageRequest.request(page)
        compose.setContent {
            val updates = dev.antigravity.fluidengine.ui.fluid.rememberFluidUpdateController(
                updater = updater, currentVersion = dev.lelonio.square.update.FluidifyUpdates.currentVersion)
            val ground = rememberGlassBackdrop()
            val modal = rememberFluidGlassModalHostState()
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                CompositionLocalProvider(dev.lelonio.square.update.LocalUpdateController provides updates,
                    LocalGlassBackdrop provides ground, LocalFluidGlassModalHostState provides modal,
                    LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                    Box {
                        SettingsScreen(
                            state = library, signedIn = signedIn, webApi = webApi,
                            contentPadding = PaddingValues(0.dp), ground = ground, deviceName = "Phone",
                            onClientIdChange = {}, onConnectWebApi = {}, onDisconnectWebApi = { disconnected++ },
                            onLogOut = { left++ }, onShowTutorial = {}, language = "", onLanguage = {},
                            onSignInAgain = onSignInAgain,
                            showLocalFiles = false, onShowLocalFiles = {}, onBack = {},
                        )
                        FluidGlassModalHost(modal, ground)
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun word(id: Int) = app.getString(id)
    // Unmerged: a switch gives its second line to the row it is in, not to a text of its own.
    private fun reach(text: String) {
        // The list of pages may still be under the open one: whichever list has it.
        val lists = compose.onAllNodes(hasScrollToNodeAction(), useUnmergedTree = true)
        val found = lists.fetchSemanticsNodes().indices.any {
            runCatching { lists[it].performScrollToNode(hasText(text, substring = true)) }.isSuccess
        }
        assertTrue("nowhere on the page: $text", found)
    }

    /** F-24: from the statistics, to the switch that records the plays and not to the top of the settings. */
    @Test fun aPageAskedForFromOutsideOpensOnce() {
        show(SettingsPage.Account)
        reach(word(R.string.history_record))
        compose.onNodeWithText(word(R.string.history_record)).assertIsDisplayed()
        compose.runOnIdle { assertNull(SettingsPageRequest.pending.value) }
        compose.runOnIdle { WatchPageRequest.request(); assertEquals(SettingsPage.Watch, SettingsPageRequest.pending.value) }
    }

    /** The import was the row's own: another page, and it was cancelled half way with nothing said. */
    @Test fun anImportGoesOnWithThePageLeftAndSaysHowItWent() {
        val history = app.listeningHistory
        history.connect(dev.lelonio.square.data.HistoryAccount("import-account"))
        val access = history.session.value.access!!
        val answer = kotlinx.coroutines.CompletableDeferred<dev.lelonio.square.data.HistoryCoverage>()
        var asks = 0
        val run = dev.lelonio.square.data.HistoryImportRun(
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Unconfined),
        ) { asks++; answer.await() }
        org.robolectric.util.ReflectionHelpers.setField(app, "historyImport\$delegate", lazyOf(run))
        show(SettingsPage.Account)
        reach(word(R.string.history_import))
        compose.onNodeWithText(word(R.string.history_import)).performClick()
        reach(word(R.string.history_importing))

        compose.runOnIdle { SettingsPageRequest.request(SettingsPage.About) }
        compose.waitForIdle()
        compose.onNodeWithText(word(R.string.history_importing)).assertDoesNotExist()
        compose.runOnIdle { SettingsPageRequest.request(SettingsPage.Account) }
        compose.waitForIdle()
        reach(word(R.string.history_importing))
        compose.onNodeWithText(word(R.string.history_importing)).performClick()
        compose.runOnIdle {
            assertEquals("asked for twice", 1, asks)
            answer.complete(dev.lelonio.square.data.HistoryCoverage(access.account.service, access.account.id, "one",
                requestedFrom = null, requestedUntil = 2, observedFrom = 1, observedUntil = 1, importedAt = 2, pages = 2,
                truncated = false, missingPages = false, status = "observed", error = null))
        }
        compose.waitForIdle()
        reach(word(R.string.history_import_observed))
        reach(word(R.string.history_import))
    }

    /** Two builds of one release are told apart by their code (25/12); the check still compares the bare number. */
    @Test fun theVersionIsReadWithItsCodeAndComparedWithoutIt() {
        show(SettingsPage.About)
        val name = dev.lelonio.square.BuildConfig.VERSION_NAME
        reach("$name · ${dev.lelonio.square.BuildConfig.VERSION_CODE}")
        reach(word(R.string.check_for_updates))
        compose.onNodeWithText(word(R.string.check_for_updates)).performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(listOf(name.removeSuffix("-debug")), asked) }
    }

    /** Skipped here, it is not on offer any more; and a check asked for by hand still finds it. */
    @Test fun aVersionThatIsSkippedIsNoLongerOffered() {
        found = dev.antigravity.fluidengine.foundation.AvailableAppUpdate("99.0.0", "", "", "a.apk",
            "https://example.invalid/a.apk", 20_000_000, "a".repeat(64))
        show(SettingsPage.About)
        val skip = word(R.string.component_update_skip)
        fun check() {
            reach(word(R.string.check_for_updates))
            compose.onNodeWithText(word(R.string.check_for_updates)).performClick()
            compose.waitForIdle()
            reach(skip)
        }
        check()
        compose.onNodeWithText(skip).performClick()
        compose.waitForIdle()
        assertTrue("still on offer", compose.onAllNodes(hasText(skip)).fetchSemanticsNodes().isEmpty())
        compose.runOnIdle { assertEquals("99.0.0", app.preferences.skippedUpdate()) }
        check()
        compose.runOnIdle { assertEquals(2, asked.size) }
    }

    @Test fun leavingTheAccountAsksFirst() {
        show(SettingsPage.Account)
        reach(word(R.string.log_out))
        compose.onNodeWithText(word(R.string.log_out)).performClick()
        compose.onNodeWithText(word(R.string.log_out_keeps)).assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, left) }
        compose.onAllNodes(hasText(word(R.string.log_out)))[1].performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(1, left) }
    }

    @Test fun signingInAgainIsSeparateFromLeavingTheAccountOrDisconnectingTheKey() {
        var opened = 0
        show(SettingsPage.Account, onSignInAgain = { opened++ })
        compose.onNodeWithText(word(R.string.spotify_renewal_same_account), useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText(word(R.string.watch_songs_sign_in_again), useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText(word(R.string.web_api_expired_action)).performClick()
        compose.runOnIdle {
            assertEquals(1, opened)
            assertEquals(0, left)
            assertEquals(0, disconnected)
        }
    }

    @Test fun aPreviouslyConnectedWatchStillGetsItsExplanation() {
        app.getSharedPreferences("square_watch", 0).edit().putLong("watch_version_code", 40L).commit()
        show(SettingsPage.Account, onSignInAgain = {})
        compose.onNodeWithText(word(R.string.watch_songs_sign_in_again), useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText(word(R.string.spotify_renewal_same_account), useUnmergedTree = true).assertDoesNotExist()
    }

    /** CA-1: with the library refused, this is the only way out of the account there is. */
    @Test fun theWayOutIsThereWhenTheLibraryDidNotLoad() {
        library = MainViewModel.UiState.Failed("No network")
        show(SettingsPage.Account)
        // Its own words: «not connected» is also said of the listening history, further down.
        compose.onNodeWithText(word(R.string.log_in_to_resume), substring = true).assertDoesNotExist()
        compose.onNodeWithText("No network", substring = true).assertIsDisplayed()
        reach(word(R.string.log_out))
        compose.onNodeWithText(word(R.string.log_out)).performClick()
        compose.onNodeWithText(word(R.string.log_out_keeps)).assertIsDisplayed()
    }

    /** CA-1: the library is read again under the question, and the question stays. */
    @Test fun theQuestionOutlivesALibraryThatIsReadAgain() {
        show(SettingsPage.Account)
        reach(word(R.string.log_out))
        compose.onNodeWithText(word(R.string.log_out)).performClick()
        compose.runOnIdle { library = MainViewModel.UiState.Loading }
        compose.onNodeWithText(word(R.string.log_out_keeps)).assertIsDisplayed()
        compose.onAllNodes(hasText(word(R.string.log_out)))[1].performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(1, left) }
    }

    @Test fun nobodySignedInHasNoWayOut() {
        library = MainViewModel.UiState.Failed("Cancelled")
        show(SettingsPage.Account, signedIn = false)
        compose.onNodeWithText(word(R.string.log_in_to_resume), substring = true).assertIsDisplayed()
        compose.onNodeWithText(word(R.string.log_out)).assertDoesNotExist()
    }

    @Test fun disconnectingTheKeyAsksFirstAndAFailedNewSignInIsSaidBesideTheOldOne() {
        show(SettingsPage.Account, MainViewModel.WebApiState(clientId = "client", connected = true, error = "Not this time"))
        reach("Not this time")
        reach(word(R.string.disconnect))
        compose.onNodeWithText(word(R.string.disconnect)).performClick()
        compose.onNodeWithText(word(R.string.disconnect_key_keeps)).assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, disconnected) }
    }

    @Test fun thePlaybackPageSaysWhenAChoiceTakesEffectAndHasNoEffectQuality() {
        show(SettingsPage.Playback)
        reach(word(R.string.download_quality_next))
        reach(word(R.string.crossfade_note))
        reach(word(R.string.quality_from_next_song))
        compose.onNodeWithText("Effect quality", ignoreCase = true).assertDoesNotExist()
    }

    @Test fun theLightSaysWhenItIsOffAndThePhoneIsNotToldAboutWideScreens() {
        show(SettingsPage.App)
        reach(word(R.string.bar_folds))
        compose.onNodeWithText(word(R.string.bar_folds_wide), useUnmergedTree = true).assertDoesNotExist()
        reach(word(R.string.audio_light_when_off))
    }

    @Config(qualifiers = "w1000dp-h800dp-mdpi")
    @Test fun onAWideWindowTheBarThatFoldsSaysItDoesNotApply() {
        show(SettingsPage.App)
        reach(word(R.string.bar_folds_wide))
    }
}
