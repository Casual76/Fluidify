// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.download

import android.app.Application
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.DownloadSettingsStore
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.data.accountDataTestContext
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F-3: with «Keep Liked Songs offline» on, «Remove all downloads» removed them, and the next sync brought
 * every one of them back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RemoveAllDownloadsTest {
    @Test fun itAlsoEndsTheStandingOrderForLikedSongs() = runTest {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val access = fixture.connect()
        val store = DownloadStore(context, StandardTestDispatcher(testScheduler), { file, text -> file.writeText(text) }, fixture.accounts)
        val settings = DownloadSettingsStore(context, fixture.accounts)
        settings.setDownloadLikedSongs(true)
        store.setOwner(access, DownloadStore.LIKED, listOf(CatalogTrack("spotify:track:a", "Song", "Band")), null)
        // A sync that has already asked Spotify for the list when the button is pressed.
        val underway = checkNotNull(store.beginOwnerRefresh(access, DownloadStore.LIKED, allowCreate = true,
            consent = { settings.downloadLikedSongs.value }))
        val order = mutableListOf<String>()

        removeAllDownloads(access, store, settings,
            stopQueue = { order += "stopped, liked ${settings.downloadLikedSongs.value}" }, deleteAudio = {})

        assertEquals(listOf("stopped, liked false"), order)
        assertTrue(store.owners.value.isEmpty())
        // The next start of the app: the switch is what the sync reads first.
        assertFalse(DownloadSettingsStore(context, fixture.accounts).downloadLikedSongs.value)
        assertNull(store.beginOwnerRefresh(access, DownloadStore.LIKED, allowCreate = true,
            consent = { settings.downloadLikedSongs.value }))
        store.refreshOwner(underway, listOf(CatalogTrack("spotify:track:a", "Song", "Band")), null)
        assertTrue("the sync already underway put them back", store.owners.value.isEmpty())
    }
}
