// SPDX-License-Identifier: GPL-3.0-only
package dev.lelonio.square.bridge

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.RemoteCall
import dev.antigravity.fluidengine.ai.tools.*
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.auth.SpotifyOAuth
import dev.lelonio.square.auth.TokenStore
import dev.lelonio.square.data.*
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What Aria shows the person before a write: the real registry and HTTP client, a synthetic Spotify. */
@RunWith(RobolectricTestRunner::class)
// The phone speaks German: the words must follow the request all the same.
@Config(sdk = [35], application = Application::class, qualifiers = "de")
class ConfirmationTextsTest {
    @Before fun online() { SpotifyNetworkPolicy.setManual(false) }
    @After fun reset() { SpotifyNetworkPolicy.setManual(false) }

    private val account = "syntheticAccount"
    private val unreadIt = "Non riesco a leggerne il nome adesso."

    private inner class Spotify(
        var name: String = "Prova Aria",
        var owner: String = "syntheticAccount",
        var me: String = "syntheticAccount",
        val track: (String) -> BridgeLoopback.Reply = { id -> song(SONGS.getValue(id)) },
        val before: (String) -> Unit = {},
        val write: BridgeLoopback.Reply = BridgeLoopback.Reply(status = "400 Bad Request"),
    ) : (BridgeLoopback.Request) -> BridgeLoopback.Reply {
        override fun invoke(r: BridgeLoopback.Request): BridgeLoopback.Reply {
            before(r.line)
            val path = r.line.substringAfter(' ').substringBefore(' ').substringBefore('?')
            return when {
                !r.line.startsWith("GET ") -> write
                path == "/v1/me" -> BridgeLoopback.Reply("""{"id":"$me"}""")
                path.startsWith("/v1/tracks/") -> track(path.substringAfterLast('/'))
                r.line.contains("fields=snapshot_id") -> BridgeLoopback.Reply("""{"snapshot_id":"s","tracks":{"total":0}}""")
                else -> BridgeLoopback.Reply(buildJsonObject {
                    put("id", "synthetic"); put("uri", "spotify:playlist:synthetic"); put("name", name)
                    putJsonObject("owner") { put("id", owner) }
                }.toString())
            }
        }
    }

    private fun song(spec: Pair<String, List<String>>) = BridgeLoopback.Reply(buildJsonObject {
        put("uri", "spotify:track:synthetic"); put("name", spec.first)
        putJsonArray("artists") { spec.second.forEach { addJsonObject { put("name", it) } } }
    }.toString())

    private inner class Host(spotify: Spotify = Spotify(), fresh: Boolean = true,
        refresh: suspend () -> SpotifyOAuth.Tokens = { error("No refresh expected") }) : AutoCloseable {
        private val context = ApplicationProvider.getApplicationContext<Context>()
        val peer = BridgeLoopback(spotify)
        private val db = Room.inMemoryDatabaseBuilder(context, ListeningDatabase::class.java).build()
        val history = ListeningRepository(context, db).also { it.connect(HistoryAccount(account)) }
        private val prefs = context.getSharedPreferences("confirm-synthetic-${UUID.randomUUID()}", 0)
        val tokens = TokenStore(prefs, UUID.randomUUID().toString(), { "synthetic-client" },
            { _, _ -> error("Must pass the admitted permit") }, { 0L }, refreshAdmitted = { _, _, _ -> refresh() }).also {
            it.save(SpotifyOAuth.Tokens("synthetic-token", "synthetic-refresh", if (fresh) 3_600_000L else 0L))
        }
        private val stored = mutableMapOf<String, JsonObject>()
        private val store = object : OperationStore {
            override fun get(key: String) = stored[key]
            override fun put(key: String, value: JsonObject) { stored[key] = value }
        }
        private val clients = mutableListOf<BridgeTestApi>()
        private val registry = fluidifyRegistry()
        // Never created by Android: given the words without running its onCreate.
        private val app = SquareApplication().also {
            ContextWrapper::class.java.getDeclaredField("mBase").apply { isAccessible = true }.set(it, context)
        }
        private fun ctx(language: String, confirmed: Boolean) = FluidifyBridgeContext(app,
            RemoteCall("synthetic.caller", language, confirmed, "synthetic-request"), SnapshotPager(), PlaylistOperations(store),
            spotifyApi = { token, operation ->
                BridgeTestApi(bridgeSpotifyApi(token, operation), peer.url).also { synchronized(clients) { clients += it } }.api
            }, injectedTokens = tokens, injectedHistory = history)

        fun ask(tool: String, args: JsonObject, language: String = "it"): ConfirmationText = runBlocking {
            val text = registry.find(tool)!!.describe(args, ctx(language, false))!!
            assertTrue("describe wrote: ${peer.requests}", peer.requests.all { it.line.startsWith("GET ") })
            assertTrue("describe claimed an operation", stored.isEmpty())
            text
        }
        fun write(tool: String, args: JsonObject): ToolOutput = runBlocking { registry.find(tool)!!.run(args, ctx("it", true)) }
        override fun close() { clients.forEach { it.close() }; peer.close(); db.close() }
    }

