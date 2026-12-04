// SPDX-License-Identifier: GPL-3.0-or-later
// From Square's SoloistDownload.kt (1e8b5716, 82820389): the CDN address, the
// tar read for the one file, the rename over the running build and
// If-Modified-Since. Fluidify's own: every check of section 4.4 of the plan
// (host, redirects, sizes, ELF, SHA-256 record, previous build kept, remote
// brake).
package dev.lelonio.square.playback.soloist

import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import kotlin.concurrent.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** Why a download or a build was refused. Never shown with anything secret in it. */
class SoloistBuildRejected(message: String) : IOException(message)

/**
 * Where Soloist comes from, and only that. A new address comes only with an
 * update of the app, never from a remote setting (it would be another way in).
 */
object SoloistSource {
    const val HOST = "soloist-builds.spotifycdn.com"
    const val URL = "https://$HOST/soloist_release_arm64.tar.gz"

    /** The archive is about 13 MB: four times that is not a Soloist. */
    const val MAX_ARCHIVE_BYTES = 64L * 1024 * 1024

    /** The binary unpacked; a few tens of MB. */
    const val MAX_BINARY_BYTES = 192L * 1024 * 1024

    /** Smaller than this is not a player either (an error page, a stub). */
    const val MIN_BINARY_BYTES = 1L * 1024 * 1024

    /** Redirects followed, each one only to this same host over HTTPS. */
    const val MAX_REDIRECTS = 3

    fun isAllowed(url: String): Boolean = runCatching {
        val parsed = url.toHttpUrl()
        parsed.isHttps && parsed.host.equals(HOST, ignoreCase = true) && parsed.port == 443
    }.getOrDefault(false)
}

/**
 * The archive's one file: `soloist`, a regular file at its root (with or
 * without a leading `./`), as in Square. Everything else in it is skipped
 * unread, so no name in the archive can place anything anywhere.
 */
object SoloistArchive {

    /**
     * Copies the binary out of the tar stream [tar] to [out]; returns its size.
     * A GNU long name (`L`) or a pax `path` (`x`) is the name of the entry that
     * follows: a header that says `soloist` under another real name is not it.
     */
    fun extract(tar: InputStream, out: OutputStream, maxBytes: Long = SoloistSource.MAX_BINARY_BYTES): Long {
        val header = ByteArray(512)
        var longName: String? = null
        while (true) {
            if (!readFully(tar, header)) throw SoloistBuildRejected("no soloist in the archive")
            if (header.all { it == 0.toByte() }) throw SoloistBuildRejected("no soloist in the archive")
            val name = String(header, 0, 100, Charsets.US_ASCII).substringBefore('\u0000')
            val prefix = String(header, 345, 155, Charsets.US_ASCII).substringBefore('\u0000')
            val size = parseSize(header) ?: throw SoloistBuildRejected("unreadable tar header")
            val type = header[156].toInt().toChar()
            val padded = (size + 511) / 512 * 512
            if (type == 'L' || type == 'x') {
                if (size > 64 * 1024) throw SoloistBuildRejected("tar extension too large")
                val data = ByteArray(size.toInt())
                if (!readFully(tar, data)) throw SoloistBuildRejected("archive cut short")
                skip(tar, padded - size)
                val text = String(data, Charsets.UTF_8)
                longName = if (type == 'L') {
                    text.substringBefore('\u0000')
                } else {
                    text.lines().firstNotNullOfOrNull { line -> line.substringAfter(' ', "").takeIf { it.startsWith("path=") }?.removePrefix("path=") }
                        ?: longName
                }
                continue
            }
            val full = (longName ?: if (prefix.isNotEmpty()) "$prefix/$name" else name).removePrefix("./")
            longName = null
            if (full == "soloist") {
                if (type != '0' && type != '\u0000') throw SoloistBuildRejected("soloist is not a regular file")
                if (size > maxBytes) throw SoloistBuildRejected("soloist is too large ($size bytes)")
                copy(tar, out, size)
                return size
            }
            skip(tar, padded)
        }
    }

