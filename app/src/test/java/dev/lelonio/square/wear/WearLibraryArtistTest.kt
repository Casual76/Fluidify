// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.wear

import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.data.accountDataTestContext
import dev.lelonio.square.ui.SquareAppPlayerTest
import dev.pampa.fluidify.wear.protocol.LibraryKind
import dev.pampa.fluidify.wear.protocol.LibraryPage
import dev.pampa.fluidify.wear.protocol.LibrarySection
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F-12: the watch opens an artist without the listener's own key, as the phone does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = SquareApplication::class, shadows = [SquareAppPlayerTest.NoStartup::class])
class WearLibraryArtistTest {
    @Test fun anArtistOpensWithoutAKey() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<SquareApplication>()
        val fixture = AccountLocalDataFixture()
        val access = fixture.connect()
        val store = DownloadStore(accountDataTestContext(), fixture.accounts)
        val asked = mutableListOf<String>()
        val songs = (1..3).map { CatalogTrack("spotify:track:$it", "Song $it", "Band") }
        val library = WearLibrarySource(app, fixture.accounts, { store }) { asked += it; songs }
        assertFalse(app.webApi.isReady)

        val page = library.context(access, "spotify:artist:band", offset = 0, limit = 2)

        assertNull(page.unavailableReason)
        assertEquals(listOf("spotify:artist:band"), asked)
        assertEquals(listOf("spotify:track:1", "spotify:track:2"), page.tracks.map { it.uri })
        assertEquals(3, page.total)
    }

    private suspend fun section(
        section: LibrarySection, up: Boolean = true,
        albums: List<CatalogPlaylist>? = null, artists: List<SearchItem>? = null,
    ): LibraryPage {
        val app = ApplicationProvider.getApplicationContext<SquareApplication>()
        val fixture = AccountLocalDataFixture()
        val access = fixture.connect()
        assertFalse(app.webApi.isReady)
        return WearLibrarySource(app, fixture.accounts, engineUp = { up }, albumsOf = { albums }, artistsOf = { artists })
            .section(access, section)
    }

    /** CA-7: the phone listed them from the account's own session, and the watch asked for a key. */
    @Test fun albumsAndArtistsAreListedWithoutAKey() = runBlocking {
        val albums = section(LibrarySection.ALBUMS, albums = listOf(
            CatalogPlaylist("spotify:album:b", "B"), CatalogPlaylist("spotify:album:a", "A")))
        assertNull(albums.unavailableReason)
        assertEquals(listOf("spotify:album:b" to LibraryKind.ALBUM, "spotify:album:a" to LibraryKind.ALBUM),
            albums.shelves.single().items.map { it.uri to it.kind })

        val artists = section(LibrarySection.ARTISTS, artists = listOf(
            SearchItem("spotify:artist:z", "Zoe", "", null), SearchItem("spotify:artist:a", "anna", "", null)))
        assertNull(artists.unavailableReason)
        assertEquals(listOf("anna", "Zoe"), artists.shelves.single().items.map { it.title })
        assertEquals(LibraryKind.ARTIST, artists.shelves.single().items.first().kind)

        assertNull("none is an answer too", section(LibrarySection.ALBUMS, albums = emptyList()).unavailableReason)
    }

    @Test fun theKeyIsNamedOnlyWhenItIsWhatWouldHelp() = runBlocking {
        assertNotNull(section(LibrarySection.ALBUMS).unavailableReason)
        // The engine is not up yet: an answer would take the place of the list the watch has.
        assertTrue(runCatching { section(LibrarySection.ARTISTS, up = false) }.isFailure)
    }
}
