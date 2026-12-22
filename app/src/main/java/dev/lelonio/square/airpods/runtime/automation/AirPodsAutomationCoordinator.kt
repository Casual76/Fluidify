// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.automation

import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure Kotlin C5 policy. All calls serialized by this monitor; host must not call back inline.
 * No Android, codec, jobs or timers. Owner's cancellable scope feeds tick() while rampActive or
 * pausePending; closing that scope and stop() leaves no scheduled work here. Events carry the
 * current session; cached events use live=false and establish baselines without effects.
 * Async adapters MUST capture status().inputEpoch at registration and pass expectedInputEpoch
 * on every callback/tick. Defaults are for direct synchronous calls only. Re-register after
 * configure; normalize/deduplicate RX in arrival order before calling this policy.
 * Derived semantics: pinned LibrePods AirPodsService ear/CA behavior, corrected by F1 C5.
 */
class AirPodsAutomationCoordinator(private val host: MediaHost, private val clock: AutomationClock) {
    private var config: AutomationConfig? = null
    private var session: AutomationSession? = null
    private var lease = 0L
    private var inputEpoch = 0L
    private var nextId = 0L
    private var media: MediaSnapshot? = null
    private var sequence = Long.MIN_VALUE
    private var ear: EarState? = null
    private var conversation: Boolean? = null
    private val reasons = mutableSetOf<PauseReason>()
    // Origin belongs to the actual PAUSE request, never to the current set of blockers.
    private data class PendingPause(val effect: MediaEffect, val deadline: Long, val origin: PauseReason,
        // LibrePods semantics: ownership is decided by "we dispatched the PAUSE and the
        // target then paused", not by a correlated receipt id. Receipts stay telemetry.
        val dispatched: Boolean = false)
    private data class OwnedPause(val target: MediaTarget, val origin: PauseReason, val since: Long)
    // dispatchedUntil: set only when the host actually handed this PLAY to its target. It bounds
    // the window in which a transitional state can be that target executing our resume.
    private data class PendingResume(val effect: MediaEffect, val earDependent: Boolean,
        val dispatchedUntil: Long? = null)
    private var pendingResume: PendingResume? = null
    private var pending: PendingPause? = null
    private var ownedPause: OwnedPause? = null
    private data class Duck(
        val target: MediaTarget, var initial: Int, val maximum: Int,
        var lastWrite: Int, var goal: Int, var from: Int, var started: Long,
        var awaiting: MediaEffect? = null, var deadline: Long = 0,
        var awaitingDispatched: Boolean = false,
        var restoring: Boolean = false,
        var observedWrite: Boolean = false,
        // A manual transport command forfeits pause/resume, not this volume baseline.
        // Only that explicit intervention permits retaining it through a loading state.
        var transportOverridden: Boolean = false,
        // Receipt already present at baseline or consumed at the last confirmed write.
        // Its persistence at lastWrite is neither a new ACK nor interference.
        var lastEvidence: Long? = null,
        // Speech may start/end while the previous write is still being observed. Keep its
        // original receipt deadline, then begin the new direction at the confirmed level.
        var restartAfterObservation: Boolean = false,
        // Steps actually submitted, kept after their deadlines so a late receipt of
        // any of them is recognized as ours instead of a foreign volume move.
        val stepIds: ArrayDeque<Long> = ArrayDeque(),
        // The last level the host really wrote for us; null while the phone is at a level of others.
        var written: Int? = null,
    )
    private var duck: Duck? = null
    /** A level lowered by us whose duck ended before giving it back: a call, someone else's
     * attenuation, another player, the background. It is given back at the first safe moment,
     * only while the phone is still at exactly the level we wrote, and only for
     * [LOWERED_LIFETIME_MILLIS] after we last had it in hand ([since]): whoever has listened at that
     * level for longer must not hear it jump. [rising] is the start of a rise under way from [from]. */
    private data class Owed(val target: MediaTarget?, val baseline: Int, val written: Int, val maximum: Int,
        val since: Long, val from: Int = written, val rising: Long? = null)
    private var owed: Owed? = null
    private fun due(): Owed? {
        if (owed?.let { clock.nowMillis() - it.since >= LOWERED_LIFETIME_MILLIS } == true) owed = null
        return owed
    }
    // Reasons that arrived while the player was loading, however long that takes (it may be waiting
    // for the network): there was nothing to pause, and the PAUSE waits for the music to start.
    // A player can say «playing» before its output is on, and is then not on the pair yet: they stay
    // until a PAUSE is accepted, for [LOADED_MILLIS] from there ([loadedAt]).
    // Each one leaves as soon as it ends, and all of them with a command of the person. Another
    // app tells no command, and its UNKNOWN also means stopped for good: there the wait is bounded.
    private val whenLoaded = mutableSetOf<PauseReason>()
    private var whenLoadedTarget: MediaTarget? = null
    private var whenLoadedUntil = Long.MAX_VALUE
    private var loadedAt: Long? = null
    private var lastKnownPlayback: Playback? = null
    // From a voice start to its end, whatever happens to the player meanwhile.
    private var speaking = false
    // The user moved the volume while talking: until the talk ends, it is theirs.
    private var volumeByHand = false
    private var lastVoice = 0L
    // Ended by taking the buds off while the ears govern nothing: its pause resumes in the ears.
    private var resumeInEars = false
    // A manual transport intent while out-of-ear suppresses the repeated-NONE re-pause
    // until the buds are worn again: pressing play by hand must stick.
    private var earManualOverride = false

