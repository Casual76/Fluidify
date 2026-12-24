package dev.lelonio.square.data

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray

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

/**
 * Recent searches paired atomically with the authority lineage (`Binding.lineage`) that owns them,
 * or null when signed out. Publishing both in one flow ensures the UI never pairs one session's
 * list with another session's identity.
 */
data class SearchHistorySnapshot(
    val entries: List<SearchHistoryEntry> = emptyList(),
    val session: String? = null,
)

/**
 * Search plays and opens are local to the verified Spotify account. The ones of 2.0 had none: they go, once, to the
 * first account that is in, and stay where they are while another one has searches of its own here.
 */
class SearchHistoryStore internal constructor(
    context: Context,
    private val accounts: AccountLocalDataCoordinator,
    private val ioDispatcher: CoroutineDispatcher,
) {
    constructor(context: Context, accounts: AccountLocalDataCoordinator) : this(context, accounts, Dispatchers.IO)
    private val prefs = context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(SearchHistoryEntry.serializer())
    private val mutableState = MutableStateFlow(SearchHistorySnapshot())
    private val mutable = MutableStateFlow<List<SearchHistoryEntry>>(emptyList())
    private val mutableTracks = MutableStateFlow<List<CatalogTrack>>(emptyList())

    /** Recent searches together with the session lineage that owns them. */
    val state: StateFlow<SearchHistorySnapshot> = mutableState.asStateFlow()

    /** Everything in the recent searches, newest first. */
    val entries: StateFlow<List<SearchHistoryEntry>> = mutable.asStateFlow()

    /** Only the songs, in the same order. */
    val tracks: StateFlow<List<CatalogTrack>> = mutableTracks.asStateFlow()

    init {
        accounts.observe { access ->
            if (access != null && accounts.isCurrent(access)) adoptUnowned(access.namespace)
            val restored = access?.let { load(it.namespace) }.orEmpty()
            if (access != null && accounts.isCurrent(access)) {
                publish(restored, access.binding.lineage)
            } else {
                publish(emptyList(), null)
            }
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

    suspend fun remove(access: AccountLocalDataCoordinator.Access, uri: String) = remove(access, setOf(uri))

    /** Only what was there when it was asked: a search made meanwhile stays. */
    suspend fun remove(access: AccountLocalDataCoordinator.Access, uris: Set<String>) =
        mutate(access) { it.filterNot { entry -> entry.uri in uris } }

    private suspend fun mutate(access: AccountLocalDataCoordinator.Access,
        transform: (List<SearchHistoryEntry>) -> List<SearchHistoryEntry>) = withContext(ioDispatcher) {
        accounts.use(access) {
            val namespace = access.namespace
            val legacy = loadLegacy(namespace)
            val next = transform(loadCurrent(namespace) ?: legacy.orEmpty())
            val encoded = json.encodeToString(serializer, next)
            check(prefs.edit().putString(key(namespace), encoded).commit()) {
                "Could not persist account search history"
            }
            // Keep the original until the replacement was written and all its rows can be read back.
            if (legacy != null && loadCurrent(namespace) == next) {
                prefs.edit().remove(oldKey(namespace)).commit()
            }
            publish(next, access.binding.lineage)
        }
    }

    private fun publish(next: List<SearchHistoryEntry>, session: String?) {
        mutableState.value = SearchHistorySnapshot(next, session)
        mutable.value = next
        mutableTracks.value = next.mapNotNull { it.track }
    }

    /** One write: whoever closes the app here finds them before it, or after it, and never nowhere. */
    private fun adoptUnowned(namespace: String) {
        val old = loadRows(UNOWNED, CatalogTrack.serializer()) { it.uri.isNotBlank() } ?: return
        val mine = setOf(key(namespace), oldKey(namespace))
        if (prefs.all.keys.any { it != UNOWNED && it !in mine }) return
        val all = (load(namespace) + old.map(SearchHistoryEntry::of)).distinctBy { it.uri }.take(LIMIT)
        prefs.edit().putString(key(namespace), json.encodeToString(serializer, all))
            .remove(oldKey(namespace)).remove(UNOWNED).apply()
    }

    private fun load(namespace: String): List<SearchHistoryEntry> =
        loadCurrent(namespace) ?: loadLegacy(namespace).orEmpty()

    private fun loadCurrent(namespace: String): List<SearchHistoryEntry>? =
        loadRows(key(namespace), SearchHistoryEntry.serializer()) {
            (it.track == null) != (it.context == null) && it.uri.isNotBlank()
        }

    private fun loadLegacy(namespace: String): List<SearchHistoryEntry>? =
        loadRows(oldKey(namespace), CatalogTrack.serializer()) { it.uri.isNotBlank() }
            ?.map(SearchHistoryEntry::of)

    /** An empty array is valid. An unreadable array falls back to the older list. */
    private fun <T> loadRows(key: String, row: KSerializer<T>, valid: (T) -> Boolean): List<T>? {
        val raw = runCatching { prefs.getString(key, null) }.getOrNull() ?: return null
        val rows = runCatching { json.parseToJsonElement(raw) as? JsonArray }.getOrNull() ?: return null
        val readable = rows.mapNotNull { element ->
            runCatching { json.decodeFromJsonElement(row, element) }.getOrNull()?.takeIf(valid)
        }
        return readable.takeIf { rows.isEmpty() || it.isNotEmpty() }
    }

    private fun key(namespace: String) = "entries:v3:$namespace"
    private fun oldKey(namespace: String) = "tracks:v2:$namespace"
    private companion object {
        const val FILE_NAME = "square_search_history"
        const val LIMIT = 20
        /** Where 2.0 kept them. */
        const val UNOWNED = "tracks"
    }
}
