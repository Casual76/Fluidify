// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.settings

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.foundation.EngineConfig
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentRequirement
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabStore
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.lab.FluidLabTags
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.lelonio.square.FluidifyExperiments
import dev.lelonio.square.data.QualityStore
import dev.lelonio.square.ui.soloist.SoloistSetup
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w440dp-h1000dp-mdpi")
class SoloistLosslessUiTest {
    @get:Rule val compose = createComposeRule()

    private fun lab(runtime: Boolean = true, arm64: Boolean = true): FluidLab {
        val experiment = FluidifyExperiments.soloist(
            runtimePresent = { runtime },
            arm64 = FluidExperimentRequirement.arm64 { listOf(if (arm64) "arm64-v8a" else "armeabi-v7a") },
        )
        return FluidLab(listOf(experiment), FluidLabStore.inMemory())
    }

    @Test fun qualityOpensTheActualExperimentAndStillRequiresConfirmation() {
        val lab = lab()
        val store = QualityStore(ApplicationProvider.getApplicationContext())
        compose.setContent {
            val modal = rememberFluidGlassModalHostState()
            val backdrop = rememberGlassBackdrop()
            CompositionLocalProvider(
                LocalFluidGlassModalHostState provides modal,
                LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
            ) {
                SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                    QualitySection(store, lab)
                    FluidGlassModalHost(modal, backdrop)
                }
            }
        }
        compose.onNodeWithText("an experimental feature", substring = true).assertExists()
        compose.onNodeWithText("Lossless").performClick()
        compose.onNodeWithTag(FluidLabTags.experiment("soloist")).performClick()
        compose.onNodeWithTag(FluidLabTags.Confirm).assertExists()
        assertFalse(lab.isEnabled("soloist"))
    }

    @Test fun noLinkWithoutArm64OrRuntimeOrWhenDisabledRemotely() {
        val suspended = lab().apply {
            applyRemote(EngineConfig(flags = mapOf("experiment.soloist.off" to true), fetchedAtEpochMillis = 1))
        }
        val hidden = lab().apply {
            applyRemote(EngineConfig(flags = mapOf("experiment.soloist.hidden" to true), fetchedAtEpochMillis = 1))
        }
        val labs = listOf(lab(runtime = false), lab(arm64 = false), suspended, hidden)
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                FluidListGroup { labs.forEach { SoloistLosslessRow(it) { error("must not read the vault") } } }
            }
        }
        compose.onNodeWithText("Lossless").assertDoesNotExist()
    }

    @Test fun unfinishedSetupOpensTheGuideAndTheLinkGoesAwayWhenReady() {
        val lab = lab().also { FluidifyExperiments.setSoloist(it, true) }
        val complete = mutableStateOf(false)
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                FluidListGroup { SoloistLosslessRow(lab) { complete.value } }
            }
        }
        try {
            compose.onNodeWithText("Lossless").performClick()
            assertTrue(SoloistSetup.guideRequested.value)
        } finally {
            SoloistSetup.closeGuide()
        }
        compose.runOnIdle { complete.value = true }
        compose.onNodeWithText("Lossless").assertDoesNotExist()
    }
}