    /** Reconfigure revokes every effect. Only live ear history of the same session survives. */
    @Synchronized fun configure(value: AutomationConfig, generation: Long) {
        val newSession = AutomationSession(value.pairId, generation)
        if (config == value && session == newSession) return
        val same = session == newSession
        val liveEar = ear.takeIf { same }
        if (same) dropDuck()
        val stillOwed = owed.takeIf { same }
        val stillSpeaking = same && speaking && value.enabled && value.conversationEnabled
        val stillByHand = stillSpeaking && volumeByHand
        clear()
        ear = liveEar
        owed = stillOwed
        speaking = stillSpeaking
        volumeByHand = stillByHand
        config = value
        session = newSession
    }

    /** Stop/disconnect/revoke/unpair: no PLAY or volume rollback during cleanup. */
    @Synchronized fun stop() {
        if (session == null && config == null) return
        clear()
        session = null
        config = null
    }

    /** An explicit volume intent or blanket revocation consumes all authority, keeping sensor baselines.
     * No cleanup PLAY/restore; duplicates cannot reacquire, but a new ear transition still can.
     * Keep inputEpoch: observations remain current, while the cancelled lease fences old effects.
     */
    @Synchronized fun onManualIntent() { earManualOverride = true; invalidateEffects() }

    /** Manual play/pause/seek/skip consumes transport only. Keep the same duck lease and
     * pending receipt/deadline; a volume command still uses onManualIntent() above.
     */
    @Synchronized fun onManualTransportIntent() {
        earManualOverride = true
        abandonTransportEffects()
        reasons.clear()
        whenLoaded.clear()
    }

    /**
     * Host notice that an accepted PLAY of the current lease was actually dispatched. From then,
     * for observationTimeoutMillis only, an UNKNOWN (e.g. BUFFERING) report can be the target
     * executing that resume and does not forfeit the remaining effect. It grants nothing: no
     * ownership, receipt or new command. Overrides and every other UNKNOWN still revoke.
     */
    @Synchronized fun onDispatched(effect: MediaEffect, accepted: Boolean,
        expectedInputEpoch: Long = inputEpoch) {
        val c = config ?: return
        if (expectedInputEpoch != inputEpoch || effect.session != session || effect.lease != lease) return
        // Dispatch truth (FIX-11/12): an accepted PAUSE becomes ownership-eligible the
        // moment the target actually pauses; a rejected dispatch frees its slot at once
        // instead of lingering until a deadline abandons unrelated effects.
        pending?.takeIf { it.effect.id == effect.id }?.let { p ->
            pending = if (accepted) p.copy(dispatched = true) else null
            if (accepted) whenLoaded.clear() else forgetUnlandedMove(p)
        }
        if (accepted && effect.action == MediaAction.SET_VOLUME)
            duck?.takeIf { effect.id in it.stepIds }?.written = effect.volume
        duck?.takeIf { it.awaiting?.id == effect.id }?.let {
            if (accepted) it.awaitingDispatched = true else it.awaiting = null
        }
        val r = pendingResume?.takeIf { it.effect.id == effect.id } ?: return
        pendingResume = if (accepted) r.copy(dispatchedUntil = clock.nowMillis() + c.observationTimeoutMillis)
            else null
    }

    private fun resumeInFlight(): Boolean =
        pendingResume?.dispatchedUntil?.let { clock.nowMillis() < it } == true

    private fun clear() {
        host.cancel(lease)
        lease++
        inputEpoch++
        media = null
        sequence = Long.MIN_VALUE
        ear = null
        earManualOverride = false
        conversation = null
        reasons.clear()
        pending = null
        ownedPause = null
        pendingResume = null
        duck = null
        owed = null
        speaking = false
        volumeByHand = false
        resumeInEars = false
        whenLoaded.clear()
        lastKnownPlayback = null
    }

    // Route-to-pair is deliberately not a play/pause condition (upstream sends the
    // global media key to the active session); it stays required only where a wrong
    // route would be destructive (audio disconnect, handled by the runtime).
    private fun eligible(s: MediaSnapshot?): Boolean = s != null && s.target != null &&
        s.permitted && s.unambiguous && !s.callActive &&
        (s.evidence != MediaEvidence.EXTERNAL_BEST_EFFORT || s.routedToPair || s.routeEvidence != RouteEvidence.UNAVAILABLE) &&
        (s.evidence != MediaEvidence.EXTERNAL_BEST_EFFORT || s.externalBestEffortConsented)

