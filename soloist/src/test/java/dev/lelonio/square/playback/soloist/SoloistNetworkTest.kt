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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoloistNetworkTest {
    /** The worker ends before the policy is put back: left running, its callbacks
     * changed it again under the next test. */
    private fun CoroutineScope.finish() {
        val job = coroutineContext[Job]!!
        runBlocking { job.cancelAndJoin() }
    }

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
            revokeRequests = {
                requestsCancelledOnCaller.set(Thread.currentThread() === callerThread)
                1L
            },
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
            scope.finish()
            SpotifyNetworkPolicy.setManual(wasManual)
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
            revokeRequests = { 1L },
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
        // Online to begin with, and not as a change to follow: that would schedule, rightly.
        SpotifyNetworkPolicy.setManual(false)
        val observer = SpotifyNetworkPolicy.observe { controller.onNetworkChanged(it) }
        try {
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
            scope.finish()
            SpotifyNetworkPolicy.setManual(wasManual)
        }
    }

    @Test
    fun offlineToggleMidScheduleImmediatelyCancelsRenewal() {
        val wasManual = SpotifyNetworkPolicy.manual.value
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val events = java.util.Collections.synchronizedList(mutableListOf<String>())
        val cancelledAfterSchedule = CountDownLatch(1)
        val controller = SoloistNetworkController(
            scope = scope,
            ioDispatcher = Dispatchers.IO,
            isOffline = { SpotifyNetworkPolicy.manual.value },
            isWanted = { true },
            revokeRequests = { 1L },
            revokeEngine = { null },
            finishEngineStop = {},
            cancelRenewal = {
                events += "cancel"
                if ("schedule" in events) cancelledAfterSchedule.countDown()
            },
            scheduleRenewal = {
                events += "schedule"
                // Offline arrives during scheduleRenewal(): controller must cancel immediately afterwards.
                SpotifyNetworkPolicy.setManual(true)
            },
        )
        val observer = SpotifyNetworkPolicy.observe { controller.onNetworkChanged(it) }
        try {
            SpotifyNetworkPolicy.setManual(true)
            SpotifyNetworkPolicy.setManual(false)
            assertTrue(cancelledAfterSchedule.await(5, TimeUnit.SECONDS))
            assertEquals("cancel", events.last())
        } finally {
            observer.close()
            scope.finish()
            SpotifyNetworkPolicy.setManual(wasManual)
        }
    }

    @Test
    fun offlineObserverDoesNotBlockWhenRealPublishLockIsHeld() {
        val initial = SoloistSwitch.current
        val wasManual = SpotifyNetworkPolicy.manual.value
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val network = SoloistNetwork()
        val publishEntered = CountDownLatch(1)
        val releasePublish = CountDownLatch(1)
        val callsCancelled = CountDownLatch(1)
        val controller = SoloistNetworkController(
            scope = scope,
            ioDispatcher = Dispatchers.IO,
            isOffline = { SpotifyNetworkPolicy.manual.value },
            isWanted = { true },
            revokeRequests = { network.revoke() },
            cancelNetworkCalls = { upTo ->
                if (upTo != null) network.cancelCalls(upTo) else network.cancelCalls()
                callsCancelled.countDown()
            },
            revokeEngine = { null },
            finishEngineStop = {},
            cancelRenewal = {},
            scheduleRenewal = {},
        )
        val observer = SpotifyNetworkPolicy.observe { controller.onNetworkChanged(it) }
        var publisher: Thread? = null
        try {
            SpotifyNetworkPolicy.setManual(false)
            SoloistSwitch.set(SoloistChoice(wanted = true))
            val lease = network.capture()
            publisher = kotlin.concurrent.thread(isDaemon = true) {
                lease.publish {
                    publishEntered.countDown()
                    check(releasePublish.await(5, TimeUnit.SECONDS))
                }
            }
            assertTrue(publishEntered.await(5, TimeUnit.SECONDS))
            val started = System.nanoTime()
            // Must return immediately even while Lease.publish() holds its real lock!
            SpotifyNetworkPolicy.setManual(true)
            val elapsedMs = (System.nanoTime() - started) / 1_000_000L
            assertTrue("setManual blocked for ${elapsedMs}ms while publish held lock", elapsedMs < 500L)
            assertTrue(runCatching { lease.check() }.isFailure)
            assertTrue(callsCancelled.await(5, TimeUnit.SECONDS))
        } finally {
            releasePublish.countDown()
            publisher?.join(5_000)
            observer.close()
            scope.finish()
            SoloistSwitch.set(initial)
            SpotifyNetworkPolicy.setManual(wasManual)
        }
    }

    @Test
    fun cancelCallsCancelsOldGenerationAndSparesNewerOnlineCall() {
        val initial = SoloistSwitch.current
        val wasManual = SpotifyNetworkPolicy.manual.value
        val network = SoloistNetwork()
        val oldStarted = CountDownLatch(1)
        val newStarted = CountDownLatch(1)
        val release = CountDownLatch(1)
        var oldThread: Thread? = null
        var newThread: Thread? = null
        try {
            SpotifyNetworkPolicy.setManual(false)
            SoloistSwitch.set(SoloistChoice(wanted = true))

            val oldLease = network.capture()
            val oldClient = OkHttpClient.Builder().addInterceptor {
                oldStarted.countDown()
                check(release.await(5, TimeUnit.SECONDS))
                throw IOException("old fixture")
            }.build()
            val oldCall = oldClient.newCall(Request.Builder().url("https://example.invalid/old").build())
            oldThread = kotlin.concurrent.thread(isDaemon = true) {
                runCatching { oldLease.execute(oldCall) { Unit } }
            }
            assertTrue(oldStarted.await(5, TimeUnit.SECONDS))

            // Offline revokes oldLease's generation; then online resumes and starts a newer call.
            val revokedGen = network.revoke()
            val newLease = network.capture()
            val newClient = OkHttpClient.Builder().addInterceptor {
                newStarted.countDown()
                check(release.await(5, TimeUnit.SECONDS))
                throw IOException("new fixture")
            }.build()
            val newCall = newClient.newCall(Request.Builder().url("https://example.invalid/new").build())
            newThread = kotlin.concurrent.thread(isDaemon = true) {
                runCatching { newLease.execute(newCall) { Unit } }
            }
            assertTrue(newStarted.await(5, TimeUnit.SECONDS))

            // Deferred IO cancellation for revokedGen must cancel oldCall and spare newCall.
            network.cancelCalls(revokedGen)
            assertTrue(oldCall.isCanceled())
            assertFalse(newCall.isCanceled())
        } finally {
            release.countDown()
            oldThread?.join(5_000)
            newThread?.join(5_000)
            SoloistSwitch.set(initial)
            SpotifyNetworkPolicy.setManual(wasManual)
        }
    }
}
