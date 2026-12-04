// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.fluidengine.foundation.EngineConfig
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentRequirement
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentStatus
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabStore
import dev.antigravity.fluidengine.ui.fluid.lab.FluidLabLabels
import dev.lelonio.square.playback.soloist.SoloistChoice
import dev.lelonio.square.playback.soloist.SoloistRemoteFlag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * Soloist in the engine's Lab (F8.92): declared as Alessio wants it, with its words in the app's
 * languages (F8.98, the app's resources), a link to its own page when on (F8.99), offered only
 * where it can run (4/12), and read by :soloist as the Lab says.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = Application::class)
class FluidifyExperimentsTest {

    private val app: Context get() = ApplicationProvider.getApplicationContext()

    private fun inLanguage(tag: String): Context {
        val configuration = Configuration(app.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(tag))
        return app.createConfigurationContext(configuration)
    }

    private fun soloist(runtime: Boolean = true, arm64: Boolean = true) = FluidifyExperiments.soloist(
        runtimePresent = { runtime },
        arm64 = FluidExperimentRequirement.arm64(R.string.soloist_lab_requirement_arm64) {
            if (arm64) listOf("arm64-v8a", "armeabi-v7a") else listOf("armeabi-v7a")
        },
    )

    private fun lab(store: FluidLabStore = FluidLabStore.inMemory(), runtime: Boolean = true, arm64: Boolean = true) =
        FluidLab(listOf(soloist(runtime, arm64)), store)

    private fun FluidLab.choice() = FluidifyExperiments.soloistChoice(state.value)

    @Test
    fun `off by default, confirmed before switching on, with its own page and an honest warning`() {
        val experiment = soloist()
        assertEquals("soloist", experiment.key)
        assertFalse(experiment.defaultEnabled)
        assertTrue(experiment.confirmBeforeEnabling)
        // F8.99 (FY-30): switched on, its row links to the Soloist page.
        assertTrue(experiment.hasSettings)
        assertEquals(listOf("arm64", "soloist-runtime"), experiment.requirements.map { it.key })
        // The remote off switch :soloist reads in the daily renewal is the Lab's own.
        assertEquals(SoloistRemoteFlag.OFF, experiment.offFlag.key)
        assertEquals(SoloistChoice(), lab().choice())
    }

    @Test
    fun `its words are the app's resources, in the app's languages`() {
        val experiment = soloist()
        assertEquals(R.string.soloist_lab_title, experiment.titleRes)
        assertEquals(R.string.soloist_lab_summary, experiment.summaryRes)
        assertEquals(R.string.soloist_lab_warning, experiment.warningRes)

        val english = inLanguage("en")
        assertEquals("Soloist", experiment.title(english))
        assertTrue(experiment.summary(english).contains("lossless"))
        assertTrue(experiment.warning(english)!!.contains("Spotify does not plan for"))
        assertEquals("Not included in this version of Fluidify", experiment.requirements[1].reason(english))

        val italian = inLanguage("it")
        assertTrue(experiment.summary(italian).contains("lossless"))
        assertTrue(experiment.warning(italian)!!.contains("Spotify non prevede"))
        assertEquals("Non incluso in questa versione di Fluidify", experiment.requirements[1].reason(italian))
        assertEquals("Solo sui telefoni ARM a 64 bit", experiment.requirements[0].reason(italian))

        // The six languages the engine does not speak: the warning is theirs, not the English one.
        for (tag in listOf("de", "es", "fr", "hi", "pt", "tr")) {
            val warning = experiment.warning(inLanguage(tag))!!
            assertNotEquals(tag, experiment.warning(english), warning)
            assertTrue(tag, warning.contains("Soloist"))
        }
        // French speaks to the listener with «vous», as the rest of the app (4/12).
        assertTrue(experiment.summary(inLanguage("fr")).contains("votre abonnement"))
    }

