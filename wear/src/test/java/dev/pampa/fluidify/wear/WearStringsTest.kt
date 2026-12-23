// SPDX-License-Identifier: GPL-3.0-or-later
package dev.pampa.fluidify.wear

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** The watch's words: the same checks as the phone's `AppStringsTest`, with no exceptions. */
class WearStringsTest {
    private val languages = listOf("it", "de", "es", "fr", "hi", "pt", "tr")

    private val module by lazy {
        val workingDir = File(checkNotNull(System.getProperty("user.dir"))).absoluteFile
        val root = generateSequence(workingDir) { it.parentFile }
            .firstOrNull { it.resolve("settings.gradle.kts").isFile && it.resolve("wear/build.gradle.kts").isFile }
            ?: error("Fluidify checkout not found from $workingDir")
        root.resolve("wear")
    }

    @Test
    fun `every language has every sentence, with the same arguments`() {
        val english = read("values")
        val problems = mutableListOf<String>()
        for (language in languages) {
            val translated = read("values-$language")
            (english.keys - translated.keys).forEach { problems += "$language misses $it" }
            (translated.keys - english.keys).forEach { problems += "$language has no English for $it" }
            for ((name, forms) in translated) {
                val source = english[name] ?: continue
                for ((quantity, text) in forms) {
                    val expected = arguments(source[quantity] ?: source.getValue("other"))
                    val found = arguments(text)
                    // A plural form may leave the number out ("one song").
                    val same = if (quantity == "" || quantity == "other") found == expected else expected.containsAll(found)
                    if (!same) problems += "$language $name $quantity: $found instead of $expected"
                }
            }
        }
        assertEquals(emptyList<String>(), problems.sorted())
    }

    @Test
    fun `every plural has the one and the other form`() {
        val problems = (listOf("values") + languages.map { "values-$it" }).flatMap { folder ->
            read(folder).filter { (_, forms) -> "" !in forms && !forms.keys.containsAll(listOf("one", "other")) }
                .keys.map { "$folder $it" }
        }
        assertEquals(emptyList<String>(), problems.sorted())
    }

    /** A lone `%` in a sentence that takes arguments closes the app when the sentence is shown. */
    @Test
    fun `a percent sign beside arguments is written twice`() {
        val problems = (listOf("values") + languages.map { "values-$it" }).flatMap { folder ->
            read(folder).filter { (_, forms) ->
                forms.values.any { arguments(it).isNotEmpty() && '%' in ARGUMENT.replace(it, "") }
            }.keys.map { "$folder $it" }
        }
        assertEquals(emptyList<String>(), problems.sorted())
    }

    @Test
    fun `no sentence is left that nothing shows`() {
        val sources = module.resolve("src").listFiles().orEmpty()
            .filterNot { it.name.startsWith("test") || it.name.startsWith("androidTest") }
            .flatMap { set -> set.walkTopDown().filter { it.extension in setOf("kt", "java", "xml") } }
        val used = (sources + module.resolve("build.gradle.kts")).flatMap { file ->
            REFERENCE.findAll(file.readText()).map { it.groupValues[1].ifEmpty { it.groupValues[2] } }.toList()
        }.toSet()
        assertTrue("No references found: are the sources where this test looks?", used.size > 100)
        assertEquals(emptyList<String>(), read("values").keys.filterNot { it in used }.sorted())
    }

    /** The wait for a song is one thing on the two screens: said in the same words. */
    @Test
    fun `the wait for a song is said as on the phone`() {
        val names = listOf("rete_in_attesa", "rete_brano_riprovo", "rete_non_tornata", "rete_brano_non_caricato", "rete_brani_non_disponibili")
        for (folder in listOf("values") + languages.map { "values-$it" }) {
            val phone = read(folder, module.resolveSibling("app"))
            val watch = read(folder)
            for (name in names) assertEquals("$folder $name", phone.getValue(name), watch.getValue(name))
        }
    }

    /** Translatable sentences of one folder: name to quantity (empty for a plain string) to text. */
    private fun read(folder: String, of: File = module): Map<String, Map<String, String>> {
        val files = of.resolve("src/main/res/$folder").listFiles { file -> file.extension == "xml" }
        assertTrue("No $folder", !files.isNullOrEmpty())
        val factory = DocumentBuilderFactory.newInstance()
        return buildMap {
            for (file in files!!) {
                for (resource in factory.newDocumentBuilder().parse(file).documentElement.elements()) {
                    val name = resource.getAttribute("name")
                    if (resource.tagName !in setOf("string", "plurals")) continue
                    // `fluid_*`: the engine's own words, translated here with no English of ours.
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

    private fun arguments(text: String): List<String> =
        ARGUMENT.findAll(text).map { it.value }.filterNot { it == "%%" }.toList().sorted()

    private fun Element.elements(): List<Element> =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }

    private companion object {
        val REFERENCE = Regex("""R\s*\.\s*(?:string|plurals)\s*\.\s*(\w+)|@(?:string|plurals)/(\w+)""")
        val ARGUMENT = Regex("""%%|%(?:\d+\$)?[sd]""")
    }
}
