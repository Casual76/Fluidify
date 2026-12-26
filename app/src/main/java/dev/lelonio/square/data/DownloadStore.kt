package dev.lelonio.square.data

import android.content.Context
import dev.pampa.fluidify.wear.protocol.SpotifyIds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.nio.file.Files
import dev.pampa.fluidify.wear.protocol.logic.songsAfterReading

/**
 * What is downloaded, and who asked for it.
 *
 * The audio itself is the engine's business — `native/src/downloads.rs` writes
 * one encrypted file and one sidecar per track, and the player finds them
 * without ever asking this class. What lives here is everything the engine has
 * no opinion about: which playlists wanted a track, what a track is called so
 * it can be drawn with no connection, and which downloads have yet to happen.
 *
 * ### Owners, and why a track is not simply "downloaded"
 *
 * The requirement this whole class exists for is that a song in two downloaded
 * playlists is one file that both playlists know about. So nothing records "the
 * listener downloaded this track". What is recorded is a set of *owners* — a
 * playlist, an album, an artist, the loose collection of singles, the liked
 * songs — each holding the tracks it asked for, in order.
 *
 * Everything follows from that. Downloading a playlist that shares tracks with
 * one already downloaded costs no bytes. Removing a playlist removes an owner,
 * and the file goes only once no owner is left ([pruneOrphans]). A track shows
 * as downloaded inside the playlist it belongs to because that is the question
 * being asked, not because of a flag on the track.
 *
 * ### The queue is not stored
 *
 * There is no list of pending downloads on disk. What is pending is whatever an
 * owner asked for and has no file yet ([pending]), which means an app killed
 * mid-playlist works out what it still owes the moment it starts, and a
 * download interrupted halfway resumes from the `.part` file the engine left.
 * A queue file would have been a second truth to keep in step with this one.
 */
