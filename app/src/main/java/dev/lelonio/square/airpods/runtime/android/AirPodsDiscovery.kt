// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.android

import dev.lelonio.square.airpods.runtime.storage.*

/** Only SDP and prior live verification can identify an automatic candidate. */
class ConnectedAudio(val pair: PairAddress, val hasAacp: Boolean)

internal fun automaticPair(data: AirPodsRuntimeData, connected: List<ConnectedAudio>): PairAddress? {
    if (data.start.suppressUntilExplicitResume) return null
    val selected = data.selectedPair
    if (selected != null && !data.start.enabled) return null // unfinished manual setup
    val available = connected.filter { audio ->
        audio.pair !in data.excludedFromDiscovery && data.pendingCleanup.none { it.address == audio.pair }
    }
    val verified = available.filter { data.pairs[it.pair]?.verification != null }
    if (verified.isNotEmpty())
        return verified.firstOrNull { it.pair == selected }?.pair ?: verified.singleOrNull()?.pair
    return available.singleOrNull { it.hasAacp }?.pair
}
