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
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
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

    /** Copies the binary out of the tar stream [tar] to [out]; returns its size. */
    fun extract(tar: InputStream, out: OutputStream, maxBytes: Long = SoloistSource.MAX_BINARY_BYTES): Long {
        val header = ByteArray(512)
        while (true) {
            if (!readFully(tar, header)) throw SoloistBuildRejected("no soloist in the archive")
            if (header.all { it == 0.toByte() }) throw SoloistBuildRejected("no soloist in the archive")
            val name = String(header, 0, 100, Charsets.US_ASCII).substringBefore('\u0000')
            val prefix = String(header, 345, 155, Charsets.US_ASCII).substringBefore('\u0000')
            val size = parseSize(header) ?: throw SoloistBuildRejected("unreadable tar header")
            val type = header[156].toInt().toChar()
            val full = (if (prefix.isNotEmpty()) "$prefix/$name" else name).removePrefix("./")
            if (full == "soloist") {
                if (type != '0' && type != '\u0000') throw SoloistBuildRejected("soloist is not a regular file")
                if (size > maxBytes) throw SoloistBuildRejected("soloist is too large ($size bytes)")
                copy(tar, out, size)
                return size
            }
            skip(tar, (size + 511) / 512 * 512)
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
    /** When it stops working, from Soloist's own word on its days left; null until it has run once. */
    val expiresAt: Long? = null,
)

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

    companion object {
        val NONE = SoloistRemotePolicy()

        /** The policy in a manifest's JSON text; [NONE] when it says nothing or cannot be read. */
        fun parse(manifest: String?): SoloistRemotePolicy {
            if (manifest.isNullOrBlank()) return NONE
            return runCatching {
                val root = Json.parseToJsonElement(manifest) as? JsonObject ?: return NONE
                val soloist = root["soloist"] as? JsonObject ?: return NONE
                SoloistRemotePolicy(
                    suspended = soloist["suspended"]?.jsonPrimitive?.booleanOrNull ?: false,
                    blockedSha256 = (soloist["blockedSha256"] as? JsonArray).orEmpty()
                        .mapNotNull { it.jsonPrimitive.contentOrNull?.lowercase()?.takeIf { h -> h.matches(Regex("[0-9a-f]{64}")) } }
                        .toSet(),
                    message = soloist["message"]?.jsonPrimitive?.contentOrNull,
                )
            }.getOrDefault(NONE)
        }
    }
}

/**
 * Soloist's binary on the phone: `soloist` (in use), `soloist.previous` (the
 * build before, kept to go back to if the new one does not start), and
 * `builds.json` (their SHA-256, size, dates).
 */
