// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.media

import dev.lelonio.square.airpods.runtime.AirPodsMediaGesture
import dev.lelonio.square.airpods.runtime.automation.*
import dev.lelonio.square.airpods.runtime.storage.HostSettings
import java.io.Closeable
import org.junit.Assert.*
import org.junit.Test

/** Prepared, not executed in the source-only turn. Real policy/core/C6; simulated platform. */
class AutomationContinuitySafetyTest {
    private class Queue : MediaRuntimeQueue {
        val work = ArrayDeque<() -> Unit>()
        val timers = mutableListOf<() -> Unit>()
        override fun post(block: () -> Unit) { work.addLast(block) }
        override fun later(delayMillis: Long, block: () -> Unit): Closeable {
            timers.add(block)
            return Closeable { timers.remove(block) }
        }
        fun drain() {
            var count = 0
            while (work.isNotEmpty()) {
                check(++count < 1_000) { "Unexpected callback cycle" }
                work.removeFirst()()
            }
        }
        fun fire() { val due = timers.toList(); timers.clear(); due.forEach { it() } }
    }

    private data class Sent(val target: MediaTarget, val action: MediaAction, val value: Int?, val id: Long?)

    private class Env(val externalTarget: Boolean, val clock: AutomationClock) : MediaRuntimeEnvironment {
        val provider = ExternalBestEffortProvider(clock)
        var main = MediaCandidate(MediaTarget(if (externalTarget) "other.music" else "fluidify",
            "session-1", 1, if (externalTarget) "unverified-output" else "pair-route", "account-1"),
            Playback.PLAYING, MediaVolume(10, 15), !externalTarget, true, !externalTarget, false, false,
            unavailableReason = if (externalTarget) "SESSION_ACTIVE_ROUTE_UNOBSERVABLE" else null)
        var extra: MediaCandidate? = null
        var facts = ExternalMediaFacts(true, true, true, true, "pair-route", false)
        var autoReceipt = true
        val sent = mutableListOf<Sent>()
        val gestures = mutableListOf<AirPodsMediaGesture>()
        val configurations = mutableListOf<Boolean>()
        var registrations = 0
        var observer: (() -> Unit)? = null
        override fun configureExternal(enabled: Boolean) {
            configurations.add(enabled)
            provider.configure(enabled)
        }
        override fun read() = provider.candidates(listOfNotNull(main, extra), facts)
        override fun observe(changed: () -> Unit): Closeable {
            registrations++
            observer = changed
            return Closeable { if (observer === changed) observer = null }
        }
        var onPair = true
        override fun musicOnPair() = onPair
        var refuse = false
        var othersPlay = false
        override fun otherMediaPlaying() = othersPlay
        // Outlives the core, like the file of the real environment.
        var remembered: LoweredVolume? = null
        var moved = false
        override fun loweredVolumeMoved() = moved
        override fun recallLoweredVolume() = remembered
        override fun rememberLoweredVolume(value: LoweredVolume?) { remembered = value }
        override fun readPhoneVolume() = PhoneStreamVolume("pair", main.volume!!)
        override fun writePhoneVolume(expected: PhoneStreamVolume, value: Int): Boolean {
            if (readPhoneVolume() != expected) return false
            sent.add(Sent(main.target, MediaAction.SET_VOLUME, value, null))
            // The real player cannot tell a level written past it from one moved by the person.
            main = main.copy(volume = MediaVolume(value, expected.volume.maximum), volumeRevision = main.volumeRevision + 1)
            read()
            provider.currentTarget()?.let { provider.volumeObserved(it, value) }
            observer?.invoke()
            return true
        }
        override fun execute(target: MediaTarget, action: MediaAction, value: Int?, effectId: Long?): Boolean {
            val current = read().singleOrNull { it.target == target } ?: return false
            if (!current.permitted || !current.routedToPair || current.callActive || refuse) return false
            val command = Sent(target, action, value, effectId)
            sent.add(command)
            if (externalTarget) provider.requested(current, action, value, effectId)
            if (autoReceipt) apply(command)
            return true
        }
        fun apply(command: Sent) {
            main = when (command.action) {
                MediaAction.PAUSE -> main.copy(playback = Playback.PAUSED,
                    observedPauseEffect = command.id.takeUnless { externalTarget })
                MediaAction.PLAY -> main.copy(playback = Playback.PLAYING, observedPauseEffect = null)
                MediaAction.SET_VOLUME -> main.copy(volume = MediaVolume(command.value!!, 15),
                    observedVolumeEffect = command.id.takeUnless { externalTarget })
            }
            facts = facts.copy(exactPairStreaming = main.playback == Playback.PLAYING)
            // Match AndroidMediaEnvironment: fresh selection/facts BEFORE callback correlation.
            read()
            if (externalTarget) provider.currentTarget()?.let {
                if (command.action == MediaAction.SET_VOLUME) provider.volumeObserved(it, command.value!!)
                else provider.playbackObserved(it, main.playback, clock.nowMillis())
            }
            observer?.invoke()
        }
        override fun gesture(target: MediaTarget, action: AirPodsMediaGesture): Boolean {
            gestures.add(action)
            if (externalTarget) provider.invalidate()
            main = main.copy(transportRevision = main.transportRevision + 1)
            observer?.invoke()
            return true
        }
    }

    private class Rig(external: Boolean, val settings: HostSettings = enabled) {
        var now = 100L
        var authorized = true
        val clock = AutomationClock { now }
        val env = Env(external, clock)
        val queue = Queue()
        var resumed = 0
        val core = MediaRuntimeCore(env, queue, clock, authority = { authorized }, onResumed = { resumed++ })
        init { core.start(AutomationSession("pair", 7), settings); core.visible(true) }
        fun actions() = env.sent.map { it.action }
        fun volumes() = env.sent.filter { it.action == MediaAction.SET_VOLUME }.map { it.value }
        fun observe() { env.observer?.invoke(); queue.drain() }
        fun step(ms: Long, dispatch: Boolean = true) {
            now += ms; queue.fire(); if (dispatch) queue.drain()
        }
        fun removal() { core.ear(EarState.BOTH); core.ear(EarState.NONE) }
        fun pause() {
            removal(); queue.drain()
            assertEquals(listOf(MediaAction.PAUSE), actions())
        }
        fun resume() { core.ear(EarState.BOTH); queue.drain() }
    }

