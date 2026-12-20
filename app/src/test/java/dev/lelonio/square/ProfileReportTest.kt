// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileReportTest {
    /**
     * Nothing here ever answers about the profile, as in every test that starts the application.
     * Each start used to keep a thread of Dispatchers.IO for good: past 64 of them nobody could
     * read a file any more, and four tests failed only in the whole suite.
     */
    @Test fun waitingForTheProfileHoldsNoThread() {
        val scope = CoroutineScope(SupervisorJob())
        try {
            repeat(200) { reportProfileStatus(scope) }
            // A latch and not withTimeout: giving up needs a free thread of the same dispatcher.
            val reached = CountDownLatch(1)
            scope.launch(Dispatchers.IO) { reached.countDown() }
            assertTrue("no thread left on Dispatchers.IO", reached.await(10, TimeUnit.SECONDS))
        } finally {
            scope.cancel()
        }
    }
}
