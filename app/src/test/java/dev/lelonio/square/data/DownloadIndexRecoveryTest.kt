// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import dev.lelonio.square.data.DownloadStore.Companion.SINGLES
import dev.lelonio.square.data.DownloadStore.Recovery
import dev.pampa.fluidify.wear.protocol.SpotifyIds
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The actual phone index writer, synthetic files and the URI/id spelling of native/manual_offline_tests. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class DownloadIndexRecoveryTest {
    private val context = accountDataTestContext()
    private val fixture = AccountLocalDataFixture()
    private val access get() = checkNotNull(fixture.accounts.capture())
    private val root = File(context.filesDir, DownloadStore.DIR_NAME).apply { mkdirs() }
    private val index = File(root, "account-index-v1.json")
    private val archive = File(root, "account-index-v1.json.damaged")
    private val key = "00112233445566778899aabbccddeeff"

    private fun open(write: (File, String) -> Unit = ::writeDownloadIndexAtomically) =
        DownloadStore(context, Dispatchers.Unconfined, write, fixture.accounts)

    private fun uri(n: Int) = "spotify:track:" + n.toString().padStart(22, '0')
    private fun id(n: Int) = checkNotNull(SpotifyIds.trackHex(uri(n)))
    private fun track(n: Int) = CatalogTrack(uri(n), "Before $n", "Artist")
    private fun audio(n: Int) = File(root, "audio/00/" + id(n).drop(2))
    private fun card(n: Int) = File(root, "meta/00/" + id(n).drop(2) + ".json")
    private fun record(n: Int) = DownloadStore.FileRecord(id(n), "MP3_160", audio(n).length(), 160, n.toLong())

    private fun song(n: Int) {
        audio(n).apply { parentFile!!.mkdirs(); writeText("song$n") }
        card(n).apply {
            parentFile!!.mkdirs()
            writeText("""{"v":1,"uri":"${uri(n)}","trackId":"${id(n)}","format":"MP3_160","bytes":${audio(n).length()},
                "key":"$key","fileId":"0000000000000000000000000000000000000000","downloadedAt":$n,
                "artists":[{"name":"Artist"}],"name":"Card $n","album":"Album","durationMs":1234}""")
        }
    }

    private suspend fun DownloadStore.keep(vararg songs: Int) {
        setOwner(access, "spotify:playlist:test", songs.map(::track), null)
        for (n in songs) {
            song(n)
            onCompleted(access, uri(n), record(n))
        }
    }

    private fun tear() {
        val text = index.readText()
        val end = text.indexOf("\"assets\":")
        check(end > 0)
        index.writeText(text.take(end))
    }

    private suspend fun DownloadStore.checkSongs(vararg songs: Int) {
        assertTrue(ready())
        reconcile(access)
        pruneOrphans(access) { fail("Unexpected native deletion") }
        val expected = songs.map(::uri).toSet()
        assertEquals(expected, files.value.keys)
        assertEquals(expected, owners.value[SINGLES].orEmpty().toSet())
        assertEquals(expected, tracksForOwner(SINGLES).map { it.uri }.toSet())
        assertTrue(pending().isEmpty())
        val records = Json.parseToJsonElement(nativeBindingJson(access, "player")).jsonObject.getValue("records").jsonObject
        assertEquals(expected, records.keys)
        for (n in songs) {
            assertTrue(read(access) { isDownloaded(uri(n)) }) // admission used by the watch
            assertEquals(id(n), records.getValue(uri(n)).jsonPrimitive.content)
            assertEquals(record(n), files.value[uri(n)])
            assertEquals("Card $n", trackOf(uri(n))?.name)
        }
    }

    @Test fun truncatedAfterTwoAccountsRestoresOnlyTheirOwnSongsEvenWhenOpenedSignedOut() = runBlocking {
        fixture.connect()
        val before = open()
        before.keep(1, 3)
        fixture.connect("account-b")
        before.keep(2, 3)
        song(4) // no account claim
        tear()
        val torn = index.readBytes()
        fixture.logout()
        val store = open()
        assertTrue(store.ready())
        assertTrue(store.files.value.isEmpty())
        assertNull(store.recovery.value)
        assertArrayEquals(torn, archive.listFiles()!!.single().readBytes())
        assertFalse(index.readText().contains(key))
        fixture.connect("account-b")
        store.checkSongs(2, 3)
        val b = checkNotNull(store.recovery.value)
        assertEquals(Recovery.HIDDEN_SONGS, b.kind)
        store.acknowledgeRecovery(b)
        assertNull(store.recovery.value)
        assertFalse(store.isDownloaded(uri(1)))
        assertFalse(store.isDownloaded(uri(4)))
        fixture.connect()
        store.checkSongs(1, 3)
        assertEquals(Recovery.HIDDEN_SONGS, store.recovery.value?.kind)
        assertEquals(listOf(uri(3), uri(1)), store.owners.value[SINGLES])
        open().checkSongs(1, 3)
        for (n in 1..4) assertTrue(audio(n).isFile && card(n).isFile)
    }

    @Test fun emptyOrGarbageNeverGivesFilesToWhoeverIsSignedInAndNewDownloadsWork() = runBlocking {
        fixture.connect()
        for (bad in listOf(byteArrayOf(), "{broken".toByteArray(), byteArrayOf(-1, -2))) {
            song(1)
            val original = card(1).readBytes()
            index.writeBytes(bad)
            val store = open()
            store.checkSongs()
            assertTrue(archive.listFiles()!!.any { it.readBytes().contentEquals(bad) })
            assertFalse(store.unreadable.value)
            assertEquals(Recovery.HIDDEN_SONGS, store.recovery.value?.kind)
            assertNull(store.beginLegacyAssignment(access, again = true))
            assertEquals(1, store.legacy.value.strays)
            assertEquals(5L, store.legacy.value.strayBytes)
            store.acknowledgeRecovery(checkNotNull(store.recovery.value))
            store.addSingle(access, track(2))
            assertEquals(listOf(uri(2)), store.pending())
            song(2)
            store.onCompleted(access, uri(2), record(2))
            val next = open()
            assertTrue(next.ready())
            assertNull(next.recovery.value)
            assertTrue(next.isDownloaded(uri(2)))
            assertFalse(next.isDownloaded(uri(1)))
            // Cancelling a request before the engine replies must leave the unassigned copy alone.
            next.addSingle(access, track(1))
            next.removeSingle(access, uri(1))
            next.pruneOrphans(access) { fail("Deleted before completion") }
            assertEquals("song1", audio(1).readText())
            assertArrayEquals(original, card(1).readBytes())
            assertEquals(1, next.legacy.value.strays)
            // After completion the ordinary last-owner rule applies, even across a restart.
            next.addSingle(access, track(1))
            next.onCompleted(access, uri(1), record(1))
            assertEquals(0, next.legacy.value.strays)
            assertEquals(0L, next.legacy.value.strayBytes)
            next.removeSingle(access, uri(1))
            val again = open()
            again.pruneOrphans(access) { assertEquals(uri(1), it); audio(1).delete(); card(1).delete() }
            assertFalse(audio(1).exists() || card(1).exists())
            assertTrue(again.isDownloaded(uri(2)))
            again.clearAll(access) { assertEquals(uri(2), it); audio(2).delete(); card(2).delete() }
        }
    }

    @Test fun twoThousandHiddenSongsTakeSpaceUntilExplicitlyCleared() = runBlocking {
        fixture.connect()
        val songs = 1..2_000
        songs.forEach(::song)
        val bytes = songs.sumOf { audio(it).length() }
        index.writeText("")
        val store = open()
        store.checkSongs()
        assertEquals(2_000, store.legacy.value.strays)
        assertEquals(bytes, store.legacy.value.strayBytes)
        val again = open()
        again.checkSongs()
        assertEquals(store.legacy.value, again.legacy.value)
        assertTrue(songs.all { audio(it).isFile && card(it).isFile })
        again.clearAll(access) { fail("No song assigned to the account") }
        assertEquals(0, again.legacy.value.strays)
        assertEquals(0L, again.legacy.value.strayBytes)
        assertNull(again.recovery.value)
        assertTrue(songs.none { audio(it).exists() || card(it).exists() })
        assertArrayEquals(byteArrayOf(), archive.listFiles()!!.single().readBytes())
    }

    @Test fun clearingTheHiddenSongsDoesNotClearAnotherAccountsDownloads() = runBlocking {
        fixture.connect()
        open().keep(1)
        song(2)
        song(3)
        tear()
        val store = open()
        store.checkSongs(1)
        assertEquals(2, store.legacy.value.strays)
        store.addSingle(access, track(2))
        audio(2).writeText("a larger replacement")
        store.onCompleted(access, uri(2), record(2))
        assertEquals(1, store.legacy.value.strays)
        assertEquals(5L, store.legacy.value.strayBytes)
        fixture.connect("account-b")
        store.checkSongs()
        store.clearAll(access) { fail("Deleted another account’s download") }
        assertFalse(audio(3).exists() || card(3).exists())
        assertEquals(0, store.legacy.value.strays)
        fixture.connect()
        val again = open()
        assertTrue(again.ready())
        assertEquals(setOf(uri(1), uri(2)), again.files.value.keys)
        for (n in 1..2) assertTrue(audio(n).isFile && card(n).isFile)
        assertEquals(0, again.legacy.value.strays)
    }

    @Test fun anIncompleteRecordOrADamagedCardNeverAuthorisesPlaybackOrCopying() = runBlocking {
        fixture.connect()
        open().keep(1, 2, 3, 4, 5, 6, 7)
        card(2).delete()
        card(3).writeText("{")
        card(4).writeText(card(4).readText().replace(id(4), id(1)))
        card(5).writeText(card(5).readText().replace(key, "short"))
        audio(6).writeText("cut")
        // Even a complete trackId is insufficient without the closing brace of its record.
        index.writeText(index.readText().substringBefore("${id(7)}\"") + id(7) + "\"")
        val store = open()
        store.checkSongs(1)
        assertEquals(Recovery.HIDDEN_SONGS, store.recovery.value?.kind)
        for (n in 1..7) assertTrue(audio(n).isFile)
    }

    @Test fun neitherThePhysicalLedgerNorAnUnpublishedAccountDocumentProvesOwnership() = runBlocking {
        fixture.connect()
        open().keep(1)
        val good = index.readText()
        File(root, index.name + ".tmp").writeText(good)
        index.writeText("""{"assets":""" + good.substringAfter("\"assets\":").dropLast(1) + ",")
        val store = open()
        store.checkSongs()
        fixture.connect("account-b")
        store.checkSongs()
        assertTrue(audio(1).isFile && card(1).isFile)
        assertEquals(Recovery.HIDDEN_SONGS, store.recovery.value?.kind)
    }

    @Test fun revocationDuringPublicationDoesNotHandTheResultToTheNextAccount() = runBlocking {
        fixture.connect()
        open().keep(1)
        tear()
        val store = open { file, text ->
            fixture.logout()
            writeDownloadIndexAtomically(file, text)
        }
        assertTrue(store.ready())
        assertTrue(store.files.value.isEmpty())
        fixture.connect("account-b")
        store.checkSongs()
        assertNull(store.recovery.value)
        fixture.connect()
        store.checkSongs(1)
        assertEquals(Recovery.REBUILT, store.recovery.value?.kind)
    }

    @Test fun unreadableIndexOrCardIsRetriedWithoutArchivingOrPublishing() = runBlocking {
        fixture.connect()
        open().keep(1)
        tear()
        val raw = index.readBytes()
        val sidecar = card(1).readBytes()
        val store = open()
        // Deterministic I/O failures even when running with permission to read every file.
        assertTrue(index.delete() && index.mkdir())
        assertFalse(store.ready())
        assertTrue(index.isDirectory)
        assertTrue(index.delete())
        index.writeBytes(raw)
        assertTrue(card(1).delete() && card(1).mkdir())
        assertFalse(store.ready())
        assertTrue(store.unreadable.value)
        assertTrue(store.files.value.isEmpty())
        assertFalse(archive.exists())
        assertArrayEquals(raw, index.readBytes())
        assertTrue(card(1).delete())
        card(1).writeBytes(sidecar)
        store.checkSongs(1)
        assertFalse(store.unreadable.value)
    }

    @Test fun failedPublicationLeavesTheOriginalInPlaceAndTheSameStoreRetries() = runBlocking {
        fixture.connect()
        open().keep(1)
        tear()
        val raw = index.readBytes()
        var full = true
        val store = open { file, text ->
            if (full) writeDownloadIndexAtomically(file, text) { _, _ -> throw IOException("full") }
            else writeDownloadIndexAtomically(file, text)
        }
        assertFalse(store.ready())
        assertTrue(store.files.value.isEmpty())
        assertNull(store.recovery.value)
        assertArrayEquals(raw, index.readBytes())
        assertArrayEquals(raw, archive.listFiles()!!.single().readBytes())
        full = false
        store.checkSongs(1)
        assertEquals(Recovery.REBUILT, store.recovery.value?.kind)
        assertEquals(1, archive.listFiles()!!.size)
    }

    private class ProcessStopped : Error()

    @Test fun deathOnEitherSideOfPublicationNeverReopensTheUnscopedListOrLosesTheNotice() = runBlocking {
        fixture.connect()
        open().keep(1)
        tear()
        val raw = index.readBytes()
        song(2)
        File(root, "index.json").writeText("""{"version":2,"owners":{"old":["${uri(2)}"]}}""")
        for (published in listOf(false, true)) {
            val dying = open { file, text ->
                if (published) writeDownloadIndexAtomically(file, text)
                else File(root, file.name + ".tmp").writeText(text)
                throw ProcessStopped()
            }
            try { dying.load(); fail("Expected interruption") } catch (_: ProcessStopped) { }
            assertArrayEquals(raw, archive.listFiles()!!.single().readBytes())
            if (!published) assertArrayEquals(raw, index.readBytes())
            assertTrue(dying.files.value.isEmpty())
        }
        val after = open { _, _ -> fail("Repaired twice") }
        after.checkSongs(1)
        assertEquals(Recovery.HIDDEN_SONGS, after.recovery.value?.kind)
        after.acknowledgeRecovery(checkNotNull(after.recovery.value))
        val again = open()
        again.checkSongs(1)
        assertNull(again.recovery.value)
        assertTrue(audio(2).isFile)
        assertArrayEquals(raw, archive.listFiles()!!.single().readBytes())
    }

    @Test fun noDownloadsMeansNoNoticeEvenWhenTheFirstSongIsDownloadedLater() = runBlocking {
        fixture.connect()
        index.writeText("")
        val store = open()
        store.checkSongs()
        assertNull(store.recovery.value)
        assertEquals(0, store.legacy.value.strays)
        assertArrayEquals(byteArrayOf(), archive.listFiles()!!.single().readBytes())
        store.keep(1)
        assertNull(store.recovery.value)
        val later = open()
        assertTrue(later.ready())
        assertTrue(later.isDownloaded(uri(1)))
        assertNull(later.recovery.value)
    }

    @Test fun eachAffectedAccountIsToldOnceEvenAfterASwitchAndRestart() = runBlocking {
        fixture.connect()
        val before = open()
        before.keep(1)
        fixture.connect("account-b")
        before.keep(2)
        tear()
        fixture.connect("unrelated")
        val store = open()
        store.checkSongs()
        assertNull(store.recovery.value)
        fixture.connect()
        val a = checkNotNull(store.recovery.value)
        assertEquals(Recovery.REBUILT, a.kind)
        fixture.connect("account-b")
        val b = checkNotNull(store.recovery.value)
        assertEquals(Recovery.REBUILT, b.kind)
        store.acknowledgeRecovery(a) // a delayed callback cannot consume either notice
        assertEquals(b, store.recovery.value)
        store.acknowledgeRecovery(b)
        assertNull(store.recovery.value)
        val reopened = open()
        reopened.checkSongs(2)
        assertNull(reopened.recovery.value)
        fixture.connect()
        reopened.checkSongs(1)
        assertEquals(a, reopened.recovery.value)
        reopened.acknowledgeRecovery(a)
        val last = open()
        last.checkSongs(1)
        assertNull(last.recovery.value)
        fixture.connect("account-b")
        last.checkSongs(2)
        assertNull(last.recovery.value)
    }

    @Test fun healthyIndexIsByteIdenticalEvenAfterTheStartupSweep() = runBlocking {
        fixture.connect()
        open().keep(1)
        index.writeText("  " + index.readText().replaceFirst("{", """{"unknown":42,""") + "\n")
        val raw = index.readBytes()
        val store = open { _, _ -> fail("Rewrote a healthy document") }
        assertTrue(store.ready())
        store.reconcile(access)
        store.pruneOrphans(access) { fail("Deleted healthy audio") }
        assertArrayEquals(raw, index.readBytes())
        assertFalse(archive.exists())
        assertNull(store.recovery.value)
        assertTrue(store.isDownloaded(uri(1)))
    }
}
