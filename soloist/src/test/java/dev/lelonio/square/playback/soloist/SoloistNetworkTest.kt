package dev.lelonio.square.playback.soloist

import dev.lelonio.square.data.SpotifyNetworkPolicy
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoloistNetworkTest {
    @Test
    fun offlineAndSwitchOffInvalidateTheOriginalRequest() {
        val network = SoloistNetwork()
        val initial = SoloistSwitch.current
        val wasManual = SpotifyNetworkPolicy.manual.value
        val started = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val observer = SpotifyNetworkPolicy.observe { if (it) network.cancel() }
        try {
            SpotifyNetworkPolicy.setManual(false)
            SoloistSwitch.set(SoloistChoice(wanted = true))
            val lease = network.capture()
            val fakeClient = OkHttpClient.Builder().addInterceptor {
                started.countDown()
                check(finish.await(5, TimeUnit.SECONDS))
                throw IOException("fixture")
            }.build()
            val call = fakeClient.newCall(Request.Builder().url("https://example.invalid").build())
            val thread = kotlin.concurrent.thread(isDaemon = true) { runCatching { lease.execute(call) { Unit } } }
            assertTrue(started.await(5, TimeUnit.SECONDS))
            SpotifyNetworkPolicy.setManual(true)
            assertTrue(call.isCanceled())
            assertTrue(runCatching { network.capture() }.isFailure)
            SpotifyNetworkPolicy.setManual(false)
            assertTrue(runCatching { lease.check() }.isFailure)
            val queued = network.capture()
            SoloistSwitch.set(SoloistChoice())
            network.cancel()
            assertFalse(network.allowed())
            SoloistSwitch.set(SoloistChoice(wanted = true))
            assertTrue(runCatching { queued.check() }.isFailure)
            finish.countDown()
            thread.join(5_000)
            assertFalse(thread.isAlive)
        } finally {
            finish.countDown()
            observer.close()
            SoloistSwitch.set(initial)
            SpotifyNetworkPolicy.setManual(wasManual)
        }
    }

    @Test
    fun offlineObserverReturnsImmediatelyAndStopsInBackgroundWithoutThrowing() {
        val wasManual = SpotifyNetworkPolicy.manual.value
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val callerThread = Thread.currentThread()
        val requestsCancelledOnCaller = AtomicBoolean(false)
        val engineRevokedOnCaller = AtomicBoolean(false)
        val stopStarted = CountDownLatch(1)
        val releaseStop = CountDownLatch(1)
        val cancelRenewalDone = CountDownLatch(1)
        val stopThread = AtomicReference<Thread?>(null)
        val stoppedGen = AtomicReference<Long?>(null)
        val controller = SoloistNetworkController(
            scope = scope,
            ioDispatcher = Dispatchers.IO,
            isOffline = { SpotifyNetworkPolicy.manual.value },
            isWanted = { true },
            cancelRequests = { requestsCancelledOnCaller.set(Thread.currentThread() === callerThread) },
            revokeEngine = {
                engineRevokedOnCaller.set(Thread.currentThread() === callerThread)
                42L
            },
            finishEngineStop = { revoked ->
                stopThread.set(Thread.currentThread())
                stoppedGen.set(revoked)
                stopStarted.countDown()
                check(releaseStop.await(5, TimeUnit.SECONDS))
                throw IllegalStateException("background stop failure")
            },
            cancelRenewal = {
                cancelRenewalDone.countDown()
                throw RuntimeException("workmanager unavailable")
            },
            scheduleRenewal = { error("must not schedule while offline") },
        )
        val observer = SpotifyNetworkPolicy.observe { controller.onNetworkChanged(it) }
        try {
            SpotifyNetworkPolicy.setManual(false)
            // Must return immediately while finishEngineStop is still blocked on releaseStop,
            // and must not propagate any exception to the caller.
            SpotifyNetworkPolicy.setManual(true)
            assertTrue(requestsCancelledOnCaller.get())
            assertTrue(engineRevokedOnCaller.get())
            assertTrue(stopStarted.await(5, TimeUnit.SECONDS))
            assertNotEquals(callerThread, stopThread.get())
            assertEquals(42L, stoppedGen.get())
            releaseStop.countDown()
            assertTrue(cancelRenewalDone.await(5, TimeUnit.SECONDS))
        } finally {
            releaseStop.countDown()
            observer.close()
            SpotifyNetworkPolicy.setManual(wasManual)
            scope.cancel()
        }
    }

    @Test
    fun rapidOfflineOnlineOfflineTogglesRespectCurrentPolicyBeforeScheduling() {
        val wasManual = SpotifyNetworkPolicy.manual.value
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val stopEntered = CountDownLatch(1)
        val releaseStop = CountDownLatch(1)
        val stops = AtomicInteger(0)
        val cancels = AtomicInteger(0)
        val schedules = AtomicInteger(0)
        val scheduledOnce = CountDownLatch(1)
        val secondCancel = CountDownLatch(2)
        val controller = SoloistNetworkController(
            scope = scope,
            ioDispatcher = Dispatchers.IO,
            isOffline = { SpotifyNetworkPolicy.manual.value },
            isWanted = { true },
            cancelRequests = {},
            revokeEngine = { stops.get().toLong() + 1L },
            finishEngineStop = {
                if (stops.incrementAndGet() == 1) {
                    stopEntered.countDown()
                    check(releaseStop.await(5, TimeUnit.SECONDS))
                }
            },
            cancelRenewal = {
                cancels.incrementAndGet()
                secondCancel.countDown()
            },
            scheduleRenewal = {
                schedules.incrementAndGet()
                scheduledOnce.countDown()
            },
        )
        val observer = SpotifyNetworkPolicy.observe { controller.onNetworkChanged(it) }
        try {
            SpotifyNetworkPolicy.setManual(false)
            SpotifyNetworkPolicy.setManual(true)
            assertTrue(stopEntered.await(5, TimeUnit.SECONDS))
            // Rapid online -> offline while first stop is still running: must NOT schedule renewal.
            SpotifyNetworkPolicy.setManual(false)
            SpotifyNetworkPolicy.setManual(true)
            releaseStop.countDown()
            assertTrue(secondCancel.await(5, TimeUnit.SECONDS))
            Thread.sleep(50)
            assertEquals(0, schedules.get())
            assertTrue(cancels.get() >= 2)

            // Returning online cleanly schedules renewal.
            SpotifyNetworkPolicy.setManual(false)
            assertTrue(scheduledOnce.await(5, TimeUnit.SECONDS))
            assertEquals(1, schedules.get())
        } finally {
            releaseStop.countDown()
            observer.close()
            SpotifyNetworkPolicy.setManual(wasManual)
            scope.cancel()
        }
    }
}
