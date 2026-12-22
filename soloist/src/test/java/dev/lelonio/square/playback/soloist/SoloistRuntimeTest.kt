// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoloistRuntimeTest {

    private fun tempDir(): File = Files.createTempDirectory("soloist").toFile().apply { deleteOnExit() }

    @Test
    fun `the runtime has twelve libraries, all libsq`() {
        assertEquals(12, SoloistRuntime.LIBRARIES.size)
        assertTrue(SoloistRuntime.LIBRARIES.all { it.startsWith("libsq") && it.endsWith(".so") })
        assertEquals(12, SoloistRuntime.LIBRARIES.toSet().size)
    }

    @Test
    fun `missing libraries are named`() {
        val native = tempDir()
        SoloistRuntime.LIBRARIES.drop(1).forEach { File(native, it).writeText("x") }
        assertEquals(listOf("libsqld.so"), SoloistRuntime.missingLibraries(native))
        File(native, "libsqld.so").writeText("x")
        assertTrue(SoloistRuntime.missingLibraries(native).isEmpty())
    }

    @Test
    fun `links are made under glibc names and only again when the native dir moves`() {
        val home = tempDir()
        val made = mutableListOf<Pair<String, String>>()
        val link: (String, String) -> Unit = { target, name -> made += target to name; File(name).writeText(target) }
        SoloistRuntime.linkLibraries(File("/data/app/one/lib/arm64"), home, link)
        assertEquals(9, made.size)
        assertTrue(made.any { it.first.endsWith("libsqc.so") && it.second.endsWith("lib${File.separator}libc.so.6") })
        made.clear()
        SoloistRuntime.linkLibraries(File("/data/app/one/lib/arm64"), home, link)
        assertTrue("same install: nothing to do", made.isEmpty())
        SoloistRuntime.linkLibraries(File("/data/app/two/lib/arm64"), home, link)
        assertEquals(9, made.size)
    }

    @Test
    fun `command starts the launcher on Soloist and glibc's loader`() {
        val command = SoloistRuntime.command(File("/n"), File("/h"))
        assertEquals(File("/n/libsqlaunch.so").path, command[0])
        assertEquals(File("/h/soloist").path, command[1])
        assertEquals(File("/n/libsqld.so").path, command[2])
        assertEquals(listOf("--library-path", File("/h/lib").path, "@BIN"), command.drop(3))
    }

    @Test
    fun startupCleanupRecognizesLeftoverPairingButLeavesOtherProcessesAlone() {
        val proc = tempDir()
        val home = tempDir()
        val data = File(home, "data").path
        fun process(pid: Int, vararg args: String) {
            File(proc, "$pid").mkdirs()
            File(proc, "$pid/cmdline").writeText(args.joinToString("\u0000", postfix = "\u0000"))
        }
        process(1, "/app/libsqlaunch.so", "-D", data, "--pair")
        process(2, "/app/libsqld.so", "-D", data, "--pair")
        process(3, "/app/libsqlaunch.so", "-D", "$data-other", "--pair")
        process(4, "/app/unrelated", "-D", data, "--pair")
        val killed = mutableSetOf<Int>()
        val strays = SoloistStrays(proc, myPid = { 5 }, signalKill = { killed.add(it) })
        assertEquals(2, strays.killAll(home, waitMs = 0))
        assertEquals(setOf(1, 2), killed)
    }

    @Test
    fun `environment hands LD_AUDIT and LD_PRELOAD under the launcher's names`() {
        val env = SoloistRuntime.environment(File("/n"), File("/h"), File("/t"), File("/c/pcm"))
        assertEquals("glibc.pthread.rseq=0", env["GLIBC_TUNABLES"])
        assertEquals(File("/n/libsqaudit.so").path, env["SQ_LD_AUDIT"])
        assertEquals(File("/n/libsqguard.so").path, env["SQ_LD_PRELOAD"])
        assertFalse(env.containsKey("LD_PRELOAD"))
        assertEquals(File("/c/pcm").path, env["SQUARE_PCM_FIFO"])
        assertFalse(SoloistRuntime.environment(File("/n"), File("/h"), File("/t"), null).containsKey("SQUARE_PCM_FIFO"))
    }

    @Test
    fun `resolver lists the network's servers, without scope ids`() {
        assertEquals(
            "nameserver 192.168.1.1\nnameserver fe80::1\n",
            SoloistRuntime.resolverText(listOf("192.168.1.1", "fe80::1%wlan0", "192.168.1.1", " ")),
        )
        assertEquals("nameserver 1.1.1.1\nnameserver 1.0.0.1\n", SoloistRuntime.resolverText(emptyList()))
    }

    /** R-5 (21/12): glibc reads the file again when it is another one, and never finds half of it. */
    @Test
    fun `other name servers come as another file, and the same ones change nothing`() {
        val file = File(tempDir(), "r")
        fun inode() = Files.getAttribute(file.toPath(), "unix:ino")
        SoloistRuntime.replaceResolver(file, SoloistRuntime.resolverText(listOf("192.168.1.1")))
        val home = inode()
        SoloistRuntime.replaceResolver(file, SoloistRuntime.resolverText(listOf("192.168.1.1")))
        assertEquals(home, inode())
        SoloistRuntime.replaceResolver(file, SoloistRuntime.resolverText(listOf("10.0.0.1")))
        assertEquals("nameserver 10.0.0.1\n", file.readText())
        assertTrue(home != inode())
        assertEquals(listOf("r"), file.parentFile!!.list()!!.toList())
    }

    @Test
    fun `certificates become one bundle, rewritten only when the store changes`() {
        val store = tempDir()
        File(store, "b.0").writeText("junk\n-----BEGIN CERTIFICATE-----\nBBB\n-----END CERTIFICATE-----\ntrailer")
        File(store, "a.0").writeText("-----BEGIN CERTIFICATE-----\nAAA\n-----END CERTIFICATE-----\n")
        File(store, "bad.0").writeText("no pem here")
        val home = tempDir()
        SoloistRuntime.writeCertificates(home, listOf(File(home, "absent"), store))
        val pem = File(home, "ca.pem").readText()
        assertEquals(
            "-----BEGIN CERTIFICATE-----\nAAA\n-----END CERTIFICATE-----\n" +
                "-----BEGIN CERTIFICATE-----\nBBB\n-----END CERTIFICATE-----\n",
            pem,
        )
    }
}
