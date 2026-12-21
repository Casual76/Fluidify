// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square

import dev.lelonio.square.data.AppLanguages
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * The words of the phone app and of `:soloist`: every language has every sentence, with the same
 * arguments, and no sentence is kept that nothing shows.
 *
 * `fluid_*` names are left out: they are the engine's own words, overridden here only in the
 * languages the engine does not write, so they have no English entry of ours.
 */
class AppStringsTest {
    /**
     * Sentences no production source names, and why they stay. A new entry needs a reason: a
     * sentence that is no longer shown is otherwise deleted, in every language.
     */
    private val unusedOnPurpose = mapOf(
        // Named only by tests: the debug harness shows the first two, the others are asserted absent.
        "airpods_call_permission" to "shown by the debug AirPods harness",
        "airpods_call_explanation" to "shown by the debug AirPods harness",
        "airpods_feature_forget_summary" to "tests assert it is not shown",
        "airpods_ui_pending" to "tests assert it is not shown",
        "airpods_ui_not_confirmed" to "tests assert it is not shown",
        "airpods_ui_apply" to "tests assert it is not shown",
        // Kept for the functional fixes of the 21/12 review (branch t3/fluidify-coerenza-21-12).
        "wf_root_queue_added" to "F-10: says that an album went into the queue",
        "wf_root_queue_failed" to "F-10: says that an album did not go into the queue",
        "airpods_audio_moved_other_device" to "kept for the AirPods fixes",
        "airpods_feature_companion_summary" to "explains a request that has no explanation yet",
        "airpods_feature_media_access_summary" to "explains a request that has no explanation yet",
        "airpods_feature_bluetooth_access_summary" to "explains a request that has no explanation yet",
        "airpods_host_disconnect" to "kept for the AirPods fixes",
    )

    private val root by lazy {
        val workingDir = File(checkNotNull(System.getProperty("user.dir"))).absoluteFile
        generateSequence(workingDir) { it.parentFile }
            .firstOrNull { it.resolve("settings.gradle.kts").isFile && it.resolve("app/build.gradle.kts").isFile }
            ?: error("Fluidify checkout not found from $workingDir")
    }

    private val modules = listOf("app", "soloist")

    private val languages = AppLanguages.map { it.first }.filterNot { it.isEmpty() || it == "en" }

    @Test
    fun `every sentence is written in every language`() {
        val problems = mutableListOf<String>()
        for (module in modules) {
            val english = read(module, "values")
            for (language in languages) {
                val translated = read(module, "values-$language")
                (english.keys - translated.keys).forEach { problems += "$module $language misses $it" }
                (translated.keys - english.keys).forEach { problems += "$module $language has no English for $it" }
            }
        }
        assertEquals(emptyList<String>(), problems.sorted())
    }

    @Test
    fun `every language takes the same arguments`() {
        val problems = mutableListOf<String>()
        for (module in modules) {
            val english = read(module, "values")
            for (language in languages) {
                for ((name, translated) in read(module, "values-$language")) {
                    val source = english[name] ?: continue
                    for ((quantity, text) in translated) {
                        val expected = arguments(source[quantity] ?: source.getValue("other"))
                        val found = arguments(text)
                        // A plural form may leave the number out ("one song").
                        val same = if (quantity == "" || quantity == "other") found == expected else expected.containsAll(found)
                        if (!same) problems += "$module $language $name $quantity: $found instead of $expected"
                    }
                }
            }
        }
        assertEquals(emptyList<String>(), problems.sorted())
    }

    @Test
    fun `no sentence is left that nothing shows`() {
        // Production sources only: a sentence that only a test names reaches nobody.
        val folders = modules + root.resolve("engine").listFiles().orEmpty()
            .filter { it.resolve("src/main").isDirectory }.map { "engine/${it.name}" }
        val used = folders.flatMap(::referencedNames).toSet()
        assertTrue("No references found: are the sources where this test looks?", used.size > 500)
        val unused = modules.flatMap { read(it, "values").keys }.filterNot { it in used || it in unusedOnPurpose }
        assertEquals(emptyList<String>(), unused.sorted())
    }

    /** Translatable sentences of one folder: name to quantity (empty for a plain string) to text. */
    private fun read(module: String, folder: String): Map<String, Map<String, String>> {
        val files = root.resolve("$module/src/main/res/$folder").listFiles { file -> file.extension == "xml" }
        assertTrue("No $folder in $module", !files.isNullOrEmpty())
        val factory = DocumentBuilderFactory.newInstance()
        return buildMap {
            for (file in files!!) {
                for (resource in factory.newDocumentBuilder().parse(file).documentElement.elements()) {
                    val name = resource.getAttribute("name")
                    if (resource.tagName !in setOf("string", "plurals")) continue
                    if (name.startsWith("fluid_") || resource.getAttribute("translatable") == "false") continue
                    put(
                        name,
                        if (resource.tagName == "string") mapOf("" to resource.textContent)
                        else resource.elements().associate { it.getAttribute("quantity") to it.textContent },
                    )
                }
            }
        }
    }

    private fun referencedNames(module: String): List<String> {
        val sources = root.resolve("$module/src").listFiles().orEmpty()
            .filterNot { it.name.startsWith("test") || it.name.startsWith("androidTest") }
            .flatMap { set -> set.walkTopDown().filter { it.extension in setOf("kt", "java", "xml") } }
        val build = listOf(root.resolve("$module/build.gradle.kts")).filter { it.isFile }
        return (sources + build).flatMap { file ->
            REFERENCE.findAll(file.readText()).map { it.groupValues[1].ifEmpty { it.groupValues[2] } }.toList()
        }
    }

    /** Arguments in the order they are taken; positional ones may move inside the sentence. */
    private fun arguments(text: String): List<String> =
        ARGUMENT.findAll(text).map { it.value }.filterNot { it == "%%" }.toList().sorted()

    private fun Element.elements(): List<Element> =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }

    private companion object {
        val REFERENCE = Regex("""R\s*\.\s*(?:string|plurals)\s*\.\s*(\w+)|@(?:string|plurals)/(\w+)""")
        val ARGUMENT = Regex("""%%|%(?:\d+\$)?[sd]""")
    }
}
