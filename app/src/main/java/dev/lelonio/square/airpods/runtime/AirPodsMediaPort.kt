// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime

import dev.lelonio.square.airpods.AacpEvent
import dev.lelonio.square.airpods.Received
import dev.lelonio.square.airpods.runtime.automation.AutomationSession
import dev.lelonio.square.airpods.runtime.automation.MediaVolume
import dev.lelonio.square.airpods.runtime.storage.HostSettings
import dev.lelonio.square.airpods.runtime.storage.PairAddress
import java.io.Closeable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Process-local bridge. One Android media arbiter handles local and external sessions.
 * The service owns lifetime and validated RX order. Implementations own callback/tick scopes,
 * attribution and execution-time revalidation. No method acknowledges a hardware/media effect.
 */
interface AirPodsMediaPort : Closeable {
    /** Current phone STREAM_MUSIC observation during admitted lifetime, even without media.
     * Null means unavailable/stopped, never a guessed level or hardware acknowledgement.
     */
    val volume: StateFlow<MediaVolume?>
    /** Whether the player this port would act on is playing on the pair. A port that cannot
     * tell stays true: nothing may be switched off on a missing observation. */
    val playing: StateFlow<Boolean> get() = ALWAYS_PLAYING
    /** How many times paused music was started again on the pair. The next track is not one. */
    val resumes: StateFlow<Long> get() = NEVER_RESUMED
    fun start(session: AutomationSession, pair: PairAddress, settings: HostSettings)
    fun updateSettings(settings: HostSettings)
    fun setUiVisible(visible: Boolean)
    fun onEvent(event: Received<AacpEvent>)
    fun onConversationSettingRequested(enabled: Boolean, atMs: Long) {}
    /** Explicit user volume/gesture actions invalidate conflicting automation ownership. */
    fun setUserVolume(value: Int): Boolean
    /** Owner captures its ticket before handler dispatch and rechecks current admission and
     * foreground action here. Implementations must evaluate this guard at actual execution.
     */
    fun setUserVolume(value: Int, stillCurrent: () -> Boolean): Boolean =
        stillCurrent() && setUserVolume(value)
    fun gestureContext(): Any? = null
    /** Any-thread invalidation fence. No I/O or main dispatch in this getter. */
    val gestureContextRevision: Long get() = 0
    /** Execute only for the target the owner just verified through [gestureContext]. */
    fun gesture(action: AirPodsMediaGesture, expectedTarget: Any): Boolean
    /** Immediate source-side revocation, callable from ANY thread. Must not block, wait for the
     * serial domain or call back into the owner. Once it returns no method, including work
     * already queued on the serial domain, may start a platform/media effect, and the port is
     * never restarted: the owner creates a new port per admitted session. Idempotent.
     * stop() still follows on the serial domain to release observers.
     * Default: a port without effects of its own relies on the owner's fences.
     */
    fun revoke() {}
    fun stop()
    override fun close() = stop()
}

private val ALWAYS_PLAYING: StateFlow<Boolean> = MutableStateFlow(true)
private val NEVER_RESUMED: StateFlow<Long> = MutableStateFlow(0L)

enum class AirPodsMediaGesture { TOGGLE_PLAYBACK, NEXT, PREVIOUS, PAUSE, PLAY }

/** Apply before dispatching to main; never apply to the ordered gesture input collector. */
internal fun AacpEvent.isMediaRuntimeEvent(): Boolean =
    this is AacpEvent.Ear || this is AacpEvent.ConversationSetting ||
        this is AacpEvent.ConversationActivity || this is AacpEvent.AudioMovedToOtherDevice ||
        this == AacpEvent.AudioBackOnThisDevice
