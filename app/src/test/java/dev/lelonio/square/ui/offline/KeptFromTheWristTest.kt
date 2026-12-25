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

    private fun song(n: Int): CatalogTrack = old.track(n).copy(artistUri = "spotify:artist:band")
    private fun spotify(list: String, songs: List<Int>) { MadeUpSpotify.account("alba").songs[list] = songs.map(::song) }

    /** A 2.0.1 watch with [has] of [list], and one pass of its WatchDownloadWorker.refreshTrackLists. */
    private inner class Watch(val list: String, has: List<Int> = emptyList()) {
        val store = vecchia.v201.WatchDownloadStore(accountDataTestContext()).apply { keep(list, "Kept"); setTracks(list, has.map(old::uri)) }
        val again = mutableListOf<String>()
        val source = WearLibrarySource(app, app.accountLocalData, stillEmpty = { false }, askAgain = { again += it })
        val has get() = store.owners.value.single().tracks.map { it.takeLast(3).toInt() }
        fun pass() = runBlocking {
            vecchia.v201.CompleteTrackList.read(2_000, 200) { offset, limit ->
                runCatching { source.context(app.accountLocalData.captureOnline()!!, list, offset, limit) }.getOrNull()
                    ?.let { vecchia.v201.WearCodec.decode(vecchia.v201.ContextPage.serializer(), WearCodec.encode(ContextPage.serializer(), it)) }
            }?.let { store.setTracks(list, it.second, it.first) }
        }
    }

    @Test fun anAlbumComesInTheFirstPass() { Watch(album).run { pass(); assertEquals(songs, has) } }

    /** A long one is believed when it is read twice alike, as before: only, the second reading is asked for at once. */
    @Test fun aLongPlaylistIsAskedForAgainAndComes() {
        Watch(long).run {
            pass()
            assertEquals(listOf(long), again)
            pass(); assertEquals(songs, has)
            spotify(long, songs + 13)
            pass(); pass()
            assertEquals("only for the first reading there is", listOf(long), again)
            assertEquals(songs + 13, has)
        }
        // Read by halves there is nothing to compare: it is not asked for again.
        phone.dispose(); clean(); MadeUpSpotify.cutShort = mapOf("songs:$long" to 7)
        Watch(long).run { pass(); assertEquals(emptyList<String>(), again) }
    }

    /** As before: what is not there is believed when it is not there twice, however soon that is. */
    @Test fun aSongReallyTakenOutGoesAtTheSecondReading() {
        Watch(long, songs).run {
            pass(); assertEquals(songs, has)
            spotify(long, songs - 4)
            pass(); assertEquals("once may be an old copy", songs, has)
            pass(); assertEquals(songs - 4, has)
        }
    }

    /** Every way a list can come short, to a watch that has the songs: none goes, in any pass. */
    @Test fun noListThatIsShortTakesASongAway() {
        val short = mapOf<String, () -> Unit>(
            "cut short" to { MadeUpSpotify.cutShort = mapOf("songs:$long" to 7) },
            "a song with no data" to { MadeUpSpotify.noData = setOf(old.uri(4)); EnginePages.addresses = { throw IOException("503") } },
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
