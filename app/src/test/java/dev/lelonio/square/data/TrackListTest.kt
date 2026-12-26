// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import dev.lelonio.square.backend.readTrackPages
import dev.lelonio.square.backend.row
import dev.lelonio.square.testing.StillKeys
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** When a list that was read can be trusted to say that a song is not in it, for each of the places lists come from. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, shadows = [StillKeys::class])
class TrackListTest {
    private val gateway = Gateway(PathfinderKeys(accountDataTestContext()))
    private fun uri(n: Int) = "spotify:track:$n"
    private fun song(n: Int) = """{"__typename":"TrackResponseWrapper","data":{"__typename":"Track","uri":"${uri(n)}","name":"Song $n"}}"""
    private val podcast = """{"__typename":"EpisodeOrChapterResponseWrapper","data":{"__typename":"Episode","uri":"spotify:episode:e","name":"Talk"}}"""
    private val goneTalk = """{"__typename":"EpisodeOrChapterResponseWrapper","data":{"__typename":"NotFound"}}"""
    private val file = """{"__typename":"LocalTrackResponseWrapper","data":{"__typename":"LocalTrack","uri":"spotify:local:a:b:c:1","name":"File"}}"""
    private val nothing = """{"__typename":"TrackResponseWrapper","data":null}"""
    private val addressOnly = """{"__typename":"TrackResponseWrapper","_uri":"${uri(9)}","data":{"__typename":"NotFound"}}"""
    private val notHere = """{"data":{"uri":"${uri(8)}","name":"Song 8","playability":{"playable":false}}}"""
    private val untitled = """{"data":{"uri":"${uri(7)}","name":""}}"""

    private fun playlist(total: Int?, offset: Int, vararg entries: String?) = PlaylistContents.parse("""{"data":{"playlistV2":{"content":{
        ${total?.let { "\"totalCount\":$it," }.orEmpty()}"pagingInfo":{"offset":$offset},"items":[${entries.joinToString(",") { it?.let { e -> "{\"itemV2\":$e}" } ?: "null" }}]}}}}""")!!
    private fun saved(total: Int?, next: Int?, vararg entries: String) = SavedTracks.parse("""{"data":{"me":{"library":{"tracks":{
        ${total?.let { "\"totalCount\":$it," }.orEmpty()}"pagingInfo":{"nextOffset":$next},"items":[${entries.joinToString(",") { "{\"track\":$it}" }}]}}}}}""")!!

    private fun read(vararg pages: GatewayPage?, addresses: (suspend () -> List<String>)? = null): TrackList? = runBlocking {
        val left = pages.toMutableList()
        gateway.readAll(addresses = addresses) { if (left.isEmpty()) error("asked for more") else left.removeAt(0) }
    }
    private fun TrackList?.said() = this!!.rows.map { it.uri.substringAfterLast(':') + if (it.track == null) "?" else "" }.joinToString(" ") + if (whole) " whole" else ""

    @Test fun aPlaylistWithEveryEntryAndAnAddressForEachIsWhole() {
        assertEquals("1 2 3 whole", read(playlist(3, 0, song(1), song(2)), playlist(3, 2, song(3))).said())
        assertEquals("podcasts and files are counted, and are no songs", "1 2 whole", read(playlist(5, 0, song(1), podcast, file, song(2), goneTalk)).said())
        assertEquals("not here, with no title, with nothing but an address: in the list all the same",
            "1 8? 7? 9? whole", read(playlist(4, 0, song(1), notHere, untitled, addressOnly)).said())
        assertEquals("1 2 3 whole", read(saved(3, 2, song(1), song(2)), saved(3, null, song(3))).said())
    }

    /** What is said beside the song is what the list has; the song's own address can be that of the copy licensed here. */
    @Test fun theGatewaysEntryKeepsTheAddressTheListHas() {
        val moved = """{"__typename":"TrackResponseWrapper","_uri":"${uri(4)}","data":{"__typename":"Track","uri":"${uri(3)}","name":"Song 3"}}"""
        val list = read(playlist(3, 0, song(1), moved, notHere))!!
        assertEquals(listOf(null, uri(4), null), list.rows.map { it.also })
        // One that came with no more than its address, and is on this phone: with the date and the list's name of here.
        val kept = CatalogTrack(uri(8), "Song 8", "Band", addedAt = "2020", listedAs = uri(7))
        val page = list.shown { if (it == uri(8)) kept else null }
        assertEquals(listOf(uri(1), uri(4), uri(8)), page.map { it.listed })
        assertNull(page.last().addedAt)
        assertEquals("nothing is missing from it", emptyList<String>(), list.leftOut { if (it == uri(8)) kept else null })
        assertEquals("not on this phone, it is", listOf(uri(8)), list.leftOut { null })
    }

