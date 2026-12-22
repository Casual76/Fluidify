// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.wear

import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.data.accountDataTestContext
import dev.lelonio.square.ui.SquareAppPlayerTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
}
