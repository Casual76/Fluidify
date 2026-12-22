// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.android

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Intent
import android.telephony.TelephonyManager
import dev.lelonio.square.airpods.*
import dev.lelonio.square.airpods.protocol.EarSample
import dev.lelonio.square.airpods.runtime.AirPodsMediaGesture
import dev.lelonio.square.airpods.runtime.android.platform.*
import dev.lelonio.square.airpods.runtime.storage.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToneGenerator
import org.robolectric.util.ReflectionHelpers

/** When the head sensor transmits and when a recognised gesture is confirmed with a sound. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
class AirPodsHeadSensorNeedTest {
    @Before fun processIdentity() { org.robolectric.shadows.ShadowProcess.setPid(41008) }

    private fun session(block: suspend (AirPodsHeadGestureContinuityTest.Fixture) -> Unit) = runBlocking {
        AirPodsHeadGestureContinuityTest.Fixture().use { f -> f.ready(); block(f) }
    }
    private fun AirPodsHeadGestureContinuityTest.Fixture.ears(first: Int, second: Int) =
        repository.receive(repository.state.value.generation, AacpEvent.Ear(EarSample(first, second)))
    /** Saves the choices, then lets the unchanged phone state have the sensor decided again. The
     * controller's own configure() needs the main thread that this test is holding. */
    private fun AirPodsHeadGestureContinuityTest.Fixture.settings(nod: HeadAction = HeadAction.NEXT,
        shake: HeadAction = HeadAction.NONE, background: Boolean = false) {
        controller.store.configure(pair) {
            it.copy(host = HostSettings(headGestures = true, automationsEnabled = true, fluidifyBackgroundEnabled = background),
                nodAction = nod, shakeAction = shake)
        }.getOrThrow()
        phoneState(callState.state)
    }
    private suspend fun AirPodsHeadGestureContinuityTest.Fixture.sensor(on: Boolean) =
        withTimeoutOrNull(1_000) { controller.state.first { (it.activePacketFormat != null) == on } } != null
    /** Off now and still off after every worker had the time to turn it on. */
    private suspend fun AirPodsHeadGestureContinuityTest.Fixture.staysOff(): Boolean {
        delay(200)
        return controller.state.value.activePacketFormat == null
    }
    private fun AirPodsHeadGestureContinuityTest.Fixture.phoneState(state: Int) {
        callState = OrdinaryCallState(state)
        ReflectionHelpers.getField<BroadcastReceiver>(controller, "receiver")
            .onReceive(context, Intent(TelephonyManager.ACTION_PHONE_STATE_CHANGED))
    }

    @Test fun sensorIsOffWithoutAnAssignedAction() = session { f ->
        f.ears(0, 0); f.settings(nod = HeadAction.NONE)
        assertTrue(f.staysOff())
        f.settings(nod = HeadAction.NONE, shake = HeadAction.PREVIOUS)
        assertTrue(f.sensor(true))
    }
    @Test fun sensorIsOffWhileTheBudsAreNotWorn() = session { f ->
        f.ears(1, 1); f.settings()
        assertTrue(f.staysOff())
        f.ears(0, 1); f.settings(shake = HeadAction.PREVIOUS)
        assertTrue(f.sensor(true))
    }
    /** Nod for play/pause: two minutes to resume, then off. Any other action ends with the music. */
    @Test fun afterAPauseOnlyPlayPauseKeepsItAndNeverPastTwoMinutes() {
        for (action in listOf(HeadAction.TOGGLE_PLAYBACK, HeadAction.NEXT)) session { f ->
            val time = kotlinx.coroutines.test.TestScope()
            fun pass(ms: Long) {
                org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(ms))
                time.testScheduler.advanceTimeBy(ms); time.testScheduler.runCurrent()
            }
            f.ears(0, 0); f.settings(nod = action)
            val job = time.launch { f.controller.followMusic(f.port) }
            pass(0); assertTrue(f.sensor(true))
            f.port.playing.value = false; pass(0)
            assertTrue("a gap between two tracks", f.controller.state.value.activePacketFormat != null)
            pass(2_001)
            if (action == HeadAction.TOGGLE_PLAYBACK) {
                delay(200); assertNotNull("it can still resume", f.controller.state.value.activePacketFormat)
                pass(117_000); f.ears(0, 1); f.settings(nod = action)
                delay(200); assertNotNull(f.controller.state.value.activePacketFormat)
                pass(1_100)
            }
            assertTrue("$action", f.sensor(false))
            f.port.playing.value = true; pass(0)
            assertTrue(f.sensor(true))
            job.cancel()
        }
    }
    @Test fun aRingingCallTurnsItOnWithTheScreenOffAndNothingElse() = session { f ->
        f.settings(nod = HeadAction.NONE); f.visible.value = false
        assertTrue(f.staysOff())
        f.phoneState(OrdinaryCallState.RINGING)
        assertTrue(f.sensor(true))
        f.phoneState(OrdinaryCallState.IDLE)
        assertTrue(f.sensor(false))
    }

    private suspend fun AirPodsHeadGestureContinuityTest.Fixture.nodded(): Int {
        ShadowToneGenerator.reset()
        assertTrue(repository.setHeadTracking(dev.lelonio.square.airpods.protocol.HeadPacketFormat.STANDARD, true))
        assertTrue(sensor(true))
        controller.refreshHeadContext()
        nod()
        return ShadowToneGenerator.getPlayedTones().size
    }
    @Test fun theSoundFollowsOnlyAnActionThatWasAccepted() = session { f ->
        f.gestures(true)
        assertEquals(1, f.nodded())
        assertEquals(listOf(AirPodsMediaGesture.NEXT), f.port.gestures.toList())
    }
    @Test fun aRefusedActionIsSilent() = session { f ->
        f.gestures(true); f.port.accepts = false
        assertEquals(0, f.nodded())
    }
    @Test fun aGestureWithoutAnActionIsSilent() = session { f ->
        f.controller.store.configure(f.pair) {
            it.copy(host = HostSettings(headGestures = true, automationsEnabled = true))
        }.getOrThrow()
        assertEquals(0, f.nodded())
    }
    @Test fun aCallAnswerSoundsOnlyIfThePhoneTookIt() {
        for (taken in listOf(true, false)) session { f ->
            f.gestures(true); f.callState = OrdinaryCallState(OrdinaryCallState.RINGING)
            if (!taken) f.callResult = PlatformResult.Denied(PlatformFailure.REJECTED)
            assertEquals("taken=$taken", if (taken) 1 else 0, f.nodded())
            assertEquals(true, f.callActions.first())
        }
    }
}