    private fun parseSize(header: ByteArray): Long? {
        // GNU base-256 for large files: refused, a Soloist is never that big.
        if (header[124].toInt() and 0x80 != 0) return null
        return String(header, 124, 12, Charsets.US_ASCII).trim('\u0000', ' ').ifEmpty { "0" }.toLongOrNull(8)
    }

    private fun copy(input: InputStream, out: OutputStream, size: Long) {
        val buffer = ByteArray(1 shl 16)
        var left = size
        while (left > 0) {
            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
            if (n < 0) throw SoloistBuildRejected("archive cut short")
            out.write(buffer, 0, n)
            left -= n
        }
    }

    private fun skip(input: InputStream, count: Long) {
        var left = count
        val buffer = ByteArray(8192)
        while (left > 0) {
            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
            if (n < 0) throw SoloistBuildRejected("archive cut short")
            left -= n
        }
    }

    private fun readFully(input: InputStream, buffer: ByteArray): Boolean {
        var at = 0
        while (at < buffer.size) {
            val n = input.read(buffer, at, buffer.size - at)
            if (n < 0) return false
            at += n
        }
        return true
    }
}

/**
 * The file is what Soloist for this runtime must be: a 64-bit little-endian
 * ELF executable for AArch64 whose interpreter is glibc's loader. Read, never
 * run.
 */
object SoloistElf {
    const val INTERPRETER = "/lib/ld-linux-aarch64.so.1"
    private const val EM_AARCH64 = 183
    private const val PT_INTERP = 3

    fun check(file: File) {
        file.inputStream().use { input ->
            val bytes = input.readNBytesCompat(minOf(file.length(), 1L shl 20).toInt())
            check(bytes, file.length())
        }
    }

    /** [head] is the start of the file (its first MB is plenty), [length] its size. */
    fun check(head: ByteArray, length: Long) {
        fun reject(why: String): Nothing = throw SoloistBuildRejected("not Soloist for arm64: $why")
        if (head.size < 64) reject("too short")
        if (head[0] != 0x7f.toByte() || head[1] != 'E'.code.toByte() || head[2] != 'L'.code.toByte() || head[3] != 'F'.code.toByte()) {
            reject("not an ELF file")
        }
        if (head[4].toInt() != 2) reject("not 64-bit")
        if (head[5].toInt() != 1) reject("not little-endian")
        val b = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
        val type = b.getShort(16).toInt()
        if (type != 2 && type != 3) reject("not an executable (type $type)")
        val machine = b.getShort(18).toInt() and 0xffff
        if (machine != EM_AARCH64) reject("machine $machine, not AArch64")
        val phoff = b.getLong(32)
        val phentsize = b.getShort(54).toInt() and 0xffff
        val phnum = b.getShort(56).toInt() and 0xffff
        if (phentsize != 56 || phnum == 0 || phnum > 64 || phoff < 64 || phoff + phnum * 56L > head.size) reject("program headers")
        var interpreter: String? = null
        for (i in 0 until phnum) {
            val at = (phoff + i * 56L).toInt()
            if (b.getInt(at) != PT_INTERP) continue
            val offset = b.getLong(at + 8)
            val size = b.getLong(at + 32)
            if (size <= 1 || size > 256 || offset < 0 || offset + size > minOf(length, head.size.toLong())) reject("interpreter")
            interpreter = String(head, offset.toInt(), (size - 1).toInt(), Charsets.US_ASCII)
        }
        if (interpreter != INTERPRETER) reject("interpreter ${interpreter ?: "missing"}, not $INTERPRETER")
    }

    private fun InputStream.readNBytesCompat(n: Int): ByteArray {
        val out = ByteArray(n)
        var at = 0
        while (at < n) {
            val r = read(out, at, n - at)
            if (r < 0) break
            at += r
        }
        return if (at == n) out else out.copyOf(at)
    }
}

