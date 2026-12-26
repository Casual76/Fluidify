// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.testing

import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.Gateway
import dev.lelonio.square.data.GatewayPage
import dev.lelonio.square.data.HomeShelf
import dev.lelonio.square.data.SearchItem
import dev.lelonio.square.nativecore.NativeBridge
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * What Home, the Library and the playlists read, from accounts a test makes up, over a network it holds in its hand.
 *
 * It also counts: how many times each thing was read, and whether the same thing was ever read twice at once by the
 * same account. Who asks is written on the question ([Turns]): the engine has one session, and what an account asked
 * for a moment before it was changed is answered, like the next one's, under the name of the new one.
 */
internal object MadeUpSpotify {
    class Account(val id: String) {
        val playlists = CopyOnWriteArrayList<CatalogPlaylist>()
        val albums = CopyOnWriteArrayList<CatalogPlaylist>()
        val artists = CopyOnWriteArrayList<SearchItem>()
        val shelves = CopyOnWriteArrayList<HomeShelf>()
        val friends = CopyOnWriteArrayList<String>()
        val songs = ConcurrentHashMap<String, List<CatalogTrack>>()
        val collection get() = "spotify:user:$id:collection"

        /** Every address and name of this account carries its [id], so a page can tell whose it is. */
        fun fill(size: Int = 3): Account {
            repeat(size) { n -> addPlaylist("p$n") }
            repeat(2) { n ->
                val uri = "spotify:album:$id-a$n"
                albums += CatalogPlaylist(uri, "Album $id a$n", "https://covers.test/$id-a$n")
                songs[uri] = songsOf("a$n")
                artists += SearchItem("spotify:artist:$id-r$n", "Artist $id r$n", "", "https://covers.test/$id-r$n")
            }
            shelves += HomeShelf("Made for $id", listOf(
                CatalogPlaylist("spotify:playlist:$id-mix", "Mix $id", "https://covers.test/$id-mix")))
            songs[collection] = songsOf("liked")
            return this
        }

        fun addPlaylist(name: String): CatalogPlaylist {
            val row = CatalogPlaylist("spotify:playlist:$id-$name", "Playlist $id $name", coverOf("$id-$name").takeUnless { bare }, owner = id, editable = true)
            playlists += row
            songs[row.uri] = songsOf(name)
            return row
        }

        private fun songsOf(list: String) = (1..5).map {
            CatalogTrack("spotify:track:$id-$list-$it", "Song $id $list $it", "Artist $id", artworkUrl = "https://covers.test/$id-$list")
        }
    }

    private val accounts = ConcurrentHashMap<String, Account>()
    @Volatile var session: String? = null
    /** The network, as Spotify's own requests find it. */
    @Volatile var reachable = true
    /** How long an answer takes. */
    @Volatile var slowMs = 0L
    /** The playlists added have no cover chosen by hand: Spotify gives theirs one at a time, each after [coverMs]. */
    @Volatile var bare = false
    @Volatile var coverMs = 0L
    fun coverOf(name: String) = "https://covers.test/$name"
    /** What Spotify does not answer, with the session alive and well. */
    @Volatile var failing: Set<String> = emptySet()
    /** How many songs come at a time. */
    @Volatile var songsAtOnce = Int.MAX_VALUE

