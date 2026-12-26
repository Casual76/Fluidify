// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.testing

import dev.lelonio.square.data.Gateway
import dev.lelonio.square.data.GatewayPage
import dev.lelonio.square.data.PathfinderKeys
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/** The account's own list of Liked Songs, page by page, as a test says it is; no network. */
@Implements(Gateway::class)
internal class SavedSongs {
    @Implementation suspend fun savedTracks(offset: Int): GatewayPage? = read(offset)

    companion object {
        var read: suspend (Int) -> GatewayPage? = { null }
    }
}

/** The addresses the gateway is asked at, never looked for anywhere; a test may have them take their time. */
@Implements(PathfinderKeys::class)
internal class StillKeys {
    @Implementation suspend fun refresh() {
        waiting.incrementAndGet()
        try { reading.await() } finally { waiting.decrementAndGet() }
    }

    companion object {
        @Volatile var reading = CompletableDeferred(Unit)
        val waiting = AtomicInteger()
    }
}
