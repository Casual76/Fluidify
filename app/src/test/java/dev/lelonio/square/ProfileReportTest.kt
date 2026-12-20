// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square

import androidx.profileinstaller.ProfileVerifier
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileReportTest {
    /** The one answer of the process, which in a test never comes by itself. */
    private val answer = SettableFuture.create<ProfileVerifier.CompilationStatus>()
    private val waiting = Semaphore(0)
    private val watched = object : ListenableFuture<ProfileVerifier.CompilationStatus> by answer {
        override fun addListener(listener: Runnable, executor: Executor) {
            answer.addListener(listener, executor)
            waiting.release()
        }
    }

    /** Frees whoever still waits, blocked or not. */
    @After fun end() { answer.setException(IllegalStateException("end of the test")) }

    /**
     * Each start of the application used to keep a thread of Dispatchers.IO for good: past 64 of them
     * nobody could read a file any more, and four tests failed only in the whole suite.
     */
    @Test fun waitingForTheProfileHoldsNoThread() {
        val scope = CoroutineScope(SupervisorJob())
        try {
            repeat(200) { reportProfileStatus(scope) { watched } }
            // A latch and not withTimeout: giving up needs a free thread of the same dispatcher.
            val reached = CountDownLatch(1)
            scope.launch(Dispatchers.IO) { reached.countDown() }
            assertTrue("no thread left on Dispatchers.IO", reached.await(10, TimeUnit.SECONDS))
        } finally {
            scope.cancel()
        }
    }

    @Test fun whoStopsWaitingDoesNotTakeTheAnswerFromTheOthers() {
        val leaving = CoroutineScope(SupervisorJob())
        val staying = CoroutineScope(SupervisorJob())
        try {
            reportProfileStatus(leaving) { watched }
            reportProfileStatus(staying) { watched }
            assertTrue(waiting.tryAcquire(2, 10, TimeUnit.SECONDS))
            runBlocking { leaving.coroutineContext.job.cancelAndJoin() }
            assertFalse("the answer is cancelled for everybody", answer.isCancelled)
            val others = staying.coroutineContext.job.children.toList()
            assertEquals(1, others.count { it.isActive })
            answer.setException(IllegalStateException("no profile"))
            runBlocking { withTimeout(10_000) { others.joinAll() } }
        } finally {
            leaving.cancel(); staying.cancel()
        }
    }
}