/** One build of Soloist as it was taken in: what the Soloist page shows, and what the brake checks. */
@Serializable
data class SoloistBuild(
    val sha256: String,
    val size: Long,
    /** The CDN's Last-Modified, as sent (for If-Modified-Since). */
    val lastModified: String? = null,
    /** When it was downloaded (ms since the epoch). */
    val downloadedAt: Long,
    /** When it stops working, from Soloist's own word on its days left; null until it has said. */
    val expiresAt: Long? = null,
) {
    /**
     * When it stops working: Soloist's word when it has given it, else
     * Spotify's rule (90 days from the build's date) from the CDN's
     * Last-Modified, else from the download. So the week's question and the
     * two days' renewal come even for a build that never said its days.
     */
    fun expiry(): Long = expiresAt ?: ((httpDate(lastModified) ?: downloadedAt) + SoloistRenewal.LIFETIME_DAYS * SoloistBuildStore.DAY_MS)

    /** Whether the expiry is Soloist's word or an estimate. */
    val expiryKnown: Boolean get() = expiresAt != null

    companion object {
        /** An HTTP date (RFC 1123), as Last-Modified carries it; null when it is not one. */
        fun httpDate(text: String?): Long? = text?.let {
            runCatching {
                java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US)
                    .apply { timeZone = java.util.TimeZone.getTimeZone("GMT") }.parse(it)?.time
            }.getOrNull()
        }
    }
}

/** The builds on the phone: the one in use and the one before it, kept to go back to. */
@Serializable
data class SoloistBuilds(
    val current: SoloistBuild? = null,
    val previous: SoloistBuild? = null,
    /** Last time the CDN was asked whether there is a newer build. */
    val checkedAt: Long = 0,
)

/**
 * Fluidify's remote brake, read from the app's own `manifest.json` on GitHub
 * (the file it already trusts for its own updates): Soloist suspended for
 * everyone, or some builds refused by their SHA-256. Absent means nothing is
 * stopped. The address of Soloist never comes from here.
 *
 *     "soloist": { "suspended": false, "blockedSha256": ["…"], "message": "…" }
 */
data class SoloistRemotePolicy(
    val suspended: Boolean = false,
    val blockedSha256: Set<String> = emptySet(),
    val message: String? = null,
) {
    fun allows(sha256: String?): Boolean = !suspended && (sha256 == null || sha256.lowercase() !in blockedSha256)

    /** As the manifest says it, for [parse] to read back. */
    fun toManifest(): String = buildJsonObject {
        put("soloist", buildJsonObject {
            put("suspended", suspended)
            put("blockedSha256", JsonArray(blockedSha256.sorted().map { JsonPrimitive(it) }))
            message?.let { put("message", it) }
        })
    }.toString()

    companion object {
        val NONE = SoloistRemotePolicy()

        /**
         * The policy in a manifest's JSON text; [NONE] when it says nothing or cannot be read.
         * The Lab's remote off switch (`experiment.soloist.off` in `engine.flags`, or in this
         * app's override when [applicationId] is given) suspends it as well.
         */
        fun parse(manifest: String?, applicationId: String? = null): SoloistRemotePolicy {
            if (manifest.isNullOrBlank()) return NONE
            return runCatching {
                val root = Json.parseToJsonElement(manifest) as? JsonObject ?: return NONE
                val off = SoloistRemoteFlag.off(root, applicationId)
                val soloist = root["soloist"] as? JsonObject ?: return NONE.withRemoteOff(off)
                SoloistRemotePolicy(
                    suspended = soloist["suspended"]?.jsonPrimitive?.booleanOrNull ?: false,
                    blockedSha256 = (soloist["blockedSha256"] as? JsonArray).orEmpty()
                        .mapNotNull { it.jsonPrimitive.contentOrNull?.lowercase()?.takeIf { h -> h.matches(Regex("[0-9a-f]{64}")) } }
                        .toSet(),
                    message = soloist["message"]?.jsonPrimitive?.contentOrNull,
                ).withRemoteOff(off)
            }.getOrDefault(NONE)
        }
    }
}

/**
 * The last brake read, kept on disk: the daily renewal (WorkManager, perhaps
 * with no screen of the app open since the phone started) and the engine
 * apply it before anything has read the manifest again.
 */
class SoloistPolicyFile(private val home: File) {
    private val file get() = File(home, "policy.json")

    fun read(): SoloistRemotePolicy = runCatching { SoloistRemotePolicy.parse(file.readText()) }.getOrDefault(SoloistRemotePolicy.NONE)

