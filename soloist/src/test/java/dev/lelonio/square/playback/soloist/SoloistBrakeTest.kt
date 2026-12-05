package dev.lelonio.square.playback.soloist

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoloistBrakeTest {
    @Test
    fun allLaunchesWaitForTheInFlightReadAndUseItsResult() {
        val reads = AtomicInteger()
        val approvals = AtomicInteger()
        val decided = AtomicInteger()
        val refreshEntered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val ready = CountDownLatch(4)
        val done = CountDownLatch(4)
        var revoked = false
        val brake = SoloistBrake({ 10L }) {
            reads.incrementAndGet()
            refreshEntered.countDown()
            check(release.await(5, SECONDS))
            revoked = true
        }
        val renewal = thread(isDaemon = true) { brake.refresh(force = true) }
        try {
            assertTrue(refreshEntered.await(5, SECONDS))
            repeat(4) { path ->
                thread(isDaemon = true) {
                    ready.countDown()
                    if (path < 3) brake.refresh()
                    brake.admit {
                        if (!revoked) approvals.incrementAndGet()
                        decided.incrementAndGet()
                    }
                    done.countDown()
                }
            }
            assertTrue(ready.await(5, SECONDS))
            assertFalse(done.await(100, java.util.concurrent.TimeUnit.MILLISECONDS))
            assertEquals(0, decided.get())
        } finally {
            release.countDown()
        }
        assertTrue(done.await(5, SECONDS))
        renewal.join(5_000)
        assertEquals(4, decided.get())
        assertEquals(0, approvals.get())
        assertEquals(1, reads.get())
    }

    @Test
    fun unsuccessfulRefreshLeavesTheSavedRevocationInEffect() {
        val digest = "a".repeat(64)
        val home = java.nio.file.Files.createTempDirectory("soloist-brake").toFile()
        try {
            val saved = SoloistPolicyFile(home)
            saved.write(SoloistRemotePolicy(blockedSha256 = setOf(digest)))
            var policy = saved.read()
            val brake = SoloistBrake({ 0L }) {
                SoloistRemotePolicy.parseOrNull("unreadable")?.let { policy = it }
            }
            brake.refresh()
            brake.admit { assertFalse(policy.allows(digest)) }
        } finally {
            home.deleteRecursively()
        }
    }
}
