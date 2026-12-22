// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.media

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import dev.lelonio.square.airpods.AirPodsQualificationObserver
import dev.lelonio.square.airpods.AacpEvent
import dev.lelonio.square.airpods.Received
import dev.lelonio.square.airpods.runtime.*
import dev.lelonio.square.airpods.runtime.automation.*
import dev.lelonio.square.airpods.runtime.storage.*
import java.io.Closeable
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Process owner creates ONE instance. All port calls must be serial on main, RX in arrival order.
 * Merely constructing this object registers nothing and acquires no playback/socket/service.
 */
class AndroidAirPodsMediaRuntime(
    context: Context,
    local: LocalAirPodsMediaBridge? = null,
    private val environment: AndroidMediaEnvironment = AndroidMediaEnvironment(context, local),
    private val handler: Handler = Handler(Looper.getMainLooper()),
    observer: AirPodsQualificationObserver = AirPodsQualificationObserver.NONE,
    authority: () -> Boolean = { true },
) : AirPodsMediaPort {
    private val mutableVolume = MutableStateFlow<MediaVolume?>(null)
    override val volume: StateFlow<MediaVolume?> = mutableVolume
    private val mutablePlaying = MutableStateFlow(false)
    override val playing: StateFlow<Boolean> = mutablePlaying
    private val mutableResumes = MutableStateFlow(0L)
    override val resumes: StateFlow<Long> = mutableResumes
    private var session: AutomationSession? = null
    private val queue = object : MediaRuntimeQueue {
        override fun post(block: () -> Unit) { handler.post { block() } }
        override fun later(delayMillis: Long, block: () -> Unit): Closeable {
            val runnable = Runnable { block() }
            handler.postDelayed(runnable, delayMillis)
            return Closeable { handler.removeCallbacks(runnable) }
        }
    }
    /** Terminal. Written by the stopping thread, read by the core at every authority check, so
     * effects already queued on the handler are refused when they run. */
    @Volatile private var revoked = false
    private val contextChanges = AtomicLong()
    override val gestureContextRevision: Long get() = contextChanges.get()
    private val observedEnvironment = object : MediaRuntimeEnvironment by environment {
        override fun observe(changed: () -> Unit): Closeable = environment.observe {
            contextChanges.incrementAndGet()
            changed()
        }
    }
    private val core = MediaRuntimeCore(observedEnvironment, queue, AutomationClock { SystemClock.elapsedRealtime() }, trace = observer,
        authority = { !revoked && authority() }, onPlaying = { mutablePlaying.value = it && !revoked },
        onResumed = { if (!revoked) mutableResumes.value++ }) {
        mutableVolume.value = if (revoked) null else it
    }
    private fun serial() { check(Looper.myLooper() == handler.looper) { "AirPods media requires main serialization" } }
    override fun start(session: AutomationSession, pair: PairAddress, settings: HostSettings) {
        serial(); stop()
        if (revoked) return // a start that lost the race to Stop registers nothing
        this.session = session
        environment.pair = pair
        core.start(session, settings)
        unregisterIfRevoked()
    }
    override fun updateSettings(settings: HostSettings) { serial(); if (revoked) return; contextChanges.incrementAndGet(); core.configure(settings); unregisterIfRevoked() }
    override fun setUiVisible(visible: Boolean) { serial(); if (revoked) return; contextChanges.incrementAndGet(); core.visible(visible); unregisterIfRevoked() }
    /** A revocation that landed while a call above was registering observers: nothing it
     * registered outlives that call, whether or not the owner's queued stop() follows. */
    private fun unregisterIfRevoked() { if (revoked) stop() }
    override fun onEvent(event: Received<AacpEvent>) {
        serial()
        if (revoked || event.generation != session?.generation) return
        when (val value = event.value) {
            is AacpEvent.Ear -> core.ear(EarState.valueOf(value.sample.normalized.name))
            is AacpEvent.ConversationSetting -> core.conversationSettingObserved(value.enabled, event.atMs)
            is AacpEvent.ConversationActivity -> core.conversationActivity(value.rawStatus, event.atMs)
            // Another host took the audio. The buds are still in the ears: the ear state stays as it is.
            is AacpEvent.AudioMovedToOtherDevice -> core.audioMoved()
            AacpEvent.AudioBackOnThisDevice -> core.audioReturned()
            // Hardware stem defaults must not be duplicated.
            else -> Unit
        }
    }
    override fun onConversationSettingRequested(enabled: Boolean, atMs: Long) {
        serial()
        if (!revoked) core.conversationSettingRequested(enabled, atMs)
    }
    override fun setUserVolume(value: Int): Boolean { serial(); return !revoked && core.manualVolume(value) }
    override fun setUserVolume(value: Int, stillCurrent: () -> Boolean): Boolean {
        serial(); return !revoked && core.manualVolume(value, stillCurrent)
    }
    override fun gestureContext(): Any? {
        serial()
        if (revoked) return null
        return environment.read().singleOrNull { it.permitted && it.routedToPair && !it.callActive }?.target
    }
    override fun gesture(action: AirPodsMediaGesture, expectedTarget: Any): Boolean {
        serial()
        val target = expectedTarget as? MediaTarget ?: return false
        return !revoked && core.gesture(action, target)
    }
    /** Any thread, no handler hop and no wait: Stop holds the start gate here, and main-thread
     * readers take that gate. Observers stay registered until stop() runs on the handler. */
    override fun revoke() { revoked = true; contextChanges.incrementAndGet(); mutableVolume.value = null; mutablePlaying.value = false }
    override fun stop() { serial(); contextChanges.incrementAndGet(); session = null; core.stop(); environment.pair = null; mutableVolume.value = null; mutablePlaying.value = false }
}
