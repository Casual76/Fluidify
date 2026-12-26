// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.offline

import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.data.KeptPagesStore
import dev.lelonio.square.data.accountDataTestContext
import dev.lelonio.square.testing.EnginePages
import dev.lelonio.square.testing.GatewayPages
import dev.lelonio.square.testing.MadeUpSpotify
import dev.lelonio.square.testing.OldDownloads
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.testing.StillKeys
import dev.lelonio.square.wear.WearLibrarySource
import dev.pampa.fluidify.wear.protocol.ContextPage
import dev.pampa.fluidify.wear.protocol.WearCodec
import java.io.File
import java.io.IOException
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
 * "Keep on the watch" switched on from a 2.0.1 watch: its own store and its own reading of lists
 * (`tests/versioni-vecchie/v201`), and the phone's real source with everything it asks of Spotify.
 *
 * What the watch last said of itself is always old here (the source is told "it has songs, or nobody knows"), so
 * whatever is believed is believed on the list alone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = SquareApplication::class, shadows = [SignedInApp::class, EnginePages::class, GatewayPages::class, StillKeys::class])
class KeptFromTheWristTest {
    private lateinit var phone: PagesPhone
    private lateinit var old: OldDownloads
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    private val long = "spotify:playlist:long"
    private val album = "spotify:album:one"
    private val songs = (1..12).toList()

    private fun clean() {
        File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively()
        File(app.noBackupFilesDir, KeptPagesStore.DIR_NAME).deleteRecursively()
        phone = PagesPhone(app); old = OldDownloads(app)
        phone.newProcess(); phone.signIn("alba")
        spotify(long, songs); spotify(album, songs)
        MadeUpSpotify.records = mapOf("spotify:album:another" to 3, album to 12)
        MadeUpSpotify.songsAtOnce = 5
    }
    @Before fun prepare() = clean()
    @After fun clear() { EnginePages.addresses = null; MadeUpSpotify.records = emptyMap(); phone.dispose() }

    /** An address 2.0.1 can file: [OldDownloads]' own are longer than an id can be. */
    private fun uri(n: Int) = "spotify:track:" + n.toString().padStart(22, '0')
    private fun song(n: Int): CatalogTrack = old.track(n).copy(uri = uri(n), artistUri = "spotify:artist:band")
    private fun spotify(list: String, songs: List<Int>) { MadeUpSpotify.account("alba").songs[list] = songs.map(::song) }

    /**
     * A 2.0.1 watch that keeps [lists], with those songs of each. [telling], the phone has what it said at the end of the
     * pass before; otherwise nothing it said ever arrives, or it is old.
     */
    private inner class Watch(vararg lists: Pair<String, List<Int>>, telling: Boolean = false) {
        constructor(list: String, has: List<Int> = emptyList()) : this(list to has)
        val store = vecchia.v201.WatchDownloadStore(accountDataTestContext()).apply {
            for ((list, has) in lists) { keep(list, "Kept"); setTracks(list, has.map(::uri)) }
        }
        private var said = emptyList<vecchia.v201.WatchDownloadOwner>()
        private var now = System.currentTimeMillis()
        val again = mutableListOf<String>()
        val source = WearLibrarySource(app, app.accountLocalData, askAgain = { again += it }, clock = { now },
            stillEmpty = { uri -> telling && said.any { it.uri == uri && it.tracks == 0 } })
        fun of(list: String) = store.owners.value.single { it.uri == list }.tracks.map { it.takeLast(3).toInt() }
        val has get() = of(store.owners.value.single().uri)

        /** One pass of its WatchDownloadWorker.refreshTrackLists, over everything it keeps: at night, or sooner. */
        fun pass(seconds: Long = 24 * 60 * 60) = runBlocking {
            now += seconds * 1_000
            for (owner in store.owners.value) vecchia.v201.CompleteTrackList.read(2_000, 200) { offset, limit ->
                runCatching { source.context(app.accountLocalData.captureOnline()!!, owner.uri, offset, limit) }.getOrNull()
                    ?.let { vecchia.v201.WearCodec.decode(vecchia.v201.ContextPage.serializer(), WearCodec.encode(ContextPage.serializer(), it)) }
            }?.let { store.setTracks(owner.uri, it.second, it.first) }
            said = store.ownerStatus()
        }
    }

    @Test fun anAlbumComesInTheFirstPass() { Watch(album).run { pass(); assertEquals(songs, has) } }

    /** A long one just kept is asked for again at once, and comes: the watch has said by then that it has nothing of it. */
    @Test fun aLongPlaylistIsAskedForAgainAndComes() {
        Watch(long to emptyList(), telling = true).run {
            pass()
            assertEquals(listOf(long), again)
            pass(90); assertEquals(songs, has)
            spotify(long, songs + 13)
            pass(); pass()
            assertEquals("only for the first reading there is", listOf(long), again)
            assertEquals(songs + 13, has)
        }
        // What it said has not arrived: at night, then, with the second reading.
        phone.dispose(); clean(); forget()
        Watch(long).run { pass(); pass(90); assertEquals(emptyList<Int>(), has); pass(); assertEquals(songs, has) }
        // Read by halves there is nothing to compare: it is not asked for again.
        phone.dispose(); clean(); forget(); MadeUpSpotify.cutShort = mapOf("songs:$long" to 7)
        Watch(long).run { pass(); assertEquals(emptyList<String>(), again) }
    }

