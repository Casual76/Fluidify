// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.offline

import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.DownloadStore
import dev.lelonio.square.data.KeptPagesStore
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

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

    /**
     * Out of 2.0.1, with Liked Songs kept offline; the update; the sign-in page; and somebody else comes in. The hearts of
     * before are not this one's, and are not taken for songs this one took out: every file is still there.
     */
    @Test fun somebodyElseComesInFromTheSignInPageAndDeletesNothing() {
        for (soon in listOf(false, true)) for (paged in listOf(false, true)) {
            phone.dispose(); prepare()
            old.twoPointZero(lists)
            val there = old.songs()
            MadeUpSpotify.removed = old::remove
            if (paged) MadeUpSpotify.songsAtOnce = 1
            // As the app has it at its first start, whenever the downloads are looked at.
            if (soon) phone.account.authority.whoWasThere = ""
            phone.newProcess(); phone.open()
            if (!soon) phone.settle(20)
            MadeUpSpotify.account("bruno").run { songs[collection] = listOf(70, 71).map(old::track) }
            phone.signIn("bruno"); phone.settle(40); phone.pass(6_000)
            phone.until("this one's hearts") { old.uri(70) in app.downloads.owners.value[liked].orEmpty() }
            repeat(2) {
                assertEquals("at once: $soon, one page: ${!paged}", emptySet<String>(), there - old.songs())
                assertEquals(all.map(old::uri).toSet(), mine())
                assertEquals(listOf(70, 71).map(old::uri), app.downloads.owners.value[liked])
                phone.close(); phone.newProcess(); if (soon) phone.account.authority.whoWasThere = ""
                phone.connect(); phone.open(); phone.settle(40); phone.pass(6_000)
            }
        }
    }

    /** Alba's, from 2.0.1; in the beta Alba does not answer and goes out, and Bruno comes in; then the update. */
    @Test fun afterTheBetaTheHeartsOfWhoWentOutStay() {
        for (alone in listOf(false, true)) {
            phone.dispose(); prepare()
            old.betaWaiting(lists)
            val there = old.songs()
            val beta = AccountLocalDataFixture()
            runBlocking { beta.connect("alba"); if (!alone) { beta.logout(); beta.connect("bruno") } }
            val now = AccountLocalDataFixture(beta.receipt, beta.kept, File.createTempFile("who", "").also { it.delete() })
            assertEquals("the update finds them in", if (alone) "alba" else "bruno", now.authority.binding()?.canonical)
            assertEquals("", now.authority.whoWasThere)
            val who = if (alone) "alba" else "bruno"
            phone = PagesPhone(app, now)
            MadeUpSpotify.removed = old::remove
            MadeUpSpotify.account(who).run { songs[collection] = listOf(70, 71).map(old::track) }
            phone.newProcess(); phone.signIn(who); phone.open(); phone.settle(40); phone.pass(6_000)
            repeat(2) {
                assertEquals("$who, start $it", emptySet<String>(), there - old.songs())
                assertEquals("theirs, and in sight", all.map(old::uri).toSet(), mine())
                assertNull(model.legacyDownloadChoice.value)
                phone.close(); phone.newProcess(); phone.connect(); phone.open(); phone.settle(40); phone.pass(6_000)
            }
            assertEquals(listOf(70, 71).map(old::uri), app.downloads.owners.value[liked])
        }
    }

    /** 2.0.1 could lose its own list: the songs are all back in «Downloaded songs», and that is said once. */
    @Test fun aListLostIsSaidOnceAndTheSongsAreThere() {
        old.twoPointZero(lists); old.loseList("nowhere")
        phone.signIn("alba"); phone.drop(); phone.newProcess(); phone.open()
        phone.until("the songs") { mine().size == all.size }
        val words = app.resources.getQuantityString(R.plurals.old_downloads_found, all.size, all.size)
        phone.pass(4_000)
        assertEquals(words, ShadowToast.getTextOfLatestToast())
        ShadowToast.reset()
        val row = (model.state.value as UiState.Ready).playlists.single { it.uri == DownloadStore.SINGLES }
        assertTrue(app.getString(R.string.downloaded_tracks) == row.name && row.name in words)
        nothingToDelete()
        phone.close(); phone.newProcess(); phone.connect(); phone.open(); phone.settle(20); phone.pass(4_000)
        assertNotEquals("once", words, ShadowToast.getTextOfLatestToast())
        assertEquals(all.map(old::uri).toSet(), mine())
    }

    @Test fun losingTheAccountChoicePausesLikedSongsUntilAnExplicitNo() {
        old.twoPointZero(lists, missing = setOf(20))
        phone.signIn("alba"); phone.newProcess()
        runBlocking { assertTrue(app.downloads.ready()) }
        assertTrue(app.downloadSettings.downloadLikedSongs.value)
        // A 3.0.x index, restored without its preferences. An unrelated playlist still syncs.
        app.getSharedPreferences("square_downloads", 0).edit().clear().commit()
        onSpotify("alba", 1..13)
        MadeUpSpotify.removed = old::remove
        phone.newProcess(); phone.open()
        phone.until("normal playlist sync") { app.downloads.owners.value[trip]?.size == 13 }
        assertEquals(lists.getValue(liked).map(old::uri), app.downloads.owners.value[liked])
        assertTrue(old.audio(19).isFile)
        assertTrue(app.downloads.pending().isEmpty())
        assertFalse(old.uri(19) in app.downloads.filesForExtras())
        assertTrue(old.uri(10) in app.downloads.filesForExtras())
        app.downloadSettings.setDownloadLikedSongs(false)
        phone.until("explicit removal") { !old.audio(19).exists() }
        assertFalse(liked in app.downloads.owners.value)
        assertTrue("also in the playlist", old.audio(10).isFile)
    }

    @Test fun fullDiskDuringSingleRemovalWarnsKeepsTheFilesAndAllowsRetry() {
        old.twoPointZero(lists)
        MadeUpSpotify.removed = old::remove
        val full = java.util.concurrent.atomic.AtomicBoolean()
        phone.signIn("alba"); phone.drop()
        phone.newProcess { file, text ->
            if (full.get()) throw java.io.IOException("no space")
            dev.lelonio.square.data.writeDownloadIndexAtomically(file, text)
        }
        phone.open()
        phone.until("downloads ready") { mine().size == all.size }
        phone.settle(40)
        val before = old.accounts.readBytes()
        val owners = app.downloads.owners.value
        full.set(true)
        val warning = app.words.getString(R.string.action_failed_retry)
        for (tap in listOf<() -> Unit>(
            { model.toggleTrackDownload(old.track(40)) }, // remove a single
            { model.removeDownload(trip) },               // remove a playlist
            { model.toggleTrackDownload(old.track(2)) },  // keep a playlist song separately
        )) {
            ShadowToast.reset()
            tap()
            phone.until("storage warning") { ShadowToast.getTextOfLatestToast() == warning }
            assertEquals(owners, app.downloads.owners.value)
            assertTrue(before.contentEquals(old.accounts.readBytes()))
            assertTrue(all.all { old.audio(it).isFile && old.card(it).isFile })
        }
        full.set(false)
        model.toggleTrackDownload(old.track(40))
        phone.until("retry after making space") { !old.audio(40).exists() }
        assertFalse(old.card(40).exists())
        assertTrue(old.audio(41).isFile && old.audio(2).isFile)
    }

    @Test fun fullDiskDuringRemoveAllDoesNotEndTheLikedSongsObserver() {
        old.twoPointZero(lists)
        MadeUpSpotify.removed = old::remove
        val full = java.util.concurrent.atomic.AtomicBoolean()
        val failures = java.util.concurrent.atomic.AtomicInteger()
        phone.signIn("alba"); phone.drop()
        phone.newProcess { file, text ->
            if (full.get()) {
                failures.incrementAndGet()
                throw java.io.IOException("no space")
            }
            dev.lelonio.square.data.writeDownloadIndexAtomically(file, text)
        }
        runBlocking { assertTrue(app.downloads.ready()) }
        phone.open(); phone.settle(40)
        assertTrue(app.downloadSettings.downloadLikedSongs.value)
        val before = old.accounts.readBytes()
        full.set(true)
        val failure = runCatching {
            runBlocking {
                dev.lelonio.square.download.removeAllDownloads(app.accountLocalData.capture()!!, app.downloads,
                    app.downloadSettings, stopQueue = { error("index was never published") }, deleteAudio = old::remove)
            }
        }.exceptionOrNull()
        assertTrue(failure is java.io.IOException)
        phone.until("failed writes from Remove all and the observer") { failures.get() >= 2 }
        phone.settle()
        assertTrue(before.contentEquals(old.accounts.readBytes()))
        assertTrue(old.audio(19).isFile)
        assertEquals(false, app.downloadSettings.likedChoice.value)
        full.set(false)
        app.downloadSettings.setDownloadLikedSongs(true)
        phone.settle(20)
        app.downloadSettings.setDownloadLikedSongs(false)
        phone.until("the observer still handles the next choice") { !old.audio(19).exists() }
        assertTrue(old.audio(10).isFile)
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
        phone.close(); phone.newProcess(); phone.connect(); phone.open(); phone.settle(40)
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

    /** A link in a chat, in «offline only»: of a song that is here it said that it could not be opened. */
    @Test fun aLinkToASongThatIsHereNeedsNobodyToAsk() {
        old.twoPointZero(lists, missing = setOf(3))
        phone.signIn("alba"); phone.drop(); phone.open()
        phone.until("the songs") { old.uri(1) in mine() }
        app.downloadSettings.setOfflineMode(true)
        try {
            assertEquals(old.uri(1), runBlocking { model.resolveTrack(old.uri(1)) }?.uri)
            assertNull("asked for, and not here", runBlocking { model.resolveTrack(old.uri(3)) })
            assertNull("never asked for", runBlocking { model.resolveTrack(old.uri(60)) })
        } finally { app.downloadSettings.setOfflineMode(false) }
    }

    /** Android Auto can be the first thing to be opened after the update: nothing has looked at the downloads yet. */
    @Test fun androidAutoFindsThemWithNoScreenOpen() {
        old.twoPointZero(lists)
        phone.newProcess(); phone.signIn("alba"); phone.drop()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
        val sink = object : dev.lelonio.square.playback.SessionLikedTracks {
            override suspend fun isLiked(uri: String): Boolean? = null
            override suspend fun set(uri: String, liked: Boolean) = error("not used")
        }
        val tree = dev.lelonio.square.playback.MediaBrowseTree(app, scope, sink, app.accountLocalData)
        val player = androidx.media3.exoplayer.ExoPlayer.Builder(app).build()
        val session = androidx.media3.session.MediaLibraryService.MediaLibrarySession.Builder(app, player, tree).build()
        val car = androidx.media3.session.MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            app.packageName, android.os.Process.myPid(), android.os.Process.myUid(), 1, 1, true, android.os.Bundle.EMPTY, true)
        try {
            val root = tree.onGetLibraryRoot(session, car, null).get().value!!.mediaId
            val shelves = tree.onGetChildren(session, car, root, 0, 20, null)
            phone.until("the shelves") { shelves.isDone }
            assertEquals(app.getString(R.string.downloads), shelves.get().value!!.first().mediaMetadata.title.toString())
        } finally { session.release(); player.release(); scope.coroutineContext[kotlinx.coroutines.Job]!!.cancel() }
    }

    /** One account that comes and goes, with the network, the app closed and reopened, in any order. */
    @Test fun anyDay() {
        val asked = System.getenv("OLD_PHONE_SEEDS")?.split("..")?.map { it.toInt() }
        val seeds = if (asked == null) 1..12 else asked[0]..asked[1]
        val fallen = seeds.mapNotNull { seed ->
            phone.dispose(); prepare(); phone.newProcess()
            // As the app has it: at its first start nobody was in, and whoever comes comes from the sign-in page.
            phone.account.authority.whoWasThere = ""
            val trace = mutableListOf<String>()
            runCatching { day(Random(seed), trace) }.exceptionOrNull()?.let { "seed $seed: $it — ${trace.joinToString(" · ")}" }
        }
        println("GIORNI VECCHI DOWNLOAD $seeds: cadute ${fallen.size}")
        assertEquals(emptyList<String>(), fallen.take(5))
    }

    private fun day(random: Random, trace: MutableList<String>) {
        old.twoPointZero(lists)
        val lost = random.nextInt(3) == 0
        if (lost) { old.loseList(listOf("nowhere", "torn twice").random(random)); trace += "no list" }
        listOf("alba", "bruno").forEach { onSpotify(it, 1..12) }
        MadeUpSpotify.account("bruno").run { songs[collection] = listOf(70, 71).map(old::track) }
        var there = old.songs()
        var first: String? = null
        MadeUpSpotify.removed = old::remove
        // Alba's watches, a new one and one of before: they have the playlist, and lose of it what is taken out and no more.
        val wrists = listOf(false, true).map { WristWatch(app, old, before3 = it, trip, (1..12).toList()) }
        fun wrists(what: String) {
            if (phone.signedIn == "alba" && phone.running) wrists.forEach { it.refresh() }
            for (wrist in wrists) assertTrue("$what: the wrist is left with ${wrist.has}", wrist.has.containsAll((1..12).filter { old.audio(it).name in there }))
        }
        // Every way it has of leaving something out; the songs are in the list all the same, but for one that goes for good.
        fun spotify(how: Int) = with(MadeUpSpotify) {
            failing = emptySet(); cutShort = emptyMap(); mute = emptySet(); names = Int.MAX_VALUE; noData = emptySet(); notHere = emptySet()
            songsAtOnce = Int.MAX_VALUE; asked = {}
            var pages = 0
            val some = (1..20).filter { random.nextBoolean() }.map(old::uri).toSet()
            when (how) {
                1 -> noData = some
                2 -> notHere = some
                3 -> cutShort = mapOf("songs:$trip" to random.nextInt(8), "songs:collection" to random.nextInt(8))
                4 -> { mute = setOf("songs:$trip"); names = random.nextInt(9) }
                5 -> { songsAtOnce = 4; asked = { if (it.startsWith("songs:") && pages++ % 3 == 2) throw java.io.IOException("half way") } }
                // More than a page, and somebody moves a song to the top meanwhile.
                7 -> { songsAtOnce = 4; asked = { what -> if (what == "songs:$trip" && pages++ % 3 == 1) for (id in listOf("alba", "bruno")) account(id).run {
                    songs[trip] = songs.getValue(trip).let { listOf(it.last()) + it.dropLast(1) } } } }
                8 -> songsAtOnce = 4
                6 -> failing = setOf("songs:$trip", "songs:collection", "library")
            }
        }
        repeat(12) {
            val actions = buildList<Pair<String, () -> Unit>> {
                if (!phone.running) add("open" to { phone.newProcess(); phone.open() })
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
                    phone.ready?.playlists?.firstOrNull { it.uri == trip }?.let { row -> add("opens it" to { phone.tap(row); Unit }) }
                }
                val how = random.nextInt(9)
                add("spotify $how" to { spotify(how) }); add("spotify $how" to { spotify(how) })
                add("one is taken out" to {
                    for (id in listOf("alba", "bruno")) MadeUpSpotify.account(id).run { songs[trip] = songs.getValue(trip).filter { it.uri != old.uri(2) } }
                    there = there - old.audio(2).name
                })
            }
            val (name, action) = actions.random(random)
            trace += name
            action()
            phone.settle(8)
            val who = phone.signedIn
            if (who != null && phone.running && first == null) first = who
            assertTrue("deleted: ${there - old.songs()}", old.songs().containsAll(there))
            if (phone.running) assertNull("a question with one account's downloads", model.legacyDownloadChoice.value)
            if (random.nextInt(3) == 0) wrists("on the way")
            if (who != null && who != first && phone.running) assertFalse("another's", old.uri(1) in mine())
        }
        if (first == null) return
        // Whoever had them comes back, with no network.
        if (!phone.running) { trace += "at last, open"; phone.newProcess(); phone.open() }
        if (phone.signedIn != first) {
            if (phone.signedIn != null) phone.signOut()
            MadeUpSpotify.reachable = true
            phone.signIn(first!!)
        }
        trace += "at last, $first with no network"
        phone.drop()
        phone.until("all of them") { all.all { old.uri(it) in mine() || old.audio(it).name !in there } && (lost || trips() == 1) }
        nothingToDelete()
        assertNotNull(app.downloads.owners.value[if (lost) DownloadStore.SINGLES else trip])
        trace += "and with it"
        spotify(0)
        // Started again: a short hole is not a reason to read a list again.
        phone.close(); phone.newProcess(); phone.connect(); phone.open(); phone.settle(20); phone.pass(6_000)
        wrists("in the end"); wrists("and once more")
        assertTrue("deleted: ${there - old.songs()}", old.songs().containsAll(there))
        if (old.audio(2).name !in there && !lost) phone.until("the one taken out is gone") { old.uri(2) !in app.downloads.owners.value.getValue(trip) }
    }
}
