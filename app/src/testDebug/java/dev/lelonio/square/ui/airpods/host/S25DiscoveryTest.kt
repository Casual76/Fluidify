// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.airpods.host

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Intent
import android.os.Looper
import dev.lelonio.square.airpods.AacpStage
import dev.lelonio.square.airpods.runtime.android.*
import dev.lelonio.square.airpods.runtime.lifecycle.*
import dev.lelonio.square.airpods.runtime.storage.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Production admission with a simulated A2DP profile and the pinned AACP packets. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35],
    instrumentedPackages = ["dev.lelonio.square.airpods"], shadows = [HostProtocolSocketShadow::class])
class S25DiscoveryTest {
    private enum class Scenario { First, Fail, Forget, Unknown, Preferred, Sticky, Stop, Update, Expiry, Manual, ManualExpiry }
    private enum class LastRead { Normal, BeforeDestroy, AfterDestroy, BeyondDeadline, SlowClose }

    @Test fun firstAutomaticConnectionVerifiesOnTheSameSocketWithoutChangingTheHeadphones() = probe(Scenario.First)
    @Test fun failureDropsUnverifiedInformation() = probe(Scenario.Fail)
    @Test fun forgetDropsUnverifiedInformation() = probe(Scenario.Forget)
    @Test fun unknownModelClosesWithoutWaitingAndIsNotAutomaticallyProbedAgain() = probe(Scenario.Unknown)
    @Test fun verifiedPairReturningDuringProbeRetainsPriority() = probe(Scenario.Preferred)
    @Test fun preferredPairWaitsForTheLastReadToReturnAfterServiceDestruction() =
        probe(Scenario.Preferred, LastRead.AfterDestroy)
    @Test fun preferredPairWaitsForServiceDestructionWhenTheLastReadReturnsFirst() =
        probe(Scenario.Preferred, LastRead.BeforeDestroy)
    @Test fun stickyRestartRebuildsAdmissionFromPersistedConsent() = probe(Scenario.Sticky)
    @Test fun resumeOfferedAfterStopDuringProbe() = probe(Scenario.Stop)

    @Test fun updateRequiresCurrentIdentityAndIndependentData() = probe(Scenario.Update)
    @Test fun missingEvidenceAfterUpdateExpiresWithoutForgetting() = probe(Scenario.Expiry)

    @Test fun delayedReaderDoesNotReplaceDestructionAfterTenSeconds() =
        probe(Scenario.Preferred, LastRead.BeyondDeadline)
    @Test fun expiryWaitsForReaderWithoutBlockingConsent() = probe(Scenario.Expiry, LastRead.AfterDestroy)
    @Test fun expiryWithSuccessfulSlowCloseNeverSavesAStop() = probe(Scenario.Expiry, LastRead.SlowClose)
    @Test fun manualVerificationPromotesTheSameAudioConnectionOnce() = probe(Scenario.Manual)
    @Test fun manualExpiryIsNotStop() = probe(Scenario.ManualExpiry)

