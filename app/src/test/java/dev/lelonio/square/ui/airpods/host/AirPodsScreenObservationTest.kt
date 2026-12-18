package dev.lelonio.square.ui.airpods.host

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AirPodsScreenObservationTest {
    @Test fun oneInitialReadAndOneCatchUpForABurstDuringBluetoothQueries() = runTest {
        val sources = List(7) { MutableStateFlow(0) }
        val reads = mutableListOf<List<Int>>()
        val query = CompletableDeferred<Unit>()
        val job = launch {
            observeAirPodsScreen(sources) {
                reads += sources.map { it.value }
                query.await()
            }
        }
        runCurrent()
        assertEquals(listOf(List(7) { 0 }), reads)
        repeat(30) { i ->
            sources.forEach { it.value = i + 1 }
            runCurrent()
        }
        query.complete(Unit)
        runCurrent()
        assertEquals(listOf(List(7) { 0 }, List(7) { 30 }), reads)
        sources.forEachIndexed { index, source ->
            source.value = 31
            runCurrent()
            assertEquals(3 + index, reads.size)
            assertEquals(sources.map { it.value }, reads.last())
        }
        job.cancelAndJoin()
        sources.forEach { assertEquals(0, it.subscriptionCount.value) }
    }

    @Test fun absentOwnerAndRestartStillRefreshWithOnlyProfileReadiness() = runTest {
        val profile = MutableStateFlow(false)
        val reads = mutableListOf<Boolean>()
        repeat(2) {
            val job = launch { observeAirPodsScreen(listOf(profile)) { reads += profile.value } }
            runCurrent()
            job.cancelAndJoin()
            profile.value = true
            runCurrent()
        }
        assertEquals(listOf(false, true), reads)
    }
}
