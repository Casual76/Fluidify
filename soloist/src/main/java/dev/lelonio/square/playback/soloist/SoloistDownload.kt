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
    val confirmed: Boolean? = null,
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
    val clockFloor: Long = 0,
    val deadlines: Map<String, Long> = emptyMap(),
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
    /** The shared digest admission for install, launch, rollback and running builds.
     * An independently authenticated allowlist can be applied here.
     */
    fun allows(sha256: String?): Boolean = !suspended && (sha256 == null || sha256.lowercase() !in blockedSha256)

    /** As the manifest says it, for [parse] to read back. */
    fun toManifest(): String {
        val normalizedBlocked = blockedSha256.map { hash ->
            val lower = hash.lowercase()
            require(lower.matches(SHA256_REGEX)) { "invalid SHA-256 in policy" }
            lower
        }.toSortedSet()
        return buildJsonObject {
            put("soloist", buildJsonObject {
                put("suspended", suspended)
                put("blockedSha256", JsonArray(normalizedBlocked.map { JsonPrimitive(it) }))
                message?.let { put("message", it) }
            })
        }.toString()
    }

    companion object {
        val NONE = SoloistRemotePolicy()
        private val SHA256_REGEX = Regex("[0-9a-f]{64}")

        /**
         * The policy in a manifest's JSON text; [NONE] when it says nothing or cannot be read.
         * The Lab's remote off switch (`experiment.soloist.off` in `engine.flags`, or in this
         * app's override when [applicationId] is given) suspends it as well.
         */
        fun parse(manifest: String?, applicationId: String? = null): SoloistRemotePolicy =
            parseOrNull(manifest, applicationId) ?: NONE

        fun parseOrNull(manifest: String?, applicationId: String? = null): SoloistRemotePolicy? {
            if (manifest.isNullOrBlank()) return null
            return runCatching {
                val root = Json.parseToJsonElement(manifest) as? JsonObject ?: return null
                val hasVersion = (root["version"] as? JsonPrimitive)?.let { it.isString && it.content.isNotBlank() } == true
                if (!hasVersion && "soloist" !in root && root["engine"] !is JsonObject && root["app"] !is JsonObject) return null
                val off = SoloistRemoteFlag.validated(root, applicationId) ?: return null
                val soloist = root["soloist"]?.let { it as? JsonObject ?: return null }
                    ?: return NONE.withRemoteOff(off)
                SoloistRemotePolicy(
                    suspended = soloist["suspended"]?.let { elem ->
                        val prim = elem as? JsonPrimitive ?: return null
                        if (prim.isString) return null
                        prim.booleanOrNull ?: return null
                    } ?: false,
                    blockedSha256 = soloist["blockedSha256"]?.let { list ->
                        (list as? JsonArray ?: return null).map { elem ->
                            val prim = elem as? JsonPrimitive ?: return null
                            if (!prim.isString) return null
                            prim.content.lowercase().takeIf { hash -> hash.matches(Regex("[0-9a-f]{64}")) }
                                ?: return null
                        }.toSet()
                    }.orEmpty(),
                    message = soloist["message"]?.let { elem ->
                        val prim = elem as? JsonPrimitive ?: return null
                        if (!prim.isString) return null
                        prim.content
                    },
                ).withRemoteOff(off)
            }.getOrNull()
        }

        /** Strict schema validation for local `policy.json` written by [toManifest]. Rejects duplicate keys. */
        internal fun parseLocalFileOrNull(text: String?): SoloistRemotePolicy? {
            if (text.isNullOrBlank() || !hasNoDuplicateJsonKeys(text)) return null
            return runCatching {
                val root = Json.parseToJsonElement(text) as? JsonObject ?: return null
                if (root.keys != setOf("soloist")) return null
                val soloist = root["soloist"] as? JsonObject ?: return null
                if (!soloist.keys.all { it == "suspended" || it == "blockedSha256" || it == "message" }) return null
                val suspendedPrim = soloist["suspended"] as? JsonPrimitive ?: return null
                if (suspendedPrim.isString) return null
                val suspended = suspendedPrim.booleanOrNull ?: return null
                val blockedArr = soloist["blockedSha256"] as? JsonArray ?: return null
                val blocked = blockedArr.map { elem ->
                    val prim = elem as? JsonPrimitive ?: return null
                    if (!prim.isString) return null
                    prim.content.lowercase().takeIf { hash -> hash.matches(SHA256_REGEX) } ?: return null
                }.toSet()
                val message = soloist["message"]?.let { elem ->
                    val prim = elem as? JsonPrimitive ?: return null
                    if (!prim.isString) return null
                    prim.content
                }
                SoloistRemotePolicy(suspended = suspended, blockedSha256 = blocked, message = message)
            }.getOrNull()
        }

        /** Single-pass RFC 8259 JSON key uniqueness check, decoding escapes before comparing keys. */
        private fun hasNoDuplicateJsonKeys(text: String): Boolean {
            var i = 0
            val n = text.length
            fun skipWs() {
                while (i < n && (text[i] == ' ' || text[i] == '\t' || text[i] == '\r' || text[i] == '\n')) i++
            }
            fun readString(): String? {
                if (i >= n || text[i] != '"') return null
                i++
                val sb = StringBuilder()
                while (i < n) {
                    val c = text[i++]
                    when {
                        c == '"' -> return sb.toString()
                        c == '\\' -> {
                            if (i >= n) return null
                            when (val esc = text[i++]) {
                                '"', '\\', '/' -> sb.append(esc)
                                'b' -> sb.append('\b')
                                'f' -> sb.append('\u000C')
                                'n' -> sb.append('\n')
                                'r' -> sb.append('\r')
                                't' -> sb.append('\t')
                                'u' -> {
                                    if (i + 4 > n) return null
                                    val code = text.substring(i, i + 4).toIntOrNull(16) ?: return null
                                    sb.append(code.toChar())
                                    i += 4
                                }
                                else -> return null
                            }
                        }
                        c.code < 0x20 -> return null
                        else -> sb.append(c)
                    }
                }
                return null
            }
            fun parseValue(depth: Int): Boolean {
                if (depth > 32) return false
                skipWs()
                if (i >= n) return false
                when (text[i]) {
                    '{' -> {
                        i++
                        skipWs()
                        val seen = mutableSetOf<String>()
                        if (i < n && text[i] == '}') {
                            i++
                            return true
                        }
                        while (true) {
                            skipWs()
                            val key = readString() ?: return false
                            if (!seen.add(key)) return false
                            skipWs()
                            if (i >= n || text[i] != ':') return false
                            i++
                            if (!parseValue(depth + 1)) return false
                            skipWs()
                            if (i >= n) return false
                            when (text[i]) {
                                ',' -> i++
                                '}' -> {
                                    i++
                                    return true
                                }
                                else -> return false
                            }
                        }
                    }
                    '[' -> {
                        i++
                        skipWs()
                        if (i < n && text[i] == ']') {
                            i++
                            return true
                        }
                        while (true) {
                            if (!parseValue(depth + 1)) return false
                            skipWs()
                            if (i >= n) return false
                            when (text[i]) {
                                ',' -> i++
                                ']' -> {
                                    i++
                                    return true
                                }
                                else -> return false
                            }
                        }
                    }
                    '"' -> return readString() != null
                    't' -> return if (text.startsWith("true", i)) { i += 4; true } else false
                    'f' -> return if (text.startsWith("false", i)) { i += 5; true } else false
                    'n' -> return if (text.startsWith("null", i)) { i += 4; true } else false
                    '-', in '0'..'9' -> {
                        val start = i
                        if (text[i] == '-') i++
                        if (i >= n || text[i] !in '0'..'9') return false
                        if (text[i] == '0') i++ else while (i < n && text[i] in '0'..'9') i++
                        if (i < n && text[i] == '.') {
                            i++
                            if (i >= n || text[i] !in '0'..'9') return false
                            while (i < n && text[i] in '0'..'9') i++
                        }
                        if (i < n && (text[i] == 'e' || text[i] == 'E')) {
                            i++
                            if (i < n && (text[i] == '+' || text[i] == '-')) i++
                            if (i >= n || text[i] !in '0'..'9') return false
                            while (i < n && text[i] in '0'..'9') i++
                        }
                        return i > start
                    }
                    else -> return false
                }
            }
            if (!parseValue(0)) return false
            skipWs()
            return i == n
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

    @Synchronized
    fun read(): SoloistRemotePolicy {
        val path = file.toPath()
        val bytes = try {
            val attrs = java.nio.file.Files.readAttributes(
                path,
                java.nio.file.attribute.BasicFileAttributes::class.java,
                java.nio.file.LinkOption.NOFOLLOW_LINKS,
            )
            if (!attrs.isRegularFile) return FAIL_CLOSED
            java.nio.file.Files.readAllBytes(path)
        } catch (_: java.nio.file.NoSuchFileException) {
            return SoloistRemotePolicy.NONE
        } catch (_: Throwable) {
            return FAIL_CLOSED
        }
        val text = runCatching { String(bytes, Charsets.UTF_8) }.getOrNull() ?: return FAIL_CLOSED
        return SoloistRemotePolicy.parseLocalFileOrNull(text) ?: FAIL_CLOSED
    }

    @Synchronized
    fun write(policy: SoloistRemotePolicy) {
        home.mkdirs()
        writeAtomically(file, policy.toManifest())
    }

    private companion object {
        val FAIL_CLOSED = SoloistRemotePolicy(suspended = true)
    }
}

/**
 * Soloist's binary on the phone: `soloist` (in use), `soloist.previous` (the
 * build before, kept to go back to if the new one does not start), and
 * `builds.json` (their SHA-256, size, dates). One store per home: every
 * writer takes its lock. Readers see the last atomically published record.
 */
class SoloistBuildStore(private val home: File, private val now: () -> Long = System::currentTimeMillis) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    val binary get() = read().current?.let { fileFor(it, legacyCurrent) } ?: legacyCurrent
    private val legacyCurrent get() = File(home, "soloist")
    private val legacyPrevious get() = File(home, "soloist.previous")
    private val record get() = File(home, "builds.json")

    private val clockLock = Any()
    private val inPublish = java.util.concurrent.atomic.AtomicInteger(0)
    private val clockFloorPendingPersist = java.util.concurrent.atomic.AtomicBoolean(false)

    @Volatile
    private var memClockFloor: Long = 0L

    @Volatile
    private var persistedClockFloor: Long = -1L

    @Volatile
    internal var activeShas: () -> Set<String> = { emptySet() }

    @Volatile
    internal var launchInFlight: () -> Boolean = { false }

    internal var diskWrites: Int = 0
        private set

    private sealed interface RecordRead {
        data class Valid(val builds: SoloistBuilds) : RecordRead
        data object Absent : RecordRead
        data object Invalid : RecordRead
    }

    fun read(): SoloistBuilds {
        val valid = (readRecord() as? RecordRead.Valid)?.builds ?: return SoloistBuilds()
        synchronized(clockLock) {
            if (valid.clockFloor > persistedClockFloor) persistedClockFloor = valid.clockFloor
        }
        return valid
    }

    private fun readRecord(): RecordRead {
        val path = record.toPath()
        val bytes = try {
            val attrs = java.nio.file.Files.readAttributes(
                path,
                java.nio.file.attribute.BasicFileAttributes::class.java,
                java.nio.file.LinkOption.NOFOLLOW_LINKS,
            )
            if (!attrs.isRegularFile) return RecordRead.Invalid
            java.nio.file.Files.readAllBytes(path)
        } catch (_: java.nio.file.NoSuchFileException) {
            return RecordRead.Absent
        } catch (_: Throwable) {
            return RecordRead.Invalid
        }
        val text = runCatching { String(bytes, Charsets.UTF_8) }.getOrNull() ?: return RecordRead.Invalid
        val root = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return RecordRead.Invalid
        if (root.isEmpty() || !root.keys.any { it in BUILDS_SCHEMA_KEYS }) return RecordRead.Invalid
        val builds = runCatching { json.decodeFromString(SoloistBuilds.serializer(), text) }.getOrNull()
            ?: return RecordRead.Invalid
        return RecordRead.Valid(builds)
    }

    private fun hasBuildFilesOnDisk(): Boolean =
        home.listFiles().orEmpty().any { file ->
            file.isFile && (BUILD_FILE.matches(file.name) || file.name == "soloist" || file.name == "soloist.previous")
        }

    private fun advanceClock(diskFloor: Long): Long = synchronized(clockLock) {
        val next = maxOf(now(), diskFloor, memClockFloor)
        memClockFloor = next
        next
    }

    @Synchronized
    fun write(builds: SoloistBuilds, publish: (() -> Unit) -> Unit = { it() }) {
        home.mkdirs()
        var committed = false
        try {
            writeAtomically(record, json.encodeToString(SoloistBuilds.serializer(), builds)) { replace ->
                inPublish.incrementAndGet()
                try {
                    publish {
                        replace()
                        committed = true
                    }
                } finally {
                    inPublish.decrementAndGet()
                }
            }
            if (committed) {
                diskWrites++
                synchronized(clockLock) {
                    persistedClockFloor = builds.clockFloor
                    if (builds.clockFloor > memClockFloor) memClockFloor = builds.clockFloor
                    if (memClockFloor <= persistedClockFloor) clockFloorPendingPersist.set(false)
                }
            }
        } finally {
            if (inPublish.get() == 0 && clockFloorPendingPersist.get()) {
                runCatching { flushPendingClockFloorLocked() }
            }
        }
    }

    private fun flushPendingClockFloorLocked() {
        if (!clockFloorPendingPersist.getAndSet(false)) return
        val state = readRecord()
        val builds = (state as? RecordRead.Valid)?.builds ?: SoloistBuilds()
        val at = advanceClock(builds.clockFloor)
        val canWrite = when (state) {
            is RecordRead.Valid -> true
            RecordRead.Absent -> !hasBuildFilesOnDisk()
            RecordRead.Invalid -> false
        }
        if (canWrite && at > builds.clockFloor) {
            write(builds.copy(clockFloor = at))
        }
    }

    private fun digestFile(sha: String): File {
        require(sha.matches(Regex("[0-9a-f]{64}")))
        return File(home, "build-$sha")
    }

    private fun fileFor(build: SoloistBuild, legacy: File): File =
        digestFile(build.sha256).takeIf { it.isFile } ?: legacy

    /** Cheap availability for the player chooser. Launch verifies every byte in the pipe. */
    fun launchCandidate(): Pair<SoloistBuild, File>? {
        val build = read().current ?: return null
        val file = fileFor(build, legacyCurrent)
        return (build to file).takeIf { file.isFile && file.length() == build.size }
    }

    /** Atomically reads the launch candidate and pins its digest under the store lock against [prune]. */
    @Synchronized
    internal fun pinLaunchCandidate(pin: (String) -> Unit): Pair<SoloistBuild, File>? {
        val candidate = launchCandidate() ?: return null
        pin(candidate.first.sha256)
        return candidate
    }

    @Synchronized
    fun verifiedBinary(): File? = launchCandidate()?.let { (build, file) ->
        file.takeIf { runCatching { sha256(file) }.getOrNull() == build.sha256 }
    }

    @Synchronized
    fun isBroken(): Boolean = read().current != null && verifiedBinary() == null

    /** Highest wall clock observed across disk and this process. */
    fun clockFloor(builds: SoloistBuilds = read()): Long = synchronized(clockLock) {
        maxOf(builds.clockFloor, memClockFloor)
    }

    /**
     * The recorded floor survives process and device restarts, including a backwards wall clock.
     * Advances the in-memory floor immediately; writes `builds.json` only when [persist] is true
     * or the floor has moved at least [CLOCK_FLOOR_PERSIST_MS] past disk, and never overwrites a
     * corrupt or missing record while binary files exist on disk.
     */
    @Synchronized
    fun effectiveNow(persist: Boolean = false): Long {
        val state = readRecord()
        val builds = (state as? RecordRead.Valid)?.builds ?: SoloistBuilds()
        val at = advanceClock(builds.clockFloor)
        val canWrite = when (state) {
            is RecordRead.Valid -> true
            RecordRead.Absent -> !hasBuildFilesOnDisk()
            RecordRead.Invalid -> false
        }
        if (canWrite) {
            if (at > builds.clockFloor && (persist || at - builds.clockFloor >= CLOCK_FLOOR_PERSIST_MS)) {
                write(builds.copy(clockFloor = at))
            } else if (persist) {
                clockFloorPendingPersist.set(false)
            }
        }
        return at
    }

    /** Persists an advanced clock floor during forced stops without deadlocking an in-flight publish. */
    internal fun persistClockFloorIfIdle() {
        val advanced = synchronized(clockLock) {
            val highest = maxOf(now(), memClockFloor)
            if (highest > memClockFloor) memClockFloor = highest
            highest > 0L && (persistedClockFloor < 0L || highest > persistedClockFloor)
        }
        if (!advanced && !clockFloorPendingPersist.get()) return
        clockFloorPendingPersist.set(true)
        if (inPublish.get() > 0) return
        effectiveNow(persist = true)
    }

    /** Flushes any deferred clock-floor persistence once no publish holds the store. */
    internal fun flushPendingClockFloor() {
        if (!clockFloorPendingPersist.get() || inPublish.get() > 0) return
        synchronized(this) {
            if (inPublish.get() == 0 && clockFloorPendingPersist.get()) {
                flushPendingClockFloorLocked()
            }
        }
    }

    @Synchronized
    fun install(candidate: File, sha256: String, lastModified: String?, publish: (() -> Unit) -> Unit = { it() }): Boolean {
        val builds = read()
        val at = advanceClock(builds.clockFloor)
        val current = builds.current
        if (current?.sha256 == sha256 && verifiedBinary() != null) {
            candidate.delete()
            write(builds.copy(checkedAt = at, clockFloor = at), publish)
            prune()
            return false
        }
        // Copy legacy builds without touching their old paths until the new pointer is durable.
        val preservedCurrent = current?.takeIf { preserve(it, legacyCurrent) }
        val preservedPrevious = builds.previous?.takeIf { preserve(it, legacyPrevious) }
        val previous = if (preservedCurrent?.confirmed == false && preservedPrevious != null) {
            preservedPrevious.takeUnless { it.sha256 == sha256 }
        } else listOfNotNull(preservedCurrent, preservedPrevious).firstOrNull { it.sha256 != sha256 }
        val destination = digestFile(sha256)
        if (runCatching { sha256(destination) }.getOrNull() != sha256) {
            if (sha256(candidate) != sha256) throw SoloistBuildRejected("build changed before installation")
            java.io.FileOutputStream(candidate, true).use { it.fd.sync() }
            replaceAtomically(candidate, destination)
        }
        destination.setExecutable(false, false)
        val downloaded = SoloistBuild(sha256, destination.length(), lastModified, at, confirmed = false,
            expiresAt = builds.deadlines[sha256] ?: current?.takeIf { it.sha256 == sha256 }?.expiry())
        write(builds.copy(
            current = downloaded,
            previous = previous,
            checkedAt = at,
            clockFloor = at,
            deadlines = builds.deadlines + listOfNotNull(current, builds.previous, downloaded)
                .associate { it.sha256 to minOf(it.expiry(), builds.deadlines[it.sha256] ?: Long.MAX_VALUE) },
        ), publish)
        prune()
        return true
    }

    @Synchronized
    fun confirmLaunch(sha256: String) {
        val builds = read()
        val current = builds.current ?: return
        if (current.sha256 == sha256 && current.confirmed == false) write(builds.copy(current = current.copy(confirmed = true)))
    }

    /** If the wall clock rolls back, admission fails closed until time catches up. */
    fun clockRolledBack(builds: SoloistBuilds = read()): Boolean = synchronized(clockLock) {
        val floor = maxOf(builds.clockFloor, memClockFloor)
        now() < floor
    }

    /** Atomic check against clock rollback and [deadline], immune to concurrent [effectiveNow]. */
    internal fun isExpired(builds: SoloistBuilds, deadline: Long?): Boolean = synchronized(clockLock) {
        val floor = maxOf(builds.clockFloor, memClockFloor)
        val current = now()
        current < floor || (deadline != null && current >= deadline)
    }

    internal fun currentTime(): Long = now()

    /**
     * Deletes unreferenced `build-<sha>` binaries and migrated legacy copies while keeping
     * `current`, `previous`, any active or launching build, and [keepSha]. Skips pruning if
     * `builds.json` is missing or unreadable, and keeps legacy copies while a launch is in flight.
     */
    @Synchronized
    fun prune(keepSha: Set<String> = emptySet()) {
        val builds = (readRecord() as? RecordRead.Valid)?.builds ?: return
        val keep = buildSet {
            builds.current?.sha256?.lowercase()?.let(::add)
            builds.previous?.sha256?.lowercase()?.let(::add)
            activeShas().forEach { add(it.lowercase()) }
            keepSha.forEach { add(it.lowercase()) }
        }
        home.listFiles().orEmpty().forEach { file ->
            if (!file.isFile) return@forEach
            val match = BUILD_FILE.matchEntire(file.name) ?: return@forEach
            if (match.groupValues[1] !in keep) runCatching { file.delete() }
        }
        if (!launchInFlight() && (legacyCurrent.isFile || legacyPrevious.isFile)) {
            val verified = mutableMapOf<String, Boolean>()
            fun hasDigestFile(sha: String): Boolean = verified.getOrPut(sha.lowercase()) {
                val file = runCatching { digestFile(sha.lowercase()) }.getOrNull() ?: return@getOrPut false
                file.isFile && runCatching { sha256(file) }.getOrNull() == sha.lowercase()
            }
            val currentReady = builds.current == null || hasDigestFile(builds.current.sha256)
            val previousReady = builds.previous == null || hasDigestFile(builds.previous.sha256)
            val missingKeep = keep.filterNot(::hasDigestFile).toSet()
            if (legacyCurrent.isFile && currentReady &&
                (missingKeep.isEmpty() || runCatching { sha256(legacyCurrent) }.getOrNull() !in missingKeep)
            ) {
                runCatching { legacyCurrent.delete() }
            }
            if (legacyPrevious.isFile && previousReady &&
                (missingKeep.isEmpty() || runCatching { sha256(legacyPrevious) }.getOrNull() !in missingKeep)
            ) {
                runCatching { legacyPrevious.delete() }
            }
        }
    }

    private fun preserve(build: SoloistBuild, legacy: File): Boolean {
        val destination = digestFile(build.sha256)
        val source = fileFor(build, legacy)
        if (runCatching { sha256(source) }.getOrNull() != build.sha256) return false
        if (source != destination) {
            val tmp = File.createTempFile("legacy-", ".tmp", home)
            try {
                source.copyTo(tmp, overwrite = true)
                if (sha256(tmp) != build.sha256) return false
                java.io.FileOutputStream(tmp, true).use { it.fd.sync() }
                replaceAtomically(tmp, destination)
            } finally {
                tmp.delete()
            }
        }
        return true
    }

    /** Rolls back by changing only the pointer. The candidate cannot displace the reserve again. */
    @Synchronized
    fun rollBack(allowed: (String) -> Boolean = { true }): Boolean {
        val builds = read()
        val at = advanceClock(builds.clockFloor)
        val previous = builds.previous ?: return false
        if (!allowed(previous.sha256) || previous.expiry() <= at || !preserve(previous, legacyPrevious)) return false
        var restored = false
        write(builds.copy(current = previous, previous = null, clockFloor = at)) { replace ->
            val ok = synchronized(clockLock) {
                val currentTime = now()
                val floor = maxOf(at, memClockFloor)
                currentTime >= floor && currentTime < previous.expiry()
            }
            if (allowed(previous.sha256) && ok) {
                replace()
                restored = true
            }
        }
        if (restored) prune()
        return restored
    }

    @Synchronized
    fun recordExpiry(sha256: String, daysLeft: Int) {
        val at = effectiveNow(persist = false)
        val days = daysLeft.toLong().coerceIn(-1L, SoloistRenewal.LIFETIME_DAYS)
        recordDeadline(sha256, at + days * DAY_MS, at)
    }

    @Synchronized
    fun markExpired(sha256: String) {
        val at = effectiveNow(persist = false)
        recordDeadline(sha256, at, at)
    }

    private fun recordDeadline(sha: String, deadline: Long, floor: Long) {
        val builds = read()
        val newFloor = synchronized(clockLock) {
            val next = maxOf(builds.clockFloor, memClockFloor, floor)
            memClockFloor = next
            next
        }
        val old = listOfNotNull(builds.current, builds.previous).firstOrNull { it.sha256 == sha }
        val expiry = minOf(deadline, old?.expiresAt ?: Long.MAX_VALUE, builds.deadlines[sha] ?: Long.MAX_VALUE)
        fun SoloistBuild?.withDeadline() = this?.let { if (it.sha256 == sha) it.copy(expiresAt = expiry) else it }
        write(builds.copy(
            current = builds.current.withDeadline(),
            previous = builds.previous.withDeadline(),
            clockFloor = newFloor,
            deadlines = builds.deadlines + (sha to expiry),
        ))
    }

    @Synchronized
    fun recordChecked(lastModified: String? = null, publish: (() -> Unit) -> Unit = { it() }) {
        val builds = read()
        val at = advanceClock(builds.clockFloor)
        val current = builds.current
        val updated = if (current != null && lastModified != null) {
            current.copy(lastModified = lastModified, expiresAt = current.expiry())
        } else current
        write(builds.copy(checkedAt = at, current = updated, clockFloor = at), publish)
    }

    companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
        const val CLOCK_FLOOR_PERSIST_MS = 60L * 60 * 1000
        private val BUILD_FILE = Regex("^build-([0-9a-f]{64})$")
        private val BUILDS_SCHEMA_KEYS = setOf("current", "previous", "checkedAt", "clockFloor", "deadlines")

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

private fun syncParentDir(file: File) {
    val dir = file.parentFile ?: return
    runCatching {
        java.nio.channels.FileChannel.open(dir.toPath(), java.nio.file.StandardOpenOption.READ).use { it.force(true) }
    }
}

private fun replaceAtomically(source: File, target: File) {
    java.nio.file.Files.move(source.toPath(), target.toPath(),
        java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    syncParentDir(target)
}

internal fun writeAtomically(target: File, text: String, publish: (() -> Unit) -> Unit = { it() }) {
    val tmp = File.createTempFile(target.name, ".tmp", target.parentFile)
    try {
        java.io.FileOutputStream(tmp).use { output ->
            output.write(text.toByteArray(Charsets.UTF_8))
            output.fd.sync()
        }
        publish { replaceAtomically(tmp, target) }
    } finally {
        tmp.delete()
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
class SoloistDownloader internal constructor(
    private val store: SoloistBuildStore,
    private val scratch: File,
    private val policy: () -> SoloistRemotePolicy = { SoloistRemotePolicy.NONE },
    private val client: OkHttpClient = defaultClient(),
    private val progress: (Float?) -> Unit = {},
    private val maxArchiveBytes: Long = SoloistSource.MAX_ARCHIVE_BYTES,
    private val network: SoloistNetwork? = null,
) {
    /** Asks (HEAD) whether there is a build newer than the one in use; downloads nothing. */
    fun check(): SoloistFetch = LOCK.withLock {
        try {
            val lease = network?.capture()
            val since = store.read().current?.lastModified
            withResponse("HEAD", since, lease) {
                when {
                    it.code == 304 -> SoloistFetch.UpToDate.also { store.recordChecked(publish = publication(lease)) }
                    it.isSuccessful -> {
                        store.recordChecked(publish = publication(lease))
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
            val lease = network?.capture()
            val since = if (force) null else store.read().current?.lastModified
            withResponse("GET", since, lease) { response ->
                if (response.code == 304) {
                    store.recordChecked(publish = publication(lease))
                    return@withResponse SoloistFetch.UpToDate
                }
                if (!response.isSuccessful) return@withResponse SoloistFetch.Failed("HTTP ${response.code}")
                val body = response.body ?: return@withResponse SoloistFetch.Failed("empty answer")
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
                lease?.check()
                if (!policy().allows(sha)) throw SoloistBuildRejected("build refused by Fluidify")
                val modified = response.header("Last-Modified")
                val installed = store.install(tmp, sha, modified, publication(lease) {
                    if (!policy().allows(sha)) throw SoloistBuildRejected("build refused by Fluidify")
                })
                if (installed) SoloistFetch.Installed(requireNotNull(store.read().current)) else SoloistFetch.UpToDate
            }
        } catch (e: IOException) {
            SoloistFetch.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            tmp.delete()
        }
    }

    private fun publication(lease: SoloistNetwork.Lease?, checkPolicy: () -> Unit = {}): (() -> Unit) -> Unit =
        { replace ->
            checkPolicy()
            if (lease == null) replace() else lease.publish(replace)
        }

    private fun <T> withResponse(
        method: String,
        since: String?,
        lease: SoloistNetwork.Lease?,
        consume: (okhttp3.Response) -> T,
    ): T {
        var url = SoloistSource.URL
        repeat(SoloistSource.MAX_REDIRECTS + 1) {
            if (!SoloistSource.isAllowed(url)) throw SoloistBuildRejected("refused address")
            val request = Request.Builder().url(url).method(method, null).apply {
                if (since != null) header("If-Modified-Since", since)
            }.build()
            val call = client.newCall(request)
            var redirect: String? = null
            fun handle(response: okhttp3.Response): T? {
                if (response.code !in 300..399 || response.code == 304) return consume(response)
                redirect = response.header("Location")?.let { request.url.resolve(it)?.toString() }
                    ?: throw SoloistBuildRejected("redirect without a place")
                return null
            }
            val result = if (lease == null) call.execute().use(::handle) else lease.execute(call, ::handle)
            url = redirect ?: return requireNotNull(result)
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