    // What a Spotify that answers can still leave out of a list. The songs are all in it, every time.
    /** «That is all», after so many of these songs; the count it gives is the true one. */
    @Volatile var cutShort: Map<String, Int> = emptyMap()
    /** The gateway says nothing of these; the engine does. */
    @Volatile var mute: Set<String> = emptySet()
    /** How many names the engine reads before the network goes: the others it leaves out (native/src/catalog.rs). */
    @Volatile var names = Int.MAX_VALUE
    /** Songs that come with no data at all, with their address beside, and that are not to be played here. */
    @Volatile var noData: Set<String> = emptySet()
    @Volatile var addressBeside = false
    @Volatile var notHere: Set<String> = emptySet()
    /** Entries that are no songs, at the end of these lists: podcasts and local files. */
    @Volatile var others: Map<String, Int> = emptyMap()
    /** The engine takes a download off the phone. */
    @Volatile var records: Map<String, Int> = emptyMap()
    @Volatile var removed: (String) -> Unit = {}
    /** Called as each question reaches Spotify, on its own thread. */
    @Volatile var asked: (String) -> Unit = {}
    /** Called as a change reaches Spotify, and once it has taken it: where the network may go. */
    @Volatile var writing: () -> Unit = {}
    @Volatile var written: () -> Unit = {}
    /** Called as the engine's session is taken for a request, on the request's thread: where the account may change. */
    @Volatile var taking: () -> Unit = {}
    private val taken = ThreadLocal<String?>()
    /** The engine's own scope: what is sent in it goes with the session of when it was opened (native/src/engine.rs). */
    fun take(): AutoCloseable {
        taking()
        val before = taken.get()
        taken.set(session)
        return AutoCloseable { taken.set(before) }
    }
    /** Every change that left the app. */
    val changes = AtomicInteger()

    private val asker = ThreadLocal<Any?>()
    /** The app's own turns, with the account written on what is asked in them. */
    class Turns : dev.lelonio.square.ui.requests.ReadTurns() {
        private val named = ConcurrentHashMap<Pair<Any, String>, dev.lelonio.square.ui.requests.OneAtATime>()
        override fun of(owner: Any, what: String) = named.getOrPut(accountOf(owner) to what) { Turn(accountOf(owner)) }
    }
    private class Turn(private val account: Any) : dev.lelonio.square.ui.requests.OneAtATime() {
        override suspend fun <T> run(read: suspend () -> T): T = super.run { withContext(asker.asContextElement(account)) { read() } }
    }

    private val under = ConcurrentHashMap<String, AtomicInteger>()
    private val answering = ConcurrentHashMap<String, AtomicInteger>()
    private val done = ConcurrentHashMap<String, AtomicInteger>()
    /** The same thing asked for while it was still being read. */
    val twiceAtOnce = CopyOnWriteArrayList<String>()
    /** The same thing asked for by two accounts, one gone and one just in: two questions, and both have to be made. */
    val acrossAccounts = CopyOnWriteArrayList<String>()

    /** Somebody is still waiting for an answer. */
    val busy: Boolean get() = under.values.any { it.get() > 0 }

    fun account(id: String): Account = accounts.getOrPut(id) { Account(id).fill() }
    fun reads(what: String): Int = done[what]?.get() ?: 0
    fun allReads(): Map<String, Int> = done.mapValues { it.value.get() }.toSortedMap()

    fun reset() {
        accounts.clear(); done.clear(); under.clear(); twiceAtOnce.clear(); answering.clear(); acrossAccounts.clear()
        session = null; reachable = true; slowMs = 0; bare = false; coverMs = 0; failing = emptySet(); songsAtOnce = Int.MAX_VALUE; asked = {}
        cutShort = emptyMap(); mute = emptySet(); names = Int.MAX_VALUE; noData = emptySet(); addressBeside = false; notHere = emptySet(); others = emptyMap(); removed = {}; writing = {}; written = {}; taking = {}; changes.set(0)
    }

    fun <T> read(what: String, answer: (Account) -> T): T {
        // Of one account: what was being read for the one before is nobody's business.
        val reading = under.getOrPut("${asker.get() ?: session}/$what") { AtomicInteger() }
        val here = answering.getOrPut("$session/$what") { AtomicInteger() }
        val twiceHere = here.incrementAndGet() > 1
        if (reading.incrementAndGet() > 1) twiceAtOnce += what else if (twiceHere) acrossAccounts += what
        done.getOrPut(what) { AtomicInteger() }.incrementAndGet()
        try {
            asked(what)
            if (!reachable || what in failing) throw IOException("no network")
            val whose = session ?: throw IOException("no session")
            if (slowMs > 0) Thread.sleep(slowMs)
            if (!reachable) throw IOException("the network went away")
            return answer(account(whose))
        } finally { reading.decrementAndGet(); here.decrementAndGet() }
    }

