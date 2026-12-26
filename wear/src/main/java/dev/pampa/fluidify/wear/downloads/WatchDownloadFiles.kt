package dev.pampa.fluidify.wear.downloads

import android.os.StatFs
import android.util.Log
import dev.pampa.fluidify.wear.protocol.SpotifyIds
import dev.pampa.fluidify.wear.protocol.WatchDownloadOwner
import dev.pampa.fluidify.wear.protocol.WearCodec
import dev.pampa.fluidify.wear.protocol.logic.songsAfterReading
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

/** A playlist or album kept on the watch, and the tracks it had when last read. */
@Serializable
data class KeptOwner(
    val uri: String,
    val title: String,
    val tracks: List<String> = emptyList(),
    val artUrl: String? = null,
    val addedAtEpochMs: Long = 0,
)

/**
 * What the watch keeps for offline listening, on its own disk.
 *
 * The files are the native store's (native/src/downloads.rs), laid out the
 * same way as on the phone: `audio/<xx>/<rest>` is the CDN file still
 * encrypted, `meta/<xx>/<rest>.json` its sidecar with the key. The engine reads
 * them when it plays; this class reads them to know what is there, and writes
 * them when a file arrives from the phone over Bluetooth — a byte-for-byte copy
 * of the phone's own download, which is why the watch never has to ask Spotify
 * for a key for it.
 *
 * Which playlists and albums to keep is the watch's list ([owners]), edited
 * from the wrist or the phone.
 *
 * Everything here touches the disk (a list of owners is a file, a track is two), so none of it
 * belongs on the main thread: the screens go through [WatchDownloads.edits].
 */
internal interface DownloadFileAccess {
    fun <T> use(block: () -> T): T
}