    private fun pauseEvidence(s: MediaSnapshot): Long? = when (s.evidence) {
        MediaEvidence.LOCAL_CORROBORATED -> s.observedPauseEffect
        MediaEvidence.EXTERNAL_BEST_EFFORT -> s.correlatedPauseEffect.takeIf { s.externalBestEffortConsented }
    }
    private fun volumeEvidence(s: MediaSnapshot): Long? = when (s.evidence) {
        MediaEvidence.LOCAL_CORROBORATED -> s.observedVolumeEffect
        MediaEvidence.EXTERNAL_BEST_EFFORT -> s.correlatedVolumeEffect.takeIf { s.externalBestEffortConsented }
    }

    @Synchronized fun onMedia(snapshot: MediaSnapshot, expectedInputEpoch: Long = inputEpoch) {
        if (expectedInputEpoch != inputEpoch || snapshot.session != session || snapshot.sequence <= sequence) return
        sequence = snapshot.sequence
        val old = media
        media = snapshot
        if (old?.target?.applicationId != snapshot.target?.applicationId || old?.target?.sessionId != snapshot.target?.sessionId) {
            lastKnownPlayback = null
        }
        if (snapshot.playback != Playback.UNKNOWN) lastKnownPlayback = snapshot.playback
        // What they ask for now is not what was loading then, and pressing play by hand must stick.
        if (snapshot.personCommand && ear == EarState.NONE) earManualOverride = true
        if (snapshot.personCommand || waitIsOver(snapshot)) whenLoaded.clear()
        loadedAt = if (snapshot.playback == Playback.PLAYING) loadedAt ?: clock.nowMillis() else null
        if (whenLoaded.isNotEmpty() && loadedAt?.let { clock.nowMillis() - it >= LOADED_MILLIS } == true) {
            // It plays somewhere else, or cannot be paused: it is theirs, like any other.
            whenLoaded.clear()
            reasons.remove(PauseReason.OTHER_DEVICE)
        }
        // A manual-play attestation must be latched even on a snapshot that is not
        // (or no longer) eligible: the override is exactly what invalidated it. A pending
        // PAUSE attests only once dispatched: a fenced queued effect never reached the player.
        if (snapshot.transportOverride && snapshot.playback == Playback.PLAYING &&
            (ownedPause != null || pending?.dispatched == true ||
                (snapshot.evidence == MediaEvidence.EXTERNAL_BEST_EFFORT && old?.playback != Playback.PLAYING))) {
            earManualOverride = true
        }
        if (!eligible(snapshot) || !eligible(old) || old?.target != snapshot.target || old?.evidence != snapshot.evidence ||
            old?.callActive != snapshot.callActive) {
            invalidateEffects()
            // Media authority and sensor history have different lifetimes. A validated live
            // ear baseline belongs to this Bluetooth session, including before music starts.
            // Keep it for the NEXT physical transition; this read never replays an ear effect.
            // Stop/new session and UNKNOWN/cache ear input still reset that baseline.
            conversation = null
            return
        }
        // Playing again on this phone is the only thing that ends a pause for moved audio, and it
        // also ends one for the ears. The end of a loading that was already under way does neither:
        // nobody asked for it since. The start itself counts as a transport override, so the PAUSE
        // waits for a clean read.
        val loaded = snapshot.playback == Playback.PLAYING && whenLoaded.isNotEmpty()
        if (loaded) reasons.addAll(whenLoaded)
        else if (snapshot.playback == Playback.PLAYING && (old?.playback != Playback.PLAYING || snapshot.transportOverride))
            reasons.remove(PauseReason.OTHER_DEVICE)
        if (snapshot.transportOverride) {
            abandonTransportEffects()
            if (snapshot.playback == Playback.PLAYING && !loaded) playedAgain()
        } else if (snapshot.playback == Playback.UNKNOWN) {
            // UNKNOWN can be our bounded dispatched PLAY or loading after an explicit manual
            // transport override. The latter retains volume only, never pause/resume authority.
            // Identity, route, permission, volume interference and receipt bounds still apply.
            if (!resumeInFlight() && duck?.transportOverridden != true) abandonEffects()
        } else {
            pending?.let { p ->
                if (clock.nowMillis() >= p.deadline) dropPendingPause()
                else if (snapshot.playback == Playback.PAUSED) {
                    val observed = pauseEvidence(snapshot)
                    if (observed == p.effect.id || (observed == null && p.dispatched)) {
                        if (reasons.isNotEmpty()) ownedPause = OwnedPause(snapshot.target!!, p.origin, clock.nowMillis())
                        pending = null
                    } else if (observed != null) {
                        host.cancelEffect(p.effect)
                        pending = null
                    }
                    // Exo's application state may precede the sink/native receipt.
                    // Unattributed PAUSED grants nothing; keep only the bounded
                    // pending request until matching evidence, override or timeout.
                }
            }
            if (snapshot.playback == Playback.PLAYING && ownedPause != null) {
                ownedPause = null
                if (!loaded) playedAgain()
            }
            // The first PLAYING closes the transitional window. It is not a receipt and
            // grants nothing; interventions are the adapter's transportOverride.
            if (snapshot.playback == Playback.PLAYING && pendingResume?.dispatchedUntil != null) pendingResume = null
        }
        duck?.let { d ->
            val v = snapshot.volume
            val a = d.awaiting
            val receipt = volumeEvidence(snapshot)
            val newReceipt = receipt != null && receipt != d.lastEvidence
            // Duck and pause have separate fates from here on: nothing in this branch
            // may abandon an owned pause, and a duck step never waits for a receipt
            // to keep ramping (upstream ramps unconditionally and always restores).
            if (v == null || v.maximum != d.maximum || snapshot.foreignDuckActive) dropDuck()
            // A volume revision caused by our own step landing is not an override:
            // rebasing on it would move the restore target to the ducked level.
            else if (snapshot.volumeOverride && !(snapshot.evidence == MediaEvidence.EXTERNAL_BEST_EFFORT &&
                v.current == a?.volume)) yieldVolume()
            else if (a != null) {
                if (clock.nowMillis() >= d.deadline) { d.awaiting = null; d.lastWrite = v.current
                    if (d.restoring && d.lastWrite == d.initial) duck = null }
                else if (newReceipt && receipt == a.id) {
                    d.lastWrite = v.current
                    d.lastEvidence = receipt
                    d.observedWrite = true
                    d.stepIds.remove(a.id)
                    d.awaiting = null
                    if (d.restartAfterObservation) {
        d.restartAfterObservation = d.awaiting != null
                        d.from = d.lastWrite
                        d.started = clock.nowMillis()
                    }
                    if (d.restoring && d.lastWrite == d.initial) duck = null
                } else if (newReceipt && receipt != null && receipt in d.stepIds) {
                    // An earlier step of ours landing late while a newer one is in
                    // flight: accept its level; never mistake it for a foreign move.
                    d.stepIds.remove(receipt)
                    d.lastWrite = v.current
                    d.lastEvidence = receipt
                    d.observedWrite = true
                } else if (v.current != d.lastWrite && (v.current != a.volume || newReceipt)) {
                    yieldVolume()
                } else if (newReceipt) rebaseDuck(d, v.current)
                // A matching requested level with no new receipt is only a pending read.
                // It grants no ownership and never extends the original receipt deadline.
            } else if (newReceipt && receipt != null && receipt in d.stepIds) {
                // Our expired step landing late: accept its level, never rebase the
                // baseline onto it, or the conversation-end restore target is lost.
                d.lastWrite = v.current
                d.lastEvidence = receipt
                d.observedWrite = true
                d.stepIds.remove(receipt)
                if (d.restartAfterObservation) {
                    d.restartAfterObservation = false
                    d.from = d.lastWrite
                    d.started = clock.nowMillis()
                }
                if (d.restoring && d.lastWrite == d.initial) duck = null
            } else if (v.current != d.lastWrite) yieldVolume()
            else if (newReceipt) rebaseDuck(d, v.current)
        }
        // The timer sleeps with the phone, the clock does not.
        if (speechSilent()) speechExpires()
        forgetOldPause()
        if (loaded && !snapshot.transportOverride && snapshot.routedToPair) {
            // The one that lasts longest is the origin: only its own end may resume.
            listOf(PauseReason.OTHER_DEVICE, PauseReason.EAR, PauseReason.CONVERSATION).firstOrNull { it in whenLoaded }
                ?.let(::acquire)
        }
    }

