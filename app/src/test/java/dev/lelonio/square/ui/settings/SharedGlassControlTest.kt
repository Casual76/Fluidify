package dev.lelonio.square.ui.settings

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.ui.PampaAccountAction
import dev.lelonio.square.ui.components.appAccountLabels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import dev.antigravity.fluidengine.account.AccountClientConfig
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.StoreLocator
import dev.antigravity.fluidengine.ui.fluid.FluidAppearanceStrings
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.lelonio.square.R
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem
import dev.antigravity.fluidengine.foundation.EngineAppearanceOrigin
import dev.lelonio.square.ui.FluidifyTrace
import dev.lelonio.square.ui.RecompositionMark
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * VETRO, revisione (medio) and ricontrollo: the slider's value and origin are read where the slider is drawn, not
 * in the body that holds the control (in the app, `SettingsScreen` holds it and the list's builder draws it).
 *
 * The body here stands for the settings screen: it makes the control the way `rememberSharedGlass` does (three
 * states, none of them read) and hands it to a row that reads it. A drag (the draft), the store answering (the
 * stored value) and Pampa Store's origin changing wake the row and never the body. Not the whole `SettingsScreen`,
 * which needs the app's `SquareApplication`; the rule checked is the control's, the one the screen relies on.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class SharedGlassControlTest {
    @get:Rule val compose = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val stored = mutableStateOf<Float?>(0.5f)
    private val draft = mutableStateOf<Float?>(null)
    private val origin = mutableStateOf<EngineAppearanceOrigin?>(null)

    @Before fun reset() = FluidifyTrace.resetCounts()

    @After fun stop() = scope.cancel()

    @Composable
    private fun Row(control: SharedGlassControl) {
        RecompositionMark("glass-row")
        val local = control.origin?.isLocal(EngineAppearanceItem.Glass) == true
        Text("glass ${control.value} ${if (local) "local" else "shared"}")
    }

    @Test fun accentInkKeepsTheSettingsAndGuideButtonReadable() {
        for (grey in 0..255) {
            val accent = Color(grey, grey, grey)
            val a = accent.luminance() + 0.05f
            val b = settingsInk(accent).luminance() + 0.05f
            assertTrue(maxOf(a, b) / minOf(a, b) >= 4.5f)
        }
    }

    @Test fun storeMessageAndTapFollowTheSameProbe() {
        val state = mutableStateOf(GlassStoreAvailability.Unknown)
        val calls = mutableListOf<PampaAccountAction>()
        lateinit var labels: dev.antigravity.fluidengine.account.ui.PampaAccountLabels
        compose.setContent {
            labels = appAccountLabels()
            StoreAccountRow(state.value, AccountState.SignedOut, calls::add)
        }
        compose.onNodeWithText(labels.noStore).assertDoesNotExist()
        compose.onNodeWithText(labels.title).assertHasNoClickAction()
        compose.runOnIdle { state.value = GlassStoreAvailability.DifferentSignature }
        compose.onNodeWithText(labels.title).assertHasNoClickAction()
        compose.runOnIdle { state.value = GlassStoreAvailability.NoProvider }
        compose.onNodeWithText(labels.storeTooOld).performClick()
        compose.runOnIdle { state.value = GlassStoreAvailability.Absent }
        compose.onNodeWithText(labels.noStore).performClick()
        compose.runOnIdle { state.value = GlassStoreAvailability.Installed }
        compose.onNodeWithText(labels.signedOut).performClick()
        assertEquals(listOf(PampaAccountAction.UPDATE_STORE, PampaAccountAction.DOWNLOAD_STORE,
            PampaAccountAction.SIGN_IN), calls)
    }

    @Test fun aPackageWithoutTheAccountProviderIsNotASharedGlassLayer() {
        var signature = true
        var version: String? = null
        var meta: android.os.Bundle? = null
        val probe = object : StoreLocator.Probe {
            override fun provider(packageName: String, authority: String): android.os.Bundle? {
                assertEquals("com.pampa.store.account", authority)
                return meta
            }
            override fun sameSignature(packageName: String) = signature
            override fun versionName(packageName: String) = version
        }
        val locator = StoreLocator(AccountClientConfig(), false, probe)
        assertEquals(GlassStoreAvailability.Absent, glassStoreAvailability(locator, probe))
        version = "1.9.1"
        assertEquals(GlassStoreAvailability.NoProvider, glassStoreAvailability(locator, probe))
        assertEquals(null, locator.locate())
        meta = android.os.Bundle().apply { putInt(AccountProtocol.META_HOST, 1) }
        assertEquals(GlassStoreAvailability.Installed, glassStoreAvailability(locator, probe))
        assertEquals("1.9.1", locator.locate()?.versionName)
        signature = false
        assertEquals(GlassStoreAvailability.DifferentSignature, glassStoreAvailability(locator, probe))
        assertEquals(null, locator.locate())
    }

    @Test fun glassShowsTheRealOriginAndBothSettingsControlsAreActionable() {
        val writer = SharedGlassWriter(write = {}, follow = {}, shown = MutableStateFlow(null), scope = scope)
        val control = SharedGlassControl(writer, stored, origin, draft)
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        val words = FluidAppearanceStrings.fromResources(context.resources)
        val available = mutableStateOf(GlassStoreAvailability.NoProvider)
        val checked = mutableStateOf(false)
        compose.setContent {
            dev.lelonio.square.ui.theme.SquareTheme(darkTheme = false, amoled = false, systemBars = false) {
                androidx.compose.foundation.layout.Column {
                    GlassPreferenceRow(control, available.value)
                    FluidToggleRow("Canvas", checked.value, { checked.value = it })
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.glass_store_update), substring = true, useUnmergedTree = true)
            .assertExists()
        compose.onNodeWithText(words.followShared).assertDoesNotExist()
        val slider = compose.onNodeWithContentDescription(words.glassPreference)
        slider.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(0.32f)) }
        compose.runOnIdle {
            assertEquals(0.32f, writer.draft.value!!, 0.001f)
            available.value = GlassStoreAvailability.Installed
        }
        val unavailable = compose.onNodeWithText(context.getString(R.string.glass_store_unavailable),
            substring = true, useUnmergedTree = true)
        unavailable.assertDoesNotExist()
        compose.runOnIdle { origin.value = EngineAppearanceOrigin() }
        unavailable.assertExists()
        val glass = setOf(EngineAppearanceItem.Glass)
        compose.runOnIdle { origin.value = EngineAppearanceOrigin(shared = glass) }
        unavailable.assertDoesNotExist()
        compose.onNodeWithText(words.fromShared, substring = true, useUnmergedTree = true).assertExists()
        compose.runOnIdle { origin.value = EngineAppearanceOrigin(shared = glass, local = glass) }
        compose.onNodeWithText(words.localChoice, substring = true, useUnmergedTree = true).assertExists()
        compose.onNodeWithText(words.followShared).performClick()
        compose.runOnIdle { assertEquals(null, writer.draft.value) }
        val toggle = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role,
            androidx.compose.ui.semantics.Role.Switch))
        toggle.assertIsOff().performClick()
        toggle.assertIsOn()
    }

    @Test fun movingTheSliderWakesTheRowNotTheScreen() {
        val writer = SharedGlassWriter(write = {}, follow = {}, shown = MutableStateFlow(null), scope = scope)
        compose.setContent {
            RecompositionMark("settings-body")
            val control = remember { SharedGlassControl(writer, stored, origin, draft) }
            Row(control)
        }
        compose.onNodeWithText("glass 0.5 shared").assertExists()
        assertEquals(1, FluidifyTrace.count("settings-body"))
        // A drag.
        compose.runOnIdle { draft.value = 0.2f }
        compose.onNodeWithText("glass 0.2 shared").assertExists()
        // The store answers, the draft goes.
        compose.runOnIdle { stored.value = 0.2f; draft.value = null }
        compose.onNodeWithText("glass 0.2 shared").assertExists()
        // «Only in this app».
        compose.runOnIdle { origin.value = EngineAppearanceOrigin(shared = setOf(EngineAppearanceItem.Glass), local = setOf(EngineAppearanceItem.Glass)) }
        compose.onNodeWithText("glass 0.2 local").assertExists()
        assertTrue("the row did not follow", FluidifyTrace.count("glass-row") >= 3)
        assertEquals("the slider woke the screen's body", 1, FluidifyTrace.count("settings-body"))
    }
}
