// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.airpods

import dev.lelonio.square.airpods.CommandProperty
import dev.lelonio.square.airpods.protocol.AirPodsProperties
import dev.lelonio.square.airpods.protocol.PropertyValue
import dev.lelonio.square.airpods.runtime.storage.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/** Prepared only: real atomic store, failing persistence and explicit admission boundary. */
class AirPodsC4CoordinationTest {
    private class Persistence : RuntimePersistence {
        var bytes: ByteArray? = null
        var fail = false
        override fun read() = bytes?.clone()
        override fun commit(bytes: ByteArray): Boolean {
            if (fail) return false
            this.bytes = bytes.clone()
            return true
        }
    }

    /** Until 21/12 the master gate and the background stayed off, and the switch did nothing. */
    @Test fun earGestureTurnsOnAllItNeedsAtomicallyAndOnlyEndsItsOwnPreferences() {
        val old = PairSettings(host = HostSettings(conversationPause = true, conversationVolumePercent = 55,
            headGestures = true, disconnectUnworn = true))
        val enabled = mainToggleSettings(old, CommandProperty.EAR_DETECTION_CONFIG, true)
        assertTrue(enabled.host.earPause); assertTrue(enabled.host.earResume)
        // The automations were off: what else had been left saved under them does not wake up.
        assertEquals(old.host.copy(earPause = true, earResume = true, automationsEnabled = true,
            fluidifyBackgroundEnabled = true, headGestures = false, disconnectUnworn = false), enabled.host)
        val active = PairSettings(host = HostSettings(automationsEnabled = true, otherAppsEnabled = true,
            headGestures = true, disconnectUnworn = true))
        assertEquals("choices in use stay", active.host.copy(earPause = true, earResume = true, fluidifyBackgroundEnabled = true),
            mainToggleSettings(active, CommandProperty.EAR_DETECTION_CONFIG, true).host)
        assertEquals("switching off touches only its own two", old.host,
            mainToggleSettings(old, CommandProperty.EAR_DETECTION_CONFIG, false).host)
        val neverOptedIn = mainToggleSettings(PairSettings(), CommandProperty.EAR_DETECTION_CONFIG, true)
        assertFalse(neverOptedIn.host.otherAppsEnabled); assertFalse(neverOptedIn.host.disconnectUnworn)
        val disabled = mainToggleSettings(enabled, CommandProperty.EAR_DETECTION_CONFIG, false)
        assertEquals(enabled.host.copy(earPause = false, earResume = false), disabled.host)
    }

    @Test fun conversationDefaultsToDuckButHonorsAnExistingPausePolicyAndVolume() {
        val enabled = mainToggleSettings(PairSettings(), CommandProperty.CONVERSATION, true)
        assertFalse(enabled.host.automationsEnabled); assertTrue(enabled.host.conversationDuck)
        assertFalse(enabled.host.conversationPause)
        val advanced = enabled.copy(host = enabled.host.copy(conversationDuck = false,
            conversationPause = true, conversationRelative = false, conversationVolumePercent = 33))
        assertEquals(advanced, mainToggleSettings(advanced, CommandProperty.CONVERSATION, true))
        val off = mainToggleSettings(advanced, CommandProperty.CONVERSATION, false)
        assertFalse(off.host.conversationDuck); assertTrue(off.host.conversationPause)
        assertEquals(advanced, mainToggleSettings(off, CommandProperty.CONVERSATION, true))
        assertFalse(off.host.conversationRelative); assertEquals(33, off.host.conversationVolumePercent)
        assertFalse(off.host.automationsEnabled)
    }

    @Test fun conversationRoundTripPreservesEveryConfiguredPolicyAndMasterGate() {
        for (master in listOf(false, true)) for (duck in listOf(false, true)) for (pause in listOf(false, true)) {
            if (!duck && !pause) continue
            val old = PairSettings(host = HostSettings(automationsEnabled = master,
                conversationDuck = duck, conversationPause = pause, headGestures = true))
            val off = mainToggleSettings(old, CommandProperty.CONVERSATION, false)
            assertEquals(old, off)
            assertEquals(old, mainToggleSettings(off, CommandProperty.CONVERSATION, true))
        }
    }

    @Test fun storageFailurePreventsDeviceSendAndCannotPersistHalfOfEarPolicy() = runTest {
        val persistence = Persistence()
        val store = AirPodsRuntimeStore(persistence)
        val address = PairAddress("02:00:00:00:00:74")
        store.select(address).getOrThrow()
        val before = store.snapshot().getOrThrow()
        persistence.fail = true
        var sends = 0
        val problem = coordinateMainToggle(CommandProperty.EAR_DETECTION_CONFIG, true,
            saveLocal = { store.configure(address, it).isSuccess }, send = { sends++; true })
        assertEquals(AirPodsMainToggleFailure.LOCAL_SAVE_FAILED, problem)
        assertEquals(before, store.snapshot().getOrThrow())
        assertEquals(0, sends)
    }