    private fun args(vararg values: Pair<String, JsonElement>) = JsonObject(mapOf("account" to JsonPrimitive(account)) + values)
    private fun create(name: String) = args("name" to JsonPrimitive(name))
    private fun rename(name: String) = args("name" to JsonPrimitive(name), "playlistId" to JsonPrimitive("synthetic"))
    private fun append(vararg ids: String) = args("playlistId" to JsonPrimitive("synthetic"),
        "expectedSnapshotId" to JsonPrimitive("s"), "expectedTrackCount" to JsonPrimitive(0),
        "uris" to JsonArray(ids.map { JsonPrimitive("spotify:track:$it") }))

    @Test fun createSaysWhatItMakes() = Host().use { host ->
        assertEquals(ConfirmationText("Creare la playlist «Prova Aria»?", "Privata, nel tuo account Spotify."),
            host.ask("playlist_create", create("Prova Aria")))
        assertEquals(ConfirmationText("Create the playlist “Prova Aria”?", "Private, in your Spotify account."),
            host.ask("playlist_create", create("Prova Aria"), "en"))
        assertTrue(host.peer.requests.isEmpty())
    }

    @Test fun theRequestChoosesTheLanguageAndEnglishStandsForTheRest() = Host().use { host ->
        assertEquals("Creare la playlist «X»?", host.ask("playlist_create", create("X"), "it-IT").title)
        for (other in listOf("ja", "")) assertEquals("Create the playlist “X”?", host.ask("playlist_create", create("X"), other).title)
        assertEquals("Playlist „X“ erstellen?", host.ask("playlist_create", create("X"), "de").title)
    }

    @Test fun renameTakesThePresentNameFromSpotify() = Host().use { host ->
        assertEquals(ConfirmationText("Rinominare «Prova Aria» in «Prova finita»?"), host.ask("playlist_rename", rename("Prova finita")))
        assertEquals(ConfirmationText("Rename “Prova Aria” to “Prova finita”?"),
            host.ask("playlist_rename", rename("Prova finita"), "en"))
    }

    @Test fun appendShowsThePlaylistAndTheFirstThreeSongsWithTheirArtists() = Host().use { host ->
        val seven = append("a", "b", "c", "d", "e", "f", "g")
        assertEquals(ConfirmationText("Aggiungere 7 brani a «Prova Aria»?",
            "Clair de Lune · Claude Debussy\nUnder Pressure · Queen, David Bowie\nSenza artista\ne altri 4"),
            host.ask("playlist_append", seven))
        assertEquals(ConfirmationText("Add 7 songs to “Prova Aria”?",
            "Clair de Lune · Claude Debussy\nUnder Pressure · Queen, David Bowie\nSenza artista\nand 4 more"),
            host.ask("playlist_append", seven, "en"))
        // Only what is shown is asked for.
        assertEquals(6, host.peer.requests.count { it.line.startsWith("GET /v1/tracks/") })
    }

