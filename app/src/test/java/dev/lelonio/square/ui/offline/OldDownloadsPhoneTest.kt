// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.offline

import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.DownloadSettingsStore
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.data.KeptPagesStore
import dev.lelonio.square.download.DownloadQueue
import dev.lelonio.square.testing.EnginePages
import dev.lelonio.square.testing.GatewayPages
import dev.lelonio.square.testing.MadeUpSpotify
import dev.lelonio.square.testing.OldDownloads
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.testing.StillKeys
import dev.lelonio.square.ui.MainViewModel.UiState
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The day of the update from 2.0.1, on a phone with the real view model: what the Library has, and what is asked. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = SquareApplication::class,
    shadows = [SignedInApp::class, EnginePages::class, GatewayPages::class, StillKeys::class])
class OldDownloadsPhoneTest {
    private lateinit var phone: PagesPhone
    private lateinit var old: OldDownloads
    private val app get() = ApplicationProvider.getApplicationContext<SquareApplication>()
    private val model get() = phone.model
    private val trip = "spotify:playlist:trip"
    private val liked = DownloadStore.LIKED
    private val lists = mapOf(trip to (1..12).toList(), liked to (10..20).toList(), DownloadStore.SINGLES to listOf(40, 41))
    private val all = (1..20).toSet() + setOf(40, 41)

    @Before fun prepare() {
        File(app.filesDir, DownloadStore.DIR_NAME).deleteRecursively()
        File(app.noBackupFilesDir, KeptPagesStore.DIR_NAME).deleteRecursively()
        phone = PagesPhone(app)
        old = OldDownloads(app)
        old.consent(true)
    }
    @After fun clear() = phone.dispose()

    /** The app is started again: what the stores had in mind goes with the process, and only the disk is left. */
    private fun newProcess() {
        app.downloadQueue.stop()
        val accounts = phone.account.accounts
        val settings = DownloadSettingsStore(app, accounts)
        val store = DownloadStore(app, accounts, settings::adoptOldConsent)
        for ((name, value) in listOf("downloadSettings" to settings, "downloads" to store, "downloadQueue" to DownloadQueue(app, store, settings))) {
            SquareApplication::class.java.getDeclaredField("$name\$delegate").run { isAccessible = true; set(app, lazyOf(value)) }
        }
    }

    private fun onSpotify(id: String, songs: IntRange) = MadeUpSpotify.account(id).let {
        it.playlists += CatalogPlaylist(trip, "Playlist trip", null, id, true)
        it.songs[trip] = songs.map(old::track)
        it.songs[it.collection] = (10..20).map(old::track)
    }
    private fun trips() = (model.state.value as? UiState.Ready)?.playlists.orEmpty().count { it.uri == trip || it.name == "Playlist trip" }
    private fun mine() = app.downloads.files.value.keys
    private fun nothingToDelete() = runBlocking {
        app.downloads.pruneOrphans(checkNotNull(app.accountLocalData.capture())) { throw AssertionError("$it would be deleted") }
    }
    private fun allThere() {
        assertEquals(all.map(old::uri).toSet(), mine())
        assertEquals("one playlist, and not two", 1, trips())
        assertNull(model.legacyDownloadChoice.value)
        assertTrue(app.downloadSettings.downloadLikedSongs.value)
        nothingToDelete()
    }

    @Test fun inAirplaneModeTheyAreInTheLibraryAtTheFirstStart() {
        old.twoPointZero(lists)
        phone.signIn("alba"); phone.drop(); phone.open()
        phone.until("the playlist") { trips() == 1 }
        phone.pass(3_000)
        allThere()
        assertTrue(old.id(1) in app.downloads.nativeBindingJson(app.accountLocalData.capture()!!, "x"))
    }

    @Test fun withTheNetworkThePlaylistGoesOnFollowingSpotify() {
        old.twoPointZero(lists); onSpotify("alba", 1..13)
        phone.signIn("alba"); phone.open(); phone.settle(40); phone.pass(8_000)
        phone.until("the thirteenth song") { app.downloads.owners.value[trip]?.size == 13 }
        allThere()
        assertEquals(11, app.downloads.owners.value[liked]?.size)
    }

    @Test fun whoComesInAfterwardsFindsThem() {
        old.twoPointZero(lists); onSpotify("alba", 1..12)
        phone.open(); phone.settle(10)
        assertTrue(mine().isEmpty())
        phone.signIn("alba")
        phone.until("the playlist") { trips() == 1 && mine().size == all.size }
        phone.pass(5_000)
        allThere()
    }

    @Test fun theBetasCopiesAreThePlaylistsAgain() {
        old.betaGiven("alba", lists); onSpotify("alba", 1..12)
        phone.signIn("alba"); phone.open(); phone.settle(40); phone.pass(5_000)
        phone.until("the playlist") { trips() == 1 }
        allThere()
    }