    @Synchronized
    fun write(policy: SoloistRemotePolicy) {
        home.mkdirs()
        val tmp = File(home, "policy.json.tmp")
        tmp.writeText(policy.toManifest())
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}

/**
 * Soloist's binary on the phone: `soloist` (in use), `soloist.previous` (the
 * build before, kept to go back to if the new one does not start), and
 * `builds.json` (their SHA-256, size, dates). One store per home: every
 * reading and writing of the record goes through its lock.
 */
class SoloistBuildStore(private val home: File, private val now: () -> Long = System::currentTimeMillis) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    val binary get() = File(home, "soloist")
    val previousBinary get() = File(home, "soloist.previous")
    private val record get() = File(home, "builds.json")

    /** The last file found whole: its size, time and SHA-256, so a check does not hash 40 MB each time. */
    private var checked: Triple<Long, Long, String>? = null

    @Synchronized
    fun read(): SoloistBuilds = runCatching { json.decodeFromString(SoloistBuilds.serializer(), record.readText()) }
        .getOrDefault(SoloistBuilds())

    @Synchronized
    fun write(builds: SoloistBuilds) {
        home.mkdirs()
        val tmp = File(home, "builds.json.tmp")
        tmp.writeText(json.encodeToString(SoloistBuilds.serializer(), builds))
        if (!tmp.renameTo(record)) {
            record.delete()
            tmp.renameTo(record)
        }
    }

    /**
     * The binary in use, if its bytes are still those recorded: anything else
     * is not run, and is no binary for the choice of engine either. Hashed
     * again whenever its size or time changes.
     */
    @Synchronized
    fun verifiedBinary(): File? {
        val current = read().current ?: return null
        val file = binary
        if (!file.isFile || file.length() != current.size) return null
        val stamp = file.lastModified()
        checked?.let { (size, time, sha) ->
            if (size == file.length() && time == stamp && sha == current.sha256) return file
        }
        val sha = sha256(file)
        if (sha != current.sha256) return null
        checked = Triple(file.length(), stamp, sha)
        return file
    }

    /** A build is recorded but its file is missing or changed. */
    fun isBroken(): Boolean = read().current != null && verifiedBinary() == null

    /**
     * Puts the checked [candidate] in place: the build in use becomes the
     * previous one, the candidate (renamed over it) the current. A Soloist
     * running keeps the file it opened. False when it is the build in use
     * already (nothing changes but the dates).
     */
    @Synchronized
    fun install(candidate: File, sha256: String, lastModified: String?): Boolean {
        val builds = read()
        if (builds.current?.sha256 == sha256 && verifiedBinary() != null) {
            candidate.delete()
            write(builds.copy(current = builds.current.copy(lastModified = lastModified ?: builds.current.lastModified), checkedAt = now()))
            return false
        }
        val keepPrevious = builds.current != null && verifiedBinary() != null
        if (binary.isFile) {
            previousBinary.delete()
            if (keepPrevious) {
                if (!binary.renameTo(previousBinary)) throw IOException("could not keep the previous build")
            } else {
                binary.delete()
            }
        }
        if (!candidate.renameTo(binary)) throw IOException("could not put the binary in place")
        binary.setReadable(true, true)
        binary.setWritable(true, true)
        // Not executable: the launcher copies it into a memfd and maps it from there.
        binary.setExecutable(false, false)
        checked = null
        write(
            SoloistBuilds(
                current = SoloistBuild(sha256, binary.length(), lastModified, now()),
                previous = if (keepPrevious) builds.current else builds.previous?.takeIf { previousBinary.isFile },
                checkedAt = now(),
            ),
        )
        return true
    }

    /** Back to the build before (a new one that does not start, a blocked one, a broken file). False when there is none. */
    @Synchronized
    fun rollBack(allowed: (String) -> Boolean = { true }): Boolean {
        val builds = read()
        val previous = builds.previous ?: return false
        if (!allowed(previous.sha256)) return false
        if (!previousBinary.isFile || sha256(previousBinary) != previous.sha256) return false
        if (previous.expiry() <= now()) return false
        val failed = File(home, "soloist.failed")
        failed.delete()
        binary.renameTo(failed)
        if (!previousBinary.renameTo(binary)) {
            failed.renameTo(binary)
            return false
        }
        failed.delete()
        checked = null
        write(builds.copy(current = previous, previous = null))
        return true
    }