/** Immutable account directory. Every file operation is fenced by the captured capability. */
class WatchDownloadFiles internal constructor(
    val root: File,
    private val failures: android.content.SharedPreferences,
    private val access: DownloadFileAccess,
) {

    init { root.mkdirs() }
    private val ownersFile = File(root, "owners.json")
    private class Shared(val owners: MutableStateFlow<List<KeptOwner>>) {
        val failed = MutableStateFlow(false)
        val cleanupFailed = MutableStateFlow(false)
        var sweepFailed = false
        val presence = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
        /** The list on the disk is there and says nothing that can be understood: it is put aside before the next is written. */
        @Volatile var damaged = false
        /** The disk did not give it: it may be whole, and nothing is written over it. */
        @Volatile var unread = false
    }
    private val shared = synchronized(states) {
        states.getOrPut(root.absolutePath) { Shared(MutableStateFlow(emptyList())) }.also { state ->
            synchronized(state) {
                state.owners.value = load(state)
                state.presence.clear()
                state.cleanupFailed.value = state.sweepFailed || removalKeys().isNotEmpty()
            }
        }
    }
    private val _owners = shared.owners

    val owners: StateFlow<List<KeptOwner>> = _owners.asStateFlow()

    private val _saveFailed = shared.failed

    /** True while the list of owners could not be written to the disk (full, most likely). */
    val saveFailed: StateFlow<Boolean> = _saveFailed.asStateFlow()
    internal val cleanupFailed = shared.cleanupFailed.asStateFlow()

    private fun isKeptImpl(uri: String): Boolean = _owners.value.any { it.uri == uri }

    private fun wantsImpl(track: String) = _owners.value.any { track in it.tracks }

    internal fun wants(track: String) = use { wantsImpl(track) }

    /** A native write (including a cancelled one) may have raced the last removal. */
    internal fun finishTransfer(track: String) = use {
        invalidateImpl(track)
        if (!wantsImpl(track)) discardUnwanted(listOf(track))
    }

    /** Whether [uri] is kept and every one of its tracks is on the disk: it can be played without asking anyone. */
    private fun isCompleteImpl(uri: String): Boolean {
        val owner = _owners.value.firstOrNull { it.uri == uri } ?: return false
        return owner.tracks.isNotEmpty() && owner.tracks.all(::has)
    }

    private fun keepImpl(uri: String, title: String, artUrl: String? = null) {
        if (isKept(uri)) return
        save(_owners.value + KeptOwner(uri, title, artUrl = artUrl, addedAtEpochMs = System.currentTimeMillis()))
    }

    /** Stops keeping [uri], and deletes the tracks no other kept owner has. */
    private fun dropImpl(uri: String) {
        // The disk did not give the list, so nobody can say that it is not in it: refused, as every writing is.
        if (shared.unread) save(_owners.value)
        val leaving = _owners.value.firstOrNull { it.uri == uri } ?: return
        val remaining = _owners.value - leaving
        saveEdit(uri, remaining, leaving.tracks)
        failures.edit().remove("whole/$uri").apply()
    }

    /**
     * The owner's list as the phone gives it: a song with no more than an address stays if it is on the disk, whichever
     * list brought it there, and is not looked for.
     */
    private fun followImpl(uri: String, list: CompleteTrackList.Read) {
        val here = list.tracks.filter(::hasImpl)
        setTracksImpl(uri, list.after(here), list.title, list.whole)
    }

    /** The owner's tracks as read now; tracks taken out of the playlist go from the disk too, on [songsAfterReading]'s word. */
    private fun setTracksImpl(uri: String, read: List<String>, title: String?, whole: Boolean) {
        val owner = _owners.value.firstOrNull { it.uri == uri } ?: return
        val tracks = songsAfterReading(owner.tracks, read, whole)
        val removed = owner.tracks.toSet() - tracks.toSet()
        val updated = _owners.value.map { if (it.uri == uri) it.copy(tracks = tracks, title = title ?: it.title) else it }
        // Older watches recorded no proof. Revoke it before a partial write and grant it
        // only after a complete, nonempty list has reached disk.
        val proof = "whole/$uri"
        val complete = whole && read.isNotEmpty()
        if (!complete && failures.contains(proof) && !failures.edit().remove(proof).commit()) return
        saveEdit(uri, updated, removed)
        if (complete && !failures.contains(proof)) failures.edit().putBoolean(proof, true).apply()
    }

    /** Every kept track not yet on the disk, in the order the owners were added. */
    private fun pendingImpl(): List<String> =
        _owners.value.flatMap { it.tracks }.distinct().filterNot { has(it) || unavailable(it) }

    private fun unavailableImpl(uri: String): Boolean = failures.getInt(uri, 0) >= MAX_FAILURES
    private fun recordFailureImpl(uri: String) {
        failures.edit().putInt(uri, (failures.getInt(uri, 0) + 1).coerceAtMost(MAX_FAILURES)).apply()
    }
    private fun clearFailureImpl(uri: String) { clearFailures(listOf(uri)) }

    /** Forgets the failures of [uris] in one edit: one write, not one per track. */
    private fun clearFailures(uris: Collection<String>) {
        if (uris.isEmpty()) return
        val editor = failures.edit()
        uris.forEach { editor.remove(it) }
        editor.apply()
    }
    private fun unavailableCountImpl(): Int = _owners.value.flatMap { it.tracks }.distinct().count { !has(it) && unavailable(it) }

    /**
     * Which tracks are on the disk, as far as this store has looked. The status of the downloads is
     * worked out again at each step of the queue, and each look was two calls to the file system
     * for every track of every kept list: a queue of a thousand tracks did millions. A look is now
     * kept until the store itself changes the track ([adopt], [delete]) or whoever knows the files
     * moved under it — the engine writes its own downloads — says so ([invalidate]).
     */
    private val presence = shared.presence

    private fun hasImpl(trackUri: String): Boolean =
        presence.getOrPut(trackUri) { metaFile(trackUri)?.isFile == true && audioFile(trackUri)?.isFile == true }

    /** Looks at the disk again for [trackUri] next time: its files may have been written or removed by the engine. */
    private fun invalidateImpl(trackUri: String) {
        presence.remove(trackUri)
    }

    /** Looks at the disk again for every track: the start of a pass of the queue. */
    private fun invalidateAllImpl() {
        presence.clear()
    }

    private fun sidecarImpl(trackUri: String): JsonObject? = runCatching {
        val file = metaFile(trackUri)?.takeIf { it.isFile } ?: return null
        WearCodec.json.parseToJsonElement(file.readText()).jsonObject
    }.getOrNull()

    /** The kbps of a stored track's format, read from its sidecar ("OGG_VORBIS_160" is 160). */
    fun kbpsOf(sidecar: JsonObject?): Int? = formatKbps(sidecar?.get("format")?.jsonPrimitive?.contentOrNull)

    private fun audioFileImpl(trackUri: String): File? = shard("audio", trackUri, "")
    private fun partFileImpl(trackUri: String): File? = audioFile(trackUri)?.let { File(it.path + ".part") }
    private fun partIdentityFileImpl(trackUri: String): File? = partFile(trackUri)?.let { File(it.path + ".id") }
    private fun metaFileImpl(trackUri: String): File? = shard("meta", trackUri, ".json")

    /**
     * Files a track that arrived whole: the `.part` becomes the audio file and the
     * sidecar is written last, through a temporary file — its presence is the one
     * signal the engine trusts that a download is complete.
     */
    private fun adoptImpl(trackUri: String, sidecarJson: String): Boolean {
        if (!wantsImpl(trackUri)) {
            discardUnwanted(listOf(trackUri))
            return false
        }
        val part = partFile(trackUri) ?: return false
        val audio = audioFile(trackUri) ?: return false
        val meta = metaFile(trackUri) ?: return false
        if (!part.isFile) return false
        audio.parentFile?.mkdirs()
        if (!part.renameTo(audio)) return false
        meta.parentFile?.mkdirs()
        val tmp = File(meta.path + ".tmp")
        try {
            tmp.writeText(sidecarJson)
        } catch (full: IOException) {
            // No room for even the sidecar: the audio without it is not a download, and is space.
            Log.w(TAG, "sidecar not written for $trackUri: ${full.message}")
            tmp.delete()
            audio.delete()
            return false
        }
        return tmp.renameTo(meta).also {
            if (it) {
                partIdentityFile(trackUri)?.delete()
                clearFailure(trackUri)
                presence[trackUri] = true
            }
        }
    }

    /** A missing, unreadable, incomplete or superseded list is never proof a song is unwanted. */
    private fun confirmedTracks(): Set<String>? = use {
        if (shared.unread || shared.damaged) return@use null
        val lists = confirmedLists(root) ?: return@use null
        if (lists != _owners.value || lists.any { !failures.getBoolean("whole/${it.uri}", false) }) return@use null
        lists.flatMap { it.tracks }.toSet()
    }

    private fun removalKeys() = failures.all.keys.filter { it.startsWith(REMOVE) }
    private fun owed(key: String) = failures.getStringSet(key, emptySet()).orEmpty()
    private fun rememberRemovals(key: String, tracks: Set<String>) {
        if (tracks.isEmpty()) failures.edit().remove(key).apply()
        else if (!failures.edit().putStringSet(key, tracks).commit()) Log.w(TAG, "removals only in memory")
    }

    /** Remember the intended removals before committing the new list. If the commit fails or
     * the watch stops first, the old list still protects every one of its songs on retry. */
    private fun saveEdit(owner: String, updated: List<KeptOwner>, removed: Collection<String>) {
        val key = REMOVE + owner
        val before = owed(key)
        if (removed.isEmpty() && (before.isEmpty() || updated.any { it.uri == owner && it.tracks.isEmpty() })) return save(updated)
        val wanted = updated.flatMap { it.tracks }.toSet()
        val pending = (before + removed) - wanted
        if (pending.isNotEmpty() && pending != before) rememberRemovals(key, pending)
        try {
            save(updated)
        } catch (failure: Exception) {
            rememberRemovals(key, before)
            throw failure
        }
        finishRemoval(key, pending)
    }

    /** A partial list protects its known songs, but cannot veto other explicit removals.
     * The key without an owner is for writes that finished after the removal. */
    private fun discardUnwanted(uris: Collection<String>, key: String = REMOVE) {
        if (shared.unread || shared.damaged) return
        val wanted = _owners.value.flatMap { it.tracks }.toSet()
        finishRemoval(key, (owed(key) + uris) - wanted)
    }

    private fun finishRemoval(key: String, tracks: Set<String>) {
        rememberRemovals(key, deleteAll(tracks))
        reportCleanupFailure()
    }

    /** Only explicit removals get this retry. A keep of that very list can still reuse
     * the files while it waits for its first reading. */
    internal fun retryRemovals() = use {
        if (shared.unread || shared.damaged) return@use
        val keys = removalKeys()
        if (keys.isEmpty() || !diskMatches()) return@use
        for (key in keys) {
            val owner = key.removePrefix(REMOVE)
            if (_owners.value.any { it.uri == owner && it.tracks.isEmpty() }) continue
            discardUnwanted(emptyList(), key)
        }
    }

    private fun deleteAll(uris: Collection<String>): Set<String> {
        val remaining = mutableSetOf<String>()
        for (trackUri in uris) {
            val hex = SpotifyIds.trackHex(trackUri) ?: continue
            if (!removeTrack(hex)) remaining += trackUri
            presence.remove(trackUri)
        }
        clearFailures(uris)
        return remaining
    }

    private fun reportCleanupFailure() {
        val failed = shared.sweepFailed || removalKeys().isNotEmpty()
        if (shared.cleanupFailed.value == failed) return
        shared.cleanupFailed.value = failed
        onChanged?.invoke()
    }

    /** Keep the sidecar if the audio refuses to go. A keep before the retry can still use both. */
    private fun removeTrack(hex: String): Boolean {
        val path = hex.take(2) + "/" + hex.drop(2)
        val audio = File(root, "audio/$path")
        val meta = File(root, "meta/$path.json")
        val songGone = remove(audio) && remove(meta)
        val partGone = remove(File(audio.path + ".part")) && remove(File(audio.path + ".part.id"))
        val tmpGone = remove(File(meta.path + ".tmp"))
        return songGone && partGone && tmpGone
    }

    internal var removeFile: (File) -> Boolean = File::delete
    private fun remove(file: File): Boolean = try {
        val path = file.toPath()
        Files.notExists(path, NOFOLLOW_LINKS) ||
            (Files.isRegularFile(path, NOFOLLOW_LINKS) && !Files.isSymbolicLink(path.parent) &&
                !Files.isSymbolicLink(path.parent.parent) && (removeFile(file) || Files.notExists(path, NOFOLLOW_LINKS)))
    } catch (failure: Exception) {
        Log.w(TAG, "download file not removed", failure)
        false
    }

    /** Explicit maintenance only. Neither opening the store nor counting its contents removes a file. */
    internal fun removeOrphans() = use {
        if (shared.unread || shared.damaged) return@use
        val found = mutableSetOf<String>()
        var failed = false
        for ((kind, pattern) in TRACK_FILES) {
            val folder = File(root, kind)
            if (Files.notExists(folder.toPath(), NOFOLLOW_LINKS)) continue
            if (!Files.isDirectory(folder.toPath(), NOFOLLOW_LINKS)) return@use
            val shards = folder.listFiles() ?: return@use
            for (shard in shards) {
                if (!shard.name.matches(SHARD) || !Files.isDirectory(shard.toPath(), NOFOLLOW_LINKS)) continue
                val names = shard.list() ?: return@use
                for (name in names) {
                    if (name.matches(pattern)) found += shard.name + name.take(30)
                }
            }
        }
        // Check the authority and the disk list after enumeration, immediately before the first edit.
        val wanted = confirmedTracks()?.mapNotNull(SpotifyIds::trackHex)?.toSet() ?: return@use
        found.removeAll(wanted)
        // A failed explicit removal already had its turn in this pass.
        for (key in removalKeys()) found.removeAll(owed(key).mapNotNull(SpotifyIds::trackHex).toSet())
        for (hex in found) if (!removeTrack(hex)) failed = true
        if (found.isNotEmpty()) presence.clear()
        shared.sweepFailed = failed
        reportCleanupFailure()
    }

    /**
     * The kept tracks of [ownerUri] that are on the disk, read from their sidecars:
     * what the watch plays when there is no session to read the playlist through.
     */
    private fun offlineTracksImpl(ownerUri: String): List<dev.lelonio.square.data.CatalogTrack> {
        // A song asked for by itself, whichever kept list it came with.
        val wanted = _owners.value.firstOrNull { it.uri == ownerUri }?.tracks
            ?: listOf(ownerUri).filter { it.startsWith("spotify:track:") }
        return wanted.filter(::has).mapNotNull { uri ->
            val sidecar = sidecar(uri) ?: return@mapNotNull null
            val text = { key: String -> sidecar[key]?.jsonPrimitive?.contentOrNull }
            val artists = runCatching {
                (sidecar["artists"] as? kotlinx.serialization.json.JsonArray).orEmpty().map { element ->
                    val artist = element.jsonObject
                    dev.lelonio.square.data.CatalogArtist(
                        artist["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        artist["uri"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() },
                    )
                }
            }.getOrDefault(emptyList())
            dev.lelonio.square.data.CatalogTrack(
                uri = uri,
                name = text("name").orEmpty(),
                artist = artists.joinToString(", ") { it.name },
                artistUri = artists.firstOrNull()?.uri,
                artists = artists,
                album = text("album").orEmpty(),
                durationMs = text("durationMs")?.toLongOrNull() ?: 0,
                artworkUrl = text("coverUrl")?.takeIf { it.isNotEmpty() },
            )
        }
    }

    private fun ownerStatusImpl(): List<WatchDownloadOwner> = _owners.value.map { owner ->
        WatchDownloadOwner(owner.uri, owner.title, tracks = owner.tracks.size, done = owner.tracks.count(::has), unavailable = owner.tracks.count { !has(it) && unavailable(it) })
    }

    private fun bytesUsedImpl(): Long = root.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    private fun bytesFreeImpl(): Long = runCatching { StatFs(root.path).availableBytes }.getOrDefault(0L)

    private fun shard(kind: String, trackUri: String, suffix: String): File? {
        val hex = SpotifyIds.trackHex(trackUri) ?: return null
        return File(File(File(root, kind), hex.substring(0, 2)), hex.substring(2) + suffix)
    }

    private fun load(into: Shared): List<KeptOwner> {
        into.damaged = false
        into.unread = false
        return try {
            if (Files.notExists(ownersFile.toPath(), NOFOLLOW_LINKS)) return emptyList()
            if (!Files.isRegularFile(ownersFile.toPath(), NOFOLLOW_LINKS)) throw IOException("Not a list file")
            WearCodec.json.decodeFromString(ListSerializer(KeptOwner.serializer()), readLists(ownersFile))
        } catch (failure: IOException) {
            into.unread = true
            Log.w(TAG, "kept lists not read: ${failure.javaClass.simpleName}")
            emptyList()
        } catch (failure: IllegalArgumentException) {
            into.damaged = true
            Log.w(TAG, "kept lists damaged; the songs stay")
            emptyList()
        }
    }

    /** The disk did not give the lists: they are asked for again, and until then nothing is written. */
    internal val unread: Boolean get() = shared.unread

    /** Lists were lost here, and their songs are still on the disk with nothing that leads to them. */
    internal val lostLists: Boolean get() = shared.damaged || asides().any { it.exists() }

    /** At most two are kept: after that the first stays, and the last one takes the place of the one before. */
    private fun asides() = listOf(File(root, DAMAGED), File(root, "$DAMAGED-2"))

    private fun diskMatches(): Boolean = try {
        Files.isRegularFile(ownersFile.toPath(), NOFOLLOW_LINKS) &&
            WearCodec.json.decodeFromString(ListSerializer(KeptOwner.serializer()), readLists(ownersFile)) == _owners.value
    } catch (_: Exception) { false }

    /** Before writing: what could not be understood goes aside, and what the disk did not give is not written over. */
    private fun makeWay() {
        if (shared.unread) throw IOException("The kept lists could not be read")
        if (!shared.damaged) {
            // A pinned handle can outlive a disk error. Never replace a list we can no longer verify.
            if (_owners.value.isEmpty() && Files.notExists(ownersFile.toPath(), NOFOLLOW_LINKS)) return
            if (!diskMatches()) {
                shared.unread = true
                throw IOException("The kept lists could not be checked")
            }
            return
        }
        val aside = asides().let { (first, second) -> if (first.exists()) second else first }
        if (ownersFile.exists() && !ownersFile.renameTo(aside)) throw IOException("The damaged lists could not be put aside")
        shared.damaged = false
    }

    /**
     * The disk first. Only the committed list can change the screen or authorise a removal.
     */
    private fun save(owners: List<KeptOwner>) {
        val tmp = File(ownersFile.path + ".tmp")
        try {
            makeWay()
            // On the disk before it takes the old list's place: a watch switched off right after must
            // not come back to an empty one.
            java.io.FileOutputStream(tmp).use {
                it.write(WearCodec.json.encodeToString(ListSerializer(KeptOwner.serializer()), owners).encodeToByteArray())
                it.fd.sync()
            }
            check(tmp.renameTo(ownersFile)) { "Kept list not committed" }
            _saveFailed.value = false
            _owners.value = owners
            onChanged?.invoke()
        } catch (failed: Exception) {
            tmp.delete()
            _saveFailed.value = true
            onChanged?.invoke()
            throw failed
        }
    }
    internal var onChanged: (() -> Unit)? = null
    internal fun importLegacy(legacy: List<KeptOwner>): Unit = use {
        val existing = _owners.value.map { it.uri }.toSet()
        // A list kept again and never read yet knows no songs: the older one does.
        val known = legacy.associateBy { it.uri }
        save(_owners.value.map { own -> if (own.tracks.isEmpty()) own.copy(tracks = known[own.uri]?.tracks.orEmpty()) else own } +
            legacy.filterNot { it.uri in existing })
    }

    fun isKept(uri: String): Boolean = use { isKeptImpl(uri) }
    fun isComplete(uri: String): Boolean = use { isCompleteImpl(uri) }
    fun keep(uri: String, title: String, artUrl: String? = null): Unit = use { keepImpl(uri, title, artUrl) }
    fun drop(uri: String): Unit = use { dropImpl(uri) }
    fun setTracks(uri: String, tracks: List<String>, title: String? = null, whole: Boolean): Unit = use { setTracksImpl(uri, tracks, title, whole) }
    fun follow(uri: String, list: CompleteTrackList.Read): Unit = use { followImpl(uri, list) }
    /** Even a new keep of the very same URI must get its own reading. */
    internal fun follow(owner: KeptOwner, list: CompleteTrackList.Read): Unit = use {
        if (_owners.value.any { it === owner }) followImpl(owner.uri, list)
    }
    fun pending(): List<String> = use { pendingImpl() }
    fun unavailable(uri: String): Boolean = use { unavailableImpl(uri) }
    fun recordFailure(uri: String): Unit = use { if (wantsImpl(uri)) recordFailureImpl(uri) }
    fun clearFailure(uri: String): Unit = use { clearFailureImpl(uri) }
    fun unavailableCount(): Int = use { unavailableCountImpl() }
    fun has(trackUri: String): Boolean = use { hasImpl(trackUri) }
    fun invalidate(trackUri: String): Unit = use { invalidateImpl(trackUri) }
    fun invalidateAll(): Unit = use { invalidateAllImpl() }
    fun sidecar(trackUri: String): JsonObject? = use { sidecarImpl(trackUri) }
    fun audioFile(trackUri: String): File? = use { audioFileImpl(trackUri) }
    fun partFile(trackUri: String): File? = use { partFileImpl(trackUri) }
    fun partIdentityFile(trackUri: String): File? = use { partIdentityFileImpl(trackUri) }
    fun metaFile(trackUri: String): File? = use { metaFileImpl(trackUri) }
    fun adopt(trackUri: String, sidecarJson: String): Boolean = use { adoptImpl(trackUri, sidecarJson) }
    fun delete(trackUri: String): Unit = use { deleteAll(listOf(trackUri)); Unit }
    fun offlineTracks(ownerUri: String): List<dev.lelonio.square.data.CatalogTrack> = use { offlineTracksImpl(ownerUri) }
    fun ownerStatus(): List<WatchDownloadOwner> = use { ownerStatusImpl() }
    fun bytesUsed(): Long = use { bytesUsedImpl() }
    fun bytesFree(): Long = use { bytesFreeImpl() }

    private fun <T> use(block: () -> T): T = access.use { synchronized(shared) { block() } }

    companion object {
        private val states = mutableMapOf<String, Shared>()
        private const val TAG = "WatchDownloadStore"
        const val MAX_FAILURES = 3
        private const val DAMAGED = "owners.json.damaged"
        private const val REMOVE = "remove/"
        private val SHARD = Regex("[0-9a-f]{2}")
        private val TRACK_FILES = mapOf(
            "audio" to Regex("""[0-9a-f]{30}(\.part(\.id)?)?"""),
            "meta" to Regex("""[0-9a-f]{30}\.json(\.tmp)?"""),
        )
        /** Stricter than the display decoder: even a field we don't understand rules out eviction. */
        internal fun confirmedLists(folder: File): List<KeptOwner>? = try {
            val file = File(folder, "owners.json")
            if (!Files.isDirectory(folder.toPath(), NOFOLLOW_LINKS) ||
                folder.list()?.none { it.startsWith(DAMAGED) } != true ||
                !Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS)) null
            else Json.decodeFromString(ListSerializer(KeptOwner.serializer()), readLists(file)).takeIf { lists ->
                lists.distinctBy { it.uri }.size == lists.size && lists.all { owner ->
                    owner.uri.isNotBlank() && owner.tracks.isNotEmpty() && owner.tracks.all { SpotifyIds.trackHex(it) != null }
                }
            }
        } catch (_: Exception) { null }
        /** A test has its own, for a disk that does not answer: file permissions stop neither root nor Windows. */
        internal var readLists: (File) -> String = { it.readText() }
        /** "OGG_VORBIS_320" → 320; the formats without a number are the phone's MP3/AAC, which a watch never asks for. */
        fun formatKbps(format: String?): Int? = format?.substringAfterLast('_')?.toIntOrNull()
    }
}
