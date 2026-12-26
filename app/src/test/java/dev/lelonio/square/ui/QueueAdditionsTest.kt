// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogTrack
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** «Try again» on a block that went in the queue only in part. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class QueueAdditionsTest {
    private val account = AccountLocalDataFixture()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val said = CopyOnWriteArrayList<AppNotices.Notice>()
    private val songs = (1..5).map { CatalogTrack("spotify:track:$it", "Song $it", "Artist") }
    /** What the queue was asked to take, each time, and how much of it it takes. */
    private val asked = mutableListOf<List<CatalogTrack>>()
    private var takes: (Int) -> Int? = { it }

    @Before fun prepare() {
        runBlocking { account.connect("alba") }
        scope.launch { AppNotices.stream.collect { said += it } }
    }
    @After fun clear() = scope.cancel()

    private fun add() = addToQueueAndSay(ApplicationProvider.getApplicationContext(), account.accounts, songs) { rest, answer ->
        asked += rest
        answer(takes(rest.size))
    }

    /** Two of five went, and the notice with its button is on the screen. */
    private fun half(): () -> Unit {
        takes = { 2 }
        add()
        takes = { it }
        return checkNotNull(said.single().retry)
    }

    @Test fun theRestIsNotPutInTheQueueOfTheNextAccount() {
        val again = half()
        account.logout()
        again()
        runBlocking { account.connect("bruno") }
        again()
        assertEquals("only what was asked at first", listOf(songs), asked)
        assertEquals(1, said.size)
    }

    @Test fun theSameAccountGoesOnFromWhereItStopped() {
        val again = half()
        // Out and in again: the songs are still the ones it chose.
        account.logout()
        runBlocking { account.connect("alba") }
        again()
        assertEquals(listOf(songs, songs.drop(2)), asked)
        assertNull("all of them, now", said.last().retry)
    }

    @Test fun eachPartGoesOnce() {
        val again = half()
        takes = { 1 }
        again()
        assertNotNull(said.last().retry)
        takes = { it }
        said.last().retry!!()
        assertEquals(listOf(songs, songs.drop(2), songs.drop(3)), asked)
    }

    @Test fun noneOrAnotherSongChosenIsNotSaidHere() {
        for (answer in listOf(0, null)) { takes = { answer }; add() }
        assertEquals(emptyList<AppNotices.Notice>(), said.toList())
    }
}
