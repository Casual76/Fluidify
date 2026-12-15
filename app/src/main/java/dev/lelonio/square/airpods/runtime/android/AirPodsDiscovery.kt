// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.android

import dev.lelonio.square.airpods.runtime.storage.*

/** A name/SDP match is only a reason to try AACP. Only the live identity + basic RX verify it. */
class ConnectedAudio(val pair: PairAddress, name: String?, hasAacp: Boolean) {
    val candidate = hasAacp || name?.let(airPodsName::containsMatchIn) == true
    private companion object {
        val airPodsName = Regex("""(?i)(?<![a-z0-9])air\s*pods(?![a-z])""")
    }
}

internal fun automaticPair(data: AirPodsRuntimeData, connected: List<ConnectedAudio>): PairAddress? {
    if (data.start.suppressUntilExplicitResume) return null
    val selected = data.selectedPair
    if (selected != null && !data.start.enabled) return null // unfinished manual setup
    val eligible = connected.filter {
        (it.candidate || data.pairs[it.pair]?.verification != null) &&
            data.pendingCleanup.none { cleanup -> cleanup.address == it.pair }
    }
    return eligible.firstOrNull { it.pair == selected }?.pair ?: eligible.singleOrNull()?.pair
}

/** Before automatic setup, the first app opening without permission wrote exactly
 * this stop, even on a phone that had never selected or enabled anything. */
internal fun AirPodsRuntimeData.legacyMissingGrant(): Boolean =
    selectedPair == null && pairs.isEmpty() && pendingCleanup.isEmpty() && cancelledCleanup.isEmpty() &&
        start == StartState(suppressUntilExplicitResume = true,
            suppressReason = SuppressReason.REVOKED, consentGeneration = 1)