    @Test fun inAnyDoubtItIsNot() {
        assertEquals("an entry with nothing in it", "1 2", read(playlist(3, 0, song(1), nothing, song(2))).said())
        assertEquals("not even an entry", "1 2", read(playlist(3, 0, song(1), null, song(2))).said())
        assertEquals("fewer than it says", "1 2", read(playlist(4, 0, song(1), song(2)), playlist(4, 2)).said())
        assertEquals("«that is all», before its time", "1 2", read(saved(11, null, song(1), song(2))).said())
        assertEquals("more than it says", "1 2 3", read(playlist(2, 0, song(1), song(2), song(3))).said())
        assertEquals("it does not say", "1 2", read(playlist(null, 0, song(1), song(2))).said())
        assertEquals("nor for the hearts", "1 2", read(saved(null, null, song(1), song(2))).said())
        assertEquals("changed while it was read", "1 2 3", read(playlist(4, 0, song(1), song(2)), playlist(3, 2, song(3))).said())
        assertEquals("the first page twice", "1 2 1 2", read(playlist(4, 0, song(1), song(2)), playlist(4, 0, song(1), song(2))).said())
        assertEquals("the first page twice, and it does not say so", "1 2 1 2", read(saved(4, 2, song(1), song(2)), saved(4, null, song(1), song(2))).said())
        assertEquals("two pages of podcasts are not one page twice", "1 whole", read(playlist(3, 0, song(1)), playlist(3, 1, podcast), playlist(3, 2, podcast)).said())
        assertEquals("empty", "", read(playlist(0, 0)).said())
        assertNull("a page that never came", read(playlist(4, 0, song(1), song(2)), null))
    }

    /** The engine has the addresses with no names: as many songs, and the ones that are known among them, and it says which are missing. */
    @Test fun theAddressesFromTheEngineFillTheHolesOnlyIfTheyAddUp() {
        val holes = playlist(5, 0, song(1), nothing, podcast, song(2), nothing)
        fun with(vararg uris: String) = read(holes, addresses = { uris.toList() }).said()
        assertEquals("1 5? 2 6? whole", with(uri(1), uri(5), "spotify:episode:e", uri(2), uri(6)))
        assertFalse("it may be late: not at the first reading", read(holes, addresses = { listOf(1, 5, 2, 6).map(::uri) })!!.atOnce)
        assertEquals("one too few", "1 2", with(uri(1), uri(5), uri(2)))
        assertEquals("in another order", "1 2", with(uri(2), uri(5), uri(1), uri(6)))
        assertEquals("one more time than it has it", "1 1 2", read(playlist(4, 0, song(1), song(1), song(2), nothing), addresses = { listOf(1, 2, 5, 6).map(::uri) }).said())
        assertEquals("another list", "1 2", with(uri(1), uri(5), uri(3), uri(6)))
        assertEquals("no answer", "1 2", read(holes, addresses = { throw IOException("503") }).said())
        read(playlist(1, 0, song(1)), addresses = { throw AssertionError("asked for nothing") })
        read(playlist(3, 0, song(1), nothing), playlist(3, 2), addresses = { throw AssertionError("it would not make it whole") })
    }

