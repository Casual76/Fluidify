// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.offline

import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.playback.OfflineMode
import dev.lelonio.square.testing.EnginePages
import dev.lelonio.square.testing.GatewayPages
import dev.lelonio.square.testing.MadeUpSpotify
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.testing.StillKeys
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.canRemovePlaylistTrack
import dev.lelonio.square.ui.collectionQueueTracks
import dev.lelonio.square.ui.components.PagesLine
import dev.lelonio.square.ui.components.pagesLine
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Home, the Library and an open playlist while the network goes and comes back (B-02, «Libreria senza rete»).
 *
 * The app's own view model, its account authority and its files; Spotify and the network are the test's.
 */
@RunWith(RobolectricTestRunner::class)
// 33 and no other test's: Robolectric keeps one stand-in for the engine (an object) per version of Android,
// and the other tests have theirs in 35 and 36.
@Config(sdk = [33], application = SquareApplication::class,
    shadows = [SignedInApp::class, EnginePages::class, GatewayPages::class, StillKeys::class])
class OfflinePagesTest {
    private lateinit var phone: PagesPhone
    private val model get() = phone.model
    private val a get() = MadeUpSpotify.account("alba")

    @Before fun prepare() { phone = PagesPhone(ApplicationProvider.getApplicationContext()) }
    @After fun clear() = phone.dispose()

    private fun whole() = phone.ready?.offline == false && model.savedAlbums.value?.size == a.albums.size &&
        model.followedArtists.value?.size == a.artists.size && model.homeShelves.value.isNotEmpty() &&
        model.feed.value.let { it.topTracks.isNotEmpty() && !it.loading }

    private fun loaded() {
        phone.signIn("alba")
        phone.open()
        phone.until("the pages") { whole() }
        phone.settle()
    }

    private fun assertWhole(why: String) {
        assertEquals(why, a.playlists.map { it.name }, phone.names().drop(1)) // Liked Songs first
        assertTrue("$why: ${phone.describe()}", whole())
    }

    /** B-02: the pages stay where they are, never an error or a spinner in their place. */
    @Test fun pagesAlreadyThereStayWhenTheNetworkGoes() {
        loaded()
        phone.seen.clear()
        phone.drop()
        phone.pass(5_000)
        assertWhole("without a network")
        assertTrue("${phone.seen}", phone.seen.all { it is MainViewModel.UiState.Ready })
    }

    @Test fun anOpenPlaylistStaysToo() {
        loaded()
        val list = a.playlists[1]
        phone.tap(list)
        phone.until("the songs") { model.playlist.value.tracks.size == 5 && !model.playlist.value.loading }
        phone.drop()
        phone.pass(2_000)
        assertEquals(a.songs[list.uri], model.playlist.value.tracks)
        assertNull(model.playlist.value.error)
    }

    /** A lift, a doorway: nothing is asked for again. */
    @Test fun aHoleOfAFewSecondsReadsNothingAgain() {
        loaded()
        phone.tap(a.playlists[0])
        phone.until("the songs") { model.playlist.value.tracks.size == 5 }
        phone.settle()
        val before = MadeUpSpotify.allReads()
        phone.seen.clear()
        repeat(2) {
            phone.drop()
            phone.pass(4_000)
            phone.connect()
            phone.pass(1_000)
        }
        assertWhole("after the hole")
        assertFalse("and says no more that they are old", phone.ready!!.stale)
        assertEquals(before, MadeUpSpotify.allReads())
        assertTrue("${phone.seen}", phone.seen.all { it is MainViewModel.UiState.Ready })
    }

    /** Longer than that, everything is brought up to date once, under what is being looked at. */
    @Test fun afterALongHoleEverythingIsReadOnceAndNothingLeavesTheScreen() {
        loaded()
        val before = MadeUpSpotify.reads("library")
        phone.drop()
        phone.pass(10 * 60_000)
        a.addPlaylist("new")
        phone.seen.clear()
        phone.connect()
        phone.until("the new one") { "Playlist alba new" in phone.names() }
        phone.until("all of it") { whole() }
        phone.settle()
        assertTrue("something was drawn", phone.seen.isNotEmpty())
        assertEquals(before + 1, MadeUpSpotify.reads("library"))
        assertTrue("${phone.seen}", phone.seen.all { it is MainViewModel.UiState.Ready })
        assertEquals(emptyList<String>(), MadeUpSpotify.twiceAtOnce.toList())
    }

    @Test fun reopenedWithoutANetworkTheLastPagesAreThere() {
        loaded()
        phone.pass(5_000)
        phone.close()
        MadeUpSpotify.reachable = false
        phone.open()
        phone.noSession()
        phone.until("the last pages") { phone.ready != null }
        phone.settle()
        assertWhole("reopened")
        assertEquals(listOf("Made for alba"), model.homeShelves.value.map { it.title })
    }