    private fun bystander(playback: Playback = Playback.PAUSED, local: Boolean = true) = MediaCandidate(
        MediaTarget("bystander", "session-2", 2, "pair-route", "account-2"), playback,
        MediaVolume(10, 15), local, true, local, false, false)

    @Test fun visibilityPreservesBaselineAndQueuedPauseForLocalAndC6() {
        for (external in listOf(false, true)) for (hideBeforeRemoval in listOf(false, true)) {
            val r = Rig(external)
            r.env.extra = bystander(local = !external)
            val registrations = r.env.registrations
            val configurations = r.env.configurations.toList()
            r.core.ear(EarState.BOTH)
            if (hideBeforeRemoval) r.core.visible(false)
            r.core.ear(EarState.LEFT)
            if (!hideBeforeRemoval) r.core.visible(false)
            r.queue.drain()
            assertEquals(listOf(MediaAction.PAUSE), r.actions())
            r.core.visible(true)
            r.core.ear(EarState.BOTH); r.queue.drain()
            assertEquals(listOf(MediaAction.PAUSE, MediaAction.PLAY), r.actions())
            assertEquals(registrations, r.env.registrations)
            assertEquals(configurations, r.env.configurations)
        }
    }

    @Test fun conversationDuckRetainsOneBaselineAcrossVisibilityAndPausedBystander() {
        for (external in listOf(false, true)) {
            val r = Rig(external, enabled.copy(conversationDuck = true))
            r.core.conversation(true); r.step(150)
            r.core.visible(false)
            r.env.extra = bystander(local = !external)
            r.step(150)
            assertEquals(4, r.env.main.volume!!.current)
            r.core.conversation(false); r.step(150)
            r.core.visible(true); r.step(150)
            assertEquals(listOf(7, 4, 7, 10), r.volumes())
        }
    }

    @Test fun bothPauseOriginsStillRequireLastBlockerAcrossVisibility() {
        for (external in listOf(false, true)) for (earFirst in listOf(false, true)) {
            val r = Rig(external, enabled.copy(conversationPause = true))
            r.core.ear(EarState.BOTH)
            if (earFirst) r.core.ear(EarState.NONE) else r.core.conversation(true)
            r.queue.drain()
            if (earFirst) r.core.conversation(true) else r.core.ear(EarState.NONE)
            r.step(300)
            r.core.visible(false)
            r.env.extra = bystander(local = !external)
            r.core.ear(EarState.BOTH); r.queue.drain()
            assertEquals(1, r.env.sent.count { it.action == MediaAction.PAUSE })
            // A conversation that began before the removal ended with it (A-4): the insertion is then
            // the last blocker. One that began out of the ears still holds the music by itself.
            assertEquals(if (earFirst) 0 else 1, r.env.sent.count { it.action == MediaAction.PLAY })
            r.core.conversation(false); r.queue.drain(); r.step(300)
            assertEquals(1, r.env.sent.count { it.action == MediaAction.PLAY })
            assertTrue(r.volumes().isEmpty())
        }
    }

    @Test fun manualVolumeOrGestureKeepsBaselineForAnIndependentRemoval() {
        for (external in listOf(false, true)) for (volume in listOf(false, true)) {
            val r = Rig(external)
            r.core.ear(EarState.BOTH)
            if (volume) assertTrue(r.core.manualVolume(9))
            else assertTrue(r.core.gesture(AirPodsMediaGesture.NEXT))
            r.queue.drain()
            r.core.ear(EarState.LEFT); r.queue.drain()
            assertEquals(1, r.env.sent.count { it.action == MediaAction.PAUSE })
            assertEquals(if (volume) emptyList<AirPodsMediaGesture>() else listOf(AirPodsMediaGesture.NEXT),
                r.env.gestures)
        }
    }

    @Test fun manualIntentCancelsQueuedPauseWithoutReplayingDuplicateEar() {
        for (external in listOf(false, true)) {
            val r = Rig(external)
            r.removal()
            assertTrue(r.core.manualVolume(10)) // Equal level is still a manual intent.
            r.queue.drain()
            r.core.ear(EarState.NONE); r.queue.drain()
            assertEquals(listOf(MediaAction.SET_VOLUME), r.actions())
            r.core.ear(EarState.BOTH)
            r.core.ear(EarState.LEFT); r.queue.drain()
            assertEquals(listOf(MediaAction.SET_VOLUME, MediaAction.PAUSE), r.actions())
        }
    }

    @Test fun manualIntentRevokesOwnedOrQueuedResumeEvenWithRetainedReceipt() {
        for (external in listOf(false, true)) for (queuedResume in listOf(false, true)) {
            val r = Rig(external)
            r.pause()
            if (queuedResume) r.core.ear(EarState.BOTH)
            assertTrue(r.core.manualVolume(10))
            r.queue.drain()
            r.resume()
            assertEquals(listOf(MediaAction.PAUSE, MediaAction.SET_VOLUME), r.actions())
        }
    }

    @Test fun manualVolumeCancelsQueuedRestoreWithRealC6Provider() {
        for (external in listOf(false, true)) {
            val r = Rig(external, enabled.copy(conversationDuck = true))
            r.core.conversation(true); r.step(300)
            r.core.conversation(false); r.step(300, dispatch = false)
            assertTrue(r.core.manualVolume(9))
            r.queue.drain(); r.step(300)
            assertEquals(listOf(4, 9), r.volumes())
        }
    }

