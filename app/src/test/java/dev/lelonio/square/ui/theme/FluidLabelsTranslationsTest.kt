// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.theme

import dev.lelonio.square.data.AppLanguages
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class FluidLabelsTranslationsTest {
    @Test
    fun `engine labels have complete translations with matching formats`() = checkEngineFile("fluid_labels.xml")

    /** Engine R38 (FY-62): the confirmation's whole-screen layer has a name TalkBack reads. */
    @Test
    fun `the confirmation's dismiss label has complete translations`() = checkEngineFile("fluid_confirmation.xml")

    /** Engine R39 (FY-76, FY-79): what TalkBack says on a loading button and on a message's icon, and the link no app opens. */
    @Test
    fun `loading buttons, message tones and unopened links have complete translations`() {
        for (file in listOf("fluid_controls.xml", "fluid_tones.xml", "fluid_safe_uri.xml")) checkEngineFile(file)
    }

    @Test
    fun `component words and Soloist are present in every app language`() {
        val locales = AppLanguages.map { it.first }.filterNot { it.isEmpty() || it == "en" }
        for (file in listOf("strings_engine_components.xml", "strings_soloist_ui.xml")) {
            val english = readResources(root.resolve("app/src/main/res/values/$file"))
            if (file == "strings_soloist_ui.xml") {
                assertTrue(english.keys.containsAll(listOf("soloist_lossless_hint", "soloist_effects_off")))
            }
            checkTranslations(file, english, locales)
        }
    }

    private val root by lazy {
        val workingDir = File(checkNotNull(System.getProperty("user.dir"))).absoluteFile
        generateSequence(workingDir) { it.parentFile }
            .firstOrNull { it.resolve("settings.gradle.kts").isFile && it.resolve("app/build.gradle.kts").isFile }
            ?: error("Fluidify checkout not found from $workingDir")
    }

    private fun checkEngineFile(name: String) {
        val engineFile = root.resolve("engine/engine-ui/src/main/res/values/$name")
        checkTranslations(name, readResources(engineFile), listOf("pt", "fr", "de", "es", "tr", "hi"))
    }

    private fun checkTranslations(name: String, defaults: Map<String, Element>, locales: List<String>) {
        for (locale in locales) {
            val translations = readResources(root.resolve("app/src/main/res/values-$locale/$name"))
            assertEquals("$locale missing keys", emptySet<String>(), defaults.keys - translations.keys)
            assertEquals("$locale extra keys", emptySet<String>(), translations.keys - defaults.keys)

            for ((key, default) in defaults) {
                val context = "$locale/$key"
                val translation = translations.getValue(key)
                assertEquals("$context resource type", default.tagName, translation.tagName)
                if (default.tagName == "string") {
                    assertTrue("values/$key is blank", default.textContent.isNotBlank())
                    checkFormat(context, default.textContent, translation.textContent)
                } else {
                    val defaultForms = pluralForms(default, "values/$key")
                    val translatedForms = pluralForms(translation, context)
                    // The modern CLDR cardinal rules also select `many` for exact millions.
                    val quantities = if (name != "strings_soloist_ui.xml" && locale in setOf("it", "pt", "fr", "es")) {
                        setOf("one", "many", "other")
                    } else {
                        setOf("one", "other")
                    }
                    assertEquals("$context plural quantities", quantities, translatedForms.keys)
                    for ((quantity, text) in translatedForms) {
                        val defaultText = defaultForms[quantity] ?: defaultForms.getValue("other")
                        checkFormat("$context/$quantity", defaultText, text)
                    }
                }
            }
        }
    }

    private fun readResources(file: File): Map<String, Element> {
        assertTrue("Missing resource file $file", file.isFile)
        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        val root = factory.newDocumentBuilder().parse(file).documentElement
        assertEquals(file.path, "resources", root.tagName)
        val entries = root.elements()
        assertTrue("No resources in $file", entries.isNotEmpty())
        val byName = entries.associateBy {
            assertTrue("Unexpected resource type in $file: ${it.tagName}", it.tagName in setOf("string", "plurals"))
            it.getAttribute("name").also { name ->
                assertTrue("Unnamed resource in $file", name.isNotBlank())
            }
        }
        assertEquals("Duplicate resource names in $file", entries.size, byName.size)
        return byName
    }

    private fun pluralForms(resource: Element, context: String): Map<String, String> {
        val items = resource.elements()
        val forms = items.associate {
            assertEquals("$context plural child", "item", it.tagName)
            it.getAttribute("quantity") to it.textContent
        }
        assertEquals("$context duplicate plural quantities", items.size, forms.size)
        assertTrue("$context requires an other form", "other" in forms)
        return forms
    }

    private fun Element.elements(): List<Element> =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }

    private fun checkFormat(context: String, expected: String, translated: String) {
        assertTrue("$context is blank", translated.isNotBlank())
        assertEquals("$context format arguments", formatTokens(context, expected), formatTokens(context, translated))
    }

    private fun formatTokens(context: String, text: String): List<String> {
        val tokens = Regex("""%%|%(?:[1-9][0-9]*\$)?[sd]|%""").findAll(text).map { it.value }.toList()
        assertTrue("$context has an unsupported percent sequence: $text", "%" !in tokens)
        // Keep implicit arguments in order. Positional arguments and literal percents can move.
        val (implicit, movable) = tokens.partition { it == "%s" || it == "%d" }
        return implicit + movable.sorted()
    }
}
