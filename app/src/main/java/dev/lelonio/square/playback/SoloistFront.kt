// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import dev.lelonio.square.nativecore.NativeBridge
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * Whether Soloist is the session's player now, for the whole process: the
 * player screen (S6) and the watch's snapshot (S5) say which engine plays.
 * Set by [SoloistLink]; outside it so that readers need no Media3 opt-in.
 */
object SoloistFront {
    val active = MutableStateFlow(false)

    /**
     * Soloist plays and its channel is down: no song can be taken out of its
     * queue or moved, until it is back (R-7). Choosing and adding are kept.
     */
    internal fun refusesEdits(): Boolean = active.value &&
        dev.lelonio.square.playback.soloist.Soloist.existing()?.let { it.engine.status.value.reconnecting } == true

    /** [refusesEdits] as it changes, for whoever draws the queue. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    internal val editsRefused: Flow<Boolean> = active.flatMapLatest { front ->
        val status = if (front) dev.lelonio.square.playback.soloist.Soloist.existing()?.engine?.status else null
        status?.map { it.reconnecting } ?: flowOf(false)
    }.distinctUntilChanged()

    /** The settings page needs a reason, never an account or media identifier. */
    @Volatile internal var localReason: dev.lelonio.square.playback.soloist.FallbackReason? = null
}

/**
 * The process-wide switches Soloist sets in librespot's core: keep the song
 * sounding during a handover, no listens from librespot while Soloist plays,
 * librespot's device hidden from the account's lists. They outlive a service
 * and an engine (the native statics are not reset by its shutdown), so a
 * service resets them when it starts and when it ends (review of S4–S5,
 * point 4): a librespot that never reports a listen again is the price of
 * forgetting one.
 */
internal object SoloistProcessFlags {
    interface Switches {
        fun keepSounding(on: Boolean)
        fun soloistOwns(on: Boolean)
        fun connectHidden(on: Boolean)
    }

    @Volatile
    var switches: Switches = object : Switches {
        override fun keepSounding(on: Boolean) = NativeBridge.setKeepSounding(on)
        override fun soloistOwns(on: Boolean) = NativeBridge.setSoloistOwns(on)
        override fun connectHidden(on: Boolean) = NativeBridge.setConnectHidden(on)
    }

    fun reset() {
        SoloistFront.active.value = false
        SoloistFront.localReason = null
        runCatching { switches.soloistOwns(false) }
        runCatching { switches.keepSounding(false) }
        runCatching { switches.connectHidden(false) }
    }
}
