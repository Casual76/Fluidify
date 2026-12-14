package dev.lelonio.square.testing

import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.SquareApplication
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * One real [SquareApplication] per run, many runs in the same JVM, as in a full
 * `:app:testDebugUnitTest`. Every start creates the app's file observers
 * (LocalSpotifyAuthority.forContext); none of them may keep a kernel inotify
 * instance open, or a full run walks into fs.inotify.max_user_instances. See
 * docs/piano-4.0/correzioni/INOTIFY.md.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [36], application = SquareApplication::class)
class InotifyInstancesTest(@Suppress("unused") private val start: Int) {

    @Test fun aRealApplicationStartLeavesNoInotifyInstanceBehind() {
        assumeTrue("inotify is counted through /proc (Linux only)", PROC_FD.isDirectory)
        val app = ApplicationProvider.getApplicationContext<SquareApplication>()
        app.accountLocalData // the authority and its observers, if onCreate has not made them yet
        val open = openInotifyInstances()
        val first = baseline ?: open.also { baseline = it }
        assertEquals("inotify instances held by the process after start $start", first, open)
    }

    companion object {
        private const val STARTS = 12
        private val PROC_FD = File("/proc/self/fd")

        /** Counted at the first start; lives as long as the sandbox, like the leaked observers. */
        private var baseline: Int? = null

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "start {0}")
        fun starts(): List<Array<Any>> = (1..STARTS).map { arrayOf(it) }

        fun openInotifyInstances(): Int = PROC_FD.listFiles().orEmpty().count { fd ->
            runCatching { Files.readSymbolicLink(fd.toPath()).toString() == "anon_inode:inotify" }
                .getOrDefault(false)
        }
    }
}
