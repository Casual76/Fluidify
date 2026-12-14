// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The source archive that goes with every release carrying the runtime (S8.10,
 * runtime/tools/make_source_archive.py): whoever builds the runtime's C
 * programs from it must find every file they include. On 14/12 launch.c began
 * to include launch_crashpad.h, and the archive did not carry it (re-check of
 * 14/12, NEON-2).
 */
class SoloistSourceArchiveTest {

    private fun file(path: String) = File(path).takeIf { it.exists() } ?: File("soloist/$path")

    private val script by lazy { file("runtime/tools/make_source_archive.py").readText() }

    @Test
    fun `every C file of the runtime goes into the archive`() {
        val inTree = file("runtime/c").listFiles().orEmpty()
            .filter { it.isFile && it.extension in setOf("c", "h") }
            .map { it.name }.toSortedSet()
        val packed = Regex("""\("soloist/runtime/c/([^"]+)",\s*"fluidify/c/([^"]+)"\)""").findAll(script)
            .onEach { assertEquals("kept under its own name", it.groupValues[1], it.groupValues[2]) }
            .map { it.groupValues[1] }.toSortedSet()
        assertEquals(inTree, packed)
    }

    @Test
    fun `what a C file includes from the runtime is in the archive too`() {
        val packed = Regex(""""soloist/runtime/c/([^"]+)"""").findAll(script).map { it.groupValues[1] }.toSet()
        val include = Regex("""#include "([^"]+)"""")
        file("runtime/c").listFiles().orEmpty().filter { it.extension in setOf("c", "h") }.forEach { source ->
            include.findAll(source.readText()).forEach { assertTrue("${source.name} includes ${it.groupValues[1]}", it.groupValues[1] in packed) }
        }
    }

    @Test
    fun `the archive's checks and its READMEs name every C file`() {
        val names = file("runtime/c").listFiles().orEmpty().filter { it.extension in setOf("c", "h") }.map { it.name }
        // --verify-archive refuses an archive without one of them.
        val required = Regex("""REQUIRED\s*=\s*\(([^)]*)\)""", RegexOption.DOT_MATCHES_ALL).find(script)?.groupValues?.get(1).orEmpty()
        for (name in names) {
            assertTrue("$name not required by --verify-archive", "\"fluidify/c/$name\"" in required)
            for (readme in listOf("runtime/sources/README.md", "runtime/sources/LEGGIMI.md")) {
                assertTrue("$name not in $readme", name in file(readme).readText())
            }
        }
    }
}
