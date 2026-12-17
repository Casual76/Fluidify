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
    val compatible = available.filter { it.hasAacp }
    // Never guess among several, but the row the user chose is not a guess. It also wins over
    // a verified pair: only the user can leave a selection unverified.
    (verified + compatible).firstOrNull { it.pair == selected }?.let { return it.pair }
    return (verified.ifEmpty { compatible }).singleOrNull()?.pair
}