    fun write(change: (Account) -> Unit) {
        changes.incrementAndGet()
        writing()
        if (!reachable) throw IOException("no network")
        change(account(taken.get() ?: session ?: throw IOException("no session")))
        written()
        if (!reachable) throw IOException("the network went before the answer")
    }

    fun songNamed(uri: String): CatalogTrack? = accounts.values.firstNotNullOfOrNull { account ->
        account.songs.values.firstNotNullOfOrNull { songs -> songs.firstOrNull { it.uri == uri } }
    }
}

/** The engine's half. */
@Implements(NativeBridge::class)
internal class EnginePages {
    @Implementation fun isConnected(): Boolean = connected()
    @Implementation fun isOffline(): Boolean = !connected()
    @Implementation fun isConnecting(): Boolean = false
    @Implementation fun collectionUri(): String = MadeUpSpotify.session?.let { "spotify:user:$it:collection" }.orEmpty()
    @Implementation fun reconnect(force: Boolean) { reconnections.incrementAndGet() }
    @Implementation fun rootlist(): String = MadeUpSpotify.read("library") { account ->
        buildJsonArray { account.playlists.forEach { row ->
            addJsonObject {
                put("uri", row.uri); put("name", row.name); put("artworkUrl", row.artworkUrl)
                put("owner", row.owner); put("canEdit", row.editable)
            }
        } }.toString()
    }
    @Implementation fun contextTracks(contextUri: String): String = MadeUpSpotify.read("songs:$contextUri") { account ->
        addresses?.invoke(contextUri)
        JsonArray(account.songs[contextUri].orEmpty().map { JsonPrimitive(it.uri) }).toString()
    }
    @Implementation fun tracksMetadata(urisJson: String): String {
        val uris = kotlinx.serialization.json.Json.parseToJsonElement(urisJson) as JsonArray
        return buildJsonArray { uris.mapNotNull { MadeUpSpotify.songNamed((it as JsonPrimitive).content) }.take(MadeUpSpotify.names).forEach { song ->
            addJsonObject { put("uri", song.uri); put("name", song.name); put("artist", song.artist); put("artworkUrl", song.artworkUrl); song.artistUri?.let { put("artistUri", it) } }
        } }.toString()
    }
    @Implementation fun playlistCover(uri: String): String {
        if (!MadeUpSpotify.bare) return "null"
        Thread.sleep(MadeUpSpotify.coverMs)
        if (!MadeUpSpotify.reachable) throw IOException("no network")
        return "\"${MadeUpSpotify.coverOf(uri.substringAfterLast(':'))}\""
    }
    @Implementation fun removeDownload(trackUri: String) = MadeUpSpotify.removed(trackUri)
    @Implementation fun playlistName(uri: String): String = "null"
    @Implementation fun homeFeed(timeZone: String, language: String, hash: String, appVersion: String): String =
        MadeUpSpotify.read("home") { account ->
            buildJsonObject { putJsonObject("data") { putJsonObject("home") { putJsonObject("sectionContainer") {
                putJsonObject("sections") { putJsonArray("items") { account.shelves.forEach { shelf ->
                    addJsonObject {
                        putJsonObject("data") { put("__typename", "HomeGenericSectionData")
                            putJsonObject("title") { put("transformedLabel", shelf.title) } }
                        putJsonObject("sectionItems") { putJsonArray("items") { shelf.items.forEach { item ->
                            addJsonObject {
                                put("uri", item.uri)
                                putJsonObject("content") { putJsonObject("data") {
                                    put("__typename", "Playlist"); put("name", item.name)
                                } }
                            }
                        } } }
                    }
                } } }
            } } } }.toString()
        }
    @Implementation fun setInRootlist(playlistUri: String, keep: Boolean) = MadeUpSpotify.write { account ->
        if (!keep) account.playlists.removeIf { it.uri == playlistUri }
        else if (account.playlists.none { it.uri == playlistUri }) {
            account.playlists.add(0, CatalogPlaylist(playlistUri, "Playlist ${playlistUri.substringAfterLast(':')}", null, account.id, true))
        }
    }
    /** The gateway's changes; what it is only asked, [GatewayPages] answers, and the rest gets no answer. */
    @Implementation fun gatewayQuery(operation: String, hash: String, variables: String, language: String, appVersion: String): String? {
        val sent = org.json.JSONObject(variables)
        fun all(name: String) = sent.getJSONArray(name).let { list -> List(list.length()) { list.getString(it) } }
        when (operation) {
            "addToLibrary", "removeFromLibrary" -> MadeUpSpotify.write { account -> for (uri in all("libraryItemUris")) {
                val keep = operation == "addToLibrary"
                account.albums.removeIf { it.uri == uri }; account.artists.removeIf { it.uri == uri }
                if (keep && ":album:" in uri) account.albums += CatalogPlaylist(uri, "Album ${uri.substringAfterLast(':')}", null)
                if (keep && ":artist:" in uri) account.artists += SearchItem(uri, "Artist ${uri.substringAfterLast(':')}", "", null)
            } }
            "followUsers", "unfollowUsers" -> MadeUpSpotify.write { account ->
                account.friends.removeAll(all("usernames").toSet())
                if (operation == "followUsers") account.friends += all("usernames")
            }
            else -> return null
        }
        return """{"data":{}}"""
    }
    @Implementation fun setPlaylistName(uri: String, name: String) = MadeUpSpotify.write { account ->
        account.playlists.replaceAll { if (it.uri == uri) it.copy(name = name) else it }
    }
    /** Made here in the library and with its name at once: the engine does it in three steps. */
    @Implementation fun createPlaylist(name: String): String = "spotify:playlist:made-$name".also { uri ->
        MadeUpSpotify.write { account -> account.playlists.add(0, CatalogPlaylist(uri, name, null, account.id, true)) }
    }
    @Implementation fun keepNewPlaylist(playlistUri: String, public: Boolean) = Unit
    /** At the end of the list, in the library of whose session this goes with. */
    @Implementation fun addToPlaylist(playlistUri: String, trackUri: String) = MadeUpSpotify.write { account ->
        account.songs[playlistUri] = account.songs[playlistUri].orEmpty() + CatalogTrack(trackUri, "Song ${trackUri.substringAfterLast(':')}", "")
    }

