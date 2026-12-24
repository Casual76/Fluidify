// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.offline

import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.KeptPagesStore
import dev.lelonio.square.playback.OfflineMode
import dev.lelonio.square.testing.EnginePages
import dev.lelonio.square.testing.GatewayPages
import dev.lelonio.square.testing.MadeUpSpotify
import dev.lelonio.square.testing.SignedInApp
import dev.lelonio.square.testing.StillKeys
import dev.lelonio.square.ui.MainViewModel
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Anything, in any order: the network comes and goes, the app is closed and opened again, the account changes, a
 * playlist is opened, changed, let go. What has to hold is looked at every time something is drawn, not only at the end:
 *
 *  - nothing on screen, or left on the phone, belongs to an account that is not in;
 *  - rows and songs that were on screen never give their place to a spinner, an error or nothing: that is what loses
 *    the filter, the search and the place in the list;
 *  - a cover that was on a row does not go away;
 *  - what is on the phone is whole, and speaks only of the account whose name it has;
 *  - the same thing is never being read twice at the same moment by the same account;
 *  - with the network back, everything ends up as Spotify has it, and nothing is left loading.
 *
 * The numbers are fixed. For others: `OFFLINE_SEEDS=1000..1400`.
 */
@RunWith(RobolectricTestRunner::class)
// 33 and no other test's: Robolectric keeps one stand-in for the engine (an object) per version of Android,
// and the other tests have theirs in 35 and 36.
@Config(sdk = [33], application = SquareApplication::class,
    shadows = [SignedInApp::class, EnginePages::class, GatewayPages::class, StillKeys::class])
class OfflinePagesSequenceTest {
    @Test fun anyOrderOfThings() {
        val asked = System.getenv("OFFLINE_SEEDS")?.split("..")?.map { it.toInt() }
        val seeds = if (asked == null) 1..SEEDS else asked[0]..asked[1]
        val account = dev.lelonio.square.data.AccountLocalDataFixture()
        var crossed = 0
        val fallen = seeds.mapNotNull { seed ->
            Run(ApplicationProvider.getApplicationContext(), account, seed).use { run ->
                runCatching { run.go() }.also { crossed += MadeUpSpotify.acrossAccounts.size }.exceptionOrNull()?.let { "seed $seed: ${it.message ?: it}\n  ${run.trace.joinToString(" · ")}" }
            }
        }
        println("SEQUENZE $seeds: cadute ${fallen.size}; domande uguali di due account nello stesso istante: $crossed")
        check(fallen.isEmpty()) { "${fallen.size} of ${seeds.count()} fell\n" + fallen.take(8).joinToString("\n") + "\n" +
            fallen.joinToString("\n") { it.substringBefore(" — ").substringBefore("\n").take(200) } }
    }

    private class Run(private val app: SquareApplication, account: dev.lelonio.square.data.AccountLocalDataFixture, seed: Int) : AutoCloseable {
        private val random = Random(seed)
        private val phone = PagesPhone(app, account)
        val trace = mutableListOf<String>()
        private val wrong = CopyOnWriteArrayList<String>()
        private var watch: CoroutineScope? = null

        /** A sign-in and not an account: the same one in again starts from nothing. */
        private var signIn = 0
        /** The account's own library has been on screen, of this sign-in, since the app was opened. */
        @Volatile private var shown = false
        /** And stayed there long enough to be written down: from here on the app may be closed. */
        private var kept = false
        private val had = CopyOnWriteArrayList<String>()
        private val drawn = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        private var page: String? = null
        private var pageOf: CatalogPlaylist? = null
        @Volatile private var pageHadSongs = false
        private var connected = false

        init {
            File(app.noBackupFilesDir, KeptPagesStore.DIR_NAME).deleteRecursively()
            // Nothing of the sequence before: a number falls, or does not, on its own.
            kotlinx.coroutines.runBlocking {
                for (id in listOf("alba", "bruno")) app.downloads.run { load(); forgetOwners(account.connect(id)) }
            }
            account.logout(); account.kept = null
        }

        fun go() {
            MadeUpSpotify.slowMs = listOf(0L, 10L, 40L, 80L, 200L).random(random)
            if (random.nextBoolean()) { MadeUpSpotify.bare = true; MadeUpSpotify.coverMs = listOf(0L, 5L, 20L).random(random) }
            if (random.nextBoolean()) MadeUpSpotify.songsAtOnce = 2
            step("sign in alba") { signInAs("alba") }
            step("open") { open() }
            repeat(STEPS) { act() }
            end()
        }

        private fun step(name: String, action: () -> Unit) {
            trace += name
            if (full) fillUp()
            phone.elsewhere = random.nextInt(3) == 0
            action()
            phone.settle(random.nextInt(0, 4))
            fail()
        }

