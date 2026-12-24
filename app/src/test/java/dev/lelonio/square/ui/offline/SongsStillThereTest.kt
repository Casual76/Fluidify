// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.offline

import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.data.KeptPagesStore
import dev.lelonio.square.data.TrackList
import dev.lelonio.square.data.TrackRow
import dev.lelonio.square.testing.EnginePages
import dev.lelonio.square.testing.GatewayPages
import dev.lelonio.square.testing.MadeUpSpotify
import dev.lelonio.square.testing.OldDownloads
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.testing.StillKeys
import dev.lelonio.square.wear.WearLibrarySource
import dev.pampa.fluidify.wear.protocol.logic.songsAfterReading
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Lists that look whole and are not, from the second review (24/12/2026): each of these lost a song that was still in its list. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = SquareApplication::class, shadows = [SignedInApp::class, EnginePages::class, GatewayPages::class, StillKeys::class])
class SongsStillThereTest {
    private lateinit var phone: PagesPhone
    private lateinit var old: OldDownloads
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    private val trip = "spotify:playlist:trip"
    private val deleted = CopyOnWriteArrayList<String>()
    private val songs = (1..12).toList()
    private val hearts = (21..32).toList()

    @Before fun prepare() {
        File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively()
        File(app.noBackupFilesDir, KeptPagesStore.DIR_NAME).deleteRecursively()
        app.getSharedPreferences("square_downloads", 0).edit().clear().commit()
        phone = PagesPhone(app); old = OldDownloads(app); deleted.clear()
        MadeUpSpotify.removed = { uri -> deleted += uri; old.remove(uri) }
    }
    @After fun clear() = phone.dispose()
    private fun spotify(songs: List<Int>, hearts: List<Int>, who: String = "alba") = MadeUpSpotify.account(who).let {
        it.playlists.removeIf { row -> row.uri == trip }
        it.playlists += CatalogPlaylist(trip, "Trip", null, who, true)
        it.songs[trip] = songs.map(old::track); it.songs[it.collection] = hearts.map(old::track)
    }
    private fun quiet() { phone.settle(40); phone.pass(6_000) }
    private fun openTrip() { phone.tap(phone.ready!!.playlists.first { it.uri == trip }); phone.settle(20); phone.pass(3_000) }

    /** The watch had it all; the phone keeps it afterwards, and two songs come to it with no more than an address. */
    @Test fun theWatchKeepsWhatThePhoneCouldNotName() {
        for (before3 in listOf(false, true)) {
            phone.dispose(); prepare(); phone.newProcess(); spotify(songs, emptyList()); phone.signIn("alba"); phone.open(); phone.settle(20)
            MadeUpSpotify.notHere = setOf(old.uri(3), old.uri(7))
            openTrip()
            phone.model.toggleDownload(phone.model.playlist.value); phone.settle(20); phone.pass(3_000)
            phone.close(); phone.newProcess(); phone.connect(); phone.open(); quiet()
            val page = runBlocking { WearLibrarySource(app, app.accountLocalData, stillEmpty = { false }).context(app.accountLocalData.captureOnline()!!, trip, 0, 200) }
            val read = page.tracks.map { it.uri }
            val had = songs.map(old::uri)
            // 2.0.1 believes any list as long as it says it is.
            val left = if (before3) if (page.total == read.size) read else had else songsAfterReading(had, read, page.whole)
            assertTrue("before3=$before3: ${left.size} of 12", left.containsAll(had))
        }
    }

    /** One gesture, somewhere else, between two pages: the count is the same, and one song was never seen. */
    @Test fun aSongMovedToTheTopBetweenTwoPagesIsNotTakenOut() {
        for (opening in listOf(false, true)) {
            phone.dispose(); prepare(); old.consent(true); old.twoPointZero(mapOf(trip to songs, DownloadStore.LIKED to hearts)); phone.newProcess(); spotify(songs, hearts)
            val times = ConcurrentHashMap<String, AtomicInteger>()
            val move: (String) -> Unit = { what -> if (what.startsWith("songs:") && times.getOrPut(what) { AtomicInteger() }.incrementAndGet() == 2)
                MadeUpSpotify.account("alba").let { a -> if (what.endsWith(trip)) a.songs[trip] = (listOf(10) + (songs - 10)).map(old::track) else a.songs[a.collection] = ((hearts - 21) + 33).map(old::track) } }
            if (opening) MadeUpSpotify.failing = setOf("songs:$trip", "songs:collection") else { MadeUpSpotify.songsAtOnce = 6; MadeUpSpotify.asked = move }
            phone.signIn("alba"); phone.open(); quiet()
            if (opening) { MadeUpSpotify.failing = emptySet(); MadeUpSpotify.songsAtOnce = 6; MadeUpSpotify.asked = move; openTrip() }
            assertEquals("opening=$opening", emptyList<String>(), deleted - old.uri(21))
        }
    }

    /** Out in 2.0.1, and another person signs in from the first screen: nothing had looked at the downloads before. */
    @Test fun theHeartsOfWhoWasThereBeforeStayWhenAnotherSignsIn() {
        old.consent(true); old.twoPointZero(mapOf(trip to songs, DownloadStore.LIKED to hearts)); phone.newProcess()
        spotify(songs, hearts); spotify(songs, listOf(70, 71), "bruno")
        phone.open(); phone.settle(10); phone.signIn("bruno"); quiet()
        assertEquals(emptyList<String>(), deleted.toList())
        assertTrue(hearts.all { old.audio(it).isFile })
    }

    /** Both copies of a song are in the list, and the listener's own key answers for one with the other. */
    @Test fun twoCopiesOfOneSongAreStillTwo() = runBlocking {
        phone.newProcess(); phone.signIn("alba")
        val access = app.accountLocalData.captureOnline()!!
        app.downloads.ready()
        app.downloads.setOwner(access, trip, listOf(1, 2, 3).map(old::track), null)
        val read = TrackList(listOf(TrackRow(old.uri(2), old.track(2), also = old.uri(1)), TrackRow(old.uri(2), old.track(2)), TrackRow(old.uri(3), old.track(3))), whole = true)
        app.downloads.refreshOwner(app.downloads.beginOwnerRefresh(access, trip)!!, read, null)
        assertEquals(listOf(1, 2, 3).map(old::uri), app.downloads.owners.value[trip])
    }

    /** It is on the phone for one collection, and comes to another with no name: it is of both, and stays when the first goes. */
    @Test fun aSongHereAlreadyIsOfTheNewCollectionToo() = runBlocking {
        old.consent(true); old.twoPointZero(mapOf(DownloadStore.SINGLES to listOf(21))); phone.newProcess(); phone.signIn("alba")
        val access = app.accountLocalData.captureOnline()!!
        app.downloads.ready()
        val refresh = app.downloads.beginOwnerRefresh(access, DownloadStore.LIKED, allowCreate = true) { true }!!
        app.downloads.refreshOwner(refresh, TrackList(listOf(TrackRow(old.uri(21), null), TrackRow(old.uri(22), old.track(22))), whole = true), null)
        app.downloads.removeSingle(access, old.uri(21))
        app.downloads.pruneOrphans(access) { deleted += it }
        assertEquals(emptyList<String>(), deleted.toList())
    }
}
