// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.zip.GZIPOutputStream
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoloistDownloadTest {

    private fun tempDir(): File = Files.createTempDirectory("soloist").toFile().apply { deleteOnExit() }

    /** A minimal AArch64 ELF with glibc's loader as interpreter, padded to [size]. */
    private fun elf(size: Int = 2 * 1024 * 1024, machine: Int = 183, interp: String = SoloistElf.INTERPRETER): ByteArray {
        val out = ByteArray(size)
        val b = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        out[0] = 0x7f; out[1] = 'E'.code.toByte(); out[2] = 'L'.code.toByte(); out[3] = 'F'.code.toByte()
        out[4] = 2; out[5] = 1; out[6] = 1
        b.putShort(16, 3); b.putShort(18, machine.toShort()); b.putLong(32, 64); b.putShort(54, 56); b.putShort(56, 1)
        b.putInt(64, 3); b.putLong(72, 128); b.putLong(96, interp.length + 1L)
        interp.toByteArray().copyInto(out, 128)
        return out
    }

    private fun tar(vararg entries: Pair<String, ByteArray>, type: Char = '0'): ByteArray {
        val out = ByteArrayOutputStream()
        for ((name, data) in entries) {
            val header = ByteArray(512)
            name.toByteArray().copyInto(header)
            String.format("%011o\u0000", data.size).toByteArray().copyInto(header, 124)
            header[156] = type.code.toByte()
            out.write(header)
            out.write(data)
            out.write(ByteArray((512 - data.size % 512) % 512))
        }
        out.write(ByteArray(1024))
        return out.toByteArray()
    }

    private fun gzip(data: ByteArray): ByteArray = ByteArrayOutputStream().also { GZIPOutputStream(it).use { z -> z.write(data) } }.toByteArray()

    @Test
    fun `only the soloist file at the root comes out of the archive`() {
        val binary = elf(4096)
        val archive = tar("README" to "x".toByteArray(), "./soloist" to binary, "../soloist" to byteArrayOf(1))
        val out = ByteArrayOutputStream()
        assertEquals(4096L, SoloistArchive.extract(ByteArrayInputStream(archive), out))
        assertTrue(out.toByteArray().contentEquals(binary))
        assertFalse(runCatching { SoloistArchive.extract(ByteArrayInputStream(tar("lib/soloist" to binary)), ByteArrayOutputStream()) }.isSuccess)
        assertFalse(runCatching { SoloistArchive.extract(ByteArrayInputStream(tar("soloist" to binary, type = '2')), ByteArrayOutputStream()) }.isSuccess)
        assertFalse(runCatching { SoloistArchive.extract(ByteArrayInputStream(tar("soloist" to binary)), ByteArrayOutputStream(), maxBytes = 100) }.isSuccess)
    }

    @Test
    fun `only an AArch64 ELF with glibc's loader passes`() {
        SoloistElf.check(elf(4096), 4096)
        assertFalse(runCatching { SoloistElf.check(elf(4096, machine = 62), 4096) }.isSuccess)
        assertFalse(runCatching { SoloistElf.check(elf(4096, interp = "/system/bin/linker64"), 4096) }.isSuccess)
        assertFalse(runCatching { SoloistElf.check("<html>not found</html>".toByteArray(), 22) }.isSuccess)
    }

    @Test
    fun `a build installed keeps the one before, and goes back to it`() {
        val home = tempDir()
        var now = 1_000L
        val store = SoloistBuildStore(home) { now }
        val one = File(home, "one").apply { writeBytes(elf(4096)) }
        val sha1 = SoloistBuildStore.sha256(one)
        store.install(one, sha1, "Mon, 01 Dec 2026 10:00:00 GMT")
        assertEquals(sha1, store.read().current?.sha256)
        assertNotNull(store.verifiedBinary())
        now = 2_000L
        val two = File(home, "two").apply { writeBytes(elf(8192)) }
        val sha2 = SoloistBuildStore.sha256(two)
        store.install(two, sha2, "Tue, 02 Dec 2026 10:00:00 GMT")
        assertEquals(sha2, store.read().current?.sha256)
        assertEquals(sha1, store.read().previous?.sha256)
        assertTrue(store.rollBack())
        assertEquals(sha1, store.read().current?.sha256)
        assertNull(store.read().previous)
        assertFalse(store.rollBack())
        // A binary changed behind the record's back is not run.
        store.binary.appendBytes(byteArrayOf(0))
        assertNull(store.verifiedBinary())
    }

    @Test
    fun `the expiry is recorded from the days Soloist says`() {
        val home = tempDir()
        val store = SoloistBuildStore(home) { 0L }
        val file = File(home, "b").apply { writeBytes(elf(4096)) }
        val digest = SoloistBuildStore.sha256(file)
        store.install(file, digest, null)
        store.recordExpiry(digest, 5)
        assertEquals(5 * SoloistBuildStore.DAY_MS, store.read().current?.expiresAt)
    }

    @Test
    fun `the remote brake suspends Soloist or refuses some builds, and says nothing when absent`() {
        val blocked = "b".repeat(64)
        val policy = SoloistRemotePolicy.parse("""{"version":"2.1","soloist":{"suspended":false,"blockedSha256":["${blocked.uppercase()}"]}}""")
        assertFalse(policy.allows(blocked))
        assertTrue(policy.allows("c".repeat(64)))
        assertFalse(SoloistRemotePolicy.parse("""{"soloist":{"suspended":true}}""").allows(null))
        assertEquals(SoloistRemotePolicy.NONE, SoloistRemotePolicy.parse("""{"version":"2.1"}"""))
        assertEquals(SoloistRemotePolicy.NONE, SoloistRemotePolicy.parse("{broken"))
    }

    @Test
    fun `only Spotify's CDN over HTTPS is an allowed address`() {
        assertTrue(SoloistSource.isAllowed(SoloistSource.URL))
        assertFalse(SoloistSource.isAllowed("http://soloist-builds.spotifycdn.com/soloist_release_arm64.tar.gz"))
        assertFalse(SoloistSource.isAllowed("https://soloist-builds.spotifycdn.com.evil.example/x"))
        assertFalse(SoloistSource.isAllowed("https://evil.example/soloist_release_arm64.tar.gz"))
        assertFalse(SoloistSource.isAllowed("https://soloist-builds.spotifycdn.com:8443/x"))
    }

    /** An OkHttp client answering every call with [answer], never touching the network. */
    private fun fakeCdn(seen: MutableList<String> = mutableListOf(), answer: (okhttp3.Request) -> Response): OkHttpClient =
        SoloistDownloader.defaultClient().newBuilder().addInterceptor(Interceptor { chain ->
            seen += "${chain.request().method} ${chain.request().url}"
            answer(chain.request())
        }).build()

    private fun response(request: okhttp3.Request, code: Int, body: ByteArray = ByteArray(0), headers: List<Pair<String, String>> = emptyList()): Response =
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("x")
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .body(body.toResponseBody("application/gzip".toMediaType())).build()

    @Test
    fun `a good build is downloaded, checked, recorded and put in place`() {
        val home = tempDir()
        val store = SoloistBuildStore(home)
        val binary = elf()
        val client = fakeCdn { response(it, 200, gzip(tar("soloist" to binary)), listOf("Last-Modified" to "Wed, 03 Dec 2026 08:00:00 GMT")) }
        val result = SoloistDownloader(store, File(home, "tmp"), client = client).fetch()
        assertTrue(result is SoloistFetch.Installed)
        assertEquals(SoloistBuildStore.sha256(store.binary), store.read().current?.sha256)
        assertEquals("Wed, 03 Dec 2026 08:00:00 GMT", store.read().current?.lastModified)
        assertTrue(store.binary.readBytes().contentEquals(binary))
    }

    @Test
    fun `a redirect elsewhere, a wrong file or a blocked build is refused and nothing changes`() {
        val home = tempDir()
        val store = SoloistBuildStore(home)
        val elsewhere = fakeCdn { response(it, 302, headers = listOf("Location" to "https://evil.example/soloist.tar.gz")) }
        assertTrue(SoloistDownloader(store, File(home, "tmp"), client = elsewhere).fetch() is SoloistFetch.Failed)
        val x86 = fakeCdn { response(it, 200, gzip(tar("soloist" to elf(machine = 62)))) }
        assertTrue(SoloistDownloader(store, File(home, "tmp"), client = x86).fetch() is SoloistFetch.Failed)
        val small = fakeCdn { response(it, 200, gzip(tar("soloist" to elf(size = 4096)))) }
        assertTrue(SoloistDownloader(store, File(home, "tmp"), client = small).fetch() is SoloistFetch.Failed)
        val good = elf()
        val sha = java.security.MessageDigest.getInstance("SHA-256").digest(good).joinToString("") { "%02x".format(it) }
        val blocked = fakeCdn { response(it, 200, gzip(tar("soloist" to good))) }
        val brake = { SoloistRemotePolicy(blockedSha256 = setOf(sha)) }
        assertTrue(SoloistDownloader(store, File(home, "tmp"), policy = brake, client = blocked).fetch() is SoloistFetch.Failed)
        assertNull(store.read().current)
        assertFalse(store.binary.exists())
        assertFalse(File(home, "tmp/soloist.download").exists())
    }

    @Test
    fun `a redirect within the CDN is followed, and If-Modified-Since asks only for news`() {
        val home = tempDir()
        val store = SoloistBuildStore(home)
        val seen = mutableListOf<String>()
        val client = fakeCdn(seen) {
            when {
                it.url.encodedPath.endsWith("v2.tar.gz") -> response(it, 200, gzip(tar("soloist" to elf())), listOf("Last-Modified" to "L1"))
                it.header("If-Modified-Since") == "L1" -> response(it, 304)
                else -> response(it, 301, headers = listOf("Location" to "/v2.tar.gz"))
            }
        }
        val downloader = SoloistDownloader(store, File(home, "tmp"), client = client)
        assertTrue(downloader.fetch() is SoloistFetch.Installed)
        assertEquals(listOf("GET ${SoloistSource.URL}", "GET https://${SoloistSource.HOST}/v2.tar.gz"), seen)
        assertEquals(SoloistFetch.UpToDate, downloader.check())
    }

    @Test
    fun `the renewal asks in the last week and renews by itself in the last two days`() {
        val home = tempDir()
        var now = 0L
        val store = SoloistBuildStore(home) { now }
        store.install(File(home, "b").apply { writeBytes(elf()) }, SoloistBuildStore.sha256(File(home, "b")), "L0")
        store.recordExpiry(SoloistBuildStore.sha256(store.binary), 30)
        val asked = mutableListOf<Int>()
        var installs = 0
        val client = fakeCdn {
            if (it.method == "HEAD") response(it, 200, headers = listOf("Last-Modified" to "L1"))
            else response(it, 200, gzip(tar("soloist" to elf(3 * 1024 * 1024))), listOf("Last-Modified" to "L1"))
        }
        val updater = SoloistUpdater(
            home, store, SoloistDownloader(store, File(home, "tmp"), client = client),
            asker = { asked += it }, diagnostics = SoloistDiagnostics(), onInstalled = { installs++ }, now = { now },
        )
        assertEquals(RenewalStep.NOTHING, updater.run(wanted = false))
        // Checked when installed: nothing to do the same day.
        assertEquals(RenewalStep.NOTHING, updater.run(wanted = true))
        // 29 days left: the daily check finds a newer build, nobody is asked yet.
        now = SoloistBuildStore.DAY_MS
        assertEquals(RenewalStep.CHECK, updater.run(wanted = true))
        assertEquals("L1", updater.state().newer)
        assertTrue(asked.isEmpty())
        // 6 days left: asked, and only once.
        now = 24 * SoloistBuildStore.DAY_MS
        assertEquals(RenewalStep.ASK, updater.run(wanted = true))
        now += SoloistBuildStore.DAY_MS / 2
        updater.run(wanted = true)
        now = 26 * SoloistBuildStore.DAY_MS
        updater.run(wanted = true)
        assertEquals(listOf(6), asked)
        assertEquals(0, installs)
        // 2 days left, no answer: renewed without asking.
        now = 28 * SoloistBuildStore.DAY_MS
        assertEquals(RenewalStep.RENEW, updater.run(wanted = true))
        assertEquals(1, installs)
        assertEquals(RenewalState(), updater.state())
    }

    // ------------------------------------------------------------ review fixes

    private fun tarOf(vararg entries: Triple<String, ByteArray, Char>): ByteArray {
        val out = ByteArrayOutputStream()
        for ((name, data, type) in entries) {
            val header = ByteArray(512)
            name.toByteArray().copyInto(header)
            String.format("%011o\u0000", data.size).toByteArray().copyInto(header, 124)
            header[156] = type.code.toByte()
            out.write(header)
            out.write(data)
            out.write(ByteArray((512 - data.size % 512) % 512))
        }
        out.write(ByteArray(1024))
        return out.toByteArray()
    }

    private fun extracts(archive: ByteArray): Boolean =
        runCatching { SoloistArchive.extract(ByteArrayInputStream(archive), ByteArrayOutputStream()) }.isSuccess

    @Test
    fun `a hard link, a GNU long name or a pax path is not taken for soloist`() {
        val binary = elf(4096)
        assertFalse(extracts(tarOf(Triple("soloist", ByteArray(0), '1'))))
        assertFalse(extracts(tarOf(Triple("././@LongLink", "dir/soloist\u0000".toByteArray(), 'L'), Triple("soloist", binary, '0'))))
        assertFalse(extracts(tarOf(Triple("PaxHeader/x", "24 path=other/soloist\n".toByteArray(), 'x'), Triple("soloist", binary, '0'))))
        // A long name that is "soloist" is soloist, whatever the header's short one.
        assertTrue(extracts(tarOf(Triple("././@LongLink", "soloist\u0000".toByteArray(), 'L'), Triple("soloist-truncated", binary, '0'))))
    }

    @Test
    fun `the same bytes downloaded again are up to date, not a new install`() {
        val home = tempDir()
        val store = SoloistBuildStore(home)
        val archive = gzip(tar("soloist" to elf()))
        val downloader = SoloistDownloader(store, File(home, "tmp"), client = fakeCdn { response(it, 200, archive, listOf("Last-Modified" to "L1")) })
        assertTrue(downloader.fetch() is SoloistFetch.Installed)
        assertEquals(SoloistFetch.UpToDate, downloader.fetch(force = true))
        assertNull("no previous build: it is the same one", store.read().previous)
    }

    @Test
    fun `an archive past the cap is refused, by its length and by what really flows`() {
        val home = tempDir()
        val store = SoloistBuildStore(home)
        val huge = fakeCdn {
            Response.Builder().request(it).protocol(Protocol.HTTP_1_1).code(200).message("x")
                .body(object : okhttp3.ResponseBody() {
                    override fun contentType() = null
                    override fun contentLength() = SoloistSource.MAX_ARCHIVE_BYTES + 1
                    override fun source() = okio.Buffer().write(ByteArray(10))
                }).build()
        }
        val refused = SoloistDownloader(store, File(home, "tmp"), client = huge).fetch()
        assertTrue(refused is SoloistFetch.Failed && "too large" in refused.reason)
        val archive = gzip(tar("soloist" to elf(3 * 1024 * 1024)))
        val unknownLength = fakeCdn {
            Response.Builder().request(it).protocol(Protocol.HTTP_1_1).code(200).message("x")
                .body(object : okhttp3.ResponseBody() {
                    override fun contentType() = null
                    override fun contentLength() = -1L
                    override fun source() = okio.Buffer().write(archive)
                }).build()
        }
        val flowed = SoloistDownloader(store, File(home, "tmp"), client = unknownLength, maxArchiveBytes = 1024).fetch()
        assertTrue(flowed is SoloistFetch.Failed && "larger than" in flowed.reason)
        assertNull(store.read().current)
    }

    @Test
    fun `a redirect to http or to another port of the same host is refused`() {
        val home = tempDir()
        val store = SoloistBuildStore(home)
        for (place in listOf("http://${SoloistSource.HOST}/x.tar.gz", "https://${SoloistSource.HOST}:8443/x.tar.gz")) {
            val client = fakeCdn { response(it, 302, headers = listOf("Location" to place)) }
            val result = SoloistDownloader(store, File(home, "tmp"), client = client).fetch()
            assertTrue(place, result is SoloistFetch.Failed && "refused address" in result.reason)
        }
    }

    @Test
    fun `two downloads at once install once and leave no file behind`() {
        val home = tempDir()
        val store = SoloistBuildStore(home)
        val archive = gzip(tar("soloist" to elf()))
        val client = fakeCdn {
            Thread.sleep(150)
            response(it, 200, archive, listOf("Last-Modified" to "L1"))
        }
        val downloader = SoloistDownloader(store, File(home, "tmp"), client = client)
        val other = SoloistDownloader(store, File(home, "tmp"), client = client)
        val results = java.util.Collections.synchronizedList(mutableListOf<SoloistFetch>())
        val threads = listOf(downloader, other).map { d -> Thread { results += d.fetch() }.apply { start() } }
        threads.forEach { it.join(20_000) }
        assertEquals(1, results.count { it is SoloistFetch.Installed })
        assertEquals(1, results.count { it == SoloistFetch.UpToDate })
        assertTrue(File(home, "tmp").listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `a build that never said its days is still asked about a week before, from Last-Modified`() {
        val home = tempDir()
        val built = SoloistBuild.httpDate("Tue, 01 Dec 2026 10:00:00 GMT")!!
        var now = built
        val store = SoloistBuildStore(home) { now }
        val b = File(home, "b").apply { writeBytes(elf()) }
        store.install(b, SoloistBuildStore.sha256(b), "Tue, 01 Dec 2026 10:00:00 GMT")
        assertEquals(built + 90 * SoloistBuildStore.DAY_MS, store.read().current!!.expiry())
        val asked = mutableListOf<Int>()
        val client = fakeCdn { response(it, 200, headers = listOf("Last-Modified" to "L1")) }
        val updater = SoloistUpdater(home, store, SoloistDownloader(store, File(home, "tmp"), client = client),
            asker = { asked += it }, diagnostics = SoloistDiagnostics(), onInstalled = {}, now = { now })
        now = built + 84 * SoloistBuildStore.DAY_MS
        assertEquals(RenewalStep.ASK, updater.run(wanted = true))
        assertEquals(listOf(6), asked)
        assertEquals(RenewalStep.NOTHING, updater.run(wanted = true, supported = false))
    }

    @Test
    fun `an expired build is renewed at once`() {
        val home = tempDir()
        var now = 0L
        val store = SoloistBuildStore(home) { now }
        val b = File(home, "b").apply { writeBytes(elf()) }
        val sha = SoloistBuildStore.sha256(b)
        store.install(b, sha, "L0")
        now = 1_000
        store.markExpired(sha)
        var installed = 0
        val client = fakeCdn { response(it, 200, gzip(tar("soloist" to elf(3 * 1024 * 1024))), listOf("Last-Modified" to "L1")) }
        val updater = SoloistUpdater(home, store, SoloistDownloader(store, File(home, "tmp"), client = client),
            asker = {}, diagnostics = SoloistDiagnostics(), onInstalled = { installed++ }, now = { now })
        assertEquals(RenewalStep.RENEW_NOW, updater.run(wanted = true))
        assertEquals(1, installed)
        assertTrue(store.read().current!!.sha256 != sha)
    }

    @Test
    fun `a broken or blocked build goes back to the one before, and a blocked build is never installed`() {
        val home = tempDir()
        val store = SoloistBuildStore(home) { 0L }
        val a = File(home, "a").apply { writeBytes(elf(2 * 1024 * 1024)) }
        val shaA = SoloistBuildStore.sha256(a)
        store.install(a, shaA, "LA")
        val b = File(home, "b").apply { writeBytes(elf(3 * 1024 * 1024)) }
        val shaB = SoloistBuildStore.sha256(b)
        store.install(b, shaB, "LB")
        var installed = 0
        var policy = SoloistRemotePolicy(blockedSha256 = setOf(shaB))
        val sameB = fakeCdn { response(it, 200, gzip(tar("soloist" to elf(3 * 1024 * 1024))), listOf("Last-Modified" to "LB")) }
        val updater = SoloistUpdater(home, store, SoloistDownloader(store, File(home, "tmp"), policy = { policy }, client = sameB),
            asker = {}, diagnostics = SoloistDiagnostics(), onInstalled = { installed++ }, policy = { policy }, now = { 0L })
        // Blocked: back to A at once; B is never fetched again.
        updater.run(wanted = true)
        assertEquals(shaA, store.read().current?.sha256)
        assertEquals(1, installed)
        // Broken: A changed on disk, no previous left: fetched anew (B, now allowed).
        policy = SoloistRemotePolicy.NONE
        store.binary.appendBytes(byteArrayOf(9))
        assertTrue(store.isBroken())
        assertEquals(RenewalStep.RENEW_NOW, updater.run(wanted = true))
        assertEquals(shaB, store.read().current?.sha256)
        // Suspended: nothing at all.
        policy = SoloistRemotePolicy(suspended = true)
        assertEquals(RenewalStep.NOTHING, updater.run(wanted = true))
    }

    @Test
    fun `the brake read last is kept on disk`() {
        val home = tempDir()
        val policy = SoloistRemotePolicy(suspended = false, blockedSha256 = setOf("c".repeat(64)), message = "x")
        SoloistPolicyFile(home).write(policy)
        assertEquals(policy, SoloistPolicyFile(home).read())
        assertEquals(SoloistRemotePolicy.NONE, SoloistPolicyFile(tempDir()).read())
    }

    @Test
    fun `Capped stops a stream past its cap`() {
        val capped = Capped(ByteArrayInputStream(ByteArray(1000)), 500) {}
        assertFalse(runCatching { capped.readBytes() }.isSuccess)
    }
    @Test
    fun sameSizeAndTimestampCannotAuthorizeChangedBytes() {
        val home = java.nio.file.Files.createTempDirectory("soloist-digest").toFile()
        try {
            val store = SoloistBuildStore(home)
            val candidate = File(home, "candidate").apply { writeText("abc") }
            store.install(candidate, SoloistBuildStore.sha256(candidate), null)
            val recorded = requireNotNull(store.read().current)
            val original = store.binary.lastModified()
            assertNotNull(store.verifiedBinary())
            store.binary.writeText("xyz")
            assertTrue(store.binary.setLastModified(original))
            assertNull(store.verifiedBinary())
            val pipe = java.io.ByteArrayOutputStream()
            assertTrue(runCatching { streamVerifiedBuild(recorded, store.binary, pipe) }.isFailure)
            assertEquals("xyz", pipe.toString("UTF-8"))
        } finally { home.deleteRecursively() }
    }

    @Test
    fun lastConfirmedBuildSurvivesConsecutiveInstallsAndRollback() {
        val home = java.nio.file.Files.createTempDirectory("soloist-last-good").toFile()
        try {
            val store = SoloistBuildStore(home)
            fun install(text: String): String {
                val candidate = File(home, "incoming").apply { writeText(text) }
                val digest = SoloistBuildStore.sha256(candidate)
                store.install(candidate, digest, null)
                return digest
            }
            val good = install("last known good")
            store.confirmLaunch(good)
            install("first unproven build")
            install("second unproven build")
            assertEquals(good, store.read().previous?.sha256)
            assertTrue(SoloistBuildStore(home).rollBack())
            assertEquals(good, store.read().current?.sha256)
            assertEquals("last known good", store.binary.readText())
        } finally { home.deleteRecursively() }
    }

    @Test
    fun expiryAndClockFloorSurviveRestartAndRepeatDownload() {
        val home = java.nio.file.Files.createTempDirectory("soloist-clock").toFile()
        try {
            var now = 10 * SoloistBuildStore.DAY_MS
            val store = SoloistBuildStore(home) { now }
            val candidate = File(home, "candidate").apply { writeText("known build") }
            val digest = SoloistBuildStore.sha256(candidate)
            store.install(candidate, digest, null)
            store.markExpired(digest)
            val deadline = now
            now -= SoloistBuildStore.DAY_MS
            val restarted = SoloistBuildStore(home) { now }
            assertTrue(restarted.clockRolledBack())
            candidate.writeText("known build")
            assertFalse(restarted.install(candidate, digest, null))
            assertEquals(deadline, restarted.read().current?.expiry())
        } finally { home.deleteRecursively() }
    }

    @Test
    fun unreadablePolicyCannotMasqueradeAsARevocationReset() {
        val valid = SoloistRemotePolicy(suspended = true)
        assertEquals(valid, SoloistRemotePolicy.parseOrNull(valid.toManifest()))
        assertNull(SoloistRemotePolicy.parseOrNull("{broken"))
        assertNull(SoloistRemotePolicy.parseOrNull("""{"soloist":{"blockedSha256":"invalid"}}"""))
        assertNull(SoloistRemotePolicy.parseOrNull("{}"))
    }

    @Test
    fun corruptOrEmptyPolicyFileFailsClosedUntilValidPolicyIsWritten() {
        val home = tempDir()
        val policyFile = SoloistPolicyFile(home)
        val diskFile = File(home, "policy.json")

        // Absent file -> NONE.
        assertEquals(SoloistRemotePolicy.NONE, policyFile.read())

        // Valid policy written -> read back accurately.
        val blocked = SoloistRemotePolicy(suspended = false, blockedSha256 = setOf("a".repeat(64)), message = "stop")
        policyFile.write(blocked)
        assertEquals(blocked, policyFile.read())

        // Corrupt JSON, empty file, empty object, duplicate keys, or foreign/invalid schemas -> fail closed (suspended = true).
        for (bad in listOf(
            "{broken",
            "",
            "   ",
            "{}",
            """{"version": null}""",
            """{"version": "2.1"}""",
            """{"app": {}}""",
            """{"soloist": {}}""",
            """{"soloist":{"suspended":"yes"}}""",
            """{"soloist":{"suspended":"false","blockedSha256":[]}}""",
            """{"soloist":{"suspended":false,"blockedSha256":[]},"extra":true}""",
            """{"soloist":{"suspended":true,"suspended":false,"blockedSha256":[]}}""",
            """{"soloist":{"suspended":true,"\u0073uspended":false,"blockedSha256":[]}}""",
            """{"soloist":{"suspended":true,"blockedSha256":[]},"soloist":{"suspended":false,"blockedSha256":[]}}""",
        )) {
            diskFile.writeText(bad)
            val read = policyFile.read()
            assertTrue("Expected suspended=true for '$bad'", read.suspended)
            assertFalse(read.allows("a".repeat(64)))
            assertFalse(read.allows(null))
        }
        assertNull(SoloistRemotePolicy.parseOrNull("""{"version": null}"""))

        // Uppercase SHA-256 is normalized on write and round-trips identically; invalid SHA-256 is rejected before touching disk.
        val upper = SoloistRemotePolicy(suspended = false, blockedSha256 = setOf("A".repeat(64)))
        policyFile.write(upper)
        assertEquals(SoloistRemotePolicy(suspended = false, blockedSha256 = setOf("a".repeat(64))), policyFile.read())
        assertTrue(runCatching { policyFile.write(SoloistRemotePolicy(blockedSha256 = setOf("not-a-sha"))) }.isFailure)
        assertEquals(SoloistRemotePolicy(suspended = false, blockedSha256 = setOf("a".repeat(64))), policyFile.read())

        // Unreadable path (directory at policy.json) -> fail closed.
        val dirHome = tempDir()
        File(dirHome, "policy.json").mkdirs()
        assertTrue(SoloistPolicyFile(dirHome).read().suspended)

        // Recovery after a valid refresh writes a clean policy.
        policyFile.write(SoloistRemotePolicy.NONE)
        assertEquals(SoloistRemotePolicy.NONE, policyFile.read())
    }

    @Test
    fun pruneRemovesObsoleteBuildsAndMigratedLegacyCopiesWhileKeepingCurrentPreviousAndRunning() {
        val home = tempDir()
        var now = 10_000L
        val store = SoloistBuildStore(home) { now }

        // Start from legacy soloist + soloist.previous layout before migration.
        val legacyPrev = File(home, "soloist.previous").apply { writeBytes(elf(4096)) }
        val legacyCur = File(home, "soloist").apply { writeBytes(elf(8192)) }
        val sha0 = SoloistBuildStore.sha256(legacyPrev)
        val sha1 = SoloistBuildStore.sha256(legacyCur)
        store.write(
            SoloistBuilds(
                current = SoloistBuild(sha1, legacyCur.length(), "L1", now, confirmed = true),
                previous = SoloistBuild(sha0, legacyPrev.length(), "L0", now - 1_000L, confirmed = true),
                clockFloor = now,
            ),
        )

        // Before migration, legacy copies are still referenced and must not be deleted.
        store.prune()
        assertTrue(legacyCur.isFile)
        assertTrue(legacyPrev.isFile)

        fun stage(size: Int): Pair<File, String> {
            val file = File(home, "incoming-$size").apply { writeBytes(elf(size)) }
            return file to SoloistBuildStore.sha256(file)
        }

        // Install build 2: migrates sha1 -> build-<sha1>, prunes sha0 and both legacy copies.
        now += 1_000L
        val (f2, sha2) = stage(12_288)
        assertTrue(store.install(f2, sha2, "L2"))
        assertTrue(File(home, "build-$sha2").isFile)
        assertTrue(File(home, "build-$sha1").isFile)
        assertFalse(File(home, "build-$sha0").exists())
        assertFalse(legacyCur.exists())
        assertFalse(legacyPrev.exists())

        // Confirm build 2, keep sha1 protected as currently running, install build 3.
        store.confirmLaunch(sha2)
        var running: String? = sha1
        store.activeShas = { setOfNotNull(running) }
        now += 1_000L
        val (f3, sha3) = stage(16_384)
        assertTrue(store.install(f3, sha3, "L3"))
        assertEquals(sha3, store.read().current?.sha256)
        assertEquals(sha2, store.read().previous?.sha256)
        assertTrue(File(home, "build-$sha3").isFile)
        assertTrue(File(home, "build-$sha2").isFile)
        assertTrue("runningSha must stay intact while running", File(home, "build-$sha1").isFile)

        // Confirm build 3 and install build 4: sha2 is pruned, sha1 still protected by activeSha.
        store.confirmLaunch(sha3)
        now += 1_000L
        val (f4, sha4) = stage(20_480)
        assertTrue(store.install(f4, sha4, "L4"))
        assertTrue(File(home, "build-$sha4").isFile)
        assertTrue(File(home, "build-$sha3").isFile)
        assertTrue(File(home, "build-$sha1").isFile)
        assertFalse(File(home, "build-$sha2").exists())

        // After running process stops, explicit keepSha still protects sha1, empty prune removes it.
        running = null
        store.prune(keepSha = setOf(sha1))
        assertTrue(File(home, "build-$sha1").isFile)
        store.prune()
        assertFalse(File(home, "build-$sha1").exists())
        assertTrue(File(home, "build-$sha4").isFile)
        assertTrue(File(home, "build-$sha3").isFile)

        // Rollback removes displaced sha4 and keeps restored sha3.
        assertTrue(store.rollBack())
        assertEquals(sha3, store.read().current?.sha256)
        assertTrue(File(home, "build-$sha3").isFile)
        assertFalse(File(home, "build-$sha4").exists())
    }

    @Test
    fun pruneSkipsDeletionWhenBuildsJsonIsCorruptOrMissingAndKeepsLegacyWhileLaunching() {
        val home = tempDir()
        val store = SoloistBuildStore(home) { 10_000L }
        val f1 = File(home, "b1").apply { writeBytes(elf(4096)) }
        val sha1 = SoloistBuildStore.sha256(f1)
        assertTrue(store.install(f1, sha1, "L1"))
        val legacy = File(home, "soloist").apply { writeBytes(elf(4096)) }

        // While a launch is in flight, legacy copy must not be pruned.
        store.launchInFlight = { true }
        store.prune()
        assertTrue(legacy.isFile)
        store.launchInFlight = { false }

        // Corrupt builds.json: neither effectiveNow(persist=true) nor prune() may overwrite it or delete binaries.
        val record = File(home, "builds.json")
        val backup = record.readText()
        record.writeText("{corrupt")
        store.effectiveNow(persist = true)
        store.prune()
        assertEquals("{corrupt", record.readText())
        assertTrue(File(home, "build-$sha1").isFile)
        assertTrue(legacy.isFile)

        // Empty JSON object `{}`: neither effectiveNow(persist=true) nor prune() may accept or wipe binaries.
        record.writeText("{}")
        store.effectiveNow(persist = true)
        store.prune()
        assertEquals("{}", record.readText())
        assertTrue(File(home, "build-$sha1").isFile)
        assertTrue(legacy.isFile)

        // Missing builds.json while binaries exist: neither effectiveNow(persist=true) nor prune() may create empty defaults or wipe binaries.
        assertTrue(record.delete())
        store.effectiveNow(persist = true)
        store.prune()
        assertFalse(record.exists())
        assertTrue(File(home, "build-$sha1").isFile)
        assertTrue(legacy.isFile)

        // Restored valid builds.json with no launch in flight: legacy copy is now safely pruned.
        record.writeText(backup)
        store.prune()
        assertTrue(File(home, "build-$sha1").isFile)
        assertFalse(legacy.exists())
    }

    @Test
    fun clockFloorPersistsAfterRevokedPublishDuringForcedStop() {
        val home = tempDir()
        val now = java.util.concurrent.atomic.AtomicLong(1_000_000L)
        val store = SoloistBuildStore(home) { now.get() }
        val f1 = File(home, "b1").apply { writeBytes(elf(4096)) }
        val sha1 = SoloistBuildStore.sha256(f1)
        assertTrue(store.install(f1, sha1, "L1"))

        val f2 = File(home, "b2").apply { writeBytes(elf(8192)) }
        val sha2 = SoloistBuildStore.sha256(f2)
        val publishEntered = java.util.concurrent.CountDownLatch(1)
        val releasePublish = java.util.concurrent.CountDownLatch(1)
        var installResult: Result<Boolean>? = null
        val writer = kotlin.concurrent.thread(isDaemon = true) {
            installResult = runCatching {
                store.install(f2, sha2, "L2") {
                    publishEntered.countDown()
                    check(releasePublish.await(5, java.util.concurrent.TimeUnit.SECONDS))
                    throw dev.lelonio.square.data.SpotifyNetworkPolicy.Offline()
                }
            }
        }
        try {
            assertTrue(publishEntered.await(5, java.util.concurrent.TimeUnit.SECONDS))
            now.set(1_300_000L)
            // Simulates stop(force = true) while publish holds the store lock: must return immediately
            // and mark the advanced clock floor as pending persistence.
            val started = System.nanoTime()
            store.persistClockFloorIfIdle()
            val elapsedMs = (System.nanoTime() - started) / 1_000_000L
            assertTrue("persistClockFloorIfIdle blocked for ${elapsedMs}ms", elapsedMs < 500L)
            releasePublish.countDown()
            writer.join(5_000)
        } finally {
            releasePublish.countDown()
            writer.join(5_000)
        }

        assertTrue(installResult?.exceptionOrNull() is dev.lelonio.square.data.SpotifyNetworkPolicy.Offline)
        assertEquals(sha1, store.read().current?.sha256)
        assertEquals(1_300_000L, store.read().clockFloor)
        // Fresh store instance (process restart) at a rolled-back wall clock must still reject it.
        assertTrue(SoloistBuildStore(home) { 1_100_000L }.clockRolledBack())
    }

    @Test
    fun concurrentForwardClockReadsNeverReportFalseRollback() {
        val home = tempDir()
        val clock = java.util.concurrent.atomic.AtomicLong(1_000_000L)
        val store = SoloistBuildStore(home) { clock.incrementAndGet() }
        val b = File(home, "b").apply { writeBytes(elf(4096)) }
        store.install(b, SoloistBuildStore.sha256(b), "L0")
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        val falseRollbacks = java.util.concurrent.atomic.AtomicInteger(0)
        val advancer = kotlin.concurrent.thread(isDaemon = true) {
            while (!stop.get()) {
                store.effectiveNow()
            }
        }
        try {
            val builds = store.read()
            repeat(2_000) {
                if (store.clockRolledBack(builds)) falseRollbacks.incrementAndGet()
                if (store.isExpired(builds, Long.MAX_VALUE)) falseRollbacks.incrementAndGet()
            }
        } finally {
            stop.set(true)
            advancer.join(5_000)
        }
        assertEquals(0, falseRollbacks.get())
    }

    @Test
    fun effectiveNowAvoidsFrequentDiskWritesDetectsInHourRollbackAndPersistsHourlyOrOnDemand() {
        val home = tempDir()
        var now = 1_000_000L
        val store = SoloistBuildStore(home) { now }
        val candidate = File(home, "b").apply { writeBytes(elf(4096)) }
        store.install(candidate, SoloistBuildStore.sha256(candidate), "L0")
        val baselineWrites = store.diskWrites
        assertEquals(1_000_000L, store.read().clockFloor)

        // 20 ticks every 30 s (10 minutes): advances in memory with zero disk rewrites.
        repeat(20) {
            now += 30_000L
            assertEquals(now, store.effectiveNow())
        }
        assertEquals(1_600_000L, now)
        assertEquals(baselineWrites, store.diskWrites)
        assertEquals(1_000_000L, store.read().clockFloor)

        // Clock rollback inside the hour (still above disk floor, below memClockFloor) is detected immediately.
        now = 1_300_000L
        assertTrue(store.clockRolledBack())
        assertEquals(1_600_000L, store.effectiveNow())
        assertEquals(baselineWrites, store.diskWrites)

        // Reaching >= 1 hour past disk floor persists durably to builds.json.
        now = 1_000_000L + SoloistBuildStore.CLOCK_FLOOR_PERSIST_MS
        assertFalse(store.clockRolledBack())
        assertEquals(now, store.effectiveNow())
        assertEquals(baselineWrites + 1, store.diskWrites)
        assertEquals(now, store.read().clockFloor)
        assertTrue(SoloistBuildStore(home) { now - 1L }.clockRolledBack())

        // Explicit persist = true writes immediately when advanced, and skips redundant writes at same time.
        now += 300_000L
        assertEquals(now, store.effectiveNow(persist = true))
        assertEquals(baselineWrites + 2, store.diskWrites)
        assertEquals(now, store.read().clockFloor)
        assertEquals(now, store.effectiveNow(persist = true))
        assertEquals(baselineWrites + 2, store.diskWrites)
    }

}
