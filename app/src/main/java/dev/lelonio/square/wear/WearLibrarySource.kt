@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.wear

import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.backend.SearchLabels
import dev.lelonio.square.data.CatalogPlaylist
import dev.lelonio.square.data.AccountLocalDataCoordinator.Access
import dev.lelonio.square.data.AccountRequestCache
import dev.lelonio.square.data.writeDownloadIndexAtomically
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.TrackList
import dev.lelonio.square.data.SpotifyHome
import dev.lelonio.square.nativecore.NativeBridge
import dev.pampa.fluidify.wear.protocol.ContextPage
import dev.pampa.fluidify.wear.protocol.LibraryItem
import dev.pampa.fluidify.wear.protocol.LibraryKind
import dev.pampa.fluidify.wear.protocol.LibraryPage
import dev.pampa.fluidify.wear.protocol.LibrarySection
import dev.pampa.fluidify.wear.protocol.LibraryShelf
import dev.pampa.fluidify.wear.protocol.artKeyOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Some of the saved albums or followed artists came, and not all: neither the list nor a reason to ask for a key. */
internal class LibraryCut : java.io.IOException("the library stopped half way")

private fun halfRead(): Unit = throw LibraryCut()

/**
 * The phone's library, read the way the phone's own screens read it, without a screen.
 *
 * Home through Spotify's gateway (the same feed the home screen shows), the
 * playlists and Liked Songs through the backend, albums and artists through the
 * gateway too, with the listener's own Web API app behind it when they have set
 * one up (CA-7), downloads from the download index, which needs no network at all.
 */
