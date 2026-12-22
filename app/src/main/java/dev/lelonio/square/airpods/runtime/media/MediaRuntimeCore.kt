// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.media

import dev.lelonio.square.airpods.*
import dev.lelonio.square.airpods.protocol.CONFIRMATION_WINDOW_MS
import dev.lelonio.square.airpods.runtime.AirPodsMediaGesture
import dev.lelonio.square.airpods.runtime.automation.*
import dev.lelonio.square.airpods.runtime.storage.HostSettings
import java.io.Closeable

/** All methods run on one serial executor. post must enqueue, never invoke inline. */
interface MediaRuntimeQueue {
    fun post(block: () -> Unit)
    fun later(delayMillis: Long, block: () -> Unit): Closeable
}

data class MediaCandidate(
    val target: MediaTarget,
    val playback: Playback,
    val volume: MediaVolume?,
    val local: Boolean,
    val permitted: Boolean,
    val routedToPair: Boolean,
    val callActive: Boolean,
    val foreignDuckActive: Boolean = false,
    val transportRevision: Long = 0,
    val volumeRevision: Long = 0,
    // Only a corroborated origin receipt, never inferred from matching state/value.
    val observedPauseEffect: Long? = null,
    val observedVolumeEffect: Long? = null,
    val unavailableReason: String? = null,
    val evidence: MediaEvidence = MediaEvidence.LOCAL_CORROBORATED,
    val routeEvidence: RouteEvidence = RouteEvidence.UNAVAILABLE,
    val correlatedPauseEffect: Long? = null,
    val correlatedVolumeEffect: Long? = null,
    // Only the local renderer can attest no media item and no pending PLAY. UNKNOWN alone
    // (buffering, stopped, missing controller state, remote output) is never this evidence.
    val knownEmptyLocal: Boolean = false,
    /** Grows with each command that the person gives to our own player, whichever player that is. */
    val commandRevision: Long = 0,
)

/** Phone stream observation only: domain identifies the selected pair lifetime, not a media route. */
data class PhoneStreamVolume(val domain: String, val volume: MediaVolume)

interface MediaRuntimeEnvironment {
    /** Publish actual policy ownership to an existing provider; no acquisition or new receipt. */
    fun retainAutomation(target: MediaTarget?) {}
    /** Fresh pair/permission/mode/range read. No candidate, NLS, route proof or C6 receipt. */
    fun readPhoneVolume(): PhoneStreamVolume? = null
    /** Reread and reject changed domain/range or lost authority immediately before platform write. */
    fun writePhoneVolume(expected: PhoneStreamVolume, value: Int): Boolean = false
    /** Someone else is playing media on this phone right now, known without any special access. */
    fun otherMediaPlaying(): Boolean = false
    /** Outlives the session and the port, never the process; bound to the pair of this session. */
    fun recallLoweredVolume(): LoweredVolume? = null
    fun rememberLoweredVolume(value: LoweredVolume?) {}
    /** Someone moved the pair's volume since it was remembered, even if it is back by now. */
    fun loweredVolumeMoved(): Boolean = false
    /** Android keeps one media volume per output: the level read is the pair's only while media goes there. */
    fun musicOnPair(): Boolean = true
    /** Reconfigure/revoke before observation; implementations clear all C6 history. */
    fun configureExternal(enabled: Boolean) {}
    /** Fresh reads, including route/account/permission; no cached authorization. */
    fun read(): List<MediaCandidate>
    fun observe(changed: () -> Unit): Closeable
    fun execute(target: MediaTarget, action: MediaAction, value: Int?, effectId: Long?): Boolean
    fun gesture(target: MediaTarget, action: AirPodsMediaGesture): Boolean
}

