// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import java.util.concurrent.CompletableFuture

/** Shares the result of a policy read and orders launcher approval against new reads. */
internal class SoloistBrake(private val elapsed: () -> Long, private val read: () -> Unit) {
    private val lock = Any()
    private var reading: CompletableFuture<Unit>? = null
    private var checkedAt: Long? = null

    fun refresh(force: Boolean = false) {
        var fetch = false
        val flight = synchronized(lock) {
            reading ?: run {
                if (!force && checkedAt?.let { elapsed() - it < REFRESH_MS } == true) return
                CompletableFuture<Unit>().also { reading = it }
                    .also { fetch = true }
            }
        }
        if (!fetch) {
            flight.join()
            return
        }
        try {
            read()
        } finally {
            synchronized(lock) {
                checkedAt = elapsed()
                reading = null
                flight.complete(Unit)
            }
        }
    }

    fun admit(block: () -> Unit) {
        while (true) {
            val flight = synchronized(lock) {
                reading ?: return block()
            }
            flight.join()
        }
    }

    private companion object {
        const val REFRESH_MS = 30 * 60_000L
    }
}
