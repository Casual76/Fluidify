// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.android

import android.app.Application
import dev.lelonio.square.airpods.*
import dev.lelonio.square.airpods.protocol.EarSample
import dev.lelonio.square.airpods.runtime.android.platform.*
import dev.lelonio.square.airpods.runtime.storage.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the ears ask of Android by themselves is neither repeated in vain nor told on the page. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
class AirPodsAutomaticAudioRequestTest {
    @Before fun processIdentity() { org.robolectric.shadows.ShadowProcess.setPid(41008) }

    private class Profile : AudioProfilePort {
        val operations = mutableListOf<AudioOperation>()
        override fun ready() = true
        override fun prepare(onReady: () -> Unit) = true
        override fun invoke(pair: PairAddress, operation: AudioOperation): PlatformResult {
            operations += operation; return PlatformResult.Denied(PlatformFailure.REJECTED)
        }
        override fun close() {}
    }
    private fun session(block: suspend (AirPodsHeadGestureContinuityTest.Fixture, Profile) -> Unit) = runBlocking {
        val profile = Profile()
        AirPodsHeadGestureContinuityTest.Fixture(profile).use { f ->
            f.ready()
            f.controller.store.configure(f.pair) { it.copy(host = HostSettings(automationsEnabled = true,
                earPause = true, earResume = true, disconnectUnworn = true)) }.getOrThrow()
            block(f, profile)
        }
    }
    private fun AirPodsHeadGestureContinuityTest.Fixture.ears(first: Int, second: Int) = repository.receive(
        repository.state.value.generation, AacpEvent.Ear(EarSample(first, second)), android.os.SystemClock.elapsedRealtime())

    @Test fun insertionAsksNothingWhenTheAudioIsAlreadyConnected() = session { f, profile ->
        f.ears(0, 0)
        f.controller.requestAudio(AudioOperation.CONNECT, AudioOrigin.INSERTED)
        assertEquals(emptyList<AudioOperation>(), profile.operations)
        f.facts.profile = ProfileConnection.DISCONNECTED
        f.controller.requestAudio(AudioOperation.CONNECT, AudioOrigin.INSERTED)
        assertEquals(listOf(AudioOperation.CONNECT), profile.operations)
    }
    @Test fun theOutcomeOfAnAutomaticRequestNeverReachesThePage() = session { f, profile ->
        f.facts.profile = ProfileConnection.DISCONNECTED
        f.ears(0, 0)
        f.controller.requestAudio(AudioOperation.CONNECT, AudioOrigin.INSERTED)
        assertEquals(listOf(AudioOperation.CONNECT), profile.operations)
        assertNull(f.controller.audioResult.value)
        assertNull(f.controller.runtime.value.failure)
        f.ears(1, 1)
        f.controller.requestAudio(AudioOperation.DISCONNECT, AudioOrigin.UNWORN)
        assertEquals(2, profile.operations.size)
        assertNull(f.controller.audioResult.value)
        assertNull(f.controller.runtime.value.failure)
    }
    @Test fun theOutcomeOfAUserRequestStaysOnThePageAfterAnAutomaticOne() = session { f, _ ->
        f.facts.profile = ProfileConnection.DISCONNECTED
        f.controller.requestAudio(AudioOperation.CONNECT)
        val shown = f.controller.audioResult.value
        assertEquals(PlatformResult.SettingsRequired(PlatformFailure.REJECTED), shown)
        f.ears(0, 0)
        f.controller.requestAudio(AudioOperation.CONNECT, AudioOrigin.INSERTED)
        assertEquals(shown, f.controller.audioResult.value)
    }
}