    private fun probe(scenario: Scenario, lastRead: LastRead = LastRead.Normal) {
        HostProtocolFixture().use { f ->
            val pair = HostProtocolFixture.PAIR
            val preferred = PairAddress("02:00:00:00:00:52")
            val returned = java.util.concurrent.atomic.AtomicBoolean()
            val holdLastRead = lastRead !in setOf(LastRead.Normal, LastRead.SlowClose)
            val manual = scenario in setOf(Scenario.Manual, Scenario.ManualExpiry)
            val clock = java.util.concurrent.atomic.AtomicLong(100)
            val readerReady = CountDownLatch(1)
            val lateRead = HostProtocolTransport.Barrier(HostProtocolWire.CHIME_37)
            val facts = object : BluetoothRuntimeFacts by f.facts {
                override fun connectedAudio() = buildList {
                    add(ConnectedAudio(pair, true))
                    if (returned.get()) {
                        if (f.transport.lateReadBarrier != null) check(readerReady.await(4, TimeUnit.SECONDS))
                        add(ConnectedAudio(preferred, false))
                    }
                }
                override fun connection(address: PairAddress) =
                    if (address == preferred && !returned.get()) ProfileConnection.DISCONNECTED else ProfileConnection.CONNECTED
                override fun connected(address: PairAddress) = connection(address) == ProfileConnection.CONNECTED
            }
            val visible = MutableStateFlow(true)
            val update = scenario == Scenario.Update || scenario == Scenario.Expiry
            val owner = AirPodsAndroidController(f.context, visible, { true }, null,
                factsOverride = facts, exitHistoryOverride = ExitHistoryProvider { ExitHistory.Available(emptyList()) },
                verificationWindowMs = if (scenario == Scenario.Expiry || manual) 2_000 else 30_000,
                persistenceOverride = object : RuntimePersistence {
                    var bytes: ByteArray? = null
                    override fun read() = bytes?.clone()
                    override fun commit(bytes: ByteArray): Boolean { this.bytes = bytes.clone(); return true }
                })
            val gate = ReflectionHelpers.getField<AirPodsStartGate>(owner, "gate")
            ReflectionHelpers.setField(gate, "clock", RuntimeClock { clock.get() })
            val host = AirPodsHost(f.context, owner)
            val service = Robolectric.buildService(AirPodsControlService::class.java)
            var destroyed = false
            fun destroyService() {
                if (!destroyed) {
                    destroyed = true
                    service.destroy()
                }
            }
            try {
                f.installHostBluetooth(host)
                f.context.getSharedPreferences("airpods_access", 0).edit().putBoolean("noticeAccepted", true).commit()
                if (scenario == Scenario.Preferred || scenario == Scenario.Sticky || update) {
                    val previous = if (scenario == Scenario.Preferred) preferred else pair
                    owner.store.select(previous).getOrThrow()
                    owner.store.recordSetup(previous, PairVerification("A3063", if (update) "older" else android.os.Build.FINGERPRINT, 1)).getOrThrow()
                    owner.store.transaction { it.copy(pocMigrationCompleted = true,
                        start = StartState(enabled = true, consentGeneration = 3)) to Unit }.getOrThrow()
                }
                if (scenario == Scenario.Preferred) {
                    // A previously admitted socket consumed a real connection ordinal.
                    returned.set(true)
                    runBlocking { owner.discover() }
                    val prior = requireNotNull(owner.admittedTicket())
                    assertEquals(preferred, prior.address)
                    owner.controlChannelFailed(prior)
                    returned.set(false)
                }
                val sticky = scenario == Scenario.Sticky
                if (manual) {
                    owner.store.select(pair).getOrThrow()
                    owner.setSetupVisible(true)
                    assertTrue(runBlocking { owner.beginVerification() } is GateResult.Started)
                } else if (!sticky) {
                    runBlocking { owner.discover() }
                    assertTrue(owner.hasAdmission())
                }
                visible.value = scenario == Scenario.Preferred || manual
                assertTrue(HostProtocolSocketShadow.next.compareAndSet(null, f.transport))
                service.create()
                if (sticky) ReflectionHelpers.setStaticField(AirPodsAndroidRuntime::class.java, "installed", owner)
                val result = service.get().onStartCommand(if (sticky) null else Intent(f.context, AirPodsControlService::class.java), 0, 1)
                assertEquals(android.app.Service.START_STICKY, result)
                f.await("subscription") { owner.state.value.stage == AacpStage.SUBSCRIBED }
                if (sticky) return
                if (scenario == Scenario.Unknown) {
                    f.transport.deliver(HostProtocolWire.INFORMATION.replace("41 33 30 36 33", "41 39 39 39 39"))
                    f.await("unknown identity retired") { !owner.hasAdmission() }
                    runBlocking {
                        assertNotNull("said when it happens", withTimeoutOrNull(2_000) { owner.unsupportedModels.first() })
                        assertNull("once, not for good", withTimeoutOrNull(200) { owner.unsupportedModels.first() })
                    }
                    destroyService()
                    f.await("released") { f.transport.closed }
                    assertNull(automaticPair(owner.store.snapshot().getOrThrow(), facts.connectedAudio()))
                    runBlocking { owner.discover(fromSystem = true) }
                    assertFalse(owner.hasAdmission())
                    visible.value = true
                    owner.setSetupVisible(true)
                    runBlocking {
                        owner.selectPair(pair).getOrThrow()
                        assertFalse(pair in owner.store.snapshot().getOrThrow().excludedFromDiscovery)
                        owner.beginVerification()
                    }
                    assertEquals(pair, owner.admittedTicket()?.address)
                    return
                }
                f.transport.deliver(HostProtocolWire.INFORMATION)
                f.await("identity") { owner.state.value.identityReceived != null }
                runBlocking { host.refresh() }
                assertFalse(host.state.value.playerVisible)
                if (manual) {
                    if (scenario == Scenario.Manual) {
                        f.transport.deliver(HostProtocolWire.CHIME_37)
                        f.await("verified") { owner.runtime.value.setupVerified }
                    }
                    f.await("verification finished", timeoutMs = 35_000) { !owner.hasAdmission() }
                    destroyService()
                    synchronized(gate) { assertFalse(owner.store.snapshot().getOrThrow().start.blocked) }
                    if (scenario == Scenario.Manual) {
                        f.await("one product admission") { owner.admittedTicket()?.purpose == ConnectionPurpose.PRODUCT }
                        val product = requireNotNull(owner.admittedTicket())
                        runBlocking { owner.discover() }
                        assertSame(product, owner.admittedTicket())
                    }
                    return
                }
                if (update) {
                    assertEquals("older", owner.store.snapshot().getOrThrow().pairs[pair]?.verification?.conformanceBuild)
                    assertTrue(owner.runtime.value.verifying)
                    assertFalse(owner.requestInformation())
                    if (scenario == Scenario.Expiry) {
                        if (holdLastRead) {
                            f.transport.lateOnClose = lateRead.hex
                            f.transport.lateReadBarrier = lateRead
                            f.await("second read") { f.transport.readsStarted.get() >= 2 }
                        }
                        if (lastRead == LastRead.SlowClose) f.transport.onClose = {
                            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(3))
                        }
                        f.await("verification window closed", timeoutMs = 6_000) { !owner.hasAdmission() }
                        if (holdLastRead) {
                            f.await("close interrupted pending read") { lateRead.entered.count == 0L }
                            destroyService()
                        }
                        val old = synchronized(gate) { owner.store.snapshot().getOrThrow() }
                        assertEquals(pair, old.selectedPair)
                        assertEquals("older", old.pairs[pair]?.verification?.conformanceBuild)
                        assertFalse("Unexpected stop: ${old.start.suppressReason}", old.start.blocked)
                        if (holdLastRead) {
                            assertTrue(gate.cleanupUnconfirmed)
                            lateRead.release.countDown()
                            f.await("reader released") { !gate.cleanupUnconfirmed }
                            assertFalse(owner.store.snapshot().getOrThrow().start.blocked)
                        }
                        return
                    }
                } else assertNull(owner.store.snapshot().getOrThrow().pairs[pair]?.verification)
                if (scenario in listOf(Scenario.Fail, Scenario.Forget, Scenario.Stop)) {
                    runBlocking {
                        when (scenario) {
                            Scenario.Fail -> owner.controlChannelFailed(requireNotNull(owner.admittedTicket()))
                            Scenario.Forget -> owner.forget()
                            else -> owner.stopControls()
                        }
                        host.refresh()
                        if (scenario == Scenario.Stop) {
                            assertTrue(host.state.value.suppressed)
                            assertTrue(host.state.value.allowed("setup.RESUME"))
                        }
                        assertTrue(owner.cachedPairValues(pair)!!.observed.isEmpty())
                        assertTrue(owner.state.value.cachedValues.observed.isEmpty())
                        if (scenario == Scenario.Forget) {
                            assertNull(automaticPair(owner.store.snapshot().getOrThrow().copy(
                                start = StartState(consentGeneration = 5)), facts.connectedAudio()))
                        }
                    }
                    return
                }
                if (holdLastRead) {
                    f.transport.lateOnClose = lateRead.hex
                    f.transport.lateReadBarrier = lateRead
                }
                if (scenario == Scenario.Preferred) returned.set(true)
                // A different controller set bit 3. No preference has been chosen here.
                f.transport.deliver("04 00 04 00 09 00 39 08 00 00 00")
                if (scenario == Scenario.Preferred) {
                    if (holdLastRead) {
                        // INFORMATION and the control packet have returned. Hold the next
                        // read inside the raw socket even after close() has returned.
                        f.await("third read entered") { f.transport.readsStarted.get() >= 3 }
                        readerReady.countDown()
                        f.await("read inside close") { lateRead.entered.count == 0L }
                    }
                    f.await("replacement retired") { !owner.hasAdmission() || owner.runtime.value.setupVerified }
                    assertEquals(preferred, owner.store.snapshot().getOrThrow().selectedPair)
                    assertFalse(owner.hasAdmission())
                    if (lastRead !in setOf(LastRead.BeforeDestroy, LastRead.BeyondDeadline)) destroyService()
                    if (holdLastRead) {
                        // Observe the completed disconnect decision, not just ticket = null.
                        synchronized(gate) {
                            val start = owner.store.snapshot().getOrThrow().start
                            assertFalse("Unexpected stop: ${start.suppressReason}", start.blocked)
                            assertTrue(gate.cleanupUnconfirmed)
                            assertFalse(owner.hasAdmission())
                        }
                        runBlocking { owner.permissionsChanged() }
                        if (lastRead == LastRead.BeyondDeadline) clock.addAndGet(11_000)
                        lateRead.release.countDown()
                        if (lastRead in setOf(LastRead.BeforeDestroy, LastRead.BeyondDeadline)) {
                            val retiring = ReflectionHelpers.getField<kotlinx.coroutines.flow.StateFlow<*>>(owner, "retiringLease")
                            f.await("lease released") { retiring.value == null }
                            assertEquals(GateResult.Denied(GateReason.CLEANUP_PENDING), gate.settleCleanup())
                            assertFalse(owner.hasAdmission())
                            destroyService()
                        }
                    }
                    f.await("preferred pair readmitted") { owner.admittedTicket()?.address == preferred }
                    assertEquals(3L, owner.store.snapshot().getOrThrow().start.consentGeneration)
                    return
                }
                f.await("basic RX and durable verification") { owner.runtime.value.setupVerified }
                runBlocking { host.refresh() }
                assertTrue(host.state.value.playerVisible)
                assertTrue(host.state.value.controlsReady)
                val saved = owner.store.snapshot().getOrThrow().pairs.getValue(pair)
                assertEquals(android.os.Build.FINGERPRINT, saved.verification?.conformanceBuild)
                assertFalse(runBlocking { owner.cachedPairValues(pair)!!.observed.isEmpty() })
                assertEquals(HostSettings(), saved.host)
                assertEquals(pair, owner.store.snapshot().getOrThrow().selectedPair)
                assertTrue(owner.store.snapshot().getOrThrow().start.enabled)
                f.await("finished setup") { owner.runtime.value.failure == "MEDIA_ADAPTER_UNAVAILABLE" }
                // Wait for the second bootstrap burst to pass through the same writer.
                f.await("initialization refresh") { f.transport.count(HostProtocolWire.BOOTSTRAP_EXTENSION) == 1 }
                assertEquals(emptyList<List<Byte>>(), f.transport.commandWrites)
                val bootstrap = listOf(HostProtocolWire.HANDSHAKE, HostProtocolWire.SUBSCRIBE,
                    HostProtocolWire.FEATURE_FLAGS, HostProtocolWire.BOOTSTRAP_EXTENSION)
                    .map { HostProtocolWire.bytes(it).toList() }.toSet()
                assertEquals(bootstrap, f.transport.writes.toSet())
                assertTrue(owner.state.value.desired.isEmpty())
                assertEquals(1, f.transport.connects.get())
            } finally {
                readerReady.countDown()
                lateRead.release.countDown()
                if (scenario == Scenario.Sticky) ReflectionHelpers.setStaticField(AirPodsAndroidRuntime::class.java, "installed", null)
                HostProtocolSocketShadow.next.getAndSet(null)?.close()
                destroyService()
                runBlocking { owner.stopControls() }
                shadowOf(Looper.getMainLooper()).idle()
                f.detachHostBluetooth(host)
                host.close()
                f.context.unregisterReceiver(ReflectionHelpers.getField<BroadcastReceiver>(owner, "receiver"))
                ReflectionHelpers.getField<CoroutineScope>(owner, "processScope").cancel()
            }
        }
    }
}
