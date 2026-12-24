// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.testing

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.SquareApplication
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What [SquareApplication.onCreate] starts in the background ends with the test.
 * Left running, one of its coroutines made the app's preferences while
 * Robolectric was clearing Android's cache of them, and a test of another class
 * failed with a NullPointerException, about one full run in twenty.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [36], application = SquareApplication::class)
class ApplicationEndsTest(@Suppress("unused") private val start: Int) {

    @Test fun nothingOfItsStartIsLeftForTheNextTest() {
        assertEquals("a former start is still at work", 0, left.count { !it.isCompleted })
        val app = ApplicationProvider.getApplicationContext<SquareApplication>()
        left += app.appScope.coroutineContext.job
        assertTrue("onCreate's own work is in this scope", app.appScope.coroutineContext.job.children.count() >= 2)
    }

    @Test fun theEndWaitsForWhatIsAtWork() {
        val app = ApplicationProvider.getApplicationContext<SquareApplication>()
        val started = CountDownLatch(1)
        val over = AtomicBoolean(false)
        app.appScope.launch {
            started.countDown()
            Thread.sleep(150) // a read that can't be interrupted, as the preferences' is
            app.getSharedPreferences("fixture", Context.MODE_PRIVATE).all
            over.set(true)
            delay(60_000)
        }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        assertFalse(over.get())
        app.onTerminate()
        assertTrue(over.get())
        assertTrue(app.appScope.coroutineContext.job.isCompleted)
    }

    /**
     * Left behind, it closed the process (code 10) at the first error in a thread of a test already over. It is put in
     * by the first application of the process and by no other, so it is gone from its end on.
     */
    @Test fun theCrashHandlerEndsWithIt() {
        val app = ApplicationProvider.getApplicationContext<SquareApplication>()
        app.onTerminate()
        val left = Thread.getDefaultUncaughtExceptionHandler()?.javaClass?.simpleName
        assertFalse("still there: $left", left == "FluidCrashHandler")
    }

    companion object {
        private val left = mutableListOf<kotlinx.coroutines.Job>()

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "start {0}")
        fun starts(): List<Array<Any>> = (1..6).map { arrayOf(it) }
    }
}
