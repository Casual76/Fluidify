// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A real history on the disk, with real damage: Android's own answer to it is to delete the file. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class ListeningHistoryKeeperTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val file get() = context.getDatabasePath(ListeningHistoryKeeper.NAME)
    private val wal get() = File(file.path + "-wal")
    private val song = CatalogTrack("spotify:track:one", "One", "Artist", durationMs = 60_000)
    private val open = mutableListOf<ListeningDatabase>()

    @Before fun clean() {
        context.getSharedPreferences("listening-controls", 0).edit().clear().commit()
        file.parentFile!!.deleteRecursively()
        file.parentFile!!.mkdirs()
    }
    @After fun close() { open.forEach { runCatching { it.close() } } }

    private fun history(keeper: ListeningHistoryKeeper = ListeningHistoryKeeper(context)) =
        ListeningRepository(context, keeper.open().also { open += it }, keeper).apply { connect(HistoryAccount("a")) }
    private fun ListeningRepository.access() = session.value.access!!
    private fun ListeningRepository.plays() = runBlocking { records(access(), 0, Long.MAX_VALUE, limit = 500).records.size }
    private fun ListeningRepository.listen(plays: IntRange) = runBlocking {
        importPage(access(), plays.map { song.copy(uri = "spotify:track:$it", name = "Song $it") to it * 100_000L })
    }
    private fun closeAll() { open.forEach { it.close() }; open.clear() }

    /** A history of [plays] listens, closed: all of it is in the file. */
    private fun written(plays: Int): ByteArray {
        history().listen(1..plays)
        closeAll()
        assertTrue("nothing to damage", file.length() > 4096)
        return file.readBytes()
    }
    private fun damage(from: Long, until: Long) = RandomAccessFile(file, "rw").use {
        it.seek(from)
        it.write(ByteArray((until - from).toInt()) { 0x5A })
    }
    private fun copies() = file.parentFile!!.listFiles().orEmpty()
        .filter { it.name.startsWith(file.name + ".damaged-") && !it.name.endsWith("-wal") && !it.name.endsWith("-shm") }

    @Test fun aBrokenHeaderPutsTheFileAsideAndBeginsAnew() {
        written(20)
        damage(0, 100)
        val broken = file.readBytes()
        val keeper = ListeningHistoryKeeper(context)
        val history = history(keeper)
        assertEquals(0, history.plays())
        assertArrayEquals(broken, copies().single().readBytes())
        assertTrue(history.historySetAside.value)
        history.listen(1..3)
        assertEquals("the new one is a history like any other", 3, history.plays())
        assertFalse(keeper.stuck)
    }

    /** The file opens, and the damage is only found by whoever reads: that reading fails, and the next one goes on. */
    @Test fun aBrokenPageFoundWhileReadingPutsTheFileAside() {
        val whole = written(3_000)
        damage(whole.size / 2 / 4096 * 4096L, whole.size.toLong())
        val broken = file.readBytes()
        val history = history()
        assertThrows(Exception::class.java) { history.plays() }
        val copy = copies().single().readBytes()
        assertEquals(broken.size, copy.size)
        assertArrayEquals("the half that was good", broken.copyOfRange(4096, broken.size / 4), copy.copyOfRange(4096, broken.size / 4))
        assertTrue(history.historySetAside.value)
        assertEquals(0, history.plays())
        history.listen(1..3)
        assertEquals(3, history.plays())
    }

    /** Nothing is left in it, and it is what a first start cut short leaves too: it is a new history. */
    @Test fun anEmptyFileIsANewHistory() {
        file.createNewFile()
        val history = history()
        assertEquals(0, history.plays())
        assertEquals(emptyList<File>(), copies())
        assertFalse(history.historySetAside.value)
    }

    /** SQLite throws away the log of an empty file, and the last listens may be there. */
    @Test fun anEmptiedFileWithItsLogIsPutAside() {
        file.createNewFile()
        wal.writeBytes(ByteArray(5_000) { 7 })
        val history = history()
        assertEquals(0, history.plays())
        val copy = copies().single()
        assertArrayEquals(ByteArray(5_000) { 7 }, File(copy.path + "-wal").readBytes())
        assertTrue(history.historySetAside.value)
    }

    /** SQLite stops at the first broken piece of the log: what is in the file is all there, and nothing is put aside. */
    @Test fun aBrokenLogCostsOnlyWhatWasInIt() {
        written(20)
        history().listen(21..25)
        assertTrue("no log to damage", wal.length() > 0)
        val main = file.readBytes()
        val log = wal.readBytes()
        closeAll()
        file.parentFile!!.listFiles().orEmpty().forEach { it.delete() }
        file.writeBytes(main)
        wal.writeBytes(ByteArray(log.size) { if (it < 32) log[it] else 0x5A })
        val history = history()
        assertEquals(20, history.plays())
        assertEquals(emptyList<File>(), copies())
        assertFalse(history.historySetAside.value)
    }

    /** A disk that damages everything is not filled with copies. Still nothing is deleted, and nobody waits for it. */
    @Test fun afterTwoCopiesTheFileStaysWhereItIs() {
        repeat(2) {
            written(20)
            damage(0, 100)
            history().plays()
            closeAll()
            assertEquals(it + 1, copies().size)
        }
        written(20)
        damage(0, 100)
        val broken = file.readBytes()
        val keeper = ListeningHistoryKeeper(context)
        val history = history(keeper)
        assertThrows(Exception::class.java) { history.plays() }
        assertEquals(2, copies().size)
        assertArrayEquals(broken, file.readBytes())
        assertTrue(keeper.stuck)
        val again = assertThrows(IllegalStateException::class.java) { history.plays() }
        assertEquals("not opened again, with its half second of waiting", "History damaged", again.message)
    }

    /** Asked for by the person: the copies too, and the damaged file, with nothing to wait for. */
    @Test fun deletingTheHistoryLeavesNothingBehindEvenWhenItCannotBeRead() {
        repeat(3) {
            written(20)
            damage(0, 100)
            runCatching { history().plays() }
            closeAll()
        }
        File(copies().first().path + "-wal").writeText("its log goes with it")
        val history = history()
        assertThrows(Exception::class.java) { history.plays() }
        assertTrue(history.keepsDamagedHistory)
        runBlocking { history.deleteAccount(history.access()) }
        assertEquals(emptyList<String>(), file.parentFile!!.list().orEmpty().filter { ".damaged-" in it })
        assertFalse(history.keepsDamagedHistory)
        assertFalse(history.historySetAside.value)
        assertEquals("and it begins again at once", 0, history.plays())
        history.listen(1..3)
        assertEquals(3, history.plays())
    }

    @Test fun deletingAGoodHistoryTakesTheOldCopyAwayToo() {
        written(20)
        damage(0, 100)
        val history = history()
        history.listen(1..3)
        assertEquals(1, copies().size)
        runBlocking { history.deleteAccount(history.access()) }
        assertEquals(0, history.plays())
        assertEquals(emptyList<File>(), copies())
    }

    /** Found damaged by the deletion itself: nobody has been told that other accounts' plays go too. */
    @Test fun aDamageFoundWhileDeletingIsAskedAboutFirst() {
        written(20)
        damage(0, 100)
        val history = history()
        assertFalse(history.keepsDamagedHistory)
        assertThrows(IllegalStateException::class.java) { runBlocking { history.deleteAccount(history.access()) } }
        assertEquals("still there to be asked about", 1, copies().size)
        runBlocking { history.deleteAccount(history.access()) }
        assertEquals(emptyList<File>(), copies())
    }

    /** A copy that will not go: here a folder with something in it, which no delete takes away. */
    @Test fun whatWouldNotGoIsSaid() {
        written(20)
        val stubborn = File(file.path + ".damaged-20260101-000000/inside").apply { parentFile!!.mkdirs(); writeText("x") }
        val history = history()
        assertThrows(IllegalStateException::class.java) { runBlocking { history.deleteAccount(history.access()) } }
        assertTrue(stubborn.isFile)
        assertTrue("it is asked again with the same words", history.keepsDamagedHistory)
        assertEquals("what could go is gone", 0, history.plays())
    }

    /** What is not damage is an error, and the file stays: a history of a later version, and one that cannot be opened. */
    @Test fun whatIsNotDamageMovesNothing() {
        written(20)
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { it.version = 9 }
        val later = file.readBytes()
        assertThrows(Exception::class.java) { history().plays() }
        assertArrayEquals(later, file.readBytes())
        assertEquals(emptyList<File>(), copies())
        closeAll()

        file.parentFile!!.listFiles().orEmpty().forEach { it.delete() }
        File(file, "inside").apply { parentFile!!.mkdirs(); writeText("a folder has no history to open") }
        val keeper = ListeningHistoryKeeper(context)
        assertThrows(Exception::class.java) { history(keeper).plays() }
        assertTrue(File(file, "inside").isFile)
        assertEquals(emptyList<File>(), copies())
        assertFalse(keeper.setAside.value)
    }

    /** Told by the copy itself: also to who opens the page days later. And once. */
    @Test fun itIsSaidOnceAndAlsoAfterARestart() {
        written(20)
        damage(0, 100)
        history().plays()
        closeAll()
        val restarted = ListeningHistoryKeeper(context)
        assertTrue(restarted.setAside.value)
        restarted.said()
        assertFalse(restarted.setAside.value)
        assertFalse(ListeningHistoryKeeper(context).setAside.value)
        assertEquals("the copy stays", 1, copies().size)
    }
}