    @Test fun theListenersOwnKey() = runBlocking {
        suspend fun read(vararg pages: PageDto<PlaylistTrackDto>): String {
            val left = pages.toMutableList()
            return readTrackPages({}, page = { left.removeAt(0) }, row = { it.track?.row(it.addedAt) }).said()
        }
        fun dto(n: Int, playable: Boolean? = null, from: Int? = null) =
            PlaylistTrackDto(TrackDto(uri = uri(n), name = "Song $n", isPlayable = playable, linkedFrom = from?.let { LinkedTrackDto(uri(it)) }))
        assertEquals("1 2 whole", read(PageDto(listOf(dto(1)), 2, "next"), PageDto(listOf(dto(2)), 2)))
        assertEquals("1 2? whole", read(PageDto(listOf(dto(1), dto(2, playable = false)), 2)))
        assertEquals("1 whole", read(PageDto(listOf(dto(1), PlaylistTrackDto(TrackDto(uri = "spotify:local:a:b:c:1", name = "File"))), 2)))
        assertEquals("nothing in it: a podcast or a song that is gone", "1", read(PageDto(listOf(dto(1), PlaylistTrackDto(null)), 2)))
        assertEquals("the count does not add up", "1 2", read(PageDto(listOf(dto(1), dto(2)), 1)))
        assertEquals("with no address", "1", read(PageDto(listOf(dto(1), PlaylistTrackDto(TrackDto(uri = "", name = ""))), 2)))
        assertEquals("the first page twice", "1 2 1 2", read(PageDto(listOf(dto(1), dto(2)), 4, "next", 0), PageDto(listOf(dto(1), dto(2)), 4, null, 0)))
        assertTrue(runCatching { read(PageDto(listOf(dto(1)), 5), PageDto(emptyList(), 5)) }.isFailure)
        assertEquals(uri(4), dto(3, from = 4).track!!.row(null)!!.also)
        val page = TrackList(listOfNotNull(dto(3, from = 4).track!!.row("2026"), dto(5).track!!.row("2026")), whole = true).shown { null }
        assertEquals("what plays, and what the list calls it", listOf(uri(3) to uri(4), uri(5) to uri(5)), page.map { it.uri to it.listed })
    }

    /** The engine gives every address and leaves out the names it could not read; how many there should be it does not say. */
    @Test fun theEnginesListIsNeverWhole() {
        fun t(n: Int) = CatalogTrack(uri(n), "Song $n", "Band")
        val asked = listOf(uri(1), "spotify:episode:e", uri(2), uri(3))
        assertEquals("1 2? 3", TrackList.ofContext(asked, listOf(t(1), t(3))).said())
        val moved = TrackList.ofContext(asked, listOf(t(1), t(20), t(3)))
        assertEquals("the same song at another address", "1 20 3", moved.said())
        assertEquals(uri(2), moved.rows[1].also)
        assertEquals("no telling which", "1 2? 3? 20", TrackList.ofContext(asked, listOf(t(1), t(20))).said())
        assertEquals("and its page knows both", listOf(uri(1), uri(2), uri(3)), moved.shown { null }.map { it.listed })
        assertFalse(TrackList.ofContext(asked, listOf(t(1), t(2), t(3))).whole)
    }

    // ------------------------------------------------------------- what a download makes of them

    private val account = AccountLocalDataFixture()
    private fun rows(vararg songs: Int, unread: Set<Int> = emptySet(), whole: Boolean) =
        TrackList(songs.map { TrackRow(uri(it), if (it in unread) null else CatalogTrack(uri(it), "New $it", "Band", addedAt = "2026-01-0$it")) }, whole)

    private fun follow(list: TrackList, vararg had: Int): String = runBlocking {
        val access = account.connect()
        val store = DownloadStore(accountDataTestContext(), account.accounts)
        store.setOwner(access, "spotify:playlist:p", had.map { CatalogTrack(uri(it), "Song $it", "Band", addedAt = "2025-01-0$it") }, null)
        store.refreshOwner(store.beginOwnerRefresh(access, "spotify:playlist:p")!!, list, null)
        store.tracksForOwner("spotify:playlist:p").joinToString(" ") { it.uri.substringAfterLast(':') + if (it.addedAt!!.startsWith("2025")) "=" else "" }
    }

    @Test fun aSongLeavesADownloadOnlyWhenAWholeListDoesNotHaveIt() {
        assertEquals("1 3 4", follow(rows(1, 3, 4, whole = true), 1, 2, 3))
        assertEquals("not read is not taken out; a new one waits for its name", "1 2= 3", follow(rows(1, 2, 3, 4, unread = setOf(2, 4), whole = true), 1, 2, 3))
        assertEquals("the new ones come in, and nobody goes", "1 2= 3 4", follow(rows(1, 3, 4, whole = false), 1, 2, 3))
        assertEquals("1= 2=", follow(rows(whole = true), 1, 2))
        assertEquals("not one name", "1= 2=", follow(rows(1, unread = setOf(1), whole = true), 1, 2))
        val copy = TrackList(listOf(TrackRow(uri(9), CatalogTrack(uri(9), "Copy", "Band", addedAt = "2026"), also = uri(2))), whole = true)
        assertEquals("the copy licensed here is the same song", "2", follow(copy, 2))
        val both = TrackList(listOf(copy.rows[0], TrackRow(uri(9), copy.rows[0].track)), whole = true)
        assertEquals("both are in the list, and one answers for the other", "2 9", follow(both, 2, 9))
    }

