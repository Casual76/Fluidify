package dev.lelonio.square.data

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * An artist, album or playlist opened from the search results, as the recent
 * searches keep it. The kind is read from the address; [subtitle] is only what
 * the results said, for an address of a kind the app does not name.
 */
@Serializable
data class SearchHistoryContext(
    val uri: String,
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String? = null,
) {
    fun toSearchItem() = SearchItem(uri, title, subtitle, artworkUrl)
}

/**
 * One recent search: a song played from the results, or an artist, album or
 * playlist opened from them (as Square does; Alessio, 4/12). Exactly one of
 * the two is set; the address is the key, so the same thing is there once.
 */
@Serializable
data class SearchHistoryEntry(
    val track: CatalogTrack? = null,
    val context: SearchHistoryContext? = null,
) {
    val uri: String get() = track?.uri ?: context?.uri.orEmpty()
    val title: String get() = track?.name ?: context?.title.orEmpty()

    companion object {
        fun of(track: CatalogTrack) = SearchHistoryEntry(track = track)
        fun of(item: SearchItem) = SearchHistoryEntry(
            context = SearchHistoryContext(item.uri, item.title, item.subtitle, item.artworkUrl),
        )
    }
}

/** Search plays and opens are local to the verified Spotify account; unowned legacy history is never read. */
class SearchHistoryStore internal constructor(
    context: Context,
    private val accounts: AccountLocalDataCoordinator,
    private val ioDispatcher: CoroutineDispatcher,
) {
    constructor(context: Context, accounts: AccountLocalDataCoordinator) : this(context, accounts, Dispatchers.IO)
    private val prefs = context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(SearchHistoryEntry.serializer())
    private val oldSerializer = ListSerializer(CatalogTrack.serializer())
    private val mutable = MutableStateFlow<List<SearchHistoryEntry>>(emptyList())
    private val mutableTracks = MutableStateFlow<List<CatalogTrack>>(emptyList())

    /** Everything in the recent searches, newest first. */
    val entries: StateFlow<List<SearchHistoryEntry>> = mutable.asStateFlow()

    /** Only the songs, in the same order. */
    val tracks: StateFlow<List<CatalogTrack>> = mutableTracks.asStateFlow()

    init {
        accounts.observe { access ->
            val restored = access?.let { load(it.namespace) }.orEmpty()
            publish(if (access != null && accounts.isCurrent(access)) restored else emptyList())
        }
    }

    suspend fun record(access: AccountLocalDataCoordinator.Access, track: CatalogTrack) =
        record(access, SearchHistoryEntry.of(track))

    /** An artist, album or playlist opened from the results (or from the recent searches themselves). */
    suspend fun record(access: AccountLocalDataCoordinator.Access, item: SearchItem) =
        record(access, SearchHistoryEntry.of(item))

    private suspend fun record(access: AccountLocalDataCoordinator.Access, entry: SearchHistoryEntry) {
        if (entry.uri.isBlank()) return
        mutate(access) { (listOf(entry) + it.filterNot { old -> old.uri == entry.uri }).take(LIMIT) }
    }

    suspend fun remove(access: AccountLocalDataCoordinator.Access, uri: String) =
        mutate(access) { it.filterNot { entry -> entry.uri == uri } }

    suspend fun clear(access: AccountLocalDataCoordinator.Access) = mutate(access) { emptyList() }

    private suspend fun mutate(access: AccountLocalDataCoordinator.Access,
        transform: (List<SearchHistoryEntry>) -> List<SearchHistoryEntry>) = withContext(ioDispatcher) {
        accounts.use(access) {
            val next = transform(load(access.namespace))
            check(
                prefs.edit()
                    .putString(key(access.namespace), json.encodeToString(serializer, next))
                    // The songs-only list of before is read once, then replaced by this one.
                    .remove(oldKey(access.namespace))
                    .commit(),
            ) { "Could not persist account search history" }
            accounts.use(access) { publish(next) }
        }
    }

    private fun publish(next: List<SearchHistoryEntry>) {
        mutable.value = next
        mutableTracks.value = next.mapNotNull { it.track }
    }

    private fun load(namespace: String): List<SearchHistoryEntry> {
        prefs.getString(key(namespace), null)?.let { raw ->
            return runCatching { json.decodeFromString(serializer, raw) }.getOrDefault(emptyList())
                .filter { (it.track == null) != (it.context == null) }
        }
        val old = prefs.getString(oldKey(namespace), null) ?: return emptyList()
        return runCatching { json.decodeFromString(oldSerializer, old) }.getOrDefault(emptyList())
            .map(SearchHistoryEntry::of)
    }

    private fun key(namespace: String) = "entries:v3:$namespace"
    private fun oldKey(namespace: String) = "tracks:v2:$namespace"
    private companion object {
        const val FILE_NAME = "square_search_history"
        const val LIMIT = 20
        // Old "tracks" remains on disk, unassigned. It proves no account ownership.
    }
}
