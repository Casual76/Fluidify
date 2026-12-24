// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import dev.lelonio.square.data.DownloadStore.Companion.LIKED
import dev.lelonio.square.data.DownloadStore.Companion.SINGLES
import dev.lelonio.square.testing.OldDownloads
import java.io.File
import java.io.IOException
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The songs somebody had downloaded with 2.0.1, or with the beta after it, on the day of the update: there from the
 * first start, under the playlists they were under, and never deleted because the app has changed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class OldDownloadsTest {
    private val context = accountDataTestContext()
    private val old = OldDownloads(context)
    private val account = AccountLocalDataFixture()
    private val trip = "spotify:playlist:trip"
    private val lists = mapOf(trip to (1..6).toList(), LIKED to (5..9).toList(), SINGLES to listOf(20, 21))
    private val all = (1..9).toSet() + setOf(20, 21)
    private fun uris(vararg songs: Int) = songs.map(old::uri)

    /** A start of the app. [write] is the disk's. */
    private inner class Start(write: (File, String) -> Unit = ::writeDownloadIndexAtomically) {
        val settings = DownloadSettingsStore(context, account.accounts)
        val store = DownloadStore(context, Dispatchers.Unconfined, write, account.accounts, likedConsent = settings::adoptOldConsent)
        fun ready() = runBlocking { store.ready() }
        /** What the next sweep would delete, and it is let. */
        fun sweep(): List<String> = mutableListOf<String>().also { gone ->
            runBlocking { store.pruneOrphans(checkNotNull(account.accounts.capture())) { gone += it } }
        }
        /** Seen, and authorised to the engine that plays it. */
        fun plays(songs: Set<Int>) {
            assertEquals(songs.map(old::uri).toSet(), store.files.value.keys)
            val binding = store.nativeBindingJson(checkNotNull(account.accounts.capture()), "engine")
            for (n in songs) assertTrue("song $n", old.id(n) in binding && store.isDownloaded(old.uri(n)))
        }
    }

    private fun into(id: String = "alba") = runBlocking { account.connect(id) }
    private fun offline() { account.nativeReady = false; account.accounts.capture() }

    // -------------------------------------------------------------------- 2.0.1, one account

    @Test fun everythingIsThereFromTheFirstStartWithNoNetworkAndNoQuestion() {
        old.consent(true); old.twoPointZero(lists)
        val before = old.index.readBytes()
        into(); offline()
        val app = Start()
        assertTrue(app.ready())
        app.plays(all)
        assertEquals("the real playlists, and no copies", lists.mapValues { (_, songs) -> songs.map(old::uri) }, app.store.owners.value)
        assertEquals("Playlist trip", app.store.labelOf(trip)?.name)
        assertFalse(app.store.legacy.value.pending)
        assertNull(runBlocking { app.store.beginLegacyAssignment(account.accounts.capture()!!) })
        assertTrue("Liked Songs are still kept offline", app.settings.downloadLikedSongs.value)
        assertEquals(emptyList<String>(), app.sweep())
        assertArrayEquals("2.0's own index is not touched", before, old.index.readBytes())
        val again = Start()
        again.ready()
        again.plays(all)
        assertEquals(app.store.owners.value, again.store.owners.value)
        assertTrue(again.settings.downloadLikedSongs.value)
    }

    /** They go on being brought up to date: a playlist is not a photograph of the day of the update. */
    @Test fun aPlaylistOfBeforeFollowsItsSource() = runBlocking {
        old.twoPointZero(lists)
        val access = into()
        val app = Start()
        val reading = app.store.beginOwnerRefresh(access, trip)!!
        assertEquals(DownloadStore.OwnerRefreshResult.MEMBERSHIP, app.store.refreshOwner(reading, (1..7).map(old::track), null))
        assertEquals((1..7).map(old::uri), app.store.owners.value[trip])
        assertEquals(1, app.store.owners.value.keys.count { it == trip || app.store.originalLegacyOwner(it) == trip })
    }

    /** Off, and the songs there: 2.0 would have deleted them at its next start; here they stay, as a collection. */
    @Test fun likedSongsWithoutTheConsentStayAsACollection() {
        old.consent(false); old.twoPointZero(lists)
        into()
        val app = Start()
        app.ready()
        assertFalse(app.settings.downloadLikedSongs.value)
        assertFalse("a sync would take these away", LIKED in app.store.owners.value)
        val aside = app.store.owners.value.keys.single { app.store.originalLegacyOwner(it) == LIKED }
        assertEquals(uris(5, 6, 7, 8, 9), app.store.owners.value[aside])
        app.plays(all)
        assertEquals(emptyList<String>(), app.sweep())
    }

    @Test fun theConsentIsKeptEvenWithNothingDownloadedYetAndForOneAccountOnly() {
        old.consent(true)
        into()
        Start().run { ready(); assertTrue(settings.downloadLikedSongs.value) }
        into("bruno")
        Start().run { ready(); assertFalse("the next one in was never asked", settings.downloadLikedSongs.value) }
        into()
        Start().run {
            assertTrue(settings.downloadLikedSongs.value)
            settings.setDownloadLikedSongs(false)
        }
        Start().run { ready(); assertFalse("said no since", settings.downloadLikedSongs.value) }
    }

    /** Asked for and never arrived, and deleted by a cleaner: they are fetched, and what is there is not touched. */
    @Test fun songsThatAreNotThereAreFetchedAgain() {
        old.twoPointZero(lists, missing = setOf(3), gone = setOf(4, 20))
        into()
        val app = Start()
        app.ready()
        app.plays(all - setOf(3, 4, 20))
        assertEquals("a download cut half way goes on, and Liked Songs aside do not", uris(3, 4, 20).toSet(), app.store.pending().toSet())
        assertEquals(emptyList<String>(), app.sweep())
    }

    /** Killed between taking a playlist away and deleting its songs: nobody's, and still not ours to delete. */
    @Test fun songsOfNobodyAreNotDeleted() {
        old.twoPointZero(mapOf(trip to listOf(1, 2)), loose = setOf(8, 9))
        into()
        val app = Start()
        app.ready()
        assertEquals(emptyList<String>(), app.sweep())
        assertEquals(uris(8, 9), app.store.owners.value[SINGLES])
    }

    @Test fun aDamagedIndexIsSaidAndStopsNothing() {
        for (bad in listOf("", "{broken", "[]", "null")) {
            old.root.deleteRecursively()
            old.twoPointZero(lists)
            old.index.writeText(bad)
            val access = into()
            val app = Start()
            assertTrue("2.0 went on with none", app.ready())
            assertTrue("and it is said", app.store.unreadable.value)
            runBlocking { app.store.addSingle(access, old.track(50)) }
            assertEquals(emptyList<String>(), app.sweep())
            assertEquals(all.map { old.id(it).drop(2) }.toSet(), old.songs())
            assertEquals(bad, old.index.readText())
            Start().run { ready(); assertFalse("once", store.unreadable.value); assertEquals(uris(50), store.owners.value[SINGLES]) }
        }
    }

    /** 2.0.1 took its index away before putting the new one in its place: killed there, only the new one is left. */
    @Test fun anIndexCaughtBesideItsPlaceIsFound() {
        old.twoPointZero(lists)
        old.index.renameTo(File(old.root, "index.json.tmp"))
        into()
        Start().run { ready(); plays(all) }
    }

    // -------------------------------------------------------------------- who they belong to

    @Test fun withNobodyInTheyWaitForTheFirstWhoComes() {
        old.consent(true); old.twoPointZero(lists)
        val app = Start()
        app.ready()
        assertTrue(app.store.files.value.isEmpty())
        assertEquals(DownloadStore.LegacyStatus(true, 3, all.size, all.size * 1_000L), app.store.legacy.value)
        into()
        app.ready()
        app.plays(all)
        assertTrue(app.settings.downloadLikedSongs.value)
        assertFalse(app.store.legacy.value.pending)
    }

    /** What the question was there for: they never go from one account to another. */
    @Test fun theDownloadsOfOneAreNeverAnothers() {
        old.consent(true); old.twoPointZero(lists)
        into()
        Start().ready()
        val b = into("bruno")
        val app = Start()
        app.ready()
        assertTrue(app.store.files.value.isEmpty() && app.store.owners.value.isEmpty())
        assertFalse(app.store.nativeBindingJson(b, "engine").contains(old.id(1)))
        assertNull(runBlocking { app.store.beginLegacyAssignment(b, again = true) })
        runBlocking { app.store.clearAll(b) { error("deleted $it of the other") } }
        into()
        Start().run { ready(); plays(all) }
    }

    @Test fun onlyWithAnotherAccountsDownloadsItIsAskedOnce() {
        old.consent(true); old.betaWaiting(lists, own = mapOf("bruno" to mapOf("spotify:playlist:his" to listOf(90))))
        val a = into()
        val app = Start()
        app.ready()
        assertTrue("a real doubt: nothing is given", app.store.files.value.isEmpty())
        assertFalse(app.settings.downloadLikedSongs.value)
        val question = runBlocking { app.store.beginLegacyAssignment(a)!! }
        // The network goes and comes back while it is being read: «Later» is still an answer.
        offline(); account.nativeReady = true; runBlocking { account.accounts.verifyNativeAccount() }
        runBlocking { app.store.postponeLegacyAssignment(question) }
        fun asked(start: Start) = runBlocking { start.store.beginLegacyAssignment(account.accounts.capture()!!) }
        assertNull(asked(app))
        offline()
        assertNull(asked(Start()))
        val later = Start()
        later.ready()
        assertEquals(all.size, later.store.legacy.value.files)
        val again = runBlocking { later.store.beginLegacyAssignment(account.accounts.capture()!!, again = true)!! }
        runBlocking { later.store.confirmLegacyAssignment(again) }
        later.plays(all)
        assertTrue(later.settings.downloadLikedSongs.value)
        assertEquals(lists.keys, later.store.owners.value.keys)
        assertEquals(emptyList<String>(), later.sweep())
        into("bruno")
        Start().run { ready(); plays(setOf(90)); assertFalse(settings.downloadLikedSongs.value) }
    }

    @Test fun anAnswerForOneAccountIsNotTakenFromAnother() {
        old.betaWaiting(lists, own = mapOf("bruno" to mapOf("spotify:playlist:his" to listOf(90)), "carla" to mapOf(SINGLES to listOf(91))))
        val a = into()
        val app = Start()
        val question = runBlocking { app.store.beginLegacyAssignment(a)!! }
        into("carla")
        for (answer in listOf<suspend () -> Unit>({ app.store.confirmLegacyAssignment(question) }, { app.store.postponeLegacyAssignment(question) })) {
            val refused = runCatching { runBlocking { answer() } }.exceptionOrNull()
            assertTrue("$refused", refused is CancellationException)
        }
        assertTrue(app.store.legacy.value.pending)
        app.plays(setOf(91))
        assertNotNull("and she is asked for herself", runBlocking { app.store.beginLegacyAssignment(account.accounts.capture()!!) })
    }

    // -------------------------------------------------------------------- from the beta

    @Test fun theBetaThatWasToldLaterIsLikeTwoPointZero() {
        old.consent(true); old.betaWaiting(lists, own = mapOf("alba" to mapOf("spotify:playlist:new" to listOf(1, 50))))
        into()
        val app = Start()
        app.ready()
        app.plays(all + 50)
        assertEquals(lists.keys + "spotify:playlist:new", app.store.owners.value.keys)
        assertTrue(app.settings.downloadLikedSongs.value)
        assertEquals(emptyList<String>(), app.sweep())
    }

    @Test fun theSecondCopiesOfTheBetaGoBackToTheirPlaylists() {
        old.consent(true); old.betaGiven("alba", lists)
        into()
        val app = Start()
        app.ready()
        assertEquals(lists.mapValues { (_, songs) -> songs.map(old::uri) }, app.store.owners.value)
        assertTrue("the copy of Liked Songs is there: so is the consent", app.settings.downloadLikedSongs.value)
        app.plays(all)
        assertEquals(emptyList<String>(), app.sweep())
    }

    @Test fun aPlaylistDownloadedAgainInTheBetaIsOneUnlessTheOldHasMore() {
        val copies = mapOf(trip to (1..6).toList())
        old.betaGiven("alba", copies, own = mapOf(trip to (1..8).toList()))
        into()
        Start().run { ready(); assertEquals(setOf(trip), store.owners.value.keys); assertEquals(emptyList<String>(), sweep()) }
        // Two songs only in the copy: it stays beside, or they would go.
        old.root.deleteRecursively()
        old.betaGiven("alba", copies, own = mapOf(trip to (3..8).toList()))
        into()
        Start().run {
            ready(); plays((1..8).toSet())
            assertEquals(2, store.owners.value.size)
            assertEquals(emptyList<String>(), sweep())
        }
    }

    /** Thrown away in the beta: the consent of before does not bring them back. */
    @Test fun likedSongsThrownAwayInTheBetaDoNotComeBack() {
        old.consent(true); old.betaGiven("alba", lists - LIKED)
        into()
        Start().run { ready(); assertFalse(settings.downloadLikedSongs.value) }
    }

    // -------------------------------------------------------------------- a disk that is full, a process that is killed

    /** A phone full of downloads has no room for the new index: they are there all the same, and written when it has. */
    @Test fun aFullDiskHidesNothing() {
        old.consent(true); old.twoPointZero(lists)
        into()
        val full = Start { _, _ -> throw IOException("no space left") }
        assertTrue(full.ready())
        full.plays(all)
        assertFalse(old.accounts.exists())
        Start().run { ready(); plays(all); assertEquals(lists.keys, store.owners.value.keys) }
        assertTrue(old.accounts.exists())
    }

    /** The index says they are given, and the consent was not written: the next sync would delete Liked Songs. */
    @Test fun killedBetweenTheIndexAndTheConsentLikedSongsAreStillKept() {
        old.consent(true); old.twoPointZero(lists)
        into()
        Start().ready()
        context.getSharedPreferences("square_downloads", 0).edit().clear().commit()
        old.consent(true)
        Start().run { ready(); assertTrue(settings.downloadLikedSongs.value) }
    }

    /**
     * Anything, in any order: starts, kills at a write (before it or just after), full disks, sign-outs, two accounts,
     * the network, the question answered and not. What has to hold at every step: no song of before is deleted; each is
     * somebody's or waits; nobody sees what is another's. And at the end, with who has them in, they all play.
     */
    @Test fun anyOrderOfThings() {
        val asked = System.getenv("OLD_SEEDS")?.split("..")?.map { it.toInt() }
        val seeds = if (asked == null) 1..150 else asked[0]..asked[1]
        val fallen = seeds.mapNotNull { seed -> runCatching { sequence(seed) }.exceptionOrNull()?.let { "seed $seed: ${it.message ?: it}" } }
        println("SEQUENZE VECCHI DOWNLOAD $seeds: cadute ${fallen.size}")
        assertEquals(emptyList<String>(), fallen.take(6))
    }

    private fun sequence(seed: Int) {
        val random = Random(seed)
        val trace = mutableListOf<String>()
        old.root.deleteRecursively()
        context.getSharedPreferences("square_downloads", 0).edit().clear().commit()
        account.logout(); account.kept = null
        old.consent(random.nextBoolean())
        val away = setOf(4, 20).filter { random.nextBoolean() }.toSet()
        when (random.nextInt(4)) {
            0 -> old.betaWaiting(lists)
            1 -> old.betaWaiting(lists, own = mapOf("bruno" to mapOf("spotify:playlist:his" to listOf(90))))
            else -> old.twoPointZero(lists, gone = away)
        }
        val there = old.songs()
        var disk = "good"
        var dead = false
        var app: Start? = null
        fun write(file: File, text: String) {
            if (disk == "killed after") writeDownloadIndexAtomically(file, text)
            if (disk == "good") return writeDownloadIndexAtomically(file, text)
            dead = disk != "full"
            throw IOException(disk)
        }
        fun start() { app = Start(::write); app!!.ready() }
        fun tried(action: suspend () -> Unit) { try { runBlocking { action() } } catch (_: IOException) { } catch (_: CancellationException) { } }
        fun check(what: String) {
            trace += what
            fun no(why: String): Nothing = error("$why — ${trace.joinToString(" · ")}")
            if (!old.songs().containsAll(there)) no("songs deleted: ${there - old.songs()}")
            val now = app ?: return
            val access = account.accounts.capture()
            if (access == null) { if (now.store.files.value.isNotEmpty()) no("nobody is in, and there are songs"); return }
            val seen = now.store.files.value.keys
            if (access.account.id != "bruno" && old.uri(90) in seen) no("bruno's song seen by ${access.account.id}")
            if (disk == "good") now.sweep().map { it.substringAfterLast(':').drop(2) }.firstOrNull { it in there }?.let { no("the sweep deletes $it") }
        }
        start(); check("start")
        repeat(25) {
            val here = app
            val actions = buildList<Pair<String, () -> Unit>> {
                add("start" to ::start)
                for (state in listOf("killed before", "killed after", "full", "good", "good")) add("disk: $state" to { disk = state })
                for (id in listOf("alba", "bruno")) add("in: $id" to { into(id); here?.ready() })
                add("out" to { account.logout(); account.kept = null })
                add("no network" to { offline() })
                if (here != null && account.accounts.capture() != null) {
                    val access = account.accounts.capture()!!
                    add("ready" to { here.ready() })
                    add("one more" to { tried { here.store.addSingle(access, old.track(60 + random.nextInt(9))) } })
                    add("reconcile" to { tried { here.store.reconcile(access) } })
                    val question = runCatching { runBlocking { here.store.beginLegacyAssignment(access, again = random.nextBoolean()) } }.getOrNull()
                    if (question != null) {
                        add("later" to { tried { here.store.postponeLegacyAssignment(question) } })
                        add("mine" to { tried { here.store.confirmLegacyAssignment(question) } })
                    }
                }
            }
            val (name, action) = actions.random(random)
            action()
            // The process ends with the writing: whatever it had in mind is gone with it.
            if (dead) { app = null; dead = false; disk = "good" }
            check(name)
        }
        // Whoever has them, or the first who comes and says yes: all there, and no copies.
        disk = "good"
        val whole = listOf("alba", "bruno").any { id ->
            into(id); start()
            val access = account.accounts.capture()!!
            runBlocking { app!!.store.beginLegacyAssignment(access, again = true)?.let { app!!.store.confirmLegacyAssignment(it) } }
            check("at last: $id")
            val seen = app!!.store.files.value.keys
            val mine = (all - away).map(old::uri)
            if (mine.none { it in seen }) false else {
                if (!seen.containsAll(mine)) error("only some of them: ${mine - seen} — ${trace.joinToString(" · ")}")
                if (trip !in app!!.store.owners.value) error("its playlist is not there — ${trace.joinToString(" · ")}")
                true
            }
        }
        if (!whole) error("nobody has them — ${trace.joinToString(" · ")}")
    }
}
