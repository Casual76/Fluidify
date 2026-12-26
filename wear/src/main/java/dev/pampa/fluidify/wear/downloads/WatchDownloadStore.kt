package dev.pampa.fluidify.wear.downloads

import android.content.Context
import android.util.Log
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import dev.pampa.fluidify.wear.link.PhoneAccountSession
import dev.pampa.fluidify.wear.protocol.WearCodec
import dev.pampa.fluidify.wear.protocol.SpotifyIds
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer

/**
 * Stable UI facade; captured file handles never follow a later account.
 *
 * Up to 2.0 there was one folder for whoever used the watch. What it holds goes to the account that
 * is signed in on the watch, moved and never copied ([settleLegacy]); it is a question only when
 * another account already keeps something here ([claimLegacy]).
 */
class WatchDownloadStore(
    private val context: Context,
    val authority: WatchDownloadAuthority = WatchDownloadAuthority.forContext(context),
    /** After each thing the move of the older downloads does to the disk; a test switches the watch off there. */
    private val onStep: () -> Unit = {},
) {
    private val base = File(context.filesDir, "downloads")
    private val mutableOwners = MutableStateFlow<List<KeptOwner>>(emptyList())
    val owners = mutableOwners.asStateFlow()
    private val mutableFailed = MutableStateFlow(false)
    val saveFailed = mutableFailed.asStateFlow()
    private val mutableCleanupFailed = MutableStateFlow(false)
    val cleanupFailed = mutableCleanupFailed.asStateFlow()
    private var pinned: Pair<WatchDownloadAuthority.Access, WatchDownloadFiles>? = null
    /** Tried once in a process: what would not move then is for the next start, or for the person. */
    private var settled = false
    init { authority.observe { reload(it) } }

    private fun reload(access: WatchDownloadAuthority.Access?) {
        pinned = access?.let { captured -> captured to make(captured.namespace, object : DownloadFileAccess {
            override fun <T> use(block: () -> T): T = authority.use(captured, block)
        }) }
        if (access != null) settleLegacy(access)
        val files = pinned?.second
        fun update() {
            if (pinned?.first !== access) return
            mutableOwners.value = files?.owners?.value.orEmpty()
            mutableFailed.value = files?.saveFailed?.value == true
            mutableCleanupFailed.value = files?.cleanupFailed?.value == true
        }
        files?.onChanged = ::update
        update()
    }
    fun forAccount(access: WatchDownloadAuthority.Access): WatchDownloadFiles = authority.use(access) {
        if (pinned?.first !== access || pinned?.second?.unread == true) reload(access)
        pinned!!.second
    }
    private fun make(namespace: String, access: DownloadFileAccess): WatchDownloadFiles {
        require(namespace.matches(NAMESPACE))
        return WatchDownloadFiles(File(base, "accounts/$namespace"),
            context.getSharedPreferences("watch-download-failures-$namespace", Context.MODE_PRIVATE), access)
    }
    /** A current phone correlation can edit a plan; it cannot authorize the watch's offline view. */
    internal fun <T> phoneEdit(sessions: PhoneAccountSession, scope: PhoneAccountSession.Scope,
        block: (WatchDownloadFiles) -> T): T {
        val result = sessions.use(scope) {
            val files = make(scope.namespace, object : DownloadFileAccess {
                override fun <T> use(block: () -> T): T = sessions.use(scope, block)
            })
            block(files)
        }
        authority.capture()?.takeIf { it.namespace == scope.namespace }?.let { authority.use(it) { reload(it) } }
        return result
    }
    private fun current(): WatchDownloadFiles? = authority.capture()?.let(::forAccount)
    fun isKept(uri: String) = current()?.isKept(uri) == true
    fun isComplete(uri: String) = current()?.isComplete(uri) == true
    fun has(trackUri: String) = current()?.has(trackUri) == true
    fun offlineTracks(uri: String) = current()?.offlineTracks(uri).orEmpty()
    fun ownerStatus() = current()?.ownerStatus().orEmpty()
    fun pending() = current()?.pending().orEmpty()
    fun unavailableCount() = current()?.unavailableCount() ?: 0
    fun bytesUsed() = current()?.bytesUsed() ?: 0L
    fun bytesFree() = current()?.bytesFree() ?: 0L

    fun hasLegacy(): Boolean {
        if (!File(base, "owners.json").isFile || File(base, "legacy-claimed").exists()) return false
        val reserved = marked("legacy-claim")
        return reserved == null || reserved == authority.capture()?.namespace
    }
    /** The account a marker names; null for none, and for one a switched-off watch left empty. */
    private fun marked(name: String): String? =
        File(base, name).takeIf { it.isFile }?.readText()?.takeIf { it.matches(NAMESPACE) }
    private fun mark(name: String, namespace: String) {
        val tmp = File(base, "$name.tmp")
        FileOutputStream(tmp).use { it.write(namespace.encodeToByteArray()); it.fd.sync() }
        check(tmp.renameTo(File(base, name))) { "Legacy marker not committed" }
        onStep()
    }

    /**
     * The account signed in on the watch takes what 2.0 kept, with nothing asked and nobody needed:
     * no phone, no network. Not when another account keeps music here already, unless this one had
     * been chosen before and the work was cut short. What would not move is tried again next time.
     */
    private fun settleLegacy(access: WatchDownloadAuthority.Access) {
        if (settled || !hasLegacy()) return
        if (marked("legacy-claim") != access.namespace && othersKeepMusic(access.namespace)) return
        settled = true
        try { claimLegacy(access) } catch (failed: Exception) { Log.w(TAG, "older downloads not all moved", failed) }
    }
    private fun othersKeepMusic(namespace: String): Boolean =
        File(base, "accounts").listFiles().orEmpty().filter { it.isDirectory && it.name != namespace }.any { other ->
            val list = File(other, "owners.json")
            // A list that cannot be read is somebody's list.
            (list.exists() && runCatching { read(list).isNotEmpty() }.getOrDefault(true)) ||
                File(other, "audio").walkTopDown().any { it.isFile }
        }
    private fun read(list: File) = WearCodec.json.decodeFromString(ListSerializer(KeptOwner.serializer()), list.readText())

    /**
     * Gives the older downloads to [access]. Reserved first, so that a crash cannot give them to
     * another account; the lists next, so that whatever has moved is seen; "claimed" last. Cut short
     * anywhere, it is taken up again from where it was.
     */
    fun claimLegacy(access: WatchDownloadAuthority.Access) = authority.use(access) {
        // Cut short by a watch that went off, the lists are lost, and 2.0 itself began again without them;
        // the songs are not, and are found again by keeping a list anew. See [lostLists].
        val list = try { read(File(base, "owners.json")) } catch (_: SerializationException) { emptyList() }
        val reserved = marked("legacy-claim")
        if (reserved == null) mark("legacy-claim", access.namespace)
        else check(reserved == access.namespace) { "Legacy already claimed" }
        val files = forAccount(access)
        // Once: a list let go after a first try that did not finish must not come back.
        if (marked("legacy-imported") != access.namespace) {
            files.importLegacy(list)
            onStep()
            mark("legacy-imported", access.namespace)
        }
        val whole = moveLegacy(files.root)
        files.invalidateAll()
        if (whole) mark("legacy-claimed", access.namespace)
        reload(access)
        check(whole) { "Some older downloads could not be moved" }
    }

    /** The older lists could not be read when [claimLegacy] gave this account their songs; or its own were damaged since. */
    fun lostLists(): Boolean = pinned?.second?.lostLists == true || marked("legacy-claimed").let { it != null && it == authority.capture()?.namespace } &&
        try { read(File(base, "owners.json")); false } catch (_: SerializationException) { true } catch (_: java.io.IOException) { false }

    /** A cut-short import, or songs imported without their old lists, are not orphans. */
    private fun legacySettled(namespace: String): Boolean {
        val names = base.list() ?: return false
        if ("legacy-claimed" !in names) return names.none { it.startsWith("owners.json") || it.startsWith("legacy-") }
        val claimed = runCatching { marked("legacy-claimed") }.getOrNull() ?: return false
        return claimed != namespace || WatchDownloadFiles.confirmedLists(base) != null
    }

    /** Only the watch's live identity can authorise a sweep. A phone plan alone cannot. */
    internal fun removeOrphans(access: WatchDownloadAuthority.Access) = authority.use(access) {
        val files = forAccount(access)
        if (legacySettled(access.namespace)) files.removeOrphans()
    }

    /** False when something is still where it was and should not be. */
    private fun moveLegacy(root: File): Boolean {
        val audio = File(base, "audio"); val meta = File(base, "meta")
        val ownAudio = File(root, "audio"); val ownMeta = File(root, "meta")
        // An account with no music of its own yet takes the two folders as they are, at one stroke each.
        if (!ownAudio.exists() && !ownMeta.exists()) { audio.renameTo(ownAudio); onStep() }
        if (!audio.exists() && !ownMeta.exists()) { meta.renameTo(ownMeta); onStep() }
        var whole = true
        for (track in tracksIn(audio, "") + tracksIn(meta, ".json")) {
            val old = File(audio, track); val oldSidecar = File(meta, "$track.json")
            val own = File(ownAudio, track); val ownSidecar = File(ownMeta, "$track.json")
            // The account has the song: its copy is the one in use. See [dropLegacyDuplicates].
            if (own.isFile && ownSidecar.isFile) continue
            // The sidecar last, as everywhere: it is what says that a song is whole.
            if (old.isFile) {
                own.parentFile!!.mkdirs()
                ownSidecar.delete() // of a song that is not there
                if (!old.renameTo(own)) { whole = false; continue }
                onStep()
            }
            if (oldSidecar.isFile && own.isFile) {
                ownSidecar.parentFile!!.mkdirs()
                if (!oldSidecar.renameTo(ownSidecar)) whole = false
                onStep()
            }
        }
        // The halves of a transfer go along, to be taken up again, a file and its identity together; the
        // one of a song the account has, or is already fetching, is of no use.
        val halves = audio.walkTopDown().filter { it.isFile && it.name.contains(".part") }.toList()
            .groupBy { it.relativeTo(audio).invariantSeparatorsPath.substringBefore(".part") }
        for ((track, files) in halves) {
            val own = File(ownAudio, track)
            val taken = own.isFile || own.parentFile!!.listFiles().orEmpty().any { it.name.startsWith(own.name + ".part") }
            for (half in files) {
                if (taken) half.delete()
                else { own.parentFile!!.mkdirs(); half.renameTo(File(own.parentFile, half.name)) }
            }
        }
        return whole
    }
    /** The songs under [folder], as "ab/cdef…"; not the halves of a transfer. */
    private fun tracksIn(folder: File, suffix: String): Set<String> = if (!folder.isDirectory) emptySet() else
        folder.walkTopDown().filter { it.isFile && !it.name.contains(".part") && it.name.endsWith(suffix) }
            .map { it.relativeTo(folder).invariantSeparatorsPath.removeSuffix(suffix) }.toSet()

    private fun File.absent() = Files.notExists(toPath(), NOFOLLOW_LINKS)
    private fun File.removeOldCopy() = absent() || (Files.isRegularFile(toPath(), NOFOLLOW_LINKS) && delete())

    /**
     * The beta copied instead of moving, and left every song on the watch twice. An original goes only
     * when the account's copy, song and sidecar, is the same byte for byte; any doubt and it stays. One
     * the account has no copy of goes back to it if one of its lists has the song, and away if none has:
     * the list was let go, and nothing on the watch leads to it any more.
     * Reads all of it, so off the main thread, once; [goOn] is asked before each song.
     */
    fun dropLegacyDuplicates(goOn: () -> Boolean = { true }): Unit = synchronized(tidying) {
        val owner = marked("legacy-claimed") ?: return@synchronized
        if (marked("legacy-tidied") == owner) return@synchronized
        val access = authority.capture()?.takeIf { it.namespace == owner } ?: return@synchronized
        val files = forAccount(access)
        val root = files.root
        val lists = files.owners.value
        if (!legacySettled(owner)) return@synchronized
        val wanted = files.confirmedTracks()?.mapNotNull(SpotifyIds::trackHex)?.toSet() ?: return@synchronized
        var waiting = false
        for (track in tracksIn(File(base, "meta"), ".json")) {
            if (!goOn() || !authority.isCurrent(access)) return@synchronized
            if (!track.matches(TRACK_PATH)) continue
            val old = File(base, "audio/$track"); val oldSidecar = File(base, "meta/$track.json")
            val own = File(root, "audio/$track"); val ownSidecar = File(root, "meta/$track.json")
            if (ownSidecar.absent() && own.absent() && track.replace("/", "") !in wanted) {
                // This covers the next start even if only the old sidecar failed to go.
                val current = files.ifUnchanged(lists) {
                    if (!old.removeOldCopy() || !oldSidecar.removeOldCopy()) waiting = true
                }
                if (!current) return@synchronized
                continue
            }
            if (ownSidecar.absent() && ((own.isFile && old.absent()) || (old.isFile && own.absent()))) {
                // Moved without its sidecar: a switch-off between the two, just below.
                val current = files.ifUnchanged(lists) {
                    own.parentFile!!.mkdirs(); ownSidecar.parentFile!!.mkdirs()
                    val moved = own.isFile || old.renameTo(own).also { onStep() }
                    if (!moved || !oldSidecar.renameTo(ownSidecar)) waiting = true
                }
                if (!current) return@synchronized
                continue
            }
            if (!own.isFile || !same(oldSidecar, ownSidecar)) continue
            if (!old.absent() && !same(old, own)) continue
            // The song first: cut short here, its sidecar is still what leads back to it.
            val current = files.ifUnchanged(lists) {
                val gone = old.removeOldCopy()
                onStep()
                if (!gone || !oldSidecar.removeOldCopy()) waiting = true
            }
            if (!current) return@synchronized
        }
        // A copy the beta was in the middle of, whose song is whole elsewhere.
        for (kind in listOf("audio", "meta")) File(root, kind).walkTopDown()
            .filter { it.isFile && it.name.endsWith(HALF_COPY) }.toList().forEach { half ->
                val name = half.relativeTo(root).invariantSeparatorsPath.removeSuffix(HALF_COPY)
                if (!files.ifUnchanged(lists) {
                    if ((File(root, name).isFile || File(base, name).isFile) && !half.delete()) waiting = true
                }) return@synchronized
            }
        files.ifUnchanged(lists) {
            if (!waiting) mark("legacy-tidied", owner)
            files.invalidateAll()
        }
        Unit
    }
    private fun same(one: File, other: File): Boolean = runCatching {
        if (!one.isFile || !other.isFile || one.length() != other.length()) return false
        DataInputStream(one.inputStream().buffered()).use { a -> DataInputStream(other.inputStream().buffered()).use { b ->
            val left = ByteArray(64 * 1024); val right = ByteArray(left.size)
            var remaining = one.length()
            while (remaining > 0) {
                val count = minOf(remaining, left.size.toLong()).toInt()
                a.readFully(left, 0, count); b.readFully(right, 0, count)
                if (!left.contentEquals(right)) return false
                remaining -= count
            }
        } }
        true
    }.getOrDefault(false)
    companion object {
        private const val TAG = "WatchDownloadStore"
        private const val HALF_COPY = ".legacy.tmp"
        private val NAMESPACE = Regex("[a-f0-9]{64}")
        private val TRACK_PATH = Regex("[a-f0-9]{2}/[a-f0-9]{30}")
        private val tidying = Any()
        const val MAX_FAILURES = WatchDownloadFiles.MAX_FAILURES
        fun formatKbps(format: String?) = WatchDownloadFiles.formatKbps(format)
    }
}