    @Test fun laterIsSaidOnceAndTheSettingsAskAgain() {
        old.betaWaiting(lists, own = mapOf("bruno" to mapOf("spotify:playlist:his" to listOf(90))))
        onSpotify("alba", 1..12)
        phone.signIn("alba"); phone.open()
        phone.until("the question") { model.legacyDownloadChoice.value != null }
        val question = model.legacyDownloadChoice.value!!
        phone.drop(); phone.connect(); phone.settle(20)
        assertEquals("still the same question, still there", question, model.legacyDownloadChoice.value)
        assertFalse(old.uri(1) in mine())
        model.postponeLegacyDownloads(question)
        phone.settle(20)
        repeat(5) {
            phone.drop(); phone.settle(8); assertNull(model.legacyDownloadChoice.value)
            phone.connect(); phone.settle(12); assertNull(model.legacyDownloadChoice.value)
        }
        phone.close(); newProcess(); phone.connect(); phone.open(); phone.settle(40)
        assertNull("asked once, and that is all", model.legacyDownloadChoice.value)
        assertEquals(all.size, app.downloads.legacy.value.files)

        model.askLegacyDownloads(again = true)
        phone.until("the question, from the Settings") { model.legacyDownloadChoice.value != null }
        model.confirmLegacyDownloads(model.legacyDownloadChoice.value!!)
        phone.until("all of them") { mine().size == all.size }
        phone.settle(40)
        allThere()
        assertEquals(0, app.downloads.legacy.value.files)
    }

    /** The code of an account is not a name: without one, the question does without. */
    @Test fun theQuestionNeverShowsACode() {
        val code = "31abcdefghijklmnopqrstuvwxyz"
        old.betaWaiting(lists, own = mapOf("bruno" to mapOf("spotify:playlist:his" to listOf(90))))
        phone.signIn(code); phone.drop(); phone.open()
        phone.until("the question") { model.legacyDownloadChoice.value != null }
        val question = model.legacyDownloadChoice.value!!
        assertNull(model.legacyRecipientName(question))
        val names = app.getSharedPreferences("account_profiles_v1", 0)
        names.edit().putString("name:${question.access.namespace}", code).commit()
        assertNull(model.legacyRecipientName(question))
        names.edit().putString("name:${question.access.namespace}", "Alba").commit()
        assertEquals("Alba", model.legacyRecipientName(question))
    }

    /** One account that comes and goes, with the network, the app closed and reopened, in any order. */
    @Test fun anyDay() {
        val asked = System.getenv("OLD_PHONE_SEEDS")?.split("..")?.map { it.toInt() }
        val seeds = if (asked == null) 1..12 else asked[0]..asked[1]
        val fallen = seeds.mapNotNull { seed ->
            phone.dispose(); prepare(); newProcess()
            val trace = mutableListOf<String>()
            runCatching { day(Random(seed), trace) }.exceptionOrNull()?.let { "seed $seed: $it — ${trace.joinToString(" · ")}" }
        }
        println("GIORNI VECCHI DOWNLOAD $seeds: cadute ${fallen.size}")
        assertEquals(emptyList<String>(), fallen.take(5))
    }

    private fun day(random: Random, trace: MutableList<String>) {
        old.twoPointZero(lists)
        listOf("alba", "bruno").forEach { onSpotify(it, 1..12) }
        val there = old.songs()
        var first: String? = null
        repeat(12) {
            val actions = buildList<Pair<String, () -> Unit>> {
                if (!phone.running) add("open" to { newProcess(); phone.open() })
                else {
                    add("close" to { phone.close() })
                    val who = phone.signedIn
                    if (who == null) for (id in listOf("alba", "bruno")) add("in: $id" to { MadeUpSpotify.reachable = true; phone.signIn(id) })
                    else {
                        add("out" to { phone.signOut() })
                        add("no network" to { phone.drop() })
                        add("network" to { phone.connect() })
                    }
                    add("time" to { phone.pass(3_000) })
                }
            }
            val (name, action) = actions.random(random)
            trace += name
            action()
            phone.settle(8)
            val who = phone.signedIn
            if (who != null && phone.running && first == null) first = who
            assertTrue("deleted: ${there - old.songs()}", old.songs().containsAll(there))
            if (phone.running) assertNull("a question with one account's downloads", model.legacyDownloadChoice.value)
            if (who != null && who != first && phone.running) assertFalse("another's", old.uri(1) in mine())
        }
        if (first == null) return
        // Whoever had them comes back, with no network.
        if (!phone.running) { trace += "at last, open"; newProcess(); phone.open() }
        if (phone.signedIn != first) {
            if (phone.signedIn != null) phone.signOut()
            MadeUpSpotify.reachable = true
            phone.signIn(first!!)
        }
        trace += "at last, $first with no network"
        phone.drop()
        phone.until("all of them") { all.all { old.uri(it) in mine() } && trips() == 1 }
        nothingToDelete()
        assertNotNull(app.downloads.owners.value[trip])
    }
}
