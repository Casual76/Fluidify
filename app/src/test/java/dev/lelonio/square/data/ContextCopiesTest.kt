// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import android.app.Application
import dev.lelonio.square.ui.navigation.PlaylistContextCaches
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The copies of the playlists seen before, when they are all there is. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ContextCopiesTest {
    private val context = accountDataTestContext()
    private val account = AccountLocalDataFixture()
    private val caches = PlaylistContextCaches(context)
    private val list = "spotify:playlist:one"
    private val songs = listOf(CatalogTrack("spotify:track:a", "Notturno", "Aurora Viola"))
    private fun files(access: AccountLocalDataCoordinator.Access) =
        File(context.cacheDir, "playlist-authorities/${access.binding.lineage}/contexts").listFiles().orEmpty()

    /** Past its week a copy is not trusted to be the playlist, and is still worth more than an empty page. */
    @Test fun anOldCopyIsReadOnlyWhenThereIsNobodyToAsk() = runTest {
        val access = account.connect()
        caches.disk(access).write(list, songs, null)
        val file = files(access).single()
        file.writeText(file.readText().replace(Regex("\"savedAt\":\\d+"), "\"savedAt\":1000"))
        assertNull(caches.read(list, access))
        assertEquals(songs, caches.read(list, access, howeverOld = true)?.tracks)
    }

    /** A disk with no room, or the app killed while it wrote: the copy of before is still whole. */
    @Test fun aWriteThatFailsLeavesTheCopyOfBefore() = runTest {
        val access = account.connect()
        caches.disk(access).write(list, songs, null)
        val file = files(access).single()
        File(file.path + ".tmp").also { it.mkdirs() }.resolve("full").writeText("x")
        caches.disk(access).write(list, songs + songs, null)
        caches.disk(access).edit(list, account.accounts, access) { it + songs }
        assertEquals(songs, caches.read(list, access)?.tracks)
    }

    /**
     * Written over in its place, a copy that was read in that moment was half a copy, and half a copy is thrown away:
     * a heart put in Liked Songs with the list just being read lost the whole of it (`HeartTest`, once in a while).
     */
    @Test fun aCopyReadWhileItIsWrittenIsNotThrownAway() = runTest {
        val access = account.connect()
        val many = List(3_000) { CatalogTrack("spotify:track:$it", "Song $it", "Artist") }
        caches.disk(access).write(list, many, null)
        val writing = kotlin.concurrent.thread {
            kotlinx.coroutines.runBlocking { repeat(40) { round -> caches.disk(access).edit(list, account.accounts, access) { it.drop(1) + it.first().copy(name = "$round") } } }
        }
        var reads = 0
        while (writing.isAlive) { assertEquals("read ${reads++}", many.size, caches.read(list, access)?.tracks?.size) }
        assertTrue("$reads reads", reads > 3)
    }

    @Test fun signingOutLeavesNoCopyOfAnyAuthority() = runTest {
        val a = account.connect("a").also { caches.disk(it).write(list, songs, null) }
        val again = account.connect("a").also { caches.disk(it).write(list, songs, null) }
        assertTrue(files(a).isNotEmpty() && files(again).isNotEmpty())
        caches.forget()
        assertFalse(File(context.cacheDir, "playlist-authorities").exists())
    }
}