        private fun fail() {
            onThePhone()
            wrong += MadeUpSpotify.twiceAtOnce.distinct().map { "read twice at once: $it" }
            check(wrong.isEmpty()) { wrong.distinct().take(3).joinToString("; ") + " — " + (if (phone.running) phone.describe() else "closed") }
        }

        private var full = false
        private fun fileOf(id: String) = dev.lelonio.square.data.localAccountKey(dev.lelonio.square.data.HistoryAccount(id)) + ".json"
        private val dir get() = File(app.noBackupFilesDir, KeptPagesStore.DIR_NAME)

        /** Really full: the new file is /dev/full, which answers «no space left» to every write. */
        private fun fillUp() {
            dir.mkdirs()
            for (id in listOf("alba", "bruno")) runCatching {
                java.nio.file.Files.createSymbolicLink(File(dir, fileOf(id) + ".tmp").toPath(), java.nio.file.Paths.get("/dev/full"))
            }
        }

        private fun onThePhone() {
            for (id in listOf("alba", "bruno")) {
                val text = runCatching { File(dir, fileOf(id)).takeIf { it.isFile }?.readText() }.getOrNull() ?: continue
                if (phone.signedIn == null) wrong += "nobody is in, and the pages of $id are on the phone"
                if (other(id) in text) wrong += "something of ${other(id)} in the pages of $id"
                if ("spotify:user:$id" in text) wrong += "the name of $id is in the file"
                if (runCatching { kotlinx.serialization.json.Json.parseToJsonElement(text) }.isFailure) wrong += "half a file, of $id"
            }
        }

        private fun MutableList<Pair<String, () -> Unit>>.can(name: String, action: () -> Unit) { add(name to action) }

        private fun act() {
            val actions = buildList<Pair<String, () -> Unit>> {
                if (!phone.running) {
                    can("open", ::open); can("open", ::open)
                    return@buildList
                }
                can("wait 1 s", { phone.pass(1_000) }); can("wait 1 s", { phone.pass(1_000) })
                can("wait 5 s", { phone.pass(5_000) })
                can("wait 3 min", { phone.pass(180_000) })
                if (connected) {
                    repeat(3) { can("drop", { phone.drop(); connected = false }) }
                    can("drop, unsaid", { phone.drop(told = false); connected = false })
                    repeat(3) { can("a doorway", { phone.drop(told = random.nextBoolean()); phone.settle(random.nextInt(0, 3)); phone.connect() }) }
                    repeat(2) { can("out of the house", { phone.drop(); phone.pass(180_000); phone.connect() }) }
                    can("slow", { OfflineMode.setSlow(true); phone.turn() })
                    can("an answer lost", { MadeUpSpotify.reachable = false; phone.settle(2); MadeUpSpotify.reachable = true })
                } else if (phone.signedIn != null) {
                    repeat(4) { can("connect", { phone.connect(); connected = true }) }
                    can("no session", { phone.noSession() })
                }
                can("not slow", { OfflineMode.setSlow(false); phone.turn() })
                can("offline by hand", { app.downloadSettings.setOfflineMode(true); phone.turn() })
                repeat(2) { can("online by hand", { app.downloadSettings.setOfflineMode(false); phone.turn() }) }
                can("close", ::shut)
                can("Android: nothing at all", { phone.nothingAtAll() }); can("Android: not verified", { phone.android(works = false) })
                repeat(2) { can("Android: it works", { phone.android(works = true) }) }
                can("behind the other apps", { phone.model.appSeen(false) }); can("in front again", { phone.model.appSeen(true) })
                can(if (full) "room again" else "the disk is full", { full = !full })
                val me = phone.signedIn
                if (me != null) {
                    if (random.nextInt(3) == 0) can("sign out", ::signOut)
                    if (random.nextInt(3) == 0) can("sign in ${other(me)}", { signInAs(other(me)) })
                    if (random.nextInt(2) == 0) can("${other(me)}, with nobody out", { becomes(other(me)) })
                    if (random.nextInt(2) == 0) can("$me again, with nobody out", { becomes(me) })
                    if (random.nextInt(2) == 0) can("${other(me)} and $me again", { becomes(other(me)); becomes(me) })
                    if (random.nextInt(2) == 0) can("out and in at once", { signOut(); signInAs(me) })
                    if (connected) can("the library does not answer", {
                        MadeUpSpotify.failing = setOf("library"); phone.model.retryPages(); phone.settle(3); MadeUpSpotify.failing = emptySet()
                    })
                    val changeable = phone.ready?.playlists.orEmpty().filter { ":playlist:" in it.uri }
                    if (connected && changeable.isNotEmpty()) for (arrives in listOf(true, false)) can("a change, and the network goes ${if (arrives) "after" else "before"}", {
                        val row = changeable.random(random)
                        val cut = { MadeUpSpotify.reachable = false; phone.account.nativeReady = false }
                        if (arrives) MadeUpSpotify.written = cut else MadeUpSpotify.writing = cut
                        when (random.nextInt(4)) {
                            0 -> phone.model.renamePlaylist(row.uri, "Renamed $me x${random.nextInt(99)}")
                            1 -> phone.model.deletePlaylist(row.uri)
                            2 -> phone.model.toggleSaved()
                            else -> phone.model.toggleFollowArtist()
                        }
                        phone.settle(random.nextInt(1, 6)); MadeUpSpotify.written = {}; MadeUpSpotify.writing = {}
                        phone.drop(told = random.nextBoolean()); connected = false
                        if (random.nextBoolean()) { phone.connect(); connected = true }
                    })
                    val open = pageOf?.uri
                    if (connected && open != null) can("the page goes silent", {
                        MadeUpSpotify.failing = setOf("songs:$open"); phone.model.openPlaylist(pageOf!!); phone.settle(4)
                        if (random.nextBoolean()) phone.pass(70_000)
                        MadeUpSpotify.failing = emptySet()
                    })
                    if (connected) can("ten minutes of silence", {
                        MadeUpSpotify.failing = setOf("library", "albums", "home"); phone.model.refresh(); phone.pass(600_000); MadeUpSpotify.failing = emptySet()
                    })
                    can("closed while writing", {
                        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(1_001, java.util.concurrent.TimeUnit.MILLISECONDS)
                        shut()
                    })
                    val server = MadeUpSpotify.account(me)
                    can("Spotify gains one", { server.addPlaylist("n${random.nextInt(1000)}") })
                    if (server.playlists.size > 2) can("Spotify loses one", { server.playlists.removeAt(server.playlists.indices.random(random)) })
                    val rows = phone.ready?.playlists.orEmpty().filter { it.uri.startsWith("spotify:") } + phone.model.savedAlbums.value.orEmpty()
                    if (rows.isNotEmpty()) repeat(3) { rows.random(random).let { row -> can("tap ${row.name}", { tap(row) }) } }
                    if (page != null) {
                        can("back", ::back)
                        can("download", { phone.model.toggleDownload(phone.model.playlist.value); phone.settle(2) })
                        pageOf?.takeIf { ":playlist:" in it.uri }?.let { row ->
                            can("rename", { phone.model.renamePlaylist(row.uri, "Renamed $me ${random.nextInt(100)}") })
                            can("let go", { phone.model.deletePlaylist(row.uri) })
                        }
                    }
                    can("try again", { phone.model.retryPages() })
                    can("home again", { phone.model.loadFeed() })
                } else {
                    val who = listOf("alba", "bruno").random(random)
                    repeat(4) { can("sign in $who", { signInAs(who) }) }
                }
            }
            val (name, action) = actions.random(random)
            step(name, action)
        }