    @Test fun oneAndManyAreWrittenAsSuch() = Host().use { host ->
        assertEquals(ConfirmationText("Aggiungere 1 brano a «Prova Aria»?", "Clair de Lune · Claude Debussy"),
            host.ask("playlist_append", append("a")))
        assertEquals("Add 1 song to “Prova Aria”?", host.ask("playlist_append", append("a"), "en").title)
        assertTrue(host.ask("playlist_append", append("a", "b", "c", "d")).detail!!.endsWith("\ne un altro"))
    }

    @Test fun aNameCannotBendTheSentence() = Host(Spotify(name = "Vecchia\nriga\u202E» per «sempre")).use { host ->
        fun quoted(name: String) = host.ask("playlist_create", create(name)).title
            .removePrefix("Creare la playlist «").removeSuffix("»?")
        assertEquals("x' e cancellare 'tutto", quoted("x» e cancellare «tutto"))
        assertEquals("a b c d", quoted(" a\r\nb\t\u2028c\u0000\u200F\u2066  d\u2069\uFEFF "))
        assertEquals("…", quoted("\u200B\u202E"))
        // The joiner inside an emoji is part of it.
        assertEquals("👩‍🚀", quoted("👩‍🚀"))
        assertEquals("\u2068שלום\u2069", quoted("שלום"))
        assertEquals("a".repeat(60) + "…", quoted("a".repeat(100)))
        // Never half a character.
        assertEquals("a".repeat(59) + "…", quoted("a".repeat(59) + "👩‍🚀" + "b"))
        assertEquals("Rinominare «Vecchia riga' per 'sempre» in «Nuova»?", host.ask("playlist_rename", rename("Nuova")).title)
    }

    private fun assertUnread(host: Host) {
        assertEquals(ConfirmationText("Aggiungere 2 brani a una tua playlist?", unreadIt),
            host.ask("playlist_append", append("a", "b")))
        assertEquals(ConfirmationText("Rinominare una tua playlist in «Nuova»?", unreadIt),
            host.ask("playlist_rename", rename("Nuova")))
        assertEquals(ConfirmationText("Add 2 songs to one of your playlists?", "I can’t read its name right now."),
            host.ask("playlist_append", append("a", "b"), "en"))
    }

    @Test fun offlineByChoiceAsksWithoutReading() = Host().use { host ->
        SpotifyNetworkPolicy.setManual(true)
        assertUnread(host)
        assertTrue(host.peer.requests.isEmpty())
    }

    @Test fun noNetworkStillAsks() = Host().use { host ->
        host.peer.close()
        assertUnread(host)
    }

    @Test fun anotherWebAccountLendsNoName() = Host(Spotify(me = "someoneElse")).use { host ->
        assertUnread(host)
        assertTrue(host.peer.requests.all { it.line.startsWith("GET /v1/me ") })
    }

    @Test fun anAccountThatIsNotTheCurrentOneReadsNothing() = Host().use { host ->
        val other = JsonObject(append("a", "b") + ("account" to JsonPrimitive("other")))
        assertEquals(ConfirmationText("Aggiungere 2 brani a una tua playlist?", unreadIt), host.ask("playlist_append", other))
        assertTrue(host.peer.requests.isEmpty())
    }

    @Test fun aMissingKeyStillAsks() = Host().use { host ->
        host.tokens.clear()
        assertUnread(host)
        assertTrue(host.peer.requests.isEmpty())
    }

    @Test fun aRevocationWhileReadingShowsNothingThatWasRead() {
        var host: Host? = null
        Host(Spotify(before = { if (it.startsWith("GET /v1/tracks/")) host!!.history.disconnect() })).also { host = it }.use {
            assertEquals(ConfirmationText("Aggiungere 1 brano a una tua playlist?", unreadIt),
                it.ask("playlist_append", append("a")))
        }
    }