    @Test fun visibilityWithoutBackgroundConsentStillRevokesQueuedAndOwnedPause() {
        for (external in listOf(false, true)) for (owned in listOf(false, true)) {
            val r = Rig(external, enabled.copy(fluidifyBackgroundEnabled = false))
            r.removal()
            if (owned) r.queue.drain()
            r.core.visible(false); r.queue.drain()
            r.core.visible(true); r.resume()
            assertEquals(if (owned) listOf(MediaAction.PAUSE) else emptyList<MediaAction>(), r.actions())
        }
    }

    @Test fun hidingWithoutBackgroundConsentGivesTheLoweredVolumeBackAtOnce() {
        for (external in listOf(false, true)) {
            val r = Rig(external, enabled.copy(fluidifyBackgroundEnabled = false, conversationDuck = true))
            r.core.conversation(true); r.step(300)
            r.core.visible(false); r.queue.drain(); r.step(150); r.step(150)
            assertEquals("what it lowered it undoes", listOf(4, 7, 10), r.volumes())
            r.core.conversation(false); r.step(300)
            r.core.conversation(true); r.step(300)
            assertEquals("a hidden app without consent lowers nothing", listOf(4, 7, 10), r.volumes())
            r.core.visible(true); r.step(300)
            assertEquals(10, r.env.main.volume!!.current)
        }
    }

    @Test fun dispatchRechecksPermissionRouteAccountGenerationCallAuthorityConsentAndStop() {
        for (external in listOf(false, true)) for (change in 0..9) {
            val r = Rig(external)
            r.pause()
            r.core.ear(EarState.BOTH) // Queue PLAY while all facts are still valid.
            when (change) {
                0 -> {
                    r.env.main = r.env.main.copy(permitted = false)
                    r.env.facts = r.env.facts.copy(permitted = false)
                }
                1 -> {
                    r.env.main = r.env.main.copy(target = r.env.main.target.copy(routeId = "new-route"))
                    r.env.facts = r.env.facts.copy(routeKey = "new-route")
                }
                2 -> r.env.main = r.env.main.copy(target = r.env.main.target.copy(accountEpoch = "new-account"))
                3 -> r.env.main = r.env.main.copy(target = r.env.main.target.copy(sessionGeneration = 2))
                4 -> {
                    r.env.main = r.env.main.copy(callActive = true)
                    r.env.facts = r.env.facts.copy(callActive = true)
                }
                5 -> r.authorized = false
                6 -> r.core.configure(r.settings.copy(automationsEnabled = false))
                7 -> r.core.stop()
                8 -> r.core.start(AutomationSession("pair", 8), r.settings)
                9 -> {
                    r.env.main = r.env.main.copy(routedToPair = false)
                    r.env.facts = r.env.facts.copy(exactPairConnected = false)
                }
            }
            r.queue.drain()
            assertEquals("external=$external change=$change", listOf(MediaAction.PAUSE), r.actions())
        }
    }

    @Test fun competingPlayingSessionCountsEvenWhenRemoteUnpermittedOrUnrouted() {
        for (external in listOf(false, true)) for (kind in 0..2) {
            val r = Rig(external)
            r.pause()
            r.core.ear(EarState.BOTH)
            val contender = bystander(Playback.PLAYING, local = false)
            r.env.extra = when (kind) {
                0 -> contender.copy(unavailableReason = "REMOTE_PLAYBACK")
                1 -> contender.copy(permitted = false)
                else -> contender.copy(routedToPair = false)
            }
            r.env.facts = r.env.facts.copy(exactPairStreaming = true)
            r.queue.drain()
            r.env.extra = null
            r.env.facts = r.env.facts.copy(exactPairStreaming = false)
            r.observe(); r.resume()
            assertEquals(listOf(MediaAction.PAUSE), r.actions())
        }
    }

    @Test fun unknownOrDuplicatePausedTargetIsAmbiguousAndCannotRecoverOwnership() {
        for (external in listOf(false, true)) for (duplicate in listOf(false, true)) {
            val r = Rig(external)
            r.pause()
            r.env.extra = if (duplicate) r.env.main.copy() else bystander(Playback.UNKNOWN)
            r.resume()
            r.env.extra = null
            r.observe(); r.resume()
            assertEquals(listOf(MediaAction.PAUSE), r.actions())
        }
    }

    @Test fun providerKeepsPendingHistoryThroughFactRereadBeforePauseCallback() {
        val r = Rig(external = true)
        r.env.extra = bystander()
        r.env.autoReceipt = false
        r.pause()
        val request = r.env.sent.single()
        r.env.main = r.env.main.copy(playback = Playback.PAUSED)
        r.env.facts = r.env.facts.copy(exactPairStreaming = false)
        val pending = r.env.read().single { !it.local }
        assertTrue(pending.routedToPair)
        assertEquals(RouteEvidence.EXTERNAL_HISTORICAL_INFERENCE, pending.routeEvidence)
        assertNull(pending.correlatedPauseEffect)
        r.env.provider.playbackObserved(request.target, Playback.PAUSED, r.now)
        r.observe()
        val correlated = r.env.read().single { !it.local }
        assertEquals(request.id, correlated.correlatedPauseEffect)
        assertNull(correlated.observedPauseEffect)
        r.env.autoReceipt = true
        r.resume()
        assertEquals(listOf(MediaAction.PAUSE, MediaAction.PLAY), r.actions())
    }

    @Test fun pausedBystanderCannotCreateHistoryOrCompensateForAnExpiredPauseSlot() {
        for (external in listOf(false, true)) for (expired in listOf(false, true)) {
            val r = Rig(external)
            r.env.autoReceipt = false
            r.pause()
            r.env.extra = bystander(local = !external)
            r.env.main = r.env.main.copy(playback = Playback.PAUSED)
            r.env.facts = r.env.facts.copy(exactPairStreaming = false)
            if (expired) {
                r.now += 2_000
                if (external) r.env.provider.playbackObserved(r.env.sent.single().target, Playback.PAUSED, r.now)
            }
            r.observe(); r.resume()
            // A dispatched PAUSE followed by PAUSED is ours even without a receipt; once the pause
            // slot expired (deadline) the late PAUSED is a bystander's and grants nothing.
            assertEquals("external=$external expired=$expired",
                if (expired) listOf(MediaAction.PAUSE) else listOf(MediaAction.PAUSE, MediaAction.PLAY), r.actions())
        }
        val env = Env(true, AutomationClock { 100L })
        env.configureExternal(true)
        env.read() // A prior PLAYING observation alone is not our own pause history.
        env.main = env.main.copy(playback = Playback.PAUSED)
        env.facts = env.facts.copy(exactPairStreaming = false)
        env.extra = bystander()
        val paused = env.read().single { !it.local }
        assertFalse(paused.routedToPair)
        assertNull(paused.correlatedPauseEffect)
    }