        private fun other(id: String) = if (id == "alba") "bruno" else "alba"

        private fun signInAs(id: String) {
            // What the sign-in does with the account of before: it is over before the new one begins.
            if (phone.running && phone.signedIn != null) signOut()
            signIn++; shown = false; kept = false; had.clear(); drawn.clear(); leftPage()
            app.downloadSettings.setOfflineMode(false)
            MadeUpSpotify.reachable = true
            phone.signIn(id)
            connected = true
        }

        /** Another sign-in in the place of this one, and the engine's word comes while the one of before is still in. */
        private fun becomes(id: String) {
            app.downloadSettings.setOfflineMode(false); OfflineMode.setNoSession(false); phone.turn()
            signIn++; shown = false; kept = false; had.clear(); drawn.clear(); leftPage()
            MadeUpSpotify.reachable = true
            phone.signIn(id)
            connected = true
        }

        private fun signOut() {
            leftPage()
            shown = false; kept = false; had.clear(); drawn.clear()
            phone.signOut()
            connected = false
            check(File(app.noBackupFilesDir, KeptPagesStore.DIR_NAME).list().orEmpty().isEmpty()) { "signed out, and its pages are still on the phone" }
        }

        private fun leftPage() { page = null; pageOf = null; pageHadSongs = false }

        private fun open() {
            shown = false; had.clear(); drawn.clear()
            phone.open()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined).also { watch = it }
            val model = phone.model
            scope.launch { model.state.collect(::looked) }
            scope.launch { model.savedAlbums.collect { rows -> rows("albums", rows.orEmpty().map { it.uri + it.name }) } }
            scope.launch { model.followedArtists.collect { rows -> rows("artists", rows.orEmpty().map { it.uri + it.title }) } }
            scope.launch { model.homeShelves.collect { rows -> rows("shelves", rows.flatMap { shelf -> shelf.items.map { it.uri + it.name } + shelf.title }) } }
            scope.launch { model.feed.collect { feed -> rows("Home's own rows", feed.topTracks.map { it.uri } + feed.topArtists.map { it.uri }) } }
            if (!connected) phone.noSession()
            // Closed with its pages written down: they are there again, whatever the network does.
            if (kept) {
                phone.until("the pages of before") { phone.ready != null }
                check(phone.names().isNotEmpty()) { "an empty Library in place of the one of before" }
            }
        }