    /** Music that goes on in spite of a pause has been asked for: none of its reasons holds any more,
     * and one left behind (a conversation whose end was lost) would hold back the next resume. */
    private fun playedAgain() { reasons.remove(PauseReason.EAR); reasons.remove(PauseReason.CONVERSATION) }

    private fun ours(s: MediaSnapshot) = s.target != null && s.evidence == MediaEvidence.LOCAL_CORROBORATED

    private fun waitIsOver(s: MediaSnapshot): Boolean = when {
        s.target == null -> false
        s.target.applicationId != whenLoadedTarget?.applicationId -> true
        // The song that comes may be given to another player of ours.
        ours(s) -> false
        else -> s.target.sessionId != whenLoadedTarget?.sessionId || s.playback == Playback.PAUSED ||
            clock.nowMillis() >= whenLoadedUntil
    }

    private fun invalidateEffects() {
        abandonEffects()
        reasons.clear()
    }

    /** A pause that never landed within its window: drop only the pause slot.
     * The duck and its volume baseline are unrelated and keep their own fate. */
    private fun dropPendingPause() {
        pending?.let { host.cancelEffect(it.effect); forgetUnlandedMove(it) }
        pending = null
    }

    /** Music that kept playing here is not paused for another device: the ears still count. */
    private fun forgetUnlandedMove(pause: PendingPause) {
        if (pause.origin == PauseReason.OTHER_DEVICE) reasons.remove(PauseReason.OTHER_DEVICE)
    }