    /** The navigator, or any other attenuation that is not ours. */
    private fun Rig.foreign(active: Boolean) {
        env.main = env.main.copy(foreignDuckActive = active)
        env.facts = env.facts.copy(foreignDuckActive = active)
        observe()
    }
    /** B-2: the screen of a call covers the app. What we lowered comes back when it ends, once. */
    @Test fun hidingDuringACallOrAnotherAttenuationGivesTheVolumeBackWhenItEnds() {
        for (external in listOf(false, true)) for (call in listOf(false, true)) for (stillTalking in listOf(false, true)) {
            val r = ducked(external, enabled.copy(fluidifyBackgroundEnabled = false))
            fun busy(on: Boolean) = if (call) r.call(on) else r.foreign(on)
            busy(true); r.core.visible(false); r.queue.drain(); r.step(300)
            if (!stillTalking) r.core.conversation(false)
            assertEquals("not over someone else's", listOf(4), r.volumes())
            busy(false); r.step(150); r.step(150)
            assertEquals("external=$external call=$call stillTalking=$stillTalking", listOf(4, 7, 10), r.volumes())
            busy(true); busy(false); r.step(300); r.core.conversation(true); r.step(300)
            assertEquals("once, and nothing new from behind", listOf(4, 7, 10), r.volumes())
        }
    }
    private fun Rig.call(active: Boolean) {
        env.main = env.main.copy(callActive = active)
        env.facts = env.facts.copy(callActive = active)
        observe()
    }

    // A-3: a level lowered by us goes back once it is safe, and only while it is still ours.
    private fun ducked(external: Boolean, settings: HostSettings = enabled) =
        Rig(external, settings.copy(conversationDuck = true)).also {
            it.core.conversation(true); it.step(300)
            assertEquals(listOf(4), it.volumes())
        }
    @Test fun volumeReturnsWhenTheCallEnds() {
        for (external in listOf(false, true)) {
            val r = ducked(external)
            r.call(true); r.core.conversation(false); r.step(300)
            assertEquals("not during the call", listOf(4), r.volumes())
            r.call(false); r.step(300)
            assertEquals("external=$external", listOf(4, 10), r.volumes())
        }
    }
    @Test fun volumeReturnsWhenAnotherAttenuationEnds() {
        for (external in listOf(false, true)) {
            val r = ducked(external)
            r.foreign(true); r.core.conversation(false); r.step(300)
            assertEquals("not over someone else's", listOf(4), r.volumes())
            r.foreign(false); r.step(300)
            assertEquals("external=$external", listOf(4, 10), r.volumes())
        }
    }
    @Test fun volumeReturnsWhenThePlayerChanges() {
        for (external in listOf(false, true)) {
            val r = ducked(external)
            r.env.main = r.env.main.copy(target = r.env.main.target.copy(sessionId = "session-9", sessionGeneration = 9))
            r.observe(); r.step(300)
            assertEquals("external=$external", listOf(4, 10), r.volumes())
            r.core.conversation(false); r.step(300)
            assertEquals(listOf(4, 10), r.volumes())
        }
    }
    @Test fun volumeChosenByHandMeanwhileIsNeverCovered() {
        for (external in listOf(false, true)) for (level in listOf(3, 7)) {
            val r = ducked(external)
            r.foreign(true)
            r.env.main = r.env.main.copy(volume = MediaVolume(level, 15)); r.observe()
            r.env.main = r.env.main.copy(volume = MediaVolume(4, 15)); r.observe()
            r.core.conversation(false); r.foreign(false); r.step(300)
            assertEquals("external=$external level=$level", listOf(4), r.volumes())
        }
    }
    @Test fun theSameLevelChosenByHandIsAChoiceToo() {
        for (external in listOf(false, true)) {
            val r = ducked(external)
            r.foreign(true)
            assertTrue(r.core.manualVolume(4))
            r.core.conversation(false); r.foreign(false); r.step(300)
            assertEquals(listOf(4, 4), r.volumes())
        }
    }

    // G-2: a level chosen while talking stays, until the end and after it.
    @Test fun aVolumeChosenDuringAConversationWinsUntilTheNextOne() {
        for (external in listOf(false, true)) for (inApp in listOf(false, true)) {
            val r = ducked(external)
            if (inApp) assertTrue(r.core.manualVolume(8)) else {
                r.env.main = r.env.main.copy(volume = MediaVolume(8, 15), volumeRevision = r.env.main.volumeRevision + 1)
                if (external) { r.env.read(); r.env.provider.currentTarget()?.let { r.env.provider.volumeObserved(it, 8) } }
            }
            fun level(expected: Int, whenIs: String) {
                r.observe(); r.step(150); r.step(300)
                assertEquals("$whenIs external=$external inApp=$inApp", expected, r.env.main.volume!!.current)
            }
            level(8, "at once")
            r.core.conversation(true); level(8, "still talking")
            r.core.configure(r.settings.copy(conversationDuck = true, earResume = false))
            r.core.conversation(true); level(8, "after a change of settings")
            r.core.conversation(false); level(8, "at the end")
            r.core.conversation(true); level(3, "the next one")
            r.core.conversation(false); level(8, "its end")
        }
    }

