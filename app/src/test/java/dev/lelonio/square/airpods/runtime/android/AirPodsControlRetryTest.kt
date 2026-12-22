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

    /** A session whose notification is up. A real attachment would open Bluetooth: its worker waits. */
    private fun service(): org.robolectric.android.controller.ServiceController<AirPodsControlService> {
        val service = org.robolectric.Robolectric.buildService(AirPodsControlService::class.java).create()
        val paused = object : kotlinx.coroutines.CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) = Unit
        }
        org.robolectric.util.ReflectionHelpers.setField(service.get(), "workers",
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + paused))
        service.get().onStartCommand(android.content.Intent(), 0, 41)
        return service
    }
    private fun idle() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    private fun admittedWithin(f: AirPodsAutomaticReconnectTest.Fixture, ms: Long): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end && !f.controller.hasAdmission()) { idle(); Thread.sleep(5) }
        return f.controller.hasAdmission()
    }

    @Test fun inAPocketTheServiceStaysUpAndAndroidIsNotAskedForAnother() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.connected()
        val service = service()
        val shadow = org.robolectric.Shadows.shadowOf(service.get())
        fun line() = shadow.lastForegroundNotification.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString()
        try {
            f.context.refuse = true // the app is in the background: any new service would be refused
            for ((attempt, wait) in listOf(1 to 4_000L, 2 to 14_000L)) {
                f.channelFails(); idle()
                assertFalse("attempt $attempt: the service left", shadow.isStoppedBySelf)
                assertEquals(service.get().getString(dev.lelonio.square.R.string.airpods_ui_aacp_error), line())
                assertTrue("attempt $attempt", admittedWithin(f, wait))
                assertEquals("no second request to Android", 1, f.context.starts)
            }
            f.channelFails(); idle()
            assertTrue("after the last one nothing stays up", shadow.isStoppedBySelf)
            assertEquals(ControlChannelRecovery.WAITING, f.controller.runtime.value.controlRecovery)
        } finally { service.destroy() }
    }
    @Test fun stopDuringTheWaitTakesTheServiceDown() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.connected()
        val service = service()
        try {
            f.channelFails(); idle()
            assertFalse(org.robolectric.Shadows.shadowOf(service.get()).isStoppedBySelf)
            runBlocking { f.controller.stopControls() }; idle()
            assertTrue(org.robolectric.Shadows.shadowOf(service.get()).isStoppedBySelf)
            Thread.sleep(2_600)
            assertFalse(f.controller.hasAdmission())
        } finally { service.destroy() }
    }
    @Test fun stopOnTheNotificationDuringTheWaitCounts() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.connected()
        val service = service()
        val shadow = org.robolectric.Shadows.shadowOf(service.get())
        try {
            f.channelFails(); idle()
            val tap = org.robolectric.Shadows.shadowOf(shadow.lastForegroundNotification.actions.single().actionIntent).savedIntent
            service.get().onStartCommand(tap, 0, 42)
            val end = System.nanoTime() + 2_600 * 1_000_000L
            while (System.nanoTime() < end) { idle(); Thread.sleep(5) }
            assertEquals(dev.lelonio.square.airpods.runtime.storage.SuppressReason.USER_STOP, f.data().start.userStop)
            assertTrue(shadow.isStoppedBySelf)
            assertFalse(f.controller.hasAdmission())
        } finally { service.destroy() }
    }
    @Test fun openingTheAppDuringTheWaitUsesTheSameServiceAtOnce() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.associationPresent = false
        f.connected()
        val service = service()
        try {
            f.channelFails()
            f.visible.value = true
            runBlocking { f.controller.appOpened() }
            idle()
            assertTrue(f.controller.hasAdmission())
            assertFalse(org.robolectric.Shadows.shadowOf(service.get()).isStoppedBySelf)
            assertEquals(1, f.context.starts)
        } finally { service.destroy() }
    }
    @Test fun aLinkLostDuringTheWaitTakesTheServiceDownAndTheNextOneHasItsOwn() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.connected()
        val service = service()
        f.channelFails()
        f.facts.profile = ProfileConnection.DISCONNECTED; f.facts.audio = emptyList(); f.broadcast(); idle()
        assertTrue(org.robolectric.Shadows.shadowOf(service.get()).isStoppedBySelf)
        f.facts.profile = ProfileConnection.CONNECTED
        f.facts.audio = listOf(ConnectedAudio(f.pair, false))
        f.system()
        assertEquals(2, f.context.starts)
        assertTrue(f.controller.hasAdmission())
        service.destroy() // the end of the old one must not touch the new session
        Thread.sleep(200)
        assertTrue(f.controller.hasAdmission())
    }
    /** B-11: the person's own attempt replaces the one in waiting, even when it is refused. */
    @Test fun aRefusedRetryTakesTheServiceDown() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.connected()
        val service = service()
        val shadow = org.robolectric.Shadows.shadowOf(service.get())
        try {
            f.channelFails(); idle()
            assertFalse(shadow.isStoppedBySelf)
            f.visible.value = true
            f.facts.profile = ProfileConnection.DISCONNECTED // gone, and Android has not told yet
            assertTrue(runBlocking { f.controller.retryControls() } is GateResult.Denied)
            idle()
            assertTrue(shadow.isStoppedBySelf)
            assertFalse(f.controller.hasAdmission())
        } finally { service.destroy() }
    }
    /** The two attempts are spent and the old service is still leaving: an opening waits for it. */
    @Test fun openingTheAppWhileTheServiceLeavesAfterTheLastAttemptIsKept() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.associationPresent = false
        f.connected()
        val service = service()
        for (wait in listOf(4_000L, 14_000L)) { f.channelFails(); idle(); assertTrue(admittedWithin(f, wait)) }
        f.channelFails()
        assertTrue(f.gate.cleanupUnconfirmed)
        f.visible.value = true
        runBlocking { f.controller.appOpened() }
        assertFalse("not before the old one has gone", f.controller.hasAdmission())
        idle()
        assertTrue(org.robolectric.Shadows.shadowOf(service.get()).isStoppedBySelf)
        service.destroy()
        assertTrue(admittedWithin(f, 2_000))
        assertEquals("one new service", 2, f.context.starts)
    }
}
