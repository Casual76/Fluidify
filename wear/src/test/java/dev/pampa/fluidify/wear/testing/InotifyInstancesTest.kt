package dev.pampa.fluidify.wear.testing

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import dev.pampa.fluidify.wear.downloads.WatchDownloadAuthority
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Each watch test gets its own app folders, so [WatchDownloadAuthority.forContext]
 * makes a new authority with its own file observers every time. None of them may
 * keep a kernel inotify instance open, or a full `:wear:testDebugUnitTest` walks
 * into fs.inotify.max_user_instances. See docs/piano-4.0/correzioni/INOTIFY.md.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class InotifyInstancesTest {

    @Test fun manyWatchAuthoritiesLeaveNoInotifyInstanceBehind() {
        assumeTrue("inotify is counted through /proc (Linux only)", PROC_FD.isDirectory)
        val base = ApplicationProvider.getApplicationContext<Context>()
        val before = openInotifyInstances()
        repeat(AUTHORITIES) { n ->
            val dir = Files.createTempDirectory(base.cacheDir.toPath(), "inotify-$n-").toFile()
            // The credential folder exists, so every level of the watch is in place.
            File(dir, "files/librespot/reusable").mkdirs()
            WatchDownloadAuthority.forContext(object : ContextWrapper(base) {
                override fun getApplicationContext(): Context = this
                override fun getFilesDir() = File(dir, "files").apply { mkdirs() }
                override fun getNoBackupFilesDir() = File(dir, "private").apply { mkdirs() }
            })
        }
        assertEquals("inotify instances after $AUTHORITIES authorities", before, openInotifyInstances())
    }

    private companion object {
        const val AUTHORITIES = 10
        val PROC_FD = File("/proc/self/fd")

        fun openInotifyInstances(): Int = PROC_FD.listFiles().orEmpty().count { fd ->
            runCatching { Files.readSymbolicLink(fd.toPath()).toString() == "anon_inode:inotify" }
                .getOrDefault(false)
        }
    }
}