    // R-2: channel, link, Stop or process may end while the level is lowered.
    @Test fun theNextSessionGivesBackALevelLoweredByTheOneThatDied() {
        for (external in listOf(false, true)) {
            val r = ducked(external)
            r.core.stop(); r.queue.drain()
            assertEquals("a session that ended writes nothing", listOf(4), r.volumes())
            r.core.start(AutomationSession("pair", 8), r.settings); r.queue.drain()
            r.step(150); r.step(150)
            assertEquals("step by step, external=$external", listOf(4, 7, 10), r.volumes())
            assertNull("given back once", r.env.remembered)
            r.core.conversation(true); r.step(300)
            assertEquals("the next conversation starts from the real level", 4, r.env.main.volume!!.current)
            r.core.conversation(false); r.step(300)
            assertEquals(10, r.env.main.volume!!.current)
            assertNull(r.env.remembered)
        }
    }
    @Test fun aLevelTouchedBetweenTwoSessionsIsTheirs() {
        for (external in listOf(false, true)) for (level in listOf(3, 6)) {
            val r = ducked(external)
            r.core.stop(); r.queue.drain()
            r.env.main = r.env.main.copy(volume = MediaVolume(level, 15))
            r.core.start(AutomationSession("pair", 8), r.settings); r.queue.drain()
            assertEquals(listOf(4), r.volumes()); assertNull(r.env.remembered)
        }
    }
    /** B-1: after hours at that level, opening the app must not raise it. */
    @Test fun aLevelListenedToForHoursIsNotRaisedWhenTheAppOpens() {
        for (external in listOf(false, true)) for (sameSession in listOf(false, true)) {
            val r = ducked(external, enabled.copy(fluidifyBackgroundEnabled = false))
            if (sameSession) r.foreign(true) else r.core.stop()
            r.core.visible(false)
            if (!sameSession) { r.core.start(AutomationSession("pair", 8), r.settings); r.queue.drain() }
            r.now += 5 * 3_600_000L
            if (sameSession) r.foreign(false)
            r.observe(); r.core.visible(true); r.queue.drain(); r.step(300)
            assertEquals("external=$external sameSession=$sameSession", listOf(4), r.volumes())
            assertNull(r.env.remembered)
        }
    }
    @Test fun aLoweredLevelLastsAQuarterOfAnHourFromTheEndOfItsConversation() {
        for (external in listOf(false, true)) for ((away, back) in listOf(14 to true, 15 to false)) {
            val r = ducked(external)
            repeat(4) { r.core.conversationActivity(3, 0L); r.step(5 * 60_000L) }
            r.foreign(true)
            r.now += away * 60_000L
            r.core.conversation(false); r.foreign(false); r.step(150); r.step(300)
            assertEquals("external=$external away=$away", if (back) 10 else 4, r.env.main.volume!!.current)
        }
    }
    /** B-1: with music on, whatever ended the conversation, the level never comes back in one jump. */
    @Test fun aLevelGivenBackLateRisesInStepsOnlyWhileSomethingPlays() {
        for (external in listOf(false, true)) for (playing in listOf(true, false)) {
            val r = ducked(external)
            r.foreign(true); r.core.conversation(false); r.queue.drain()
            if (!playing) r.env.main = r.env.main.copy(playback = Playback.PAUSED)
            r.foreign(false)
            assertEquals(if (playing) listOf(4) else listOf(4, 10), r.volumes())
            r.step(100); r.step(100); r.step(100)
            assertEquals("external=$external", if (playing) listOf(4, 6, 8, 10) else listOf(4, 10), r.volumes())
            r.step(300)
            assertTrue("nothing is left running", r.queue.timers.isEmpty())
        }
    }
    /** Android keeps a level for each output: the one read while music goes elsewhere is not theirs. */
    @Test fun whileTheMusicGoesToAnotherOutputNothingIsWrittenAndNothingIsForgotten() {
        for (external in listOf(false, true)) for (during in listOf(false, true)) {
            val r = ducked(external)
            r.foreign(true); r.core.conversation(false)
            if (during) { r.foreign(false); r.step(150); assertEquals(7, r.env.main.volume!!.current) }
            val left = r.env.main.volume!!.current
            r.env.main = r.env.main.copy(volume = MediaVolume(12, 15))
            fun here(on: Boolean) {
                r.env.onPair = on
                if (external) r.env.facts = r.env.facts.copy(exactPairConnected = on) else r.env.main = r.env.main.copy(routedToPair = on)
            }
            here(false)
            r.foreign(false); r.observe(); r.step(100); r.step(300)
            r.core.conversation(true); r.step(300); r.core.conversation(false); r.step(300)
            assertEquals("the speaker's own level", 12, r.env.main.volume!!.current)
            assertTrue("no rise goes on unseen", r.queue.timers.isEmpty())
            r.env.main = r.env.main.copy(volume = MediaVolume(left, 15)); here(true)
            r.observe(); r.step(150); r.step(150)
            assertEquals("external=$external during=$during", 10, r.env.main.volume!!.current)
        }
    }
    /** C-4: whoever starts talking again while the level is coming back hears it go down again. */
    @Test fun aConversationThatStartsDuringTheRiseLowersTheMusicAgain() {
        for (external in listOf(false, true)) for (after in 0..350 step 10) {
            val r = ducked(external)
            r.foreign(true); r.core.conversation(false); r.foreign(false)
            repeat(after / 50) { r.step(50) }
            r.now += after % 50
            r.core.conversation(true); r.queue.drain(); repeat(8) { r.step(50) }
            assertEquals("external=$external after=$after", 4, r.env.main.volume!!.current)
            r.core.conversation(false); r.queue.drain(); repeat(8) { r.step(50) }
            assertEquals("external=$external after=$after", 10, r.env.main.volume!!.current)
        }
    }
    @Test fun aHandOnTheVolumeDuringTheRiseStopsIt() {
        for (external in listOf(false, true)) {
            val r = ducked(external)
            r.foreign(true); r.core.conversation(false); r.foreign(false); r.step(150)
            assertEquals(7, r.env.main.volume!!.current)
            r.env.main = r.env.main.copy(volume = MediaVolume(5, 15)); r.observe(); r.step(100); r.step(300)
            assertEquals("external=$external", 5, r.env.main.volume!!.current)
        }
    }
    @Test fun aLevelMovedWhileNobodyLookedIsNotGivenBackEvenIfItIsTheSameAgain() {
        for (external in listOf(false, true)) {
            val r = ducked(external)
            r.foreign(true); r.env.moved = true
            r.core.conversation(false); r.foreign(false); r.step(300); r.step(300)
            assertEquals("external=$external", listOf(4), r.volumes())
        }
    }
    @Test fun aRememberedLevelWaitsForTheEndOfACallAndForTheConsent() {
        for (external in listOf(false, true)) {
            val r = ducked(external, enabled.copy(fluidifyBackgroundEnabled = false))
            r.core.stop(); r.queue.drain(); r.core.visible(false)
            r.env.main = r.env.main.copy(callActive = true); r.env.facts = r.env.facts.copy(callActive = true)
            r.core.start(AutomationSession("pair", 8), r.settings); r.queue.drain()
            r.core.visible(true); r.queue.drain()
            assertEquals("during a call", listOf(4), r.volumes())
            r.env.main = r.env.main.copy(callActive = false); r.env.facts = r.env.facts.copy(callActive = false)
            r.observe(); r.step(150); r.step(150)
            assertEquals(listOf(4, 7, 10), r.volumes())
        }
    }

