package dev.lelonio.square.ui.airpods.host

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.lelonio.square.R
import dev.lelonio.square.airpods.runtime.android.AirPodsAndroidController
import dev.lelonio.square.airpods.runtime.storage.PairAddress
import dev.lelonio.square.airpods.runtime.storage.PairVerification
import dev.lelonio.square.ui.airpods.AirPodsUiAction
import dev.lelonio.square.ui.airpods.SetupAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

/**
 * PRESTAZIONI, revisione (grave 1): the stamp a command carries is the stamp of the state on screen, and it
 * reaches the commands even when nothing else on the screen changed.
 *
 * The owner here changes **only the consent** (a new consent generation, the same pair, the same session,
 * the same clock): the screen the host publishes is equal to the one before. Until the review the host kept
 * the state and the stamp in two places and the binding read the stamp aside whenever the state flow spoke;
 * a state flow says nothing for an equal value, so the drawn stamp stayed the old one and every command from
 * that screen was refused as stale (`airpods_host_stale`).
 *
 * And grave 3: a message of the earbuds' host is said once, not as a title and again as the text.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AirPodsHostSnapshotTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val selected = PairAddress("00:11:22:33:44:55")
    private lateinit var owner: AirPodsAndroidController
    private lateinit var host: AirPodsHost
    private lateinit var binding: AirPodsHostBinding

    @Before fun validProcessIdentity() {
        org.robolectric.shadows.ShadowProcess.setPid(41003)
        shadowOf(context).grantPermissions(android.Manifest.permission.BLUETOOTH_CONNECT)
    }

    @After fun close() = runBlocking {
        if (!::owner.isInitialized) return@runBlocking
        host.close(); owner.stopControls()
        context.unregisterReceiver(ReflectionHelpers.getField(owner, "receiver"))
        ReflectionHelpers.getField<CoroutineScope>(owner, "processScope").cancel()
    }

    @Test fun noProfileBeforeConsentAndProfileRequestedOutsideMain() {
        owner = AirPodsAndroidController(context, MutableStateFlow(false), { true }, null)
        host = AirPodsHost(context, owner)
        val threads = mutableListOf<Thread>()
        ReflectionHelpers.setField(host, "bluetooth", HostBluetooth(context, requestProfile = {
            threads.add(Thread.currentThread())
            false
        }))
        runBlocking { host.refresh(); host.refreshCandidates() }
        assertTrue(threads.isEmpty())
        context.getSharedPreferences("airpods_access", 0).edit().putBoolean("noticeAccepted", true).commit()
        owner.store.transaction { it.copy(start = it.start.copy(consentGeneration = 1)) to Unit }.getOrThrow()
        runBlocking { host.refresh() }
        assertNotEquals(android.os.Looper.getMainLooper().thread, threads.single())
    }

    @Test fun changingConsentDuringTheLastReadRetriesWithoutAnotherEvent() {
        owner = consentOwner()
        var reads = 0
        val registry = object : dev.lelonio.square.airpods.runtime.lifecycle.CompanionRegistryFacade by owner.companionRegistry {
            override fun ownAssociations(): List<dev.lelonio.square.airpods.runtime.lifecycle.OwnedAssociation> {
                if (reads++ == 0) owner.store.transaction { it.copy(start = it.start.copy(consentGeneration = 7)) to Unit }.getOrThrow()
                return emptyList()
            }
        }
        host = AirPodsHost(context, owner, associationRegistry = registry)
        runBlocking { host.refresh() }
        assertTrue(host.stamp?.matches(owner.store.snapshot().getOrThrow(), owner.state.value.generation) == true)
        assertTrue(reads >= 2)
    }

    /** An owner with a pair chosen and set up, as the facade tests have it. */
    private fun consentOwner(): AirPodsAndroidController {
        val device = context.getSystemService(android.bluetooth.BluetoothManager::class.java).adapter.getRemoteDevice(selected.value)
        shadowOf(device).setBondState(android.bluetooth.BluetoothDevice.BOND_BONDED)
        return AirPodsAndroidController(context, MutableStateFlow(false), { true }, null).also { owner ->
            owner.store.select(selected).getOrThrow()
            owner.store.recordSetup(selected, PairVerification("A3063", android.os.Build.FINGERPRINT, 1)).getOrThrow()
        }
    }

    private fun compose(notices: (@androidx.compose.runtime.Composable () -> FluidNotificationHostState?) = { null }) {
        owner = consentOwner()
        // The clock held still: two refreshes in the same millisecond, as in a burst of them on the phone.
        host = AirPodsHost(context, owner, now = { 1_000L })
        compose.setContent {
            val state = notices()
            Box(Modifier.fillMaxSize()) {
                binding = rememberAirPodsHostBinding(host, state)
                if (state != null) FluidNotificationHost(state, Modifier.align(Alignment.TopCenter))
            }
        }
        compose.waitForIdle()
        runBlocking { host.refresh() }
        compose.waitForIdle()
    }

    /** Only the consent moves: a new generation, nothing the screen shows. */
    private fun changeOnlyTheConsent() {
        owner.store.transaction { data ->
            data.copy(start = data.start.copy(consentGeneration = data.start.consentGeneration + 1)) to Unit
        }.getOrThrow()
    }

    @Test(timeout = 30_000) fun aConsentOnlyChangeReachesTheNextCommand() {
        compose()
        // No frame runs until the test asks for one.
        compose.mainClock.autoAdvance = false
        runBlocking { host.refresh() }
        compose.waitForIdle()
        val shown = host.state.value
        changeOnlyTheConsent()
        runBlocking { host.refresh() }
        compose.waitForIdle()
        assertEquals("the scenario: the screen is the same as before", shown, host.state.value)
        // The frame that draws what the host published, and commits its stamp for the commands.
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()

        // A command from that screen: one that is always allowed and leaves a trace of its own.
        assertFalse(owner.diagnostics.collecting.value)
        compose.runOnIdle { binding.binding.dispatch(AirPodsUiAction.Setup(SetupAction.START_DIAGNOSTICS)) }
        compose.mainClock.autoAdvance = true
        val stale = context.getString(R.string.airpods_host_stale)
        compose.waitUntil(10_000) { owner.diagnostics.collecting.value || stale in host.state.value.diagnostics }
        assertFalse("the command was refused as stale: ${host.state.value.diagnostics}", stale in host.state.value.diagnostics)
        assertTrue(owner.diagnostics.collecting.value)
    }

    @Test(timeout = 20_000) fun aMessageOfTheEarbudsIsSaidOnce() {
        compose(notices = { rememberFluidNotificationHostState() })
        // refresh() publishes on a worker. Wait for the binding to receive it and
        // for the frame that commits the matching stamp before tapping the row.
        compose.waitUntil(10_000) { binding.binding.state.bluetoothGranted }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle { binding.binding.dispatch(AirPodsUiAction.Setup(SetupAction.TILE_INSTRUCTIONS)) }
        val tile = context.getString(R.string.airpods_host_tile)
        val stale = context.getString(R.string.airpods_host_stale)
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(tile, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() ||
                stale in host.state.value.diagnostics
        }
        assertFalse("refused as stale: ${host.state.value.diagnostics}", stale in host.state.value.diagnostics)
        assertEquals("the title and the text were the same words", 1,
            compose.onAllNodesWithText(tile, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    /** An action that really is dropped says so on the page where it was tapped, not only in Diagnostics. */
    private fun droppedActionIsTold(action: SetupAction, change: () -> Unit) {
        compose(notices = { rememberFluidNotificationHostState() })
        compose.waitUntil(10_000) { binding.binding.state.bluetoothGranted }
        compose.mainClock.advanceTimeByFrame()
        change()
        compose.runOnIdle { binding.binding.dispatch(AirPodsUiAction.Setup(action)) }
        val stale = context.getString(R.string.airpods_host_stale)
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(stale, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test(timeout = 30_000) fun forgettingThePairOnScreenAfterAHandoverLeavesTheOtherAlone() {
        val other = PairAddress("00:11:22:33:44:66")
        compose(notices = { rememberFluidNotificationHostState() })
        compose.waitUntil(10_000) { binding.binding.state.bluetoothGranted }
        compose.mainClock.advanceTimeByFrame()
        owner.store.select(other).getOrThrow()
        val before = owner.store.snapshot().getOrThrow()
        compose.runOnIdle { binding.binding.dispatch(AirPodsUiAction.Setup(SetupAction.FORGET)) }
        compose.waitUntil(10_000) { selected in owner.store.snapshot().getOrThrow().excludedFromDiscovery }
        val data = owner.store.snapshot().getOrThrow()
        assertEquals(other, data.selectedPair)
        assertFalse(selected in data.pairs)
        assertEquals(before.start, data.start)
    }

    @Test(timeout = 30_000) fun anyOtherStaleCommandIsToldToo() =
        droppedActionIsTold(SetupAction.VERIFY_SELECTED, ::changeOnlyTheConsent)
}
