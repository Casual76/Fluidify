// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.android

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import android.os.Looper
import dev.lelonio.square.airpods.AirPodsTransportOwnership
import dev.lelonio.square.airpods.runtime.lifecycle.*
import dev.lelonio.square.airpods.runtime.storage.*
import kotlinx.coroutines.*
import dev.lelonio.square.airpods.runtime.AirPodsForegroundState
import android.bluetooth.BluetoothProfile
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Real receiver/controller, start gate, persistence, link lifetimes and process ownership.
 * Fake profile facts, companion association and FGS scheduling; no transport or device.
 * Prepared for the coordinator's serial test run. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class AirPodsAutomaticReconnectTest {
    @Before fun processIdentity() { org.robolectric.shadows.ShadowProcess.setPid(41049) }

    internal class SchedulingContext(base: Context) : ContextWrapper(base) {
        @Volatile var starts = 0
        var gate: Any? = null
        var queriedUnderGate = false
        override fun getPackageManager(): PackageManager {
            if (gate?.let(Thread::holdsLock) == true) queriedUnderGate = true
            return super.getPackageManager()
        }
        var refuse = false
        var backgroundPermission = true
        override fun checkSelfPermission(permission: String) =
            if (permission == Manifest.permission.REQUEST_COMPANION_START_FOREGROUND_SERVICES_FROM_BACKGROUND && !backgroundPermission)
                PackageManager.PERMISSION_DENIED else PackageManager.PERMISSION_GRANTED
        override fun startForegroundService(service: Intent): ComponentName {
            starts++
            if (refuse) throw IllegalStateException("FGS denied")
            return ComponentName(this, AirPodsControlService::class.java)
        }
    }
    internal class Disk : RuntimePersistence {
        private var bytes: ByteArray? = null
        override fun read() = bytes?.copyOf()
        override fun commit(bytes: ByteArray): Boolean { this.bytes = bytes.copyOf(); return true }
    }
    internal class Facts : BluetoothRuntimeFacts {
        override val adapter: BluetoothAdapter? = null
        var audio: List<ConnectedAudio>? = emptyList()
        override fun connectedAudio() = audio
        var permission = true
        var bonded = true
        var profile = ProfileConnection.DISCONNECTED
        var offline: PairAddress? = null
        var aacpBond: Boolean? = true
        override fun hasBondedAacp(excluded: Set<PairAddress>) = aacpBond
        var profileRequests = 0
        val callbacks = mutableListOf<() -> Unit>()
        var unbonded: PairAddress? = null
        var unresolved: PairAddress? = null
        val mainReads = java.util.concurrent.atomic.AtomicInteger()
        private fun read() { if (Looper.myLooper() == Looper.getMainLooper()) mainReads.incrementAndGet() }
        override fun permitted(): Boolean { read(); return permission }
        override fun bond(address: PairAddress): BondFact {
            read()
            return if (aacpBond == null) BondFact.UNKNOWN else if (bonded && address != unbonded) BondFact.BONDED else BondFact.NONE
        }
        override fun connection(address: PairAddress) = when (address) {
            offline -> ProfileConnection.DISCONNECTED
            unresolved -> ProfileConnection.UNRESOLVED
            else -> profile
        }
        override fun prepare() = Unit
        override fun whenProfileReady(ready: () -> Unit): AutoCloseable {
            profileRequests++; callbacks.add(ready)
            return AutoCloseable { callbacks.remove(ready) }
        }
        override fun audioSettingsIntent() = Intent()
        fun ready(connection: ProfileConnection = ProfileConnection.CONNECTED) {
            profile = connection; callbacks.toList().forEach { it() }
        }
    }
    internal class Fixture(val disk: Disk = Disk(), seedVerified: Boolean = true) : AutoCloseable {
        val context = SchedulingContext(RuntimeEnvironment.getApplication())
        val pair = PairAddress("AA:BB:CC:DD:EE:49")
        val facts = Facts()
        val visible = AirPodsForegroundState()
        var associationPresent = true
        var observationStarts = 0
        var history: ExitHistory = ExitHistory.Available(emptyList())
        val registry = object : CompanionRegistryFacade {
            override fun hasFeature() = true
            override fun hasObservePermission() = true
            override fun isBonded(address: PairAddress) = facts.bonded(address)
            override fun ownAssociations() = if (associationPresent)
                listOf(OwnedAssociation(49, pair, context.packageName)) else emptyList()
            override fun start(registration: ObservationRegistration): Boolean { observationStarts++; return true }
            override fun stop(registration: ObservationRegistration) = true
            override fun disassociate(association: OwnedAssociation) = true
        }
        val controller = AirPodsAndroidController(context, visible, { true }, null,
            factsOverride = facts, registryOverride = registry,
            exitHistoryOverride = ExitHistoryProvider { history },
            runtimeDispatcher = Dispatchers.Unconfined, persistenceOverride = disk)
        val gate: AirPodsStartGate = ReflectionHelpers.getField(controller, "gate")
        init {
            context.gate = gate
            if (seedVerified) {
                seed()
                controller.updateConnectionReceiver()
            }
        }
        private fun seed() {
            controller.store.select(pair).getOrThrow()
            controller.store.recordSetup(pair, PairVerification("A3063", Build.FINGERPRINT, 1)).getOrThrow()
            controller.store.configure(pair) { it.copy(host = it.host.copy(fluidifyBackgroundEnabled = true)) }.getOrThrow()
            controller.store.transaction { it.copy(pocMigrationCompleted = true,
                start = StartState(enabled = true, consentGeneration = 7)) to Unit }.getOrThrow()
        }
        fun data() = controller.store.snapshot().getOrThrow()
        /** Unconfined does not make cold migration synchronous: migrateInto uses real IO.
         * Join only the finite ingress workers created by this action, leaving the permanent
         * visibility collector and future profile callbacks untouched. This preserves the real
         * receiver/presence path and makes negative checks wait for a real admission decision. */
        private fun ingress(action: () -> Unit) {
            val process = ReflectionHelpers.getField<CoroutineScope>(controller, "processScope")
                .coroutineContext[Job]!!
            val existing = process.children.toSet()
            action()
            val workers = process.children.filter { it !in existing }.toList()
            runBlocking { withTimeout(5_000) { workers.joinAll() } }
            workers.forEach { assertFalse("ingress worker failed or was cancelled", it.isCancelled) }
        }
        fun broadcast(device: PairAddress? = null, previous: Int = -1,
            state: Int = BluetoothProfile.STATE_CONNECTED) = ingress {
            val event = Intent(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            if (device != null) {
                event.putExtra(BluetoothProfile.EXTRA_PREVIOUS_STATE, previous)
                event.putExtra(BluetoothProfile.EXTRA_STATE, state)
                event.putExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothAdapter.getDefaultAdapter().getRemoteDevice(device.value))
            }
            ReflectionHelpers.getField<BroadcastReceiver>(controller, "receiver").onReceive(context, event)
        }
        /** Choosing a row also starts a search. Unconfined runs the visibility collector inside
         * AirPodsForegroundState's lock, so a test that leaves the app must not overlap it. */
        fun select(pair: PairAddress) = ingress { runBlocking { controller.selectPair(pair).getOrThrow() } }
        fun grant() {
            context.getSharedPreferences("airpods_access", Context.MODE_PRIVATE).edit()
                .putBoolean("noticeAccepted", true).commit()
            visible.value = true
            runBlocking { controller.discover() }
        }
        fun subscribed() = context.packageManager.getComponentEnabledSetting(
            ComponentName(context, AirPodsConnectionReceiver::class.java)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        fun system(boot: Boolean = false, previous: Int = -1, device: PairAddress? = pair,
            state: Int = BluetoothProfile.STATE_CONNECTED, update: Boolean = false) = ingress {
            ReflectionHelpers.setStaticField(AirPodsAndroidRuntime::class.java, "installed", controller)
            try {
                if (update) AirPodsBootReceiver().onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
                else if (boot) AirPodsBootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
                else if (subscribed()) AirPodsConnectionReceiver().onReceive(context, Intent(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
                    .apply {
                        if (device != null) putExtra(BluetoothDevice.EXTRA_DEVICE,
                            BluetoothAdapter.getDefaultAdapter().getRemoteDevice(device.value))
                    }
                    .putExtra(BluetoothProfile.EXTRA_PREVIOUS_STATE, previous)
                    .putExtra(BluetoothProfile.EXTRA_STATE, state))
            } finally {
                ReflectionHelpers.setStaticField(AirPodsAndroidRuntime::class.java, "installed", null)
            }
        }
        fun presence() = ingress { controller.presence(pair.value, 49) }
        fun lease() = ReflectionHelpers.getField<AirPodsTransportOwnership.Lease>(controller, "transportLease")
        override fun close() {
            runBlocking { controller.stopControls() }
            context.unregisterReceiver(ReflectionHelpers.getField(controller, "receiver"))
            controller.finishWorkers()
        }
    }

    private fun Fixture.audioOn() {
        facts.profile = ProfileConnection.CONNECTED
        facts.audio = listOf(ConnectedAudio(pair, false))
    }

    @Test fun androidSettingsGrantWakesAColdReceiverWithNoAppOpening() {
        val disk = Disk()
        Fixture(disk).let { f ->
            f.audioOn()
            f.system()
            f.facts.permission = false
            runBlocking { f.controller.permissionsChanged() }
            assertFalse(f.controller.hasAdmission())
            assertEquals(SuppressReason.REVOKED, f.data().start.suppressReason)
            f.context.unregisterReceiver(ReflectionHelpers.getField(f.controller, "receiver"))
            ReflectionHelpers.getField<CoroutineScope>(f.controller, "processScope").cancel()
        }
        Fixture(disk, seedVerified = false).use { f ->
            f.audioOn()
            f.system()
            assertEquals(f.pair, f.controller.admittedTicket()?.address)
        }
    }

    @Test fun updateRepairsReceiverDisabledByEarlierRevocationWithoutReadingBluetooth() = Fixture().use { f ->
        f.audioOn()
        f.system()
        f.facts.permission = false
        runBlocking { f.controller.permissionsChanged() }
        setConnectionReceiverEnabled(f.context, false)
        f.system(update = true)
        assertTrue(f.subscribed())
        assertFalse(f.controller.hasAdmission())
        f.facts.permission = true
        f.system()
        assertTrue(f.controller.hasAdmission())
    }

    @Test fun stopAndDisableSurviveRebondAndVerification() {
        for (reason in listOf(SuppressReason.USER_STOP, SuppressReason.DISABLED)) Fixture().use { f ->
            f.audioOn()
            f.system()
            runBlocking { f.controller.stopControls(reason) }
            f.visible.value = true
            f.controller.setSetupVisible(true)
            assertEquals(GateResult.Denied(GateReason.SUPPRESSED), runBlocking { f.controller.beginVerification() })
            f.facts.bonded = false
            f.broadcast()
            assertNull(f.data().selectedPair)
            f.facts.bonded = true
            f.system(update = true)
            f.broadcast()
            assertEquals(reason, f.data().start.userStop)
            assertFalse(f.subscribed())
            assertFalse(f.controller.hasAdmission())
        }
    }

    @Test fun liveReceiverRestoresPermissionBeforeAdmission() = Fixture().use { f ->
        f.audioOn()
        f.system()
        f.facts.permission = false
        f.broadcast()
        f.facts.permission = true
        f.broadcast()
        assertEquals(2, f.context.starts)
    }

    @Test fun androidRebondRestartsEvenWithoutCachedUuids() = Fixture().use { f ->
        f.facts.aacpBond = false
        f.audioOn()
        f.system()
        f.facts.bonded = false
        f.facts.profile = ProfileConnection.DISCONNECTED
        f.facts.audio = emptyList()
        f.broadcast()
        val data = f.data()
        assertNull(data.selectedPair)
        assertFalse(f.pair in data.excludedFromDiscovery)
        assertFalse(data.start.suppressUntilExplicitResume)
        assertTrue(f.subscribed())
        f.facts.bonded = true
        f.audioOn()
        f.system(previous = BluetoothProfile.STATE_CONNECTING)
        assertEquals(f.pair, f.controller.admittedTicket()?.address)
        assertEquals(2, f.context.starts)
    }

    @Test fun stopSurvivesTechnicalFailureOnDisk() = Fixture().use { f ->
        runBlocking { f.controller.stopControls() }
        f.gate.stop(SuppressReason.START_FAILED)
        val saved = AirPodsRuntimeStore(f.disk).snapshot().getOrThrow().start
        assertEquals(SuppressReason.USER_STOP, saved.suppressReason)
        assertEquals(SuppressReason.START_FAILED, saved.interruption)
        assertTrue(saved.suppressUntilExplicitResume)
        f.audioOn()
        f.system(update = true)
        assertFalse(f.controller.hasAdmission())
        assertFalse(f.subscribed())
    }

    @Test fun confirmedCleanupRecoversStartFailureInTheSameProcess() = Fixture().use { f ->
        f.audioOn()
        f.gate.stop(SuppressReason.START_FAILED)
        f.controller.updateConnectionReceiver()
        f.system()
        assertEquals(f.pair, f.controller.admittedTicket()?.address)
        assertNull(f.data().start.suppressReason)
    }

    @Test fun explicitResumeRemainsAvailableAfterStoppingAnUnverifiedSelection() = Fixture(seedVerified = false).use { f ->
        f.grant()
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, true))
        f.controller.setSetupVisible(true)
        val host = dev.lelonio.square.ui.airpods.host.AirPodsHost(f.context, f.controller)
        try {
            runBlocking {
                f.controller.selectPair(f.pair).getOrThrow()
                assertTrue(f.controller.beginVerification() is GateResult.Started)
                f.controller.stopControls()
                host.refresh()
                assertTrue(host.state.value.allowed("setup.RESUME"))
                assertFalse(host.state.value.allowed("setup.VERIFY_SELECTED"))
                assertEquals(SuppressReason.USER_STOP, f.data().start.userStop)
                assertTrue(f.controller.enableOrResume() is GateResult.Resumed)
            }
            assertTrue(f.controller.admittedTicket()?.provisional == true)
            assertFalse(f.data().start.blocked)
        } finally { host.close() }
    }

    @Test fun leavingPairVerificationNeverStopsTheNextLink() = Fixture().use { f ->
        f.visible.value = true
        f.audioOn()
        f.controller.setSetupVisible(true)
        assertTrue(runBlocking { f.controller.beginVerification() } is GateResult.Started)
        f.controller.setSetupVisible(false)
        runBlocking { withTimeout(4_000) {
            while (f.controller.admittedTicket()?.purpose != ConnectionPurpose.PRODUCT) delay(5)
        } }
        assertFalse(f.data().start.blocked)
        f.facts.profile = ProfileConnection.DISCONNECTED
        f.broadcast()
        f.audioOn()
        f.system()
        assertEquals(ConnectionPurpose.PRODUCT, f.controller.admittedTicket()?.purpose)
    }

    @Test fun configurePreservesTheNewLinkAcrossEof() = Fixture().use { f ->
        f.audioOn()
        f.system()
        val old = requireNotNull(f.controller.admittedTicket())
        f.system(state = BluetoothProfile.STATE_CONNECTING)
        f.system(previous = BluetoothProfile.STATE_CONNECTING)
        runBlocking { f.controller.configure { it.copy(secondMode = QuickMode.OFF) }.getOrThrow() }
        f.controller.controlChannelFailed(old)
        assertEquals(2, f.context.starts)
        assertNotSame(old, f.controller.admittedTicket())
    }

    @Test fun lateConnectingWorkerAlreadyConsumedTheManifestConnection() = Fixture(seedVerified = false).use { f ->
        f.grant()
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, true))
        f.system(state = BluetoothProfile.STATE_CONNECTING)
        f.broadcast(f.pair, state = BluetoothProfile.STATE_CONNECTING)
        val old = requireNotNull(f.controller.admittedTicket())
        f.system(previous = BluetoothProfile.STATE_CONNECTING)
        f.controller.controlChannelFailed(old)
        assertEquals(1, f.context.starts)
        assertFalse(f.controller.hasAdmission())
    }

    @Test fun openingBeforeManifestConsumesTheSameLinkEvenAfterFastEof() = Fixture().use { f ->
        f.audioOn()
        f.visible.value = true
        runBlocking { f.controller.appOpened() }
        f.controller.controlChannelFailed(requireNotNull(f.controller.admittedTicket()))
        f.system(previous = BluetoothProfile.STATE_CONNECTING)
        assertEquals(1, f.context.starts)
    }

    @Test fun disconnectHandsOverToTheOnlyOtherVerifiedPairInBackground() = Fixture().use { f ->
        val other = PairAddress("AA:BB:CC:DD:EE:17")
        f.controller.store.transaction { it.copy(pairs = it.pairs + (other to it.pairs.getValue(f.pair))) to Unit }.getOrThrow()
        f.associationPresent = false
        f.audioOn()
        f.system()
        f.facts.audio = f.facts.audio!! + ConnectedAudio(other, false)
        f.system(device = other, previous = BluetoothProfile.STATE_CONNECTING)
        assertEquals(f.pair, f.controller.admittedTicket()?.address)
        f.facts.offline = f.pair
        f.facts.audio = listOf(ConnectedAudio(other, false))
        f.broadcast(f.pair, state = BluetoothProfile.STATE_DISCONNECTED)
        f.system(state = BluetoothProfile.STATE_DISCONNECTED)
        assertEquals(other, f.controller.admittedTicket()?.address)
        assertEquals(2, f.context.starts)
    }

    private fun pauseAttachment(service: AirPodsControlService): java.util.Queue<Runnable> {
        val queued = java.util.concurrent.ConcurrentLinkedQueue<Runnable>()
        val paused = object : CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) { queued.add(block) }
        }
        ReflectionHelpers.setField(service, "workers", CoroutineScope(SupervisorJob() + paused))
        return queued
    }

    @Test fun staleStopAndFinishCannotRetireTheNewStart() = Fixture().use { f ->
        f.audioOn()
        f.system()
        val oldAction = f.controller.serviceStopAction
        f.facts.profile = ProfileConnection.DISCONNECTED
        f.broadcast()
        val service = Robolectric.buildService(AirPodsControlService::class.java).create()
        pauseAttachment(service.get())
        try {
            // Queue a finish before a subsequent startId is delivered to the same instance.
            service.get().onStartCommand(Intent(), 0, 40)
            f.audioOn()
            f.system()
            service.get().onStartCommand(Intent(), 0, 41)
            val action = f.controller.serviceStopAction
            assertNotEquals(oldAction, action)
            service.get().onStartCommand(Intent(oldAction), 0, 42)
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(shadowOf(service.get()).isStoppedBySelf)
            val stop = shadowOf(service.get()).lastForegroundNotification.actions.single().actionIntent
            assertEquals(action, shadowOf(stop).savedIntent.action)
            assertFalse(f.data().start.blocked)
            assertEquals(2, f.context.starts)
        } finally { service.destroy() }
    }

    @Test fun serviceOwnsItsGenerationBeforeTheAttachWorkerRuns() = Fixture().use { f ->
        f.audioOn()
        f.system()
        val service = Robolectric.buildService(AirPodsControlService::class.java).create()
        val queued = pauseAttachment(service.get())
        val action = f.controller.serviceStopAction
        try {
            service.get().onStartCommand(Intent(), 0, 41)
            assertFalse(queued.isEmpty())
            f.facts.profile = ProfileConnection.DISCONNECTED
            f.broadcast()
            f.audioOn()
            f.system()
            assertTrue(f.gate.cleanupUnconfirmed)
            assertEquals(1, f.context.starts)
            requireNotNull(queued.poll()).run()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(41, shadowOf(service.get()).stopSelfResultId)
        } finally { service.destroy() }
        assertEquals(2, f.context.starts)
        assertNotEquals(action, f.controller.serviceStopAction)
        assertTrue(f.controller.hasAdmission())
    }

    @Test fun receiptOfStopBeforeAttachFencesTheQueuedWorker() = Fixture().use { f ->
        f.audioOn()
        f.system()
        val service = Robolectric.buildService(AirPodsControlService::class.java).create()
        pauseAttachment(service.get())
        try {
            service.get().onStartCommand(Intent(), 0, 41)
            service.get().onStartCommand(Intent(f.controller.serviceStopAction), 0, 42)
            runBlocking { withTimeout(4_000) { while (!f.data().start.suppressUntilExplicitResume) delay(5) } }
            synchronized(f.gate) { assertTrue(f.gate.cleanupUnconfirmed) }
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(42, shadowOf(service.get()).stopSelfResultId)
        } finally { service.destroy() }
        f.system(boot = true)
        assertEquals(SuppressReason.USER_STOP, f.data().start.suppressReason)
        assertEquals(1, f.context.starts)
    }

    @Test fun appearanceBeforeAudioConnectionDoesNotConsumeTheBackgroundReconnect() = Fixture().use { f ->
        f.presence() // Companion/BLE appearance arrives while the audio profile is disconnected.
        assertEquals(0, f.context.starts)
        f.facts.profile = ProfileConnection.CONNECTED
        f.broadcast(); f.broadcast(); f.presence()
        assertEquals(1, f.context.starts)
        assertTrue(f.controller.hasAdmission())
        assertEquals(7L, f.data().start.consentGeneration)
        assertFalse(f.data().start.blocked)
    }

    @Test fun coldReceiverRestoresAnExistingOptedInAssociation() = Fixture().use { f ->
        f.facts.profile = ProfileConnection.CONNECTED
        assertFalse(ReflectionHelpers.getField<Boolean>(f.controller, "migrationReady"))
        assertNull(ReflectionHelpers.getField<Any?>(f.controller, "observation"))
        f.broadcast()
        assertTrue(ReflectionHelpers.getField<Boolean>(f.controller, "migrationReady"))
        assertEquals(1, f.observationStarts)
        assertEquals(1, f.context.starts)
        assertTrue(f.controller.hasAdmission())
        assertEquals(7L, f.data().start.consentGeneration)
    }

    @Test fun receiverAwaitsTheProfileProxyOnceWithoutPollingOrAnotherEvent() = Fixture().use { f ->
        f.facts.profile = ProfileConnection.UNRESOLVED
        f.broadcast(); f.broadcast()
        assertEquals(1, f.facts.profileRequests)
        assertEquals(1, f.facts.callbacks.size)
        assertEquals(0, f.context.starts)
        f.facts.ready()
        assertEquals(1, f.context.starts)
        assertTrue(f.controller.hasAdmission())
        assertTrue(f.facts.callbacks.isEmpty())
        f.broadcast()
        assertEquals(1, f.context.starts)
    }

    @Test fun ordinaryDisconnectAndReconnectRetainConsentAndAcquireANewLink() = Fixture().use { f ->
        f.facts.profile = ProfileConnection.CONNECTED; f.broadcast()
        assertTrue("first real admission must complete before disconnect", f.controller.hasAdmission())
        assertEquals(1, f.context.starts)
        val firstLease = f.lease()
        val firstAdmission = ReflectionHelpers.getField<ConnectionAdmission>(f.controller, "ticket")
        assertNotNull(firstAdmission.connectionOrdinal)
        f.facts.profile = ProfileConnection.DISCONNECTED; f.broadcast()
        assertFalse(f.controller.hasAdmission()); assertTrue(firstLease.released)
        assertTrue(f.data().start.marker!!.clean)
        f.facts.profile = ProfileConnection.CONNECTED; f.broadcast()
        assertEquals(2, f.context.starts)
        assertNotSame(firstLease, f.lease())
        assertTrue(ReflectionHelpers.getField<ConnectionAdmission>(f.controller, "ticket").connectionOrdinal!! > firstAdmission.connectionOrdinal!!)
        assertEquals(7L, f.data().start.consentGeneration)
        assertFalse(f.data().start.blocked)
    }

    @Test fun dynamicReceiverWithoutManifestEventNeedsCompanionInBackground() {
        listOf<(Fixture) -> Unit>(
            { f -> f.controller.store.configure(f.pair) { it.copy(host = it.host.copy(fluidifyBackgroundEnabled = false)) }.getOrThrow() },
            { f -> f.associationPresent = false },
            { f -> f.context.backgroundPermission = false },
            { f -> f.facts.permission = false },
        ).forEach { revoke -> Fixture().use { f ->
            revoke(f); f.facts.profile = ProfileConnection.CONNECTED; f.broadcast()
            assertEquals(0, f.context.starts)
            assertFalse(f.controller.hasAdmission())
        } }
    }

    @Test fun lateProfileCallbackAndReceiverCannotUndoExplicitStop() = Fixture().use { f ->
        f.facts.profile = ProfileConnection.UNRESOLVED; f.broadcast()
        assertEquals(1, f.facts.profileRequests)
        val captured = f.facts.callbacks.single()
        runBlocking { f.controller.stopControls() }
        f.facts.profile = ProfileConnection.CONNECTED; captured(); f.broadcast(); f.presence()
        assertEquals(0, f.context.starts)
        assertTrue(f.data().start.suppressUntilExplicitResume)
        assertEquals(SuppressReason.USER_STOP, f.data().start.suppressReason)
    }

    @Test fun pendingProfileRechecksAssociationRatherThanTrustingItsOriginalCallback() = Fixture().use { f ->
        f.facts.profile = ProfileConnection.UNRESOLVED; f.broadcast()
        assertEquals("a real pending callback is required before revocation", 1, f.facts.callbacks.size)
        f.associationPresent = false; f.facts.ready()
        assertEquals(0, f.context.starts)
        assertFalse(f.controller.hasAdmission())
    }

    @Test fun reconnectWaitsForThePreviousServiceDestructionThenUsesTheSameEvent() = Fixture().use { f ->
        f.facts.profile = ProfileConnection.CONNECTED; f.broadcast()
        assertTrue("admit before synthesizing service attachment", f.controller.hasAdmission())
        val oldService = Robolectric.buildService(AirPodsControlService::class.java).create()
        // Only service attachment is synthetic: a real attach would construct Bluetooth transport.
        assertNotNull(oldService.get().bind(f.controller))
        f.facts.profile = ProfileConnection.DISCONNECTED; f.broadcast()
        assertTrue(f.gate.cleanupUnconfirmed)
        f.facts.profile = ProfileConnection.CONNECTED; f.broadcast()
        assertEquals(1, f.context.starts)
        assertFalse(f.controller.hasAdmission())
        shadowOf(Looper.getMainLooper()).idle() // old stopSelf runs before actual destruction
        oldService.destroy()
        assertFalse(f.gate.cleanupUnconfirmed)
        assertEquals(2, f.context.starts)
        assertTrue(f.controller.hasAdmission())
        assertFalse(f.data().start.blocked) // unexpected destruction is an ordinary disconnect, not a user stop
    }

    @Test fun unexpectedServiceDestructionDoesNotWaitForASecondDestruction() = Fixture().use { f ->
        f.facts.profile = ProfileConnection.CONNECTED; f.broadcast()
        assertTrue("admit before synthesizing service attachment", f.controller.hasAdmission())
        val service = Robolectric.buildService(AirPodsControlService::class.java).create()
        assertNotNull(service.get().bind(f.controller))
        service.destroy()
        assertFalse(f.controller.hasAdmission())
        assertFalse(f.gate.cleanupUnconfirmed)
        assertFalse(f.data().start.blocked) // unexpected destruction is an ordinary disconnect, not a user stop
        assertNull(AirPodsServiceOwnerRegistry.resolve())
    }

    @Test fun nameAloneNeverStartsAndAacpProbeIsProvisional() = Fixture(seedVerified = false).use { f ->
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, false))
        f.grant()
        assertEquals(0, f.context.starts)
        f.facts.audio = listOf(ConnectedAudio(f.pair, true))
        f.visible.value = false
        f.system(); f.system()
        assertEquals(1, f.context.starts)
        assertTrue(f.controller.hasAdmission())
        assertNull(f.data().selectedPair)
        assertFalse(f.data().start.enabled)
        assertTrue(f.data().pairs.isEmpty())
        assertFalse(f.controller.runtime.value.setupVerified)
        runBlocking { f.controller.stopControls() }
        f.system(boot = true)
        assertEquals(1, f.context.starts)
        assertEquals(SuppressReason.USER_STOP, f.data().start.suppressReason)
    }

    @Test fun dualAudioPrefersVerifiedEvenWithACopyAndNeverPersistsAFailedReplacement() = Fixture().use { f ->
        val other = PairAddress("AA:BB:CC:DD:EE:17")
        val verified = ConnectedAudio(f.pair, false)
        val copy = ConnectedAudio(other, false)
        assertEquals(f.pair, automaticPair(f.data(), listOf(copy, verified)))
        assertNull(automaticPair(f.data(), listOf(copy)))
        assertEquals(f.pair, automaticPair(f.data().copy(selectedPair = null),
            listOf(ConnectedAudio(other, true), verified)))
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.offline = f.pair
        f.facts.audio = listOf(copy)
        f.system(device = other)
        assertEquals(0, f.context.starts)
        f.facts.audio = listOf(ConnectedAudio(other, true))
        f.system(device = other)
        assertTrue(f.controller.hasAdmission())
        assertEquals(f.pair, f.data().selectedPair)
        f.controller.controlChannelFailed(ReflectionHelpers.getField(f.controller, "ticket"))
        assertEquals(f.pair, f.data().selectedPair)
        assertFalse(f.data().pairs.containsKey(other))
    }

    @Test fun manifestSubscriptionFollowsBondsVerificationAndStop() = Fixture(seedVerified = false).use { f ->
        f.facts.aacpBond = false
        val pm = f.context.packageManager
        val component = ComponentName(f.context, AirPodsConnectionReceiver::class.java)
        fun enabled() = pm.getComponentEnabledSetting(component) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        assertFalse(pm.getReceiverInfo(component, PackageManager.MATCH_DISABLED_COMPONENTS).enabled)
        f.grant()
        assertFalse(enabled())
        f.facts.aacpBond = true
        f.broadcast()
        assertTrue(enabled())
        f.facts.aacpBond = false
        f.broadcast()
        assertFalse(enabled())
        f.controller.store.select(f.pair).getOrThrow()
        f.controller.store.recordSetup(f.pair, PairVerification("A3063", Build.FINGERPRINT, 1)).getOrThrow()
        f.broadcast()
        assertTrue(enabled())
        runBlocking { f.controller.stopControls() }
        assertFalse(enabled())
    }

    @Test fun processExitBeforeOrAfterFirstGrantDoesNotSuppressTheNextOpening() = Fixture(seedVerified = false).use { f ->
        val exit = OwnProcessExit(ExitKey(100, 123, Application.getProcessName(), 10), ExitCause.USER_REQUESTED)
        f.history = ExitHistory.Available(listOf(exit))
        f.facts.audio = listOf(ConnectedAudio(f.pair, true))
        f.facts.profile = ProfileConnection.CONNECTED
        f.grant()
        assertEquals(1, f.context.starts)
        assertFalse(f.data().start.blocked)
        f.controller.controlChannelFailed(ReflectionHelpers.getField(f.controller, "ticket"))
        f.history = ExitHistory.Available(listOf(exit, exit.copy(key = exit.key.copy(timestampMillis = 200))))
        f.visible.value = false
        f.visible.value = true
        runBlocking { f.controller.appOpened() }
        f.system()
        assertEquals(2, f.context.starts)
        assertNull(f.data().start.suppressReason)
        assertTrue(f.controller.hasAdmission())
    }

    @Test fun failedProbeRetriesOncePerNewOpeningOnSameAudioLink() = Fixture(seedVerified = false).use { f ->
        f.facts.audio = listOf(ConnectedAudio(f.pair, true))
        f.facts.profile = ProfileConnection.CONNECTED
        f.grant()
        repeat(2) { opening ->
            assertTrue(f.controller.hasAdmission())
            f.controller.controlChannelFailed(ReflectionHelpers.getField(f.controller, "ticket"))
            f.system()
            runBlocking { f.controller.appOpened(); f.controller.discover() }
            assertEquals(1 + opening, f.context.starts)
            f.visible.value = false
            f.visible.value = true
            runBlocking { f.controller.appOpened() }
            assertEquals(2 + opening, f.context.starts)
            assertNull(f.data().selectedPair)
        }
    }

    @Test fun failedFirstProbeDoesNotConsumeTheNextRealConnection() = Fixture(seedVerified = false).use { f ->
        f.facts.audio = listOf(ConnectedAudio(f.pair, true))
        f.facts.profile = ProfileConnection.CONNECTED
        f.grant()
        f.controller.controlChannelFailed(ReflectionHelpers.getField(f.controller, "ticket"))
        f.visible.value = false
        f.facts.profile = ProfileConnection.DISCONNECTED
        f.broadcast()
        f.facts.profile = ProfileConnection.CONNECTED
        f.system()
        assertEquals(2, f.context.starts)
    }

    @Test fun bootAndConnectionAfterProcessRecreationRespectPermissionAndSchedulingDenial() {
        val disk = Disk()
        Fixture(disk).let { f ->
            f.controller.store.configure(f.pair) { it.copy(host = HostSettings()) }.getOrThrow()
            // Simulate process loss with no voluntary Stop written to disk.
            f.context.unregisterReceiver(ReflectionHelpers.getField(f.controller, "receiver"))
            ReflectionHelpers.getField<CoroutineScope>(f.controller, "processScope").cancel()
        }
        Fixture(disk, seedVerified = false).use { f ->
            f.associationPresent = false
            f.facts.audio = listOf(ConnectedAudio(f.pair, false))
            f.facts.profile = ProfileConnection.CONNECTED
            f.context.refuse = true
            f.system(boot = true)
            assertEquals(1, f.context.starts)
            assertFalse(f.controller.hasAdmission())
            assertFalse(f.data().start.blocked)
            f.context.refuse = false
            f.system()
            assertTrue(f.controller.hasAdmission())
            assertEquals(2, f.context.starts)
            assertEquals(7L, f.data().start.consentGeneration)
            f.facts.permission = false
            f.broadcast()
            f.system(boot = true)
            assertEquals(2, f.context.starts)
            assertEquals(SuppressReason.REVOKED, f.data().start.suppressReason)
            f.facts.permission = true
            f.system()
            assertEquals(3, f.context.starts)
            assertNull(f.data().start.suppressReason)
        }
    }

    /** 17/12 on the S25: the text said what the button does, so the listener tapped the text, and nothing happened. */
    @Test fun theNotificationTextIsNotItsStopButtonAndTheBodyOpensThePage() = Fixture().use { f ->
        f.facts.audio = listOf(ConnectedAudio(f.pair, false))
        f.facts.profile = ProfileConnection.CONNECTED
        f.system()
        val service = Robolectric.buildService(AirPodsControlService::class.java).create()
        try {
            assertNotNull(service.get().bind(f.controller))
            service.get().onStartCommand(Intent(f.context, AirPodsControlService::class.java), 0, 1)
            val shown = shadowOf(service.get()).lastForegroundNotification
            val stop = shown.actions.single()
            assertEquals(f.context.getString(dev.lelonio.square.R.string.airpods_feature_stop), stop.title.toString())
            assertNotEquals(stop.title.toString(), shown.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString())
            val body = shadowOf(requireNotNull(shown.contentIntent) { "a tap on the body does nothing" })
            assertTrue(body.isActivityIntent)
            assertEquals(AirPodsControlService.ACTION_OPEN_PAGE, body.savedIntent.action)
        } finally { service.destroy() }
    }

    /** The line of the notification is the page's word on the same session, not a wish (review of round 8, finding 3). */
    @Test fun theNotificationLineFollowsTheSession() {
        assertEquals(dev.lelonio.square.R.string.airpods_feature_connecting, notificationLine(dev.lelonio.square.airpods.AacpStage.CLOSED, ControlChannelRecovery.NONE))
        assertEquals(dev.lelonio.square.R.string.airpods_feature_connecting, notificationLine(dev.lelonio.square.airpods.AacpStage.HANDSHAKE_SENT, ControlChannelRecovery.NONE))
        assertEquals(dev.lelonio.square.R.string.airpods_feature_connected, notificationLine(dev.lelonio.square.airpods.AacpStage.SUBSCRIBED, ControlChannelRecovery.NONE))
        assertEquals(dev.lelonio.square.R.string.airpods_ui_aacp_error, notificationLine(dev.lelonio.square.airpods.AacpStage.ERROR, ControlChannelRecovery.NONE))
        assertEquals(dev.lelonio.square.R.string.airpods_ui_aacp_error, notificationLine(dev.lelonio.square.airpods.AacpStage.CLOSED, ControlChannelRecovery.WAITING))
        assertEquals(dev.lelonio.square.R.string.airpods_feature_connecting, notificationLine(dev.lelonio.square.airpods.AacpStage.CLOSED, ControlChannelRecovery.RECONNECTING))
    }

    /** Built as the service starts, before any controls channel: it must not say «Connected» yet. */
    @Test fun theNotificationSaysConnectedOnlyWhenThePageDoes() = Fixture().use { f ->
        f.facts.audio = listOf(ConnectedAudio(f.pair, false))
        f.facts.profile = ProfileConnection.CONNECTED
        f.system()
        val service = Robolectric.buildService(AirPodsControlService::class.java).create()
        try {
            assertNotNull(service.get().bind(f.controller))
            service.get().onStartCommand(Intent(f.context, AirPodsControlService::class.java), 0, 1)
            val text = shadowOf(service.get()).lastForegroundNotification.extras
                .getCharSequence(android.app.Notification.EXTRA_TEXT).toString()
            val stage = f.controller.state.value.stage
            assertNotEquals("no session yet ($stage), and the notification says it",
                f.context.getString(dev.lelonio.square.R.string.airpods_feature_connected), text)
        } finally { service.destroy() }
    }

    /** The line really moves with the session, and once the user has stopped it nothing puts the notification up again. */
    @Test fun theShownNotificationFollowsTheSessionAndStaysDownAfterAStop() = Fixture().use { f ->
        f.audioOn()
        f.system()
        val service = Robolectric.buildService(AirPodsControlService::class.java).create()
        val queued = pauseAttachment(service.get())
        fun settle() = repeat(20) {
            while (true) (queued.poll() ?: break).run()
            shadowOf(Looper.getMainLooper()).idle()
        }
        fun line() = shadowOf(service.get()).lastForegroundNotification.extras
            .getCharSequence(android.app.Notification.EXTRA_TEXT).toString()
        fun text(id: Int) = f.context.getString(id)
        try {
            service.get().onStartCommand(Intent(), 0, 1)
            queued.clear() // the channel itself is not opened here: its state is written by hand below
            val session: ControlServiceBinding = ReflectionHelpers.getField(service.get(), "binding")
            ReflectionHelpers.callInstanceMethod<Any?>(service.get(), "follow",
                ReflectionHelpers.ClassParameter.from(AirPodsAndroidController::class.java, f.controller),
                ReflectionHelpers.ClassParameter.from(ControlServiceBinding::class.java, session))
            val repository: Any = ReflectionHelpers.getField(f.controller, "repository")
            val state: kotlinx.coroutines.flow.MutableStateFlow<dev.lelonio.square.airpods.AirPodsState> =
                ReflectionHelpers.getField(repository, "mutable")
            settle()
            assertEquals(text(dev.lelonio.square.R.string.airpods_feature_connecting), line())
            state.value = state.value.copy(stage = dev.lelonio.square.airpods.AacpStage.SUBSCRIBED)
            settle()
            assertEquals(text(dev.lelonio.square.R.string.airpods_feature_connected), line())
            state.value = state.value.copy(stage = dev.lelonio.square.airpods.AacpStage.ERROR)
            settle()
            assertEquals(text(dev.lelonio.square.R.string.airpods_ui_aacp_error), line())
            runBlocking { f.controller.stopControls() }
            settle()
            val last = shadowOf(service.get()).lastForegroundNotification
            state.value = state.value.copy(stage = dev.lelonio.square.airpods.AacpStage.SUBSCRIBED)
            settle()
            assertSame("put up again after the stop", last, shadowOf(service.get()).lastForegroundNotification)
            assertTrue(shadowOf(service.get()).isForegroundStopped)
        } finally { service.destroy() }
    }

    @Test fun servicePromotionDenialDoesNotSaveAStop() = Fixture().use { f ->
        f.facts.audio = listOf(ConnectedAudio(f.pair, false))
        f.facts.profile = ProfileConnection.CONNECTED
        f.system()
        assertTrue(f.controller.hasAdmission())
        val service = Robolectric.buildService(AirPodsControlService::class.java).create()
        try {
            shadowOf(service.get()).setThrowInStartForeground(IllegalStateException("temporary denial"))
            service.get().onStartCommand(Intent(f.context, AirPodsControlService::class.java), 0, 1)
            runBlocking { withTimeout(5_000) { while (f.controller.hasAdmission()) delay(5) } }
            assertFalse(f.data().start.blocked)
        } finally { service.destroy() }
        f.visible.value = true
        runBlocking { f.controller.appOpened() }
        assertEquals(2, f.context.starts)
    }

    @Test fun manifestReconnectDuringServiceRetirementSurvivesWithoutCompanion() = reconnectDuringRetirement()

    @Test fun pendingManifestReconnectCannotOverrideRevocation() = reconnectDuringRetirement(revoke = true)

    private fun reconnectDuringRetirement(revoke: Boolean = false) = Fixture().use { f ->
        f.associationPresent = false
        f.facts.audio = listOf(ConnectedAudio(f.pair, false))
        f.facts.profile = ProfileConnection.CONNECTED
        f.system()
        assertTrue(f.controller.hasAdmission())
        val old = Robolectric.buildService(AirPodsControlService::class.java).create()
        assertNotNull(old.get().bind(f.controller))
        f.facts.profile = ProfileConnection.DISCONNECTED
        f.broadcast()
        assertTrue(f.gate.cleanupUnconfirmed)
        f.facts.profile = ProfileConnection.CONNECTED
        f.system()
        f.broadcast()
        assertEquals(1, f.context.starts)
        if (revoke) f.facts.permission = false
        old.destroy()
        assertEquals(if (revoke) 1 else 2, f.context.starts)
        assertEquals(!revoke, f.controller.hasAdmission())
        if (revoke) {
            assertEquals(SuppressReason.REVOKED, f.data().start.suppressReason)
            f.facts.permission = true
            assertFalse(f.controller.hasAdmission())
            f.system()
            assertEquals(2, f.context.starts)
        }
    }

    @Test fun revocationDuringColdProfileWaitNeedsRestoredPermissionAndFreshDiscovery() = Fixture().use { f ->
        f.controller.store.transaction { AirPodsRuntimeData(pocMigrationCompleted = true) to Unit }.getOrThrow()
        f.grant()
        f.facts.audio = null
        val renamed = ConnectedAudio(f.pair, true)
        runBlocking {
            val probe = launch { f.controller.discover(fromSystem = true) }
            withTimeout(3_000) { while (f.facts.callbacks.isEmpty()) delay(10) }
            f.facts.permission = false
            f.facts.audio = emptyList() // Android returns no connected devices after the grant is lost.
            f.facts.ready()
            probe.join()
            assertNull(f.data().selectedPair)
            assertEquals(0, f.context.starts)
            assertEquals(SuppressReason.REVOKED, f.data().start.suppressReason)
            f.facts.permission = true
            f.facts.audio = listOf(renamed)
            f.controller.discover(fromSystem = true)
            assertEquals(1, f.context.starts)
            assertNull(f.data().start.suppressReason)
        }
    }

    @Test fun forgetWhileProbingSurvivesBoot() = Fixture(seedVerified = false).use { f ->
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, true))
        f.grant()
        assertTrue(f.controller.hasAdmission())
        runBlocking { f.controller.forget() }
        f.system(boot = true)
        assertEquals(1, f.context.starts)
        assertFalse(f.controller.hasAdmission())
        assertEquals(SuppressReason.UNPAIRED, f.data().start.suppressReason)
    }

    @Test fun upgradeRecoversOnlyTheOldPrePermissionStopWithNoPairOrHistory() = Fixture().use { f ->
        val old = AirPodsRuntimeData(pocMigrationCompleted = true, start = StartState(
            interruption = SuppressReason.REVOKED, consentGeneration = 1))
        f.controller.store.transaction { old to Unit }.getOrThrow()
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, true))
        f.grant()
        assertEquals(1, f.context.starts)
        assertFalse(f.data().start.blocked)
        assertFalse(old.copy(start = old.start.copy(userStop = SuppressReason.USER_STOP)).legacyMissingGrant())
        assertFalse(old.copy(start = old.start.copy(enabled = true)).legacyMissingGrant())
        assertFalse(old.copy(pairs = mapOf(f.pair to PairSettings())).legacyMissingGrant())
    }

    @Test fun neverGuessAmongSeveralPairsOrUseANonAirPodsBond() {
        val first = PairAddress("AA:BB:CC:DD:EE:01")
        val second = PairAddress("AA:BB:CC:DD:EE:02")
        val data = AirPodsRuntimeData()
        assertNull(automaticPair(data, listOf(ConnectedAudio(first, false))))
        assertEquals(second, automaticPair(data, listOf(ConnectedAudio(first, false),
            ConnectedAudio(second, true))))
        assertNull(automaticPair(data, listOf(ConnectedAudio(first, true),
            ConnectedAudio(second, true))))
        assertEquals(first, automaticPair(data, listOf(ConnectedAudio(first, true))))
    }

    @Test fun resumeAfterStoppingAnUnverifiedProbe() = Fixture(seedVerified = false).use { f ->
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, true))
        f.grant()
        runBlocking { f.controller.stopControls() }
        assertNull(f.data().selectedPair)
        runBlocking { f.controller.enableOrResume() }
        assertEquals(2, f.context.starts)
        assertFalse(f.data().start.blocked)
        assertFalse(f.data().start.enabled)
        assertNull(f.data().selectedPair)
    }

    @Test fun forgetThenResumeNeverChoosesTheForgottenAddress() = Fixture().use { f ->
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, true))
        f.grant()
        runBlocking { f.controller.forget(); f.controller.enableOrResume() }
        assertFalse(f.data().start.blocked)
        assertFalse(f.controller.hasAdmission())
        assertNull(automaticPair(AirPodsRuntimeStore(f.disk).snapshot().getOrThrow(), f.facts.audio!!))
        val next = PairAddress("AA:BB:CC:DD:EE:50")
        f.facts.audio = f.facts.audio!! + ConnectedAudio(next, true)
        f.system(device = next)
        assertEquals(next, f.controller.admittedTicket()?.address)
    }

    @Test fun historicalVerificationDoesNotSubscribeAnUnpairedDevice() = Fixture().use { f ->
        f.facts.aacpBond = false
        val pm = f.context.packageManager
        val component = ComponentName(f.context, AirPodsConnectionReceiver::class.java)
        f.controller.updateConnectionReceiver()
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, pm.getComponentEnabledSetting(component))
        f.facts.bonded = false
        f.controller.updateConnectionReceiver()
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, pm.getComponentEnabledSetting(component))
    }

    @Test fun componentManagerNeverRunsUnderAdmissionLock() = Fixture().use { f ->
        f.controller.updateConnectionReceiver()
        runBlocking { f.controller.stopControls() }
        assertFalse(f.context.queriedUnderGate)
    }

    @Test fun processWorkersHaveAnExceptionHandler() = Fixture().use { f ->
        val scope = ReflectionHelpers.getField<CoroutineScope>(f.controller, "processScope")
        assertNotNull(scope.coroutineContext[CoroutineExceptionHandler])
        f.controller.diagnostics.startCollection()
        runBlocking { scope.launch { error("synthetic process failure") }.join() }
        assertTrue(scope.isActive)
        assertEquals("PROCESS_WORKER_FAILED", f.controller.runtime.value.failure)
        assertEquals(DiagnosticKind.ERROR, f.controller.diagnostics.records.value.last().kind)
    }

    @Test fun expiredAdmissionStillPromotesBeforeStopping() {
        val service = Robolectric.buildService(AirPodsControlService::class.java).create()
        try {
            service.get().onStartCommand(Intent(), 0, 1)
            assertNotNull(shadowOf(service.get()).lastForegroundNotification)
        } finally { service.destroy() }
    }

    @Test fun bothReceiversDeliveringTheFirstConnectionCannotRetryTheProbe() = Fixture(seedVerified = false).use { f ->
        f.facts.aacpBond = true
        f.grant()
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, true))
        f.broadcast(f.pair, previous = BluetoothProfile.STATE_CONNECTING)
        val probe = requireNotNull(f.controller.admittedTicket())
        f.system(previous = BluetoothProfile.STATE_CONNECTING)
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(30))
        f.controller.controlChannelFailed(probe)
        assertEquals(1, f.context.starts)
        assertFalse(f.controller.hasAdmission())

        f.facts.profile = ProfileConnection.DISCONNECTED
        f.facts.audio = emptyList()
        f.broadcast()
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, true))
        f.system(previous = BluetoothProfile.STATE_CONNECTING)
        f.broadcast(f.pair, previous = BluetoothProfile.STATE_CONNECTING)
        assertEquals(2, f.context.starts)
        f.controller.controlChannelFailed(requireNotNull(f.controller.admittedTicket()))
        assertFalse(f.controller.hasAdmission())
    }

    @Test fun manifestCopyAfterAFastFailureCannotRetryTheSameConnection() = Fixture(seedVerified = false).use { f ->
        f.grant()
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, true))
        f.broadcast(f.pair, previous = BluetoothProfile.STATE_DISCONNECTED)
        f.controller.controlChannelFailed(requireNotNull(f.controller.admittedTicket()))
        f.system(previous = BluetoothProfile.STATE_DISCONNECTED)
        assertEquals(1, f.context.starts)
        assertFalse(f.controller.hasAdmission())
    }

    @Test fun notificationPermissionResultKeepsTheNewLinkUntilTheOldChannelCloses() = Fixture().use { f ->
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, false))
        f.system()
        val old = requireNotNull(f.controller.admittedTicket())
        f.system(state = BluetoothProfile.STATE_CONNECTING)
        f.system(previous = BluetoothProfile.STATE_CONNECTING)
        runBlocking { f.controller.permissionsChanged() }
        assertSame(old, f.controller.admittedTicket())
        f.controller.controlChannelFailed(old)
        assertEquals(2, f.context.starts)
        f.controller.controlChannelFailed(requireNotNull(f.controller.admittedTicket()))
        assertFalse(f.controller.hasAdmission())
    }

    @Test fun aNewConnectingStateRearmsOnlyItsOwnDeviceEvenIfTheProfileNeverLookedOffline() =
        Fixture(seedVerified = false).use { f ->
            f.grant()
            f.facts.profile = ProfileConnection.CONNECTED
            f.facts.audio = listOf(ConnectedAudio(f.pair, true))
            f.system(previous = BluetoothProfile.STATE_CONNECTING)
            f.broadcast(f.pair, previous = BluetoothProfile.STATE_CONNECTING)
            val old = requireNotNull(f.controller.admittedTicket())
            f.system(device = PairAddress("AA:BB:CC:DD:EE:17"), state = BluetoothProfile.STATE_CONNECTING)
            f.system(previous = BluetoothProfile.STATE_CONNECTING)
            f.controller.controlChannelFailed(old)
            assertEquals(1, f.context.starts)
            f.system(state = BluetoothProfile.STATE_CONNECTING)
            f.system(previous = BluetoothProfile.STATE_CONNECTING)
            assertEquals(2, f.context.starts)
            assertTrue(f.controller.hasAdmission())
        }

    @Test fun bluetoothRevocationStillCancelsAnEarlyReconnect() = Fixture().use { f ->
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, false))
        f.system()
        val old = requireNotNull(f.controller.admittedTicket())
        f.system(state = BluetoothProfile.STATE_CONNECTING)
        f.system(previous = BluetoothProfile.STATE_CONNECTING)
        f.facts.permission = false
        runBlocking { f.controller.permissionsChanged() }
        f.facts.permission = true
        f.controller.controlChannelFailed(old)
        assertEquals(SuppressReason.REVOKED, f.data().start.suppressReason)
        assertFalse(f.controller.hasAdmission())
        assertEquals(1, f.context.starts)
        f.system(previous = BluetoothProfile.STATE_CONNECTING)
        assertEquals(2, f.context.starts)
        assertTrue(f.controller.hasAdmission())
    }

    @Test fun anEarlyReconnectSurvivesSlowEofAndIsConsumedOnlyOnce() = Fixture().use { f ->
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, false))
        f.system()
        val old = requireNotNull(f.controller.admittedTicket())
        f.system(state = BluetoothProfile.STATE_CONNECTING)
        f.system(previous = BluetoothProfile.STATE_CONNECTING)
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(6))
        f.controller.controlChannelFailed(old)
        assertEquals(2, f.context.starts)
        f.controller.controlChannelFailed(requireNotNull(f.controller.admittedTicket()))
        assertFalse(f.controller.hasAdmission())
        assertEquals(2, f.context.starts)
    }

    @Test fun delayedEofRechecksTheProfileAndCannotStartAfterDisconnection() = Fixture().use { f ->
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, false))
        f.system()
        val old = requireNotNull(f.controller.admittedTicket())
        f.system(state = BluetoothProfile.STATE_CONNECTING)
        f.system(previous = BluetoothProfile.STATE_CONNECTING)
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(6))
        f.facts.audio = emptyList()
        f.controller.controlChannelFailed(old)
        assertFalse(f.controller.hasAdmission())
        assertEquals(1, f.context.starts)
    }

    @Test fun visibleReceiverRejectsAnotherDevicesEventBeforeTheFirstProbe() = Fixture(seedVerified = false).use { f ->
        f.grant()
        val speaker = PairAddress("AA:BB:CC:DD:EE:17")
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, true), ConnectedAudio(speaker, false))
        f.broadcast(speaker)
        assertEquals(0, f.context.starts)
        f.broadcast(f.pair)
        assertEquals(f.pair, f.controller.admittedTicket()?.address)
        assertEquals(1, f.context.starts)
    }

    @Test fun anotherSpeakersConnectionCannotRetryAnUnverifiedPair() = Fixture(seedVerified = false).use { f ->
        val speaker = PairAddress("AA:BB:CC:DD:EE:17")
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, true))
        f.grant()
        f.controller.controlChannelFailed(requireNotNull(f.controller.admittedTicket()))
        f.facts.audio = f.facts.audio!! + ConnectedAudio(speaker, false)
        f.system(previous = BluetoothProfile.STATE_CONNECTING, device = speaker)
        f.system(previous = BluetoothProfile.STATE_CONNECTING, device = null)
        assertEquals(1, f.context.starts)
        assertFalse(f.controller.hasAdmission())
        f.system(state = BluetoothProfile.STATE_CONNECTING)
        f.system(previous = BluetoothProfile.STATE_CONNECTING)
        assertEquals(2, f.context.starts)
    }

    @Test fun connectedBeforeOldTicketRetiresIsReplayedOnceAfterEof() = Fixture().use { f ->
        f.associationPresent = false
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, false))
        f.system()
        val old = requireNotNull(f.controller.admittedTicket())
        f.system(state = BluetoothProfile.STATE_CONNECTING)
        f.system(previous = BluetoothProfile.STATE_CONNECTING)
        assertEquals(1, f.context.starts)
        f.controller.controlChannelFailed(old)
        runBlocking { withTimeoutOrNull(1_000) { while (f.context.starts == 1) delay(5) } }
        assertEquals(2, f.context.starts)
        assertNotSame(old, f.controller.admittedTicket())
    }

    @Test fun connectedAfterEofWithoutIntermediateDisconnectedSnapshot() = Fixture().use { f ->
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, false))
        f.system()
        f.controller.controlChannelFailed(requireNotNull(f.controller.admittedTicket()))
        f.system() // A state snapshot cannot prove that a new link exists.
        assertEquals(1, f.context.starts)
        f.system(state = BluetoothProfile.STATE_CONNECTING)
        f.system(previous = BluetoothProfile.STATE_CONNECTING)
        assertEquals(2, f.context.starts)
        f.system(previous = BluetoothProfile.STATE_CONNECTING)
        f.controller.controlChannelFailed(requireNotNull(f.controller.admittedTicket()))
        assertEquals(2, f.context.starts)
    }

    private fun Fixture.connectedAfterProcessDeath() {
        facts.profile = ProfileConnection.CONNECTED
        facts.audio = listOf(ConnectedAudio(pair, false))
        history = ExitHistory.Available(listOf(OwnProcessExit(
            ExitKey(200, 39, Application.getProcessName(), 10), ExitCause.USER_REQUESTED)))
        controller.store.transaction { it.copy(start = it.start.copy(
            marker = ProcessMarker("old", 39, Application.getProcessName(), 100))) to Unit }.getOrThrow()
    }

    @Test fun packageReplacementRestoresPreviouslyEnabledPairDespiteAnEarlierForceStop() = Fixture().use { f ->
        f.connectedAfterProcessDeath()
        f.controller.store.transaction { it.copy(start = it.start.copy(
            interruption = SuppressReason.USER_REQUESTED_EXIT)) to Unit }.getOrThrow()
        f.system(update = true)
        assertEquals(f.pair, f.controller.admittedTicket()?.address)
        assertFalse(f.data().start.blocked)
        assertEquals(7L, f.data().start.consentGeneration)
        f.system()
        assertEquals(1, f.context.starts)
    }

    @Test fun openingAfterForceStopRestoresOnlyExistingConsent() = Fixture().use { f ->
        f.connectedAfterProcessDeath()
        f.visible.value = true
        runBlocking { repeat(2) { f.controller.appOpened() } }
        assertEquals(1, f.context.starts)
        assertEquals(f.pair, f.controller.admittedTicket()?.address)
        assertEquals(7L, f.data().start.consentGeneration)
        assertFalse(f.data().start.blocked)
    }

    @Test fun bluetoothGrantAfterRevocationRestartsAndLogsOnlyReasons() = Fixture().use { f ->
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, false))
        f.grant()
        f.facts.permission = false
        runBlocking { f.controller.permissionsChanged() }
        assertFalse(f.controller.hasAdmission())
        f.facts.permission = true
        f.grant()
        assertEquals(2, f.context.starts)
        assertTrue(f.controller.hasAdmission())
        assertFalse(f.data().start.blocked)
        runBlocking { f.controller.stopControls() }
        val logs = org.robolectric.shadows.ShadowLog.getLogsForTag("AirPods").map { it.msg }
        assertTrue(logs.contains("Control stopped reason=REVOKED"))
        assertTrue(logs.contains("Control stopped reason=USER_STOP"))
        assertTrue(logs.any { it.startsWith("Control started reason=") })
        val allowed = StartIngress.entries.map { "Control started reason=$it" } +
            SuppressReason.entries.flatMap { listOf("Control stopped reason=$it", "Control access restored reason=$it") } +
            listOf("CLEANUP_SLOW", "PROCESS_WORKER_FAILED")
        assertTrue(logs.all { it in allowed })
    }

    @Test fun explicitStopSurvivesProcessExitPackageReplacementAndBluetoothGrant() = Fixture().use { f ->
        f.connectedAfterProcessDeath()
        runBlocking { f.controller.stopControls() }
        f.system(update = true)
        f.facts.permission = false
        runBlocking { f.controller.permissionsChanged() }
        f.facts.permission = true
        f.grant()
        runBlocking { f.controller.appOpened() }
        assertEquals(SuppressReason.USER_STOP, f.data().start.suppressReason)
        assertFalse(f.controller.hasAdmission())
        assertEquals(0, f.context.starts)
    }

    @Test fun appOpeningAfterSystemUpdateRechecksTheSavedPair() = Fixture().use { f ->
        f.controller.store.recordSetup(f.pair, PairVerification("A3063", "previous-build", 1)).getOrThrow()
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, false))
        f.visible.value = true
        runBlocking { f.controller.appOpened() }
        assertEquals(1, f.context.starts)
        assertFalse(f.controller.runtime.value.setupVerified)
    }

    @Test fun bluetoothOffAndColdOpeningRetainSelectionSettingsAndReceiverUntilConfirmedUnpair() = Fixture().use { f ->
        f.facts.aacpBond = false
        val component = ComponentName(f.context, AirPodsConnectionReceiver::class.java)
        fun enabled() = f.context.packageManager.getComponentEnabledSetting(component) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, false))
        f.grant()
        val settings = f.data().pairs.getValue(f.pair)
        assertTrue(enabled())
        f.facts.aacpBond = null
        f.facts.bonded = false
        f.facts.audio = emptyList()
        f.facts.profile = ProfileConnection.DISCONNECTED
        f.broadcast()
        f.visible.value = false
        f.visible.value = true
        runBlocking { f.controller.appOpened() }
        assertEquals(f.pair, f.data().selectedPair)
        assertEquals(settings, f.data().pairs[f.pair])
        assertTrue(enabled())
        f.facts.aacpBond = false
        f.facts.bonded = true
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, false))
        f.system()
        assertTrue(f.controller.hasAdmission())
        assertEquals(settings, f.data().pairs[f.pair])
        f.facts.bonded = false
        f.broadcast()
        assertNull(f.data().selectedPair)
        assertTrue("Keep listening for Android pairing again", enabled())
    }

    @Test fun stickyRestartCannotGrantConsentUndoStopOrAssumePermissionOrAudio() {
        for (blocked in listOf("consent", "stop", "permission", "audio", "exit")) Fixture().use { f ->
            f.facts.profile = ProfileConnection.CONNECTED
            f.facts.audio = listOf(ConnectedAudio(f.pair, false))
            when (blocked) {
                "consent" -> f.controller.store.transaction { AirPodsRuntimeData(pocMigrationCompleted = true) to Unit }.getOrThrow()
                "stop" -> runBlocking { f.controller.stopControls() }
                "permission" -> f.facts.permission = false
                "audio" -> f.facts.audio = emptyList()
                "exit" -> {
                    runBlocking { f.controller.stopControls() }
                    f.connectedAfterProcessDeath()
                }
            }
            val service = Robolectric.buildService(AirPodsControlService::class.java).create()
            ReflectionHelpers.setStaticField(AirPodsAndroidRuntime::class.java, "installed", f.controller)
            try {
                service.get().onStartCommand(null, 0, 1)
                runBlocking {
                    withTimeout(5_000) {
                        while (!shadowOf(service.get()).isStoppedBySelf) {
                            shadowOf(Looper.getMainLooper()).idle()
                            delay(5)
                        }
                    }
                }
                assertFalse(blocked, f.controller.hasAdmission())
                assertEquals(0, f.context.starts)
                if (blocked == "permission") assertEquals(SuppressReason.REVOKED, f.data().start.suppressReason)
                if (blocked == "exit") assertEquals(SuppressReason.USER_STOP, f.data().start.suppressReason)
            } finally {
                ReflectionHelpers.setStaticField(AirPodsAndroidRuntime::class.java, "installed", null)
                service.destroy()
            }
        }
    }

    @Test fun consentedDiscoveryResumesAfterExitOrRestoredAccessEvenBeforeFirstPair() {
        for (reason in listOf(SuppressReason.USER_REQUESTED_EXIT, SuppressReason.REVOKED)) Fixture(seedVerified = false).use { f ->
            f.grant()
            if (reason == SuppressReason.USER_REQUESTED_EXIT) {
                f.history = ExitHistory.Available(listOf(OwnProcessExit(
                    ExitKey(100, 123, Application.getProcessName(), 10), ExitCause.USER_REQUESTED)))
            } else {
                f.facts.permission = false
                f.broadcast()
                f.facts.permission = true
            }
            f.facts.profile = ProfileConnection.CONNECTED
            f.facts.audio = listOf(ConnectedAudio(f.pair, true))
            f.system()
            assertNull(f.data().start.suppressReason)
            assertEquals(1, f.context.starts)
            assertTrue(f.controller.hasAdmission())
            assertNull(f.data().selectedPair)
        }
    }

    @Test fun connectionOvertakingDisconnectSurvivesActualServiceDestruction() = Fixture().use { f ->
        f.associationPresent = false
        f.facts.audio = listOf(ConnectedAudio(f.pair, false))
        f.facts.profile = ProfileConnection.CONNECTED
        f.system()
        val old = Robolectric.buildService(AirPodsControlService::class.java).create()
        assertNotNull(old.get().bind(f.controller))
        f.system(state = BluetoothProfile.STATE_CONNECTING)
        f.system(previous = BluetoothProfile.STATE_CONNECTING)
        f.facts.profile = ProfileConnection.DISCONNECTED
        f.broadcast()
        assertTrue(f.gate.cleanupUnconfirmed)
        f.facts.profile = ProfileConnection.CONNECTED
        runBlocking { f.controller.permissionsChanged() }
        old.destroy()
        assertEquals(2, f.context.starts)
        assertTrue(f.controller.hasAdmission())
    }

    @Test fun newConnectionDuringAnUnverifiedProbeIsNotLostOnEof() = Fixture(seedVerified = false).use { f ->
        f.facts.audio = listOf(ConnectedAudio(f.pair, true))
        f.facts.profile = ProfileConnection.CONNECTED
        f.grant()
        val old = requireNotNull(f.controller.admittedTicket())
        f.system(state = BluetoothProfile.STATE_CONNECTING)
        f.system(previous = BluetoothProfile.STATE_CONNECTING)
        f.system() // A duplicate without a transition must not erase the new link.
        f.controller.controlChannelFailed(old)
        assertEquals(2, f.context.starts)
        assertTrue(f.controller.hasAdmission())
        assertNull(f.data().selectedPair)
        runBlocking { f.controller.stopControls() }
        f.controller.controlChannelFailed(old)
        assertFalse(f.controller.hasAdmission())
        assertEquals(2, f.context.starts)
    }
}
