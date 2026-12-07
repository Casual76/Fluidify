package dev.lelonio.square.playback.soloist

import dev.lelonio.square.data.SpotifyNetworkPolicy
import java.util.concurrent.atomic.AtomicLong
import okhttp3.Call
import okhttp3.Response

/** Network admission for the CDN and brake. Revocation is lock-free; call cancellation runs off the caller. */
internal class SoloistNetwork {
    private val callsLock = Any()
    private val publishLock = Any()
    private val calls = mutableMapOf<Call, Long>()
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

    /**
     * Lock-free logical revocation safe on any thread, including the UI thread.
     * Returns the last generation invalidated by this call so [cancelCalls] only cancels older calls.
     */
    fun revoke(): Long = generation.getAndIncrement()

    /**
     * Cancels in-flight OkHttp calls captured at or before [upToGeneration] without blocking on
     * [Lease.publish] and without touching newer calls started after returning online.
     */
    fun cancelCalls(upToGeneration: Long = generation.get() - 1L) {
        val toCancel = synchronized(callsLock) {
            val victims = calls.entries.filter { it.value <= upToGeneration }.map { it.key }
            victims.forEach { calls.remove(it) }
            victims
        }
        toCancel.forEach { runCatching { it.cancel() } }
    }

    fun cancel() {
        val revoked = revoke()
        cancelCalls(revoked)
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
                calls[call] = ticket
            }
            return try {
                check()
                call.execute().use(block)
            } finally {
                synchronized(callsLock) { calls.remove(call) }
            }
        }
    }
}
