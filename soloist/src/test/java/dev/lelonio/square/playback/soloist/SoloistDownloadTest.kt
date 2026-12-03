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
        store.install(File(home, "b").apply { writeBytes(elf(4096)) }, "a".repeat(64), null)
        store.recordExpiry(5)
        assertEquals(5 * SoloistBuildStore.DAY_MS, store.read().current?.expiresAt)
    }

    @Test
    fun `the remote brake suspends Soloist or refuses some builds, and says nothing when absent`() {
        val blocked = "b".repeat(64)
        val policy = SoloistRemotePolicy.parse("""{"version":"2.1","soloist":{"suspended":false,"blockedSha256":["${blocked.uppercase()}","short"]}}""")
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
        store.recordExpiry(30)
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
}