    /** Dropping a duck must also cancel its queued step: an un-cancelled SET_VOLUME
     * already in the host queue would land after the duck is gone and overwrite
     * whatever level superseded it (manual choice, new volume domain, foreign duck).
     * A level already lowered is remembered: see [settleVolume]. */
    private fun dropDuck() {
        val d = duck ?: return
        d.awaiting?.let { host.cancelEffect(it) }
        d.written?.takeIf { it != d.initial }?.let { owed = Owed(d.target, d.initial, it, d.maximum, clock.nowMillis()) }
        duck = null
    }

    @get:Synchronized val owesVolume: Boolean get() = due() != null
    /** Lowered, and still governed by a conversation of this session. */
    @get:Synchronized val holdsVolume: Boolean get() = duck != null

    /** What a session that died now would leave behind, for the next one on the same pair. */
    @get:Synchronized val lowered: LoweredVolume? get() =
        duck?.let { d -> d.written?.takeIf { it != d.initial }?.let { LoweredVolume(d.initial, it, d.maximum) } }
            ?: due()?.let { LoweredVolume(it.baseline, it.written, it.maximum) }

    /** An earlier session of this pair ended before giving the level back. It counts exactly like
     * one of this session: only while the phone is still where that session left it. */
    @Synchronized fun recall(value: LoweredVolume) {
        if (session != null && duck == null && owed == null)
            owed = Owed(null, value.baseline, value.written, value.maximum, clock.nowMillis() - value.ageMillis)
    }

    /** Somebody moved it while nobody here could see: it may be back at our level by chance. */
    @Synchronized fun forgetLowered() { owed = null }

    /** The phone's volume cannot be read or is not the pair's now: no rise goes on unseen. */
    @Synchronized fun holdRise() { owed = owed?.let { it.copy(from = it.written, rising = null) } }

    /** The next level to write now, or null. [current] is the phone's own volume on the pair,
     * [safe] that nobody else governs it. Any other level is somebody's choice: nothing is owed.
     * What this session lowered it may also undo behind the scenes; for an earlier session's the
     * app must be [allowed] to act now. While the same player goes on and the user is still
     * talking, the level can wait. When something [audible] is on it rises like at the end of any
     * conversation, never in one jump. */
    @Synchronized fun settleVolume(current: MediaVolume, safe: Boolean, allowed: Boolean, audible: Boolean): Int? {
        val due = due() ?: return null
        if (current.maximum != due.maximum || current.current != due.written) { yieldVolume(); return null }
        val samePlayer = media?.target?.let { it.applicationId == due.target?.applicationId &&
            it.sessionId == due.target.sessionId && it.sessionGeneration == due.target.sessionGeneration } == true
        if (!safe || duck != null || (due.target == null && !allowed) || (speaking && config?.conversationDuck == true && eligible(media) && samePlayer)) {
            holdRise()
            return null
        }
        if (!audible) { owed = null; return due.baseline }
        val began = due.rising ?: clock.nowMillis()
        val next = rampLevel(due.from, due.baseline, began)
        owed = if (next == due.baseline) null else due.copy(written = next, rising = began)
        return next.takeIf { it != current.current }
    }

    private fun rampLevel(from: Int, goal: Int, began: Long): Int {
        val whole = config?.rampMillis ?: 0L
        val fraction = if (whole == 0L) 1.0 else ((clock.nowMillis() - began).toDouble() / whole).coerceIn(0.0, 1.0)
        return (from + (goal - from) * fraction).roundToInt()
    }

    /** Someone else's receipt at a level nobody moved: no proof of a choice, only that the level
     * is no longer known to be ours. The duck goes on from it. */
    private fun rebaseDuck(d: Duck, level: Int) {
        d.awaiting?.let { host.cancelEffect(it) }
        d.initial = level
        d.written = null
        d.lastWrite = level
        d.from = level
        d.awaiting = null
        d.restartAfterObservation = false
        d.started = clock.nowMillis()
        if (d.restoring) d.goal = level
        if (d.restoring && d.lastWrite == d.goal) duck = null
    }

    /** Whoever moves the volume while we hold it wins: the phone's keys, a swipe on a stem, the PC.
     * We neither lower it again before the conversation ends nor touch it at the end. */
    private fun yieldVolume() {
        duck?.awaiting?.let { host.cancelEffect(it) }
        duck = null
        owed = null
        volumeByHand = speaking
    }

    /** The user just set this exact level by hand, in the app: like a key, it wins. */
    @Synchronized fun onManualVolumeLevel() {
        yieldVolume()
    }

    private fun abandonTransportEffects() {
        // Individual cancellation fences queued transport without cancelling a volume
        // write that may already have applied; its receipt is still required to restore.
        pending?.let { host.cancelEffect(it.effect) }
        pendingResume?.let { host.cancelEffect(it.effect) }
        pending = null
        ownedPause = null
        pendingResume = null
        duck?.transportOverridden = true
    }

    private fun abandonEffects() {
        host.cancel(lease)
        lease++
        pending = null
        ownedPause = null
        pendingResume = null
        dropDuck()
    }

