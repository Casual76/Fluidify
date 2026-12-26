// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One reading at a time for each name, for whoever asks. A car asks again for a shelf that is still being read, and
 * every time was another round of questions to Spotify, each behind the one before.
 *
 * On the thread of [scope] alone, as everything that asks.
 */
internal class SharedReadings<T>(
    private val scope: CoroutineScope,
    /**
     * For how long an answer is good for whoever asks right after it. The flag is whether somebody had to go without:
     * they are about to ask again.
     */
    private val goodForMs: (answer: Result<T>, late: Boolean) -> Long,
    private val clock: () -> Long = android.os.SystemClock::elapsedRealtime,
) {
    private class Reading<T> {
        lateinit var answer: Deferred<Result<T>>
        var late: ((Result<T>) -> Unit)? = null
        /** Until when somebody who has just gone without speaks for whoever would wait no longer than they did. */
        var gaveUpUntil = 0L
        var gaveUpAfterMs = 0L
    }

    private val going = mutableMapOf<String, Reading<T>>()
    private val kept = mutableMapOf<String, Pair<Long, Result<T>>>()

    /**
     * What [read] gives, or null when it is not there within [limitMs]. The reading is not given up for that: [late]
     * is told once when it ends, however many had to go without. Nor is it waited for all over again by the same question
     * asked right after: a car's search is two of them, one behind the other, and its ten seconds are for both.
     */
    suspend fun read(name: String, limitMs: Long, late: (Result<T>) -> Unit = {}, read: suspend () -> T): Result<T>? {
        kept.entries.removeAll { clock() >= it.value.first }
        kept[name]?.let { return it.second }
        val reading = going[name] ?: begin(name, read)
        if (clock() < reading.gaveUpUntil && limitMs <= reading.gaveUpAfterMs) return null
        withTimeoutOrNull(limitMs) { reading.answer.await() }?.let { return it }
        // It came in the very moment the time was up.
        if (reading.answer.isCompleted) return reading.answer.await()
        reading.late = late
        reading.gaveUpUntil = clock() + SAME_QUESTION_MS
        reading.gaveUpAfterMs = limitMs
        return null
    }

    /** Whatever was kept under [name] is old: there is something new to read. */
    fun forget(name: String) { kept -= name }

    private fun begin(name: String, read: suspend () -> T): Reading<T> {
        val reading = Reading<T>()
        reading.answer = scope.async(start = CoroutineStart.LAZY) {
            val answer = runCatching { read() }
            going -= name
            val missed = reading.late
            val good = goodForMs(answer, missed != null)
            if (good > 0) kept[name] = clock() + good to answer
            missed?.invoke(answer)
            answer
        }
        going[name] = reading
        return reading
    }

    private companion object { const val SAME_QUESTION_MS = 2_000L }
}
