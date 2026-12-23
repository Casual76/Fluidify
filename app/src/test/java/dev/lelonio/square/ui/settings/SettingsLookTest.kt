// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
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
import dev.lelonio.square.airpods.CommandProperty
import dev.lelonio.square.airpods.Received
import dev.lelonio.square.airpods.protocol.PropertyValue
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.SquareAppPlayerTest
import dev.lelonio.square.ui.airpods.AirPodsQuickOverlay
import dev.lelonio.square.ui.airpods.AirPodsSettingsContent
import dev.lelonio.square.ui.airpods.AirPodsSettingsPage
import dev.lelonio.square.ui.airpods.AirPodsUiAction
import dev.lelonio.square.ui.airpods.SetupAction
import dev.lelonio.square.ui.airpods.UiAvailability
import dev.lelonio.square.ui.airpods.uiFixture
import dev.lelonio.square.ui.onboarding.OnboardingScreen
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The settings, the guide and the AirPods' pages as one hand would have drawn them (seventh lot, 23/12). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SquareApplication::class, qualifiers = "w400dp-h3000dp-mdpi",
    shadows = [SquareAppPlayerTest.NoStartup::class])
class SettingsLookTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    private var ink = Color.Unspecified

    @After fun nothingPending() = SettingsPageRequest.consume()

    private fun word(id: Int) = app.getString(id)

    @Composable private fun Stage(content: @Composable () -> Unit) {
        val updates = dev.antigravity.fluidengine.ui.fluid.rememberFluidUpdateController(
            updater = app.updater, currentVersion = dev.lelonio.square.update.FluidifyUpdates.currentVersion)
        val ground = rememberGlassBackdrop()
        val modal = rememberFluidGlassModalHostState()
        SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
            val body = MaterialTheme.colorScheme.onSurface
            SideEffect { ink = body }
            CompositionLocalProvider(dev.lelonio.square.update.LocalUpdateController provides updates,
                LocalGlassBackdrop provides ground, LocalFluidGlassModalHostState provides modal,
                LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                Box { content(); FluidGlassModalHost(modal, ground) }
            }
        }
    }

    private fun settings(page: SettingsPage?) {
        if (page != null) SettingsPageRequest.request(page)
        compose.setContent {
            Stage {
                SettingsScreen(
                    state = MainViewModel.UiState.Ready("Fixture", emptyList()), webApi = MainViewModel.WebApiState(),
                    contentPadding = PaddingValues(0.dp), ground = rememberGlassBackdrop(), deviceName = "Phone",
                    onClientIdChange = {}, onConnectWebApi = {}, onDisconnectWebApi = {}, onLogOut = {},
                    onShowTutorial = {}, language = "", onLanguage = {}, showLocalFiles = false, onShowLocalFiles = {},
                    onBack = {}, onOpenAirPods = {},
                )
            }
        }
        compose.waitForIdle()
    }

    /** Where a text stands: the last of those there are, since the list of pages may still be under the open one. */
    private fun box(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes()
        .also { assertTrue("not on the page: $text", it.isNotEmpty()) }.last().boundsInRoot

    private fun layout(node: androidx.compose.ui.semantics.SemanticsNode): TextLayoutResult? = mutableListOf<TextLayoutResult>()
        .also { node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(it) }.firstOrNull()

    /** The titles of a page's groups: headings, less the page's own at 34 and the bar's. */
    private fun groupTitles() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading), useUnmergedTree = true)
        .fetchSemanticsNodes().mapNotNull { node -> layout(node)?.let { node to it } }
        .filter { (_, text) -> text.layoutInput.style.fontSize.value < 20f }

    @Test fun thePagesAreInTheOrderAlessioChose() {
        settings(null)
        val rows = listOf(R.string.account, R.string.page_playback, R.string.airpods_feature_title, R.string.page_app,
            R.string.page_watch, R.string.about).map { box(word(it)).top }
        assertEquals("not in the chosen order: $rows", rows.sorted(), rows)
    }

    @Test fun aboutStartsWithTheVersionAndEndsWithThePermissions() {
        settings(SettingsPage.About)
        val rows = listOf(word(R.string.component_update_current), word(R.string.check_for_updates),
            word(R.string.update_channel_beta), "Casual76", word(R.string.licences), "user-top-read".replace("-", "-\u200B"))
            .map { box(it).top }
        assertEquals("$rows", rows.sorted(), rows)
    }

    /** G3-06: the two groups about updates touched each other, 0 dp. */
    @Test fun theTwoGroupsAboutUpdatesHaveRoomBetweenThem() {
        settings(SettingsPage.About)
        // From the words of the last row of one to those of the first row of the other: 16 dp inside each, and the gap.
        val last = box(word(R.string.component_update_never)).bottom
        val first = box(word(R.string.update_channel_stable)).top
        assertTrue("${first - last} dp between the words", first - last >= 44f)
    }

    /** G3-07: on a tablet a switch stood 1200 dp from its own name. */
    @Config(qualifiers = "w1280dp-h1400dp-mdpi")
    @Test fun onATabletTheRowsStopAtTheReadingWidth() {
        settings(SettingsPage.App)
        val left = box(word(R.string.bar_folds)).left
        assertTrue("starts at $left", left >= 260f)
        val page = compose.onAllNodesWithText(word(R.string.page_app), useUnmergedTree = true).fetchSemanticsNodes()
            .first { layout(it)?.layoutInput?.style?.fontSize?.value == 34f }.boundsInRoot.left
        assertEquals("the title stands with the rows", 260f, page, 1f)
    }

    /** One size, 17, and one margin for the name of a group, in the settings and on the AirPods' pages. */
    @Test fun everyGroupIsNamedAtSeventeenOnTheSameMargin() {
        settings(SettingsPage.Playback)
        val titles = groupTitles()
        assertTrue("only ${titles.size} titles", titles.size >= 5)
        titles.forEach { (node, text) ->
            assertEquals(text.layoutInput.text.text, 17f, text.layoutInput.style.fontSize.value, 0f)
            assertEquals(text.layoutInput.text.text, 20f, node.boundsInRoot.left, 1f)
        }
    }

    @Test fun theAirPodsPagesNameTheirGroupsTheSameWay() {
        compose.setContent { Stage { AirPodsSettingsContent(uiFixture(), {}) } }
        compose.waitForIdle()
        val titles = groupTitles()
        assertTrue("only ${titles.size} titles", titles.size >= 3)
        titles.forEach { (node, text) ->
            assertEquals(text.layoutInput.text.text, 17f, text.layoutInput.style.fontSize.value, 0f)
            assertEquals(text.layoutInput.text.text, 20f, node.boundsInRoot.left, 1f)
        }
    }

    /** G3-10: «See the setup again» read as a line of text. */
    @Test fun anActionIsNotWrittenLikeAnythingElse() {
        settings(SettingsPage.Account)
        val node = compose.onAllNodesWithText(word(R.string.see_setup_again), useUnmergedTree = true).fetchSemanticsNodes().last()
        val said = requireNotNull(layout(node)).layoutInput
        val color = said.text.spanStyles.firstOrNull()?.item?.color ?: said.style.color
        assertNotEquals("in the ink of the text", ink, color)
    }

    /** G3-28: «1 of 3». */
    @Test fun everyChoiceIsAGroup() {
        settings(SettingsPage.Playback)
        val groups = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup), useUnmergedTree = true)
            .fetchSemanticsNodes().size
        assertTrue("$groups groups", groups >= 4)
    }

    private fun guide(state: MainViewModel.UiState = MainViewModel.UiState.LoggedOut) = @Composable {
        Stage { OnboardingScreen(state, MainViewModel.WebApiState(), {}, {}, {}, "", {}, {}, {}) }
    }

    /** G3-08: another language on the first page, or Android closing the app during the sign-in, and it started again. */
    @Config(qualifiers = "w400dp-h900dp-mdpi")
    @Test fun theGuideStaysOnItsPageWhenTheActivityIsMadeAgain() {
        val restoration = StateRestorationTester(compose)
        val content = guide()
        restoration.setContent { content() }
        repeat(2) { compose.onNodeWithText(word(R.string.next_step)).performClick(); compose.waitForIdle() }
        compose.onNodeWithText(word(R.string.onboarding_key_title)).assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText(word(R.string.onboarding_key_title)).assertIsDisplayed()
    }

    /** G3-09: at 200% the numbers of the seven steps were cut. */
    @Config(qualifiers = "w400dp-h3000dp-mdpi", fontScale = 2f)
    @Test fun theStepNumbersAreWholeWithLargeText() {
        val content = guide()
        compose.setContent { content() }
        repeat(2) { compose.onNodeWithText(word(R.string.next_step)).performClick(); compose.waitForIdle() }
        for (n in 1..7) {
            val node = compose.onNodeWithText("$n", useUnmergedTree = true).fetchSemanticsNode()
            val digit = requireNotNull(layout(node)).getBoundingBox(0)
            assertTrue("$n is cut: $digit in ${node.size}", digit.bottom <= node.size.height + 1f && digit.right <= node.size.width + 1f)
            assertEquals("$n is not in the middle", node.size.width / 2f, digit.center.x, 1.5f)
        }
    }

    /** G3b-11: at 200% «Start listening» stood 4 dp from the last dot. */
    @Config(qualifiers = "it-w360dp-h740dp-mdpi", fontScale = 2f)
    @Test fun withLargeTextTheDotsLeaveTheButtonItsRoom() {
        val content = guide(MainViewModel.UiState.Ready("Fixture", emptyList()))
        compose.setContent { content() }
        repeat(4) { compose.onNodeWithText(word(R.string.next_step)).performClick(); compose.waitForIdle() }
        val dots = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription,
            listOf(app.getString(R.string.onboarding_step_of, 5, 5))), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val button = compose.onNodeWithText(word(R.string.onboarding_start)).fetchSemanticsNode().boundsInRoot
        assertTrue("dots $dots, button $button", button.top - dots.bottom >= 8f || button.left - dots.right >= 24f)
    }

    /** G3-22: what was collected cannot be had again. */
    @Test fun deletingTheDiagnosticsAsksFirst() {
        val done = mutableListOf<AirPodsUiAction>()
        compose.setContent {
            Stage {
                AirPodsSettingsContent(uiFixture().copy(availability = mapOf("setup.DELETE_DIAGNOSTICS" to UiAvailability(true))),
                    { done += it }, page = AirPodsSettingsPage.Diagnostics)
            }
        }
        compose.onNodeWithTag("airpods-setup-DELETE_DIAGNOSTICS").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(emptyList<AirPodsUiAction>(), done)
        compose.onAllNodes(hasText(word(R.string.airpods_ui_delete)))[1].performClick()
        compose.waitForIdle()
        assertEquals(listOf<AirPodsUiAction>(AirPodsUiAction.Setup(SetupAction.DELETE_DIAGNOSTICS)), done)
    }

    /** M-5: a slider was set by eye. */
    @Test fun aSliderSaysWhereItIs() {
        val base = uiFixture()
        val state = base.copy(domain = base.domain.copy(properties = base.domain.properties +
            (CommandProperty.CHIME_VOLUME to Received<PropertyValue>(PropertyValue.Number(70), base.nowMs, base.domain.generation))))
        compose.setContent { Stage { AirPodsSettingsContent(state, {}, page = AirPodsSettingsPage.Controls) } }
        compose.waitForIdle()
        val said = compose.onNodeWithTag("airpods-chime-volume").fetchSemanticsNode()
        fun states(node: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            listOfNotNull(node.config.getOrNull(SemanticsProperties.StateDescription)) + node.children.flatMap(::states)
        assertEquals(listOf("70%"), states(said))
    }

    private fun quick() {
        var shown by mutableStateOf(true)
        compose.setContent { Stage { AirPodsQuickOverlay(uiFixture(), shown, { shown = false }, {}, {}) } }
        compose.waitForIdle()
        val pane = compose.onNodeWithTag("airpods-all-settings").fetchSemanticsNode().boundsInRoot
        val modes = compose.onNodeWithTag("airpods-quick-MODE-track", useUnmergedTree = true).fetchSemanticsNode()
        assertEquals("the modes are cut: ${modes.boundsInRoot}", 60f, modes.boundsInRoot.height, 1f)
        assertTrue("the modes $modes are under the button $pane", modes.boundsInRoot.bottom <= pane.top)
    }

    /** G3-46: on a phone on its side the pane showed neither the charge nor the modes, which are what it is opened for. */
    @Config(qualifiers = "w800dp-h360dp-land-mdpi") @Test fun theQuickPaneShowsTheModesOnAPhoneOnItsSide() = quick()
    @Config(qualifiers = "w360dp-h640dp-mdpi", fontScale = 2f) @Test fun theQuickPaneShowsTheModesWithLargeText() = quick()
}