    // R-7: the loss can fall between two tracks.
    @Test fun audioMovedWhileATrackLoadsStillPauses() {
        for (external in listOf(false, true)) for (trackChange in listOf(false, true)) {
            val r = Rig(external)
            r.core.ear(EarState.BOTH); r.queue.drain()
            r.env.main = r.env.main.copy(playback = Playback.UNKNOWN); r.observe()
            r.core.audioMoved(); r.queue.drain()
            r.env.main = r.env.main.copy(playback = Playback.PLAYING,
                transportRevision = r.env.main.transportRevision + if (trackChange) 1 else 0)
            r.observe(); r.observe()
            assertEquals("external=$external trackChange=$trackChange", listOf(MediaAction.PAUSE), r.actions())
            r.core.ear(EarState.NONE); r.core.ear(EarState.BOTH); r.queue.drain()
            assertEquals("its own kind of pause", listOf(MediaAction.PAUSE), r.actions())
        }
    }
    /** B-6: the wait for the network can last an hour. Whatever still holds then pauses the song that
     * comes, and what has ended meanwhile does not. */
    @Test fun whatHappensDuringALongWaitStillPausesTheSongThatComes() {
        for (what in 0..2) for (over in listOf(false, true)) for (anotherPlayer in listOf(false, true)) {
            val r = Rig(false, enabled.copy(conversationPause = true)); r.core.ear(EarState.BOTH); r.queue.drain()
            r.env.main = r.env.main.copy(playback = Playback.UNKNOWN); r.observe()
            when (what) { 0 -> r.core.audioMoved(); 1 -> r.core.ear(EarState.NONE); else -> r.core.conversation(true) }
            r.queue.drain()
            repeat(8) { r.core.conversationActivity(3, 0L); r.now += 5 * 60_000; r.observe() }
            if (over) when (what) { 0 -> r.core.audioReturned(); 1 -> r.core.ear(EarState.BOTH); else -> r.core.conversation(false) }
            if (anotherPlayer) r.env.main = r.env.main.copy(target = r.env.main.target.copy(sessionId = "session-9",
                sessionGeneration = 9, routeId = "new-track"))
            r.env.main = r.env.main.copy(playback = Playback.PLAYING, transportRevision = 3); r.observe()
            r.step(50); r.step(50)
            val case = "what=$what over=$over anotherPlayer=$anotherPlayer"
            assertEquals(case, if (over) emptyList<MediaAction>() else listOf(MediaAction.PAUSE), r.actions())
            if (over || what == 0) continue
            if (what == 1) r.core.ear(EarState.BOTH) else r.core.conversation(false)
            r.queue.drain()
            assertEquals("its own end resumes, $case", listOf(MediaAction.PAUSE, MediaAction.PLAY), r.actions())
        }
    }
    /** C-1: after the wait the player says «playing» before its output is on. */
    @Test fun thePauseAfterAWaitSurvivesAnOutputThatStartsLate() {
        for (what in 0..2) for (delay in listOf(0, 1, 2, 6, 40, 120)) for (refused in listOf(false, true)) {
            val r = Rig(false, enabled.copy(conversationPause = true)); r.core.ear(EarState.BOTH); r.queue.drain()
            r.env.main = r.env.main.copy(playback = Playback.UNKNOWN); r.observe()
            when (what) { 0 -> r.core.audioMoved(); 1 -> r.core.ear(EarState.NONE); else -> r.core.conversation(true) }
            r.queue.drain(); r.now += 60_000; r.observe()
            fun output(on: Boolean) {
                r.env.main = r.env.main.copy(playback = Playback.PLAYING, routedToPair = on || refused,
                    target = r.env.main.target.copy(routeId = if (on) "pair-route" else "unavailable"),
                    transportRevision = r.env.main.transportRevision + 1)
                r.env.refuse = !on
                r.observe()
            }
            output(false); repeat(delay) { r.step(50) }
            output(true); repeat(4) { r.step(50) }
            val case = "what=$what delay=${delay * 50} refused=$refused"
            assertEquals(case, if (delay == 120) emptyList<MediaAction>() else listOf(MediaAction.PAUSE), r.actions())
            if (delay == 120) assertEquals("$case: nothing keeps reading", 0, r.queue.timers.size)
        }
    }
    @Test fun aSongAskedForWithTheBudsOutPlays() {
        val r = Rig(false); r.core.ear(EarState.BOTH); r.queue.drain()
        r.env.main = r.env.main.copy(playback = Playback.UNKNOWN); r.observe()
        r.core.ear(EarState.NONE); r.queue.drain()
        r.env.main = r.env.main.copy(commandRevision = 1, transportRevision = 1); r.observe()
        r.core.ear(EarState.NONE); r.queue.drain()
        r.env.main = r.env.main.copy(playback = Playback.PLAYING, transportRevision = 2); r.observe(); r.step(50)
        r.core.ear(EarState.NONE); r.queue.drain()
        assertTrue(r.actions().isEmpty())
    }
    /** B-10: after the loss they choose another song: that one plays. */
    @Test fun aSongChosenByHandAfterTheLossIsNotPaused() {
        for (nod in listOf(false, true)) {
            val r = Rig(false)
            r.core.ear(EarState.BOTH); r.queue.drain()
            r.env.main = r.env.main.copy(playback = Playback.UNKNOWN); r.observe()
            r.core.audioMoved(); r.queue.drain()
            r.now += 10_000
            if (nod) assertTrue(r.core.gesture(AirPodsMediaGesture.NEXT))
            else r.env.main = r.env.main.copy(commandRevision = 1, transportRevision = 1)
            r.observe()
            r.env.main = r.env.main.copy(playback = Playback.PLAYING, transportRevision = 9); r.observe(); r.observe()
            assertTrue("nod=$nod", r.actions().isEmpty())
        }
    }
    @Test fun aPlayerThatHadStoppedIsNotPausedWhenThePersonStartsIt() {
        for (longAfter in listOf(false, true)) {
            val r = Rig(false)
            r.core.ear(EarState.BOTH); r.queue.drain()
            if (!longAfter) { r.env.main = r.env.main.copy(playback = Playback.PAUSED); r.observe() }
            r.env.main = r.env.main.copy(playback = Playback.UNKNOWN); r.observe()
            r.core.audioMoved(); r.queue.drain()
            if (longAfter) r.now += 60_000
            r.env.main = r.env.main.copy(playback = Playback.PLAYING, transportRevision = 1, commandRevision = 1)
            r.observe(); r.observe()
            assertTrue("longAfter=$longAfter", r.actions().isEmpty())
        }
    }
    @Test fun onlyPausedMusicThatStartsAgainCountsAsResumed() {
        val r = Rig(false)
        fun play(value: Playback) { r.env.main = r.env.main.copy(playback = value); r.observe() }
        play(Playback.UNKNOWN); play(Playback.PLAYING)
        assertEquals("the next track", 0, r.resumed)
        play(Playback.PAUSED); play(Playback.UNKNOWN); play(Playback.PLAYING)
        assertEquals(1, r.resumed)
    }

