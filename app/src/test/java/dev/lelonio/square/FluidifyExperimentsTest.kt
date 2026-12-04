// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square

import dev.antigravity.fluidengine.foundation.EngineConfig
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentRequirement
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentStatus
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabStore
import dev.lelonio.square.playback.soloist.SoloistChoice
import dev.lelonio.square.playback.soloist.SoloistRemoteFlag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Soloist in the engine's Lab (F8.92): declared as Alessio wants it, and read by :soloist as the Lab says. */
class FluidifyExperimentsTest {

    private fun soloist(runtime: Boolean = true, arm64: Boolean = true) = FluidifyExperiments.soloist(
        runtimePresent = { runtime },
        arm64 = FluidExperimentRequirement.arm64 { if (arm64) listOf("arm64-v8a", "armeabi-v7a") else listOf("armeabi-v7a") },
    )

    private fun lab(store: FluidLabStore = FluidLabStore.inMemory(), runtime: Boolean = true, arm64: Boolean = true) =
        FluidLab(listOf(soloist(runtime, arm64)), store)

    private fun FluidLab.choice() = FluidifyExperiments.soloistChoice(state.value)

    @Test
    fun `off by default, confirmed before switching on, in English and Italian, with an honest warning`() {
        val experiment = soloist()
        assertEquals("soloist", experiment.key)
        assertFalse(experiment.defaultEnabled)
        assertTrue(experiment.confirmBeforeEnabling)
        assertEquals("Soloist", experiment.title(FluidLanguage.English))
        assertTrue(experiment.summary(FluidLanguage.English).contains("lossless"))
        assertTrue(experiment.summary(FluidLanguage.Italian).contains("lossless"))
        assertTrue(experiment.warning(FluidLanguage.English)!!.contains("Spotify does not plan for"))
        assertTrue(experiment.warning(FluidLanguage.Italian)!!.contains("Spotify non prevede"))
        assertEquals(listOf("arm64", "soloist-runtime"), experiment.requirements.map { it.key })
        assertEquals("Non incluso in questa versione di Fluidify", experiment.requirements[1].reason(FluidLanguage.Italian))
        // The remote off switch :soloist reads in the daily renewal is the Lab's own.
        assertEquals(SoloistRemoteFlag.OFF, experiment.offFlag.key)
        assertEquals(SoloistChoice(), lab().choice())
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