class SoloistBuildStore(private val home: File, private val now: () -> Long = System::currentTimeMillis) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    val binary get() = File(home, "soloist")
    val previousBinary get() = File(home, "soloist.previous")
    private val record get() = File(home, "builds.json")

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

    /** The binary in use, if its bytes are still those recorded: anything else is not run. */
    fun verifiedBinary(): File? {
        val current = read().current ?: return null
        val file = binary
        if (!file.isFile || file.length() != current.size) return null
        return file.takeIf { sha256(it) == current.sha256 }
    }

    /**
     * Puts the checked [candidate] in place: the build in use becomes the
     * previous one, the candidate (renamed over it) the current. A Soloist
     * running keeps the file it opened.
     */
    @Synchronized
    fun install(candidate: File, sha256: String, lastModified: String?) {
        val builds = read()
        if (builds.current?.sha256 == sha256) {
            candidate.delete()
            write(builds.copy(current = builds.current.copy(lastModified = lastModified ?: builds.current.lastModified), checkedAt = now()))
            return
        }
        if (binary.isFile) {
            previousBinary.delete()
            if (!binary.renameTo(previousBinary)) throw IOException("could not keep the previous build")
        }
        if (!candidate.renameTo(binary)) throw IOException("could not put the binary in place")
        binary.setReadable(true, true)
        binary.setWritable(true, true)
        // Not executable: the launcher copies it into a memfd and maps it from there.
        binary.setExecutable(false, false)
        write(
            SoloistBuilds(
                current = SoloistBuild(sha256, binary.length(), lastModified, now()),
                previous = builds.current?.takeIf { previousBinary.isFile },
                checkedAt = now(),
            ),
        )
    }

    /** Back to the build before, when the new one would not start. False when there is none. */
    @Synchronized
    fun rollBack(): Boolean {
        val builds = read()
        val previous = builds.previous ?: return false
        if (!previousBinary.isFile || sha256(previousBinary) != previous.sha256) return false
        val failed = File(home, "soloist.failed")
        failed.delete()
        binary.renameTo(failed)
        if (!previousBinary.renameTo(binary)) {
            failed.renameTo(binary)
            return false
        }
        failed.delete()
        write(builds.copy(current = previous, previous = null))
        return true
    }

    fun recordExpiry(daysLeft: Int) {
        val builds = read()
        val current = builds.current ?: return
        val at = now() + daysLeft * DAY_MS
        // Soloist says whole days: a second reading a few hours later is the same expiry.
        if (current.expiresAt != null && kotlin.math.abs(current.expiresAt - at) < DAY_MS) return
        write(builds.copy(current = current.copy(expiresAt = at)))
    }

    fun recordChecked() = write(read().copy(checkedAt = now()))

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
 * remote brake before it replaces anything.
 */
class SoloistDownloader(
    private val store: SoloistBuildStore,
    private val scratch: File,
    private val policy: () -> SoloistRemotePolicy = { SoloistRemotePolicy.NONE },
    private val client: OkHttpClient = defaultClient(),
    private val progress: (Float?) -> Unit = {},
) {
    /** Asks (HEAD) whether there is a build newer than the one in use; downloads nothing. */
    fun check(): SoloistFetch = try {
        val since = store.read().current?.lastModified
        val response = call("HEAD", since)
        response.use {
            store.recordChecked()
            when {
                it.code == 304 -> SoloistFetch.UpToDate
                it.isSuccessful -> {
                    val modified = it.header("Last-Modified")
                    if (since != null && modified == since) SoloistFetch.UpToDate else SoloistFetch.Available(modified)
                }
                else -> SoloistFetch.Failed("HTTP ${it.code}")
            }
        }
    } catch (e: IOException) {
        SoloistFetch.Failed(e.message ?: e.javaClass.simpleName)
    }

    /** Downloads, checks and installs the build on the CDN ([force]: even if Last-Modified says it is the same). */
    fun fetch(force: Boolean = false): SoloistFetch {
        if (policy().suspended) return SoloistFetch.Failed("suspended by Fluidify")
        scratch.mkdirs()
        val tmp = File(scratch, "soloist.download")
        tmp.delete()
        return try {
            val since = if (force) null else store.read().current?.lastModified
            call("GET", since).use { response ->
                if (response.code == 304) {
                    store.recordChecked()
                    return SoloistFetch.UpToDate
                }
                if (!response.isSuccessful) return SoloistFetch.Failed("HTTP ${response.code}")
                val body = response.body ?: return SoloistFetch.Failed("empty answer")
                val total = body.contentLength()
                if (total > SoloistSource.MAX_ARCHIVE_BYTES) throw SoloistBuildRejected("archive too large ($total bytes)")
                val digest = MessageDigest.getInstance("SHA-256")
                val size = Capped(body.byteStream(), SoloistSource.MAX_ARCHIVE_BYTES) { read ->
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
                store.install(tmp, sha, response.header("Last-Modified"))
                SoloistFetch.Installed(store.read().current!!)
            }
        } catch (e: IOException) {
            tmp.delete()
            SoloistFetch.Failed(e.message ?: e.javaClass.simpleName)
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
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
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
