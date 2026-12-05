package dev.lelonio.square.playback.soloist

import dev.lelonio.square.data.SpotifyNetworkPolicy
import okhttp3.Call
import okhttp3.Response

/** Network admission for the CDN and brake. Revocation also cancels bodies already being read. */
internal class SoloistNetwork {
    private val lock = Any()
    private val calls = mutableSetOf<Call>()
    private var generation = 0L

    fun allowed(forPolicy: Boolean = false): Boolean {
        val choice = SoloistSwitch.current
        return choice.wanted && (forPolicy || !choice.remoteOff) &&
            runCatching { SpotifyNetworkPolicy.checkAllowed() }.isSuccess
    }

    fun capture(forPolicy: Boolean = false): Lease = synchronized(lock) {
        val permit = SpotifyNetworkPolicy.capture()
        if (!allowed(forPolicy)) throw SpotifyNetworkPolicy.Offline()
        Lease(generation, permit, forPolicy)
    }

    fun cancel() = synchronized(lock) {
        generation++
        calls.forEach(Call::cancel)
        calls.clear()
    }

    inner class Lease(
        private val ticket: Long,
        private val permit: SpotifyNetworkPolicy.Permit,
        private val forPolicy: Boolean,
    ) {
        fun check() = synchronized(lock) {
            permit.check()
            if (ticket != generation || !allowed(forPolicy)) throw SpotifyNetworkPolicy.Offline()
        }

        fun <T> publish(block: () -> T): T = synchronized(lock) {
            check()
            block()
        }

        fun <T> execute(call: Call, block: (Response) -> T): T {
            synchronized(lock) {
                check()
                calls += call
            }
            return try {
                check()
                call.execute().use(block)
            } finally {
                synchronized(lock) { calls -= call }
            }
        }
    }
}
