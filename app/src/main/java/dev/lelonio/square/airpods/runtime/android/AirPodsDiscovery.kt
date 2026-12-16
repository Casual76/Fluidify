// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.android

import dev.lelonio.square.airpods.runtime.storage.*

/** Only SDP and prior live verification can identify an automatic candidate. */
class ConnectedAudio(val pair: PairAddress, val hasAacp: Boolean)

internal fun automaticPair(data: AirPodsRuntimeData, connected: List<ConnectedAudio>): PairAddress? {
    if (data.start.blocked) return null
    val selected = data.selectedPair
    val available = connected.filter { audio ->
        audio.pair !in data.excludedFromDiscovery && data.pendingCleanup.none { it.address == audio.pair }
    }
    val verified = available.filter { data.pairs[it.pair]?.verification != null }
    if (verified.isNotEmpty())
        return verified.firstOrNull { it.pair == selected }?.pair ?: verified.singleOrNull()?.pair
    val compatible = available.filter { it.hasAacp }
    // Never guess among several, but the row the user chose is not a guess.
    return compatible.firstOrNull { it.pair == selected }?.pair ?: compatible.singleOrNull()?.pair
}
