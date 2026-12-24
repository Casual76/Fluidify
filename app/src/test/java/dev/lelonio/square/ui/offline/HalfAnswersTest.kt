// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.offline

import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.data.KeptPagesStore
import dev.lelonio.square.testing.EnginePages
import dev.lelonio.square.testing.GatewayPages
import dev.lelonio.square.testing.MadeUpSpotify
import dev.lelonio.square.testing.OldDownloads
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.testing.StillKeys
import dev.lelonio.square.wear.WearLibrarySource
import dev.pampa.fluidify.wear.protocol.ContextPage
import dev.pampa.fluidify.wear.protocol.logic.songsAfterReading
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A list that arrives with something missing is not a list somebody shortened: on the day of the update from 2.0.1, with
 * its downloads on the phone, and on the wrist. Everything Spotify can leave out, on every road a list comes by, and at
 * the end every song that is still in the list is still a file. And one that was taken out goes, as it always did.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = SquareApplication::class,
    shadows = [SignedInApp::class, EnginePages::class, GatewayPages::class, StillKeys::class])
class HalfAnswersTest {
    private lateinit var phone: PagesPhone
    private lateinit var old: OldDownloads
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    private val trip = "spotify:playlist:trip"
    private val album = "spotify:album:record"
    private val liked = "spotify:user:alba:collection"
    private val lists = mapOf(trip to (1..12).toList(), DownloadStore.LIKED to (14..24).toList())
    private val deleted = CopyOnWriteArrayList<String>()

    @Before fun prepare() {
        File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively()
        File(app.noBackupFilesDir, KeptPagesStore.DIR_NAME).deleteRecursively()
        phone = PagesPhone(app)
        old = OldDownloads(app)
        old.consent(true)
        old.twoPointZero(lists)
        phone.newProcess()
        deleted.clear()
        spotify()
        MadeUpSpotify.removed = { uri -> deleted += uri; old.remove(uri) }
    }
    @After fun clear() = phone.dispose()

    private fun spotify(songs: List<Int> = lists.getValue(trip), hearts: List<Int> = lists.getValue(DownloadStore.LIKED)) = MadeUpSpotify.account("alba").let {
        it.playlists.removeIf { row -> row.uri == trip }
        it.playlists += CatalogPlaylist(trip, "Playlist trip", null, "alba", true)
        it.songs[trip] = songs.map(old::track)
        it.songs[album] = lists.getValue(trip).map(old::track)
        it.songs[it.collection] = hearts.map(old::track)
    }
    private fun firstStart() { phone.signIn("alba"); phone.open(); phone.settle(40); phone.pass(6_000) }
    private fun again() { phone.close(); phone.newProcess(); phone.connect(); phone.open(); phone.settle(40); phone.pass(6_000) }
    private fun songs(owner: String = trip) = app.downloads.owners.value[owner].orEmpty().map { it.takeLast(3).toInt() }
    private fun nothingDeleted(what: String) {
        assertEquals(what, emptyList<String>(), deleted.toList())
        assertTrue(what, songs().containsAll(lists.getValue(trip)) && songs(DownloadStore.LIKED).containsAll(lists.getValue(DownloadStore.LIKED)))
        assertTrue(what, lists.values.flatten().all { old.audio(it).isFile })
    }

    /** What Spotify leaves out, and nobody took out. */
    private val halves: Map<String, () -> Unit> = mapOf(
        "entries with no data" to { MadeUpSpotify.noData = setOf(3, 4, 18, 19, 20).map(old::uri).toSet() },
        "not to be played here" to { MadeUpSpotify.notHere = setOf(3, 4, 18, 19, 20).map(old::uri).toSet() },
        "«that is all» before the count" to { MadeUpSpotify.cutShort = mapOf("songs:$trip" to 4, "songs:collection" to 3) },
        "an empty page, and well" to { MadeUpSpotify.cutShort = mapOf("songs:$trip" to 0, "songs:collection" to 0) },
        "the network goes half way" to {
            MadeUpSpotify.songsAtOnce = 5
            val pages = java.util.concurrent.atomic.AtomicInteger()
            MadeUpSpotify.asked = { if (it.startsWith("songs:") && pages.incrementAndGet() % 2 == 0) throw IOException("half way") }
        },
        "the engine reads four names" to { MadeUpSpotify.mute = setOf("songs:$trip"); MadeUpSpotify.names = 4 },
        "the engine reads none" to { MadeUpSpotify.mute = setOf("songs:$trip"); MadeUpSpotify.names = 0 },
        "a list with nothing in it" to { MadeUpSpotify.account("alba").run { this.songs[trip] = emptyList(); this.songs[collection] = emptyList() } },
    )

