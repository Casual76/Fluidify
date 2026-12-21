// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.airpods

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.ui.fluid.*
import dev.lelonio.square.R
import dev.lelonio.square.airpods.*
import dev.lelonio.square.airpods.runtime.android.ControlChannelRecovery
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What the review of 21/12 asked the main page to say. Real page, synthetic state. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w800dp-h1000dp-mdpi")
class AirPodsRevisionPageTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val actions = mutableListOf<AirPodsUiAction>()

    private fun show(state: AirPodsUiState) {
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                val backdrop = rememberGlassBackdrop()
                CompositionLocalProvider(LocalGlassBackdrop provides backdrop,
                    LocalFluidGlassModalHostState provides rememberFluidGlassModalHostState(),
                    LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
                    Box(Modifier.fillMaxSize()) { AirPodsSettingsContent(state, actions::add) }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test fun thePageSaysThatTheAudioIsOnAnotherDevice() {
        val base = uiFixture()
        show(base.copy(domain = base.domain.copy(audioMovedElsewhere = Received(true, 1_000, base.domain.generation))))
        compose.onNodeWithText(context.getString(R.string.airpods_audio_moved_other_device)).assertExists()
    }
    @Test fun aRemarkOfAnEarlierSessionIsNotShown() {
        val base = uiFixture()
        show(base.copy(domain = base.domain.copy(audioMovedElsewhere = Received(true, 1_000, base.domain.generation - 1))))
        compose.onNodeWithText(context.getString(R.string.airpods_audio_moved_other_device)).assertDoesNotExist()
    }
    @Test fun aLostControlChannelOffersToTryAgain() {
        val base = uiFixture()
        show(base.copy(enabled = false, controlRecovery = ControlChannelRecovery.WAITING,
            domain = base.domain.copy(stage = AacpStage.ERROR),
            availability = mapOf("setup.RETRY_CONTROLS" to UiAvailability(true))))
        compose.onNodeWithText(context.getString(R.string.airpods_feature_retry)).performScrollTo().performClick()
        assertEquals(listOf("RETRY_CONTROLS"), actions.map { (it as AirPodsUiAction.Setup).action.name })
    }
    @Test fun withNothingToTryAgainThereIsNoButton() {
        show(uiFixture())
        compose.onNodeWithText(context.getString(R.string.airpods_feature_retry)).assertDoesNotExist()
    }

    private fun earSwitchOn(host: dev.lelonio.square.airpods.runtime.storage.HostSettings): AirPodsUiState = uiFixture().let { base ->
        base.copy(pair = base.pair.copy(host = host),
            availability = dev.lelonio.square.airpods.protocol.AirPodsProperties.controls.associate { "property.${it.property}" to UiAvailability(true) } +
                LocalToggle.entries.flatMap { listOf("local.$it.enable", "local.$it.disable") }.associateWith { UiAvailability(true) },
            domain = base.domain.copy(properties = base.domain.properties + (CommandProperty.EAR_DETECTION_CONFIG to
                Received(dev.lelonio.square.airpods.protocol.PropertyValue.Number(1), 1_000, base.domain.generation))))
    }
    private fun spoken(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
        .config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].joinToString()

    @Test fun earDetectionSwitchedOnBeforeWithoutAutomationsPromisesNothing() {
        show(earSwitchOn(dev.lelonio.square.airpods.runtime.storage.HostSettings(earPause = true, earResume = true)))
        compose.onNodeWithTag("airpods-switch-EAR_DETECTION_CONFIG").performScrollTo().assertIsOn()
        assertFalse(spoken("airpods-switch-EAR_DETECTION_CONFIG").contains(context.getString(R.string.airpods_desc_ear_detection)))
    }
    @Test fun earDetectionThatWorksKeepsItsDescription() {
        show(earSwitchOn(dev.lelonio.square.airpods.runtime.storage.HostSettings(earPause = true, earResume = true,
            automationsEnabled = true, fluidifyBackgroundEnabled = true)))
        assertTrue(spoken("airpods-switch-EAR_DETECTION_CONFIG").contains(context.getString(R.string.airpods_desc_ear_detection)))
    }
}