    companion object {
        var connected: () -> Boolean = { true }
        /** Before the engine gives a list's addresses. */
        @Volatile var addresses: ((String) -> Unit)? = null
        val reconnections = AtomicInteger()
    }
}

/** What the gateway is asked. Like the real one it answers null when it cannot answer; its changes are the real one's ([EnginePages.gatewayQuery]). */
@Implements(Gateway::class)
internal class GatewayPages {
    private suspend fun <T> ask(what: String, answer: (MadeUpSpotify.Account) -> T): T? =
        if (what in MadeUpSpotify.mute) null else withContext(Dispatchers.IO) { try { MadeUpSpotify.read(what, answer) } catch (_: IOException) { null } }

    @Implementation suspend fun savedAlbums(most: Int, cut: () -> Unit): List<CatalogPlaylist>? = ask("albums") { it.albums.toList() }
    @Implementation suspend fun followedArtists(most: Int, cut: () -> Unit): List<SearchItem>? = ask("artists") { it.artists.toList() }
    @Implementation suspend fun savedTracks(offset: Int): GatewayPage? = ask("songs:collection") { page("songs:collection", it.songs[it.collection].orEmpty(), offset) }
    @Implementation suspend fun playlistTracks(uri: String, offset: Int): GatewayPage? = ask("songs:$uri") { page("songs:$uri", it.songs[uri].orEmpty(), offset) }
    @Implementation suspend fun inLibrary(uris: List<String>): List<Boolean>? = null
    @Implementation suspend fun browsePage(uri: String): String? = null
    @Implementation suspend fun recents(limit: Int): String? = null
    /** The records of [MadeUpSpotify.records], each with how many songs it says it has. */
    @Implementation suspend fun artistDiscography(artistUri: String, shelf: String, offset: Int, limit: Int): String? = ask("discography") {
        """{"data":{"artistUnion":{"__typename":"Artist","discography":{"${shelf.lowercase()}":{"totalCount":1,"items":[${
            if (shelf != "Singles") "" else MadeUpSpotify.records.entries.joinToString(",") { (uri, songs) -> """{"releases":{"items":[{"uri":"$uri","name":"Record","tracks":{"totalCount":$songs}}]}}""" }}]}}}}}"""
    }
    @Implementation suspend fun artistOverview(artistUri: String): String? = null
    @Implementation suspend fun topContent(timeRange: String, artists: Int, tracks: Int): String? = ask("top:$timeRange") { account ->
        """{"data":{"me":{"profile":{"topArtists":{"items":[{"data":{"__typename":"Artist","uri":"spotify:artist:${account.id}-top",
        "profile":{"name":"Top ${account.id}"}}}]},"topTracks":{"items":[{"data":{"__typename":"Track","uri":"spotify:track:${account.id}-top",
        "name":"Top song ${account.id}","artists":{"items":[{"uri":"spotify:artist:${account.id}-top","profile":{"name":"Top ${account.id}"}}]},
        "duration":{"totalMilliseconds":200000}}}]}}}}}"""
    }