    @Synchronized fun onEar(eventSession: AutomationSession, value: EarState, live: Boolean = true,
        expectedInputEpoch: Long = inputEpoch) {
        val c = config ?: return
        if (expectedInputEpoch != inputEpoch || eventSession != session) return
        val before = ear
        // A live UNKNOWN sample is a glitch frame: it neither updates the baseline nor
        // poisons the next valid transition (it used to eat both the resume and the
        // following transition). Cache/non-live input still cleans up below.
        if (live && value == EarState.UNKNOWN) return
        ear = if (live) value else null
        // Nobody talks through earbuds that are not in the ears, whether or not the ears pause.
        if (live && value == EarState.NONE) speechEndsOutOfEars(c)
        else if (live && resumeInEars) { resumeInEars = false; release(PauseReason.CONVERSATION) }
        // Observation is not permission to act. Retain the first live baseline even while
        // disabled; enabling never replays it, but the next physical transition can act.
        if (!c.enabled || !c.earEnabled) return
        if (!live) {
            invalidateEarResume()
            return
        }
        // Cold start counts as NONE, like upstream's default: a first worn sample is an
        // insertion (release still requires an owned pause); a first NONE with music
        // playing pauses like any repeated NONE.
        val from = before ?: EarState.NONE
        if (from == value) {
            // A repeated NONE while music plays re-pauses (upstream checks every packet).
            if (value == EarState.NONE && !earManualOverride) acquire(PauseReason.EAR)
            return
        }
        if (value != EarState.NONE) earManualOverride = false
        if (from == EarState.BOTH && value != EarState.BOTH ||
            isMono(from) && value == EarState.NONE) acquire(PauseReason.EAR)
        else if (from == EarState.NONE && value != EarState.NONE ||
            isMono(from) && value == EarState.BOTH) release(PauseReason.EAR)
        // L <-> R: preserve the reason, no new action.
    }

    /** The end message may never arrive once the buds are off. Never a PLAY into empty ears. */
    private fun speechEndsOutOfEars(c: AutomationConfig) {
        // Also one already given up for silence: its pause is still ours, and now the ears'.
        if (!speaking && PauseReason.CONVERSATION !in reasons) return
        speaking = false
        volumeByHand = false
        conversation = false
        // With the ears governing, the removal itself holds the pause from here (see onEar).
        if (c.earEnabled) { reasons.remove(PauseReason.CONVERSATION); whenLoaded.remove(PauseReason.CONVERSATION) }
        else resumeInEars = PauseReason.CONVERSATION in reasons
        finishDuck()
    }

    /** No word from the detector for too long: the end was lost, or they are still talking. The
     * volume goes back and nothing starts by itself. A pause stays ours: the real end, or the buds
     * taken off and put back, can still resume the music. */
    private fun speechExpires() {
        speaking = false
        volumeByHand = false
        conversation = null // whatever comes next, a start or an end, is news
        whenLoaded.remove(PauseReason.CONVERSATION)
        finishDuck()
    }

    private fun speechSilent() = speaking && clock.nowMillis() - lastVoice >= SPEECH_SILENCE_MILLIS

    /** Any other report of the detector during a conversation: it is still following the voice. */
    @Synchronized fun onVoiceReport(eventSession: AutomationSession) {
        if (speaking && eventSession == session) lastVoice = clock.nowMillis()
    }

    /** Another host is proven to have taken the audio. Not an ear event: the ear state, and what
     * the next real movement means, stay as they were. */
    @Synchronized fun onAudioMoved(eventSession: AutomationSession, expectedInputEpoch: Long = inputEpoch) {
        val c = config ?: return
        if (expectedInputEpoch != inputEpoch || eventSession != session || !c.enabled || !c.earEnabled) return
        acquire(PauseReason.OTHER_DEVICE)
        // Still playing with no pause of ours on its way: there is nothing to hold back later.
        if (media?.playback == Playback.PLAYING && pending == null) reasons.remove(PauseReason.OTHER_DEVICE)
    }

    /** The audio is on this phone again. Never a PLAY: a pause made for that alone stays the user's. */
    @Synchronized fun onAudioReturned(eventSession: AutomationSession) {
        if (eventSession != session) return
        whenLoaded.remove(PauseReason.OTHER_DEVICE)
        reasons.remove(PauseReason.OTHER_DEVICE)
        if (reasons.isNotEmpty()) return
        pending?.let { host.cancelEffect(it.effect) }
        pending = null
        ownedPause = null
    }

    /** Unknown/cache/baseline is cleanup, never a release that can emit PLAY. */
    private fun invalidateEarResume() {
        reasons.remove(PauseReason.EAR)
        whenLoaded.remove(PauseReason.EAR)
        // CA cannot inherit a request originally issued by EAR. Conversely, an active
        // CA-origin pause survives ear uncertainty, even if EAR joined in the meantime.
        fun invalid(origin: PauseReason) = origin == PauseReason.EAR ||
            (origin == PauseReason.CONVERSATION && PauseReason.CONVERSATION !in reasons)
        pending?.takeIf { invalid(it.origin) }?.let {
            host.cancelEffect(it.effect)
            pending = null
        }
        if (ownedPause?.let { invalid(it.origin) } == true) ownedPause = null
        pendingResume?.takeIf { it.earDependent }?.let {
            host.cancelEffect(it.effect)
            pendingResume = null
        }
    }

