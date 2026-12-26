// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a car asks for: read once however many times it is asked, and answered in time whether it is there or not. */
@OptIn(ExperimentalCoroutinesApi::class)
class SharedReadingsTest {
    private fun TestScope.readings(goodForMs: (Result<String>, Boolean) -> Long = { _, _ -> 0L }) =
        SharedReadings(this, goodForMs, clock = { testScheduler.currentTime })

    @Test fun whoeverAsksMeanwhileWaitsForTheSameReading() = runTest {
        val readings = readings()
        val spotify = CompletableDeferred<String>()
        var reads = 0
        val asked = List(3) { async { readings.read("playlists", 8_000) { reads++; spotify.await() } } }
        val other = async { readings.read("another", 8_000) { "at once" } }
        runCurrent()
        assertEquals("one shelf does not hold up another", "at once", other.await()?.getOrNull())
        spotify.complete("list")
        assertEquals(List(3) { "list" }, asked.awaitAll().map { it?.getOrNull() })
        assertEquals(1, reads)
        readings.read("playlists", 8_000) { reads++; "again" }
        assertEquals("and the next time it is read anew", 2, reads)
    }

    @Test fun theAnswerIsInTimeAndTheReadingGoesOn() = runTest {
        val readings = readings { answer, late -> if (late && answer.isSuccess) 30_000L else 0L }
        val spotify = CompletableDeferred<String>()
        var reads = 0
        val late = mutableListOf<String?>()
        suspend fun ask() = readings.read("playlists", 8_000, late = { late += it.getOrNull() }) { reads++; spotify.await() }
        val asked = List(2) { async { ask() } }
        assertEquals(listOf(null, null), asked.awaitAll())
        assertEquals(8_000L, testScheduler.currentTime)
        spotify.complete("list"); runCurrent()
        assertEquals("told once", listOf<String?>("list"), late)
        assertEquals("list", ask()?.getOrNull())
        assertEquals("handed over, and not read again", 1, reads)
        testScheduler.advanceTimeBy(30_001)
        ask()
        assertEquals("but not for ever", 2, reads)
    }

    /** A car's search: how many results there are, and right after which. The time is one for the two of them. */
    @Test fun whoAsksRightAfterDoesNotWaitAllOverAgain() = runTest {
        val readings = readings()
        val spotify = CompletableDeferred<String>()
        suspend fun ask(limitMs: Long = 8_000) = readings.read("search", limitMs) { spotify.await() }
        assertNull(ask())
        assertNull(ask())
        assertEquals("both", 8_000L, testScheduler.currentTime)
        assertNull("who can wait longer does", ask(10_000))
        assertEquals(18_000L, testScheduler.currentTime)
        testScheduler.advanceTimeBy(2_001)
        val later = async { ask() }
        runCurrent()
        spotify.complete("found")
        assertEquals("and so does who asks again on their own", "found", later.await()?.getOrNull())
    }

    @Test fun aReadingThatFailsIsAnAnswerToo() = runTest {
        val readings = readings { _, _ -> 2_000L }
        var reads = 0
        repeat(2) {
            val answer = readings.read("search", 8_000) { reads++; throw IOException("Synthetic") }
            assertTrue(answer!!.exceptionOrNull() is IOException)
        }
        assertEquals(1, reads)
        readings.forget("search")
        assertNull(readings.read("search", 8_000) { reads++; "found" }!!.exceptionOrNull())
        assertEquals(2, reads)
    }
}