    @Test
    fun `the Lab's own words come from the app too, with the link to the page`() {
        val english = FluidLabLabels.fromResources(inLanguage("en"), FluidifyExperiments.LabWords)
        assertEquals("Experimental features", english.sectionTitle)
        assertEquals("Turn on “Soloist”?", english.confirmTitle("Soloist"))
        assertEquals("Soloist settings", english.openSettings("Soloist"))

        val german = FluidLabLabels.fromResources(inLanguage("de"), FluidifyExperiments.LabWords)
        assertEquals("Experimentelle Funktionen", german.sectionTitle)
        assertEquals("„Soloist“ einschalten?", german.confirmTitle("Soloist"))
        assertEquals("Soloist-Einstellungen", german.openSettings("Soloist"))
        assertEquals("Einschalten", german.confirmTurnOn)

        val italian = FluidLabLabels.fromResources(inLanguage("it"), FluidifyExperiments.LabWords)
        assertEquals("Funzioni sperimentali", italian.sectionTitle)
        assertEquals("Impostazioni di Soloist", italian.openSettings("Soloist"))

        // Every language has every word: none falls back to the engine's Italian or English.
        for (tag in listOf("es", "fr", "hi", "pt", "tr")) {
            val words = FluidLabLabels.fromResources(inLanguage(tag), FluidifyExperiments.LabWords)
            assertNotEquals(tag, english.sectionTitle, words.sectionTitle)
            assertNotEquals(tag, italian.sectionTitle, words.sectionTitle)
            assertNotEquals(tag, english.sectionFootnote, words.sectionFootnote)
            assertTrue(tag, words.openSettings("Soloist").contains("Soloist"))
        }
    }

    @Test
    fun `the listener's switch is Soloist's, and it is remembered`() {
        val store = FluidLabStore.inMemory()
        val first = lab(store)
        FluidifyExperiments.setSoloist(first, true)
        assertEquals(SoloistChoice(wanted = true), first.choice())
        assertEquals(SoloistChoice(wanted = true), lab(store).choice())
        FluidifyExperiments.setSoloist(first, false)
        assertEquals(SoloistChoice(), first.choice())
    }

    @Test
    fun `switched off from afar Soloist is suspended, and the choice comes back with the flag`() {
        val lab = lab()
        FluidifyExperiments.setSoloist(lab, true)
        lab.applyRemote(EngineConfig(flags = mapOf("experiment.soloist.off" to true), fetchedAtEpochMillis = 1))
        assertEquals(FluidExperimentStatus.TurnedOffRemotely, lab.state.value.status("soloist"))
        assertEquals(SoloistChoice(wanted = true, remoteOff = true), lab.choice())
        // Nobody can switch it on meanwhile.
        FluidifyExperiments.setSoloist(lab, false)
        FluidifyExperiments.setSoloist(lab, true)
        assertEquals(SoloistChoice(wanted = false, remoteOff = true), lab.choice())
        lab.applyRemote(EngineConfig(flags = mapOf("experiment.soloist.off" to false), fetchedAtEpochMillis = 2))
        assertEquals(SoloistChoice(), lab.choice())
    }

    @Test
    fun `remote off for a listener who never switched it on suspends nothing they wanted`() {
        val lab = lab()
        lab.applyRemote(EngineConfig(flags = mapOf("experiment.soloist.off" to true), fetchedAtEpochMillis = 1))
        assertEquals(SoloistChoice(wanted = false, remoteOff = true), lab.choice())
    }

    @Test
    fun `hidden from afar it is not wanted, and comes back as it was`() {
        val lab = lab()
        FluidifyExperiments.setSoloist(lab, true)
        lab.applyRemote(EngineConfig(flags = mapOf("experiment.soloist.hidden" to true), fetchedAtEpochMillis = 1))
        assertEquals(SoloistChoice(), lab.choice())
        assertTrue(lab.visibleExperiments().isEmpty())
        lab.applyRemote(EngineConfig(fetchedAtEpochMillis = 2))
        assertEquals(SoloistChoice(wanted = true), lab.choice())
    }

    @Test
    fun `a phone without arm64 or a build without the runtime cannot switch it on`() {
        for (lab in listOf(lab(arm64 = false), lab(runtime = false))) {
            assertEquals(FluidExperimentStatus.Unavailable, lab.state.value.status("soloist"))
            assertNotNull(lab.state.value.unmet["soloist"])
            FluidifyExperiments.setSoloist(lab, true)
            assertEquals(SoloistChoice(), lab.choice())
            assertFalse(lab.isEnabled("soloist"))
        }
    }

    @Test
    fun `where Soloist cannot run it is not offered at all, so the Lab has no row for it`() {
        assertEquals(listOf("soloist"), FluidifyExperiments.offered(listOf(soloist())).map { it.key })
        assertTrue(FluidifyExperiments.offered(listOf(soloist(arm64 = false))).isEmpty())
        assertTrue(FluidifyExperiments.offered(listOf(soloist(runtime = false))).isEmpty())
        // An empty Lab: the engine draws no section, and Soloist is never wanted.
        val empty = FluidLab(FluidifyExperiments.offered(listOf(soloist(runtime = false))), FluidLabStore.inMemory())
        assertTrue(empty.visibleExperiments().isEmpty())
        assertEquals(SoloistChoice(), FluidifyExperiments.soloistChoice(empty.state.value))
    }
}
