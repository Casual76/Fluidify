package dev.lelonio.square.ui.settings

import android.app.Application
import android.content.res.Configuration
import dev.antigravity.fluidengine.ui.fluid.FluidAppearanceStrings
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SettingsThemeStringsTest {
    @Test fun allThemeRowsFollowTheAppsLocale() {
        val labels = mapOf(
            "en" to listOf("System", "Light", "Dark", "Pure black"),
            "it" to listOf("Sistema", "Chiaro", "Scuro", "Nero assoluto"),
            "pt-BR" to listOf("Sistema", "Claro", "Escuro", "Preto puro"),
            "fr" to listOf("Système", "Clair", "Sombre", "Noir absolu"),
            "de" to listOf("System", "Hell", "Dunkel", "Reines Schwarz"),
            "es" to listOf("Sistema", "Claro", "Oscuro", "Negro puro"),
            "tr" to listOf("Sistem", "Açık", "Koyu", "Saf siyah"),
            "hi" to listOf("सिस्टम", "हल्का", "गहरा", "शुद्ध काला"),
        )
        val app = RuntimeEnvironment.getApplication()
        val systemDetails = mutableSetOf<String>()
        val oledDetails = mutableSetOf<String>()
        for ((language, expected) in labels) {
            val config = Configuration(app.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(language))
            }
            val resources = app.createConfigurationContext(config).resources
            val strings = FluidAppearanceStrings.fromResources(resources)
            assertEquals(
                language,
                expected,
                listOf(strings.themeSystem, strings.themeLight, strings.themeDark, strings.pureBlack),
            )
            assertTrue(language, strings.themeSystemDetail.isNotBlank())
            assertTrue(language, strings.pureBlackDetail.contains("OLED"))
            systemDetails += strings.themeSystemDetail
            oledDetails += strings.pureBlackDetail
        }
        assertEquals(labels.size, systemDetails.size)
        assertEquals(labels.size, oledDetails.size)
    }
}
