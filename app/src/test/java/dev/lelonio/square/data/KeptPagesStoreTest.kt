// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import android.app.Application
import android.content.Context
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The last Home and Library on the phone: what is in the file, who may have it, and what becomes of a bad one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class KeptPagesStoreTest {
    private val context: Context = accountDataTestContext()
    private val store = KeptPagesStore(context)
    private val account = AccountLocalDataFixture()
    private val dir get() = File(context.noBackupFilesDir, KeptPagesStore.DIR_NAME)
    private fun file(access: AccountLocalDataCoordinator.Access) = File(dir, "${access.namespace}.json")

    /** Its address has the account's name in it. */
    private fun liked(access: AccountLocalDataCoordinator.Access) = "spotify:user:${access.account.id}:collection"

    private fun pages(access: AccountLocalDataCoordinator.Access, name: String = "Mine") = KeptPages(
        version = KeptPages.VERSION, account = access.namespace,
        playlists = listOf(
            KeptPages.row(CatalogPlaylist(liked(access), "Liked Songs", "https://covers.test/liked"), access.account.id),
            KeptPages.row(CatalogPlaylist("spotify:playlist:1", name, "https://covers.test/1", owner = access.account.id, editable = true), access.account.id),
            KeptPages.row(CatalogPlaylist("spotify:playlist:2", "Theirs", null, owner = "a-friend"), access.account.id),
            KeptPages.row(CatalogPlaylist("spotify:playlist:3", "Whose?", null), access.account.id)),
        artists = listOf(KeptPages.row(SearchItem("spotify:artist:1", "Aurora Viola", "Artist", null), access.account.id)),
        shelves = listOf(KeptPages.Shelf("Made for you", emptyList())),
        feed = KeptPages.Feed(back = listOf(KeptPages.row(SearchItem(liked(access), "Liked Songs", "", null), access.account.id))),
    )

    @Test fun whatIsWrittenIsReadBackAndSaysWhoseWithoutNamingAnybody() = runTest {
        val access = account.connect("somebody-in-particular")
        assertTrue(store.write(account.accounts, access, pages(access)))
        val read = KeptPagesStore(context).read(access.namespace)!!
        assertEquals(pages(access), read)
        assertNull("albums nobody read are not «none»", read.albums)
        val rows = read.playlists.map { it.toPlaylist(access.account.id) }
        assertEquals(listOf(null, true, null, null), rows.map { it.editable })
        assertEquals(liked(access), rows.first().uri)
        assertEquals(liked(access), read.feed.back.single().toItem(access.account.id).uri)
        assertEquals(listOf(null, true, false, null), rows.map { dev.lelonio.square.ui.playlistOwnedBy(it.owner, access.account.id) })
        // Written again as it was read, it says the same.
        assertEquals(read.playlists, rows.map { KeptPages.row(it, access.account.id) })
        val text = file(access).readText()
        assertFalse(text, "somebody-in-particular" in text || "a-friend" in text)
        assertFalse(text, "synthetic-credential" in text)
    }

    @Test fun anotherAccountReadsNothingEvenFromAFileWithItsName() = runTest {
        val a = account.connect("a")
        assertTrue(store.write(account.accounts, a, pages(a)))
        val b = account.connect("b")
        assertNull(store.read(b.namespace))
        file(a).copyTo(file(b))
        assertNull(store.read(b.namespace))
        assertFalse("and it is thrown away", file(b).exists())
    }

    @Test fun aBadFileIsThrownAwayAndTheNextOneTakesItsPlace() = runTest {
        val access = account.connect()
        val good = run { store.write(account.accounts, access, pages(access)); file(access).readText() }
        val bad = listOf("", "{", good.dropLast(good.length / 2), "[]", "null", "\u0000\u0001\u0002",
            good.replace("\"version\":${KeptPages.VERSION}", "\"version\":0"),
            good.replace("\"version\":${KeptPages.VERSION}", "\"version\":${KeptPages.VERSION + 1}"),
            good.replace("\"playlists\":[", "\"playlists\":[7,"),
            "[".repeat(200_000))
        for (text in bad) {
            file(access).writeText(text)
            assertNull(text.take(40), store.read(access.namespace))
            assertFalse(file(access).exists())
        }
        assertTrue(store.write(account.accounts, access, pages(access)))
        assertEquals(pages(access), store.read(access.namespace))
        // Something this version does not know is not a reason to lose the rest.
        file(access).writeText(good.replaceFirst("{", "{\"later\":1,"))
        assertEquals(pages(access), store.read(access.namespace))
    }

    @Test fun anEnormousFileIsNotEvenOpened() = runTest {
        val access = account.connect()
        dir.mkdirs()
        java.io.RandomAccessFile(file(access), "rw").use { it.setLength(KeptPagesStore.MAX_BYTES + 1) }
        assertNull(store.read(access.namespace))
        assertFalse(file(access).exists())
    }

    /** The app was killed with the new file half written beside the old one. */
    @Test fun aWriteCutHalfWayLeavesTheOneOfBefore() = runTest {
        val access = account.connect()
        store.write(account.accounts, access, pages(access, "Before"))
        File(dir, "${access.namespace}.json.tmp").writeText("{\"version\":1,\"acc")
        assertEquals("Before", KeptPagesStore(context).read(access.namespace)!!.playlists[1].name)
        assertTrue(store.write(account.accounts, access, pages(access, "After")))
        assertEquals("After", store.read(access.namespace)!!.playlists[1].name)
        assertEquals("nothing left beside it", listOf(file(access).name), dir.list()!!.toList())
    }

    /** No room: the writing fails, the app does not, and the pages of before are still there. */
    @Test fun aFullDiskLeavesTheOneOfBefore() = runTest {
        val access = account.connect()
        store.write(account.accounts, access, pages(access, "Before"))
        // What a full disk does to the new file: it cannot be created. A folder in its place refuses it too.
        File(dir, "${access.namespace}.json.tmp").also { it.mkdirs() }.resolve("full").writeText("x")
        assertFalse(store.write(account.accounts, access, pages(access, "After")))
        assertEquals("Before", store.read(access.namespace)!!.playlists[1].name)
        // Nor when there is no folder to be had at all.
        dir.deleteRecursively()
        dir.writeText("a file where the folder goes")
        assertFalse(store.write(account.accounts, access, pages(access, "After")))
        assertNull(store.read(access.namespace))
    }

    /** Signed out, or in as somebody else, while the file was being written: it never takes its place. */
    @Test fun aSlowWriteDoesNotBringBackWhatSigningOutDeleted() = runTest {
        val a = account.connect("a")
        store.write(account.accounts, a, pages(a))
        account.logout()
        store.forget()
        assertFalse(store.write(account.accounts, a, pages(a)))
        account.connect("b")
        assertFalse(store.write(account.accounts, a, pages(a)))
        // The same account in again is another sign-in.
        account.connect("a")
        assertFalse(store.write(account.accounts, a, pages(a)))
        assertEquals(emptyList<String>(), dir.list()!!.toList())
    }

    /** The network going makes another access of the same sign-in: what was being written still counts. */
    @Test fun aWriteBegunBeforeTheNetworkWentIsStillWritten() = runTest {
        val online = account.connect()
        account.nativeReady = false
        val local = account.accounts.capture()!!
        assertFalse(local === online)
        assertTrue(store.write(account.accounts, online, pages(online)))
        assertEquals(pages(local), store.read(local.namespace))
    }

    @Test fun forgettingLeavesOnlyTheAccountThatIsIn() = runTest {
        val a = account.connect("a").also { store.write(account.accounts, it, pages(it)) }
        val b = account.connect("b").also { store.write(account.accounts, it, pages(it)) }
        store.forget(except = b.namespace)
        assertNull(store.read(a.namespace))
        assertEquals(pages(b), store.read(b.namespace))
        store.forget()
        assertNull(store.read(b.namespace))
    }

    /** Eight at once: the file is always one of them, whole. */
    @Test fun writesAndReadsTogetherNeverShowHalfAFile() = runBlocking<Unit> {
        val access = account.connect()
        store.write(account.accounts, access, pages(access, "0"))
        val jobs = (1..8).map { n -> launch(Dispatchers.IO) { repeat(20) { store.write(account.accounts, access, pages(access, "$n")) } } } +
            (1..4).map { launch(Dispatchers.IO) { repeat(60) { checkNotNull(store.read(access.namespace)) } } }
        jobs.forEach { it.join() }
        assertTrue(store.read(access.namespace)!!.playlists[1].name.toInt() in 1..8)
    }
}