    @Test fun onTheFirstStartAfterTheUpdateAndOnTheNext() {
        for ((what, half) in halves) {
            phone.dispose(); prepare(); half()
            firstStart()
            nothingDeleted("$what, first start")
            again()
            nothingDeleted("$what, second start")
        }
    }

    @Test fun openingThePlaylist() {
        for ((what, half) in halves) {
            phone.dispose(); prepare()
            MadeUpSpotify.failing = setOf("songs:$trip", "songs:collection")
            firstStart()
            MadeUpSpotify.failing = emptySet(); half()
            phone.tap(phone.ready!!.playlists.first { it.uri == trip }); phone.settle(20); phone.pass(6_000)
            nothingDeleted("$what, opening it")
        }
    }

    @Test fun whatWasReallyTakenOutGoes() {
        // A podcast and a file in it, one song not to be played here: the list is whole, and it is believed.
        MadeUpSpotify.others = mapOf("songs:$trip" to 2)
        MadeUpSpotify.notHere = setOf(old.uri(5))
        spotify(songs = (2..13).toList(), hearts = (15..24).toList())
        firstStart()
        assertEquals((2..13).toList(), songs())
        assertEquals(setOf(old.uri(1), old.uri(14)), deleted.toSet())
        // And opening it, too.
        spotify(songs = (3..13).toList(), hearts = (15..24).toList())
        phone.tap(phone.ready!!.playlists.first { it.uri == trip }); phone.settle(20); phone.pass(6_000)
        assertEquals((3..13).toList(), songs())
        assertTrue(old.uri(2) in deleted)
    }

    /** One song gone from Spotify for good, an entry with nothing in it, every time: the playlist goes on growing. */
    @Test fun aPlaylistWithADeadEntryIsStillFollowed() {
        MadeUpSpotify.noData = setOf(old.uri(4))
        MadeUpSpotify.mute = setOf("songs:collection")
        spotify(songs = (1..14).toList())
        firstStart()
        assertEquals((1..14).toList(), songs())
        // The engine has all the addresses: the hole has a name, the list is whole, and what is taken out goes.
        spotify(songs = (2..14).toList())
        again()
        assertEquals((2..14).toList(), songs())
        // It has not: nobody goes, and the new one comes.
        EnginePages.addresses = { throw IOException("503") }
        try {
            spotify(songs = (3..15).toList())
            again()
            assertEquals((2..15).toSet(), songs().toSet())
        } finally { EnginePages.addresses = null }
    }

    // ------------------------------------------------------------------------------------------- the wrist

    /** Reads as the watch does, two hundred at a time, and gives what it is left with. */
    private inner class Watch(private val before3: Boolean, private val list: String, var has: List<Int>) {
        private val phoneSide = WearLibrarySource(app, app.accountLocalData, stillEmpty = { has.isEmpty() }, songsIn = { app.spotifyBackend.songsIn(it) })
        private suspend fun page(offset: Int): ContextPage? =
            runCatching { phoneSide.context(app.accountLocalData.captureOnline()!!, list, offset, 200) }.getOrNull()

        /** 2.0.1's `CompleteTrackList.read` and `setTracks`, as they are at its tag; the beta's are the same. */
        fun refresh() = runBlocking {
            val read = mutableListOf<String>()
            var offset = 0
            var total: Int? = null
            var whole = true
            while (true) {
                val page = page(offset) ?: return@runBlocking
                if (page.unavailableReason != null) return@runBlocking
                val count = if (before3) page.total else page.rows!!
                if (count < 0 || count > 2_000 || (total != null && count != total)) return@runBlocking
                total = count
                whole = whole && page.whole
                read += page.tracks.map { it.uri }
                offset += page.tracks.size
                if (offset == total) break
                if (page.tracks.isEmpty() || offset > total) return@runBlocking
            }
            val had = has.map(old::uri)
            has = (if (before3) read else songsAfterReading(had, read, whole)).map { it.takeLast(3).toInt() }
        }
    }

