// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.airpods.host

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.antigravity.fluidengine.ui.fluid.*
import dev.lelonio.square.R
import dev.lelonio.square.airpods.runtime.android.*
import dev.lelonio.square.airpods.runtime.lifecycle.ExitHistory
import dev.lelonio.square.airpods.runtime.lifecycle.ExitHistoryProvider
import dev.lelonio.square.airpods.runtime.storage.PairAddress
import dev.lelonio.square.ui.airpods.*
import dev.lelonio.square.ui.theme.SquareTheme
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35], qualifiers = "it-w412dp-h850dp-mdpi")
class S25AccessTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val screen = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }

    private enum class Dismiss { Cancel, Back, Page }

    private fun access(grant: Boolean, alreadyGranted: Boolean = false, dismiss: Dismiss? = null) {
        org.robolectric.shadows.ShadowProcess.setPid(41857)
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_BLUETOOTH, true)
        // Robolectric assigns the grant to the simulated process. Set its PID first.
        if (alreadyGranted) shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        else shadowOf(app).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        assertEquals(alreadyGranted,
            app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED)
        val expectedRequests = if (alreadyGranted) 0 else 1
        val pair = PairAddress("AA:BB:CC:DD:EE:57")
        var requests = 0
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
                input: I, options: ActivityOptionsCompat?) {
                assertEquals(Manifest.permission.BLUETOOTH_CONNECT, input)
                requests++
                if (grant) shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
                dispatchResult(requestCode, grant)
            }
        }
        val results = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = registry
        }
        val facts = object : BluetoothRuntimeFacts {
            override val adapter: BluetoothAdapter? = null
            override fun permitted() = app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
            override fun bond(address: PairAddress) = BondFact.BONDED
            override fun connection(address: PairAddress) = ProfileConnection.CONNECTED
            override fun connectedAudio() = listOf(ConnectedAudio(pair, true))
            override fun prepare() = Unit
            override fun whenProfileReady(ready: () -> Unit): AutoCloseable? = null
            override fun audioSettingsIntent() = Intent()
        }
        val owner = AirPodsAndroidController(app, MutableStateFlow(true), { true }, null,
            factsOverride = facts, exitHistoryOverride = ExitHistoryProvider { ExitHistory.Available(emptyList()) })
        val host = AirPodsHost(app, owner)
        val binding = AirPodsHostBinding(AirPodsUiBinding(uiFixture(), {}, {}), host, false, null, {})
        var generation by mutableIntStateOf(0)
        var page by mutableStateOf(false)
        try {
            compose.runOnIdle { screen.lifecycle.currentState = Lifecycle.State.RESUMED }
            compose.setContent {
                SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                    CompositionLocalProvider(LocalLifecycleOwner provides screen, LocalActivityResultRegistryOwner provides results) {
                        val ground = rememberGlassBackdrop()
                        CompositionLocalProvider(LocalGlassBackdrop provides ground) {
                            key(generation) { AirPodsAccess(binding) }
                            if (page) AirPodsHostPage(binding, PaddingValues(), ground, true, {})
                        }
                    }
                }
            }
            compose.onNodeWithText(app.getString(R.string.airpods_feature_exclusive_summary)).assertIsDisplayed()
            assertEquals(0, requests)
            assertFalse(owner.hasAdmission())
            if (dismiss != null) {
                if (dismiss == Dismiss.Back) compose.runOnIdle {
                    val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.activity.ComponentDialog
                    dialog.onBackPressedDispatcher.onBackPressed()
                } else compose.onNodeWithText(app.getString(R.string.cancel)).performClick()
                val warning = compose.onNodeWithText(app.getString(R.string.airpods_feature_exclusive_summary))
                warning.assertDoesNotExist()
                assertFalse(owner.hasAdmission())
                assertEquals(0, requests)
                if (dismiss == Dismiss.Page) {
                    compose.runOnIdle { page = true }
                    compose.onNodeWithText(app.getString(R.string.airpods_feature_bluetooth_access))
                        .performScrollTo().performClick()
                } else {
                    compose.runOnIdle { screen.lifecycle.currentState = Lifecycle.State.CREATED }
                    compose.runOnIdle { generation++; screen.lifecycle.currentState = Lifecycle.State.RESUMED }
                }
                warning.assertIsDisplayed()
            }
            compose.onNodeWithText(app.getString(R.string.batch_continue)).performClick()
            compose.waitUntil(5_000) { requests == expectedRequests && (!grant || owner.hasAdmission()) }
            compose.runOnIdle { screen.lifecycle.currentState = Lifecycle.State.CREATED }
            compose.runOnIdle { generation++; screen.lifecycle.currentState = Lifecycle.State.RESUMED }
            compose.waitForIdle()
            assertEquals(expectedRequests, requests)
            assertEquals(grant, owner.hasAdmission())
            compose.onNodeWithText(app.getString(R.string.airpods_feature_exclusive_summary)).assertDoesNotExist()
        } finally {
            runBlocking { owner.stopControls() }
            host.close()
            app.unregisterReceiver(ReflectionHelpers.getField<BroadcastReceiver>(owner, "receiver"))
            ReflectionHelpers.getField<CoroutineScope>(owner, "processScope").cancel()
        }
    }

    @Test fun accessAlreadyGrantedStillShowsTheWarningBeforeStarting() =
        access(grant = true, alreadyGranted = true)

    @Test fun warningThenSinglePermissionRequestAndAutomaticProbe() = access(true)
    @Test fun denialSurvivesRecompositionAndResume() = access(false)

    @Test fun manualSetupReloadsAfterReturningFromBluetoothSettings() {
        var loads = 0
        compose.runOnIdle { screen.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.setContent {
            SquareTheme(darkTheme = true, amoled = false, systemBars = false) {
                val backdrop = rememberGlassBackdrop()
                CompositionLocalProvider(LocalLifecycleOwner provides screen, LocalGlassBackdrop provides backdrop) {
                    AirPodsSettingsPages(uiFixture(), {}, PaddingValues(), backdrop, {},
                        start = AirPodsSettingsPage.Setup, loadManualCandidates = { loads++ })
                }
            }
        }
        compose.runOnIdle { assertEquals(1, loads); screen.lifecycle.currentState = Lifecycle.State.CREATED }
        compose.runOnIdle { screen.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.runOnIdle { assertEquals(2, loads) }
    }

    @Test fun cancelIsLimitedToThisOpening() = access(true, dismiss = Dismiss.Cancel)
    @Test fun backIsLimitedToThisOpening() = access(true, alreadyGranted = true, dismiss = Dismiss.Back)
    @Test fun pageCanReopenTheWarningWithoutANewOpening() = access(true, alreadyGranted = true, dismiss = Dismiss.Page)
}