    /** Soloist's word on the days left of the build [sha256] it was started with, onto that build's record only. */
    @Synchronized
    fun recordExpiry(sha256: String, daysLeft: Int) {
        val builds = read()
        val at = now() + daysLeft * DAY_MS
        fun SoloistBuild.with(): SoloistBuild =
            // Soloist says whole days: a second reading a few hours later is the same expiry.
            if (expiresAt != null && kotlin.math.abs(expiresAt - at) < DAY_MS) this else copy(expiresAt = at)
        when (sha256) {
            builds.current?.sha256 -> write(builds.copy(current = builds.current.with()))
            builds.previous?.sha256 -> write(builds.copy(previous = builds.previous.with()))
        }
    }

    /** The build [sha256] has run out (Soloist's exit 10): its expiry is now. */
    @Synchronized
    fun markExpired(sha256: String) {
        val builds = read()
        when (sha256) {
            builds.current?.sha256 -> write(builds.copy(current = builds.current.copy(expiresAt = minOf(now(), builds.current.expiresAt ?: Long.MAX_VALUE))))
            builds.previous?.sha256 -> write(builds.copy(previous = builds.previous.copy(expiresAt = now())))
        }
    }

    @Synchronized
    fun recordChecked(lastModified: String? = null) {
        val builds = read()
        val current = builds.current
        write(
            builds.copy(
                checkedAt = now(),
                current = if (current != null && lastModified != null) current.copy(lastModified = lastModified) else current,
            ),
        )
    }

    companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000