    /** In Spotify's own words, and read by the app's own readers. */
    private fun page(what: String, songs: List<CatalogTrack>, offset: Int): GatewayPage {
        val entries = songs.map(::entry) + List(MadeUpSpotify.others[what] ?: 0) {
            if (it % 2 == 0) """{"__typename":"EpisodeOrChapterResponseWrapper","data":{"__typename":"Episode","uri":"spotify:episode:$it","name":"Talk"}}"""
            else """{"__typename":"LocalTrackResponseWrapper","data":{"__typename":"LocalTrack","uri":"spotify:local:a:b:c:$it","name":"File"}}"""
        }
        val end = MadeUpSpotify.cutShort[what] ?: entries.size
        val some = entries.take(end).drop(offset).take(MadeUpSpotify.songsAtOnce)
        val next = (offset + some.size).takeIf { it < end }
        val read = if (what == "songs:collection") dev.lelonio.square.data.SavedTracks.parse("""{"data":{"me":{"library":{"tracks":
            {"totalCount":${entries.size},"pagingInfo":{"nextOffset":$next},"items":[${some.joinToString(",") { """{"track":$it}""" }}]}}}}}""")!!
        else dev.lelonio.square.data.PlaylistContents.parse("""{"data":{"playlistV2":{"content":{"totalCount":${entries.size},
            "pagingInfo":{"offset":$offset},"items":[${some.joinToString(",") { """{"itemV2":$it}""" }}]}}}}""")!!
        // The songs themselves are the made-up ones, whole: what is read here is which came, and how.
        val rows = read.rows.map { row -> row.copy(track = row.track?.let { songs.first { song -> song.uri == row.uri } }) }
        return read.copy(tracks = rows.mapNotNull { it.track }, rows = rows)
    }

    private fun entry(song: CatalogTrack): String {
        val name = org.json.JSONObject.quote(song.name)
        val address = if (MadeUpSpotify.addressBeside) "\"_uri\":\"${song.uri}\"," else ""
        if (song.uri in MadeUpSpotify.noData) return """{"__typename":"TrackResponseWrapper",$address"data":null}"""
        return """{"__typename":"TrackResponseWrapper","data":{"uri":"${song.uri}","name":$name,
            "playability":{"playable":${song.uri !in MadeUpSpotify.notHere}}}}"""
    }
}
