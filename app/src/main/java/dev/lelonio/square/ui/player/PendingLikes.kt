// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update

/**
 * The hearts pressed and not answered yet (G2-24).
 *
 * Kept apart from [known], what the account has confirmed: that one is what everything else trusts, the car
 * and the watch included, and a press is not an answer until the account has given one. What the player shows
 * is the two together, so the heart fills under the finger, and empties again if the account does not take it.
 */
internal class PendingLikes(private val known: StateFlow<Set<String>>) {
    private val onTheirWay = MutableStateFlow<Set<String>>(emptySet())

    val shown: Flow<Set<String>> = combine(known, onTheirWay) { confirmed, pending -> confirmed + pending }

    /**
     * Shows [uri] as liked for as long as [write] takes, and after it only if [write] has made it so in
     * [known]. A second press while the first is on its way writes nothing. What [write] throws is thrown.
     */
    suspend fun put(uri: String, write: suspend () -> Unit) {
        if (uri in known.value) return
        var mine = false
        onTheirWay.update { pending -> mine = uri !in pending; pending + uri }
        if (!mine) return
        try {
            write()
        } finally {
            onTheirWay.update { it - uri }
        }
    }
}
