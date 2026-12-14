// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The page's log says Soloist's own words since 14/12 (it showed only fixed
 * labels, and «last error» was never written): with nothing that could tell
 * who the listener is. And the whole log lives only in a test build's file.
 */
class SoloistScrubTest {

    private fun clean(text: String) = SoloistScrub.clean(
        text,
        names = listOf("alice_99", null, "Alice.Rossi"),
        key = "sk-0123456789abcdef",
        home = "/data/user/0/dev.pampa.fluidify/files/soloist",
    )

    @Test
    fun `the account, e-mails, tokens, addresses and long numbers are taken out`() {
        val out = clean(
            "E [session] login failed for alice_99 (Alice.Rossi@example.com) token=AbC123xyz456 " +
                "from 192.168.1.44 mac 3c:22:fb:01:02:03 device 0123456789abcdef0123456789abcdef call 5551234567",
        )
        assertFalse(out, "alice" in out.lowercase())
        assertFalse(out, "example.com" in out)
        assertFalse(out, "AbC123xyz456" in out)
        assertFalse(out, "192.168.1.44" in out)
        assertFalse(out, "3c:22:fb" in out)
        assertFalse(out, "0123456789abcdef0123456789abcdef" in out)
        assertFalse(out, "5551234567" in out)
        assertTrue(out, "login failed for [account]" in out)
        assertTrue(out, "[ip]" in out && "[mac]" in out && "[id]" in out && "[n]" in out)
    }

    @Test
    fun `what tells how the control socket goes stays`() {
        assertEquals(
            "api: websocket server listening on 127.0.0.1:39716",
            clean("api: websocket server listening on 127.0.0.1:39716"),
        )
        assertEquals("ws: listening on [::1]:39716", clean("ws: listening on [::1]:39716"))
        // Times are not IPv6 addresses.
        assertEquals("retry at 14:21:17.123 in 2 s", clean("retry at 14:21:17.123 in 2 s"))
        assertEquals("Unable to initialize ZeroConf service", clean("Unable to initialize ZeroConf service"))
        assertEquals("guard control bind matched family=ipv4 len=16 epoll=moved", clean("guard control bind matched family=ipv4 len=16 epoll=moved"))
    }

    @Test
    fun `the key, the user in JSON and URLs, Spotify ids and the home are hidden`() {
        assertFalse(clean("args -k sk-0123456789abcdef -v").contains("sk-0123456789abcdef"))
        val json = clean("""Received addUser response: {"status":101,"userName":"bob","spotifyError":0}""")
        assertFalse(json, "bob" in json)
        assertTrue(json, "\"status\":101" in json)
        val url = clean("GET https://user:pw@api.spotify.com/v1/me?access_token=XYZ123abc&x=1 failed")
        assertEquals("GET https://api.spotify.com/v1/me?… failed", url)
        assertEquals("playing spotify:track:[id]", clean("playing spotify:track:4uLU6hMCjMI75M1A2tKUQC"))
        assertEquals("owner spotify:user:[account]", clean("owner spotify:user:someone"))
        assertEquals("cannot open ~/data/credentials.json", clean("cannot open /data/user/0/dev.pampa.fluidify/files/soloist/data/credentials.json"))
        assertEquals("Authorization: Bearer [hidden]", clean("Authorization: Bearer eyJhbGciOi"))
    }

    @Test
    fun `a long line is cut and words are not glued`() {
        val out = clean("E [x] " + "word ".repeat(100))
        assertTrue(out.length <= SoloistScrub.MAX)
        assertTrue(out.endsWith("…"))
        assertEquals("a b", clean("a \t\n b"))
    }

    @Test
    fun `the log reads the guard's and the pairing's lines, and keeps reading the old ones as one event`() {
        assertEquals(
            SoloistLogEvent.Guard("control bind matched family=ipv4 len=16 epoll=moved"),
            SoloistLog.read("SQGUARD control bind matched family=ipv4 len=16 epoll=moved").single(),
        )
        assertEquals(SoloistLogEvent.Guard("crashpad handler not started"), SoloistLog.read("SQLAUNCH crashpad handler not started").single())
        assertEquals(
            SoloistLogEvent.Note(SoloistLogEvent.Note.About.PAIRING, "Received addUser response: {\"status\":101}"),
            SoloistLog.read("12:00 I [zc] Received addUser response: {\"status\":101}").single(),
        )
        assertEquals(
            SoloistLogEvent.Note(SoloistLogEvent.Note.About.CONTROL, "api: websocket server stopped"),
            SoloistLog.read("I [api] api: websocket server stopped").single(),
        )
        // An error about the pairing is a problem, with its words.
        assertEquals(
            SoloistLogEvent.Problem(true, "Unable to initialize ZeroConf service"),
            SoloistLog.read("12:00 E [zc] Unable to initialize ZeroConf service").single(),
        )
        // The lines read before are still one event each.
        assertEquals(SoloistLogEvent.ZeroConf(43567, "/zc"), SoloistLog.read("I [zeroconf] Started ZeroConf service on port 43567 path /zc").single())
        assertEquals(SoloistLogEvent.WebSocket(39716), SoloistLog.read("I [api] api: websocket server listening on 127.0.0.1:39716").single())
        assertEquals(SoloistLogEvent.LaunchError("build rejected"), SoloistLog.read("SQLAUNCH build rejected").single())
        assertTrue(SoloistLog.read("I [core] nothing to see").isEmpty())
    }

