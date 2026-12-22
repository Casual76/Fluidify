// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.android

import android.app.Application
import android.bluetooth.BluetoothProfile
import android.content.Intent
import android.os.Looper
import dev.lelonio.square.airpods.*
import dev.lelonio.square.airpods.runtime.AirPodsMediaPort
import dev.lelonio.square.airpods.runtime.AirPodsMediaGesture
import dev.lelonio.square.airpods.runtime.automation.AutomationSession
import dev.lelonio.square.airpods.runtime.automation.MediaVolume
import dev.lelonio.square.airpods.runtime.lifecycle.*
import dev.lelonio.square.airpods.runtime.storage.*
import dev.lelonio.square.ui.airpods.AirPodsUiAction
import dev.lelonio.square.ui.airpods.SetupAction
import dev.lelonio.square.ui.airpods.host.AirPodsHost
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Findings of the sixth round's critical review. Real controller, gate, persistence, service,
 * receiver and host. Only the socket's close, the profile facts and FGS scheduling are simulated. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class AirPodsGiro7Test {
    @Before fun processIdentity() { org.robolectric.shadows.ShadowProcess.setPid(41077) }

    private val other = PairAddress("AA:BB:CC:DD:EE:17")

    /** A socket whose close() does not return until the test says so. */
    private class SlowSocket(private val failures: Int = 0) : AacpTransport {
        val closing = CountDownLatch(1)
        val finish = CountDownLatch(1)
        var closes = 0
        override fun connect() = Unit
        override fun readSdu(): ByteArray? = null
        override fun write(packet: ByteArray) = Unit
        override fun close() {
            closing.countDown()
            check(finish.await(20, TimeUnit.SECONDS))
            check(++closes > failures) { "synthetic close failure" }
        }
    }

    private fun AirPodsAutomaticReconnectTest.Fixture.slowSocket(failures: Int = 0) = SlowSocket(failures).also {
        ReflectionHelpers.setField(controller, "transport", GuardedTransport(it))
    }
    private fun AirPodsAutomaticReconnectTest.Fixture.audio(vararg audio: ConnectedAudio) {
        facts.profile = if (audio.isEmpty()) ProfileConnection.DISCONNECTED else ProfileConnection.CONNECTED
        facts.audio = audio.toList()
    }
    private fun AirPodsAutomaticReconnectTest.Fixture.audioOn() = audio(ConnectedAudio(pair, false))
    private fun AirPodsAutomaticReconnectTest.Fixture.newLink() {
        system(state = BluetoothProfile.STATE_CONNECTING)
        system(previous = BluetoothProfile.STATE_CONNECTING)
    }
    private fun AirPodsAutomaticReconnectTest.Fixture.ticket() = requireNotNull(controller.admittedTicket())
    private fun AirPodsAutomaticReconnectTest.Fixture.remember(pair: PairAddress) = controller.store.transaction {
        it.copy(pairs = it.pairs + (pair to it.pairs.getValue(this.pair))) to Unit
    }.getOrThrow()

    private fun await(what: String, timeout: Long = 5_000, condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeout)
        while (!condition() && System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(3)
        }
        assertTrue(what, condition())
    }

    private fun shownService(f: AirPodsAutomaticReconnectTest.Fixture): ServiceController<AirPodsControlService> {
        val service = Robolectric.buildService(AirPodsControlService::class.java).create()
        // Showing the notification is enough: a real attachment would open Bluetooth.
        val paused = object : CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) = Unit
        }
        ReflectionHelpers.setField(service.get(), "workers", CoroutineScope(SupervisorJob() + paused))
        service.get().onStartCommand(Intent(), 0, 41)
        assertNotNull(shadowOf(service.get()).lastForegroundNotification.actions?.singleOrNull())
        return service
    }

    private enum class NewLink { BEFORE_CLOSE, AFTER_CLOSE }

    // 1. Stop from the notification while the old channel is closing.
    @Test fun notificationStopDuringASlowCloseIsTheUsersChoice() {
        for (link in NewLink.entries) AirPodsAutomaticReconnectTest.Fixture().use { f ->
            f.associationPresent = false
            f.audioOn()
            f.system()
            val old = f.ticket()
            val service = shownService(f)
            val tap = shadowOf(shadowOf(service.get()).lastForegroundNotification.actions.single().actionIntent).savedIntent
            val socket = f.slowSocket()
            if (link == NewLink.BEFORE_CLOSE) f.newLink()
            val eof = thread { f.controller.controlChannelFailed(old) }
            assertTrue(socket.closing.await(5, TimeUnit.SECONDS))
            service.get().onStartCommand(tap, 0, 42)
            socket.finish.countDown()
            eof.join()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue("$link: the stopped service must finish", shadowOf(service.get()).isStoppedBySelf)
            service.destroy()
            await("$link: expected USER_STOP but was ${f.data().start.userStop}, starts=${f.context.starts}, admitted=${f.controller.hasAdmission()}") {
                f.data().start.userStop == SuppressReason.USER_STOP
            }
            await("retired") { !f.gate.cleanupUnconfirmed }
            if (link == NewLink.AFTER_CLOSE) f.newLink()
            f.system()
            assertEquals("$link", 1, f.context.starts)
            assertFalse(f.controller.hasAdmission())
        }
    }

    /** The notification leaves the screen a moment after its service has finished. */
    @Test fun notificationStopDeliveredToTheNextServiceInstanceIsTheUsersChoice() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.audioOn()
        f.system()
        val first = shownService(f)
        val tap = shadowOf(shadowOf(first.get()).lastForegroundNotification.actions.single().actionIntent).savedIntent
        f.controller.controlChannelFailed(f.ticket())
        shadowOf(Looper.getMainLooper()).idle()
        first.destroy()
        ReflectionHelpers.setStaticField(AirPodsAndroidRuntime::class.java, "installed", f.controller)
        val next = Robolectric.buildService(AirPodsControlService::class.java).create()
        try {
            next.get().onStartCommand(tap, 0, 1)
            await("Stop kept") { f.data().start.userStop == SuppressReason.USER_STOP }
            await("finished") { shadowOf(next.get()).isStoppedBySelf }
        } finally {
            ReflectionHelpers.setStaticField(AirPodsAndroidRuntime::class.java, "installed", null)
            next.destroy()
        }
    }

    // 2. Stop, Disable and Forget from the page while the old channel is closing.
    private fun pageActionDuringSlowClose(action: SetupAction, reason: SuppressReason) {
        for (link in NewLink.entries) AirPodsAutomaticReconnectTest.Fixture().use { f ->
            f.associationPresent = false
            f.visible.value = true
            f.audioOn()
            f.system()
            val host = AirPodsHost(f.context, f.controller)
            try {
                runBlocking { host.refresh() }
                val drawn = host.stamp
                val old = f.ticket()
                val socket = f.slowSocket()
                if (link == NewLink.BEFORE_CLOSE) f.newLink()
                val eof = thread { f.controller.controlChannelFailed(old) }
                assertTrue(socket.closing.await(5, TimeUnit.SECONDS))
                val tap = thread { runBlocking { host.dispatch(drawn, AirPodsUiAction.Setup(action)) { _, _ -> } } }
                val end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(600)
                while (f.data().start.userStop != reason && System.nanoTime() < end) Thread.sleep(5)
                val savedDuringClose = f.data().start.userStop
                socket.finish.countDown()
                eof.join(); tap.join()
                assertEquals("$action $link starts=${f.context.starts}", reason, f.data().start.userStop)
                assertEquals("$action must not wait for the socket", reason, savedDuringClose)
                if (action == SetupAction.FORGET) {
                    assertTrue(f.pair in f.data().excludedFromDiscovery)
                    assertFalse(f.pair in f.data().pairs)
                }
                if (link == NewLink.AFTER_CLOSE) f.newLink()
                f.system()
                runBlocking { f.controller.appOpened() }
                assertEquals("$action $link", 1, f.context.starts)
                assertFalse(f.controller.hasAdmission())
            } finally { host.close() }
        }
    }
    @Test fun pageStopDuringASlowClose() = pageActionDuringSlowClose(SetupAction.STOP, SuppressReason.USER_STOP)
    @Test fun pageDisableDuringASlowClose() = pageActionDuringSlowClose(SetupAction.DISABLE, SuppressReason.DISABLED)
    @Test fun pageForgetDuringASlowClose() = pageActionDuringSlowClose(SetupAction.FORGET, SuppressReason.UNPAIRED)

    /** Android drops the bond between the screen and the tap: the choice still counts, and
     * pairing the same headphones again must not bring a forgotten pair back. */
    @Test fun pageActionsSurviveTheBondDisappearingUnderTheTap() {
        for ((action, reason) in listOf(SetupAction.STOP to SuppressReason.USER_STOP,
            SetupAction.DISABLE to SuppressReason.DISABLED, SetupAction.FORGET to SuppressReason.UNPAIRED))
            AirPodsAutomaticReconnectTest.Fixture().use { f ->
                f.visible.value = true
                f.audioOn()
                f.system()
                val host = AirPodsHost(f.context, f.controller)
                try {
                    runBlocking { host.refresh() }
                    val drawn = host.stamp
                    f.facts.bonded = false
                    f.audio()
                    f.broadcast()
                    assertNull(f.data().selectedPair)
                    runBlocking { host.dispatch(drawn, AirPodsUiAction.Setup(action)) { _, _ -> } }
                    assertEquals("$action", reason, f.data().start.userStop)
                    if (action == SetupAction.FORGET) assertTrue(f.pair in f.data().excludedFromDiscovery)
                } finally { host.close() }
            }
    }

    // 3. A check in Diagnostics, then Home.
    private enum class Leaving { HOME, HOME_THEN_PAGE, HOME_WITH_SERVICE, CHANNEL_LOST, CHANNEL_LOST_AT_HOME, APP_REFRESH }
    @Test fun sessionReturnsHoweverTheVerificationEnds() {
        for (leaving in Leaving.entries) AirPodsAutomaticReconnectTest.Fixture().use { f ->
            f.associationPresent = false
            f.visible.value = true
            f.audioOn()
            f.system()
            f.controller.setSetupVisible(true)
            assertTrue(runBlocking { f.controller.beginVerification() } is GateResult.Started)
            val check = f.ticket()
            assertEquals(ConnectionPurpose.VERIFICATION_ONLY, check.purpose)
            val service = if (leaving == Leaving.HOME_WITH_SERVICE) shownService(f) else null
            when (leaving) {
                Leaving.HOME, Leaving.HOME_WITH_SERVICE -> f.visible.value = false
                Leaving.HOME_THEN_PAGE -> { f.visible.value = false; f.controller.setSetupVisible(false) }
                Leaving.CHANNEL_LOST -> f.controller.controlChannelFailed(check)
                Leaving.CHANNEL_LOST_AT_HOME -> {
                    // EOF is already waiting at the gate when Home is pressed.
                    val holder = CountDownLatch(1); val held = CountDownLatch(1)
                    val gate = thread { synchronized(f.gate) { held.countDown(); holder.await() } }
                    held.await()
                    val eof = thread { f.controller.controlChannelFailed(check) }
                    await("EOF waits") { eof.state == Thread.State.BLOCKED }
                    val home = thread { f.visible.value = false }
                    holder.countDown(); gate.join(); eof.join(); home.join()
                }
                Leaving.APP_REFRESH -> {
                    // Any Bluetooth broadcast can find the expired check before its own cleanup does.
                    ReflectionHelpers.setField(f.controller, "setupVisible", false)
                    f.broadcast()
                }
            }
            if (service != null) {
                shadowOf(Looper.getMainLooper()).idle()
                service.destroy()
            }
            await("$leaving: expected PRODUCT but was ${f.controller.admittedTicket()?.purpose}") {
                f.controller.admittedTicket()?.purpose == ConnectionPurpose.PRODUCT
            }
            assertFalse(f.data().start.blocked)
            // One attempt on this link. A later loss of the same channel never loops.
            val starts = f.context.starts
            f.controller.controlChannelFailed(f.ticket())
            assertEquals(starts, f.context.starts)
        }
    }

    /** The check stops the running session first. Home before its turn comes must not leave neither. */
    @Test fun aCheckThatNeverStartsGivesTheSessionBack() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.associationPresent = false
        f.visible.value = true
        f.audioOn()
        f.system()
        val service = shownService(f)
        f.controller.setSetupVisible(true)
        var result: GateResult? = null
        val check = thread { result = runBlocking { f.controller.beginVerification() } }
        await("waits for the service") { f.gate.cleanupUnconfirmed }
        f.visible.value = false
        f.controller.setSetupVisible(false)
        shadowOf(Looper.getMainLooper()).idle()
        service.destroy()
        check.join()
        assertTrue("$result", result is GateResult.Denied)
        await("the session returns") { f.controller.admittedTicket()?.purpose == ConnectionPurpose.PRODUCT }
        assertFalse(f.data().start.blocked)
    }

    @Test fun leavingTheFirstCheckHandsItToTheAutomaticOne() = AirPodsAutomaticReconnectTest.Fixture(seedVerified = false).use { f ->
        f.grant()
        f.select(f.pair)
        f.audio(ConnectedAudio(f.pair, true))
        f.controller.setSetupVisible(true)
        assertTrue(runBlocking { f.controller.beginVerification() } is GateResult.Started)
        f.visible.value = false
        await("checked automatically") { f.controller.admittedTicket()?.purpose == ConnectionPurpose.PRODUCT }
        assertTrue(f.ticket().provisional)
        assertFalse(f.data().start.blocked)
    }

    @Test fun androidMayStillRefuseTheReturnAndTheNextConnectionRecovers() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.associationPresent = false
        f.visible.value = true
        f.audioOn()
        f.controller.setSetupVisible(true)
        assertTrue(runBlocking { f.controller.beginVerification() } is GateResult.Started)
        f.context.refuse = true
        val starts = f.context.starts
        f.visible.value = false
        await("Android is asked") { f.context.starts == starts + 1 }
        await("refused") { !f.controller.hasAdmission() }
        assertFalse(f.data().start.blocked)
        f.context.refuse = false
        f.system()
        assertEquals(ConnectionPurpose.PRODUCT, f.controller.admittedTicket()?.purpose)
    }

    // 4. Touching one's own row.
    @Test fun choosingTheRepairedPairBeforeItConnectsKeepsItAutomatic() {
        for (opening in listOf(false, true)) AirPodsAutomaticReconnectTest.Fixture().use { f ->
            f.visible.value = true
            f.facts.bonded = false
            f.broadcast()
            assertNull(f.data().selectedPair)
            f.facts.bonded = true
            f.select(f.pair)
            assertFalse(f.controller.hasAdmission())
            f.audioOn()
            if (opening) runBlocking { f.controller.appOpened() } else { f.visible.value = false; f.system() }
            assertTrue("admitted=false enabled=${f.data().start.enabled} reason=${f.data().start.suppressReason}", f.controller.hasAdmission())
            assertFalse(f.ticket().provisional)
            assertTrue(f.data().start.enabled)
        }
    }

    @Test fun choosingAPairAtFirstUseLeavesItACandidateForTheFirstAutomaticCheck() {
        for (opening in listOf(false, true)) AirPodsAutomaticReconnectTest.Fixture(seedVerified = false).use { f ->
            f.grant()
            f.select(f.pair)
            f.audio(ConnectedAudio(f.pair, true))
            if (opening) runBlocking { f.controller.appOpened() } else { f.visible.value = false; f.system() }
            assertTrue("admitted=false enabled=${f.data().start.enabled} reason=${f.data().start.suppressReason}", f.controller.hasAdmission())
            assertTrue(f.ticket().provisional)
            assertNull(f.data().pairs.getValue(f.pair).verification)
        }
    }

    @Test fun choosingAnotherVerifiedConnectedPairStartsItAtOnce() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.remember(other)
        f.visible.value = true
        f.audio(ConnectedAudio(f.pair, false), ConnectedAudio(other, false))
        f.system()
        assertEquals(f.pair, f.ticket().address)
        f.select(other)
        await("started") { f.controller.admittedTicket()?.address == other }
        assertEquals(2, f.context.starts)
    }

    /** What the sixth round's builds may already have written: selected, verified, off, no Stop. */
    @Test fun aPairLeftOffByAnEarlierSelectionRecoversByItself() {
        for (opening in listOf(false, true)) AirPodsAutomaticReconnectTest.Fixture().use { f ->
            f.controller.store.transaction { it.copy(start = it.start.copy(enabled = false)) to Unit }.getOrThrow()
            f.audioOn()
            if (opening) { f.visible.value = true; runBlocking { f.controller.appOpened() } } else f.system()
            assertTrue(f.controller.hasAdmission())
            assertTrue(f.data().start.enabled)
        }
    }

    // 5. The second pair.
    @Test fun disconnectHandsOverToTheOnlyCompatiblePairEvenIfNeverVerified() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.associationPresent = false
        f.audioOn()
        f.system()
        f.audio(ConnectedAudio(f.pair, false), ConnectedAudio(other, true))
        f.system(device = other, previous = BluetoothProfile.STATE_CONNECTING)
        assertEquals(f.pair, f.ticket().address)
        f.facts.offline = f.pair
        f.audio(ConnectedAudio(other, true))
        f.broadcast(f.pair, state = BluetoothProfile.STATE_DISCONNECTED)
        f.system(state = BluetoothProfile.STATE_DISCONNECTED)
        assertEquals(other, f.controller.admittedTicket()?.address)
        assertTrue(f.ticket().provisional)
        assertEquals("Only evidence may replace the first pair", f.pair, f.data().selectedPair)
    }

    @Test fun losingTheBondBeforeTheAudioStillHandsOver() {
        for (verified in listOf(true, false)) AirPodsAutomaticReconnectTest.Fixture().use { f ->
            f.associationPresent = false
            if (verified) f.remember(other)
            f.audioOn()
            f.system()
            f.audio(ConnectedAudio(f.pair, false), ConnectedAudio(other, true))
            f.system(device = other, previous = BluetoothProfile.STATE_CONNECTING)
            // Android stops reporting the removed device as bonded audio, then ends its link.
            f.facts.unbonded = f.pair
            f.audio(ConnectedAudio(other, true))
            f.broadcast()
            f.facts.offline = f.pair
            f.system(state = BluetoothProfile.STATE_DISCONNECTED)
            assertEquals("verified=$verified", other, f.controller.admittedTicket()?.address)
            assertEquals(2, f.context.starts)
        }
    }

    /** The audio ends first and the second pair is already being checked when Android removes the first. */
    @Test fun losingTheBondDuringTheSecondPairsFirstCheckStartsItAgain() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.associationPresent = false
        f.audioOn()
        f.system()
        f.facts.offline = f.pair
        f.audio(ConnectedAudio(other, true))
        f.broadcast()
        f.system(state = BluetoothProfile.STATE_DISCONNECTED)
        assertEquals(other, f.ticket().address)
        f.facts.unbonded = f.pair
        f.broadcast()
        await("the check resumes") { f.controller.admittedTicket()?.address == other }
        assertNull(f.data().selectedPair)
        assertEquals(3, f.context.starts)
    }

    // 6. Opening the app during a long close.
    @Test fun openingDuringALongCloseIsKept() {
        for (configure in listOf(false, true)) AirPodsAutomaticReconnectTest.Fixture().use { f ->
            f.associationPresent = false
            f.audioOn()
            f.system()
            val service = shownService(f)
            f.controller.controlChannelFailed(f.ticket(), "FGS_START_DENIED") // this failure lets the service go at once
            assertTrue(f.gate.cleanupUnconfirmed)
            f.visible.value = true
            runBlocking { f.controller.appOpened() }
            assertFalse(f.controller.hasAdmission())
            if (configure) runBlocking { f.controller.configure { it.copy(secondMode = QuickMode.OFF) }.getOrThrow() }
            shadowOf(Looper.getMainLooper()).idle()
            service.destroy()
            await("configure=$configure admitted=${f.controller.hasAdmission()} starts=${f.context.starts}", 2_000) { f.controller.hasAdmission() && f.context.starts == 2 }
            assertEquals(2, f.context.starts)
        }
    }

    // 8. Touch-ups.
    @Test fun aNewLinkSurvivesACloseThatThrows() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.associationPresent = false
        f.audioOn()
        f.system()
        val old = f.ticket()
        val socket = f.slowSocket(failures = 1)
        socket.finish.countDown()
        f.newLink()
        f.controller.controlChannelFailed(old)
        assertTrue(f.controller.hasAdmission())
        assertNotSame(old, f.controller.admittedTicket())
        assertEquals(2, f.context.starts)
        assertFalse(f.data().start.blocked)
        assertEquals(2, socket.closes)
    }

    @Test fun quickTileNeverReadsBluetoothOnTheMainThread() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.audioOn()
        f.system()
        ReflectionHelpers.setStaticField(AirPodsAndroidRuntime::class.java, "installed", f.controller)
        val tile = Robolectric.buildService(AirPodsQuickSettingsTile::class.java).create()
        try {
            f.facts.mainReads.set(0)
            tile.get().onStartListening()
            repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
            tile.get().onClick()
            repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
            assertEquals(0, f.facts.mainReads.get())
        } finally {
            // Robolectric cannot destroy a TileService. Leaving the panel is what ends the observation.
            tile.get().onStopListening()
            ReflectionHelpers.setStaticField(AirPodsAndroidRuntime::class.java, "installed", null)
        }
    }

    // The six protections that no test defended. Each of these falls when its protection is removed.

    /** Holds back the worker that saves the notification's Stop. */
    private fun holdChoices(f: AirPodsAutomaticReconnectTest.Fixture): java.util.Queue<Runnable> {
        val queued = java.util.concurrent.ConcurrentLinkedQueue<Runnable>()
        val held = object : CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) { queued.add(block) }
        }
        ReflectionHelpers.setField(f.controller, "userChoices", CoroutineScope(SupervisorJob() + held))
        return queued
    }
    private fun java.util.Queue<Runnable>.release() { while (true) (poll() ?: return).run() }

    @Test fun nothingRestartsWhileTheNotificationStopIsBeingSaved() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.associationPresent = false
        f.audioOn()
        f.system()
        val old = f.ticket()
        val service = shownService(f)
        val tap = shadowOf(shadowOf(service.get()).lastForegroundNotification.actions.single().actionIntent).savedIntent
        val choices = holdChoices(f)
        f.newLink()
        service.get().onStartCommand(tap, 0, 42)
        f.controller.controlChannelFailed(old)
        shadowOf(Looper.getMainLooper()).idle()
        service.destroy()
        await("retired") { !f.gate.cleanupUnconfirmed }
        f.newLink()
        f.system()
        assertNull("not saved yet", f.data().start.userStop)
        assertEquals(1, f.context.starts)
        assertFalse(f.controller.hasAdmission())
        choices.release()
        assertEquals(SuppressReason.USER_STOP, f.data().start.userStop)
        f.newLink()
        assertEquals(1, f.context.starts)
    }

    @Test fun notificationStopCountsEvenIfTheSessionEndsBeforeItIsSaved() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.associationPresent = false
        f.audioOn()
        f.system()
        val service = shownService(f)
        val tap = shadowOf(shadowOf(service.get()).lastForegroundNotification.actions.single().actionIntent).savedIntent
        val choices = holdChoices(f)
        service.get().onStartCommand(tap, 0, 42)
        f.controller.controlChannelFailed(f.controller.let { ReflectionHelpers.getField<ConnectionAdmission>(it, "ticket") })
        shadowOf(Looper.getMainLooper()).idle()
        service.destroy()
        await("retired") { !f.gate.cleanupUnconfirmed }
        choices.release()
        assertEquals(SuppressReason.USER_STOP, f.data().start.userStop)
        f.newLink()
        assertEquals(1, f.context.starts)
    }

    @Test fun onlyAConfirmedDisconnectionHandsOver() {
        for (selected in listOf(true, false)) AirPodsAutomaticReconnectTest.Fixture().use { f ->
            f.associationPresent = false
            f.audioOn()
            f.system()
            if (selected) f.controller.controlChannelFailed(f.ticket())
            else { f.facts.unbonded = f.pair; f.audio(); f.broadcast() }
            assertEquals(if (selected) f.pair else null, f.data().selectedPair)
            assertFalse(f.controller.hasAdmission())
            // The event says «disconnected», the profile does not know yet.
            f.audio(ConnectedAudio(other, true))
            f.facts.unresolved = f.pair
            f.system(state = BluetoothProfile.STATE_DISCONNECTED)
            assertEquals("selected=$selected", 1, f.context.starts)
            f.facts.unresolved = null
            f.facts.offline = f.pair
            f.system(state = BluetoothProfile.STATE_DISCONNECTED)
            assertEquals("selected=$selected", other, f.controller.admittedTicket()?.address)
        }
    }

    @Test fun stopWhileVerifyOrResumeWaitStaysStop() {
        val outcomes = listOf(false, true).map { resume -> AirPodsAutomaticReconnectTest.Fixture().use { f ->
            f.associationPresent = false
            f.visible.value = true
            f.audioOn()
            f.system()
            f.controller.setSetupVisible(true)
            val service = shownService(f)
            var result: GateResult? = null
            val action = thread { result = runBlocking {
                if (resume) f.controller.enableOrResume() else f.controller.beginVerification() } }
            await("waits for the service") { f.gate.cleanupUnconfirmed }
            val stop = thread { runBlocking { f.controller.stopControls() } }
            // Stop has finished its own part too: only the waiting action could still undo it.
            await("stopped") { ReflectionHelpers.getField(f.gate, "locallyStopped") }
            shadowOf(Looper.getMainLooper()).idle()
            service.destroy()
            action.join(); stop.join()
            Triple(f.data().start.userStop, result is GateResult.Denied, f.context.starts)
        } }
        val kept = Triple(SuppressReason.USER_STOP, true, 1)
        assertEquals(listOf(kept, kept), outcomes)
    }

    @Test fun changingAnOptionKeepsTheStartWaitingForTheOldService() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.facts.profile = ProfileConnection.CONNECTED
        f.presence()
        val service = shownService(f)
        f.facts.profile = ProfileConnection.DISCONNECTED
        f.broadcast()
        assertTrue(f.gate.cleanupUnconfirmed)
        f.facts.profile = ProfileConnection.CONNECTED
        f.presence()
        assertEquals(1, f.context.starts)
        runBlocking { f.controller.configure { it.copy(secondMode = QuickMode.OFF) }.getOrThrow() }
        shadowOf(Looper.getMainLooper()).idle()
        service.destroy()
        await("started") { f.controller.hasAdmission() && f.context.starts == 2 }
        assertEquals(2, f.context.starts)
    }

    /** Removed in Android while Fluidify was not running: no event told it, and the profile may lag. */
    @Test fun searchingRechecksTheBondOfTheSelectedPair() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.associationPresent = false
        f.facts.unbonded = f.pair
        f.audio(ConnectedAudio(other, true))
        f.system(device = other, previous = BluetoothProfile.STATE_CONNECTING)
        assertEquals(other, f.controller.admittedTicket()?.address)
        assertNull(f.data().selectedPair)
    }

    // Second review: what the corrections above had left open or broken.

    /** Beta 7: Disable, then a revocation or an exit written over its reason. */
    @Test fun anOldDisableStaysOffAfterTheUpdate() {
        for (cover in listOf(SuppressReason.REVOKED, SuppressReason.USER_REQUESTED_EXIT, null)) {
            val disk = AirPodsAutomaticReconnectTest.Disk().also { it.commit(legacy(5, cover, PairAddress("AA:BB:CC:DD:EE:49"))) }
            AirPodsAutomaticReconnectTest.Fixture(disk, seedVerified = false).use { f ->
                f.controller.updateConnectionReceiver()
                f.audioOn()
                f.broadcast()
                f.visible.value = true
                runBlocking { f.controller.appOpened() }
                f.system()
                assertEquals("$cover", 0, f.context.starts)
                assertEquals("$cover", SuppressReason.DISABLED, f.data().start.userStop)
                // It is off, not lost: the user turns it on again.
                assertTrue(runBlocking { f.controller.enableOrResume() } is GateResult.Started)
            }
        }
    }

    /** Opening the app asks twice: MainActivity's opening and the access card's ordinary search. */
    @Test fun theWholeOpeningOfTheAppDuringALongCloseIsKept() {
        for (openingFirst in listOf(true, false)) for (configure in listOf(false, true))
            AirPodsAutomaticReconnectTest.Fixture().use { f ->
                f.associationPresent = false
                f.audioOn()
                f.system()
                val service = shownService(f)
                f.controller.controlChannelFailed(f.ticket(), "FGS_START_DENIED") // this failure lets the service go at once
                f.visible.value = true
                runBlocking {
                    if (openingFirst) { f.controller.appOpened(); f.controller.discover() }
                    else { f.controller.discover(); f.controller.appOpened() }
                }
                assertFalse(f.controller.hasAdmission())
                if (configure) runBlocking { f.controller.configure { it.copy(secondMode = QuickMode.OFF) }.getOrThrow() }
                shadowOf(Looper.getMainLooper()).idle()
                service.destroy()
                await("openingFirst=$openingFirst configure=$configure starts=${f.context.starts}", 2_000) { f.controller.hasAdmission() && f.context.starts == 2 }
                assertEquals(2, f.context.starts)
            }
    }

    /** A media port whose teardown throws the first [failures] times. */
    private class FailingPort(@Volatile var failures: Int) : AirPodsMediaPort {
        val stops = java.util.concurrent.atomic.AtomicInteger()
        override val volume = kotlinx.coroutines.flow.MutableStateFlow<MediaVolume?>(null)
        override fun start(session: AutomationSession, pair: PairAddress, settings: HostSettings) = Unit
        override fun updateSettings(settings: HostSettings) = Unit
        override fun setUiVisible(visible: Boolean) = Unit
        override fun onEvent(event: Received<AacpEvent>) = Unit
        override fun setUserVolume(value: Int) = false
        override fun gesture(action: AirPodsMediaGesture, expectedTarget: Any) = false
        override fun revoke() = Unit
        override fun stop() { check(stops.incrementAndGet() > failures) { "synthetic teardown failure" } }
    }
    private fun pump(millis: Long) {
        val end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis)
        while (System.nanoTime() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(1) }
    }
    /** Who ends the session: main tears the port down inline, the others only queue it there. */
    private enum class End { WORKER, COMPANION, MAIN }
    /** A session with that port has ended, and the next connection is already waiting for it. */
    private fun failedClose(f: AirPodsAutomaticReconnectTest.Fixture, end: End, failures: Int): FailingPort {
        val port = FailingPort(failures)
        if (end == End.COMPANION) {
            f.facts.profile = ProfileConnection.CONNECTED
            f.presence()
            ReflectionHelpers.setField(f.controller, "media", port)
            f.facts.profile = ProfileConnection.DISCONNECTED
            f.broadcast()
            f.facts.profile = ProfileConnection.CONNECTED
            f.presence()
        } else {
            f.associationPresent = false
            f.audioOn()
            f.system()
            ReflectionHelpers.setField(f.controller, "media", port)
            val old = f.ticket()
            f.newLink()
            if (end == End.MAIN) f.controller.controlChannelFailed(old)
            else thread { f.controller.controlChannelFailed(old) }.join()
        }
        return port
    }

    // One session per test: a teardown still queued on main could switch off the next one's receiver.
    @Test fun aCloseThatAlwaysThrowsIsRetriedOnceForTheWaitingLink() = alwaysThrows(End.WORKER)
    @Test fun theSameCloseIsRetriedOnceForACompanionLink() = alwaysThrows(End.COMPANION)
    @Test fun theSameCloseOnMainIsRetriedOnce() = alwaysThrows(End.MAIN)
    private fun alwaysThrows(end: End) {
        AirPodsAutomaticReconnectTest.Fixture().use { f ->
            val port = failedClose(f, end, Int.MAX_VALUE)
            try {
                pump(500)
                val stops = port.stops.get()
                pump(500)
                assertEquals("$end: still spinning", stops, port.stops.get())
                assertTrue("$end: $stops attempts", stops in 2..4)
                assertEquals(1, f.context.starts)
            } finally { port.failures = 0 }
            // A new connection is a new reason to try.
            if (end != End.COMPANION) {
                f.newLink()
                // A worker may start it: the admission comes just before the call to Android.
                await("$end: recovered") { f.controller.hasAdmission() && f.context.starts == 2 }
            }
        }
    }

    @Test fun aLateFailedCloseStillGivesTheWaitingLinkItsOneAttempt() = failsThenCloses(End.WORKER)
    @Test fun aLateFailedCloseStillGivesACompanionLinkItsOneAttempt() = failsThenCloses(End.COMPANION)
    @Test fun aFailedCloseOnMainStillGivesTheLinkItsOneAttempt() = failsThenCloses(End.MAIN)
    private fun failsThenCloses(end: End) {
        // The queued teardown spends one close less before the attempt that this link is owed.
        AirPodsAutomaticReconnectTest.Fixture().use { f ->
            failedClose(f, end, failures = if (end == End.MAIN) 2 else 1)
            await("$end") { f.controller.hasAdmission() && f.context.starts == 2 }
            assertFalse(f.data().start.blocked)
        }
    }

    @Test fun choosingANeverVerifiedPairWinsOverTheVerifiedOne() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.associationPresent = false
        f.visible.value = true
        f.audio(ConnectedAudio(f.pair, true), ConnectedAudio(other, true))
        f.system()
        assertEquals(f.pair, f.ticket().address)
        f.select(other)
        await("started") { f.controller.admittedTicket()?.address == other }
        assertTrue(f.ticket().provisional)
        assertEquals(2, f.context.starts)
        // Its evidence will be accepted too, instead of going back to the verified pair.
        assertEquals(other, automaticPair(f.data(), f.facts.audio!!))
        // And the user can go back.
        f.select(f.pair)
        await("back") { f.controller.admittedTicket()?.address == f.pair }
    }

    @Test fun choosingARowNeverStartsAnotherOneInItsPlace() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.associationPresent = false
        f.visible.value = true
        // The first pair is connected and could start: no session has used this link yet.
        f.audioOn()
        f.facts.offline = other
        f.select(other)
        assertEquals(0, f.context.starts)
        assertEquals(other, f.data().selectedPair)
    }

    private fun <T> withHost(f: AirPodsAutomaticReconnectTest.Fixture, block: (AirPodsHost) -> T): T {
        val host = AirPodsHost(f.context, f.controller)
        return try { runBlocking { host.refresh() }; block(host) } finally { host.close() }
    }
    private fun AirPodsHost.notice() = runBlocking {
        withTimeoutOrNull(300) { notices.first() }
    }

    @Test fun aSavedStopIsNotReportedAsFailedWhenOnlyTheCloseThrows(): Unit = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.visible.value = true
        f.audioOn()
        f.system()
        withHost(f) { host ->
            val port = FailingPort(Int.MAX_VALUE)
            ReflectionHelpers.setField(f.controller, "media", port)
            val drawn = host.stamp
            val tap = thread { runBlocking { host.dispatch(drawn, AirPodsUiAction.Setup(SetupAction.STOP)) { _, _ -> } } }
            await("Stop concluded") { !tap.isAlive }
            assertEquals(SuppressReason.USER_STOP, f.data().start.userStop)
            assertTrue("the close did throw", port.stops.get() > 0)
            assertNull(host.notice())
            port.failures = 0
        }
    }

    @Test fun forgettingThePairOnScreenAfterAHandoverKeepsTheOtherSession(): Unit = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.associationPresent = false
        f.visible.value = true
        f.remember(other)
        f.audioOn()
        f.system()
        withHost(f) { host ->
            val drawn = host.stamp
            assertEquals(f.pair, drawn?.pair)
            f.facts.offline = f.pair
            f.audio(ConnectedAudio(other, true))
            f.broadcast(f.pair, state = BluetoothProfile.STATE_DISCONNECTED)
            f.system(state = BluetoothProfile.STATE_DISCONNECTED)
            val running = f.ticket()
            assertEquals(other, running.address)
            runBlocking { host.dispatch(drawn, AirPodsUiAction.Setup(SetupAction.FORGET)) { _, _ -> } }
            assertTrue(f.pair in f.data().excludedFromDiscovery)
            assertFalse(f.pair in f.data().pairs)
            assertSame(running, f.controller.admittedTicket())
            assertEquals(other, f.data().selectedPair)
            assertNull(f.data().start.userStop)
            assertNull(host.notice())
        }
    }

    // Four more protections that no test noticed.

    @Test fun aLateNotificationStopDoesNotReplaceDisable(): Unit = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.audioOn()
        f.system()
        val service = shownService(f)
        val tap = shadowOf(shadowOf(service.get()).lastForegroundNotification.actions.single().actionIntent).savedIntent
        val choices = holdChoices(f)
        service.get().onStartCommand(tap, 0, 42)
        runBlocking { f.controller.stopControls(SuppressReason.DISABLED) }
        choices.release()
        assertEquals(SuppressReason.DISABLED, f.data().start.userStop)
        assertFalse(f.data().start.enabled)
        service.destroy()
    }

    /** Holds the page's queue, as a slow command tapped just before does. */
    private fun AirPodsHost.busy(block: () -> Unit) {
        val commands = ReflectionHelpers.getField<kotlinx.coroutines.sync.Mutex>(this, "commands")
        runBlocking { commands.lock() }
        try { block() } finally { commands.unlock() }
    }

    @Test fun aPageChoiceIsSavedBeforeItsTurnAndOutlivesThePage() {
        for ((action, reason) in listOf(SetupAction.STOP to SuppressReason.USER_STOP,
            SetupAction.DISABLE to SuppressReason.DISABLED, SetupAction.FORGET to SuppressReason.UNPAIRED))
            AirPodsAutomaticReconnectTest.Fixture().use { f ->
                f.visible.value = true
                f.audioOn()
                f.system()
                withHost(f) { host ->
                    val drawn = host.stamp
                    val page = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                    host.busy {
                        page.launch { host.dispatch(drawn, AirPodsUiAction.Setup(action)) { _, _ -> } }
                        await("$action saved before its turn", 2_000) { f.data().start.userStop == reason }
                        assertNotNull("$action still waits for its turn", ReflectionHelpers.getField<Any?>(f.controller, "ticket"))
                        runBlocking { page.coroutineContext[Job]!!.cancelAndJoin() }
                        host.close()
                    }
                    await("$action concluded without the page", 2_000) {
                        ReflectionHelpers.getField<Any?>(f.controller, "ticket") == null &&
                            (action != SetupAction.FORGET || f.pair in f.data().excludedFromDiscovery)
                    }
                }
                assertEquals(reason, f.data().start.userStop)
            }
    }

    @Test fun resumeAndVerifyBelongToTheScreenWhereTheyWereTapped() = AirPodsAutomaticReconnectTest.Fixture().use { f ->
        f.associationPresent = false
        f.visible.value = true
        f.audioOn()
        f.system()
        f.controller.setSetupVisible(true)
        val drawn = f.data().start.consentGeneration
        runBlocking { f.controller.stopControls() }
        val stale = GateResult.Denied(GateReason.STALE_GENERATION)
        assertEquals(stale, runBlocking { f.controller.enableOrResume(drawn) })
        assertEquals(SuppressReason.USER_STOP, f.data().start.userStop)
        assertEquals(1, f.context.starts)
        val stopped = f.data().start.consentGeneration
        assertTrue(runBlocking { f.controller.enableOrResume(stopped) } is GateResult.Started)
        val running = f.ticket()
        assertEquals(stale, runBlocking { f.controller.beginVerification(stopped) })
        assertSame("a late Verify must not end the resumed session", running, f.controller.admittedTicket())
    }
}
