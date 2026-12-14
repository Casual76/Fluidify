// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test

/**
 * libsqguard (runtime/c/guard.c) for real, against the kernel: built with the
 * machine's C compiler and preloaded into src/test/c/guard_harness.c, which
 * opens the private listener and the listen filter as libsqlaunch does, then
 * serves a connection as Boost.Asio serves Soloist's WebSocket (the socket in
 * an epoll set before its bind). The guard of S8 failed exactly here on the
 * S25 on 14/12: the connection waited, and epoll never woke.
 *
 * Linux only (Windows, the PC's build, skips it): what it checks is Linux's
 * epoll, Unix sockets and seccomp, the same on the VM as on the phone.
 */
class SoloistGuardNativeTest {

    companion object {
        private var dir: File? = null
        private var harness: File? = null
        private var guard: File? = null

        private fun compiler(): String? = listOf("cc", "gcc", "clang").firstOrNull { name ->
            runCatching {
                val process = ProcessBuilder(name, "--version").redirectErrorStream(true).start()
                process.inputStream.readBytes()
                process.waitFor(30, TimeUnit.SECONDS) && process.exitValue() == 0
            }.getOrDefault(false)
        }

        private fun build(vararg command: String) {
            val process = ProcessBuilder(*command).redirectErrorStream(true).start()
            val log = process.inputStream.bufferedReader().readText()
            check(process.waitFor(120, TimeUnit.SECONDS) && process.exitValue() == 0) { "${command.toList()} failed:\n$log" }
        }

        @BeforeClass
        @JvmStatic
        fun buildOnce() {
            val linux = System.getProperty("os.name").orEmpty().lowercase().contains("linux")
            val arch = System.getProperty("os.arch").orEmpty().lowercase()
            if (!linux || arch !in setOf("amd64", "x86_64", "aarch64")) return
            val cc = compiler() ?: return
            val source = File("runtime/c/guard.c").takeIf { it.isFile } ?: File("soloist/runtime/c/guard.c")
            val test = File("src/test/c/guard_harness.c").takeIf { it.isFile } ?: File("soloist/src/test/c/guard_harness.c")
            if (!source.isFile || !test.isFile) return
            val out = Files.createTempDirectory("sqguard").toFile().apply { deleteOnExit() }
            val so = File(out, "libsqguard-host.so")
            val bin = File(out, "guard_harness")
            build(cc, "-shared", "-fPIC", "-O2", "-fno-builtin", "-o", so.path, source.path, "-ldl")
            build(cc, "-O2", "-o", bin.path, test.path)
            dir = out
            guard = so
            harness = bin
        }
    }

    private data class Run(val code: Int, val output: String)

    private fun run(case: String): Run {
        assumeTrue("needs Linux and a C compiler", harness != null)
        val work = File(requireNotNull(dir), case).apply { mkdirs() }
        val process = ProcessBuilder(requireNotNull(harness).path, "launch", case, requireNotNull(guard).path)
            .directory(work)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue("$case did not finish:\n$output", process.waitFor(30, TimeUnit.SECONDS))
        return Run(process.exitValue(), output)
    }

    private fun assertOk(case: String): String {
        val run = run(case)
        assertEquals("$case:\n${run.output}", 0, run.code)
        assertTrue(run.output, run.output.lines().any { it.startsWith("OK $case") })
        return run.output
    }

    @Test
    fun `the WebSocket opened as Asio opens it is woken by epoll and served on the private socket`() {
        val out = assertOk("v4")
        assertTrue(out, "SQGUARD control bind matched family=ipv4 len=16 epoll=moved" in out)
        assertTrue(out, "SQGUARD control connection accepted" in out)
        // The TCP option a server sets on its connection is taken, not refused.
        assertTrue(out, "SQGUARD control option level=6" in out)
    }

    @Test
    fun `the marker is recognised as IPv6 and with a sockaddr_storage length`() {
        assertTrue(assertOk("v4storage").contains("family=ipv4 len=128 epoll=moved"))
        assertTrue(assertOk("v6mapped").contains("family=ipv6 len=28 epoll=moved"))
        assertTrue(assertOk("v6loopback").contains("family=ipv6 len=28 epoll=moved"))
    }

    @Test
    fun `a WebSocket server started again in the same process gets the socket again`() {
        val out = assertOk("restart")
        assertEquals(out, 2, out.lines().count { "control bind matched" in it && "epoll=moved" in it })
    }

    @Test
    fun `nothing else may listen, and the log says what was refused`() {
        val out = assertOk("unmatched")
        if ("no seccomp here" !in out) {
            assertTrue(out, "SQGUARD bind unmatched family=2 len=16 port=39716 where=loopback" in out)
            assertTrue(out, "SQGUARD listen refused family=2 port=39716 where=loopback" in out)
        }
    }

    @Test
    fun `crashpad's handler is never spawned and children get no loader variables`() {
        val out = assertOk("v4")
        assertTrue(out, "SQGUARD crashpad blocked" in out)
        assertTrue(out, "SQGUARD self run blocked" in out)
        assertFalse(out, "loader variables left" in out)
    }

    @Test
    fun `the guard's lines carry no address but the loopback marker`() {
        val out = assertOk("v4") + assertOk("unmatched")
        val guardLines = out.lines().filter { it.startsWith("SQGUARD") }
        assertTrue(guardLines.isNotEmpty())
        val ip = Regex("""\b\d{1,3}(\.\d{1,3}){3}\b""")
        guardLines.forEach { assertFalse(it, ip.containsMatchIn(it)) }
    }
}
