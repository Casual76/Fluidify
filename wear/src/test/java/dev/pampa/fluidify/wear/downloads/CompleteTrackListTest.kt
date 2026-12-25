package dev.pampa.fluidify.wear.downloads

import dev.pampa.fluidify.wear.protocol.ContextPage
import dev.pampa.fluidify.wear.protocol.LibraryItem
import dev.pampa.fluidify.wear.protocol.LibraryKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CompleteTrackListTest {
    private fun page(total: Int, vararg ids: String) = ContextPage(
        uri = "spotify:playlist:p", title = "Playlist", total = total,
        tracks = ids.map { LibraryItem("spotify:track:$it", it, kind = LibraryKind.TRACK) },
    )
    @Test fun interruptedSecondPageDoesNotReplaceOfflineTracks() = runBlocking {
        assertNull(CompleteTrackList.read(100, 2) { offset, _ -> if (offset == 0) page(3, "a", "b") else null })
    }
    @Test fun unavailablePageCannotEraseDownloads() = runBlocking {
        assertNull(CompleteTrackList.read(100, 2) { _, _ -> page(0).copy(unavailableReason = "Sign in") })
    }
    @Test fun completeListKeepsDuplicatesAndEmptyListIsAValidEdit() = runBlocking {
        assertEquals(listOf("spotify:track:a", "spotify:track:a", "spotify:track:b"),
            CompleteTrackList.read(100, 2) { offset, _ -> if (offset == 0) page(3, "a", "a") else page(3, "b") }!!.tracks)
        assertEquals(emptyList<String>(), CompleteTrackList.read(100, 2) { _, _ -> page(0) }!!.tracks)
    }
    /** The phone says how many there are to read, and beside it whether they are all. */
    @Test fun onlyThePhonesWordMakesItWhole() = runBlocking {
        suspend fun read(page: ContextPage) = CompleteTrackList.read(100, 2) { _, _ -> page }
        assertFalse("a phone of before 3.0", read(page(2, "a", "b"))!!.whole)
        assertTrue(read(page(2, "a", "b").copy(rows = 2, whole = true))!!.whole)
        val short = read(page(3, "a", "b").copy(rows = 2))!!
        assertEquals("the total is there to stop the watches of before", listOf("spotify:track:a", "spotify:track:b") to false, short.tracks to short.whole)
        assertFalse("every page has to say so", CompleteTrackList.read(100, 2) { offset, _ ->
            if (offset == 0) page(3, "a", "b").copy(rows = 3, whole = true) else page(3, "c").copy(rows = 3) }!!.whole)
        assertFalse("the first one too", CompleteTrackList.read(100, 2) { offset, _ ->
            if (offset == 0) page(3, "a", "b").copy(rows = 3) else page(3, "c").copy(rows = 3, whole = true) }!!.whole)
    }
    /** A song that is gone from Spotify has an address and no name: it is not one to go on asking for. */
    @Test fun aSongWithNoNameStaysAndIsNotAskedFor() = runBlocking {
        val read = CompleteTrackList.read(100, 3) { _, _ -> page(3, "a", "b", "c").let { it.copy(rows = 3, whole = true, tracks = it.tracks.map { song -> if (song.title == "a") song else song.copy(title = "") }) } }!!
        assertEquals(listOf("spotify:track:a", "spotify:track:b"), read.after(listOf("spotify:track:b")))
    }
    @Test fun truncatedOrChangingPlaylistIsNotComplete() = runBlocking {
        assertNull(CompleteTrackList.read(2, 2) { _, _ -> page(3, "a", "b") })
        assertNull(CompleteTrackList.read(100, 2) { offset, _ -> if (offset == 0) page(3, "a", "b") else page(4, "c") })
        assertNull(CompleteTrackList.read(100, 2) { _, _ -> page(3) })
    }
}