    @Test fun aPlaylistSeenBeforeOpensWithoutANetwork() {
        loaded()
        val list = a.playlists[2]
        val page = phone.tap(list)
        phone.until("the songs") { model.playlist.value.tracks.size == 5 && !model.playlist.value.loading }
        phone.settle()
        phone.leavePage(page)
        phone.pass(5_000)
        phone.close()
        MadeUpSpotify.reachable = false
        phone.open()
        phone.noSession()
        phone.until("the last pages") { phone.ready != null }
        phone.tap(list)
        phone.until("its songs") { model.playlist.value.tracks.isNotEmpty() }
        assertEquals(a.songs[list.uri], model.playlist.value.tracks)
        assertEquals(list.name, model.playlist.value.name)
        assertNull(model.playlist.value.error)
        // One nobody has opened says why it is empty.
        phone.tap(CatalogPlaylist("spotify:playlist:alba-p0", "Playlist alba p0"))
        phone.settle()
        assertTrue(model.playlist.value.tracks.isEmpty())
        assertFalse(model.playlist.value.loading)
        assertTrue(model.playlist.value.error != null)
    }

    private val pagesDir get() = java.io.File(phone.app.noBackupFilesDir, dev.lelonio.square.data.KeptPagesStore.DIR_NAME)
    private fun files() = pagesDir.list().orEmpty().toList()
    private fun reopened(network: Boolean = false) {
        phone.pass(5_000)
        phone.close()
        MadeUpSpotify.reachable = network
        phone.open()
        if (!network) phone.noSession()
        phone.until("the last pages") { phone.ready != null }
    }
    private fun covers() = phone.ready!!.playlists.drop(1).map { it.artworkUrl }

    /** Most playlists have no cover chosen by hand: theirs come one at a time, after the list. */
    private fun bare(size: Int, coverMs: Long) {
        MadeUpSpotify.bare = true
        MadeUpSpotify.coverMs = coverMs
        a.playlists.clear()
        repeat(size) { a.addPlaylist("p$it") }
    }

    /** Every start took them all off the screen, and leaving the house in those seconds took them off the phone. */
    @Test fun theCoversOfBeforeStayUntilTheNewOnesCome() {
        bare(12, 0)
        loaded()
        phone.until("the covers") { covers().none { it == null } }
        reopened(network = true)
        assertTrue("${covers()}", covers().none { it == null })
        MadeUpSpotify.coverMs = 60
        phone.onState = { state -> if ((state as? MainViewModel.UiState.Ready)?.playlists?.drop(1)?.any { it.artworkUrl == null } == true) phone.lost += "$state" }
        phone.connect()
        phone.until("the list") { MadeUpSpotify.reads("library") == 2 && !phone.ready!!.stale }
        phone.drop()
        phone.pass(3_000)
        assertEquals(emptyList<String>(), phone.lost)
        reopened()
        assertTrue("${covers()}", covers().none { it == null })
    }

    /** The list goes on the phone as soon as it is here, and not after the last of its covers. */
    @Test fun theListIsWrittenWhileItsCoversAreStillComing() {
        bare(400, 25)
        phone.signIn("alba")
        phone.open()
        phone.until("the list") { phone.ready?.offline == false }
        phone.until("the file") { files().any { it.endsWith(".json") } }
        assertTrue("some were still to come", covers().any { it == null })
        phone.drop()
        reopened()
        assertEquals(a.playlists.map { it.name }, phone.names().drop(1))
    }

    /** The playlist is there at once now, and so has to be what can be done with it. */
    @Test fun anOwnPlaylistOpenedAtOnceCanBeChanged() {
        loaded()
        reopened(network = true)
        MadeUpSpotify.slowMs = 300
        phone.connect()
        model.openAddToPlaylist("spotify:track:one", "One")
        assertEquals(a.playlists.map { it.name }, model.addToPlaylist.value.playlists.map { it.name }.filter { it.startsWith("Playlist alba") })
        phone.tap(phone.ready!!.playlists[1])
        phone.until("its songs") { model.playlist.value.let { it.tracks.size == 5 && !it.loading && !it.loadingMore } }
        val page = model.playlist.value
        assertEquals(true, page.mine)
        assertTrue("a song can be taken out", page.canRemovePlaylistTrack(true, page.tracks[0].uri, 0))
    }

    /** Slow is not absent: what is asked of Spotify gets there. */
    @Test fun aSlowNetworkRefusesNoChange() {
        loaded()
        OfflineMode.setSlow(true)
        phone.settle()
        assertNull(model.withoutNetwork())
        val row = a.playlists[0]
        val standing = model.collectionStanding(row.uri)
        assertTrue(standing.writable)
        assertNull(standing.waiting)
        model.renamePlaylist(row.uri, "Renamed alba")
        phone.until("the new name") { a.playlists.any { it.name == "Renamed alba" } }
        model.openAddToPlaylist("spotify:track:one", "One")
        assertNull(model.addToPlaylist.value.error)
    }