    /** Live voice events, or an explicit detector disable ending the current conversation. */
    @Synchronized fun onConversation(eventSession: AutomationSession, active: Boolean, live: Boolean = true,
        expectedInputEpoch: Long = inputEpoch, detectorDisabled: Boolean = false) {
        val c = config ?: return
        if (expectedInputEpoch != inputEpoch || eventSession != session || !c.enabled || !c.conversationEnabled) return
        // After such a silence a start is a new one, even if the end before it was lost.
        if (live && active && speechSilent()) { conversation = null; volumeByHand = false }
        val before = conversation
        if (!live) {
            conversation = null // cached state cannot suppress a subsequent fresh live activation
            reasons.remove(PauseReason.CONVERSATION)
            whenLoaded.remove(PauseReason.CONVERSATION)
            abandonEffects()
            return
        }
        conversation = active
        speaking = active
        if (!active) volumeByHand = false
        lastVoice = clock.nowMillis()
        if (active) resumeInEars = false
        if (before == active) return
        // Unlike ear's first-RX baseline, a live voice start is actionable immediately.
        if (active) {
            if (c.conversationPause) acquire(PauseReason.CONVERSATION)
            if (c.conversationDuck) startDuck()
        } else {
            if (c.conversationPause) release(PauseReason.CONVERSATION)
            if (detectorDisabled) duck?.let { volume ->
                volume.awaiting?.takeUnless { volume.awaitingDispatched }?.let {
                    host.cancelEffect(it)
                    volume.awaiting = null
                }
            }
            finishDuck()
        }
    }

    private fun isMono(e: EarState) = e == EarState.LEFT || e == EarState.RIGHT

    private fun acquire(reason: PauseReason) {
        // A new blocker must also revoke a previously queued resume.
        pendingResume?.let { host.cancelEffect(it.effect) }
        pendingResume = null
        reasons.add(reason)
        val s = media ?: return
        if (s.playback == Playback.UNKNOWN && (ours(s) || lastKnownPlayback == Playback.PLAYING)) {
            if (whenLoaded.isEmpty()) whenLoadedUntil = clock.nowMillis() + LOADING_MILLIS
            whenLoaded.add(reason)
            whenLoadedTarget = s.target
        }
        if (!eligible(s) || s.transportOverride || s.playback != Playback.PLAYING ||
            pending != null || ownedPause != null) return
        val e = effect(MediaAction.PAUSE) ?: return
        if (host.submit(e)) pending = PendingPause(e, clock.nowMillis() + config!!.observationTimeoutMillis, reason)
    }

    /** Resume policy per pause reason; the ear-reinsertion option never gates the CA one. */
    private fun resumes(reason: PauseReason): Boolean = when (reason) {
        PauseReason.CONVERSATION -> config?.conversationPause == true
        PauseReason.EAR -> config?.earResumeEnabled == true
        PauseReason.OTHER_DEVICE -> false
    }

    /** Hours later they have moved on: neither an ear nor two words may start the music again, and
     * the player need not be kept ready. */
    private fun forgetOldPause() {
        if (ownedPause?.let { clock.nowMillis() - it.since >= PAUSE_LIFETIME_MILLIS } == true) ownedPause = null
    }

    private fun release(reason: PauseReason) {
        forgetOldPause()
        whenLoaded.remove(reason)
        if (!reasons.remove(reason) || reasons.isNotEmpty()) return
        val s = media
        val owner = ownedPause
        // Both the origin of the owned PAUSE and the blocker released last must allow resume:
        // CA end never resumes an EAR-origin pause without the ear option, and a reinsertion
        // ending a CA-origin pause still respects that option.
        val mayPlay = owner != null && resumes(owner.origin) && resumes(reason) && eligible(s) &&
            owner.target == s?.target && s?.playback == Playback.PAUSED &&
            s?.transportOverride == false
        pending?.let { host.cancelEffect(it.effect) }
        pending = null
        ownedPause = null // consume before submit, including failure
        if (mayPlay) effect(MediaAction.PLAY)?.let {
            if (host.submit(it)) pendingResume = PendingResume(it,
                owner!!.origin == PauseReason.EAR || reason == PauseReason.EAR)
        }
    }

    private fun effect(action: MediaAction, volume: Int? = null): MediaEffect? {
        val s = media ?: return null
        if (!eligible(s) || config?.enabled != true) return null
        // A player/provider can outlive this coordinator and retain its last receipt.
        // Never reuse that receipt as a new command ID: freshness must remain observable.
        val retained = listOfNotNull(s.observedPauseEffect, s.observedVolumeEffect,
            s.correlatedPauseEffect, s.correlatedVolumeEffect)
        do { nextId++ } while (nextId in retained)
        return MediaEffect(nextId, lease, session ?: return null, s.target ?: return null, action, volume)
    }

