// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import java.io.File
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.ServerSocket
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
 * epoll, Unix sockets and seccomp, the same on the VM as on the phone. A case
 * that needs seccomp is skipped, and said skipped, where the kernel has none.
 *
 * The app only ever *names* the marker's port, and nothing listens on it. Here
 * two cases bind it for real, and any program of the machine may have it (an
 * emulator had, on 23/12, and three tests fell): then both sides are built from
 * copies that name a free one.
 */
class SoloistGuardNativeTest {

    companion object {
        private var dir: File? = null
        private var harness: File? = null
        private var guard: File? = null

        /** The marker's port in what was built: the app's own, unless somebody has it. */
        private var port = SoloistArgs.CONTROL_PORT

        private fun isFree(port: Int) = runCatching {
            DatagramSocket(null).use { it.reuseAddress = false; it.bind(InetSocketAddress(port)) }
            ServerSocket().use { it.reuseAddress = false; it.bind(InetSocketAddress(port)) }
        }.isSuccess

        /** The two sources as they are, or with [port] in the place of the app's. */
        private fun sources(module: File, out: File): List<File> {
            val names = listOf("runtime/c/guard.c", "src/test/c/guard_harness.c")
            if (port == SoloistArgs.CONTROL_PORT) return names.map { File(module, it) }
            for (folder in listOf("runtime/c", "src/test/c")) File(module, folder).copyRecursively(File(out, folder))
            return names.map { name ->
                File(out, name).apply {
                    val text = readText()
                    val define = Regex("""(#define \w*PORT) ${SoloistArgs.CONTROL_PORT}\b""")
                    check(define.findAll(text).count() == 1) { "$name does not name the app's port" }
                    writeText(text.replace("${SoloistArgs.CONTROL_PORT}", "$port"))
                }
            }
        }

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
            val module = listOf(File("."), File("soloist")).firstOrNull {
                File(it, "runtime/c/guard.c").isFile && File(it, "src/test/c/guard_harness.c").isFile
            } ?: return
            val out = Files.createTempDirectory("sqguard").toFile().apply { deleteOnExit() }
            // Below the ports the system hands out by itself, where another program could take it meanwhile.
            port = (listOf(SoloistArgs.CONTROL_PORT) + (21_000..21_999)).first(::isFree)
            val (source, test) = sources(module, out)
            val so = File(out, "libsqguard-host.so")
            val bin = File(out, "guard_harness")
            build(cc, "-shared", "-fPIC", "-O2", "-fno-builtin", "-o", so.path, source.path, "-ldl")
            // -rdynamic: the harness's own dlsym() is the one the guard binds to, and counts its calls.
            build(cc, "-O2", "-pthread", "-rdynamic", "-o", bin.path, test.path, "-ldl")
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
        assertTrue(out, "SQGUARD control option level=6 opt=1 taken as set" in out)
    }

    @Test
    fun `the marker is recognised as IPv6 and with a sockaddr_storage length, and named back as it was bound`() {
        assertTrue(assertOk("v4storage").contains("family=ipv4 len=128 epoll=moved"))
        // The harness checks getsockname, accept and getpeername say IPv6 (::1, ::ffff:127.0.0.1), not IPv4.
        assertTrue(assertOk("v6mapped").contains("family=ipv6 len=28 epoll=moved"))
        assertTrue(assertOk("v6loopback").contains("family=ipv6 len=28 epoll=moved"))
    }

    @Test
    fun `a WebSocket server started again in the same process gets the socket again`() {
        val out = assertOk("restart")
        assertEquals(out, 2, out.lines().count { "control bind matched" in it && "epoll=moved" in it })
    }

    @Test
    fun `a forked child closing its copies leaves the server in the parent's epoll set, and may not take the marker`() {
        val out = assertOk("fork")
        assertTrue(out, "SQGUARD bind matched in a child: refused" in out)
    }

    @Test
    fun `errno stays as the call the guard stands for leaves it`() {
        // Set before each call to a value no call sets (not 0), still there after.
        assertOk("errno")
    }

