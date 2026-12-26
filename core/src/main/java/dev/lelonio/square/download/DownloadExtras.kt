package dev.lelonio.square.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.BasicFileAttributes

/**
 * Everything about a downloaded song that is not the song.
 *
 * The words, the Canvas, the cover and what the artist is. Offline these are
 * the difference between a player that works and a player that looks broken:
 * the audio plays either way, but a blank cover over a track with no lyrics and
 * an empty artist page reads as an app that has lost its connection to itself.
 *
 * ### Where it plugs in
 *
 * Inside [dev.lelonio.square.data.Catalog], which is the one funnel every one of
 * these already goes through. A successful answer is written down on the way
 * past; a failed one is looked up here. So nothing else in the app has to know
 * this exists, and no screen grew an offline branch of its own.
 *
 * ### What is kept, and what is not
 *
 * Only for tracks that are actually downloaded — see [isKept], which the
 * container wires to the download index. Caching the lyrics of everything ever
 * opened would be a second, unbounded store with no owner and nothing to sweep
 * it, which is exactly the shape of thing that quietly fills a phone.
 *
 * A stored answer is a fallback and never a preference. Online the request is
 * still made and its answer still wins: lyrics get corrected, Canvases get
 * replaced, and a cache that shadowed them would keep showing yesterday's.
 * The one exception is the cover, where the bytes cannot differ — the URL names
 * the image — so a local copy is used straight away and saves the round trip.
 */
object DownloadExtras {

    private var root: File? = null
    private val _spaceRevision = kotlinx.coroutines.flow.MutableStateFlow(0)
    val spaceRevision: kotlinx.coroutines.flow.StateFlow<Int> = _spaceRevision

    /** Whether a track is downloaded, and therefore worth keeping extras for. */
    private var kept: (String) -> Boolean = { false }

    fun attach(downloadsRoot: File, isKept: (String) -> Boolean) {
        root = File(downloadsRoot, "extras")
        kept = isKept
        forgetArtAnswers()
    }

    // ------------------------------------------------------------ the answers

    fun rememberLyrics(trackUri: String, raw: String) = remember("lyrics", trackUri, raw)

    fun lyrics(trackUri: String): String? = recall("lyrics", trackUri)

    fun rememberCanvas(trackUri: String, raw: String) = remember("canvas", trackUri, raw)

    fun canvas(trackUri: String): String? = recall("canvas", trackUri)

    /**
     * Artist descriptions are kept for anyone with a downloaded track, so the
     * page behind a song is not empty offline. Not gated on [isKept]: the URI
     * here is the artist's, and the track it was reached from is long out of
     * scope by the time this is called.
     */
    fun rememberArtist(artistUri: String, raw: String) {
        val file = fileFor("artist", artistUri) ?: return
        runCatching { file.parentFile?.mkdirs(); file.writeText(raw); _spaceRevision.value++ }
    }

    fun artist(artistUri: String): String? = recall("artist", artistUri)

    private fun remember(kind: String, uri: String, raw: String) {
        if (!kept(uri)) return
        val file = fileFor(kind, uri) ?: return
        runCatching {
            file.parentFile?.mkdirs()
            if (kind == "canvas") publishCanvas(file, raw) else file.writeText(raw)
            _spaceRevision.value++
        }
    }

    // The response is the only link to the clip. A failed write must leave the previous link intact.
    private val canvasWrites = Any()