    /** One answer to whoever asks for what needs Spotify, and the true one. */
    @Test fun whatCannotBeDoneSaysWhy() {
        loaded()
        phone.tap(a.playlists[0])
        phone.until("the songs") { model.playlist.value.tracks.size == 5 && !model.playlist.value.loading }
        fun said(why: Int) {
            val words = phone.app.getString(why)
            assertEquals(why, model.withoutNetwork())
            assertEquals(why, model.collectionStanding(a.playlists[0].uri).waiting)
            for ((name, act) in listOf<Pair<String, () -> Unit>>("save" to { model.toggleSaved() }, "follow" to { model.toggleFollowArtist() },
                "download a song" to { model.toggleTrackDownload(model.playlist.value.tracks[0]) })) {
                org.robolectric.shadows.ShadowToast.reset()
                act()
                phone.until("$name: $words") { org.robolectric.shadows.ShadowToast.getTextOfLatestToast() == words }
            }
            model.openAddToPlaylist("spotify:track:one", "One")
            assertEquals(words, model.addToPlaylist.value.error)
        }
        phone.app.downloadSettings.setOfflineMode(true); phone.turn()
        said(R.string.offline_banner_manual)
        phone.app.downloadSettings.setOfflineMode(false); phone.turn()
        phone.drop()
        phone.android(works = false)
        said(R.string.senza_rete_azione)
        phone.android(works = true)
        said(R.string.cannot_connect)
        phone.connect()
        assertNull(model.withoutNetwork())
    }

    /** A hotel's network, a VPN: Android cannot verify it, and Spotify answers all the same. */
    @Test fun aNetworkAndroidDoesNotVerifyIsOneIfSpotifyAnswers() {
        loaded()
        phone.android(works = false)
        phone.pass(5_000)
        assertTrue(model.network.value)
        assertNull(pagesLine(model.state.value, OfflineMode.reason.value, model.network.value))
        phone.drop()
        assertFalse(model.network.value)
        assertEquals(PagesLine.LAST_SEEN, pagesLine(model.state.value, OfflineMode.reason.value, model.network.value))
    }

    /** With the session alive no change of the network was going to come and ask again. */
    @Test fun aReadingThatFailedIsAskedForAgainByItself() {
        loaded()
        phone.drop()
        phone.pass(120_000)
        MadeUpSpotify.failing = setOf("library")
        phone.connect()
        phone.pass(40_000)
        assertTrue("old, and it says so", phone.ready!!.stale)
        val asked = MadeUpSpotify.reads("library")
        phone.pass(10 * 60_000)
        assertTrue("not every moment: ${MadeUpSpotify.reads("library") - asked}", MadeUpSpotify.reads("library") - asked in 1..5)
        a.addPlaylist("new")
        MadeUpSpotify.failing = emptySet()
        phone.pass(5 * 60_000)
        phone.until("the new one") { "Playlist alba new" in phone.names() }
        assertFalse(phone.ready!!.stale)
    }

    /** Not «up to date» while nobody has answered: after a while the page says that Spotify is silent (PagesLine.SILENT). */
    @Test fun rowsAreOldUntilTheAnswerIsHere() {
        loaded()
        phone.drop()
        phone.pass(120_000)
        MadeUpSpotify.slowMs = 700
        phone.connect()
        phone.settle()
        assertTrue(phone.ready!!.stale)
        assertEquals(PagesLine.SILENT, pagesLine(model.state.value, OfflineMode.reason.value, network = true))
        phone.until("the answer") { !phone.ready!!.stale }
        MadeUpSpotify.slowMs = 0
    }

    /** The app is bringing it up to date: that is no reason to wait for what is on the phone. */
    @Test fun aDownloadedPlaylistOpensAtOnce() {
        loaded()
        val row = a.playlists[0]
        runBlocking {
            phone.app.downloads.load()
            phone.app.downloads.setOwner(phone.account.accounts.capture()!!, row.uri, a.songs[row.uri]!!, DownloadStore.OwnerLabel(row.name, null))
        }
        reopened(network = true)
        val answer = CountDownLatch(1)
        MadeUpSpotify.asked = { if (it == "songs:${row.uri}") answer.await(20, TimeUnit.SECONDS) }
        phone.connect()
        try {
            phone.tap(row)
            assertEquals(a.songs[row.uri]!!.map { it.uri }, model.playlist.value.tracks.map { it.uri })
            assertFalse(model.playlist.value.loading)
        } finally { answer.countDown() }
        phone.settle()
        runBlocking { phone.app.downloads.forgetOwners(phone.account.accounts.capture()!!) }
    }