    private val readings get() = app.getSharedPreferences("wear_read_lists:" + app.accountLocalData.capture()!!.namespace, 0)
    private fun forget() { readings.edit().clear().commit() }

    /** What is not there is believed when it is not there in two readings apart. */
    @Test fun aSongReallyTakenOutGoesAtTheSecondReading() {
        Watch(long, songs).run {
            pass(); assertEquals(songs, has)
            spotify(long, songs - 4)
            pass(); assertEquals("once may be an old copy", songs, has)
            // However many times, close together; and they do not put off the ten minutes from the first.
            repeat(3) { pass(3 * 60); assertEquals(songs, has) }
            pass(61); assertEquals(songs - 4, has)
        }
    }

    /** Never the same two days in a row, and read twice each morning, a quarter of an hour apart: what goes and what comes. */
    @Test fun aPlaylistThatChangesEveryDayIsFollowed() {
        Watch(long, songs).run {
            for (day in 1..7) {
                val today = songs.map { it + day }
                val yesterday = has
                spotify(long, today)
                pass(); assertEquals("day $day, once may be an old copy", yesterday, has)
                pass(15 * 60); assertEquals("day $day", today, has)
            }
        }
    }

    /**
     * Astra, 26/12: a new list has the watch go through all of them again, and Spotify gives an old copy of another both times.
     * The new playlist takes three answers, so it is the second pass that brings it; the album comes in the first.
     */
    @Test fun aNewListDoesNotCostAnotherItsLastSong() {
        val full = "spotify:playlist:full"
        val all = (1..301).toList()
        val many = (401..650).toList()
        MadeUpSpotify.songsAtOnce = 100
        for ((new, its) in listOf(long to many, album to songs)) for (readBefore in listOf(true, false)) {
            val what = "$new, $readBefore"
            forget()
            spotify(full, all); spotify(new, its)
            Watch(full to all, telling = true).run {
                for (n in all) { store.partFile(uri(n))!!.run { parentFile!!.mkdirs(); writeText("audio") }; assertTrue(store.adopt(uri(n), "{}")) }
                // Its own nights, before the new one is there.
                if (readBefore) { pass(); pass() }
                again.clear()
                store.keep(new, "Kept")
                spotify(full, all - 301)
                pass()
                assertEquals("$what: only the long one waits", if (new == long) emptyList<Int>() else its, of(new))
                assertEquals("$what: and asks for another pass", new == long, new in again)
                pass(90)
                store.invalidateAll()
                assertEquals(what, all, of(full))
                assertTrue("$what: on the disk", store.has(uri(301)))
                assertEquals("$what: and the new one comes", its, of(new))
                // The right copy is back by night.
                spotify(full, all); pass(); assertEquals(all, of(full))
            }
        }
    }

    /** 3.0.0 wrote what it had read and not when; and a clock put back must not leave a list waiting for ever. */
    @Test fun aReadingWithNoTimeAndAClockPutBack() {
        Watch(long).run { pass() }
        readings.edit().remove("$long at").commit()
        Watch(long).run { pass(1); assertEquals("an old one, and this is the second", songs, has) }
        forget()
        Watch(long).run {
            pass(); pass(-30L * 24 * 60 * 60); assertEquals(emptyList<Int>(), has)
            pass(60 * 60); assertEquals(songs, has)
        }
    }

    /** Every way a list can come short, to a watch that has the songs: none goes, in any pass. */
    @Test fun noListThatIsShortTakesASongAway() {
        val short = mapOf<String, () -> Unit>(
            "cut short" to { MadeUpSpotify.cutShort = mapOf("songs:$long" to 7) },
            "a song with no data" to { MadeUpSpotify.noData = setOf(uri(4)); EnginePages.addresses = { throw IOException("503") } },
            "the gateway mute" to { MadeUpSpotify.mute = setOf("songs:$long", "discography") },
            "the engine's list short, the album's count right" to { spotify(album, songs - 4) },
            "the album's count of another edition" to { MadeUpSpotify.records = mapOf(album to 13) },
            "the album not among the records" to { MadeUpSpotify.records = emptyMap() },
            "a song moved to the top between two pages" to {
                var asked = 0
                MadeUpSpotify.asked = { what -> if (what == "songs:$long" && ++asked == 2) spotify(long, listOf(10) + (songs - 10)) }
            },
            "an old copy, whole, once" to { spotify(long, songs - 12) },
            "names missing" to { MadeUpSpotify.names = 6 },
        )
        for ((what, happens) in short) for (list in listOf(long, album)) {
            phone.dispose(); clean()
            happens()
            val watch = Watch(list, songs)
            watch.pass()
            assertTrue("$what, $list: ${watch.has}", watch.has.containsAll(songs))
        }
    }
}
