// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.android

import android.app.Application
import dev.lelonio.square.airpods.runtime.lifecycle.*
import dev.lelonio.square.airpods.runtime.storage.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Two attempts of ours after a failed control channel, only while its audio link lives. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class AirPodsControlRetryTest {
    @Before fun processIdentity() { org.robolectric.shadows.ShadowProcess.setPid(41049) }

    private fun AirPodsAutomaticReconnectTest.Fixture.connected() {
        facts.profile = ProfileConnection.CONNECTED
        facts.audio = listOf(ConnectedAudio(pair, false))
        system()
        assertEquals(1, context.starts)
    }
    private fun AirPodsAutomaticReconnectTest.Fixture.channelFails() =
        controller.controlChannelFailed(requireNotNull(controller.admittedTicket()))
    private fun AirPodsAutomaticReconnectTest.Fixture.startsWithin(ms: Long, starts: Int): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end && context.starts < starts) Thread.sleep(5)
        return context.starts >= starts && controller.hasAdmission()
    }

    @Test fun aFailedChannelIsTriedTwiceMoreAndThenWaits() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.connected()
        f.channelFails()
        assertTrue("first retry", f.startsWithin(4_000, 2))
        f.channelFails()
        assertTrue("second retry", f.startsWithin(14_000, 3))
        f.channelFails()
        assertEquals(ControlChannelRecovery.WAITING, f.controller.runtime.value.controlRecovery)
        Thread.sleep(500)
        assertEquals("no third retry", 3, f.context.starts)
    }
    @Test fun stopALostLinkOrPermissionCancelTheWait() {
        val ends = listOf<Pair<String, (AirPodsAutomaticReconnectTest.Fixture) -> Unit>>(
            "stop" to { f -> runBlocking { f.controller.stopControls() } },
            "link" to { f -> f.facts.profile = ProfileConnection.DISCONNECTED; f.facts.audio = emptyList(); f.broadcast() },
            "permission" to { f -> f.facts.permission = false; runBlocking { f.controller.permissionsChanged() } })
        for ((name, end) in ends) AirPodsAutomaticReconnectTest.Fixture().use { f ->
            f.connected(); f.channelFails()
            end(f)
            Thread.sleep(2_600)
            assertEquals(name, 1, f.context.starts)
            assertFalse(name, f.controller.hasAdmission())
        }
    }
    @Test fun theUserCanTryAgainAtOnceButOnlyOnTheLinkThatFailed() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.connected(); f.channelFails()
        assertEquals("hidden", GateResult.Denied(GateReason.SETUP_REQUIRED), runBlocking { f.controller.retryControls() })
        f.visible.value = true
        assertTrue(runBlocking { f.controller.retryControls() } is GateResult.Started)
        assertTrue(f.controller.hasAdmission())
        assertEquals(2, f.context.starts)
        Thread.sleep(2_600)
        assertEquals("the waiting attempt was replaced", 2, f.context.starts)
        runBlocking { f.controller.stopControls() }
        assertTrue(runBlocking { f.controller.retryControls() } is GateResult.Denied)
        assertEquals(2, f.context.starts)
    }
}