    private fun halfRead(row: CatalogPlaylist): CountDownLatch {
        MadeUpSpotify.songsAtOnce = 2
        val stopped = CountDownLatch(1)
        val times = AtomicInteger()
        MadeUpSpotify.asked = { if (it == "songs:${row.uri}" && times.incrementAndGet() == 2) stopped.await(20, TimeUnit.SECONDS) }
        phone.tap(row)
        phone.until("the first songs") { model.playlist.value.let { it.tracks.size == 2 && it.loadingMore } }
        return stopped
    }

    /** Two songs out of five looked like the whole list, and playing it played two. */
    @Test fun aPlaylistCutHalfWaySaysSoAndIsCompletedByItself() {
        loaded()
        val row = a.playlists[0]
        val stopped = halfRead(row)
        phone.drop()
        stopped.countDown()
        phone.pass(3_000)
        model.playlist.value.let {
            assertEquals(2, it.tracks.size)
            assertTrue(it.incomplete)
            assertFalse(it.loading || it.loadingMore)
            assertNull("not a list to queue, or to add, as if it were all of it", it.collectionQueueTracks())
        }
        MadeUpSpotify.asked = {}
        phone.connect()
        phone.until("the rest") { model.playlist.value.tracks.size == 5 }
        assertFalse(model.playlist.value.incomplete)
        assertEquals(a.songs[row.uri], model.playlist.value.collectionQueueTracks())
    }

    /** The same with the session alive: one page of it did not come. */
    @Test fun aPlaylistThatStopsComingKeepsWhatCameAndAsksAgain() {
        loaded()
        val row = a.playlists[0]
        val stopped = halfRead(row)
        MadeUpSpotify.failing = setOf("songs:${row.uri}")
        stopped.countDown()
        phone.until("the end of it") { model.playlist.value.incomplete }
        assertEquals(2, model.playlist.value.tracks.size)
        assertNull(model.playlist.value.error)
        MadeUpSpotify.failing = emptySet()
        phone.pass(31_000)
        phone.until("the rest") { model.playlist.value.tracks.size == 5 }
        assertFalse(model.playlist.value.incomplete)
    }

    /** One account after another with nobody signing out: the file of the first goes, and comes back with it. */
    @Test fun theFirstAccountAgainIsWrittenAgain() {
        loaded()
        phone.pass(5_000)
        val first = files().single()
        phone.signIn("bruno")
        phone.until("the other's pages") { "Playlist bruno p0" in phone.names() }
        phone.pass(5_000)
        assertFalse("nothing of the first with another in: ${files()}", first in files())
        phone.signIn("alba")
        phone.until("the pages") { whole() }
        phone.pass(5_000)
        assertEquals(listOf(first), files())
    }

    /** Whatever another account left, however it went: it is thrown away as soon as somebody is in. */
    @Test fun whatAnotherAccountLeftIsThrownAway() {
        pagesDir.mkdirs()
        val left = java.io.File(pagesDir, "${"0".repeat(64)}.json").apply { writeText("{}") }
        loaded()
        assertFalse(left.exists())
    }

    /** Spotify puts the account out (Premium is over): nobody pressed «Log out», and the pages go all the same. */
    @Test fun putOutBySpotifyNothingStays() {
        loaded()
        phone.pass(5_000)
        assertEquals(1, files().size)
        val covers = java.io.File(phone.app.cacheDir, "playlist-authorities").apply { mkdirs() }
        // As the service does it: the access first, its credential a moment later, and then there is no session.
        phone.account.accounts.revoke()
        phone.turn()
        dev.lelonio.square.auth.EngineCredentials.clear(phone.app)
        phone.account.kept = null
        phone.noSession()
        assertEquals(emptyList<String>(), files())
        phone.until("the lists too") { covers.list().orEmpty().isEmpty() }
    }

    /**
     * Two readings of the same thing at one moment are a fault only if one account asks for both. Here a question of the
     * first account is on its way as the second comes in: the engine has one session, and finds two of them in it.
     */
    @Test fun twoAccountsAtOnceAreTwoQuestionsAndNotOneAskedTwice() {
        loaded()
        val late = CountDownLatch(1)
        val arrived = AtomicInteger()
        MadeUpSpotify.asked = { if (it == "library" && arrived.incrementAndGet() <= 2) late.await(20, TimeUnit.SECONDS) }
        model.refresh()
        phone.until("the first's question") { arrived.get() == 1 }
        MadeUpSpotify.session = "bruno"
        phone.signIn("bruno")
        phone.until("the second's question") { arrived.get() == 2 }
        late.countDown()
        phone.until("the second's pages") { "Playlist bruno p0" in phone.names() }
        assertEquals("no account asked twice", emptyList<String>(), MadeUpSpotify.twiceAtOnce.toList())
        assertTrue("nothing of the first's answer", phone.names().none { "alba" in it })
    }
}
