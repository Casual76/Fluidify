package dev.lelonio.square.playback.soloist

import dev.lelonio.square.data.SpotifyNetworkPolicy
import java.util.concurrent.atomic.AtomicLong
import okhttp3.Call
import okhttp3.Response

/** Network admission for the CDN and brake. Revocation is lock-free; call cancellation runs off the caller. */
internal class SoloistNetwork {
    private val callsLock = Any()
    private val publishLock = Any()
    private val calls = mutableSetOf<Call>()
    private val generation = AtomicLong(0L)

    fun allowed(forPolicy: Boolean = false): Boolean {
        val choice = SoloistSwitch.current
        return choice.wanted && (forPolicy || !choice.remoteOff) &&
            runCatching { SpotifyNetworkPolicy.checkAllowed() }.isSuccess
    }

    fun capture(forPolicy: Boolean = false): Lease {
        val ticket = generation.get()
        val permit = SpotifyNetworkPolicy.capture()
        if (!allowed(forPolicy) || ticket != generation.get()) throw SpotifyNetworkPolicy.Offline()
        return Lease(ticket, permit, forPolicy)
    }

    /** Lock-free logical revocation safe on any thread, including the UI thread. */
    fun revoke(): Long = generation.incrementAndGet()

    /** Cancels in-flight OkHttp calls without blocking on [Lease.publish]. */
    fun cancelCalls() {
        val snapshot = synchronized(callsLock) {
            calls.toList().also { calls.clear() }
        }
        snapshot.forEach { runCatching { it.cancel() } }
    }

    fun cancel() {
        revoke()
        cancelCalls()
    }

    inner class Lease(
        private val ticket: Long,
        private val permit: SpotifyNetworkPolicy.Permit,
        private val forPolicy: Boolean,
    ) {
        fun check() {
            permit.check()
            if (ticket != generation.get() || !allowed(forPolicy)) throw SpotifyNetworkPolicy.Offline()
        }

        fun <T> publish(block: () -> T): T = synchronized(publishLock) {
            check()
            block()
        }

        fun <T> execute(call: Call, block: (Response) -> T): T {
            synchronized(callsLock) {
                check()
                calls += call
            }
            return try {
                check()
                call.execute().use(block)
            } finally {
                synchronized(callsLock) { calls -= call }
            }
        }
    }
}
