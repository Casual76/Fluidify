// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Lab's switch and its remote off switch, as :soloist reads them (FluidLab, F8.92). */
class SoloistSwitchTest {

    @After
    fun reset() = SoloistSwitch.set(SoloistChoice())

    @Test
    fun `off until the app says otherwise, then what the Lab says`() {
        assertEquals(SoloistChoice(wanted = false, remoteOff = false), SoloistSwitch.current)
        SoloistSwitch.set(SoloistChoice(wanted = true))
        assertTrue(SoloistSwitch.current.wanted)
        assertEquals(SoloistChoice(wanted = true), SoloistSwitch.state.value)
    }

    @Test
    fun `the Lab's remote off switch suspends Soloist and keeps the blocked builds`() {
        val sha = "a".repeat(64)
        val policy = SoloistRemotePolicy(blockedSha256 = setOf(sha), message = "m")
        assertEquals(policy, policy.withRemoteOff(false))
        val off = policy.withRemoteOff(true)
        assertTrue(off.suspended)
        assertEquals(setOf(sha), off.blockedSha256)
        assertEquals("m", off.message)
        assertFalse(off.allows(null))
        assertEquals(SoloistRemotePolicy(suspended = true), SoloistRemotePolicy.NONE.withRemoteOff(true))
    }

    @Test
    fun `the manifest's experiment soloist off flag suspends, for everyone or for this app`() {
        val shared = """{"engine":{"flags":{"experiment.soloist.off":true}}}"""
        assertEquals(SoloistRemotePolicy(suspended = true), SoloistRemotePolicy.parse(shared))
        assertEquals(SoloistRemotePolicy(suspended = true), SoloistRemotePolicy.parse(shared, "dev.pampa.fluidify"))

        // An app's override wins over the shared flag, both ways, as in the engine's resolveEngineConfig.
        val backOn = """{"engine":{"flags":{"experiment.soloist.off":true},
            "overrides":{"dev.pampa.fluidify":{"flags":{"experiment.soloist.off":false}}}}}"""
        assertEquals(SoloistRemotePolicy.NONE, SoloistRemotePolicy.parse(backOn, "dev.pampa.fluidify"))
        assertEquals(SoloistRemotePolicy(suspended = true), SoloistRemotePolicy.parse(backOn, "dev.pampa.fluidify.e4"))
        val onlyE4 = """{"engine":{"overrides":{"dev.pampa.fluidify.e4":{"flags":{"experiment.soloist.off":true}}}}}"""
        assertEquals(SoloistRemotePolicy(suspended = true), SoloistRemotePolicy.parse(onlyE4, "dev.pampa.fluidify.e4"))
        assertEquals(SoloistRemotePolicy.NONE, SoloistRemotePolicy.parse(onlyE4, "dev.pampa.fluidify"))
    }

    @Test
    fun `the flag adds to the soloist object and nothing else in the manifest counts`() {
        val sha = "b".repeat(64)
        val both = """{"app":{"id":"fluidify"},"soloist":{"suspended":false,"blockedSha256":["$sha"]},
            "engine":{"flags":{"experiment.soloist.off":true,"experiment.soloist.hidden":true,"other":true}}}"""
        assertEquals(SoloistRemotePolicy(suspended = true, blockedSha256 = setOf(sha)), SoloistRemotePolicy.parse(both))
        val flagOff = """{"soloist":{"blockedSha256":["$sha"]},"engine":{"flags":{"experiment.soloist.off":false}}}"""
        assertEquals(SoloistRemotePolicy(blockedSha256 = setOf(sha)), SoloistRemotePolicy.parse(flagOff))
        // A flag that is not a boolean, or an engine section that is not an object: no brake from it.
        assertEquals(SoloistRemotePolicy.NONE, SoloistRemotePolicy.parse("""{"engine":{"flags":{"experiment.soloist.off":"yes"}}}"""))
        assertEquals(SoloistRemotePolicy.NONE, SoloistRemotePolicy.parse("""{"engine":[1,2]}"""))
        assertEquals(SoloistRemotePolicy.NONE, SoloistRemotePolicy.parse("""{"app":{}}"""))
    }

    @Test
    fun `the flag's name is the Lab's`() {
        // FluidLab.RemoteFlagPrefix + key + ".off", with the key FluidifyExperiments.SOLOIST_KEY.
        assertEquals("experiment.soloist.off", SoloistRemoteFlag.OFF)
    }
}
