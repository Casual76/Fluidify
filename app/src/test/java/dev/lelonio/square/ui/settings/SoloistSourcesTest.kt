// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.settings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S8: the About page tells where the source of the glibc and GCC libraries can be
 * had, in one of two texts, with an address that is still a placeholder. Plain
 * JVM: the resources and the source are read as files.
 */
class SoloistSourcesTest {

    /** `app/` whichever directory Gradle runs the tests from. */
    private fun appDir(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            if (File(dir, "src/main/res/values/strings_soloist_ui.xml").isFile) return dir
            if (File(dir, "app/src/main/res/values/strings_soloist_ui.xml").isFile) return File(dir, "app")
            dir = dir.parentFile
        }
        error("app/src/main/res not found from ${System.getProperty("user.dir")}")
    }

    private val languages = listOf("values", "values-it", "values-de", "values-es", "values-fr", "values-hi", "values-pt", "values-tr")
    private val keys = listOf(
        "soloist_licences_sources_title",
        "soloist_licences_sources_attachment",
        "soloist_licences_sources_offer",
        "soloist_licences_glibc",
        "soloist_licences_gcc",
    )

    private fun stringOf(language: String, key: String): String? {
        val file = File(appDir(), "src/main/res/$language/strings_soloist_ui.xml")
        val match = Regex("""<string name="$key">(.*?)</string>""", RegexOption.DOT_MATCHES_ALL).find(file.readText())
        return match?.groupValues?.get(1)
    }

    @Test
    fun `each text is in all eight languages`() {
        for (language in languages) for (key in keys) {
            val text = stringOf(language, key)
            assertTrue("$language is missing $key", !text.isNullOrBlank())
        }
    }

    @Test
    fun `both variants give the address in every language, and only the address`() {
        for (language in languages) {
            for (key in listOf("soloist_licences_sources_attachment", "soloist_licences_sources_offer")) {
                val text = stringOf(language, key)!!
                val marker = "%1\$s"
                assertEquals("$language $key must have exactly one $marker", 1, text.split(marker).size - 1)
                assertFalse("$language $key has another format marker", text.replace(marker, "").contains("%"))
            }
        }
    }

    @Test
    fun `the two variants are different texts and the attachment is the default`() {
        assertEquals(SoloistSources.Variant.ATTACHMENT, SoloistSources.variant)
        assertNotEquals(SoloistSources.Variant.ATTACHMENT.text, SoloistSources.Variant.OFFER.text)
        for (language in languages) {
            assertNotEquals(
                stringOf(language, "soloist_licences_sources_attachment"),
                stringOf(language, "soloist_licences_sources_offer"),
            )
        }
    }

    @Test
    fun `the written offer says three years in the languages that spell it out`() {
        val years = mapOf(
            "values" to "three years", "values-it" to "tre anni", "values-de" to "drei Jahre", "values-es" to "tres años",
            "values-fr" to "trois ans", "values-pt" to "três anos", "values-tr" to "üç yıl", "values-hi" to "तीन साल",
        )
        for ((language, words) in years) {
            assertTrue("$language: ${stringOf(language, "soloist_licences_sources_offer")}", stringOf(language, "soloist_licences_sources_offer")!!.contains(words))
        }
    }

    @Test
    fun `a placeholder is not a link, and the release gate looks at the same line`() {
        val source = File(appDir(), "src/main/java/dev/lelonio/square/ui/settings/SoloistSources.kt").readText()
        // The same pattern as :app:checkSoloistSourcesAddress in app/build.gradle.kts.
        val gate = Regex("""const val ADDRESS\s*=\s*"\[SEGNAPOSTO""")
        assertEquals("isPlaceholder and the gate must agree", SoloistSources.isPlaceholder, gate.containsMatchIn(source))
        if (SoloistSources.isPlaceholder) {
            assertNull(SoloistSources.link)
        } else {
            assertTrue(SoloistSources.ADDRESS, SoloistSources.link == null || SoloistSources.ADDRESS.startsWith("https://"))
        }
    }
}