/** Single policy and volume domain shared by local and external sessions. */
class MediaRuntimeCore(
    private val environment: MediaRuntimeEnvironment,
    private val queue: MediaRuntimeQueue,
    private val clock: AutomationClock,
    private val trace: AirPodsQualificationObserver = AirPodsQualificationObserver.NONE,
    private val authority: () -> Boolean = { true },
    private val onPlaying: (Boolean) -> Unit = {},
    /** Music that was paused, not merely loading, plays on the pair again: someone asked for it. */
    private val onResumed: () -> Unit = {},
    private val onVolume: (MediaVolume?) -> Unit = {},
) : MediaHost {
    private val coordinator = AirPodsAutomationCoordinator(this, clock)
    private var session: AutomationSession? = null
    private val targetAliases = LinkedHashMap<MediaTarget, Int>()
    private fun alias(target: MediaTarget): Int = targetAliases[target] ?: if (targetAliases.size < 64)
        (targetAliases.size + 1).also { targetAliases[target] = it } else 0
    private var settings = HostSettings()
    private var visible = false
    private var epoch = 0L
    private var sequence = 0L
    private var observer: Closeable? = null
    private var tick: Closeable? = null
    private var tickFollowsRamp = false
    private var tickAt = 0L
    private var previous: MediaCandidate? = null
    private var wasPaused = false
    private var commandsSeen: Long? = null
    // Two facts that no pause or manual command changes, unlike the reasons of a pause: when the
    // detector last heard the voice, and that the pair plays from another device.
    private var voiceAt: Long? = null
    private var audioElsewhere = false
    // Session-local: a fresh voice start can stand in for setting RX on firmware that omits it.
    private var conversationBlocked = false
    private var conversationRequestAt = Long.MIN_VALUE
    private var conversationSettingAt = Long.MIN_VALUE
    private var conversationOffAwaitingReport = false
    private var cancelledThrough = -1L
    private val cancelledEffects = mutableSetOf<Long>()

    private var recalled: LoweredVolume? = null
    private var remembered: LoweredVolume? = null
    private var rememberedHeld = false
    /** The level being given back, until it is read: our own write is not somebody's move. */
    private var givingBack: Int? = null

    fun start(value: AutomationSession, valueSettings: HostSettings) {
        stop()
        session = value
        recalled = runCatching { environment.recallLoweredVolume() }.getOrNull()
        remembered = recalled?.copy(ageMillis = 0)
        configure(valueSettings)
    }

    fun configure(value: HostSettings) {
        value.validate()
        // PairSettings saves also reapply unchanged HostSettings. Preserve the observer,
        // pending receipts, sensor baseline and effect lease, but reread all live guards.
        if (settings == value && observer != null) {
            refresh()
            return
        }
        settings = value
        epoch++
        observer?.close()
        environment.configureExternal(value.automationsEnabled && value.otherAppsEnabled &&
            (visible || value.fluidifyBackgroundEnabled))
        tick?.close(); tick = null
        previous = null
        val s = session ?: return
        // earResume is the ear-reinsertion option only; conversationPause carries its own resume.
        coordinator.configure(AutomationConfig(s.pairId, value.automationsEnabled,
            value.earPause, value.earResume, value.conversationDuck || value.conversationPause,
            value.conversationPause, value.conversationDuck,
            if (value.conversationRelative) VolumeMode.RELATIVE else VolumeMode.ABSOLUTE,
            value.conversationVolumePercent), s.generation)
        recalled?.let(coordinator::recall)
        recalled = null
        val captured = epoch
        val input = coordinator.status().inputEpoch
        // A single event (route, volume, player) often arrives on several
        // observers in the same main-loop turn. The callback has no payload.
        // Only coalesce pending reads, never ear events, receipts or commands.
        val pendingRead = java.util.concurrent.atomic.AtomicBoolean()
        observer = environment.observe {
            if (pendingRead.compareAndSet(false, true)) queue.post {
                pendingRead.set(false)
                if (captured == epoch) refresh(input)
            }
        }
        refresh(input)
    }

    fun visible(value: Boolean) {
        if (visible == value) return
        visible = value
        if (session == null) return
        // Visibility revokes media authority without discarding live sensor facts from this
        // same Bluetooth session. The ineligible refresh cancels every owned/queued effect;
        // reopening does not replay a removal or recover the discarded C6 history. A volume
        // lowered by us is given back all the same, see settleVolume.
        if (!settings.fluidifyBackgroundEnabled) environment.configureExternal(
            settings.automationsEnabled && settings.otherAppsEnabled && visible)
        refresh()
    }

    private fun selected(): MediaCandidate? {
        val candidates = runCatching { environment.read() }.getOrDefault(emptyList())
        return selectMediaCandidate(candidates, previous?.target)
    }

    // A2DP route proof is not a play/pause condition for the local candidate
    // (LibrePods sends the global media key); for an external candidate,
    // routedToPair carries the C6 provider's validity verdict, not a route claim.
    // it remains enforced by the runtime for destructive route operations (disconnect).
    private fun accessible(c: MediaCandidate): Boolean = authority() && c.permitted &&
        (c.local || c.routedToPair || c.routeEvidence != RouteEvidence.UNAVAILABLE) && !c.callActive && (visible || settings.fluidifyBackgroundEnabled) &&
        (if (c.local) true else
            settings.automationsEnabled && settings.otherAppsEnabled && c.evidence == MediaEvidence.EXTERNAL_BEST_EFFORT)

    private fun allowed(c: MediaCandidate): Boolean = settings.automationsEnabled && accessible(c)

    private fun refresh(input: Long = coordinator.status().inputEpoch): MediaCandidate? {
        val s = session ?: return null
        val c = selected()
        val old = previous
        previous = c
        trace.observe(QualificationEvent(QualificationStep.MEDIA_OBSERVE, QualificationPhase.OBSERVED,
            s.generation, token = c?.observedPauseEffect ?: c?.correlatedPauseEffect,
            value = c?.target?.let(::alias), flags = (if(c?.local == true) 1 else 0) or
                (if(c?.routedToPair == true) 2 else 0) or (if(c?.callActive == true) 4 else 0) or
                ((c?.playback?.ordinal ?: 0) shl 4) or ((c?.evidence?.ordinal ?: 0) shl 8) or
                ((c?.routeEvidence?.ordinal ?: 0) shl 12)))
        c?.let { trace.observe(QualificationEvent(QualificationStep.MEDIA_OBSERVE, QualificationPhase.OBSERVED,
            s.generation, token = it.observedVolumeEffect ?: it.correlatedVolumeEffect,
            value = it.volume?.current, flags = 1 shl 20)) }
        publishPhoneVolume()
        val playing = c != null && c.playback == Playback.PLAYING && c.permitted && c.routedToPair
        onPlaying(playing)
        if (c?.playback == Playback.PAUSED) wasPaused = true
        else if (playing && wasPaused) { wasPaused = false; audioElsewhere = false; onResumed() }
        val commands = c?.takeIf { it.local }?.commandRevision
        val commanded = commands != null && commandsSeen != null && commands != commandsSeen
        if (commands != null) commandsSeen = commands
        coordinator.onMedia(MediaSnapshot(s, ++sequence, c?.target,
            c?.playback ?: Playback.UNKNOWN, c?.volume, c?.let(::allowed) == true,
            c != null, c?.routedToPair == true, c?.callActive == true,
            old?.target == c?.target && old?.transportRevision != c?.transportRevision,
            old?.target == c?.target && old?.volumeRevision != c?.volumeRevision &&
                !(givingBack != null && c?.volume?.current == givingBack),
            c?.observedPauseEffect, c?.observedVolumeEffect, c?.foreignDuckActive ?: false,
            c?.evidence ?: MediaEvidence.LOCAL_CORROBORATED,
            settings.automationsEnabled && settings.otherAppsEnabled,
            c?.correlatedPauseEffect, c?.correlatedVolumeEffect,
            c?.routeEvidence ?: RouteEvidence.UNAVAILABLE, commanded), input)
        settleVolume()
        publishRetention()
        scheduleTick()
        return c
    }

    /** Gives back a level that we lowered and could not raise in time. Never over a call, someone
     * else's attenuation or a level that is no longer the one we wrote. Also from a hidden app
     * without the consent for the background, once: undoing our own change is not a new action. */
    private fun settleVolume() {
        if (!coordinator.owesVolume) return
        rememberLowered()
        if (runCatching { environment.loweredVolumeMoved() }.getOrDefault(true)) return coordinator.forgetLowered()
        val now = (if (runCatching { environment.musicOnPair() }.getOrDefault(false)) phoneVolume() else null)
            ?: return coordinator.holdRise() // also while a call is on
        val c = previous
        val level = coordinator.settleVolume(now.volume, safe = c?.callActive != true && c?.foreignDuckActive != true,
            allowed = visible || settings.fluidifyBackgroundEnabled,
            audible = c?.playback == Playback.PLAYING || runCatching { environment.otherMediaPlaying() }.getOrDefault(true)) ?: return
        val accepted = runCatching { environment.writePhoneVolume(now, level) }.getOrDefault(false)
        trace.observe(QualificationEvent(QualificationStep.MEDIA_RESULT, QualificationPhase.UNCONFIRMED,
            session?.generation ?: 0, value = level, flags = if (accepted) 8 else 0))
        givingBack = level
        try { refresh() } finally { givingBack = null } // our own write is not the user's next choice
    }

    fun ear(value: EarState) {
        val s = session ?: return
        if (value == EarState.NONE) voiceAt = null
        val input = coordinator.status().inputEpoch
        refresh(input)
        coordinator.onEar(s, value, expectedInputEpoch = input)
        settleVolume()
        publishRetention()
        scheduleTick()
    }

    /** The pair plays from another device now. A pause of its own kind: no ear movement ends it. */
    fun audioMoved() {
        val s = session ?: return
        audioElsewhere = true
        val input = coordinator.status().inputEpoch
        refresh(input)
        coordinator.onAudioMoved(s, input)
        publishRetention()
        scheduleTick()
    }

    /** Nothing starts by itself here: the user, or the ears, may resume from now on. */
    fun audioReturned() {
        audioElsewhere = false
        coordinator.onAudioReturned(session ?: return)
        publishRetention()
    }

    fun conversation(active: Boolean) = conversation(active, detectorDisabled = false)

    private fun conversation(active: Boolean, detectorDisabled: Boolean) {
        val s = session ?: return
        voiceAt = if (active) clock.nowMillis() else null
        val input = coordinator.status().inputEpoch
        refresh(input)
        coordinator.onConversation(s, active, expectedInputEpoch = input, detectorDisabled = detectorDisabled)
        settleVolume()
        publishRetention()
        scheduleTick()
    }

    internal fun conversationSettingRequested(enabled: Boolean, atMs: Long) {
        if (session == null || atMs < maxOf(conversationRequestAt, conversationSettingAt)) return
        conversationRequestAt = atMs
        conversationOffAwaitingReport = !enabled
        setConversationBlocked(!enabled)
    }

    internal fun conversationSettingObserved(enabled: Boolean, atMs: Long) {
        if (session == null || atMs < maxOf(conversationRequestAt, conversationSettingAt)) return
        conversationSettingAt = atMs
        // A snapshot of the previous ON setting can arrive before the OFF echo.
        if (enabled && conversationOffAwaitingReport && atMs - conversationRequestAt < CONFIRMATION_WINDOW_MS) return
        conversationOffAwaitingReport = false
        setConversationBlocked(!enabled)
    }

    internal fun conversationActivity(rawStatus: Int, atMs: Long) {
        if (conversationBlocked || atMs < maxOf(conversationRequestAt, conversationSettingAt)) return
        when (rawStatus) {
            1, 2 -> conversation(true)
            6, 8, 9 -> conversation(false)
            else -> {
                if (voiceAt != null) voiceAt = clock.nowMillis()
                session?.let(coordinator::onVoiceReport)
            }
        }
    }

    private fun setConversationBlocked(blocked: Boolean) {
        if (conversationBlocked == blocked) return
        conversationBlocked = blocked
        // A disable ends the owned conversation even if the earbuds omit the end event.
        // The usual pause ownership, volume receipts and media guards still govern cleanup.
        if (blocked) conversation(false, detectorDisabled = true)
    }

    private fun scheduleTick() {
        val status = coordinator.status()
        // One timer: close steps while something is moving, else the nearer far bound of a
        // conversation or of a pause.
        val moving = status.pausePending || status.rampActive || status.volumeRising ||
            status.pauseAwaitsRead
        val delay = if (moving) 50L else listOfNotNull(status.speechLeftMillis, status.pauseLeftMillis)
            .minOrNull()?.coerceAtLeast(50L)
        if (delay == null) { tick?.close(); tick = null; return }
        // A far bound that has moved on meanwhile finds itself early when it fires, and waits again.
        val at = clock.nowMillis() + delay
        if (tick != null && tickFollowsRamp == moving && tickAt <= at) return
        tick?.close()
        tickAt = at
        tickFollowsRamp = moving
        val captured = epoch
        val input = status.inputEpoch
        tick = queue.later(delay) {
            if (captured == epoch) {
                tick = null
                refresh(input)
                coordinator.tick(input)
                settleVolume()
                publishRetention()
                scheduleTick()
            }
        }
    }

    override fun submit(effect: MediaEffect): Boolean {
        val captured = epoch
        val input = coordinator.status().inputEpoch
        trace.observe(QualificationEvent(QualificationStep.MEDIA_REQUEST, QualificationPhase.REQUESTED,
            effect.session.generation, sequence = effect.lease, token = effect.id, value = effect.action.ordinal))
        // Synchronous pre-validation: submit() must not claim acceptance for an effect
        // already known dead (upstream dispatches synchronously and reports the truth).
        val statusNow = coordinator.status()
        if (!authority() || effect.session != session || effect.lease != statusNow.lease ||
            effect.lease <= cancelledThrough || effect.id in cancelledEffects) return false
        queue.post {
            if (!authority() || captured != epoch || effect.lease <= cancelledThrough || effect.id in cancelledEffects ||
                effect.session != session || effect.lease != coordinator.status().lease ||
                input != coordinator.status().inputEpoch) { coordinator.onDispatched(effect, false, input); return@post }
            val c = refresh(input)
            // refresh may revoke the lease on account/route/permission/target/override change.
            if (c == null || !allowed(c) || c.target != effect.target ||
                effect.lease != coordinator.status().lease || effect.id in cancelledEffects) { coordinator.onDispatched(effect, false, input); return@post }
            // Our music was paused by us; whatever plays now was started by the person meanwhile. A
            // resume is spent by its attempt, so it cannot start later over it either.
            if (effect.action == MediaAction.PLAY && runCatching { environment.otherMediaPlaying() }.getOrDefault(false)) {
                coordinator.onDispatched(effect, false, input); publishRetention(); return@post
            }
            if (effect.action == MediaAction.SET_VOLUME && c.foreignDuckActive) { coordinator.onDispatched(effect, false, input); return@post }
            val accepted = environment.execute(effect.target, effect.action, effect.volume, effect.id)
            trace.observe(QualificationEvent(QualificationStep.MEDIA_RESULT, QualificationPhase.UNCONFIRMED,
                effect.session.generation, sequence = effect.lease, token = effect.id,
                value = alias(effect.target), flags = if (accepted) 1 else 0))
            // A read is not an acknowledgement. Origin receipts must arrive through observe.
            // Dispatch only opens the bounded transitional window of our own PLAY.
            coordinator.onDispatched(effect, accepted, input)
            publishRetention()
        }
        return true
    }

    override fun cancel(lease: Long) {
        cancelledThrough = maxOf(cancelledThrough, lease)
        cancelledEffects.clear()
    }
    override fun cancelEffect(effect: MediaEffect) { cancelledEffects.add(effect.id) }

    private fun phoneVolume(): PhoneStreamVolume? =
        if (session == null || !authority()) null else runCatching { environment.readPhoneVolume() }.getOrNull()

    private fun publishPhoneVolume() { onVolume(phoneVolume()?.volume) }

    /** Synchronous foreground user action on this same serial domain. The owner supplies a
     * dispatch-time guard captured from its admitted ticket before crossing to the handler.
     * Matching values still revoke ownership; neither a read nor a successful set is a receipt.
     */
    fun manualVolume(value: Int, stillCurrent: () -> Boolean = { true }): Boolean {
        val admitted = session ?: return false
        // No visibility requirement: tile/quick-settings volume is a background user
        // action too. The caller's stillCurrent guard remains the authority fence.
        if (!stillCurrent()) return false
        val before = phoneVolume() ?: return false
        if (value !in 0..before.volume.maximum) return false
        revokeManual()
        val now = phoneVolume()
        val accepted = authority() && session == admitted && stillCurrent() && now != null &&
            now.domain == before.domain && now.volume.maximum == before.volume.maximum &&
            value in 0..now.volume.maximum &&
            runCatching { environment.writePhoneVolume(now, value) }.getOrDefault(false)
        if (accepted) coordinator.onManualVolumeLevel()
        // Publish a fresh platform read, including after a rejected/failed set. No callback echo.
        publishPhoneVolume()
        trace.observe(QualificationEvent(QualificationStep.MEDIA_RESULT, QualificationPhase.UNCONFIRMED,
            admitted.generation, value = value, flags = if (accepted) 2 else 0))
        return accepted
    }

    fun gesture(action: AirPodsMediaGesture, expectedTarget: MediaTarget? = null): Boolean {
        val c = selected() ?: return false
        if ((expectedTarget != null && c.target != expectedTarget) || !accessible(c)) return false
        // Refused before it counts as a command: a pause of ours keeps its own way to end.
        if (starts(action, c) && (talking() || audioElsewhere ||
                runCatching { environment.otherMediaPlaying() }.getOrDefault(false))) return false
        coordinator.onManualTransportIntent()
        publishRetention()
        scheduleTick()
        val now = selected() ?: return false
        val accepted = now.target == c.target && accessible(now) && environment.gesture(now.target, action)
        trace.observe(QualificationEvent(QualificationStep.MEDIA_RESULT, QualificationPhase.UNCONFIRMED,
            session?.generation ?: 0, value = alias(now.target), flags = if (accepted) 4 else 0))
        return accepted
    }

    /** Whether the gesture would start music. Our own player, when it is neither playing nor paused,
     * is loading what was asked for: there the gesture pauses. */
    private fun starts(action: AirPodsMediaGesture, c: MediaCandidate): Boolean = when (action) {
        AirPodsMediaGesture.PLAY -> c.playback != Playback.PLAYING
        AirPodsMediaGesture.TOGGLE_PLAYBACK -> c.playback == Playback.PAUSED ||
            c.playback == Playback.UNKNOWN && (!c.local || c.knownEmptyLocal)
        else -> false
    }
    private fun talking() = voiceAt?.let { clock.nowMillis() - it < AirPodsAutomationCoordinator.SPEECH_SILENCE_MILLIS } == true

    private fun revokeManual() {
        // Manual volume revokes pause transport authority; the duck ends only once the user's
        // level is really written, so a refused write leaves its restore in place.
        coordinator.onManualTransportIntent()
        publishRetention()
        scheduleTick()
    }

    fun stop() {
        trace.observe(QualificationEvent(QualificationStep.MEDIA_CLOSE, QualificationPhase.REQUESTED, session?.generation ?: 0))
        epoch++
        observer?.close(); observer = null
        environment.configureExternal(false)
        tick?.close(); tick = null
        if (coordinator.holdsVolume) coordinator.lowered?.let {
            runCatching { environment.rememberLoweredVolume(it) } // in hand until this very moment
        }
        coordinator.stop()
        conversationBlocked = false
        conversationRequestAt = Long.MIN_VALUE
        conversationSettingAt = Long.MIN_VALUE
        conversationOffAwaitingReport = false
        environment.retainAutomation(null)
        // What this session leaves lowered stays remembered: its own rights ended before this.
        recalled = null; remembered = null; rememberedHeld = false
        session = null; previous = null
        cancelledEffects.clear()
        onVolume(null)
        onPlaying(false)
        wasPaused = false
        voiceAt = null; audioElsewhere = false; commandsSeen = null
        targetAliases.clear()
        trace.observe(QualificationEvent(QualificationStep.MEDIA_CLOSE, QualificationPhase.COMPLETED))
    }

    /** Again when a conversation lets go of it: its time runs from there. */
    private fun rememberLowered() {
        val lowered = coordinator.lowered
        val held = lowered != null && coordinator.holdsVolume
        if (lowered == remembered && held == rememberedHeld) return
        remembered = lowered; rememberedHeld = held
        runCatching { environment.rememberLoweredVolume(lowered) }
    }

    private fun publishRetention() {
        rememberLowered()
        val status = coordinator.status()
        val retained = status.pausePending || status.ownsPause || status.volumeOwned || status.rampActive
        environment.retainAutomation(previous?.takeIf { retained && allowed(it) }?.target)
    }
}
