// SPDX-License-Identifier: GPL-3.0-only
package dev.lelonio.square.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.lang.reflect.Proxy
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What is said of an import, through the real [SpotifyHistoryImport] and the real archive. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class HistoryImportRunTest {
    private lateinit var db: ListeningDatabase
    private lateinit var history: ListeningRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** The key in use; disconnected, it is another, as TokenStore.generation says it. */
    @Volatile private var key = 1
    /** Runs as the page asked for is given. */
    @Volatile private var onPage: (Int) -> Unit = {}
    private var pages = 0

    private val run = HistoryImportRun(scope) { access ->
        val mine = key
        SpotifyHistoryImport(history, api()) {
            if (key != mine) throw CancellationException("History source authorization changed")
        }.refresh(access, until = 100_000)
    }

    @Before fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ListeningDatabase::class.java).build()
        history = ListeningRepository(context, db)
        history.connect(HistoryAccount("import-account"))
    }
    @After fun close() { scope.cancel(); db.close() }

    /** Two pages, a play in each. */
    private fun api(): SpotifyApi =
        Proxy.newProxyInstance(SpotifyApi::class.java.classLoader, arrayOf(SpotifyApi::class.java)) { _, method, args ->
            when (method.name) {
                "me" -> UserDto("import-account")
                "recentlyPlayed" -> {
                    val at = (args!![1] as Long) - 1_000
                    onPage(++pages)
                    PageDto(listOf(PlayHistoryDto(TrackDto(uri = "spotify:track:song", name = "Song"), Instant.ofEpochMilli(at).toString())),
                        next = "more".takeIf { pages % 2 == 1 })
                }
                else -> error("Unexpected API call ${method.name}")
            }
        } as SpotifyApi

    private fun imported(): HistoryImportRun.State = runBlocking {
        run.start(history.session.value.access!!)
        withTimeout(5_000) { run.state.first { !it.running } }
    }

    /** The key disconnected in the middle of a second import left the good words of the first. */
    @Test fun aSecondImportCutShortDoesNotKeepTheWordsOfTheFirst() {
        assertEquals(HistoryImportRun.Outcome.OBSERVED, imported().outcome)
        onPage = { page -> if (page == 4) key++ }
        assertEquals(HistoryImportRun.Outcome.FAILED, imported().outcome)
        // And one more, with the key there again, says how that one went.
        onPage = {}
        assertEquals(HistoryImportRun.Outcome.OBSERVED, imported().outcome)
    }

    /** The recording switched off meanwhile makes another access of the same account: it is said to that one too. */
    @Test fun anImportCutShortByTheSwitchIsSaidToTheSameAccount() {
        onPage = { page -> if (page == 2) history.setRecording(false) }
        val state = imported()
        assertEquals(HistoryImportRun.Outcome.FAILED, state.outcome)
        assertEquals(history.session.value.access!!.account, state.access!!.account)
    }

    @Test fun withThePlaysDeletedNothingIsSaidOfTheirImport() {
        imported()
        run.forget()
        assertNull(run.state.value.outcome)
    }
}