    // R-6: no special access is needed to hear that something else is on.
    @Test fun ourMusicNeverResumesOverAnotherApp() {
        for (external in listOf(false, true)) for (conversation in listOf(false, true)) {
            val r = Rig(external, enabled.copy(conversationPause = true))
            r.core.ear(EarState.BOTH)
            if (conversation) r.core.conversation(true) else r.core.ear(EarState.NONE)
            r.queue.drain()
            assertEquals(listOf(MediaAction.PAUSE), r.actions())
            r.env.othersPlay = true
            if (conversation) r.core.conversation(false) else r.core.ear(EarState.BOTH)
            r.queue.drain()
            r.env.othersPlay = false; r.observe(); r.step(300)
            assertEquals("nor later, once it stops", listOf(MediaAction.PAUSE), r.actions())
        }
    }

    /** B-3: a nod while talking, or with the audio taken by another device, starts nothing. */
    @Test fun aNodStartsNoMusicWhileTalkingElsewhereOrOverAnotherApp() {
        for (external in listOf(false, true)) for (why in 0..3) {
            val r = Rig(external, enabled.copy(conversationPause = why != 1))
            r.core.ear(EarState.BOTH)
            when (why) {
                0 -> r.core.conversation(true)
                1 -> { // the conversation pauses nothing here: the person had paused by hand
                    r.env.main = r.env.main.copy(playback = Playback.PAUSED); r.observe()
                    r.core.conversation(true)
                }
                2 -> r.core.audioMoved()
                else -> { r.core.ear(EarState.NONE); r.env.othersPlay = true }
            }
            r.queue.drain()
            val before = r.actions()
            for (action in listOf(AirPodsMediaGesture.TOGGLE_PLAYBACK, AirPodsMediaGesture.PLAY))
                assertFalse("external=$external why=$why $action", r.core.gesture(action))
            assertTrue(r.env.gestures.isEmpty())
            if (why == 0) {
                r.core.conversation(false); r.queue.drain()
                assertEquals("the pause still ends by itself", before + MediaAction.PLAY, r.actions())
                continue
            }
            when (why) { 1 -> r.core.conversation(false); 2 -> r.core.audioReturned(); else -> r.env.othersPlay = false }
            assertTrue("afterwards it does, external=$external why=$why", r.core.gesture(AirPodsMediaGesture.TOGGLE_PLAYBACK))
        }
    }
    @Test fun aNodStillPausesAndSkipsWhileTalking() {
        for (external in listOf(false, true)) {
            val r = Rig(external, enabled.copy(conversationDuck = true))
            r.core.ear(EarState.BOTH); r.core.conversation(true); r.queue.drain()
            for (action in listOf(AirPodsMediaGesture.NEXT, AirPodsMediaGesture.TOGGLE_PLAYBACK))
                assertTrue("external=$external $action", r.core.gesture(action))
        }
    }

