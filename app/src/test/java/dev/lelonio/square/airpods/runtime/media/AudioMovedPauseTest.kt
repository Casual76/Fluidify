// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.media

import android.Manifest
import android.app.Application
import android.os.Looper
import android.os.SystemClock
import dev.lelonio.square.airpods.*
import dev.lelonio.square.airpods.protocol.EarSample
import dev.lelonio.square.airpods.runtime.AirPodsMediaGesture
import dev.lelonio.square.airpods.runtime.automation.*
import dev.lelonio.square.airpods.runtime.storage.*
import java.io.Closeable
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Real port, core and policy: audio taken by another device is not a removal from the ears. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [35])
class AudioMovedPauseTest {
    private class Local(account: String) : LocalAirPodsMediaBridge {
        var candidate = MediaCandidate(MediaTarget("fluidify", "session", 1, "airpods", account),
            Playback.PLAYING, MediaVolume(10, 15), true, true, true, false)
        var changed: (() -> Unit)? = null
        val sent = mutableListOf<MediaAction>()
        override fun read(pair: PairAddress) = candidate
        override fun observe(changed: () -> Unit): Closeable { this.changed = changed; return Closeable { this.changed = null } }
        override fun execute(target: MediaTarget, action: MediaAction, value: Int?, effectId: Long?): Boolean {
            sent += action
            when (action) {
                MediaAction.PAUSE -> play(Playback.PAUSED, effectId)
                MediaAction.PLAY -> play(Playback.PLAYING)
                MediaAction.SET_VOLUME -> Unit
            }
            return true
        }
        override fun gesture(target: MediaTarget, action: AirPodsMediaGesture) = false
        fun play(value: Playback, receipt: Long? = null) {
            candidate = candidate.copy(playback = value, observedPauseEffect = receipt)
            changed?.invoke()
        }
    }
    private fun rig(block: (Local, (AacpEvent) -> Unit) -> Unit) {
        val app: Application = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        app.getSystemService(android.media.AudioManager::class.java).mode = android.media.AudioManager.MODE_NORMAL
        val local = Local(dev.lelonio.square.playback.PlaybackService.mediaAccountEpoch.toString())
        val port = AndroidAirPodsMediaRuntime(app, local)
        val pair = PairAddress("02:00:00:00:00:08")
        try {
            port.start(AutomationSession(pair.value, 1), pair,
                HostSettings(automationsEnabled = true, earPause = true, earResume = true))
            port.setUiVisible(true)
            block(local) { event ->
                port.onEvent(Received(event, SystemClock.elapsedRealtime(), 1))
                shadowOf(Looper.getMainLooper()).idle()
            }
        } finally { port.stop() }
    }
    private val both = AacpEvent.Ear(EarSample(0, 0))
    private val one = AacpEvent.Ear(EarSample(0, 1))
    private val none = AacpEvent.Ear(EarSample(1, 1))

    @Test fun movedAudioPausesOnceAndNoEarMovementResumesIt() = rig { local, send ->
        send(both)
        send(AacpEvent.AudioMovedToOtherDevice(0x11))
        assertEquals(listOf(MediaAction.PAUSE), local.sent)
        send(one); send(both); send(none); send(both)
        assertEquals("the audio is on another device", listOf(MediaAction.PAUSE), local.sent)
    }
    @Test fun afterTheUserPlaysAgainTheEarsWorkAsBefore() = rig { local, send ->
        send(both)
        send(AacpEvent.AudioMovedToOtherDevice(0x0e))
        local.play(Playback.PLAYING); shadowOf(Looper.getMainLooper()).idle()
        send(none); send(both)
        assertEquals(listOf(MediaAction.PAUSE, MediaAction.PAUSE, MediaAction.PLAY), local.sent)
    }
}