    /** Read page after page, it can have changed on the way: it is believed when it is read the same again. */
    @Test fun aListOfMorePagesIsBelievedTheSecondTime() = runBlocking {
        val access = account.connect()
        val store = DownloadStore(accountDataTestContext(), account.accounts)
        suspend fun read(vararg songs: Int, atOnce: Boolean = false): String {
            store.refreshOwner(store.beginOwnerRefresh(access, "spotify:playlist:p")!!, TrackList(rows(*songs, whole = true).rows, true, atOnce), null)
            return store.owners.value.getValue("spotify:playlist:p").joinToString("") { it.substringAfterLast(':') }
        }
        store.setOwner(access, "spotify:playlist:p", (1..4).map { CatalogTrack(uri(it), "Song $it", "Band") }, null)
        assertEquals("1234", read(1, 3, 4))
        assertEquals("another one, and 2 was only passing by", "1234", read(1, 2, 4))
        assertEquals("1234", read(1, 3, 4))
        assertEquals("134", read(1, 3, 4))
        assertEquals("14", read(1, 4, atOnce = true))
        // Two in a row, and not two: anything else between them, and it is the first again.
        assertEquals("145", read(1, 4, 5)); assertEquals("145", read(1, 5))
        store.refreshOwner(store.beginOwnerRefresh(access, "spotify:playlist:p")!!, rows(1, 4, 5, whole = false), null)
        assertEquals("145", read(1, 5)); assertEquals("15", read(1, 5))
        val pages = TrackList(rows(1, 2, whole = true).rows, true, atOnce = false)
        assertFalse(pages.sure(null) || pages.sure("something else")); assertTrue(pages.sure(pages.print))
        assertEquals("one page or more", listOf(true, false), listOf(
            read(playlist(1, 0, song(1)))!!.atOnce, read(playlist(2, 0, song(1)), playlist(2, 1, song(2)))!!.atOnce))
    }

    /** What the watch is told has to be true of what it is given, and not of what was read. */
    @Test fun theListForTheWatchHasWhatThePhoneCannotName() = runBlocking {
        val access = account.connect()
        val store = DownloadStore(accountDataTestContext(), account.accounts)
        suspend fun read(list: TrackList) { store.refreshOwner(store.beginOwnerRefresh(access, "spotify:playlist:p")!!, list, null) }
        store.setOwner(access, "spotify:playlist:p", listOf(CatalogTrack(uri(1), "Song 1", "Band")), null)
        read(rows(1, 2, 3, unread = setOf(2), whole = true))
        assertEquals("1 3 2? whole", store.listForOwner("spotify:playlist:p").said())
        assertEquals("not here, though", listOf(uri(1), uri(3)), store.owners.value["spotify:playlist:p"])
        read(rows(1, 4, unread = setOf(4), whole = false))
        assertEquals("nobody is forgotten in the meantime", "1 3 2? 4? whole", store.listForOwner("spotify:playlist:p").said())
        read(rows(1, 2, 4, whole = true))
        assertEquals("1 2 4 whole", store.listForOwner("spotify:playlist:p").said())
        // The same song at two addresses: the phone keeps the file it has, and the watch may have the other one.
        read(TrackList(listOf(TrackRow(uri(9), CatalogTrack(uri(9), "Copy", "Band"), also = uri(1))), whole = true))
        assertEquals("1", store.listForOwner("spotify:playlist:p").said())
        read(rows(9, whole = true))
        assertEquals("under the other address, and it is still the same one", "1", store.listForOwner("spotify:playlist:p").said())
    }

