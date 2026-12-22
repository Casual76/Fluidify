// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.airpods

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.lelonio.square.R
import dev.lelonio.square.airpods.ListeningMode
import dev.lelonio.square.airpods.runtime.android.tileModeLabel
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F-21, F-25, F-26: the words that ask for a setup lead to it, and the others say what they are about. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = android.app.Application::class, qualifiers = "w400dp-h900dp-mdpi")
class AirPodsSetupWayTest {
    @get:Rule val compose = createComposeRule()
    private fun word(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun pages(state: AirPodsUiState, start: AirPodsSettingsPage = AirPodsSettingsPage.Main) = compose.setContent {
        SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
            CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                AirPodsSettingsPages(state, {}, PaddingValues(0.dp), rememberGlassBackdrop(), onBack = {}, start = start)
            }
        }
    }

    private val away = uiFixture().copy(productGatePassed = false,
        availability = mapOf("setup.START_DIAGNOSTICS" to UiAvailability(false, null)))

    @Test fun whileNothingAnswersTheMainPageLeadsToTheSetupAndBackComesHome() {
        pages(away)
        // About the version, not about the pair: there is nothing to do for it (CA-12).
        compose.onNodeWithTag("airpods-gate").assertHasNoClickAction()
        compose.onNodeWithTag("airpods-open-Setup").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("airpods-page-Setup").assertIsDisplayed()
        compose.onNodeWithContentDescription(word(R.string.back)).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("airpods-page-Main").assertIsDisplayed()
    }

    @Test fun theNoticeThatAsksToVerifyThePairLeadsToTheSetup() {
        val ready = uiFixture()
        pages(ready.copy(domain = ready.domain.copy(identityReceived = null)))
        compose.onNodeWithTag("airpods-information-needed").assertHasClickAction().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("airpods-page-Setup").assertIsDisplayed()
    }

    @Test fun aRowThatAsksForAPairOpensThePageWhereOneIsChosen() {
        val asked = away.copy(availability = mapOf("setup.START_DIAGNOSTICS" to
            UiAvailability(false, word(R.string.airpods_reason_selection))))
        pages(asked, AirPodsSettingsPage.Diagnostics)
        compose.onNodeWithTag("airpods-setup-START_DIAGNOSTICS").assertHasClickAction().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("airpods-page-Setup").assertIsDisplayed()
    }

    @Test fun theAutomationsSwitchSaysWhatItIsForInsteadOfAskingForItself() {
        pages(uiFixture(), AirPodsSettingsPage.Automations)
        compose.onNodeWithText(word(R.string.airpods_automations_what), substring = true, useUnmergedTree = true).assertExists()
    }

    @Test fun theTileNamesTheModeInUse() {
        assertEquals(R.string.airpods_feature_mode_adaptive, tileModeLabel(ListeningMode.ADAPTIVE))
        assertEquals(R.string.airpods_feature_mode_anc, tileModeLabel(ListeningMode.ANC))
        assertEquals(R.string.airpods_tile_cycle, tileModeLabel(null))
    }
}