        fun sha256(file: File): String = file.inputStream().use { input ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

/** What a check of the CDN found. */
sealed interface SoloistFetch {
    /** The CDN has nothing newer (304, or the same bytes). */
    data object UpToDate : SoloistFetch

    /** A newer build exists (from a HEAD); nothing downloaded yet. */
    data class Available(val lastModified: String?) : SoloistFetch

    /** A new build was downloaded, checked and put in place. */
    data class Installed(val build: SoloistBuild) : SoloistFetch

    data class Failed(val reason: String) : SoloistFetch
}

/**
 * Talks to Spotify's CDN: only [SoloistSource.URL], HTTPS with the system's
 * certificates (the app trusts no user-added ones), redirects followed by
 * hand and only to the same host, sizes capped, the binary checked as an ELF
 * for arm64 with glibc's loader, its SHA-256 recorded and checked against the
 * remote brake before it replaces anything. One call at a time in the whole
 * process (two WorkManager runs may overlap), each download in a file of its
 * own.
 */
class SoloistDownloader(
    private val store: SoloistBuildStore,
    private val scratch: File,
    private val policy: () -> SoloistRemotePolicy = { SoloistRemotePolicy.NONE },
    private val client: OkHttpClient = defaultClient(),
    private val progress: (Float?) -> Unit = {},
    private val maxArchiveBytes: Long = SoloistSource.MAX_ARCHIVE_BYTES,
) {
    /** Asks (HEAD) whether there is a build newer than the one in use; downloads nothing. */
    fun check(): SoloistFetch = LOCK.withLock {
        try {
            val since = store.read().current?.lastModified
            call("HEAD", since).use {
                when {
                    it.code == 304 -> SoloistFetch.UpToDate.also { store.recordChecked() }
                    it.isSuccessful -> {
                        store.recordChecked()
                        val modified = it.header("Last-Modified")
                        if (since != null && modified == since) SoloistFetch.UpToDate else SoloistFetch.Available(modified)
                    }
                    else -> SoloistFetch.Failed("HTTP ${it.code}")
                }
            }
        } catch (e: IOException) {
            SoloistFetch.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    /**
     * Downloads, checks and installs the build on the CDN ([force]: without
     * If-Modified-Since, for a build in use that is broken or blocked). The
     * same bytes as the build in use are [SoloistFetch.UpToDate], not a new
     * install (an expired build the CDN still serves is not "renewed" daily).
     */
    fun fetch(force: Boolean = false): SoloistFetch = LOCK.withLock {
        if (policy().suspended) return@withLock SoloistFetch.Failed("suspended by Fluidify")
        scratch.mkdirs()
        val tmp = File.createTempFile("soloist-", ".download", scratch)
        try {
            val since = if (force) null else store.read().current?.lastModified
            call("GET", since).use { response ->
                if (response.code == 304) {
                    store.recordChecked()
                    return@withLock SoloistFetch.UpToDate
                }
                if (!response.isSuccessful) return@withLock SoloistFetch.Failed("HTTP ${response.code}")
                val body = response.body ?: return@withLock SoloistFetch.Failed("empty answer")
                val total = body.contentLength()
                if (total > maxArchiveBytes) throw SoloistBuildRejected("archive too large ($total bytes)")
                val digest = MessageDigest.getInstance("SHA-256")
                val size = Capped(body.byteStream(), maxArchiveBytes) { read ->
                    progress(if (total > 0) (read.toFloat() / total).coerceIn(0f, 1f) else null)
                }.use { capped ->
                    GZIPInputStream(capped).use { tar ->
                        HashingOutput(tmp.outputStream(), digest).use { out -> SoloistArchive.extract(tar, out) }
                    }
                }
                if (size < SoloistSource.MIN_BINARY_BYTES) throw SoloistBuildRejected("soloist is too small ($size bytes)")
                SoloistElf.check(tmp)
                val sha = digest.digest().joinToString("") { "%02x".format(it) }
                if (!policy().allows(sha)) throw SoloistBuildRejected("build $sha refused by Fluidify")
                val modified = response.header("Last-Modified")
                if (!store.install(tmp, sha, modified)) {
                    store.recordChecked(modified)
                    return@withLock SoloistFetch.UpToDate
                }
                SoloistFetch.Installed(store.read().current!!)
            }
        } catch (e: IOException) {
            SoloistFetch.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            tmp.delete()
        }
    }

    private fun call(method: String, since: String?): okhttp3.Response {
        var url = SoloistSource.URL
        repeat(SoloistSource.MAX_REDIRECTS + 1) {
            if (!SoloistSource.isAllowed(url)) throw SoloistBuildRejected("refused address $url")
            val request = Request.Builder().url(url).method(method, null).apply {
                if (since != null) header("If-Modified-Since", since)
            }.build()
            val response = client.newCall(request).execute()
            if (response.code !in 300..399 || response.code == 304) return response
            val location = response.header("Location")
            response.close()
            url = location?.let { runCatching { request.url.resolve(it)?.toString() }.getOrNull() }
                ?: throw SoloistBuildRejected("redirect without a place")
        }
        throw SoloistBuildRejected("too many redirects")
    }

    companion object {
        /** One download or check at a time, whoever asks. */
        private val LOCK = java.util.concurrent.locks.ReentrantLock()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            // The whole call, so a CDN that trickles cannot hold the renewal forever.
            .callTimeout(10, TimeUnit.MINUTES)
            .build()
    }
}

/** Fails a read past [cap] bytes; tells [onRead] how far it is every 256 KB. */
internal class Capped(input: InputStream, private val cap: Long, private val onRead: (Long) -> Unit) : FilterInputStream(input) {
    private var read = 0L
    private var told = 0L

    override fun read(): Int = super.read().also { if (it >= 0) count(1) }

    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) count(it) }

    private fun count(n: Int) {
        read += n
        if (read > cap) throw SoloistBuildRejected("archive larger than $cap bytes")
        if (read - told >= 256 * 1024) {
            told = read
            onRead(read)
        }
    }
}

internal class HashingOutput(private val out: OutputStream, private val digest: MessageDigest) : OutputStream() {
    override fun write(b: Int) {
        out.write(b)
        digest.update(b.toByte())
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        out.write(b, off, len)
        digest.update(b, off, len)
    }

    override fun flush() = out.flush()

    override fun close() = out.close()
}
