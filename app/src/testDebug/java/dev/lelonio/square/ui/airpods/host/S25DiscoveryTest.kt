// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.airpods.host

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Intent
import android.os.Looper
import dev.lelonio.square.airpods.AacpStage
import dev.lelonio.square.airpods.runtime.android.*
import dev.lelonio.square.airpods.runtime.lifecycle.ExitHistory
import dev.lelonio.square.airpods.runtime.lifecycle.ExitHistoryProvider
import dev.lelonio.square.airpods.runtime.storage.HostSettings
import dev.lelonio.square.airpods.runtime.storage.RuntimePersistence
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Production admission with a simulated A2DP profile and the pinned AACP packets. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35],
    instrumentedPackages = ["dev.lelonio.square.airpods"], shadows = [HostProtocolSocketShadow::class])
class S25DiscoveryTest {
    @Test fun firstBackgroundConnectionVerifiesBeforeShowingControlsOnTheSameSocket() {
        HostProtocolFixture().use { f ->
            val pair = HostProtocolFixture.PAIR
            val facts = object : BluetoothRuntimeFacts by f.facts {
                override fun connectedAudio() = listOf(ConnectedAudio(pair, "AirPods Pro", false))
            }
            val owner = AirPodsAndroidController(f.context, MutableStateFlow(false), { true }, null,
                factsOverride = facts, exitHistoryOverride = ExitHistoryProvider { ExitHistory.Available(emptyList()) },
                persistenceOverride = object : RuntimePersistence {
                    var bytes: ByteArray? = null
                    override fun read() = bytes?.clone()
                    override fun commit(bytes: ByteArray): Boolean { this.bytes = bytes.clone(); return true }
                })
            val host = AirPodsHost(f.context, owner)
            val service = Robolectric.buildService(AirPodsControlService::class.java)
            try {
                f.installHostBluetooth(host)
                runBlocking { owner.discover(fromSystem = true) }
                assertTrue(owner.hasAdmission())
                assertTrue(HostProtocolSocketShadow.next.compareAndSet(null, f.transport))
                service.create()
                service.get().onStartCommand(Intent(f.context, AirPodsControlService::class.java), 0, 1)
                f.await("subscription") { owner.state.value.stage == AacpStage.SUBSCRIBED }
                f.transport.deliver(HostProtocolWire.INFORMATION)
                f.await("identity") { owner.state.value.identityReceived != null }
                runBlocking { host.refresh() }
                assertFalse(host.state.value.playerVisible)
                assertNull(owner.store.snapshot().getOrThrow().pairs.getValue(pair).verification)
                f.transport.deliver(HostProtocolWire.MIC_AUTO)
                f.await("basic RX and durable verification") { owner.runtime.value.setupVerified }
                runBlocking { host.refresh() }
                assertTrue(host.state.value.playerVisible)
                assertTrue(host.state.value.controlsReady)
                val saved = owner.store.snapshot().getOrThrow().pairs.getValue(pair)
                assertNotNull(saved.verification)
                assertEquals(HostSettings(), saved.host)
                assertEquals(1, f.transport.connects.get())
            } finally {
                runBlocking { owner.stopControls() }
                service.destroy()
                shadowOf(Looper.getMainLooper()).idle()
                f.detachHostBluetooth(host)
                host.close()
                f.context.unregisterReceiver(ReflectionHelpers.getField<BroadcastReceiver>(owner, "receiver"))
                ReflectionHelpers.getField<CoroutineScope>(owner, "processScope").cancel()
            }
        }
    }
}