    /** On the phone for one collection, and in another with no name: it is of both, and stays when the first goes. */
    @Test fun aSongThatIsHereIsOfTheNextCollectionToo() = runBlocking {
        val access = account.connect()
        val context = accountDataTestContext()
        val store = DownloadStore(context, account.accounts)
        val seven = "spotify:track:0000000000000000000007"
        val id = seven.substringAfterLast(':')
        store.setOwner(access, "spotify:playlist:p", listOf(CatalogTrack(seven, "Song 7", "Band")), null)
        java.io.File(context.filesDir, "downloads/audio/${id.take(2)}/${id.drop(2)}").apply { parentFile!!.mkdirs(); writeText("sound") }
        store.onCompleted(access, seven, DownloadStore.FileRecord(id, "OGG_320", 5, 320, 123))
        store.setOwner(access, "spotify:playlist:q", listOf(CatalogTrack(uri(1), "Song 1", "Band")), null)
        store.refreshOwner(store.beginOwnerRefresh(access, "spotify:playlist:q")!!, TrackList(rows(1, whole = true).rows + TrackRow(seven, null), true), null)
        assertEquals(listOf(uri(1), seven), store.owners.value["spotify:playlist:q"])
    }

    /** Kept at the address of another country, and now it comes with its own: the file there is stays until the other is here. */
    @Test fun anotherAddressDoesNotDeleteTheSongBeforeTheNewOneComes() = runBlocking {
        val access = account.connect()
        val store = DownloadStore(accountDataTestContext(), account.accounts)
        fun file(n: Int) = DownloadStore.FileRecord("aabb$n", "OGG_320", 5, 320, 123)
        suspend fun read(vararg songs: CatalogTrack): String {
            store.refreshOwner(store.beginOwnerRefresh(access, "spotify:playlist:p")!!, TrackList(songs.map { TrackRow(it.uri, it) }, whole = true), null)
            return store.owners.value.getValue("spotify:playlist:p").joinToString("") { it.substringAfterLast(':') }
        }
        fun song(n: Int, name: String) = CatalogTrack(uri(n), name, "Band")
        store.setOwner(access, "spotify:playlist:p", listOf(song(1, "Sea"), song(2, "Sky"), song(3, "Sun")), null)
        for (n in 1..2) store.onCompleted(access, uri(n), file(n))
        assertEquals("3 was never here, and 2 is not in it", "91", read(song(9, "Sea")))
        store.pruneOrphans(access) { assertEquals(uri(2), it) }
        assertTrue(store.isDownloaded(uri(1)) && store.pending() == listOf(uri(9)))
        assertEquals("not yet", "91", read(song(9, "Sea")))
        store.onCompleted(access, uri(9), file(9))
        assertEquals("9", read(song(9, "Sea")))
    }

    /** One look at all of it, and then only looks at some: what the watch is told is what was true of the whole one. */
    @Test fun aReadingThatIsNotWholeDoesNotMakeItSo() = runBlocking {
        val access = account.connect()
        val store = DownloadStore(accountDataTestContext(), account.accounts)
        val refresh = store.keepOwnerFromRead(access, "spotify:playlist:p", rows(1, 2, whole = false).tracks, null, sourceComplete = false)
        store.refreshOwner(refresh, rows(1, 2, 3, whole = false), null)
        assertEquals("1 2 3", store.listForOwner("spotify:playlist:p").said())
        store.refreshOwner(store.beginOwnerRefresh(access, "spotify:playlist:p")!!, rows(1, 2, 3, whole = false), null)
        assertEquals("1 2 3", store.listForOwner("spotify:playlist:p").said())
        store.refreshOwner(store.beginOwnerRefresh(access, "spotify:playlist:p")!!, rows(1, 2, 3, whole = true), null)
        assertEquals("1 2 3 whole", store.listForOwner("spotify:playlist:p").said())
    }

    /** Asked for again by hand, from a page that has half of it: it is asking for more, not for less. */
    @Test fun askingForItAgainTakesNothingAway() = runBlocking {
        val access = account.connect()
        val store = DownloadStore(accountDataTestContext(), account.accounts)
        fun songs(vararg n: Int) = n.map { CatalogTrack(uri(it), "Song $it", "Band") }
        store.setOwner(access, "spotify:playlist:p", songs(1, 2, 3), null)
        store.keepOwnerFromRead(access, "spotify:playlist:p", songs(3, 4), null, sourceComplete = true)
        store.keepAlso(access, "spotify:playlist:p", songs(5), null)
        assertEquals((1..5).map(::uri).toSet(), store.owners.value.getValue("spotify:playlist:p").toSet())
        assertEquals("a list of 2.0's, or one cut short, is not whole for the watch either", true, store.listForOwner("spotify:playlist:p")!!.whole)
        store.keepAlso(access, "spotify:artist:a", songs(5), null)
        assertFalse(store.listForOwner("spotify:artist:a")!!.whole)
        assertNull(store.listForOwner("spotify:playlist:other"))
    }
}
