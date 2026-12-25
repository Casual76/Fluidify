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
    @After fun clear() {
        phone.dispose()
        SignedInApp.webAnswers = null; SignedInApp.whoseIs = { throw IOException("no Spotify in this test") }
        app.getSharedPreferences("web", 0).edit().clear().commit()
    }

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
            // On the phone they have a name: the page has them too.
            if (MadeUpSpotify.noData.isNotEmpty() || MadeUpSpotify.notHere.isNotEmpty()) assertEquals(what, 12, phone.model.playlist.value.tracks.size)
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
        assertEquals("two sources, and one may be late: not the first time", (1..14).toSet(), songs().toSet())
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

    private fun wrist(before3: Boolean) {
        for (list in listOf(trip, album, liked)) for ((what, half) in halves) {
            phone.dispose(); prepare()
            // Not kept on the phone: the watch's question goes to Spotify.
            File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively(); old.consent(false); phone.newProcess()
            phone.signIn("alba")
            val all = if (list == liked) lists.getValue(DownloadStore.LIKED) else lists.getValue(trip)
            half()
            val watch = WristWatch(app, old, before3, list, all)
            watch.refresh()
            assertTrue("$what, $list: ${watch.has}", watch.has.containsAll(all))
        }
    }
    @Test fun theWatchLosesNothing() = wrist(before3 = false)
    @Test fun norDoesOneOfBefore() = wrist(before3 = true)

    /** Every entry read, and none is a song: as an empty list, it says nothing of what is on the wrist. */
    @Test fun aListOfNothingButPodcastsEmptiesNoWatch() {
        File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively(); old.consent(false); phone.newProcess()
        phone.signIn("alba")
        spotify(songs = emptyList()); MadeUpSpotify.others = mapOf("songs:$trip" to 3)
        for (before3 in listOf(false, true)) {
            val watch = WristWatch(app, old, before3, trip, (1..12).toList())
            watch.refresh()
            assertEquals((1..12).toList(), watch.has)
        }
    }

    @Test fun theWatchFollowsItsPlaylists() {
        File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively(); old.consent(false); phone.newProcess()
        phone.signIn("alba")
        for (before3 in listOf(false, true)) {
            MadeUpSpotify.noData = emptySet()
            // Just kept, and an album: the engine cannot say they are all, and there is nothing to lose.
            val record = WristWatch(app, old, before3, album, emptyList())
            MadeUpSpotify.names = 4
            record.refresh()
            MadeUpSpotify.names = Int.MAX_VALUE
            assertEquals("every address, the names that were not read too", lists.getValue(trip), record.has)
            // A podcast in it, one taken out and one put in.
            MadeUpSpotify.others = mapOf("songs:$trip" to 1)
            spotify(songs = (2..13).toList())
            val watch = WristWatch(app, old, before3, trip, (1..12).toList())
            watch.refresh()
            assertEquals((2..13).toList(), watch.has)
            // An entry that is dead for good, and an engine that will not say which: a new watch still gets the new one.
            MadeUpSpotify.noData = setOf(old.uri(4))
            EnginePages.addresses = { throw IOException("503") }
            try {
                spotify(songs = (3..14).toList())
                watch.refresh()
                assertEquals(if (before3) (2..13).toSet() else (2..14).toSet(), watch.has.toSet())
                val justKept = WristWatch(app, old, before3, trip, emptyList())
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
            val watch = WristWatch(app, old, before3, trip, (1..12).toList())
            watch.refresh()
            assertTrue("${watch.has}", watch.has.containsAll((1..12).toList()))
        }
    }

    /** On the wrist already, and then on the phone too, which finds two of them it cannot name: they are in the list all the same. */
    @Test fun whatThePhoneCannotNameStaysOnTheWrist() {
        // Asked for as many times as it takes, a song that is not there: not by a watch that never had it.
        for ((what, half) in halves.filterKeys { it == "entries with no data" || it == "not to be played here" }) {
            phone.dispose(); prepare()
            File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively(); old.consent(false); phone.newProcess()
            half()
            firstStart()
            phone.tap(phone.ready!!.playlists.first { it.uri == trip }); phone.settle(20); phone.pass(3_000)
            phone.model.toggleDownload(phone.model.playlist.value); phone.settle(20)
            again(); again()
            assertEquals("$what: the phone has what it can name", ((1..12) - setOf(3, 4)).toSet(), songs().toSet())
            for (before3 in listOf(false, true)) {
                val watch = WristWatch(app, old, before3, trip, (1..12).toList())
                watch.refresh()
                assertEquals("$what, a watch of before: $before3", (1..12).toSet(), watch.has.toSet())
                if (!before3) assertEquals((1..12) - setOf(3, 4), WristWatch(app, old, false, trip, listOf(1)).run { refresh(); has.sorted() })
            }
            // And the list is known whole, with them in it: one that is taken out goes from the wrist too.
            spotify(songs = (2..12).toList())
            again(); again()
            for (before3 in listOf(false, true)) {
                val watch = WristWatch(app, old, before3, trip, (1..12).toList())
                watch.refresh()
                assertEquals((2..12).toSet(), watch.has.toSet())
            }
        }
    }

    /** A song moved to the top while the second page is asked for is on neither, and the count is right. */
    private fun movesWhileItIsRead() {
        MadeUpSpotify.songsAtOnce = 5
        MadeUpSpotify.asked = { what ->
            val list = if (what == "songs:$trip") trip else if (what == "songs:collection") liked else null
            if (list != null && pages.getOrPut(list) { java.util.concurrent.atomic.AtomicInteger() }.incrementAndGet() % 3 == 2) MadeUpSpotify.account("alba").run {
                this.songs[list] = this.songs.getValue(list).let { listOf(it.last()) + it.dropLast(1) }
            }
        }
    }
    private val pages = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>()

    @Test fun aListThatChangesBetweenOnePageAndTheNext() {
        pages.clear(); movesWhileItIsRead()
        firstStart()
        repeat(3) { nothingDeleted("reading $it"); again() }
        for (before3 in listOf(false, true)) for (list in listOf(trip, liked)) {
            phone.dispose(); prepare()
            File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively(); old.consent(false); phone.newProcess()
            phone.signIn("alba")
            pages.clear(); movesWhileItIsRead()
            val all = if (list == liked) lists.getValue(DownloadStore.LIKED) else lists.getValue(trip)
            val watch = WristWatch(app, old, before3, list, all)
            repeat(3) { watch.refresh(); assertEquals("$list, reading $it", all.toSet(), watch.has.toSet()) }
        }
    }

    /** The last whole reading was of weeks ago, and Spotify gives that copy once more: with half a one between, it is not two in a row. */
    @Test fun theWatchBelievesTwoReadingsInARowAndNotTwoOfEver() {
        File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively(); old.consent(false); phone.newProcess()
        phone.signIn("alba")
        for (before3 in listOf(false, true)) {
            app.getSharedPreferences("wear_read_lists:" + app.accountLocalData.capture()!!.namespace, 0).edit().clear().commit()
            MadeUpSpotify.songsAtOnce = 5; spotify(songs = (1..11).toList())
            val watch = WristWatch(app, old, before3, trip, (1..12).toList())
            watch.refresh()
            MadeUpSpotify.cutShort = mapOf("songs:$trip" to 7); watch.refresh(); MadeUpSpotify.cutShort = emptyMap()
            watch.refresh()
            assertTrue("before 3.0: $before3", 12 in watch.has)
            watch.refresh()
            assertEquals((1..11).toList(), watch.has)
        }
    }

    /** The pages a watch asks for are all of one reading, or they are not said to be all of it. */
    @Test fun thePagesOfAWatchAreOfOneReading() {
        File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively(); old.consent(false); phone.newProcess()
        phone.signIn("alba")
        val all = (1..260).toList()
        for (before3 in listOf(false, true)) for (slow in listOf(false, true)) {
            spotify(songs = all)
            val watch = WristWatch(app, old, before3, trip, all + 261)
            // The 250th goes to the top: it is on the first page of the new reading, and was on the second of the old one.
            watch.between = {
                spotify(songs = listOf(250) + (all - 250))
                if (slow) org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(3)) else watch.open()
            }
            watch.refresh()
            assertTrue("before 3.0: $before3, slow: $slow", watch.has.containsAll(all))
            assertEquals("what a screen reads meanwhile is no doubt about the watch's own", slow, 261 in watch.has)
        }
    }

    /** More than a page of it, and it holds still: what was taken out goes with the second reading that says so. */
    @Test fun aLongListTakesASongAwayWhenItIsReadTheSameTwice() {
        MadeUpSpotify.songsAtOnce = 5
        spotify(songs = (2..13).toList())
        firstStart()
        assertEquals((1..13).toSet(), songs().toSet())
        assertEquals(emptyList<String>(), deleted.toList())
        again()
        assertEquals((2..13).toList(), songs())
        assertEquals(listOf(old.uri(1)), deleted.toList())
        File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively(); old.consent(false); again()
        for (before3 in listOf(false, true)) {
            app.getSharedPreferences("wear_read_lists:" + app.accountLocalData.capture()!!.namespace, 0).edit().clear().commit()
            val watch = WristWatch(app, old, before3, trip, (1..12).toList())
            watch.refresh()
            assertTrue("${watch.has}", 1 in watch.has)
            watch.refresh()
            assertEquals((2..13).toList(), watch.has)
        }
    }

    /** The listener's own key is there to say whether a list has changed, and says it has not. */
    private fun withTheKey(asked: () -> Unit = {}) {
        app.getSharedPreferences("web", 0).edit().clear().putString("client_id", "client").putString("verified_spotify_account", "alba").commit()
        app.getSharedPreferences("empty-web", 0).edit().clear().putString("access_token", "kept").putString("refresh_token", "kept")
            .putLong("expires_at", 1_000_000).putString("scope", dev.lelonio.square.auth.SpotifyOAuth.WEB_API_SCOPES.joinToString(" ")).commit()
        SignedInApp.whoseIs = { "alba" }
        SignedInApp.webAnswers = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(dev.lelonio.square.data.SpotifyApi::class.java)) { _, method, _ ->
            when (method.name) {
                "me" -> dev.lelonio.square.data.UserDto(id = "alba", displayName = "Alba")
                "playlistSnapshot" -> dev.lelonio.square.data.PlaylistSnapshotDto("the same").also { asked() }
                else -> throw IOException("no ${method.name} in this test")
            }
        } as dev.lelonio.square.data.SpotifyApi
    }

    /** Half of a list is not remembered as the list, or it would be taken for it until somebody changes it. */
    @Test fun halfAListIsReadAgain() {
        File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively(); old.consent(false); phone.newProcess()
        withTheKey()
        firstStart()
        phone.until("the key") { phone.model.webApi.value.connected }
        MadeUpSpotify.cutShort = mapOf("songs:$trip" to 4)
        val row = phone.ready!!.playlists.first { it.uri == trip }
        phone.leavePage(phone.tap(row).also { phone.settle(20) })
        MadeUpSpotify.cutShort = emptyMap()
        phone.tap(row); phone.settle(20)
        assertEquals(12, phone.model.playlist.value.tracks.size)
        // And the whole one is: there is nothing to ask for again.
        val before = MadeUpSpotify.reads("songs:$trip")
        phone.model.selectPlaylistEntry(null); phone.settle(4)
        phone.tap(row); phone.settle(20)
        assertEquals(before, MadeUpSpotify.reads("songs:$trip"))
    }

    /** Kept from a copy a version before had made of half an answer, stamped as good: it is not the word of Spotify for the watch. */
    @Test fun aCopyIsNotAWholeList() {
        File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively(); old.consent(false); phone.newProcess()
        var asked = 0
        withTheKey { if (asked++ == 0) phone.model.toggleDownload(phone.model.playlist.value) }
        firstStart()
        phone.until("the key") { phone.model.webApi.value.connected }
        runBlocking { dev.lelonio.square.ui.navigation.PlaylistContextCaches(app).disk(app.accountLocalData.capture()!!).write(trip, (1..8).map(old::track), "the same") }
        asked = 0
        phone.tap(phone.ready!!.playlists.first { it.uri == trip }); phone.settle(20); phone.pass(3_000)
        assertEquals((1..8).toList(), songs())
        val watch = WristWatch(app, old, before3 = false, trip, (1..12).toList())
        watch.refresh()
        assertEquals((1..12).toSet(), watch.has.toSet())
    }

    /** Asked for again, an artist has more of their songs: the ones that were there stay. */
    @Test fun anArtistKeptAgainLosesNothing() {
        firstStart()
        val access = app.accountLocalData.capture()!!
        val artist = "spotify:artist:one"
        runBlocking { app.downloads.keepAlso(access, artist, (1..3).map(old::track), null) }
        val question = dev.lelonio.square.ui.MainViewModel.ArtistDownload(access, artist, "One", null, (3..6).map(old::track), 1)
        phone.model.javaClass.getDeclaredField("_artistDownload").run { isAccessible = true
            @Suppress("UNCHECKED_CAST") (get(phone.model) as kotlinx.coroutines.flow.MutableStateFlow<Any?>).value = question }
        phone.model.confirmArtistDownload()
        phone.until("the new ones") { 6 in songs(artist) }
        assertEquals((1..6).toSet(), songs(artist).toSet())
    }

    /** «It has nothing» is the watch's to say, and of that list. */
    @Test fun whatTheWatchSaysItHas() = runBlocking {
        phone.signIn("alba")
        val remote = app.wearBridge.watchDownloads
        fun say(tracks: Int, at: Long) = remote.onStatus(dev.pampa.fluidify.wear.protocol.WearCodec.encode(
            dev.pampa.fluidify.wear.protocol.WatchDownloads.serializer(), dev.pampa.fluidify.wear.protocol.WatchDownloads(
                owners = listOf(dev.pampa.fluidify.wear.protocol.WatchDownloadOwner(trip, "Trip", tracks = tracks)), updatedAtEpochMs = at)))
        say(0, 1)
        assertEquals(listOf(true, false), listOf(trip, album).map { remote.hasNothingOf(it) })
        say(12, 2)
        assertEquals(false, remote.hasNothingOf(trip))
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