    private fun wrist(before3: Boolean) {
        for (list in listOf(trip, album, liked)) for ((what, half) in halves) {
            phone.dispose(); prepare()
            // Not kept on the phone: the watch's question goes to Spotify.
            File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively(); old.consent(false); phone.newProcess()
            phone.signIn("alba")
            val all = if (list == liked) lists.getValue(DownloadStore.LIKED) else lists.getValue(trip)
            half()
            val watch = Watch(before3, list, all)
            watch.refresh()
            assertTrue("$what, $list: ${watch.has}", watch.has.containsAll(all))
        }
    }
    @Test fun theWatchLosesNothing() = wrist(before3 = false)
    @Test fun norDoesOneOfBefore() = wrist(before3 = true)

    @Test fun theWatchFollowsItsPlaylists() {
        File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively(); old.consent(false); phone.newProcess()
        phone.signIn("alba")
        for (before3 in listOf(false, true)) {
            MadeUpSpotify.noData = emptySet()
            // Just kept, and an album: the engine cannot say they are all, and there is nothing to lose.
            val record = Watch(before3, album, emptyList())
            MadeUpSpotify.names = 4
            record.refresh()
            MadeUpSpotify.names = Int.MAX_VALUE
            assertEquals("every address, the names that were not read too", lists.getValue(trip), record.has)
            // A podcast in it, one taken out and one put in.
            MadeUpSpotify.others = mapOf("songs:$trip" to 1)
            spotify(songs = (2..13).toList())
            val watch = Watch(before3, trip, (1..12).toList())
            watch.refresh()
            assertEquals((2..13).toList(), watch.has)
            // An entry that is dead for good, and an engine that will not say which: a new watch still gets the new one.
            MadeUpSpotify.noData = setOf(old.uri(4))
            EnginePages.addresses = { throw IOException("503") }
            try {
                spotify(songs = (3..14).toList())
                watch.refresh()
                assertEquals(if (before3) (2..13).toSet() else (2..14).toSet(), watch.has.toSet())
                val justKept = Watch(before3, trip, emptyList())
                justKept.refresh()
                assertEquals("and it can be kept from nothing", ((3..14).toList() - 4), justKept.has)
            } finally { EnginePages.addresses = null }
        }
    }

    /** The phone keeps it too, with a list 2.0.1 had cut short: that is not the word of Spotify, for the watch. */
    @Test fun aShortListOnThePhoneDoesNotShortenTheWatch() {
        File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively(); old.consent(false)
        old.twoPointZero(mapOf(trip to (1..4).toList())); phone.newProcess()
        phone.signIn("alba")
        runBlocking { app.downloads.ready() }
        for (before3 in listOf(false, true)) {
            val watch = Watch(before3, trip, (1..12).toList())
            watch.refresh()
            assertTrue("${watch.has}", watch.has.containsAll((1..12).toList()))
        }
    }

    /** A screen is given what can be read, and the number it had before. */
    @Test fun openingACollectionFromTheWristIsAsItWas() = runBlocking {
        File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively(); old.consent(false); phone.newProcess()
        phone.signIn("alba")
        MadeUpSpotify.noData = setOf(old.uri(4))
        val library = WearLibrarySource(app, app.accountLocalData)
        for (list in listOf(trip, album)) {
            val page = library.context(app.accountLocalData.captureOnline()!!, list, 0, 100)
            val shown = if (list == trip) (1..12) - 4 else (1..12).toList()
            assertEquals(shown.map(old::uri), page.tracks.map { it.uri })
            assertEquals(shown.size, page.total)
            assertTrue(page.tracks.all { it.title.isNotEmpty() } && page.unavailableReason == null)
        }
    }
}