class WearLibrarySource internal constructor(
    private val app: SquareApplication,
    private val accounts: dev.lelonio.square.data.AccountLocalDataCoordinator,
    private val downloadStore: () -> dev.lelonio.square.data.DownloadStore = { app.downloads },
    private val engineUp: suspend () -> Boolean = { app.wearBridge.engineReady(ENGINE_WAIT_MS) },
    private val albumsOf: suspend () -> List<CatalogPlaylist>? = { app.gateway.savedAlbums(SECTION_ROWS, ::halfRead) },
    private val artistsOf: suspend () -> List<dev.lelonio.square.data.SearchItem>? = { app.gateway.followedArtists(SECTION_ROWS, ::halfRead) },
    /** The watch says it keeps this one and has nothing of it yet. */
    private val stillEmpty: suspend (uri: String) -> Boolean = { app.wearBridge.watchDownloads.hasNothingOf(it) },
    /** How many songs Spotify says an album has, from a page that is not the one its songs are read from; null when it does not say. */
    private val albumSize: suspend (uri: String, artistUri: String) -> Int? = { uri, artist -> app.gateway.albumSize(uri, artist) },
    /** This list was read whole for the first time, in more than one answer: the watch is to ask for it once more. */
    private val askAgain: (uri: String) -> Unit = { app.wearBridge.watchDownloads.askAgain(it) },
    /** The time of day, which is still the same clock after the phone was turned off. */
    private val clock: () -> Long = System::currentTimeMillis,
    private val songsIn: suspend (uri: String) -> TrackList = { app.spotifyBackend.songsIn(it) },
) {
    constructor(app: SquareApplication) : this(app, app.accountLocalData)

    private val downloads get() = downloadStore()
    private val contextsLock = Mutex()
    private val contexts = AccountRequestCache<Pair<Long, TrackList>>(accounts)

    /**
     * The watch's Home: the listener's pins on top, then what they played lately, then what they
     * opened lately ([WatchHome.top]); then Spotify's playlists made for them ([WatchHome.madeForYou]);
     * then Spotify's own home shelves, without the rows already shown above.
     *
     * The engine is woken first: the gateway and the playlist list both go through it, and a
     * listener service that woke the process for this question has not started it — which is how
     * the watch's Home used to come back half empty. If it is not up in time, the last Home this
     * phone answered stands in, with today's pins.
     */
    suspend fun home(access: Access): LibraryPage = withContext(Dispatchers.IO) {
        accounts.use(access) { Unit }
        if (!accounts.isOnlineCurrent(access)) {
            return@withContext cachedHome(access) ?: section(access, LibrarySection.DOWNLOADS)
        }
        if (!engineReady(access)) return@withContext cachedHome(access) ?: section(access, LibrarySection.DOWNLOADS)
        accounts.requireOnline(access)
        val keys = app.pathfinderKeys
        runCatching { keys.refresh() }
        val shelves = runCatching {
            SpotifyHome.parse(
                NativeBridge.homeFeed(
                    java.util.TimeZone.getDefault().id,
                    java.util.Locale.getDefault().language,
                    keys.home,
                    keys.appVersion,
                ),
            )
        }.getOrDefault(emptyList())
        accounts.requireOnline(access)
        val playlists = runCatching { app.spotifyBackend.playlists() }.getOrDefault(emptyList())
        if (shelves.isEmpty() && playlists.isEmpty()) cachedHome(access)?.let { return@withContext it }

        accounts.use(access) { Unit }
        val pinned = app.pinnedPlaylists.pinned.value
        val top = WatchHome.top(pinned, app.recentContexts.contexts.value, app.playlistOrder.order.value, playlists, HOME_TOP_ROWS)
        val fromHome = shelves.flatMap { shelf -> shelf.items.map { HomeEntry(it.uri, it.name, it.artworkUrl) } }
        val made = WatchHome.madeForYou(fromHome, playlists, rememberedMadeForYou(access, fromHome + top, playlists), MADE_FOR_YOU_ROWS)
        val shown = (top.map { it.uri } + made.map { it.uri }).toHashSet()

        val withCovers = withCovers(access, top + made)
        val page = LibraryPage(
            shelves = buildList {
                if (top.isNotEmpty()) add(LibraryShelf(title = "", items = top.map { withCovers.getValue(it.uri).toItem() }))
                if (made.isNotEmpty()) {
                    add(LibraryShelf(app.getString(R.string.watch_made_for_you), made.map { withCovers.getValue(it.uri).toItem() }))
                }
                shelves.forEach { shelf ->
                    val items = shelf.items.filter { it.uri !in shown }.take(SHELF_ITEMS).map { it.toItem() }
                    if (items.isNotEmpty()) add(LibraryShelf(title = shelf.title, items = items))
                }
            },
        )
        saveHome(access, page)
        page
    }

    /** Starts the phone's engine if it is not running, and waits a little for it to connect. */
    private suspend fun engineReady(access: Access): Boolean {
        accounts.requireOnline(access)
        val ready = engineUp()
        accounts.requireOnline(access)
        return ready
    }

    /**
     * The made-for-you playlists found before, and once a day a search for the two that matter
     * most when neither Spotify's home nor the library has them: Discover Weekly and Release Radar
     * are the listener's own, so their ids never change, and remembering them costs nothing.
     */
    private suspend fun rememberedMadeForYou(access: Access, seen: List<HomeEntry>, playlists: List<CatalogPlaylist>): List<HomeEntry> {
        val prefs = app.getSharedPreferences("$MADE_FOR_YOU_PREFS:${access.namespace}", android.content.Context.MODE_PRIVATE)
        val known = prefs.getString(KEY_MADE, null)?.let { saved ->
            runCatching { dev.pampa.fluidify.wear.protocol.WearCodec.json.decodeFromString(MadeList.serializer(), saved).items }.getOrNull()
        }.orEmpty().map { HomeEntry(it.uri, it.name, it.artworkUrl) }
        val present = (seen.map { it.uri } + playlists.map { it.uri } + known.map { it.uri }).filter(WatchHome::isMadeForYou)
        val hasWeekly = present.any { it.removePrefix("spotify:playlist:").startsWith("37i9dQZEVX") }
        val lastSearch = prefs.getLong(KEY_SEARCHED_AT, 0L)
        if (hasWeekly || System.currentTimeMillis() - lastSearch < SEARCH_EVERY_MS) return known
        accounts.use(access) { prefs.edit().putLong(KEY_SEARCHED_AT, System.currentTimeMillis()).commit() }
        val labels = SearchLabels(app.getString(R.string.artist), app.getString(R.string.album), app.getString(R.string.playlist))
        val found = SEARCHES.flatMap { query ->
            accounts.requireOnline(access)
            runCatching { app.spotifyBackend.search(query, labels).playlists }.getOrDefault(emptyList())
                .filter { WatchHome.isMadeForYou(it.uri) }
                .take(1)
                .map { HomeEntry(it.uri, it.title, it.artworkUrl) }
        }
        val merged = (found + known).distinctBy { it.uri }.take(MADE_FOR_YOU_ROWS)
        accounts.use(access) { prefs.edit().putString(KEY_MADE, dev.pampa.fluidify.wear.protocol.WearCodec.json.encodeToString(MadeList.serializer(), MadeList(merged.map { MadeItem(it.uri, it.name, it.artworkUrl) }))).commit() }
        return merged
    }

    /**
     * Covers for the rows that came without one. Spotify's own playlists — Discover Weekly, the
     * mixes — keep their picture on the playlist, not in the account's list of it, so those rows
     * arrived blank. Looked up once each and remembered for as long as the process lives.
     */
    private suspend fun withCovers(access: Access, entries: List<HomeEntry>): Map<String, HomeEntry> {
        var lookups = 0
        return entries.associate { entry ->
            val art = entry.artworkUrl ?: coverCache.get(access, entry.uri) ?: if (
                lookups < MAX_COVER_LOOKUPS && entry.uri.startsWith("spotify:playlist:") && noCover.get(access, entry.uri) != true
            ) {
                lookups++
                // A playlist with no cover is remembered as such too: asked again on every Home, the
                // same twelve lookups ran each time and pushed the answer past the watch's patience.
                accounts.requireOnline(access)
                runCatching { dev.lelonio.square.data.Catalog.playlistCover(entry.uri) }.getOrNull()
                    ?.also { coverCache.put(access, entry.uri, it) } ?: null.also { noCover.put(access, entry.uri, true) }
            } else {
                null
            }
            entry.uri to entry.copy(artworkUrl = art)
        }
    }

    private val coverCache = AccountRequestCache<String>(accounts)
    private val noCover = AccountRequestCache<Boolean>(accounts)
    private fun homeFile(access: Access) = java.io.File(app.filesDir, "watch-home-v2/${access.namespace}.json")

    private fun saveHome(access: Access, page: LibraryPage) = accounts.use(access) {
        val file = homeFile(access)
        file.parentFile!!.mkdirs()
        writeDownloadIndexAtomically(file, dev.pampa.fluidify.wear.protocol.WearCodec.json.encodeToString(LibraryPage.serializer(), page))
    }

    /** The last Home answered, with the pins as they are now. */
    fun cachedHome(access: Access): LibraryPage? {
        accounts.use(access) { Unit }
        val page = runCatching { dev.pampa.fluidify.wear.protocol.WearCodec.decodeOrNull(LibraryPage.serializer(), homeFile(access).readBytes()) }.getOrNull()
            ?: return null
        accounts.use(access) { Unit }
        val pinned = app.pinnedPlaylists.pinned.value.toSet()
        return page.copy(
            shelves = page.shelves.mapIndexed { index, shelf ->
                if (index != 0) shelf else shelf.copy(items = shelf.items.map { it.copy(pinned = it.uri in pinned) })
            },
        )
    }

    private fun HomeEntry.toItem() = LibraryItem(
        uri = uri,
        title = name,
        kind = when {
            uri.endsWith(":collection") -> LibraryKind.LIKED
            uri.startsWith("spotify:album:") -> LibraryKind.ALBUM
            uri.startsWith("spotify:artist:") -> LibraryKind.ARTIST
            else -> LibraryKind.PLAYLIST
        },
        artKey = artKeyOf(artworkUrl),
        artUrl = artworkUrl?.takeIf { it.startsWith("https://") },
        pinned = pinned,
    )

    @kotlinx.serialization.Serializable
    private data class MadeItem(val uri: String, val name: String, val artworkUrl: String? = null)

    @kotlinx.serialization.Serializable
    private data class MadeList(val items: List<MadeItem>)

    suspend fun section(access: Access, section: LibrarySection): LibraryPage = withContext(Dispatchers.IO) {
        accounts.use(access) { Unit }
        if (section != LibrarySection.DOWNLOADS && section != LibrarySection.RECENT) accounts.requireOnline(access)
        val page = when (section) {
            LibrarySection.PLAYLISTS -> LibraryPage(
                listOf(LibraryShelf("", app.spotifyBackend.playlists().map { it.toItem() })),
            )
            LibrarySection.ALBUMS -> kept(access, albumsOf, web = {
                app.api.savedAlbums(limit = 50).items.mapNotNull { saved ->
                    CatalogPlaylist(saved.album.uri ?: return@mapNotNull null, saved.album.name, saved.album.images.firstOrNull()?.url)
                }
            }) { it.toItem() }
            LibrarySection.ARTISTS -> kept(access, artistsOf, web = {
                app.api.followedArtists(limit = 50).artists.items.mapNotNull { artist ->
                    dev.lelonio.square.data.SearchItem(artist.uri ?: return@mapNotNull null, artist.name, "", artist.images.firstOrNull()?.url)
                }
                // By name, as the phone's Library has them.
            }) { rows -> rows.toItem(LibraryKind.ARTIST) }.let { page ->
                page.copy(shelves = page.shelves.map { shelf -> shelf.copy(items = shelf.items.sortedBy { it.title.lowercase() }) })
            }
            LibrarySection.DOWNLOADS -> {
                val store = downloads
                store.load()
                accounts.use(access) { Unit }
                val items = store.owners.value.keys.mapNotNull { owner ->
                    val label = store.labelOf(owner) ?: return@mapNotNull null
                    LibraryItem(
                        uri = owner,
                        title = label.name,
                        kind = if (owner.endsWith(":collection")) LibraryKind.LIKED else LibraryKind.PLAYLIST,
                        artKey = artKeyOf(label.artworkUrl),
                        artUrl = label.artworkUrl?.takeIf { it.startsWith("https://") },
                    )
                }
                LibraryPage(listOf(LibraryShelf("", items)))
            }
            LibrarySection.RECENT -> LibraryPage(
                listOf(LibraryShelf("", app.recentStore.tracks.value.map { it.toItem() })),
            )
        }
        accounts.use(access) { page }
    }

    /**
     * The saved albums or the followed artists: the account's own session first, as the phone's Library reads
     * them, and the listener's own key only when that will not answer (CA-7).
     *
     * With the engine still down, or a page lost half way ([LibraryCut], C-4), and no key, this fails instead of
     * naming a reason: the watch keeps the list it has, and connecting a key is not what is missing.
     */
    private suspend fun <T> kept(
        access: Access,
        own: suspend () -> List<T>?,
        web: suspend () -> List<T>,
        item: (T) -> LibraryItem,
    ): LibraryPage {
        val up = engineReady(access)
        var half: LibraryCut? = null
        val mine = if (up) try { own() } catch (cut: LibraryCut) { half = cut; null } else null
        val rows = mine ?: if (app.webApi.isReady) web() else null
        accounts.requireOnline(access)
        if (rows == null) {
            check(up) { "engine not ready" }
            half?.let { throw it }
            return LibraryPage(emptyList(), unavailableReason = app.getString(R.string.connect_app_in_settings))
        }
        return LibraryPage(listOf(LibraryShelf("", rows.map(item))))
    }

    suspend fun context(access: Access, uri: String, offset: Int, limit: Int): ContextPage = withContext(Dispatchers.IO) {
        downloads.ready()
        val here = downloads.read(access) { listForOwner(uri) }
        val list = contextList(access, uri, here, offset, keeping = limit >= DOWNLOADS_FROM)
        if (here != null) {
            val label = downloads.labelOf(uri)
            return@withContext page(ContextPage(uri, label?.name.orEmpty(), artKey = artKeyOf(label?.artworkUrl),
                artUrl = label?.artworkUrl, tracks = emptyList()), list, offset, limit).also { accounts.use(access) { Unit } }
        }
        val playlist = runCatching { app.spotifyBackend.playlists().firstOrNull { it.uri == uri } }.getOrNull()
        val label = downloads.labelOf(uri)
        val tracks = list.tracks
        val art = playlist?.artworkUrl ?: label?.artworkUrl ?: tracks.firstOrNull()?.artworkUrl
        page(ContextPage(
            uri = uri,
            title = playlist?.name ?: label?.name ?: tracks.firstOrNull()?.album.orEmpty().takeIf { uri.startsWith("spotify:album:") }.orEmpty(),
            artKey = artKeyOf(art),
            artUrl = art?.takeIf { it.startsWith("https://") },
            tracks = emptyList(),
        ), list, offset, limit)
    }

    /**
     * The songs of [uri], as this phone keeps them ([here]) or as Spotify gives them, the same ones from the first page to
     * the last: a page of one reading after a page of another can lose a song between them, with the count right. So a
     * reading begins at the first page, and one that is asked for further on is not [TrackList.whole], whatever it says. The
     * list a screen opens meanwhile is another one ([keeping]).
     */
    private suspend fun contextList(access: Access, uri: String, here: TrackList?, offset: Int, keeping: Boolean): TrackList {
        if (here == null) accounts.requireOnline(access)
        // An artist too, with or without the listener's own key: the backend reads Spotify's own artist page
        // first, as the phone's does (C1). This was still refusing for want of the key (F-12).
        return contextsLock.withLock {
            val now = android.os.SystemClock.elapsedRealtime()
            val key = if (keeping) "keeping $uri" else uri
            if (offset == 0) contexts.remove(access, key)
            contexts.get(access, key)?.takeIf { now - it.first <= 120_000L }?.second ?: run {
                val read = here ?: songsIn(uri)
                val first = keeping && here == null && prints(access).getString(uri, null) == null
                val sure = keeping && here == null && offset == 0 &&
                    (isSure(access, uri, read) || isAllTheAlbum(uri, read, android.os.SystemClock.elapsedRealtime() - now))
                if (first && !sure && offset == 0 && read.whole && !read.atOnce) askAgain(uri)
                TrackList(read.rows, whole = if (here != null) offset == 0 && here.whole else sure)
                    .also { contexts.put(access, key, now to it) }
            }
        }.also { if (here == null) accounts.requireOnline(access) }
    }

    /**
     * As [TrackList.sure], against the reading before for the watch; and with every song under the one address it is listed at.
     *
     * Two alike a moment apart are one: an old copy that Spotify gives twice in two minutes is the same old copy, and a watch
     * asked to go through one new list again ([askAgain]) goes through all of them. So they count [READINGS_APART_MS] apart,
     * from the first. No longer than that takes: a playlist that changes every day, read twice a quarter of an hour apart,
     * is believed on the day or never. A list the watch has nothing of does not wait at all: see [stillEmpty].
     */
    private fun isSure(access: Access, uri: String, read: TrackList): Boolean = accounts.use(access) {
        val prints = prints(access)
        val before = prints.getString(uri, null)
        // 3.0.0 wrote no time: that reading is an old one.
        val apart = clock() - prints.getLong("$uri$READ_AT", 0)
        val sure = read.sure(before.takeIf { apart >= READINGS_APART_MS }) && read.rows.none { it.also != null }
        // Two in a row: after one that is not whole, or that came at once, the next is the first again.
        if (!read.whole || read.atOnce) prints.edit().remove(uri).remove("$uri$READ_AT").apply()
        // The same again leaves the first where it is, unless the clock was put back and it is still to come.
        else if (read.print != before || apart < 0) prints.edit().putString(uri, read.print).putLong("$uri$READ_AT", clock()).apply()
        sure
    }

    private fun prints(access: Access) =
        app.getSharedPreferences("$READ_LISTS_PREFS:${access.namespace}", android.content.Context.MODE_PRIVATE)

    /**
     * An album comes with no count, and [isSure] never believes it: whether Spotify, asked on another page, says that it has
     * as many songs as [read]. Never on the watch's word: what that says may be old.
     *
     * No answer in time is no. The question is asked aside, because the engine's cannot be taken back.
     */
    private suspend fun isAllTheAlbum(uri: String, read: TrackList, tookMs: Long): Boolean {
        val songs = read.rows.map { it.uri }
        if (!uri.startsWith("spotify:album:") || songs.distinct().size != songs.size || read.rows.any { it.also != null }) return false
        val artist = read.tracks.firstNotNullOfOrNull { it.artistUri } ?: return false
        val asked = aside.async { catchingNonCancel { albumSize(uri, artist) }.getOrNull() }
        return withTimeoutOrNull((LIST_BUDGET_MS - tookMs).coerceIn(0, CONFIRM_MS)) { asked.await() } == songs.size
    }

    private val aside = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    /**
     * [list] on [page]. A watch opening a collection is given what can be read in it. One that keeps it ([DOWNLOADS_FROM])
     * is given every address, the songs with no name too, or it would take them for gone (a blank title: it does not ask
     * for one it does not have, or it would go on asking every night for what is not there); and, when the phone cannot say
     * that this is all of it, a [ContextPage.total] that a watch of before 3.0 does not act on, unless it has nothing to lose.
     */
    private suspend fun page(page: ContextPage, list: TrackList, offset: Int, limit: Int): ContextPage {
        val keeping = limit >= DOWNLOADS_FROM
        val rows = if (keeping) list.rows.map { it.track?.toItem() ?: LibraryItem(it.uri, title = if (it.unread) it.uri else "", kind = LibraryKind.TRACK) }
            else list.tracks.map { it.toItem() }
        val sure = !keeping || rows.isNotEmpty() && (list.whole || stillEmpty(page.uri))
        return page.copy(tracks = rows.drop(offset).take(limit), total = if (sure) rows.size else rows.size + 1,
            rows = rows.size, whole = list.whole)
    }

    suspend fun search(access: Access, query: String): LibraryPage = withContext(Dispatchers.IO) {
        accounts.requireOnline(access)
        val labels = SearchLabels(
            artist = app.getString(R.string.artist),
            album = app.getString(R.string.album),
            playlist = app.getString(R.string.playlist),
        )
        val results = app.spotifyBackend.search(query, labels)
        LibraryPage(
            shelves = buildList {
                if (results.tracks.isNotEmpty()) add(LibraryShelf("", results.tracks.take(20).map { it.toItem() }))
                if (results.artists.isNotEmpty()) add(LibraryShelf(labels.artist, results.artists.take(8).map { it.toItem(LibraryKind.ARTIST) }))
                if (results.albums.isNotEmpty()) add(LibraryShelf(labels.album, results.albums.take(8).map { it.toItem(LibraryKind.ALBUM) }))
                if (results.playlists.isNotEmpty()) add(LibraryShelf(labels.playlist, results.playlists.take(8).map { it.toItem(LibraryKind.PLAYLIST) }))
            },
        )
    }

    private fun CatalogPlaylist.toItem() = LibraryItem(
        uri = uri,
        title = name.ifBlank { app.getString(R.string.unnamed) },
        kind = if (uri.endsWith(":collection")) LibraryKind.LIKED else if (uri.startsWith("spotify:album:")) LibraryKind.ALBUM else if (uri.startsWith("spotify:artist:")) LibraryKind.ARTIST else LibraryKind.PLAYLIST,
        artKey = artKeyOf(artworkUrl),
        artUrl = artworkUrl?.takeIf { it.startsWith("https://") },
        editable = editable,
    )

    private fun CatalogTrack.toItem() = LibraryItem(
        uri = uri,
        title = name,
        subtitle = artist,
        kind = LibraryKind.TRACK,
        artKey = artKeyOf(artworkUrl),
        artUrl = artworkUrl?.takeIf { it.startsWith("https://") },
    )

    private fun dev.lelonio.square.data.SearchItem.toItem(kind: LibraryKind) = LibraryItem(
        uri = uri,
        title = title,
        subtitle = subtitle,
        kind = kind,
        artKey = artKeyOf(artworkUrl),
        artUrl = artworkUrl?.takeIf { it.startsWith("https://") },
    )

    companion object {
        private const val HOME_TOP_ROWS = 10
        private const val MADE_FOR_YOU_ROWS = 8
        private const val SHELF_ITEMS = 10
        private const val MAX_COVER_LOOKUPS = 12
        private const val ENGINE_WAIT_MS = 6_000L
        /** Of the ten seconds an answer has: a list read slowly is given as it is. */
        private const val LIST_BUDGET_MS = 8_000L
        private const val CONFIRM_MS = 3_000L
        /** Four requests: more would push the answer past the watch's patience. */
        private const val SECTION_ROWS = 200
        /** What a watch asks at a time for its downloads, from 2.0 on; a screen asks for a hundred. */
        private const val DOWNLOADS_FROM = 200
        /** What was read last of the lists a watch keeps, as [TrackList.print]: nothing of what is in them. */
        private const val READ_LISTS_PREFS = "wear_read_lists"
        /** After a list's address: when it was first read as it is. */
        private const val READ_AT = " at"
        private const val READINGS_APART_MS = 10 * 60_000L
        // The old global wear-home.json and preferences stay untouched and unassigned.

        private const val MADE_FOR_YOU_PREFS = "wear_made_for_you"
        private const val KEY_MADE = "items"
        private const val KEY_SEARCHED_AT = "searched_at"
        private const val SEARCH_EVERY_MS = 24 * 60 * 60_000L

        /** Their names are the same in every language Spotify ships. */
        val SEARCHES = listOf("Discover Weekly", "Release Radar")
    }
}