    @Test
    fun `a detail said again in a row is one entry, the fixed labels stay as they were`() {
        var t = 0L
        val diagnostics = SoloistDiagnostics(now = { t++ })
        repeat(3) { diagnostics.add(SoloistDiagnostics.Event.LOG_PROBLEM, "Unable to initialize ZeroConf service") }
        diagnostics.add(SoloistDiagnostics.Event.SOCKET_CONNECTING)
        diagnostics.add(SoloistDiagnostics.Event.SOCKET_CONNECTING)
        diagnostics.add(SoloistDiagnostics.Event.LOG_PROBLEM, "Unable to initialize ZeroConf service")
        assertEquals(
            listOf(
                "process reported a problem: Unable to initialize ZeroConf service ×3",
                "control connection attempt",
                "control connection attempt",
                "process reported a problem: Unable to initialize ZeroConf service",
            ),
            diagnostics.entries().map { it.message },
        )
    }

    @Test
    fun `only a debuggable test build keeps the whole log, and it can be deleted`() {
        assertTrue(SoloistFullLog.allowed(debuggable = true, packageName = "dev.pampa.fluidify.e4"))
        assertFalse("release", SoloistFullLog.allowed(debuggable = false, packageName = "dev.pampa.fluidify"))
        assertFalse("dev: not debuggable, run-as cannot read it", SoloistFullLog.allowed(debuggable = false, packageName = "dev.pampa.fluidify.e4"))
        assertFalse(SoloistFullLog.allowed(debuggable = true, packageName = "dev.pampa.fluidify"))

        val home = Files.createTempDirectory("full").toFile().apply { deleteOnExit() }
        val log = SoloistFullLog(home, maxBytes = 64)
        log.mark("start playback")
        repeat(5) { log.line("line $it with some words") }
        log.close()
        assertTrue(log.file.isFile && log.previous.isFile)
        assertTrue(log.file.length() <= 64)
        log.delete()
        assertFalse(log.file.exists() || log.previous.exists())
    }

    @Test
    fun `the announcement's report never says the name`() {
        assertEquals("port 43210, name as asked", NsdReport.registered("Galaxy S25 · Soloist (Fluidify)", "Galaxy S25 · Soloist (Fluidify)", 43210))
        assertEquals("port 43210, name changed by Android", NsdReport.registered("Mario’s phone · Soloist", "Mario’s phone · Soloist (2)", 43210))
    }

    @Test
    fun `a control connection that is never taken gives up in time, and only one waits at once`() {
        val bounded = BoundedConnect(timeoutMs = 200)
        val release = java.util.concurrent.CountDownLatch(1)
        var abandoned = 0
        val started = System.nanoTime()
        val timeout = runCatching { bounded.run(connect = { release.await() }, abandon = { abandoned++ }) }.exceptionOrNull()
        assertTrue(timeout is java.net.SocketTimeoutException)
        assertTrue((System.nanoTime() - started) / 1_000_000 < 2_000)
        assertEquals(1, abandoned)
        // The first still waits: a second is refused at once, not left waiting too.
        val second = runCatching { bounded.run(connect = {}, abandon = {}) }.exceptionOrNull()
        assertTrue(second is java.io.IOException && second !is java.net.SocketTimeoutException)
        release.countDown()
        val until = System.currentTimeMillis() + 2_000
        var ok = false
        while (!ok && System.currentTimeMillis() < until) {
            ok = runCatching { bounded.run(connect = {}, abandon = {}) }.isSuccess
            if (!ok) Thread.sleep(10)
        }
        assertTrue("free again once the first ended", ok)
        val refused = runCatching { bounded.run(connect = { throw java.io.IOException("Connection refused") }, abandon = {}) }.exceptionOrNull()
        assertEquals("Connection refused", refused?.message)
    }
}
