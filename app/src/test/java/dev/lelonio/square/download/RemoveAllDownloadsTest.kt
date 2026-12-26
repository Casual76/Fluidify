// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.download

import android.app.Application
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.DownloadSettingsStore
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.data.refreshOwner
import dev.lelonio.square.data.accountDataTestContext
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RemoveAllDownloadsTest {
    @Test fun stoppingAtTheEmptyIndexCannotRestartLikedSongs() = runTest {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val access = fixture.connect()
        val settings = DownloadSettingsStore(context, fixture.accounts)
        settings.setDownloadLikedSongs(true)
        var stop = false
        val store = DownloadStore(context, StandardTestDispatcher(testScheduler), { file, text ->
            file.writeText(text)
            if (stop) throw java.io.IOException("process stopped after index publication")
        }, fixture.accounts, settings = settings)
        store.addSingle(access, CatalogTrack("spotify:track:s", "Song", "Band"))
        stop = true
        val error = runCatching { removeAllDownloads(access, store, settings, {}, {}) }.exceptionOrNull()
        assertTrue(error is java.io.IOException)
        val restarted = DownloadSettingsStore(context, fixture.accounts)
        assertEquals(false, restarted.likedChoice.value)
        val reopened = DownloadStore(context, fixture.accounts, restarted)
        assertTrue(reopened.ready())
        assertTrue(reopened.owners.value.isEmpty())
        assertNull(reopened.beginOwnerRefresh(access, DownloadStore.LIKED, true) { restarted.downloadLikedSongs.value })
    }

    @Test fun switchingJustAfterOwnersDisappearCannotChangeTheSecondAccountsChoice() = runTest {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val settings = DownloadSettingsStore(context, fixture.accounts)
        fixture.connect("b")
        settings.setDownloadLikedSongs(true)
        val access = fixture.connect("a")
        settings.setDownloadLikedSongs(true)
        val store = DownloadStore(context, StandardTestDispatcher(testScheduler), { file, text -> file.writeText(text) },
            fixture.accounts, settings = settings)
        store.addSingle(access, CatalogTrack("spotify:track:s", "Song", "Band"))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            store.owners.drop(1).collect { if (it.isEmpty()) fixture.connect("b") }
        }
        try { removeAllDownloads(access, store, settings, {}, {}) } catch (_: kotlinx.coroutines.CancellationException) { }
        assertEquals("b", fixture.accounts.capture()!!.account.id)
        assertTrue(settings.downloadLikedSongs.value)
        fixture.connect("a")
        assertEquals(false, settings.likedChoice.value)
    }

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

    /** The queue is stopped half way through a song: that half is of nobody any more, and goes with the rest. */
    @Test fun theSongsHalfWayGoToo() = runTest {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val access = fixture.connect()
        val store = DownloadStore(context, StandardTestDispatcher(testScheduler), { file, text -> file.writeText(text) }, fixture.accounts)
        store.setOwner(access, "spotify:playlist:p", listOf(CatalogTrack("spotify:track:b", "Song", "Band")), null)
        val folder = java.io.File(context.filesDir, "${DownloadStore.DIR_NAME}/audio/aa").apply { mkdirs() }
        for (name in listOf("bb.part", "bb.part.id", "cc")) java.io.File(folder, name).writeText("x")

        removeAllDownloads(access, store, DownloadSettingsStore(context, fixture.accounts), stopQueue = {}, deleteAudio = {})

        assertEquals("only what is half way", listOf("cc"), folder.list()!!.toList())
    }

    /** CB-7: switching it off wakes the app's own cleaning, which starts the queue again for whatever is still wanted. */
    @Test fun nothingIsLeftToDownloadWhenTheSwitchGoesOff() = runTest {
        val context = accountDataTestContext()
        val fixture = AccountLocalDataFixture()
        val access = fixture.connect()
        val store = DownloadStore(context, StandardTestDispatcher(testScheduler), { file, text -> file.writeText(text) }, fixture.accounts)
        val settings = DownloadSettingsStore(context, fixture.accounts)
        settings.setDownloadLikedSongs(true)
        store.setOwner(access, "spotify:playlist:p", listOf(CatalogTrack("spotify:track:b", "Song", "Band")), null)
        assertEquals(1, store.pending().size)
        var woken = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            settings.downloadLikedSongs.drop(1).collect { if (store.pending().isNotEmpty()) woken++ }
        }

        removeAllDownloads(access, store, settings, stopQueue = { assertTrue(store.owners.value.isEmpty()) }, deleteAudio = {})

        assertFalse(settings.downloadLikedSongs.value)
        assertEquals("the queue was started again while it was being emptied", 0, woken)
        assertTrue(store.owners.value.isEmpty())
    }
}