class DownloadStore internal constructor(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher,
    private val persistIndex: (File, String) -> Unit,
    private val accounts: AccountLocalDataCoordinator,
    private val clock: () -> Long = System::currentTimeMillis,
    private val settings: DownloadSettingsStore? = null,
    private val history: ListeningRepository? = null,
) {
    constructor(context: Context, accounts: AccountLocalDataCoordinator, settings: DownloadSettingsStore? = null) : this(
        context, Dispatchers.IO, { file, text -> writeDownloadIndexAtomically(file, text) }, accounts,
        settings = settings,
    )

    private fun likedConsent(access: AccountLocalDataCoordinator.Access) = settings?.adoptOldConsent(access) == true

    /**
     * A file that is actually on disk, as the engine reported it.
     *
     * Present only for completed downloads: the entry is written after
     * `downloadTrack` returns, so an entry here and a sidecar there mean the
     * same thing.
     */
    @Serializable
    data class FileRecord(
        val trackId: String,
        val format: String,
        val bytes: Long,
        /** The quality actually stored, so a re-download at 320 knows to run. */
        val kbps: Int,
        val downloadedAt: Long,
    )

    /** Enough to draw a downloaded playlist with no connection. */
    @Serializable
    data class OwnerLabel(
        val name: String,
        val artworkUrl: String? = null,
        val kind: String = KIND_PLAYLIST,
    )

    @Serializable
    data class Failure(
        val reason: String,
        /** In a row, and for the same cause: the song refused, or the way to Spotify ([network]). */
        val attempts: Int,
        val at: Long,
        /** The way to Spotify failed, not the song (R-12, B-3). */
        val network: Boolean = false,
    ) {
        /**
         * Not tried again by itself: Spotify has refused the song [MAX_ATTEMPTS]
         * times, or the network has brought nothing for a quarter of an hour.
         * The first waits for the listener, the second for another network too
         * ([networkChanged]).
         */
        val resting: Boolean get() = attempts >= if (network) MAX_NETWORK_ATTEMPTS else MAX_ATTEMPTS

        /**
         * When this track is worth trying again: two seconds, then four, then
         * eight, up to five minutes.
         *
         * The first failure of a batch is almost always the connection going,
         * and the whole batch recovers together — so the early waits are short
         * enough that the listener never sees the pause, and the late ones long
         * enough that a track Spotify genuinely will not serve stops costing
         * anything.
         */
        fun readyAt(): Long = at + backoff(attempts)
    }

    /** Position, not URI alone, identifies an occurrence (playlists allow repeats). */
    @Serializable
    private data class OwnerOccurrence(val uri: String, val addedAt: String? = null,
        /** The same song's other address ([TrackRow.also]), for a source that has it under that one. */
        val other: String? = null)

    @Serializable
    private data class Index(
        val version: Int = 1,
        val files: Map<String, FileRecord> = emptyMap(),
        val owners: Map<String, List<String>> = emptyMap(),
        /**
         * Shared audio metadata for every track any owner asked for. Context
         * dates live only in ownerOccurrences, never in this URI-keyed map.
         *
         * Kept here rather than read from [ContextCacheStore] because that
         * cache expires after a week and is trimmed to forty contexts, and a
         * download is meant to outlive both. Offline, this is what the rows are
         * drawn from.
         */
        val tracks: Map<String, CatalogTrack> = emptyMap(),
        val labels: Map<String, OwnerLabel> = emptyMap(),
        val failures: Map<String, Failure> = emptyMap(),
        val ownerOccurrences: Map<String, List<OwnerOccurrence>> = emptyMap(),
        val legacyOwnerUris: Map<String, String> = emptyMap(),
        /** A user requested this owner while its source was still being read. */
        val incompleteOwners: Set<String> = emptySet(),
        /** Of [legacyOwnerUris], the ones put aside on purpose ([setAside]), and not by the beta, which did it with all. */
        val keptAside: Set<String> = emptySet(),
        /**
         * The collections whose list was read for [TrackList.sure]: with [unnamed] they have every song of it, and what is in
         * neither was taken out. It is about what is kept here, which is what the watch is given ([listForOwner]).
         */
        val wholeOwners: Set<String> = emptySet(),
        /** Songs of a collection that came with no more than an address, and are not here: they wait for a name. */
        val unnamed: Map<String, List<String>> = emptyMap(),
        /** The last whole reading of a collection ([TrackList.print]), when it took more than one answer. */
        val lastPrints: Map<String, String> = emptyMap(),
    )

    /** One atomic document owns every namespace and the legacy assignment decision. */
    @Serializable
    private data class AccountIndex(
        val version: Int = 1,
        val accounts: Map<String, Index> = emptyMap(),
        // Physical records outlive an individual namespace's last reference. Never projected globally.
        val assets: Map<String, FileRecord> = emptyMap(),
        val legacy: Index? = null,
        val legacyAssignedTo: String? = null,
        /** The accounts that were asked whose the old downloads are, and left it for later: not asked again. */
        val legacyPostponedBy: Set<String> = emptySet(),
        /** Songs whose list 2.0 had lost, and that their own cards gave back: said once to who has them. */
        val found: Int = 0,
        /** Unclaimed audio by engine id. After index damage these may belong to another account. */
        val strays: Set<String> = emptySet(),
        /** Nobody was in when [legacy] was found: only for when [AccountLocalDataCoordinator.wasThere] has no answer. */
        val leftByNobody: Boolean = false,
    )

    /** The downloads of 2.0 still waiting to know whose they are: how many songs are really there, and their weight. */
    data class LegacyStatus(val pending: Boolean = false, val collections: Int = 0, val files: Int = 0, val bytes: Long = 0,
        /** Songs nobody can name: they cannot be given to anybody, only removed with all the others. */
        val strays: Int = 0, val strayBytes: Long = 0, val afterRepair: Boolean = false)
    class LegacyAssignment internal constructor(
        internal val store: DownloadStore,
        internal val access: AccountLocalDataCoordinator.Access,
        internal val fingerprint: String,
    ) {
        val recipient: String get() = access.account.id
    }

    /** Where the engine keeps the audio. Handed to it once, at startup. */
    private val appContext = context.applicationContext
    /** In the language chosen in the app; asked every time (D-9). */
    private val words: Context get() = (appContext as? dev.lelonio.square.SquareApplication)?.words ?: appContext
    val root: File = File(appContext.filesDir, DIR_NAME)

    private val indexFile = File(root, "account-index-v1.json")
    private val damaged = DamagedDownloadIndexes(appContext, indexFile)
    private var repaired = false
    private var justRepaired = false
    private var checkedExtras = false
    internal enum class Recovery { REBUILT, HIDDEN_SONGS }
    internal data class RecoveryNotice(val namespace: String, val kind: Recovery)
    private var recipients: RecoveryRecipients? = null
    private val _recovery = MutableStateFlow<RecoveryNotice?>(null)
    internal val recovery = _recovery.asStateFlow()
    private val legacyFile = File(root, INDEX_NAME)
    private var book = AccountIndex()
    private val _legacy = MutableStateFlow(LegacyStatus())
    // Sizes before a new download can replace the file at a different quality. Guarded by writeLock.
    private val straySizes = mutableMapOf<String, Long>()
    val legacy: StateFlow<LegacyStatus> = _legacy.asStateFlow()
    private val _found = MutableStateFlow(0)
    /** How many songs were found again with no list of 2.0's, for the account that has them, until [takeFound]. */
    val found: StateFlow<Int> = _found.asStateFlow()
    private val json = Json { ignoreUnknownKeys = true }
    private val writeLock = Mutex()

    private val _index = MutableStateFlow(Index(version = 2))
    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())

    /** What is on disk, by track URI. */
    private val _files = MutableStateFlow<Map<String, FileRecord>>(emptyMap())
    val files: StateFlow<Map<String, FileRecord>> = _files.asStateFlow()

    /** Who asked for what, by owner URI, in the order the owner lists them. */
    private val _owners = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val owners: StateFlow<Map<String, List<String>>> = _owners.asStateFlow()

    /** Collection metadata can change without changing its track membership. */
    private val _ownerLabels = MutableStateFlow<Map<String, OwnerLabel>>(emptyMap())
    val ownerLabels: StateFlow<Map<String, OwnerLabel>> = _ownerLabels.asStateFlow()

    /** Downloads in flight, as a fraction. Never persisted. */
    val progress: StateFlow<Map<String, Float>> = _progress.asStateFlow()

    private val _failures = MutableStateFlow<Map<String, Failure>>(emptyMap())
    val failures: StateFlow<Map<String, Failure>> = _failures.asStateFlow()

    /**
     * [ownerState] for every owner, ready for a screen to read.
     *
     * A flow, so a page redraws its button as the queue moves. Only the owners
     * are computed this way — there are tens of them. The per-track answer is
     * left to the caller, which reads [files] and [progress] and asks about the
     * rows it is actually drawing: building a map of several thousand tracks
     * several times a second, to mark the dozen on screen, is the version of
     * this that makes a playlist scroll badly.
     */
    private val _ownerStates = MutableStateFlow<Map<String, OwnerState>>(emptyMap())
    val ownerStates: StateFlow<Map<String, OwnerState>> = _ownerStates.asStateFlow()

    private val _incompleteOwners = MutableStateFlow<Set<String>>(emptySet())
    /** Known tracks are retained, but these collections have no complete source snapshot yet. */
    val incompleteOwners: StateFlow<Set<String>> = _incompleteOwners.asStateFlow()

    private val ownerRefreshFences = mutableMapOf<String, Any>()

    init {
        accounts.observe { access ->
            ownerRefreshFences.clear()
            _progress.value = emptyMap()
            publish(access?.let { book.accounts[it.namespace] } ?: Index(version = 2))
        }
    }

    internal fun observeAccess(observer: (AccountLocalDataCoordinator.Access?) -> Unit) = accounts.observe(observer)
    fun captureAccess(): AccountLocalDataCoordinator.Access? = accounts.capture()
    fun captureOnlineAccess(): AccountLocalDataCoordinator.Access? = accounts.captureOnline()
    fun isOnlineCurrent(access: AccountLocalDataCoordinator.Access): Boolean = accounts.isOnlineCurrent(access)
    fun isCurrent(access: AccountLocalDataCoordinator.Access): Boolean = accounts.isCurrent(access)
    fun <T> read(access: AccountLocalDataCoordinator.Access, block: DownloadStore.() -> T): T =
        accounts.use(access) { block() }

    /** Captured under the account monitor; a physical file is readable only through its namespace. */
    fun nativeBindingJson(access: AccountLocalDataCoordinator.Access,
        sourceOwner: String): String = read(access) {
        kotlinx.serialization.json.buildJsonObject {
            put("owner", kotlinx.serialization.json.JsonPrimitive(sourceOwner))
            put("namespace", kotlinx.serialization.json.JsonPrimitive(access.namespace))
            put("root", kotlinx.serialization.json.JsonPrimitive(root.absolutePath))
            put("records", kotlinx.serialization.json.buildJsonObject {
                files.value.forEach { (uri, record) ->
                    put(uri, kotlinx.serialization.json.JsonPrimitive(record.trackId))
                }
            })
        }.toString()
    }

    // ------------------------------------------------------------- lifecycle

    /**
     * Reads the index. Safe to call more than once; the second call is a no-op.
     *
     * Only a missing account document on a phone with no history of repairs admits 2.0.
     * Damage is handled under the same lock as publication. I/O and unknown versions are retried.
     *
     * The downloads of 2.0 had no account. They go to the first one that is in ([settle]), here and not at a question:
     * whoever updates finds the songs where they were, with no network too.
     */
    suspend fun load() = withContext(ioDispatcher) {
        writeLock.withLock {
            // With thousands of songs, reading and writing take their time: never with the account held, or a screen
            // that asks who is in would wait for them. Every change goes through this lock, so what is read holds.
            val bytes = if (loaded) null else indexFile.downloadBytes()
            var onDisk = loaded || bytes != null
            var read = if (loaded) book else {
                repaired = damaged.present()
                if (bytes == null && !repaired) {
                    fromTwoPointZero().let { it.copy(leftByNobody = it.legacy != null && accounts.capture() == null) }
                } else {
                    onDisk = true
                    readOrRepair(bytes)
                }
            }
            val audience = if (!loaded && repaired) damaged.recipients {
                read.accounts.filterValues { it.files.isNotEmpty() }.keys.toSet()
            } else null
            while (true) {
                val access = accounts.capture()
                if (loaded && (access == null || access.namespace == settledFor)) return@withContext
                val next = if (access == null || repaired) read else try { settle(read, access) } catch (stale: CancellationException) {
                    continue // somebody else is in, or nobody: from the top
                }
                val same = onDisk && next == read
                // A phone full of downloads is just the one with no room for a new index: the songs are seen and played
                // all the same, nothing of 2.0's is touched, and the next change, or the next start, writes it.
                if (!same) try { persist(next) } catch (_: IOException) {
                    android.util.Log.w("DownloadStore", "index not written; files retained")
                }
                val status = legacyStatus(next)
                accounts.locked {
                    val first = !loaded
                    if (first) recipients = audience
                    book = next
                    settledFor = access?.namespace
                    loaded = true
                    _legacy.value = status
                    _found.value = next.found.takeIf { access != null && next.legacyAssignedTo == access.namespace } ?: 0
                    if (first || !same) publish(accounts.capture()?.let { book.accounts[it.namespace] } ?: Index(version = 2))
                    else updateRecoveryNotice()
                }
                read = next
                onDisk = true
            }
        }
    }

    /** The account whose old downloads have been looked at since the app started. */
    private var settledFor: String? = null

    /** The only exceptions classified as damage come from decoding bytes already read in full. */
    private fun readOrRepair(bytes: ByteArray?): AccountIndex {
        val text = try {
            bytes?.decodeToString(throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            null
        }
        val decoded = try {
            text?.let { json.decodeFromString(AccountIndex.serializer(), it) }
        } catch (_: IllegalArgumentException) {
            null
        }
        if (decoded != null) {
            check(decoded.version == 1 && decoded.accounts.values.all { it.version in 1..2 } &&
                (decoded.legacy?.version ?: 1) in 1..2) { "Unsupported account download index" }
            return decoded
        }

        val claims = survivingDownloadClaims(text ?: bytes?.decodeToString().orEmpty())
        val audio = downloadedAudio(root)
        val cards = audio.mapNotNull { (id, size) -> recoveryCard(id, size)?.let { it.uri to (id to it) } }.toMap()
        val restored = claims.mapNotNull { (namespace, uris) ->
            fromTheCards(uris.mapNotNull { cards[it] }.toMap())?.let { namespace to it }
        }.toMap()
        val assets = restored.values.flatMap { it.files.entries }.associate { it.toPair() }
        val next = AccountIndex(accounts = restored, assets = assets, strays = audio.keys - assets.values.map { it.trackId }.toSet())
        if (bytes != null) damaged.save(bytes)
        // Unlike the first import of 2.0 there is no in-memory fallback: retry the entire repair on failure.
        persist(next)
        repaired = true
        justRepaired = true
        return next
    }

    /** Match the phone engine's scoped lookup. A card names the song, never its account.
     * The key is checked in place and never enters a FileRecord, a log or the repaired document. */
    private fun recoveryCard(id: String, size: Long): Card? {
        if (id.length != 32 || size <= 0) return null
        val bytes = cardFile(id).downloadBytes() ?: return null
        return try {
            val fields = json.parseToJsonElement(bytes.decodeToString(throwOnInvalidSequence = true)) as? JsonObject ?: return null
            fun field(name: String) = (fields[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (field("trackId") != id || field("key")?.matches(AUDIO_KEY) != true) return null
            val duration = fields["durationMs"] as? JsonPrimitive ?: return null
            json.decodeFromJsonElement(Card.serializer(), fields).takeIf {
                !duration.isString && it.durationMs in 0L..0xffff_ffffL &&
                    SpotifyIds.trackHex(it.uri) == id && it.format in AUDIO_FORMATS && it.bytes == size
            }
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: CharacterCodingException) {
            null
        }
    }

    /** Under the account monitor. Unassigned files concern anyone who can see and clear them in Settings.
     * Only accounts whose own files were recovered get the message saying their songs are back. */
    private fun updateRecoveryNotice() {
        val audience = recipients
        val namespace = accounts.capture()?.namespace
        _recovery.value = when {
            audience == null || namespace == null || namespace in audience.informed -> null
            _legacy.value.strays > 0 -> RecoveryNotice(namespace, Recovery.HIDDEN_SONGS)
            namespace in audience.restored && _files.value.isNotEmpty() -> RecoveryNotice(namespace, Recovery.REBUILT)
            else -> null
        }
    }

    internal suspend fun acknowledgeRecovery(notice: RecoveryNotice): Unit = withContext(ioDispatcher) {
        writeLock.withLock {
            val next = accounts.locked {
                if (_recovery.value != notice || accounts.capture()?.namespace != notice.namespace) return@locked null
                val audience = recipients ?: return@locked null
                audience.copy(informed = audience.informed + notice.namespace).also {
                    recipients = it
                    _recovery.value = null
                }
            } ?: return@withLock
            if (!damaged.remember(next)) android.util.Log.w("DownloadStore", "recovery notice may be repeated")
        }
    }

    /**
     * What 2.0 left: its index or, if it was killed while putting a new one in its place, the new one beside it. One
     * that cannot be read counts for nothing, as it did there; its songs come back from their cards ([fromTheCards]).
     */
    private fun fromTwoPointZero(): AccountIndex {
        val left = listOf(legacyFile, File(root, "$INDEX_NAME.tmp")).filter { it.exists() }
        val old = left.firstNotNullOfOrNull { file ->
            try { json.decodeFromString(Index.serializer(), file.readText()) } catch (_: IllegalArgumentException) { null }
        }
        val listed = old?.let(::normalized)
        val names = listed?.files.orEmpty().values.map { it.trackId }.toSet()
        val unlisted = songsThere() - names
        val cards = cardsOf(unlisted)
        // A list written before the last songs came has them among the wanted ones: they are there all the same. One it
        // does not want may have been taken away on purpose: it is counted, and not brought back.
        val wanted = listed?.owners.orEmpty().values.flatten().toSet()
        val legacy = listed?.copy(files = listed.files + filesOf(cards.filterValues { it.uri in wanted })) ?: fromTheCards(cards)
        val strays = unlisted - legacy?.files.orEmpty().values.map { it.trackId }.toSet()
        oldUnreadable = legacy == null && (left.isNotEmpty() || strays.isNotEmpty())
        return AccountIndex(legacy = legacy, assets = legacy?.files.orEmpty(), found = if (listed == null) legacy?.files.orEmpty().size else 0,
            strays = strays)
    }

    /** The songs really there, by engine id: whole, and not the halves of a download. */
    private fun songsThere(): Set<String> = File(root, "audio").listFiles().orEmpty().filter { it.isDirectory }.flatMap { shard ->
        shard.listFiles().orEmpty().filter { it.isFile && '.' !in it.name }.map { shard.name + it.name }
    }.toSet()

    private fun cardsOf(ids: Set<String>): Map<String, Card> = ids.mapNotNull { id -> cardOf(id)?.let { id to it } }.toMap()

    /** What the engine wrote beside a song (native/src/downloads.rs), as far as a row needs; null when it cannot be read. */
    private fun cardOf(id: String): Card? = try {
        json.decodeFromString(Card.serializer(), cardFile(id).readText()).takeIf { it.uri.startsWith("spotify:track:") }
    } catch (_: IllegalArgumentException) { null } catch (_: IOException) { null }

    private fun cardFile(id: String) = File(File(root, "meta"), id.take(2)).resolve(id.drop(2) + ".json")

    @Serializable
    private data class Card(
        val uri: String, val format: String = "", val bytes: Long = 0, val downloadedAt: Long = 0,
        val name: String = "", val artists: List<CatalogArtist> = emptyList(), val album: String = "",
        val durationMs: Long = 0, val isExplicit: Boolean = false, val coverUrl: String? = null,
    )

    private fun filesOf(cards: Map<String, Card>) = cards.entries.associate { (id, card) -> card.uri to FileRecord(id, card.format,
        card.bytes, card.format.split('_').firstNotNullOfOrNull { it.toIntOrNull() } ?: 160, card.downloadedAt) }

    /**
     * 2.0.1 could delete its own index: two savings close together went through the same temporary file (24/12/2026).
     * The songs are all there, each with its card, and they are the ones downloaded one by one, then. Which playlists
     * had them is lost; downloading one again finds them and costs nothing. Null when there are none.
     */
    private fun fromTheCards(cards: Map<String, Card>): Index? = if (cards.isEmpty()) null else Index(version = 2,
        files = filesOf(cards),
        owners = mapOf(SINGLES to cards.values.sortedByDescending { it.downloadedAt }.map { it.uri }.distinct()),
        tracks = cards.values.associate { card -> card.uri to CatalogTrack(uri = card.uri, name = card.name,
            artist = card.artists.joinToString(", ") { it.name }, artistUri = card.artists.firstOrNull()?.uri, artists = card.artists,
            album = card.album, durationMs = card.durationMs, explicit = card.isExplicit, artworkUrl = card.coverUrl?.ifEmpty { null }) })

    /** [found], for who is about to say it: once, and then there is nothing more to say. */
    suspend fun takeFound(): Int {
        while (true) {
            val access = accounts.capture() ?: return 0
            try {
                return mutate(access) {
                    val songs = _found.value
                    if (songs > 0) {
                        val next = book.copy(found = 0)
                        try { persist(next) } catch (_: IOException) { android.util.Log.w("DownloadStore", "it will be said again") }
                        book = next
                        _found.value = 0
                    }
                    songs
                }
            } catch (stale: CancellationException) {
                currentCoroutineContext().ensureActive()
                if (accounts.isCurrent(access)) throw stale
            }
        }
    }

    private var oldUnreadable = false

    /**
     * [book] with the downloads of 2.0 in their place, when there is no doubt about whose they are: nobody else has
     * downloads on this phone. And with the ones a beta had put aside, as second copies of the same playlists, back
     * under the playlists they came from.
     */
    private fun settle(book: AccountIndex, access: AccountLocalDataCoordinator.Access): AccountIndex {
        // Told to keep Liked Songs, and with nothing downloaded yet: that has to be kept in mind too. Or given them
        // already, and killed before the consent was written: without it the next sync would delete them.
        val given = book.legacyAssignedTo == access.namespace && LIKED in book.accounts[access.namespace]?.owners.orEmpty()
        if (given || book.accounts.isEmpty() && book.legacy == null && book.legacyAssignedTo == null) likedConsent(access)
        val others = book.accounts.filterKeys { it != access.namespace }.values
        // Somebody else said «Later»: whoever comes next is asked too, and does not decide by coming in.
        val doubt = others.any { it.owners.isNotEmpty() || it.files.isNotEmpty() } || book.legacyPostponedBy.any { it != access.namespace }
        val taken = if (book.legacy != null && !doubt) {
            takeLegacy(book, book.legacy, access)
        } else book
        val index = taken.accounts[access.namespace] ?: return taken
        val aside = index.owners.filterKeys { it in index.legacyOwnerUris && it !in index.keptAside }
        if (aside.isEmpty()) return taken
        val liked = index.legacyOwnerUris.values.any { it == LIKED } && likedConsent(access)
        val without = index.copy(owners = index.owners - aside.keys, ownerOccurrences = index.ownerOccurrences - aside.keys,
            labels = index.labels - aside.keys, legacyOwnerUris = index.legacyOwnerUris - aside.keys)
        val whole = bringBack(without, aside.map { (archived, uris) ->
            OldOwner(index.legacyOwnerUris.getValue(archived), uris, occurrencesFor(index, archived), index.labels[archived])
        }, liked)
        return if (whole == index) taken else taken.copy(accounts = taken.accounts + (access.namespace to whole))
    }

    /** Everything of [legacy] to [access]: files, songs, playlists under their own address, and the consent. */
    private fun takeLegacy(book: AccountIndex, legacy: Index, access: AccountLocalDataCoordinator.Access): AccountIndex {
        // Who comes first is given them, and may not be who had downloaded them. The hearts of before stay beside this
        // one's, then: the next sync would put these in their place, and delete them.
        val liked = likedConsent(access) && (accounts.wasThere(access) ?: !book.leftByNobody)
        val current = book.accounts[access.namespace] ?: Index(version = 2)
        val there = legacy.files.filterValues { audioFile(it.trackId).isFile }
        // Of nobody, by an index cut short: with the songs downloaded one by one, or the next sweep would delete them.
        val loose = there.keys - legacy.owners.values.flatten().toSet() - current.owners.values.flatten().toSet()
        val removed = legacy.files.filterValues { !audioFile(it.trackId).isFile && !cardFile(it.trackId).isFile }.keys
        val old = withoutRemoved(legacy.owners, removed).map { (uri, uris) ->
            OldOwner(uri, uris, occurrencesFor(legacy, uri).filter { it.uri !in removed }, legacy.labels[uri])
        } +
            listOf(OldOwner(SINGLES, loose.toList(), loose.map { OwnerOccurrence(it) }, null)).filter { loose.isNotEmpty() }
        val merged = bringBack(
            current.copy(files = there + current.files, tracks = legacy.tracks + current.tracks,
                failures = legacy.failures + current.failures),
            old, liked,
        )
        return book.copy(accounts = book.accounts + (access.namespace to merged), assets = legacy.files + book.assets,
            legacy = null, legacyAssignedTo = access.namespace, legacyPostponedBy = emptySet(), leftByNobody = false)
    }

    /**
     * Listed as downloaded, with the song and its card both gone: only taking it away does that (native `remove_track`),
     * and 2.0.1 lost the list that said so. It does not come back, nor does the playlist that had nothing else of its
     * own. One that is still followed gets back from Spotify what it has there.
     */
    private fun withoutRemoved(owners: Map<String, List<String>>, removed: Set<String>): Map<String, List<String>> {
        if (removed.isEmpty()) return owners
        val times = owners.values.flatMap { it.toSet() }.groupingBy { it }.eachCount()
        return owners.mapValues { (_, uris) -> uris.filter { it !in removed } }.filter { (uri, left) ->
            val before = owners.getValue(uri)
            val own = before.filter { times[it] == 1 }
            left.size == before.size || left.isNotEmpty() && (own.isEmpty() || own.any { it !in removed })
        }
    }

    private class OldOwner(val uri: String, val uris: List<String>, val occurrences: List<OwnerOccurrence>, val label: OwnerLabel?)

    /**
     * Each of [old] back under its own address. What cannot go there stays aside, in sight and never pruned: Liked
     * Songs without the consent to keep them, and a playlist downloaded again since, when the old copy has songs the
     * new one has not. No file is left without an owner here, because the next sweep would delete it.
     */
    private fun bringBack(into: Index, old: List<OldOwner>, liked: Boolean): Index {
        var index = into
        val (free, met) = old.partition { it.uri !in into.owners || it.uri == SINGLES }
        for (owner in free + met) {
            val here = index.owners[owner.uri]
            index = when {
                owner.uri == LIKED && !liked -> setAside(index, owner)
                here == null -> index.copy(owners = index.owners + (owner.uri to owner.uris),
                    ownerOccurrences = index.ownerOccurrences + (owner.uri to owner.occurrences),
                    labels = owner.label?.let { index.labels + (owner.uri to it) } ?: index.labels)
                owner.uri == SINGLES -> {
                    val more = owner.occurrences.filter { it.uri !in here }
                    index.copy(owners = index.owners + (SINGLES to here + more.map { it.uri }),
                        ownerOccurrences = index.ownerOccurrences + (SINGLES to occurrencesFor(index, SINGLES) + more))
                }
                index.owners.values.flatten().toSet().let { claimed ->
                    owner.uris.none { it in index.files && it !in claimed } } -> index
                else -> setAside(index, owner)
            }
        }
        return index
    }

    private fun setAside(index: Index, owner: OldOwner): Index {
        val archived = "downloads:legacy:" + digest(owner.uri)
        return index.copy(
            owners = index.owners + (archived to owner.uris),
            ownerOccurrences = index.ownerOccurrences + (archived to owner.occurrences),
            labels = index.labels + (archived to (owner.label ?: OwnerLabel(when (owner.uri) {
                SINGLES -> words.getString(dev.lelonio.square.R.string.downloaded_tracks)
                LIKED -> words.getString(dev.lelonio.square.R.string.liked_songs)
                else -> owner.uri
            }))),
            legacyOwnerUris = index.legacyOwnerUris + (archived to owner.uri),
            keptAside = index.keptAside + archived,
        )
    }

    private val _unreadable = MutableStateFlow(false)
    /** The index is there and cannot be read, or cannot be made: damaged, of a later version, a full disk. */
    val unreadable: StateFlow<Boolean> = _unreadable.asStateFlow()

    /**
     * [load], for whoever can do without: false when there is no reading the index. Nothing is downloaded then, as far
     * as the app knows, and nothing of what is there is touched: not the index, which a later version may well read,
     * nor the songs. Tried again every time it is asked.
     */
    suspend fun ready(): Boolean = try {
        load()
        _unreadable.value = oldUnreadable
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        android.util.Log.w("DownloadStore", "index not read; files retained")
        _unreadable.value = true
        false
    }

    /** What asks for a change of an index that cannot be read: it ends there, and does not take the app with it. */
    class Unreadable : CancellationException("The index of the downloads cannot be read")

    private fun normalized(index: Index): Index {
        check(index.version in 1..2) { "Unsupported legacy download index" }
        return index.copy(version = 2,
            tracks = index.tracks.mapValues { (_, track) -> track.copy(addedAt = null) })
    }

    private suspend fun <T> mutate(access: AccountLocalDataCoordinator.Access, block: () -> T): T =
        withContext(ioDispatcher) {
            if (!ready()) throw Unreadable()
            writeLock.withLock { accounts.use(access, block) }
        }

    private var loaded = false

    /**
     * Drops index entries whose audio has gone, and forgets tracks and labels
     * nothing points at any more.
     *
     * The two halves of this can drift for reasons neither side controls: the
     * listener can clear the app's storage from Android's settings, which takes
     * the audio and leaves the index, and a crash between the rename and the
     * index write leaves a file nothing claims. Cheap enough to run at startup.
     */
    suspend fun reconcile(access: AccountLocalDataCoordinator.Access) = mutate(access) {
        val current = _index.value
        val surviving = current.files.filterValues { audioFile(it.trackId).downloadSize() != null }
        if (surviving.size != current.files.size) commit(current.copy(files = surviving))
    }

    /** The same question for one song alone, for whoever is about to play it: written as downloaded, with its audio gone. */
    suspend fun hasVanished(access: AccountLocalDataCoordinator.Access, trackUri: String): Boolean {
        val file = read(access) { files.value[trackUri] } ?: return false
        return withContext(ioDispatcher) {
            try { audioFile(file.trackId).downloadSize() == null }
            catch (_: java.io.IOException) { false } // Not to be read is not to be gone.
        }
    }

    // ------------------------------------------------------------- questions

    fun isDownloaded(trackUri: String): Boolean = accounts.locked {
        accounts.capture() != null && _files.value.containsKey(trackUri)
    }

    /**
     * How a single row should draw itself.
     *
     * [DownloadState.None] for anything the listener has not asked for, which
     * is deliberately indistinguishable from "not started": a row shows nothing
     * at all until a download for it exists, so an undownloaded playlist looks
     * exactly as it did before this feature.
     */
    fun stateOf(trackUri: String): DownloadState = accounts.locked { when {
        accounts.capture() == null -> DownloadState.None
        _files.value.containsKey(trackUri) -> DownloadState.Done
        _progress.value.containsKey(trackUri) ->
            DownloadState.Running(_progress.value.getValue(trackUri))
        _failures.value.containsKey(trackUri) ->
            DownloadState.Failed(_failures.value.getValue(trackUri).reason)
        _owners.value.any { (owner, songs) -> activeOwner(owner) && trackUri in songs } -> DownloadState.Queued
        else -> DownloadState.None
    } }

    /** Whether any owner still asks for this track. */
    fun isWanted(trackUri: String): Boolean = accounts.locked {
        accounts.capture() != null && _owners.value.values.any { tracks -> tracks.contains(trackUri) }
    }

    /**
     * How a playlist, album or artist page should draw its button.
     *
     * `Partial` is not a failure. Some tracks are not available on the account's
     * market and never will be, and a playlist that says "38 of 40" is telling
     * the truth about something the app cannot fix.
     */
    fun ownerState(ownerUri: String): OwnerState {
        if (accounts.capture() == null) return OwnerState.None
        val wanted = _owners.value[ownerUri] ?: return OwnerState.None
        if (wanted.isEmpty()) return OwnerState.None

        val files = _files.value
        val progress = _progress.value
        val failures = _failures.value

        val done = wanted.count(files::containsKey)
        if (done == wanted.size) return if (ownerUri in _index.value.incompleteOwners) {
            OwnerState.Partial(done, wanted.size)
        } else OwnerState.Complete
        if (!activeOwner(ownerUri)) return OwnerState.Partial(done, wanted.size)

        val running = wanted.filter(progress::containsKey)
        val outstanding = wanted.filterNot(files::containsKey)
        val stuck = outstanding.count(failures::containsKey)

        // Everything left has already failed as far as it is going to, so the
        // owner is as complete as it will get. Saying "downloading" for ever
        // would be the alternative, and the ring would never stop turning.
        if (stuck == outstanding.size) return OwnerState.Partial(done, wanted.size)

        // The share of the whole, not of what is left: a ring that restarts
        // every time a track finishes is worse than one that creeps.
        val fraction =
            (done + running.sumOf { progress[it]?.toDouble() ?: 0.0 }) / wanted.size
        return OwnerState.Running(fraction.toFloat().coerceIn(0f, 1f), done, wanted.size)
    }

    // Keep ownership for playback and pruning even when the automatic work must pause.
    private fun activeOwner(owner: String) = !owner.startsWith("downloads:legacy:") &&
        (owner != LIKED || settings?.likedChoice?.value == true)

    internal fun filesForExtras() = if (LIKED !in _owners.value || activeOwner(LIKED)) _files.value.keys
        else _files.value.keys.intersect(_owners.value.filterKeys { it != LIKED }.values.flatten().toSet())

    /**
     * Tracks an owner asked for that have no file yet and are worth trying now,
     * in the order their owners list them.
     *
     * Failures are held back rather than dropped: a track that failed once is
     * offered again after a wait that doubles each time, and only stops being
     * offered when it is [Failure.resting]. Without the wait a track Spotify does not
     * serve on this account would be retried in a tight loop for as long as the
     * queue ran; without the ceiling it would be retried for ever, on every
     * launch, and the queue would never report itself finished.
     *
     * Those that have failed least come first: one song that will not come does
     * not keep the others waiting.
     */
    fun pending(now: Long = clock()): List<String> {
        if (accounts.capture() == null) return emptyList()
        val files = _files.value
        val failures = _failures.value
        val ordered = LinkedHashSet<String>()
        for ((owner, tracks) in _owners.value) {
            if (!activeOwner(owner)) continue
            for (uri in tracks) {
                if (files.containsKey(uri)) continue
                val failure = failures[uri]
                if (failure != null && failure.resting) continue
                if (failure != null && failure.readyAt() > now) continue
                ordered.add(uri)
            }
        }
        return ordered.sortedBy { failures[it]?.attempts ?: 0 }
    }

    /**
     * When the next track held back by a failure becomes worth trying again, or
     * null when nothing is waiting.
     *
     * The queue sleeps until this rather than polling, so a phone with one
     * stubborn track in a playlist is not woken every few seconds for it.
     */
    fun retryAt(): Long? {
        if (accounts.capture() == null) return null
        val files = _files.value
        val claimed = _owners.value.filterKeys(::activeOwner).values.flatten().toSet()
        return _failures.value
            .filterKeys { it in claimed && !files.containsKey(it) }
            .values
            .filterNot { it.resting }
            .minOfOrNull { it.readyAt() }
    }

    /** Tracks that will not be tried again unless the listener asks. */
    fun givenUp(): List<String> {
        if (accounts.capture() == null) return emptyList()
        val claimed = _owners.value.filterKeys(::activeOwner).values.flatten().toSet()
        val files = _files.value
        return _failures.value
            .filter { (uri, failure) ->
                uri in claimed && !files.containsKey(uri) && failure.resting
            }
            .keys
            .toList()
    }

    /** Metadata for a downloaded track, for drawing it with no connection. */
    fun trackOf(trackUri: String): CatalogTrack? = accounts.locked {
        accounts.capture()?.let { _index.value.tracks[trackUri] }
    }

    /**
     * One immutable index snapshot, in owner order, including repeated and pending
     * tracks. Context dates never come from the shared audio metadata. Legacy
     * occurrences without a date stay unknown until this owner is refreshed.
     */
    fun tracksForOwner(ownerUri: String): List<CatalogTrack> {
        if (accounts.capture() == null) return emptyList()
        val snapshot = _index.value
        val occurrences = snapshot.ownerOccurrences[ownerUri].orEmpty()
        return snapshot.owners[ownerUri].orEmpty().mapIndexedNotNull { index, uri ->
            val track = snapshot.tracks[uri] ?: return@mapIndexedNotNull null
            val occurrence = occurrences.getOrNull(index)?.takeIf { it.uri == uri }
            track.copy(addedAt = occurrence?.addedAt, listedAs = null)
        }
    }

    /**
     * A collection of this phone's as a list to go by, for the watch; null when it is not one. With the songs that are not
     * here for want of a name, or the watch would take them for gone. Whole only when its source was, one that 2.0 had cut
     * short here would cut it on the wrist too; and not with a song that has two addresses, the watch's may be the other.
     */
    fun listForOwner(ownerUri: String): TrackList? = accounts.locked {
        val index = _index.value
        if (accounts.capture() == null) null
        else index.owners[ownerUri]?.let { songs ->
            TrackList(songs.map { TrackRow(it, index.tracks[it]) } + index.unnamed[ownerUri].orEmpty().map { TrackRow(it, null) },
                whole = ownerUri in index.wholeOwners && index.ownerOccurrences[ownerUri].orEmpty().none { it.other != null })
        }
    }

    fun originalLegacyOwner(ownerUri: String): String? = accounts.locked {
        accounts.capture()?.let { _index.value.legacyOwnerUris[ownerUri] }
    }

    fun labelOf(ownerUri: String): OwnerLabel? = accounts.locked {
        accounts.capture()?.let { ownerLabel(_index.value, ownerUri) }
    }

    private fun ownerLabel(index: Index, ownerUri: String): OwnerLabel? = index.labels[ownerUri]
        ?: if (ownerUri in index.owners) when (ownerUri) {
            SINGLES -> OwnerLabel(words.getString(dev.lelonio.square.R.string.downloaded_tracks))
            LIKED -> OwnerLabel(words.getString(dev.lelonio.square.R.string.liked_songs))
            else -> null
        } else null

    fun totalBytes(): Long = accounts.locked {
        if (accounts.capture() == null) 0L else _files.value.values.sumOf { it.bytes }
    }

    fun bytesOf(ownerUri: String): Long {
        if (accounts.capture() == null) return 0L
        val files = _files.value
        return _owners.value[ownerUri].orEmpty().sumOf { files[it]?.bytes ?: 0L }
    }

    // ------------------------------------------------------------ what to own

    // Process-local fences, protected by writeLock; never persisted. A replacement
    // invalidates readers even if its URI sequence (and dates) are identical.
    class OwnerRefreshToken internal constructor(
        internal val store: DownloadStore,
        internal val ownerUri: String,
        internal val fence: Any,
        internal val access: AccountLocalDataCoordinator.Access,
        internal val consent: () -> Boolean,
    )

    enum class OwnerRefreshResult { STALE, UNCHANGED, METADATA, MEMBERSHIP }

    /** Capture BEFORE reading the source. Only liked-song opt-in may create an owner. */
    suspend fun beginOwnerRefresh(
        access: AccountLocalDataCoordinator.Access,
        ownerUri: String,
        allowCreate: Boolean = false,
        consent: () -> Boolean = { false },
    ): OwnerRefreshToken? = if (!ready()) null else mutate(access) {
        if ((ownerUri == LIKED && settings != null && !activeOwner(LIKED)) ||
            (!allowCreate && ownerUri !in _index.value.owners) ||
            (allowCreate && (ownerUri != LIKED || !consent()))) return@mutate null
        val requiredConsent = if (allowCreate) consent else ({ true })
        OwnerRefreshToken(this, ownerUri, ownerRefreshFences.getOrPut(ownerUri) { Any() }, access, requiredConsent)
    }

    /**
     * First accepted response wins among reads sharing a fence, including a
     * no-op response. Explicit replacement/removal always invalidates that fence.
     * Empty responses retain the existing collection policy and consume nothing.
     * Dates are compared by owner and position; shared track metadata is untouched.
     *
     * What [list] may take away is [songsAfterReading]'s to say, and nobody else's. One of more than one page takes away
     * nothing until it is read the same again.
     */
    suspend fun refreshOwner(
        token: OwnerRefreshToken,
        list: TrackList,
        label: OwnerLabel?,
    ): OwnerRefreshResult {
        if (!accounts.isCurrent(token.access)) return OwnerRefreshResult.STALE
        return try {
            mutate(token.access) {
                val uri = token.ownerUri
                if (token.store !== this || !token.consent() || ownerRefreshFences[uri] !== token.fence) {
                    return@mutate OwnerRefreshResult.STALE
                }
                if (list.tracks.isEmpty()) return@mutate OwnerRefreshResult.UNCHANGED
                val current = _index.value
                ownerRefreshFences[uri] = Any()
                val reading = readingOf(current, uri, list)
                if (current.owners[uri] != reading.occurrences.map { it.uri }) {
                    replaceOwnerLocked(uri, list.tracks, label, resetFailures = false, reading = reading)
                    return@mutate OwnerRefreshResult.MEMBERSHIP
                }
                val next = current.after(uri, reading).copy(incompleteOwners = current.incompleteOwners - uri,
                    ownerOccurrences = current.ownerOccurrences + (uri to reading.occurrences),
                    labels = if (label != null) current.labels + (uri to label) else current.labels)
                if (occurrencesFor(current, uri) == reading.occurrences &&
                    next.copy(ownerOccurrences = current.ownerOccurrences) == current) {
                    return@mutate OwnerRefreshResult.UNCHANGED
                }
                commit(next)
                OwnerRefreshResult.METADATA
            }
        } catch (cancelled: CancellationException) {
            if (!accounts.isCurrent(token.access)) OwnerRefreshResult.STALE else throw cancelled
        }
    }

    /** What a collection has after a list of it was read: see [readingOf]. */
    private class Reading(val occurrences: List<OwnerOccurrence>, val unnamed: List<String>, val sure: Boolean, val print: String?)

    /**
     * What [ownerUri] wants once [list] was read. A song of it that came with no more than its address is there if it
     * was already; a new one waits for a reading that names it, and is not forgotten meanwhile.
     */
    private fun readingOf(current: Index, ownerUri: String, list: TrackList): Reading {
        val sure = list.sure(current.lastPrints[ownerUri])
        val before = occurrencesFor(current, ownerUri)
        val had = before.associateBy { it.uri }
        val others = before.filter { it.other != null }.associateBy { it.other }
        val unnamed = mutableListOf<String>()
        val read = list.rows.mapNotNull { row ->
            // The same song under the address it already has here: not another one. The one the list has it at goes first,
            // because the one it is given at may be here as well, for another entry.
            val here = row.also?.let { had[it] } ?: had[row.uri] ?: others[row.uri] ?: row.also?.let { others[it] }
            val other = listOf(row.uri, row.also, here?.other).firstOrNull { it != null && it != (here?.uri ?: row.uri) }
            when {
                row.track != null -> OwnerOccurrence(here?.uri ?: row.uri, row.track.addedAt, other)
                here != null -> here.copy(other = other)
                // On the phone already, for another collection: named there, and of this one too.
                row.uri in current.files && row.uri in current.tracks -> OwnerOccurrence(row.uri, other = other)
                else -> null.also { unnamed += row.uri }
            }
        }
        val listed = read.groupBy { it.uri }.mapValues { (_, same) -> ArrayDeque(same) }
        val after = songsAfterReading(before.map { it.uri }, read.map { it.uri }, sure)
            .map { listed[it]?.removeFirstOrNull() ?: had[it] ?: OwnerOccurrence(it) }
        val wanted = after.map { it.uri }.toSet()
        // One that is there under another address now: the file there is stays until the other one has come.
        val coming = if (sure) list.tracks.filter { it.uri in wanted && it.uri !in current.files }.map { it.name to it.artist }.toSet() else emptySet()
        val until = before.filter { it.uri !in wanted && it.uri in current.files && current.tracks[it.uri]?.run { name to artist } in coming }
        val waiting = if (sure) unnamed else (current.unnamed[ownerUri].orEmpty() + unnamed).distinct().filter { it !in wanted }
        return Reading(after + until, waiting, sure, if (list.whole && !list.atOnce) list.print else null)
    }

    private fun Index.after(ownerUri: String, reading: Reading) = copy(
        wholeOwners = if (reading.sure) wholeOwners + ownerUri else wholeOwners,
        unnamed = if (reading.unnamed.isEmpty()) unnamed - ownerUri else unnamed + (ownerUri to reading.unnamed),
        lastPrints = if (reading.print == null) lastPrints - ownerUri else lastPrints + (ownerUri to reading.print),
    )

    /** The person asked for these too: they are added to what [ownerUri] has, and nothing leaves it. */
    suspend fun keepAlso(access: AccountLocalDataCoordinator.Access, ownerUri: String, tracks: List<CatalogTrack>, label: OwnerLabel?) =
        mutate(access) {
            replaceOwnerLocked(ownerUri, tracks, label, reading = readingOf(_index.value, ownerUri, TrackList.some(tracks)))
        }

    /**
     * Records that [ownerUri] wants these tracks and no others, whatever it wanted before. The tests set the scene with
     * it; the app has [refreshOwner] for a list that was read, and [keepAlso] for songs somebody asks for.
     */
    suspend fun setOwner(
        access: AccountLocalDataCoordinator.Access,
        ownerUri: String,
        tracks: List<CatalogTrack>,
        label: OwnerLabel?,
    ) = mutate(access) {
        replaceOwnerLocked(ownerUri, tracks, label)
    }

    /**
     * Explicit keep plus its refresh fence in ONE transaction. The caller may already be reading
     * this source, before this owner existed. Only that keep's token may finish its partial list;
     * removal, another explicit keep, another accepted refresh or an account change revokes it.
     */
    suspend fun keepOwnerFromRead(
        access: AccountLocalDataCoordinator.Access,
        ownerUri: String,
        tracks: List<CatalogTrack>,
        label: OwnerLabel?,
        sourceComplete: Boolean,
        consent: () -> Boolean = { true },
    ): OwnerRefreshToken = mutate(access) {
        check(consent()) { "Source read was revoked" }
        replaceOwnerLocked(ownerUri, tracks, label, sourceComplete = sourceComplete,
            reading = readingOf(_index.value, ownerUri, TrackList.some(tracks)))
        OwnerRefreshToken(this, ownerUri, ownerRefreshFences.getValue(ownerUri), access, consent)
    }

    private fun reusableFiles(uris: Collection<String>): Map<String, FileRecord> {
        val shared = book.assets
        return uris.mapNotNull { uri ->
            shared[uri]?.takeIf { audioFile(it.trackId).isFile }?.let { uri to it }
        }.toMap()
    }

    private fun replaceOwnerLocked(
        ownerUri: String,
        tracks: List<CatalogTrack>,
        label: OwnerLabel?,
        sourceComplete: Boolean = true,
        resetFailures: Boolean = true,
        reading: Reading = Reading(tracks.map { OwnerOccurrence(it.uri, it.addedAt) }, emptyList(), sure = true, print = null),
    ) {
        ownerRefreshFences[ownerUri] = Any()
        val current = _index.value
        val songs = reading.occurrences.map { it.uri }
        commit(
            current.after(ownerUri, reading).copy(
                files = reusableFiles(songs) + current.files,
                owners = current.owners + (ownerUri to songs),
                tracks = current.tracks + tracks.associate { it.uri to it.copy(addedAt = null) },
                ownerOccurrences = current.ownerOccurrences + (ownerUri to reading.occurrences),
                labels = label?.let { current.labels + (ownerUri to it) } ?: current.labels,
                // Asking again is the listener saying "try this", so the record
                // of past failures for these tracks goes.
                failures = if (resetFailures) current.failures - tracks.map { it.uri }.toSet() else current.failures,
                incompleteOwners = if (sourceComplete) current.incompleteOwners - ownerUri
                    else current.incompleteOwners + ownerUri,
            ),
        )
    }

    /** Adds one track to the loose collection of singles. */
    suspend fun addSingle(access: AccountLocalDataCoordinator.Access, track: CatalogTrack) {
        mutate(access) {
            val current = _index.value
            val existing = current.owners[SINGLES].orEmpty()
            if (existing.contains(track.uri)) return@mutate
            ownerRefreshFences[SINGLES] = Any()
            commit(
                current.copy(
                    files = reusableFiles(listOf(track.uri)) + current.files,
                    owners = current.owners + (SINGLES to existing + track.uri),
                    tracks = current.tracks + (track.uri to track.copy(addedAt = null)),
                    // The source playlist's date is not an addition date in singles.
                    ownerOccurrences = current.ownerOccurrences + (SINGLES to
                        (occurrencesFor(current, SINGLES) + OwnerOccurrence(track.uri))),
                    failures = current.failures - track.uri,
                ),
            )
        }
    }

    suspend fun removeSingle(access: AccountLocalDataCoordinator.Access, trackUri: String) {
        mutate(access) {
            val current = _index.value
            val existing = current.owners[SINGLES].orEmpty()
            if (!existing.contains(trackUri)) return@mutate
            ownerRefreshFences[SINGLES] = Any()
            commit(current.copy(
                owners = current.owners + (SINGLES to existing - trackUri),
                ownerOccurrences = current.ownerOccurrences + (SINGLES to
                    occurrencesFor(current, SINGLES).filterNot { it.uri == trackUri }),
            ))
        }
    }

    /**
     * Forgets an owner. What it was alone in wanting is left for [pruneOrphans].
     *
     * Deliberately two steps. Pruning here would drop the files from the index
     * with nobody left holding a list of what to delete, and the audio would
     * stay on disk for good — several hundred megabytes that nothing in the app
     * could ever see again, let alone remove.
     */
    suspend fun removeOwner(access: AccountLocalDataCoordinator.Access, ownerUri: String,
        confirmed: () -> Boolean = { true }) = mutate(access) {
        if (!confirmed()) return@mutate
        ownerRefreshFences.remove(ownerUri)
        val current = _index.value
        if (ownerUri !in current.owners) return@mutate
        commit(
            current.copy(
                owners = current.owners - ownerUri,
                ownerOccurrences = current.ownerOccurrences - ownerUri,
                labels = current.labels - ownerUri,
                legacyOwnerUris = current.legacyOwnerUris - ownerUri,
                incompleteOwners = current.incompleteOwners - ownerUri,
                wholeOwners = current.wholeOwners - ownerUri,
                unnamed = current.unnamed - ownerUri,
                lastPrints = current.lastPrints - ownerUri,
            ),
        )
    }

    // ---------------------------------------------------- what the queue says

    fun onProgress(access: AccountLocalDataCoordinator.Access, trackUri: String, fraction: Float) =
        accounts.locked {
            if (!accounts.isCurrent(access) || !isWanted(trackUri)) return@locked
            _progress.value = _progress.value + (trackUri to fraction.coerceIn(0f, 1f))
            updateOwnerStates()
        }

    fun clearProgress(access: AccountLocalDataCoordinator.Access, trackUri: String) = accounts.locked {
        if (!accounts.isCurrent(access)) return@locked
        _progress.value = _progress.value - trackUri
        updateOwnerStates()
    }

    suspend fun onCompleted(access: AccountLocalDataCoordinator.Access, trackUri: String, record: FileRecord) {
        mutate(access) {
            if (!isWanted(trackUri)) return@mutate
            val current = _index.value
            commit(
                current.copy(
                    files = current.files + (trackUri to record),
                    failures = current.failures - trackUri,
                ),
                completedId = record.trackId,
            )
            _progress.value = _progress.value - trackUri
            updateOwnerStates()
        }
    }

    /**
     * [networks]: the way to Spotify failed, not the song (R-12, 21/12). It is
     * tried again ever less often, as any other, and more times; then it rests
     * until the network changes or somebody presses «retry» (B-3, 22/12: it was
     * asked for every sixteen seconds, with no end).
     */
    suspend fun onFailed(access: AccountLocalDataCoordinator.Access, trackUri: String, reason: String,
        networks: Boolean = false) {
        mutate(access) {
            if (!isWanted(trackUri)) return@mutate
            val current = _index.value
            val before = current.failures[trackUri]
            commit(
                current.copy(
                    failures = current.failures + (
                        trackUri to Failure(
                            reason = reason,
                            attempts = (before?.takeIf { it.network == networks }?.attempts ?: 0) + 1,
                            at = clock(),
                            network = networks,
                        )
                        ),
                ),
            )
            _progress.value = _progress.value - trackUri
            updateOwnerStates()
        }
    }

    /** The network has brought none of them for long enough: what is still missing rests until it changes. */
    suspend fun restOnNetwork(access: AccountLocalDataCoordinator.Access, reason: String) = mutate(access) {
        val current = _index.value
        val missing = current.owners.filterKeys(::activeOwner).values.flatten()
            .filter { it !in current.files && current.failures[it]?.resting != true }
        commit(current.copy(failures = current.failures +
            missing.associateWith { Failure(reason, MAX_NETWORK_ATTEMPTS, clock(), network = true) }))
        updateOwnerStates()
    }

    /** Whether something is waiting only for another network. */
    fun restsOnNetwork(): Boolean = givenUp().any { _failures.value[it]?.network == true }

    /** Another network, or the same one working again: what failed for the old one starts afresh. True when there was any. */
    suspend fun networkChanged(access: AccountLocalDataCoordinator.Access): Boolean = mutate(access) {
        val current = _index.value
        val left = current.failures.filterValues { !it.network }
        if (left.size == current.failures.size) return@mutate false
        commit(current.copy(failures = left))
        updateOwnerStates()
        true
    }

    /** Explicit collection retry without replacing membership or revoking an in-progress source read. */
    suspend fun retryOwnerFailed(access: AccountLocalDataCoordinator.Access, ownerUri: String): Boolean = mutate(access) {
        val current = _index.value
        val wanted = current.owners[ownerUri]?.toSet() ?: return@mutate false
        val missingFailures = current.failures.keys.filter { it in wanted && it !in current.files }.toSet()
        if (missingFailures.isEmpty()) return@mutate false
        commit(current.copy(failures = current.failures - missingFailures))
        true
    }

    /** Forgets past failures so [pending] offers those tracks again. */
    suspend fun retryFailed(access: AccountLocalDataCoordinator.Access) = mutate(access) {
        commit(_index.value.copy(failures = emptyMap()))
    }

    // ------------------------------------------------------------ tidying up

    /**
     * Deletes files, metadata and labels nothing claims any more.
     *
     * This is the other half of the owner model: [removeOwner] only forgets who
     * wanted a track, and this is what notices that nobody does. Deliberately
     * separate, so removing one playlist never deletes a file another playlist
     * is still holding.
     *
     * Runs the synchronous native deletion callback while the global reference check
     * is still locked. Only after the queue has joined may we also remove unused extras.
     */
    suspend fun pruneOrphans(
        access: AccountLocalDataCoordinator.Access,
        deleteAudio: (String) -> Unit,
    ) {
        val removed = mutate(access) { pruneLocked(access, deleteAudio) }
        sweepExtras(access, explicit = false, removedReferences = removed)
    }

    /** Clear this account and the unassigned songs covered by the confirmation in Settings. */
    suspend fun clearAll(
        access: AccountLocalDataCoordinator.Access,
        deleteAudio: (String) -> Unit,
    ) = mutate(access) {
        forgetOwnersLocked()
        pruneLocked(access, deleteAudio)
        dropStraysLocked()
        // The songs that were half way: no list has them any more, and nothing would ever finish them.
        partials().toList().forEach { it.delete() }
    }.also { sweepExtras(access, explicit = true) }

    private fun partials() = File(root, "audio").walk().filter { it.isFile && ".part" in it.name }

    private fun protectedIds(indexes: Collection<Index>) = buildSet<String> {
        for (index in indexes) {
            index.files.values.mapTo(this) { it.trackId }
            index.files.keys.mapNotNullTo(this, SpotifyIds::trackHex)
            index.owners.values.forEach { songs ->
                songs.mapNotNullTo(this) { book.assets[it]?.trackId }
                songs.mapNotNullTo(this, SpotifyIds::trackHex)
            }
        }
    }

    // A native rename may have completed after forgetOwners, or just before a crash.
    // Never adopt it into the active account. Ignore unrelated files in the audio tree.
    private fun unlisted(audio: Set<String>, claimed: Set<String>): Set<String> =
        (audio - claimed).filterTo(mutableSetOf()) { id ->
            safeShardId(id) && (id in book.strays || NATIVE_ID.matches(id) || cardFile(id).isFile)
        }

    private fun countUnlisted(audio: Map<String, Long>, ids: Set<String>) {
        straySizes.clear()
        ids.forEach { id -> straySizes[id] = audio.getValue(id) }
        _legacy.value = _legacy.value.copy(strays = straySizes.size, strayBytes = straySizes.values.sum())
    }

    /** Project the same sweep after removing only this account. Never delete or migrate a file here. */
    internal suspend fun removableBytes(access: AccountLocalDataCoordinator.Access): Long? =
        if (!ready()) null else sweepExtras(access, explicit = true, measure = true).takeIf { accounts.isCurrent(access) }

    // Keep the index stable while walking the disk, without holding the account monitor during I/O.
    private suspend fun sweepExtras(access: AccountLocalDataCoordinator.Access, explicit: Boolean,
        measure: Boolean = false, removedReferences: Boolean = false) =
        withContext(ioDispatcher) {
            writeLock.withLock {
                var bytes = 0L
                val extras = File(root, "extras")
                if (!accounts.isCurrent(access)) return@withLock bytes
                // A network change can resume the queue repeatedly. One startup pass per store,
                // then only when a reference was removed. A preview never consumes the pass.
                if (!explicit && (oldUnreadable || !removedReferences && (checkedExtras || justRepaired))) return@withLock bytes
                if (!measure) checkedExtras = true
                try {
                    val remaining = book.accounts.filterKeys { !measure || it != access.namespace }.values + listOfNotNull(book.legacy)
                    val kept = protectedIds(remaining)
                    val audio = downloadedAudio(root)
                    val assets = book.assets.values.mapTo(mutableSetOf()) { it.trackId }
                    val loose = unlisted(audio.keys, assets + kept)
                    countUnlisted(audio, loose)
                    val removed = if (measure) (assets + book.strays + loose) - kept else emptySet()
                    if (measure) bytes = partials().sumOf { it.length() } + removed.filter(::safeShardId).sumOf {
                        (audio[it] ?: 0L) + (cardFile(it).downloadSize() ?: 0L)
                    }
                    if (!extras.isDirectory) return@withLock bytes
                    val covers = PlaybackStore(appContext).savedCovers()?.toMutableSet() ?: return@withLock bytes
                    remaining.forEach { index -> index.labels.values.mapNotNullTo(covers) { it.artworkUrl } }
                    val tracks = remaining.flatMap { it.tracks.values }
                    val songs = remaining.flatMapTo(mutableSetOf()) { it.files.keys + it.owners.values.flatten() }
                    val artists = tracks.flatMapTo(mutableSetOf()) { listOfNotNull(it.artistUri) + it.artists.mapNotNull { a -> a.uri } }
                    // The index already has most covers. A torn card must not invalidate those entries.
                    val listedCovers = mutableSetOf<String>()
                    for (index in remaining) for ((uri, track) in index.tracks) {
                        val cover = track.artworkUrl?.takeIf { it.isNotBlank() } ?: continue
                        covers += cover
                        (index.files[uri] ?: book.assets[uri])?.let { listedCovers += it.trackId }
                    }
                    var artKnown = true
                    for (id in audio.keys - removed - listedCovers) {
                        if (id !in kept && id !in loose) continue
                        val card = cardOf(id)
                        if (card == null) {
                            if (id in loose) return@withLock bytes // no URI for lyrics or Canvas either
                            artKnown = false
                            continue
                        }
                        songs += card.uri
                        card.coverUrl?.let(covers::add)
                        card.artists.mapNotNullTo(artists) { it.uri }
                    }
                    val safeCovers = if (!artKnown) null else try {
                        val archive = history ?: (appContext as? dev.lelonio.square.SquareApplication)?.listeningHistory
                        covers + DownloadCoverReferences.local(appContext, archive)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null // The other extras can be checked independently. Leave the entire art directory alone.
                    }
                    bytes += dev.lelonio.square.download.DownloadExtras.sweep(songs, safeCovers, artists, !measure, extras)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    android.util.Log.w("DownloadStore", "could not check all download extras")
                }
                bytes
            }
        }

    /** Only the explicit "Remove all" reaches here. Keep every other account's files and outstanding requests. */
    private fun dropStraysLocked() {
        val protectedIds = protectedIds(book.accounts.values + listOfNotNull(book.legacy)) + book.assets.values.map { it.trackId }
        val loose = unlisted(downloadedAudio(root).keys, protectedIds)
        for (id in (book.strays + loose) - protectedIds) {
            if (!safeShardId(id)) continue
            Files.deleteIfExists(audioFile(id).toPath())
            Files.deleteIfExists(cardFile(id).toPath())
        }
        val next = book.copy(strays = book.strays.intersect(protectedIds))
        if (next != book) persist(next)
        book = next
        straySizes.clear()
        _legacy.value = legacyStatus(next)
        updateRecoveryNotice()
    }

    /**
     * Nothing is wanted any more, and the files are still there: for whoever has to stop the queue before
     * deleting them, and must not have it find more to do meanwhile.
     */
    suspend fun forgetOwners(access: AccountLocalDataCoordinator.Access, settings: DownloadSettingsStore? = this.settings) = mutate(access) {
        if (settings == null) forgetOwnersLocked() else settings.setLiked(access, false, ::forgetOwnersLocked)
    }

    private fun forgetOwnersLocked() {
        ownerRefreshFences.clear()
        commit(_index.value.copy(owners = emptyMap(), ownerOccurrences = emptyMap(), labels = emptyMap(),
            legacyOwnerUris = emptyMap(), incompleteOwners = emptySet(), wholeOwners = emptySet(),
            unnamed = emptyMap(), lastPrints = emptyMap()))
        _progress.value = emptyMap()
    }

    private fun pruneLocked(access: AccountLocalDataCoordinator.Access, deleteAudio: (String) -> Unit): Boolean {
        val current = _index.value
        val claimed = current.owners.values.flatten().toSet()
        val orphaned = current.files.keys.filterNot(claimed::contains).toSet()
        val others = book.accounts.filterKeys { it != access.namespace }.values + listOfNotNull(book.legacy)
        val retired = mutableSetOf<String>()
        // Include physical records left between the last two namespaces' removals. A namespace
        // may own a pending track without yet having its own completion record.
        for ((uri, record) in book.assets) {
            if (uri in claimed || (uri in current.files && uri !in orphaned)) continue
            val referencedHere = claimed.any { key -> book.assets[key]?.trackId == record.trackId }
            val referenced = referencedHere || others.any { other ->
                uri in other.files || other.owners.values.any { uri in it } ||
                    other.files.values.any { it.trackId == record.trackId } ||
                    other.owners.values.flatten().any { book.assets[it]?.trackId == record.trackId }
            }
            // No suspending/network callback here. The queue must have really joined before GC.
            // Failure retains the physical record for retry; account data and bytes stay recoverable.
            if (!referenced) {
                // A request alone is no reason to remove a stray. Only a committed completion
                // takes its id out of strays, even if the engine reused the bytes already here.
                val retained = repaired && book.strays.isNotEmpty() &&
                    (record.trackId in book.strays || SpotifyIds.trackHex(uri)?.let(book.strays::contains) == true)
                if (!retained) deleteAudio(uri)
                retired += uri
            }
        }
        val stranded = current.tracks.keys.filterNot(claimed::contains).toSet()
        if (orphaned.isEmpty() && stranded.isEmpty() && retired.isEmpty()) return false
        commit(current.copy(files = current.files - orphaned, tracks = current.tracks - stranded,
            failures = current.failures - stranded), retired)
        return true
    }

    /**
     * The question, only when there is a doubt: another account has downloads here too, or [load] would have settled
     * it. Null for who has already left it for later, unless it is them asking ([again]), and when there is not one song.
     */
    suspend fun beginLegacyAssignment(access: AccountLocalDataCoordinator.Access, again: Boolean = false): LegacyAssignment? =
        mutate(access) {
            if (!again && access.namespace in book.legacyPostponedBy || _legacy.value.files == 0) null
            else book.legacy?.let { LegacyAssignment(this, access, legacyFingerprint(it)) }
        }

    /**
     * The account the question was put to, if it is still the one in: the network going and coming back while it is
     * being read makes another access of the same sign-in, and the answer is as good.
     */
    private fun answering(choice: LegacyAssignment): AccountLocalDataCoordinator.Access =
        accounts.capture()?.takeIf { it.binding == choice.access.binding } ?: choice.access

    fun stillAsked(choice: LegacyAssignment): Boolean = accounts.isCurrent(answering(choice))

    /** «Later»: this account is not asked again by itself. */
    suspend fun postponeLegacyAssignment(choice: LegacyAssignment) = mutate(answering(choice)) {
        if (book.legacy == null || choice.access.namespace in book.legacyPostponedBy) return@mutate
        val next = book.copy(legacyPostponedBy = book.legacyPostponedBy + choice.access.namespace)
        persist(next)
        book = next
    }

    /**
     * One atomic commit is the journal: before publication the old pending document wins;
     * after it, the full destination plus consumed decision wins. No file move, deletion,
     * network request, consent or partial multi-file transition is needed on restart.
     */
    suspend fun confirmLegacyAssignment(choice: LegacyAssignment) = mutate(answering(choice)) {
        require(choice.store === this) { "Legacy choice belongs to another store" }
        val legacy = checkNotNull(book.legacy) { "Legacy downloads already assigned" }
        check(choice.fingerprint == legacyFingerprint(legacy)) { "Legacy downloads changed" }
        val access = checkNotNull(accounts.capture())
        val next = takeLegacy(book, legacy, access)
        persist(next) // on failure, pending state and memory remain unchanged
        book = next
        _legacy.value = legacyStatus(next)
        _found.value = next.found
        publish(next.accounts.getValue(access.namespace))
    }

    private fun legacyFingerprint(index: Index) = digest(json.encodeToString(Index.serializer(), index))
    private fun digest(value: String): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun safeShardId(id: String) = id.length > 2 && id.none { it == '.' || it == '/' || it == '\\' }

    private fun legacyStatus(book: AccountIndex): LegacyStatus {
        val ids = book.strays + straySizes.keys
        val known = if (ids.isEmpty()) emptySet() else book.assets.values.map { it.trackId }.toSet()
        straySizes.clear()
        for (id in ids - known) {
            if (safeShardId(id)) audioFile(id).downloadSize()?.let { straySizes[id] = it }
        }
        // The size is public in Settings. A repaired index never offers the old assignment dialog.
        val old = book.legacy?.takeUnless { repaired }
        val there = old?.files.orEmpty().values.filter { audioFile(it.trackId).isFile }
        return LegacyStatus(old != null, old?.owners.orEmpty().size, there.size, there.sumOf { it.bytes },
            straySizes.size, straySizes.values.sum(), afterRepair = repaired)
    }

    // ------------------------------------------------------------- internals

    private fun occurrencesFor(index: Index, ownerUri: String): List<OwnerOccurrence> =
        index.owners[ownerUri].orEmpty().mapIndexed { position, uri ->
            index.ownerOccurrences[ownerUri]?.getOrNull(position)?.takeIf { it.uri == uri }
                ?: OwnerOccurrence(uri)
        }

    private fun audioFile(trackId: String): File =
        File(File(root, "audio"), trackId.take(2)).resolve(trackId.drop(2))

    private fun publish(index: Index) {
        _ownerStates.value = emptyMap()
        val effective = index.copy(files = index.files.mapValues { (uri, record) -> book.assets[uri] ?: record })
        _index.value = effective
        _files.value = effective.files
        _owners.value = index.owners
        _ownerLabels.value = index.owners.keys.mapNotNull { uri ->
            ownerLabel(effective, uri)?.let { uri to it }
        }.toMap()
        _failures.value = index.failures
        _incompleteOwners.value = index.incompleteOwners
        updateOwnerStates()
        updateRecoveryNotice()
    }

    private fun updateOwnerStates() {
        val access = accounts.capture()
        if (access == null) { _ownerStates.value = emptyMap(); return }
        val states = _owners.value.keys.associateWith(::ownerState)
        _ownerStates.value = if (accounts.isCurrent(access)) states else emptyMap()
    }

    private fun persist(next: AccountIndex) {
        root.mkdirs()
        persistIndex(indexFile, json.encodeToString(AccountIndex.serializer(), next))
    }

    private fun commit(index: Index, retiredAssets: Set<String> = emptySet(), completedId: String? = null) {
        val access = checkNotNull(accounts.capture())
        val reclaimed = completedId?.takeIf { it in book.strays || it in straySizes }
        val next = book.copy(accounts = book.accounts + (access.namespace to index),
            assets = (book.assets + index.files) - retiredAssets,
            strays = if (reclaimed == null) book.strays else book.strays - reclaimed)
        persist(next)
        book = next
        if (reclaimed != null) straySizes.remove(reclaimed)?.let { bytes ->
            val status = _legacy.value
            _legacy.value = status.copy(strays = straySizes.size, strayBytes = status.strayBytes - bytes)
        }
        accounts.use(access) { publish(index) }
    }

    companion object {
        /**
         * How many times one track is tried before it is left alone.
         *
         * Reached, it is not an error state to recover from: some tracks are
         * simply not served to this account, and a playlist that stops at 38 of
         * 40 is telling the truth. The listener can ask again from the
         * downloads panel, which is what [retryFailed] is for.
         */
        const val MAX_ATTEMPTS = 5

        /** The same for a network that brings nothing: about a quarter of an hour of ever longer waits. */
        const val MAX_NETWORK_ATTEMPTS = 10

        /** How long to leave alone what has failed [attempts] times in a row. */
        fun backoff(attempts: Int): Long = (2_000L shl (attempts - 1).coerceIn(0, 8)).coerceAtMost(5L * 60 * 1000)

        const val DIR_NAME = "downloads"
        private const val INDEX_NAME = "index.json"
        private val NATIVE_ID = Regex("[0-9a-f]{32}")
        private val AUDIO_KEY = Regex("[0-9a-fA-F]{32}")
        // native/src/downloads.rs::format_from_name
        private val AUDIO_FORMATS = setOf("OGG_VORBIS_96", "OGG_VORBIS_160", "OGG_VORBIS_320",
            "MP3_96", "MP3_160", "MP3_160_ENC", "MP3_256", "MP3_320", "AAC_24", "AAC_48", "AAC_160",
            "AAC_320", "MP4_128", "FLAC_FLAC", "FLAC_FLAC_24BIT", "XHE_AAC_12", "XHE_AAC_16", "XHE_AAC_24", "OTHER5")

        /** The owner every single track downloaded on its own belongs to. */
        const val SINGLES = "downloads:tracks"

        /** The owner the automatic download of the liked songs writes to. */
        const val LIKED = "downloads:liked"

        const val KIND_PLAYLIST = "playlist"
        const val KIND_ALBUM = "album"
        const val KIND_ARTIST = "artist"
    }
}

/** How one track should draw itself. */
sealed interface DownloadState {
    /** Not asked for. Draws nothing at all — see [DownloadStore.stateOf]. */
    data object None : DownloadState
    data object Queued : DownloadState
    data class Running(val progress: Float) : DownloadState
    data object Done : DownloadState
    data class Failed(val reason: String) : DownloadState
}

/** How a playlist, album or artist should draw its button. */
sealed interface OwnerState {
    data object None : OwnerState
    data class Running(val progress: Float, val done: Int, val total: Int) : OwnerState
    data object Complete : OwnerState
    /** Everything that could be fetched was; the rest is not available here. */
    data class Partial(val done: Int, val total: Int) : OwnerState
}
