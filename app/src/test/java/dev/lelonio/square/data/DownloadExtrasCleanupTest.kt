// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import androidx.room.Room
import dev.lelonio.square.download.DownloadExtras
import dev.lelonio.square.download.removeAllDownloads
import dev.lelonio.square.testing.OldDownloads
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class DownloadExtrasCleanupTest {
    private val context = accountDataTestContext()
    private val fixture = AccountLocalDataFixture()
    private val old = OldDownloads(context)
    private val settings = DownloadSettingsStore(context, fixture.accounts)
    private val store = DownloadStore(context, fixture.accounts, settings)
    private val access get() = checkNotNull(fixture.accounts.capture())
    private val queue = PlaybackStore(context)

    init { DownloadExtras.attach(old.root) { true } }

    // Both the old URL-derived name and the file:// address in a saved queue are still in use.
    private fun art(url: String) = File(old.root, "extras/art/${url.hashCode().toUInt().toString(16)}.jpg")
        .apply { parentFile!!.mkdirs(); writeText("cover for $url") }

    private fun canvas(n: Int, video: Boolean): File {
        val url = "https://example.invalid/clip/$n"
        DownloadExtras.rememberCanvas(old.uri(n), """{"url":"$url","isVideo":$video}""")
        if (!video) return art(url)
        val file = File(old.root, "extras/video/${url.hashCode().toUInt().toString(16)}.mp4")
        file.parentFile!!.mkdirs()
        file.writeBytes(ByteArray(16_384))
        return checkNotNull(DownloadExtras.fileOf(url, "video"))
    }

    private fun bytes() = listOf("audio", "meta", "extras").sumOf { kind ->
        File(old.root, kind).walk().filter { it.isFile }.sumOf { it.length() }
    }

    private suspend fun clearAndCheckSize() {
        val before = bytes()
        val expected = checkNotNull(store.removableBytes(access))
        assertEquals("preview must not change files", before, bytes())
        var joined = false
        removeAllDownloads(access, store, settings, stopQueue = {
            assertEquals("before stopping the queue", before, bytes())
            joined = true
        }, deleteAudio = { assertTrue(joined); old.remove(it) })
        assertTrue(joined)
        assertTrue("something freed", before > bytes())
        assertEquals("the number shown in Settings", expected, before - bytes())
    }

    @Test fun historyKeepsEveryAccountsLocalCoverEvenWhenTheQueueHasMovedOn() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, ListeningDatabase::class.java).build()
        try {
            val history = ListeningRepository(context, db)
            val downloads = DownloadStore(context, Dispatchers.IO, ::writeDownloadIndexAtomically,
                fixture.accounts, settings = settings, history = history)
            val saved = listOf(art("one"), art("two"))
            saved.forEachIndexed { index, cover ->
                history.connect(HistoryAccount("account-$index"))
                val track = old.track(1).copy(artworkUrl = cover.toURI().toString())
                history.record(history.session.value.access!!, ListeningEvent("play", track, 1000L, 61000L, 60000L, true))
            }
            history.disconnect()
            val orphan = art("unused")
            fixture.connect("another")
            assertEquals(orphan.length(), checkNotNull(downloads.removableBytes(access)))
            downloads.pruneOrphans(access) { fail("unexpected audio removal") }
            assertFalse(orphan.exists())
            downloads.clearAll(access) { fail("unexpected audio removal") }
            assertTrue(saved.all { it.isFile })

            kotlinx.coroutines.withContext(Dispatchers.IO) {
                db.openHelper.writableDatabase.execSQL("UPDATE listens SET trackJson = '{'")
            }
            val unknown = art("unknown")
            assertEquals(0L, checkNotNull(downloads.removableBytes(access)))
            downloads.clearAll(access) { fail("unexpected audio removal") }
            assertTrue(unknown.isFile && saved.all { it.isFile })
        } finally { db.close() }
    }

    @Test fun savedPagesSearchAndTheWatchKeepTheirFilesAndAnUnreadablePageProtectsAllArt() = runBlocking {
        fixture.connect()
        val page = art("page")
        val search = art("search")
        val watch = art("watch")
        val release = DownloadCoverReferences.sendingToWatch(watch.toURI().toString())
        try {
            val pages = KeptPages(KeptPages.VERSION, access.namespace, emptyList(),
                feed = KeptPages.Feed(tracks = listOf(old.track(1).copy(artworkUrl = page.toURI().toString()))))
            assertTrue(KeptPagesStore(context).write(fixture.accounts, access, pages))
            SearchHistoryStore(context, fixture.accounts).record(access, old.track(2).copy(artworkUrl = search.toURI().toString()))
            val orphan = art("other")
            clearAndCheckSize()
            assertFalse(orphan.exists())
            assertTrue(listOf(page, search, watch).all { it.isFile })
        } finally { release() }
        assertEquals(watch.length(), checkNotNull(store.removableBytes(access)))
        File(context.noBackupFilesDir, "${KeptPagesStore.DIR_NAME}/${access.namespace}.json").writeText("{")
        assertEquals(0L, checkNotNull(store.removableBytes(access)))
        store.clearAll(access) { fail("unexpected audio removal") }
        assertTrue(listOf(page, search, watch).all { it.isFile })
    }

    @Test fun clearUsesBothAccountsAndTheSavedQueueAndKeepsStillCanvases() = runBlocking {
        old.betaLost(mapOf("a" to mapOf("first" to listOf(1, 3)), "b" to mapOf("second" to listOf(2, 3))))
        old.card(1).writeText(old.card(1).readText().replace("image/1", "image/2"))
        val shared = art("https://i.scdn.co/image/2")
        val queued = art("https://example.invalid/queue")
        queue.save(SavedPlayback(listOf(old.track(1).copy(artworkUrl = queued.toURI().toString())), index = 0, positionMs = 0))
        val video = canvas(1, video = true)
        val still = canvas(2, video = false)
        for (n in 1..3) DownloadExtras.rememberLyrics(old.uri(n), "lyrics $n")
        fixture.connect("a")
        assertTrue(store.ready())
        clearAndCheckSize()
        assertFalse(video.exists())
        assertNull(DownloadExtras.lyrics(old.uri(1)))
        assertNull(DownloadExtras.canvas(old.uri(1)))
        assertTrue(shared.isFile && queued.isFile && still.isFile)
        assertEquals("lyrics 3", DownloadExtras.lyrics(old.uri(3)))
        assertTrue(old.audio(2).isFile && old.audio(3).isFile)
        fixture.connect("b")
        clearAndCheckSize()
        assertFalse(shared.exists() || still.exists())
        assertEquals(queued.length(), bytes())
        assertEquals(0L, checkNotNull(store.removableBytes(access)))
        queue.clear()
        clearAndCheckSize() // no songs left, only an orphaned cover
        assertEquals(0L, bytes())
    }

    @Test fun automaticSweepRetainsUnassignedLegacySongsAndOtherAccounts() = runBlocking {
        old.betaWaiting(mapOf("old" to listOf(1)), own = mapOf("b" to mapOf("other" to listOf(2))))
        val pending = canvas(1, video = true)
        val other = canvas(2, video = false)
        val orphan = canvas(4, video = true)
        fixture.connect("a")
        assertTrue(store.ready())
        assertTrue(store.legacy.value.pending)
        store.pruneOrphans(access) { fail("unexpected audio removal") }
        assertTrue(pending.isFile && other.isFile)
        assertTrue(old.audio(1).isFile && old.audio(2).isFile)
        assertFalse(orphan.exists())
    }

    @Test fun unlistedSongProtectsOnlyItsOwnExtrasAndIsRemovedOnlyOnRequest() = runBlocking {
        fixture.connect()
        assertTrue(store.ready())
        old.song(1) // the engine finished, but its result was never committed to the index
        val saved = art("https://i.scdn.co/image/1")
        val clip = canvas(1, video = true)
        DownloadExtras.rememberLyrics(old.uri(1), "kept")
        val unused = art("unused")
        val otherClip = canvas(2, video = false)
        store.pruneOrphans(access) { fail("unexpected audio removal") }
        assertTrue(store.files.value.isEmpty())
        assertEquals(1, store.legacy.value.strays)
        assertTrue(old.audio(1).isFile && saved.isFile && clip.isFile)
        assertEquals("kept", DownloadExtras.lyrics(old.uri(1)))
        assertFalse(unused.exists() || otherClip.exists())
        clearAndCheckSize()
        assertEquals(0L, bytes())
        assertEquals(0, store.legacy.value.strays)
    }

    @Test fun theIndexedCoverSurvivesATornCardWithoutKeepingUnrelatedFiles() = runBlocking {
        fixture.connect()
        val cover = art("from-index")
        val orphan = art("other")
        store.addSingle(access, old.track(1).copy(artworkUrl = "from-index"))
        old.song(1)
        store.onCompleted(access, old.uri(1), DownloadStore.FileRecord(old.id(1), "MP3_160", 6, 160, 1))
        old.card(1).writeText("{")
        val clip = canvas(2, video = true)
        store.pruneOrphans(access) { fail("unexpected audio removal") }
        assertTrue(cover.isFile && old.audio(1).isFile)
        assertFalse(orphan.exists() || clip.exists())
    }

    @Test fun aCompletionAfterTheOwnersAreGoneIsIncludedInTheExplicitClear() = runBlocking {
        fixture.connect()
        store.addSingle(access, old.track(1))
        removeAllDownloads(access, store, settings, stopQueue = {
            old.song(1)
            store.onCompleted(access, old.uri(1), DownloadStore.FileRecord(old.id(1), "MP3_160", 6, 160, 1))
            assertTrue(store.files.value.isEmpty())
        }, deleteAudio = { fail("not an indexed song") })
        assertFalse(old.audio(1).exists() || old.card(1).exists())
    }

    @Test fun aTornCanvasHasNoLinkAndDoesNotBlockOtherCleanup() = runBlocking {
        old.betaLost(mapOf("a" to mapOf("kept" to listOf(1, 2))))
        val lostLink = canvas(1, video = true)
        val damaged = File(old.root, "extras/canvas").listFiles()!!.single()
        damaged.writeText(damaged.readText().dropLast(1))
        val kept = canvas(2, video = true)
        val orphan = canvas(3, video = false)
        fixture.connect("b")
        clearAndCheckSize()
        assertFalse(lostLink.exists() || orphan.exists())
        assertTrue(kept.isFile && old.audio(1).isFile && old.audio(2).isFile)
        assertNotNull(DownloadExtras.canvas(old.uri(2)))
    }

    @Test fun aCanvasReadErrorStopsBeforeTheFirstDeletion() = runBlocking {
        old.betaLost(mapOf("a" to mapOf("kept" to listOf(1))))
        val kept = canvas(1, video = true)
        val blocked = File(old.root, "extras/canvas").listFiles()!!.single()
        assertTrue(blocked.delete() && blocked.mkdir())
        val orphan = canvas(2, video = false)
        fixture.connect("b")
        assertEquals(0L, checkNotNull(store.removableBytes(access)))
        store.clearAll(access) { fail("unexpected audio removal") }
        assertTrue(kept.isFile && orphan.isFile)
    }

    @Test fun anUnreadableIndexHasNoSizeUntilItCanBeRead() = runBlocking {
        fixture.connect()
        assertTrue(old.accounts.mkdirs()) // a directory at the index path cannot be read as a file
        assertNull(store.removableBytes(access))
        assertTrue(old.accounts.delete())
        old.accounts.writeText("{}")
        assertEquals(0L, checkNotNull(store.removableBytes(access)))
    }

    @Test fun reconnectsDoNotSweepAgainButRemovingAnOwnerDoes() = runBlocking {
        old.betaLost(mapOf("a" to mapOf("first" to listOf(1))))
        val kept = art("https://i.scdn.co/image/1")
        fixture.connect("a")
        val space = DownloadExtras.spaceRevision.value
        val covers = DownloadExtras.artRevision.value
        assertEquals(bytes(), checkNotNull(store.removableBytes(access)))
        store.pruneOrphans(access) { fail("unexpected audio removal") }
        assertTrue(kept.isFile)
        assertEquals(space, DownloadExtras.spaceRevision.value)
        assertEquals(covers, DownloadExtras.artRevision.value)
        val later = art("appeared later")
        repeat(3) {
            fixture.connect("a")
            store.pruneOrphans(access) { fail("unexpected audio removal") }
        }
        assertTrue("no second startup sweep", later.isFile)
        assertEquals(space, DownloadExtras.spaceRevision.value)
        store.removeOwner(access, "first")
        store.pruneOrphans(access, old::remove)
        assertFalse(later.exists() || kept.exists())
        assertEquals(space + 1, DownloadExtras.spaceRevision.value)
        assertEquals(covers + 1, DownloadExtras.artRevision.value)
    }

    @Test fun noAutomaticSweepAfterRepairAndNoGuessingWhenTheQueueCannotBeRead() = runBlocking {
        fixture.connect()
        old.song(1)
        old.accounts.writeText("")
        val clip = canvas(1, video = true)
        store.pruneOrphans(access) { fail("unidentified song") }
        assertTrue(clip.isFile && old.audio(1).isFile)
        context.getSharedPreferences("square_playback", 0).edit().putString("state", "{").commit()
        clearAndCheckSize()
        assertTrue("an unreadable source defers cleanup", clip.isFile)
        queue.clear()
        clearAndCheckSize()
        assertFalse(clip.exists())
    }

    @Test fun theArtistCacheIsBoundedSeparatelyAndDoesNotEvictAReferencedArtist() = runBlocking {
        fixture.connect()
        val track = old.track(1).copy(artistUri = "spotify:artist:kept")
        store.addSingle(access, track)
        DownloadExtras.rememberArtist("spotify:artist:kept", "kept")
        repeat(150) { DownloadExtras.rememberArtist("spotify:artist:$it", "page") }
        store.pruneOrphans(access) { fail("unexpected audio removal") }
        assertEquals("kept", DownloadExtras.artist("spotify:artist:kept"))
        assertEquals(129, File(old.root, "extras/artist").listFiles()!!.size)
    }
}