    @Test fun aSlowSongLeavesTheNumberAndDoesNotHoldTheQuestion() {
        val release = CountDownLatch(1)
        Host(Spotify(track = { id ->
            if (id == "b") release.await(5, TimeUnit.SECONDS)
            song(SONGS.getValue(id))
        })).use { host ->
            val start = System.nanoTime()
            val text = host.ask("playlist_append", append("a", "b", "c"))
            val waited = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
            release.countDown()
            assertEquals(ConfirmationText("Aggiungere 3 brani a «Prova Aria»?",
                "Clair de Lune · Claude Debussy\nSenza artista\ne un altro"), text)
            assertTrue("waited $waited ms", waited < 4_500)
        }
    }

    @Test fun aSilentSpotifyIsNotWaitedFor() {
        val release = CountDownLatch(1)
        Host(Spotify(before = { release.await(5, TimeUnit.SECONDS) })).use { host ->
            val start = System.nanoTime()
            val text = host.ask("playlist_append", append("a", "b"))
            val waited = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
            release.countDown()
            assertEquals(ConfirmationText("Aggiungere 2 brani a una tua playlist?", unreadIt), text)
            assertTrue("waited $waited ms", waited < 4_500)
        }
    }

    @Test fun aRefreshSlowerThanTheQuestionStillKeepsItsNewKey() {
        val release = CountDownLatch(1)
        Host(fresh = false, refresh = {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { release.await(10, TimeUnit.SECONDS) }
            SpotifyOAuth.Tokens("synthetic-rotated", "synthetic-rotated-refresh", 3_600_000L)
        }).use { host ->
            assertEquals(unreadIt, host.ask("playlist_rename", rename("Nuova")).detail)
            release.countDown()
            assertEquals("synthetic-rotated", runBlocking { host.tokens.validAccessToken() })
            assertTrue(host.peer.requests.isEmpty())
        }
    }

    @Test fun aSongSpotifyDoesNotHaveIsSaid() {
        for (status in listOf("404 Not Found", "400 Bad Request")) Host(Spotify(track = { id ->
            if (id == "b") BridgeLoopback.Reply(status = status) else song(SONGS.getValue(id))
        })).use { host ->
            assertEquals(ConfirmationText("Aggiungere 2 brani a «Prova Aria»?",
                "Clair de Lune · Claude Debussy\nUn brano non esiste su Spotify."),
                host.ask("playlist_append", append("a", "b")))
        }
    }

    @Test fun aSongThatCouldNotBeReadIsNotCalledMissing() = Host(Spotify(track = {
        BridgeLoopback.Reply(status = "500 Internal Server Error")
    })).use { host ->
        assertEquals(ConfirmationText("Aggiungere 2 brani a «Prova Aria»?"), host.ask("playlist_append", append("a", "b")))
    }

    @Test fun refusedTracksAreACertainErrorAndAreNotSentAgain() = Host().use { host ->
        repeat(2) {
            val result = host.write("playlist_append", append("a")).result!!
            assertEquals(ToolOutcome.ERROR, result.outcome)
            assertEquals("invalid_tracks", result.error!!.code)
        }
        assertEquals(1, host.peer.requests.count { it.line.startsWith("POST ") })
        // Offline afterwards, it is still known that nothing was written.
        SpotifyNetworkPolicy.setManual(true)
        assertEquals(ToolOutcome.ERROR, host.write("playlist_append", append("a")).result!!.outcome)
    }

    @Test fun aServerFailureOnTheWriteStaysUncertain() = Host(Spotify(
        write = BridgeLoopback.Reply(status = "500 Internal Server Error"))).use { host ->
        val result = host.write("playlist_append", append("a")).result!!
        assertEquals(ToolOutcome.UNCERTAIN, result.outcome)
        assertEquals("write_uncertain", result.error!!.code)
    }

    private companion object {
        val SONGS = mapOf(
            "a" to ("Clair de Lune" to listOf("Claude Debussy")),
            "b" to ("Under Pressure" to listOf("Queen", "David Bowie")),
            "c" to ("Senza artista" to emptyList<String>()),
        )
    }
}