    @Test fun admissionFailureKeepsTheSuccessfulLocalIntentWithExplicitPartialResult() = runTest {
        var pair = PairSettings()
        val order = mutableListOf<String>()
        val problem = coordinateMainToggle(CommandProperty.CONVERSATION, true,
            saveLocal = { update -> order += "save"; pair = update(pair); true },
            send = { value ->
                order += "send"
                assertTrue(pair.host.conversationDuck)
                assertEquals(PropertyValue.Number(1), value)
                false
            })
        assertEquals(listOf("save", "send"), order)
        assertEquals(AirPodsMainToggleFailure.DEVICE_NOT_SENT, problem)
        assertTrue(pair.host.conversationDuck)
    }

    @Test fun aValueAlreadyReadIsNotSentAgainUnlessAWriteIsInDoubt() {
        val property = CommandProperty.EAR_DETECTION_CONFIG
        val on = PropertyValue.Number(1)
        fun state(read: Int?, status: dev.lelonio.square.airpods.protocol.DesiredStatus?, sequence: Long = 3) =
            dev.lelonio.square.airpods.AirPodsState(generation = 7, stage = dev.lelonio.square.airpods.AacpStage.SUBSCRIBED,
                properties = listOfNotNull(read?.let { property to
                    dev.lelonio.square.airpods.Received<PropertyValue>(PropertyValue.Number(it), 0, 7) }).toMap(),
                desired = listOfNotNull(status?.let { property to
                    dev.lelonio.square.airpods.protocol.DesiredProperty(on, sequence, 7, it, 0) }).toMap())
        val status = dev.lelonio.square.airpods.protocol.DesiredStatus.values()
        assertTrue(state(1, null).alreadyReads(property, on))
        assertFalse(state(2, null).alreadyReads(property, on)); assertFalse(state(null, null).alreadyReads(property, on))
        for (s in status) {
            assertEquals("$s", s == dev.lelonio.square.airpods.protocol.DesiredStatus.CONFIRMED, state(1, s).alreadyReads(property, on))
            assertTrue("a choice of an earlier session, $s", state(1, s, sequence = 0).alreadyReads(property, on))
        }
    }

    @Test fun offSavesBeforeSend() = runTest {
        var pair = mainToggleSettings(PairSettings(), CommandProperty.EAR_DETECTION_CONFIG, true)
        val problem = coordinateMainToggle(CommandProperty.EAR_DETECTION_CONFIG, false,
            saveLocal = { pair = it(pair); true }, send = {
                assertFalse(pair.host.earPause); assertFalse(pair.host.earResume)
                assertEquals(PropertyValue.Number(2), it)
                true
            })
        assertNull(problem)
    }

    @Test fun personalizationAndAutomaticConnectionAreNotLocalAutomationSettings() {
        assertEquals(setOf(CommandProperty.EAR_DETECTION_CONFIG, CommandProperty.CONVERSATION), coordinatedMainProperties)
        for (property in listOf(CommandProperty.ADAPTIVE_VOLUME_CONFIG, CommandProperty.AUTOMATIC_CONNECTION_CONFIG)) {
            assertFalse(property in coordinatedMainProperties)
        }
    }

    @Test fun adaptiveRegistryLivesOnMainAndInvertsTheProtocolExactlyOnce() {
        val property = CommandProperty.AUTO_ANC_STRENGTH
        assertEquals(AirPodsSettingsPage.Main, airPodsSettingsPageOf(property))
        assertTrue(airPodsPageSpecs(AirPodsSettingsPage.AdaptiveStrength).isEmpty())
        val spec = AirPodsProperties.spec(property)!!
        assertEquals(listOf(75), spec.encode(25))
        assertEquals(PropertyValue.Number(25), spec.decode(listOf(75, 0, 0, 0)))
        assertEquals(listOf(100), spec.encode(0)); assertEquals(listOf(0), spec.encode(100))
        assertTrue(spec.candidate(dev.lelonio.square.airpods.AirPodsIdentity("A3063", "Apple Inc.", "fixture")))
        assertFalse(spec.candidate(dev.lelonio.square.airpods.AirPodsIdentity("A2084", "Apple Inc.", "fixture")))
    }
}