        private fun shut() {
            leftPage()
            watch?.cancel()
            phone.close()
            connected = false
        }

        private fun tap(row: CatalogPlaylist) {
            leftPage()
            val id = phone.tap(row)
            page = id; pageOf = row
            watch?.launch { phone.model.playlistEntry(id, row.uri).collect { state ->
                if (page != id) return@collect
                mine(state.tracks.map { it.uri })
                if (state.tracks.isNotEmpty()) pageHadSongs = true
                else if (pageHadSongs) wrong += "the open page lost its songs: loading=${state.loading} error=${state.error}"
            } }
        }

        private fun back() { val id = page ?: return; leftPage(); phone.leavePage(id) }

        private fun looked(state: MainViewModel.UiState) {
            val ready = state as? MainViewModel.UiState.Ready
            if (ready == null) {
                if (shown) wrong += "the pages gave way to $state"
                return
            }
            mine(ready.playlists.map { it.uri + it.name })
            if (!ready.offline) for (row in ready.playlists) {
                if (row.artworkUrl != null) drawn += row.uri else if (row.uri in drawn) wrong += "the cover of ${row.name} went away"
            }
            if (!ready.offline) shown = true
            else if (shown) wrong += "the downloads took the place of the library"
        }

        /** Once there, never nothing: not in this sign-in, and not while the app is open. */
        private fun rows(what: String, rows: List<String>) {
            mine(rows)
            if (rows.isNotEmpty()) had += what
            else if (what in had) wrong += "the $what went away"
        }

        private fun mine(words: List<String>) {
            val me = phone.signedIn
            words.firstOrNull { word -> listOf("alba", "bruno").any { it != me && it in word } }?.let { wrong += "of another account: $it, with $me in" }
        }

        private fun end() {
            if (phone.running) { phone.model.appSeen(true); phone.android(works = true) }
            trace += "end"; full = false; dir.listFiles().orEmpty().filter { it.name.endsWith(".tmp") }.forEach { it.delete() }
            if (!phone.running) open()
            if (phone.signedIn == null) signInAs("alba")
            app.downloadSettings.setOfflineMode(false); OfflineMode.setSlow(false)
            if (!connected) { phone.connect(); connected = true }
            settled()
            // With no network, whatever was loading has stopped, and nothing has moved.
            val names = phone.names()
            fun covers() = phone.ready!!.playlists.drop(1).map { it.artworkUrl }
            check(covers().none { it == null }) { "a cover never came" }
            phone.drop(); connected = false
            phone.pass(3_000)
            check(phone.names() == names) { "without a network the Library changed" }
            check(!phone.model.playlist.value.loading && !phone.model.playlist.value.loadingMore) { "a page still loading with no network" }
            check(!phone.model.feed.value.loading) { "Home still loading with no network" }
            kept = true
            // Closed and opened again the same rows are there, and with the network they are Spotify's of now.
            shut(); open()
            phone.settle()
            check(phone.names() == names) { "opened again: ${phone.names()} and not $names" }
            check(covers().none { it == null }) { "opened again without some of its covers" }
            phone.pass(120_000)
            MadeUpSpotify.account(checkNotNull(phone.signedIn)).addPlaylist("last")
            phone.connect(); connected = true
            settled()
            fail()
        }

        private fun settled() {
            val server = MadeUpSpotify.account(checkNotNull(phone.signedIn))
            phone.pass(61_000)
            // Longer than a short hole: from here everything has been asked for again.
            phone.drop(); phone.pass(61_000); phone.connect()
            phone.until("everything as Spotify has it") {
                phone.names().drop(1) == server.playlists.map { it.name } && phone.ready!!.let { !it.offline && !it.stale } &&
                    phone.model.savedAlbums.value?.size == server.albums.size &&
                    phone.model.followedArtists.value?.size == server.artists.size && phone.model.homeShelves.value.isNotEmpty() &&
                    !phone.model.feed.value.loading && !phone.model.playlist.value.loading && !phone.model.playlist.value.loadingMore &&
                    !phone.model.playlist.value.incomplete && phone.ready!!.playlists.drop(1).none { it.artworkUrl == null }
            }
            phone.pass(3_000)
            fail()
        }

        override fun close() { watch?.cancel(); app.downloadSettings.setOfflineMode(false); phone.dispose() }
    }

    private companion object {
        const val SEEDS = 40
        const val STEPS = 30
    }
}
