package dev.lelonio.square.ui

import androidx.compose.runtime.mutableStateOf
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rule every row of the root's menus and the delete alert goes through ([closeThen]), on its own
 * (ricontrollo, grave): the item the pane was drawn with and the one in the state are compared by value.
 */
class CloseThenTest {
    private val track = CatalogTrack(uri = "spotify:track:a", name = "A", artist = "B")
    private val playlist = CatalogPlaylist("spotify:playlist:a", "A")

    @Test fun anEqualRequestMadeForASecondOpeningActs() {
        val shown = TrackMenuRequest(track, removable = false)
        val state = mutableStateOf<TrackMenuRequest?>(TrackMenuRequest(track, removable = false))
        var ran = 0
        state.closeThen(shown) { ran++ }
        assertEquals("the reopened menu's row did nothing", 1, ran)
        assertNull(state.value)
    }

    @Test fun anEqualPlaylistAfterAReloadActs() {
        // The delete alert and the playlist menu: the library reloaded hands a new, equal playlist.
        val state = mutableStateOf<CatalogPlaylist?>(playlist.copy())
        var ran = false
        state.closeThen(playlist) { ran = true }
        assertTrue(ran)
    }

    @Test fun aMenuOnItsWayOutDoesNothing() {
        val state = mutableStateOf<TrackMenuRequest?>(null)
        var ran = false
        state.closeThen(TrackMenuRequest(track, removable = false)) { ran = true }
        assertFalse("a second tap during the exit ran again", ran)
    }

    @Test fun aMenuReplacedByAnotherDoesNothing() {
        val other = TrackMenuRequest(CatalogTrack(uri = "spotify:track:c", name = "C", artist = "B"), removable = false)
        val state = mutableStateOf<TrackMenuRequest?>(other)
        var ran = false
        state.closeThen(TrackMenuRequest(track, removable = false)) { ran = true }
        assertFalse(ran)
        assertEquals("the other menu stays open", other, state.value)
    }
}