    private fun publishCanvas(file: File, raw: String) = synchronized(canvasWrites) {
        val staged = File.createTempFile("canvas-", ".tmp", file.parentFile)
        try {
            staged.outputStream().use { output ->
                output.write(raw.toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            Files.move(staged.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            Unit
        } finally {
            staged.delete()
        }
    }

    private fun recall(kind: String, uri: String): String? {
        val file = fileFor(kind, uri) ?: return null
        return runCatching { file.takeIf(File::exists)?.readText() }.getOrNull()
    }

    // -------------------------------------------------------------- the files

    /**
     * The local copy of an image or a Canvas, if there is one.
     *
     * Named after the URL rather than the track, because both are addressed
     * that way and the same cover is shared by every song on a record: keying
     * on the track would store one album's art a dozen times.
     */
    fun fileOf(url: String, kind: String): File? =
        if (kind == "art") artCache.computeIfAbsent(url) { Kept(look(kind, it)) }.value
        else look(kind, url)

    private fun look(kind: String, key: String): File? =
        fileFor(kind, key)?.takeIf(File::exists)

    /**
     * Answers about covers, remembered.
     *
     * This one is asked from inside composition — every artwork in every row
     * checks whether it has a local copy before deciding what to load — and the
     * answer costs a stat on the filesystem. On a list being flung that is disk
     * I/O on the frame's own thread, dozens of times a second, for an answer
     * that changes when a download finishes and at no other moment.
     *
     * A wrapper rather than a nullable value, because a map cannot remember
     * that the answer was "there is none".
     */
    private class Kept(val value: File?)

    private val artCache = java.util.concurrent.ConcurrentHashMap<String, Kept>()

    /** Called whenever a cover appears or goes, so the answers stay true. */
    private fun forgetArtAnswers() {
        artCache.clear()
        _artRevision.value++
    }

    private val _artRevision = kotlinx.coroutines.flow.MutableStateFlow(0)

    /**
     * Moves on whenever the covers on the disk change. A screen showing a cover by its `file://`
     * address keys its request on this, so a file that appears after the request failed (put
     * back by [sweep], fetched by a download) is shown without anyone having to leave and return.
     */
    val artRevision: kotlinx.coroutines.flow.StateFlow<Int> = _artRevision

    /**
     * Fetches and keeps one file. Answers with what is already there.
     *
     * Deliberately plain: a CDN GET with no headers, no client to configure and
     * no cache of its own. Everything this fetches is immutable and addressed
     * by content — Spotify's image and Canvas URLs name the file — so there is
     * nothing for a smarter client to be smarter about.
     */
    internal var fetch: (String, File, Long) -> Unit = dev.lelonio.square.io.HttpFetch::toFile

    suspend fun keep(url: String, kind: String): File? {
        val revision = dev.lelonio.square.data.SpotifyNetworkPolicy.revision
        return withContext(Dispatchers.IO) {
            if (url.isBlank()) return@withContext null
            val file = fileFor(kind, url) ?: return@withContext null
            if (file.exists() && file.length() > 0) return@withContext file

            if (!dev.lelonio.square.data.SpotifyNetworkPolicy.isCurrent(revision)) return@withContext null
            val permit = dev.lelonio.square.data.SpotifyNetworkPolicy.capture()
            val part = File(file.parentFile, "${file.name}.part")
            runCatching {
                file.parentFile?.mkdirs()
                // Through a part file, so an interrupted fetch never leaves
                // something half-written where a reader would take it for whole.
                permit.dispatch { dev.lelonio.square.io.HttpFetch.withPermit(permit) { fetch(url, part, MAX_EXTRA_BYTES) } }
                if (!permit.admit { part.renameTo(file) }) {
                    part.delete()
                    return@runCatching null
                }
                if (kind == "art") forgetArtAnswers()
                _spaceRevision.value++
                file
            }.onFailure { part.delete() }.getOrNull()
        }
    }

    /**
     * What a cover URL is really about, so every size of it lands on one file.
     *
     * A Spotify image id is forty hex characters: sixteen that say what size it
     * is, then twenty-four that say which picture. `ab67616d00001e02…` is the
     * 300px print and `ab67616d0000b273…` the 640px one, and everything after
     * those first sixteen is identical.
     *
     * Keyed on the whole URL, the row thumbnail and the player cover would be
     * two files for one picture, and neither would be found by code holding the
     * other spelling — which is exactly what happened: the covers were saved
     * under the large URL and looked up under the small one, so offline the
     * notification had no picture at all. Keyed on the tail, one download
     * answers for every size of it.
     */
    private fun coverKey(url: String): String {
        val id = url.substringAfterLast('/')
        return if (id.length == ID_LENGTH && id.all { it.isDigit() || it in 'a'..'f' }) {
            id.takeLast(ID_LENGTH - SIZE_PREFIX)
        } else {
            url
        }
    }

    /** A Spotify image id, and how much of the front of it is the size. */
    private const val ID_LENGTH = 40
    private const val SIZE_PREFIX = 16

    /**
     * The cover as a `file://` for anything that wants a URI rather than a
     * file — the media session's metadata, above all, which is what draws the
     * picture in the notification and the quick settings panel.
     */
    fun artworkUri(url: String?): android.net.Uri? {
        val kept = url?.let { fileOf(it, "art") } ?: return null
        return android.net.Uri.fromFile(kept)
    }

    /** Drops everything kept for a track that is no longer downloaded. */
    fun forget(trackUri: String) {
        listOf("lyrics", "canvas").forEach { kind ->
            fileFor(kind, trackUri)?.let { runCatching { it.delete() } }
        }
    }

    /**
     * What the extras take up, in bytes.
     *
     * Worth counting separately from the audio: the Canvases are video, and a
     * few hundred songs' worth of them is not a rounding error next to the
     * music. Walks the directory, so it belongs off the main thread.
     */
    fun bytes(): Long =
        root?.walkTopDown()?.filter(File::isFile)?.sumOf(File::length) ?: 0L

    /**
     * Deletes what belongs to songs that are no longer downloaded.
     *
     * The audio has an index to be reconciled against; the extras have only
     * their file names, which are hashes and cannot be read backwards. So the
     * set of names that *should* exist is rebuilt from the tracks that survive,
     * and anything else in the directory goes.
     *
     * It matters most for the Canvases. A cover is tens of kilobytes and a
     * Canvas is a few megabytes of video, so a library that has been added to
     * and removed from a few times leaves far more behind here than the index
     * ever accounted for — measured on the test phone at a hundred and thirty
     * megabytes for songs that were long gone.
     *
     * The same selection measures what Remove all would release without changing the files.
     * Artist pages also come from ordinary browsing. Limit that cache separately.
     */
    fun sweep(trackUris: Collection<String>, coverUrls: Collection<String>?, artists: Set<String> = emptySet(),
        delete: Boolean = true, directory: File? = root): Long {
        val extras = directory?.takeIf { it == root } ?: return 0L
        fun entries(kind: String): List<File> = File(extras, kind).let { dir ->
            if (Files.isSymbolicLink(extras.toPath()) || Files.isSymbolicLink(dir.toPath())) throw java.io.IOException()
            dir.listFiles()?.toList() ?: if (Files.notExists(dir.toPath())) emptyList() else throw java.io.IOException()
        }
        // Snapshot candidates before reading any response. A clip published while the
        // Canvas links are being resolved must not become a candidate in this pass.
        val videos = entries("video")
        val covers = if (coverUrls == null) emptyList() else entries("art")
        val canvas = synchronized(canvasWrites) { entries("canvas") }
        val pages = artists.flatMapTo(mutableSetOf()) { names(it, "json") }
        val excess = entries("artist").filter { it.isFile && it.name !in pages }
            .sortedByDescending { it.lastModified() }.drop(128)
        val files = entries("lyrics") + canvas + videos + covers + excess
        val tracks = trackUris.flatMapTo(mutableSetOf()) { names(it, "json") }
        val art = mutableSetOf<String>()
        val video = mutableSetOf<String>()
        for (file in canvas) if (file.name in tracks) {
            // Read first: I/O failure aborts before any deletion. A torn JSON response links to no clip.
            val raw = file.readText()
            val clip = try { Json.parseToJsonElement(raw) as? JsonObject } catch (_: IllegalArgumentException) { null }
                ?: continue
            val url = (clip["url"] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content ?: continue
            val isVideo = (clip["isVideo"] as? JsonPrimitive)?.booleanOrNull ?: true
            if (isVideo) video += names(url, "mp4") else art += artNames(url)
        }
        val existing = covers.mapTo(mutableSetOf()) { it.name }
        for (url in coverUrls.orEmpty()) {
            if (url.startsWith("file:")) art += url.substringAfterLast('/')
            else {
                val names = artNames(url)
                if (delete && names.last() in existing && names.first() !in existing) artFile(url, notify = false)
                art += names
            }
        }
        val keep = tracks + art + video
        // A queue may hold one of two hard links. Count the bytes once, only if both names go.
        val sizes = mutableMapOf<Any, Long>()
        val retained = mutableSetOf<Any>()
        val coversBySize = mutableMapOf<Long, MutableList<File>>()
        var removed = false
        var removedArt = false
        for (file in files) {
            if (delete) {
                if (file.name !in keep && file.isFile && file.delete()) {
                    removed = true
                    if (file.parentFile?.name == "art") removedArt = true
                }
            } else {
                val info = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java, NOFOLLOW_LINKS)
                val key = info.fileKey() ?: if (file.extension != "jpg") file else {
                    // Some filesystems (notably the Windows test host) expose no file key.
                    val peers = coversBySize.getOrPut(info.size()) { mutableListOf() }
                    peers.firstOrNull { Files.isSameFile(it.toPath(), file.toPath()) } ?: file.also { peers.add(it) }
                }
                if (file.name in keep) retained += key else if (info.isRegularFile) sizes[key] = info.size()
            }
        }
        if (removedArt) forgetArtAnswers()
        if (removed) _spaceRevision.value++
        return (sizes - retained).values.sum()
    }

    /** Everything goes, when the downloads do. */
    fun clear() {
        forgetArtAnswers()
        root?.let { runCatching { it.deleteRecursively() } }
    }

    private fun fileFor(kind: String, key: String): File? {
        if (kind == "art") return artFile(key)
        val root = root ?: return null
        // Hashed rather than sanitised: a URI is not a legal file name, and any
        // escaping scheme would have to survive the characters it escapes.
        //
        // SHA-1 rather than `hashCode`: thirty-two bits across every track and
        // cover ever kept collide sooner than one would think, and a collision
        // here is another song's lyrics, or `forget` deleting the wrong file.
        val subject = if (kind == "art") coverKey(key) else key
        val extension = when (kind) {
            "art" -> "jpg"
            "video" -> "mp4"
            else -> "json"
        }
        val dir = File(root, kind)
        val file = File(dir, "${sha1(subject)}.$extension")
        // Files kept under the old 32-bit names move over the first time they
        // are asked for, so an update does not empty the offline extras.
        if (!file.exists()) {
            val legacy = File(dir, "${subject.hashCode().toUInt().toString(16)}.$extension")
            if (legacy.exists()) runCatching { legacy.renameTo(file) }
        }
        return file
    }

    /**
     * The file of a cover, under the name covers have always had.
     *
     * Covers are the one extra with addresses outside this class: a track's artwork is handed to
     * the player as the `file://` of this file (see [artworkUri]), and the queue keeps that
     * address on the disk across restarts. Renaming the file breaks every queue saved before, and
     * a 1.7 build did exactly that (it moved every name to SHA-1): the songs of a restored queue
     * came back with no cover in the player, the notification or the widget, while the lists,
     * which work the name out again each time, showed theirs. So covers keep their old names for
     * good. A cover that build renamed is linked back under the old name, and keeps the new one
     * as well, since a queue saved by that build points there; [sweep] keeps both.
     */
    private fun artFile(url: String, notify: Boolean = true): File? {
        val root = root ?: return null
        val dir = File(root, "art")
        val (original, hashed) = artNames(url).map { File(dir, it) }
        if (!original.exists() && hashed.exists()) {
            val linked = runCatching {
                java.nio.file.Files.createLink(original.toPath(), hashed.toPath())
                true
            }.getOrElse { runCatching { hashed.copyTo(original); true }.getOrDefault(false) }
            // Not the answers' cache: this can run while that cache is computing the answer for
            // this very cover, and that answer will now be the file. The screens that showed
            // a broken address are told through the revision.
            if (linked && notify) _artRevision.value++
        }
        return original
    }

    /** The two names a cover has had: the one it keeps, and the one a 1.7 build gave it. */
    private fun artNames(url: String) = names(coverKey(url), "jpg")

    private fun names(subject: String, extension: String) =
        listOf("${subject.hashCode().toUInt().toString(16)}.$extension", "${sha1(subject)}.$extension")

    private fun sha1(text: String): String =
        java.security.MessageDigest.getInstance("SHA-1")
            .digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }

    /** Larger than any cover, lyrics or Canvas clip Spotify serves. */
    private const val MAX_EXTRA_BYTES = 64L * 1024 * 1024
}
