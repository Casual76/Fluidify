package dev.lelonio.square.ui.airpods.host

import dev.lelonio.square.ui.airpods.uiFixture
import kotlinx.coroutines.test.advanceTimeBy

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
    @Test fun fortyVolumeStepsDoNotRequestFortyBluetoothReads() = runTest {
        val volume = MutableStateFlow<dev.lelonio.square.airpods.runtime.automation.MediaVolume?>(null)
        val bluetooth = MutableStateFlow(false)
        val reads = mutableListOf<Boolean>()
        val job = launch {
            observeAirPodsScreen(listOf(bluetooth, volume.volumeAvailable())) { reads += volume.value != null }
        }
        runCurrent()
        repeat(40) {
            volume.value = dev.lelonio.square.airpods.runtime.automation.MediaVolume(it, 100)
            runCurrent()
        }
        assertEquals(listOf(false, true), reads)
        bluetooth.value = true
        runCurrent()
        volume.value = null
        runCurrent()
        assertEquals(listOf(false, true, true, false), reads)
        job.cancelAndJoin()
        assertEquals(0, volume.subscriptionCount.value)
    }

    @Test fun batteryDeadlinesSurviveVolumeChangesAndFollowTheNextComponent() = runTest {
        val initial = uiFixture()
        val ear = initial.domain.batteries.getValue(4)
        val states = MutableStateFlow(initial.copy(domain = initial.domain.copy(batteries = mapOf(
            4 to ear, 8 to ear.copy(atMs = 1_500), 2 to ear.copy(atMs = 500, generation = 6),
        ))))
        var alarms = 0
        val refreshed = mutableListOf<Long>()
        val job = launch {
            observeBatteryExpiry(states, { alarms++; testScheduler.currentTime + 1_001L }) {
                val now = testScheduler.currentTime + 1_001L
                refreshed += now
                states.value = states.value.copy(nowMs = now)
            }
        }
        runCurrent()
        repeat(40) {
            states.value = states.value.copy(localVolumePercent = it)
            runCurrent()
        }
        assertEquals(1, alarms)
        advanceTimeBy(299_999)
        runCurrent()
        assertEquals(listOf(301_000L), refreshed)
        advanceTimeBy(500)
        runCurrent()
        assertEquals(listOf(301_000L, 301_500L), refreshed)
        assertEquals(2, alarms)
        job.cancelAndJoin()
    }

    @Test fun anExpiredReadingOnResumeIsRefreshedAndANewGenerationCancelsTheAlarm() = runTest {
        val states = MutableStateFlow(uiFixture())
        var calls = 0
        val job = launch {
            observeBatteryExpiry(states, { 400_000L + testScheduler.currentTime }) { calls++ }
        }
        runCurrent()
        assertEquals(1, calls)
        val domain = states.value.domain
        states.value = states.value.copy(domain = domain.copy(batteries =
            mapOf(4 to domain.batteries.getValue(4).copy(atMs = 400_000))))
        runCurrent()
        states.value = states.value.copy(domain = domain.copy(generation = 8))
        runCurrent()
        advanceTimeBy(300_001)
        assertEquals(1, calls)
        job.cancelAndJoin()
    }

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