    // A-4: buds taken off end the conversation, even without the message that says so.
    @Test fun removingBudsEndsAConversationThatNeverReportedItsEnd() {
        for (external in listOf(false, true)) {
            val r = Rig(external, enabled.copy(conversationPause = true))
            r.core.ear(EarState.BOTH)
            r.core.conversation(true); r.queue.drain()
            r.core.ear(EarState.NONE); r.queue.drain()
            assertEquals("no music in empty ears", listOf(MediaAction.PAUSE), r.actions())
            r.core.ear(EarState.BOTH); r.queue.drain()
            assertEquals(listOf(MediaAction.PAUSE, MediaAction.PLAY), r.actions())
            r.core.conversation(true); r.queue.drain()
            assertEquals("the next one counts", 2, r.actions().count { it == MediaAction.PAUSE })
        }
    }
    @Test fun withoutEarAutomationThePauseOfAnEndedConversationResumesInTheEars() {
        for (external in listOf(false, true)) {
            val r = Rig(external, enabled.copy(earPause = false, earResume = false, conversationPause = true))
            r.core.ear(EarState.BOTH); r.core.conversation(true); r.queue.drain()
            r.core.ear(EarState.NONE); r.queue.drain()
            r.core.conversation(false); r.queue.drain()
            assertEquals("the late end finds empty ears", listOf(MediaAction.PAUSE), r.actions())
            r.core.ear(EarState.LEFT); r.queue.drain()
            assertEquals(listOf(MediaAction.PAUSE, MediaAction.PLAY), r.actions())
        }
    }
    @Test fun aConversationWithoutAnyMoreReportsExpires() {
        for (external in listOf(false, true)) {
            val r = ducked(external)
            r.step(9 * 60_000L)
            assertEquals("still a conversation", listOf(4), r.volumes())
            r.core.conversationActivity(3, 0L) // the detector is still following the voice
            r.step(9 * 60_000L)
            assertEquals(listOf(4), r.volumes())
            r.step(60_000L); r.step(300); r.step(300)
            assertEquals("external=$external", 10, r.env.main.volume!!.current)
            assertTrue("no more timers", r.queue.timers.isEmpty())
            r.core.conversation(true); r.step(300)
            assertEquals("the next one counts", 4, r.env.main.volume!!.current)
        }
    }
    /** Until the review of 22/12 the music stayed paused for good after ten minutes of talk. */
    @Test fun afterTenMinutesNothingStartsByItselfButTheRealEndStillResumes() {
        for (external in listOf(false, true)) for (viaEars in listOf(false, true)) {
            val r = Rig(external, enabled.copy(conversationPause = true))
            r.core.ear(EarState.BOTH); r.core.conversation(true); r.queue.drain()
            r.step(12 * 60_000L); r.step(300)
            assertEquals(listOf(MediaAction.PAUSE), r.actions())
            if (viaEars) {
                r.core.ear(EarState.NONE); r.queue.drain()
                assertEquals(listOf(MediaAction.PAUSE), r.actions())
                r.core.ear(EarState.BOTH)
            } else r.core.conversation(false)
            r.queue.drain()
            assertEquals("external=$external viaEars=$viaEars", listOf(MediaAction.PAUSE, MediaAction.PLAY), r.actions())
        }
    }
    /** C-5: the end was lost and they pressed Play. One bud out and in again must still resume. */
    @Test fun playByHandAfterALostEndLetsTheEarsResumeAgain() {
        for (external in listOf(false, true)) for (overridden in listOf(false, true)) {
            val r = Rig(external, enabled.copy(conversationPause = true))
            r.core.ear(EarState.BOTH); r.core.conversation(true); r.queue.drain()
            r.env.main = r.env.main.copy(playback = Playback.PLAYING, observedPauseEffect = null,
                transportRevision = r.env.main.transportRevision + if (overridden) 1 else 0,
                commandRevision = if (overridden) 1 else 0)
            r.env.facts = r.env.facts.copy(exactPairStreaming = true)
            r.observe(); r.observe()
            r.core.ear(EarState.LEFT); r.queue.drain(); r.core.ear(EarState.BOTH); r.queue.drain()
            assertEquals("external=$external overridden=$overridden",
                listOf(MediaAction.PAUSE, MediaAction.PAUSE, MediaAction.PLAY), r.actions())
        }
    }
    /** B-7: whatever paused it, a pause is ours for an hour. */
    @Test fun aPauseIsOursForAnHourAtMost() {
        for (external in listOf(false, true)) for (conversation in listOf(false, true)) for (late in listOf(false, true)) {
            val r = Rig(external, enabled.copy(conversationPause = true))
            r.core.ear(EarState.BOTH)
            if (conversation) r.core.conversation(true) else r.core.ear(EarState.NONE)
            r.queue.drain()
            r.now += if (late) 60 * 60_000L else 59 * 60_000L // asleep: no timer
            if (conversation) r.core.conversation(false) else r.core.ear(EarState.BOTH)
            r.queue.drain()
            assertEquals("external=$external conversation=$conversation late=$late",
                if (late) listOf(MediaAction.PAUSE) else listOf(MediaAction.PAUSE, MediaAction.PLAY), r.actions())
        }
    }
    @Test fun aPauseFromAnOldConversationDoesNotResumeAfterAnotherOne() {
        for (external in listOf(false, true)) {
            val r = Rig(external, enabled.copy(conversationPause = true))
            r.core.ear(EarState.BOTH); r.core.conversation(true); r.queue.drain()
            r.step(11 * 60_000L); r.step(49 * 60_000L)
            assertTrue("the player is let go, and nothing is left running", r.queue.timers.isEmpty())
            r.now += 5 * 3_600_000L; r.observe()
            r.core.conversation(true); r.queue.drain(); r.core.conversation(false); r.queue.drain()
            assertEquals(listOf(MediaAction.PAUSE), r.actions())
        }
    }
    @Test fun aPhoneThatSleptPastTheExpiryNoticesItAtTheNextRead() {
        for (external in listOf(false, true)) {
            val r = ducked(external)
            r.queue.timers.clear() // no timer fires while the phone sleeps
            r.now += 60 * 60_000L
            r.observe(); r.step(150); r.step(300)
            assertEquals("external=$external", 10, r.env.main.volume!!.current)
        }
    }
    @Test fun removingBudsGivesTheConversationVolumeBack() {
        for (external in listOf(false, true)) {
            val r = ducked(external)
            r.core.ear(EarState.BOTH)
            r.core.ear(EarState.NONE); r.queue.drain(); r.step(300); r.step(300)
            assertEquals("external=$external", 10, r.env.main.volume!!.current)
        }
    }

    companion object {
        private val enabled = HostSettings(automationsEnabled = true, otherAppsEnabled = true,
            fluidifyBackgroundEnabled = true, earPause = true, earResume = true)
    }
}