    @Test
    fun `children forked among threads inside the guard neither hang nor touch the parent's epoll set`() {
        assertOk("forkthreads")
    }

    @Test
    fun `the guard never asks the loader once it has started`() {
        // Every case fails with «the guard asked the loader N times» if a call resolves its symbol late:
        // in a child forked from a process with threads, dlsym() may wait for a lock held for ever.
        for (case in listOf("v4", "restart", "fork", "errno", "dgram", "short", "spawns", "forkthreads")) {
            assertFalse(case, "asked the loader" in assertOk(case))
        }
    }

    @Test
    fun `a datagram socket on the marker's address is bound for real, the WebSocket still served`() {
        val out = assertOk("dgram")
        assertTrue(out, "SQGUARD bind unmatched family=2 len=16 port=$port where=loopback type=2" in out)
    }

    @Test
    fun `an address shorter than its family's is read no further than its length`() {
        val out = assertOk("short")
        assertTrue(out, "SQGUARD bind unmatched family=2 len=4 port=$port where=short" in out)
        assertTrue(out, "SQGUARD bind unmatched family=10 len=4 port=$port where=short" in out)
    }

    @Test
    fun `nothing else may listen, and the log says what was refused`() {
        val out = assertOk("unmatched")
        assumeTrue("needs seccomp, which this kernel does not give", "no seccomp here" !in out)
        assertTrue(out, "SQGUARD bind unmatched family=2 len=16 port=$port where=loopback" in out)
        assertTrue(out, "SQGUARD listen refused family=2 port=$port where=loopback" in out)
        // ::1 on another port is the loopback too.
        if ("no IPv6 loopback here" !in out) {
            assertTrue(out, Regex("""SQGUARD listen refused family=10 port=\d+ where=loopback""").containsMatchIn(out))
        }
    }

    @Test
    fun `the v4 case refuses any other listener where seccomp is there`() {
        val out = assertOk("v4")
        assumeTrue("needs seccomp, which this kernel does not give", "NOTE seccomp unavailable" !in out)
        assertTrue(out, Regex("""SQGUARD listen refused family=2 port=\d+ where=any type=1""").containsMatchIn(out))
    }

    @Test
    fun `crashpad's handler is never started, by a spawn or by any exec, and says it was crashpad`() {
        val out = assertOk("spawns")
        // posix_spawn twice, posix_spawnp, the launcher's path, then execv, execve (the flag third),
        // execvp, execvpe, execl, execlp, execle, fexecve and execveat in forked children.
        assertEquals(out, 12, out.lines().count { it == "SQGUARD crashpad blocked" })
        // /proc/self/exe and libsqlaunch.so with no flag: by a spawn, by the launcher's path, by its bare
        // name (posix_spawnp, execvp), by execv and by execveat.
        assertEquals(out, 6, out.lines().count { it == "SQGUARD self run blocked" })
    }

    @Test
    fun `children get no loader variables`() {
        val out = assertOk("v4")
        assertFalse(out, "loader variables left" in out)
    }

    @Test
    fun `the launcher ends as Crashpad's handler with the flag anywhere, and not on its own run`() {
        assertOk("launcher")
        val launch = (File("runtime/c/launch.c").takeIf { it.isFile } ?: File("soloist/runtime/c/launch.c")).readText()
        // A failure, not a success: the rule's call ends with exit code 1.
        assertTrue(Regex("""launched_as_crashpad\(argc, argv\)\) \{\s*fprintf\(stderr, "SQLAUNCH crashpad handler not started\\n"\);\s*return 1;""").containsMatchIn(launch))
    }

    @Test
    fun `the guard's lines carry no address but the loopback marker`() {
        val out = listOf("v4", "unmatched", "dgram", "short", "fork", "spawns", "forkthreads").joinToString("") { assertOk(it) }
        val guardLines = out.lines().filter { it.startsWith("SQGUARD") }
        assertTrue(guardLines.isNotEmpty())
        val ip = Regex("""\b\d{1,3}(\.\d{1,3}){3}\b""")
        guardLines.forEach { assertFalse(it, ip.containsMatchIn(it)) }
    }
}
