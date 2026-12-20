// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.settings

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onLast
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
import dev.lelonio.square.playback.soloist.Soloist
import dev.lelonio.square.playback.soloist.SoloistDownloads
import dev.lelonio.square.playback.soloist.SoloistSettings
import dev.lelonio.square.playback.soloist.SoloistRuntime
import dev.lelonio.square.R
import dev.lelonio.square.ui.soloist.SoloistSetup
import dev.lelonio.square.ui.theme.SquareTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w440dp-h1000dp-mdpi")
class SoloistLosslessUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun cacheSectionRequiresConfirmationAndRefreshesTheSize() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        // Robolectric doesn't install native libraries. Supply the same empty
        // directory as the service tests, without starting a native process.
        context.applicationInfo.nativeLibraryDir = context.cacheDir.resolve("fixture-native").absolutePath
        // One Soloist for the whole process: made by an earlier test, it would look in that test's folder.
        val earlier = Soloist.existing()
        ReflectionHelpers.setStaticField(Soloist::class.java, "instance", null)
        try { clearTheCache(context) } finally { ReflectionHelpers.setStaticField(Soloist::class.java, "instance", earlier) }
    }

    private fun clearTheCache(context: Application) {
        val home = SoloistRuntime.home(context)
        val temp = home.resolve("cache/fixture").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(4096)) }
        val other = home.resolve("data/fixture").apply { parentFile!!.mkdirs(); writeText("session") }
        val clear = context.getString(R.string.soloist_cache_clear)
        compose.setContent {
            val modal = rememberFluidGlassModalHostState()
            val backdrop = rememberGlassBackdrop()
            CompositionLocalProvider(
                LocalFluidGlassModalHostState provides modal,
                LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
            ) {
                SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                    SoloistCacheSection()
                    FluidGlassModalHost(modal, backdrop)
                }
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText(clear).fetchSemanticsNodes().size == 1 }
        compose.onNodeWithText(clear).performClick()
        compose.onNodeWithText(context.getString(R.string.soloist_cancel)).performClick()
        compose.waitForIdle()
        assertTrue(temp.isFile)
        compose.onNodeWithText(clear).performClick()
        compose.onAllNodes(hasText(clear) and hasClickAction()).onLast().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText(context.getString(R.string.soloist_cache_cleared))
            .fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(clear).assertDoesNotExist()
        assertFalse(temp.exists())
        assertTrue(other.readText() == "session")
    }

    @Test fun downloadedSongChoiceIsWifiByDefaultAndSurvivesReopening() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val settings = SoloistSettings(context)
        assertTrue(settings.downloads.value == SoloistDownloads.WIFI)
        compose.setContent {
            SquareTheme(darkTheme = false, amoled = false, systemBars = false) { SoloistDownloadChoices(settings) }
        }
        for ((label, wanted) in listOf(
            R.string.soloist_downloads_always to SoloistDownloads.ONLINE,
            R.string.soloist_downloads_never to SoloistDownloads.NEVER,
            R.string.soloist_downloads_wifi to SoloistDownloads.WIFI,
        )) {
            compose.onNodeWithText(context.getString(label)).performClick()
            compose.waitForIdle()
            assertTrue(SoloistSettings(context).downloads.value == wanted)
        }
    }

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