    private fun startDuck() {
        val s = media ?: return
        val c = config ?: return
        val v = s.volume ?: return
        if (volumeByHand) return
        val existing = duck
        if (existing != null) {
            if (existing.restoring) {
                existing.restoring = false
                existing.from = existing.lastWrite
                val base = if (c.volumeMode == VolumeMode.RELATIVE) existing.initial else existing.maximum
                existing.goal = min(existing.initial,
                    (base.toDouble() * c.clampedVolumePercent / 100).roundToInt())
                existing.started = clock.nowMillis()
                existing.restartAfterObservation = existing.awaiting != null
            }
            return
        }
        if (!eligible(s) || s.foreignDuckActive || s.volumeOverride ||
            s.playback == Playback.UNKNOWN) return
        // The level read now is another output's: what is owed to the pair is not decided on it.
        if (owed != null && !s.routedToPair) return
        // Still at the level of an interrupted duck: go on from it, with its own starting level.
        val due = due()?.takeIf { it.maximum == v.maximum && it.written == v.current }
        val initial = due?.baseline ?: v.current
        val base = if (c.volumeMode == VolumeMode.RELATIVE) initial else v.maximum
        val goal = min(initial, (base.toDouble() * c.clampedVolumePercent / 100).roundToInt())
        if (goal == v.current && due == null) return
        owed = null
        duck = Duck(s.target!!, initial, v.maximum, v.current, goal, v.current, clock.nowMillis(),
            lastEvidence = volumeEvidence(s), written = due?.written)
        tick()
    }

    private fun finishDuck() {
        val d = duck ?: return
        // A direction change keeps the one pending write: it may already have landed,
        // and only its receipt (or deadline) says at which level the new ramp starts.
        d.restoring = true
        d.from = d.lastWrite
        d.goal = d.initial
        d.started = clock.nowMillis()
        d.restartAfterObservation = false
        if (d.awaiting == null && d.from == d.goal) duck = null else tick()
    }

    /** Monotonic clock; no wall-clock timers. One unobserved volume write at most. */
    @Synchronized fun tick(expectedInputEpoch: Long = inputEpoch) {
        if (expectedInputEpoch != inputEpoch) return
        val c = config ?: return
        val now = clock.nowMillis()
        if (speechSilent()) speechExpires()
        forgetOldPause()
        if (pending?.let { now >= it.deadline } == true) dropPendingPause()
        // A resume still unconfirmed at the bound: UNKNOWN now forfeits; otherwise close the window.
        if (pendingResume?.dispatchedUntil?.let { now >= it } == true) {
            if (media?.playback == Playback.UNKNOWN) abandonEffects() else pendingResume = null
        }
        val d = duck ?: return
        if (!eligible(media) || media?.target != d.target) { dropDuck(); return }
        if (d.awaiting != null && now < d.deadline) {
            // An expired step is cleared just below; expiry never abandons the duck.
            return
        }
        if (d.awaiting != null) { d.awaiting = null; media?.volume?.current?.let { d.lastWrite = it }
            if (d.restoring && d.lastWrite == d.initial) { duck = null; return } }
        val next = rampLevel(d.from, d.goal, d.started).coerceIn(0, d.maximum)
        if (next == d.lastWrite) return
        val e = effect(MediaAction.SET_VOLUME, next) ?: run { dropDuck(); return }
        if (host.submit(e)) {
            d.awaiting = e
            d.awaitingDispatched = false
            d.stepIds.addLast(e.id); while (d.stepIds.size > 8) d.stepIds.removeFirst()
            d.deadline = now + c.observationTimeoutMillis
        } else dropDuck()
    }

    @Synchronized fun status() = AutomationStatus(session, lease, inputEpoch, ear, reasons.toSet(),
        pending != null, ownedPause != null, duck?.observedWrite == true,
        duck?.let { it.awaiting != null || it.lastWrite != it.goal } == true,
        (lastVoice + SPEECH_SILENCE_MILLIS - clock.nowMillis()).coerceAtLeast(0)
            .takeIf { speaking && (duck != null || owed != null || PauseReason.CONVERSATION in reasons) },
        due()?.rising != null,
        ownedPause?.let { (it.since + PAUSE_LIFETIME_MILLIS - clock.nowMillis()).coerceAtLeast(0) },
        whenLoaded.isNotEmpty() && eligible(media) && media?.playback == Playback.PLAYING)

    internal companion object {
        /** Longer than a talk usually goes without the detector reporting; short enough that a lost
         * end does not leave the volume low, nor the next conversation unheard, for the whole day. */
        const val SPEECH_SILENCE_MILLIS = 10 * 60_000L
        /** Long enough for a call, a reconnection, a trip away from the phone; beyond it the level is
         * the one they have been listening at. */
        const val LOWERED_LIFETIME_MILLIS = 15 * 60_000L
        /** How long a pause of ours can still end by itself. */
        const val PAUSE_LIFETIME_MILLIS = 60 * 60_000L
        /** How late the output of awaited music may start and its PAUSE still be worth sending. */
        const val LOADED_MILLIS = 5_000L
        /** The longest that another app's next track may take to start and still be the one already on
         * its way. Our own player tells when the person asks for something else. */
        const val LOADING_MILLIS = 15_000L
    }
}
