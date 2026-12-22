// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.lifecycle

import dev.lelonio.square.airpods.runtime.storage.*

fun interface RuntimeClock { fun nowMillis(): Long }
enum class ExitCause { USER_REQUESTED, RELIABLE_OTHER, UNKNOWN }
data class OwnProcessExit(val key: ExitKey, val cause: ExitCause)
sealed class ExitHistory {
    /** Provider must query OWN package and map Android reasons without guessing. */
    data class Available(val records: List<OwnProcessExit>) : ExitHistory()
    data object Unavailable : ExitHistory()
    data object QueryFailed : ExitHistory()
}
fun interface ExitHistoryProvider { fun query(): ExitHistory }
enum class StartIngress { SYSTEM_CONNECTION, DISCOVERY, EXPLICIT_ENABLE, EXPLICIT_RESUME, APP_OPEN, APPLICATION, RECEIVER, COMPANION, RESTORE, TILE_LISTENING, NLS_CALLBACK, TILE_USER_ACTION,
    /** A manual check gave the link back to the ordinary session. */
    VERIFICATION_ENDED,
    /** One of the few attempts the owner makes by itself after a control channel failed. */
    CONTROL_RETRY,
    /** The user asked to try that channel again. */
    USER_RETRY }
enum class ConnectionPurpose { PRODUCT, VERIFICATION_ONLY, FUNCTIONAL_TEST, QUALIFICATION_TEST }

enum class GateReason { DISABLED, SUPPRESSED, HISTORY_FAILED, PERSISTENCE_FAILED, SETUP_REQUIRED, PERMISSION_DENIED, NOT_BONDED, NOT_CONNECTED, FGS_DENIED, DUPLICATE_CONNECTION, ALREADY_ACTIVE, START_FAILED, STALE_GENERATION, CLEANUP_FAILED,
    /** The previous owner is revoked and suppression is durable, but a cleanup confirmation from
     * another thread has not arrived. Nothing failed; no new owner starts until it settles. */
    CLEANUP_PENDING }
sealed class GateResult {
    data class Started(val generation: Long) : GateResult()
    data class Resumed(val generation: Long) : GateResult()
    data class Stopped(val generation: Long) : GateResult()
    data class Denied(val reason: GateReason) : GateResult()
}
data class ConnectionAdmission(
    val address: PairAddress,
    /** Stable for the REAL connection lifetime, shared across receiver/companion/UI.
     * A callback invocation UUID is not a connection ID. */
    val connectionId: String,
    val bonded: Boolean,
    val bluetoothPermission: Boolean,
    val actuallyConnected: Boolean,
    val foregroundStartAllowed: Boolean,
    val conformanceBuild: String,
    val expectedConsentGeneration: Long,
    val purpose: ConnectionPurpose = ConnectionPurpose.PRODUCT,
    val explicitSetupVisible: Boolean = false,
    val productConformance: Boolean = false,
    /** Monotonic identity from the process's ConnectionLifetimes. Allows bounded replay rejection
     * across arbitrarily many real reconnects. Legacy callers without it retain the bounded ledger. */
    val connectionOrdinal: Long? = null,
    /** A probe has no durable selection until live identity and independent RX agree. */
    val provisional: Boolean = false,
    val previousSelection: PairAddress? = null,
)
/** Called under gate lock AFTER durable marker. Implementations must be short, nonblocking
 * scheduling facades, not synchronous Bluetooth I/O. No other entry may start FGS/socket.
 * stop cancels scheduled work, pending and effects without PLAY, then closes owner and observation.
 * Main-thread readers take this same gate lock, so neither stop nor cleanup may wait for the main
 * thread (or any thread that can need the gate). stop revokes every old authority on the calling
 * thread; what it could only queue elsewhere is reported by cleanup, never awaited here. */
interface RuntimeOwnerFacade {
    fun start(admission: ConnectionAdmission, generation: Long): Boolean
    fun stop()
    /** Asked under the gate lock after stop() returned normally, and by settleCleanup(). */
    fun cleanup(): OwnerCleanup = OwnerCleanup.COMPLETE
}
enum class OwnerCleanup {
    COMPLETE,
    /** Authority is already revoked; only confirmations from another thread are missing. */
    OUTSTANDING,
    /** A confirmation arrived as a failure. Recovery must first retry cleanup. */
    FAILED,
}

class AirPodsStartGate(
    private val store: AirPodsRuntimeStore,
    private val history: ExitHistoryProvider,
    private val clock: RuntimeClock,
    private val processEpoch: String,
    private val ownPid: Int,
    private val ownProcessName: String,
    private val apiLevel: Int,
    private val owner: RuntimeOwnerFacade,
    // Debug owner validates a private process-local permit. Production default denies.
    private val testEntitled: (ConnectionAdmission) -> Boolean = { false },
    private val qualificationEntitled: (ConnectionAdmission) -> Boolean = { false },
) {
    private var active = false
    private var activeConnection: ConnectionAdmission? = null
    @Volatile private var locallyStopped = false
    private var recoverableStop = false
    /** The user's choice as this process knows it, even if the disk refused it. */
    @Volatile private var userStopped = false
    @Volatile private var cleanupPending = false
    /** A cleanup whose only missing part is a confirmation from another thread. [disconnect]: it
     * began as an ordinary disconnect, so a late failure escalates like a synchronous one.
     * [persisted]: its suppression is durable, so the marker may be concluded when it settles. */
    private class Outstanding(val disconnect: Boolean, val persisted: Boolean)
    private var outstanding: Outstanding? = null
    /** Answer of the last settled cleanup, for a caller that waited off-gate and arrives late. */
    private var settlement: GateResult? = null
    /** Lock-free observation for a worker deciding whether to call settleCleanup(). Not an authorization. */
    val cleanupUnconfirmed: Boolean get() = cleanupPending
    /** Observation for error presentation, never an authorization or a way to clear a latch. */
    internal val locallySuppressed: Boolean get() = locallyStopped || userStopped
    private val attempts = LinkedHashSet<Pair<PairAddress, String>>()
    private var highestConnectionOrdinal = 0L
    // Only a failed control acquisition may retry the same audio link, once per genuine
    // foreground opening. Receiver/Companion duplicates still share the consumed link ID.
    private var failedConnection: ConnectionAdmission? = null
    private var lastRecoveryOpening = -1L
    init { require(processEpoch.isNotBlank() && ownPid > 0 && ownProcessName.isNotBlank()) }

    /** Additive C4 check for ordinary platform operations, including disconnected audio.
     * No acquisition, marker, consent, attempt consumption or owner callback. Does not take
     * the gate monitor: cold profile callbacks must not invert gate -> owner cleanup locks.
     * Store transactions serialize reconciliation against stop/consent writes. */
    fun platformAuthorization(pair: PairAddress, expectedConsent: Long): GateReason? {
        val exits = query()
        val data = store.transaction { before ->
            val after = before.copy(start = reconcile(before.start, exits))
            after to after
        }.getOrElse { return GateReason.PERSISTENCE_FAILED }
        return when {
            exits is ExitHistory.QueryFailed || (apiLevel >= 30 && exits is ExitHistory.Unavailable) -> GateReason.HISTORY_FAILED
            locallySuppressed || cleanupPending || data.start.blocked -> GateReason.SUPPRESSED
            !data.start.enabled -> GateReason.DISABLED
            data.start.consentGeneration != expectedConsent -> GateReason.STALE_GENERATION
            data.selectedPair != pair -> GateReason.SETUP_REQUIRED
            else -> null
        }
    }

    /** The first visible grant establishes an exit-history baseline, without enabling
     * controls or selecting any pair. A row already chosen by hand changes nothing here.
     * No subsequent opening can acknowledge a Stop. */
    @Synchronized internal fun firstDiscoveryConsent(expected: StartState): Boolean {
        if (locallySuppressed || active || cleanupPending) return false
        val exits = query()
        if (apiLevel >= 30 && exits !is ExitHistory.Available) return false
        val records = ownRecords(exits).map { it.key }
        return store.transaction { data ->
            check(data.start == expected)
            check(expected == StartState() || data.legacyMissingGrant())
            val start = StartState(consentGeneration = Math.addExact(expected.consentGeneration, 1),
                consumedExits = bounded(records), ledgerTruncated = records.size > AirPodsRuntimeData.EXIT_LEDGER_LIMIT)
            data.copy(start = start) to Unit
        }.isSuccess
    }

    /** Pure app opening/listening/binding is never consent. Explicit UI enable/resume
     * is handled separately; every subsequent acquisition still calls attempt(). */
    @Synchronized fun explicitConsent(ingress: StartIngress): GateResult {
        require(ingress == StartIngress.EXPLICIT_ENABLE || ingress == StartIngress.EXPLICIT_RESUME)
        val exits = query()
        if (exits is ExitHistory.QueryFailed || (apiLevel >= 30 && exits is ExitHistory.Unavailable)) return GateResult.Denied(GateReason.HISTORY_FAILED)
        if (outstanding != null) {
            // The confirmation may have arrived. While it is merely missing there is nothing to
            // retry: neither a stop nor a consent is written, and the caller may ask again.
            val settled = settleCleanup()
            if (settled == GateResult.Denied(GateReason.CLEANUP_PENDING)) return settled
        }
        if (active || cleanupPending) {
            val stopped = activeConnection?.let { disconnected(it.connectionId, it.expectedConsentGeneration) }
                ?: stop(store.snapshot().getOrNull()?.start?.suppressReason ?: SuppressReason.START_FAILED)
            if (stopped is GateResult.Denied) return stopped
        }
        val records = ownRecords(exits).map { it.key }
        val result = store.transaction { data ->
            val generation = Math.addExact(data.start.consentGeneration, 1)
            val acknowledged = bounded(data.start.explicitlyAcknowledged + records)
            val consumed = bounded(data.start.consumedExits + records)
            // Resuming discovery alone must not enable an unverified pair.
            data.copy(start = data.start.copy(enabled = data.selectedPair != null, userStop = null,
                interruption = null, consentGeneration = generation,
                explicitlyAcknowledged = acknowledged, consumedExits = consumed,
                lastExplicitlyAcknowledged = records.maxByOrNull { it.timestampMillis } ?: data.start.lastExplicitlyAcknowledged,
                ledgerTruncated = data.start.ledgerTruncated || records.size > AirPodsRuntimeData.EXIT_LEDGER_LIMIT,
                // Explicit acknowledgement retires an old uncertain marker atomically.
                marker = data.start.marker?.copy(clean = true))) to generation
        }
        return result.fold({ generation ->
            locallyStopped = false
            recoverableStop = false
            userStopped = false
            attempts.clear() // manual consent permits a fresh attempt on the same connection
            highestConnectionOrdinal = 0L
            failedConnection = null
            lastRecoveryOpening = -1L
            GateResult.Resumed(generation)
        }, { GateResult.Denied(GateReason.PERSISTENCE_FAILED) })
    }

    /** Only a fresh product ingress with permission may recover a technical interruption.
     * A failed cleanup is retried once per ingress. An unconfirmed owner still fences admission. */
    @Synchronized internal fun restoreProductAccess(noticeAccepted: Boolean): SuppressReason? {
        if (active || (locallySuppressed && !recoverableStop)) return null
        val data = store.snapshot().getOrNull() ?: return null
        val start = data.start
        val reason = start.interruption ?: return null
        if (start.userStop != null || start.consentGeneration == 0L ||
            (!start.enabled && (data.legacyMissingGrant() ||
                (!noticeAccepted && data.pairs.values.none { it.verification != null })))) return null
        if (cleanupPending && outstanding == null) {
            if (stop(reason) is GateResult.Denied && outstanding == null) return null
        }
        store.transaction { current ->
            check(current.start.userStop == null && current.start.interruption == reason &&
                current.start.consentGeneration == start.consentGeneration)
            current.copy(start = current.start.copy(interruption = null)) to Unit
        }.getOrElse { return null }
        locallyStopped = false
        recoverableStop = false
        return reason
    }

    /** [acquisitionCurrent] only retires a queued acquisition; it never grants consent or
     * bypasses a gate check. Rechecked across durable marker I/O before any owner callback. */
    fun attempt(ingress: StartIngress, admission: ConnectionAdmission,
        acquisitionCurrent: () -> Boolean = { true }): GateResult =
        attempt(ingress, admission, recoveryOpening = null, acquisitionCurrent = acquisitionCurrent)

    /** [recoveryOpening] is the source-side foreground epoch of a genuine APP_OPEN action.
     * It only admits a previously failed link, once for this opening, after all ordinary checks. */
    @Synchronized fun attempt(ingress: StartIngress, admission: ConnectionAdmission,
        recoveryOpening: Long?, acquisitionCurrent: () -> Boolean = { true }): GateResult {
        // The argument documents ALL ingress callers; it conveys no implicit consent.
        @Suppress("UNUSED_VARIABLE") val entry = ingress
        val exits = query()
        val reconciled = store.transaction { data ->
            val state = reconcile(data.start, exits, diagnostic = admission.purpose != ConnectionPurpose.PRODUCT)
            data.copy(start = state) to data.copy(start = state)
        }.getOrElse { return GateResult.Denied(GateReason.PERSISTENCE_FAILED) }
        if (exits is ExitHistory.QueryFailed || (apiLevel >= 30 && exits is ExitHistory.Unavailable)) return GateResult.Denied(GateReason.HISTORY_FAILED)
        val state = reconciled.start
        fun denied(reason: GateReason) = GateResult.Denied(reason)
        if (locallySuppressed || state.blocked) return denied(GateReason.SUPPRESSED)
        val probe = ingress == StartIngress.DISCOVERY && admission.purpose == ConnectionPurpose.PRODUCT &&
            admission.provisional && admission.previousSelection == reconciled.selectedPair &&
            state.consentGeneration > 0 // off without a Stop is a pair never verified yet
        if (!state.enabled && !probe) return denied(GateReason.DISABLED)
        if (admission.expectedConsentGeneration != state.consentGeneration) return denied(GateReason.STALE_GENERATION)
        val pair = reconciled.pairs[admission.address]
        if ((!probe && reconciled.selectedPair != admission.address) || admission.conformanceBuild.isBlank()) return denied(GateReason.SETUP_REQUIRED)
        if (admission.purpose == ConnectionPurpose.VERIFICATION_ONLY) {
            if (ingress != StartIngress.EXPLICIT_ENABLE && ingress != StartIngress.EXPLICIT_RESUME) return denied(GateReason.SETUP_REQUIRED)
            if (!admission.explicitSetupVisible) return denied(GateReason.SETUP_REQUIRED)
        } else if (admission.purpose == ConnectionPurpose.FUNCTIONAL_TEST) {
            if (ingress !in setOf(StartIngress.EXPLICIT_ENABLE, StartIngress.EXPLICIT_RESUME) ||
                !admission.explicitSetupVisible || admission.productConformance || !testEntitled(admission)) return denied(GateReason.SETUP_REQUIRED)
        } else if (admission.purpose == ConnectionPurpose.QUALIFICATION_TEST) {
            if (ingress !in setOf(StartIngress.EXPLICIT_ENABLE, StartIngress.EXPLICIT_RESUME, StartIngress.RECEIVER, StartIngress.COMPANION) ||
                admission.productConformance || !qualificationEntitled(admission)) return denied(GateReason.SETUP_REQUIRED)
        } else if (!admission.productConformance || (!probe && pair?.verification == null))
            return denied(GateReason.SETUP_REQUIRED)
        // An older fingerprint admits a bounded probe. Controls wait for a current
        // subscription, recognized identity and an independent observation.
        if (!admission.bluetoothPermission) return denied(GateReason.PERMISSION_DENIED)
        if (!admission.bonded) return denied(GateReason.NOT_BONDED)
        if (!admission.actuallyConnected) return denied(GateReason.NOT_CONNECTED)
        if (!admission.foregroundStartAllowed) return denied(GateReason.FGS_DENIED)
        if (active) return denied(GateReason.ALREADY_ACTIVE)
        // An ordinary disconnect keeps the opt-in, so only this check stands between a revoked
        // owner whose cleanup is unconfirmed and a second one. The connection ID is not consumed.
        if (cleanupPending) return denied(GateReason.CLEANUP_PENDING)
        require(admission.connectionId.isNotBlank())
        val connection = admission.address to admission.connectionId
        val ordinal = admission.connectionOrdinal
        val sameFailedLink = failedConnection?.let {
            it.address == admission.address && it.connectionId == admission.connectionId &&
                it.connectionOrdinal == ordinal && it.expectedConsentGeneration == state.consentGeneration
        } == true
        // A retry belongs to the link whose channel failed. It never opens another one.
        val retry = ingress == StartIngress.CONTROL_RETRY || ingress == StartIngress.USER_RETRY
        if (retry && !sameFailedLink) return denied(GateReason.DUPLICATE_CONNECTION)
        val retryFailed = sameFailedLink && (retry || (ingress == StartIngress.APP_OPEN || probe) &&
            recoveryOpening != null && recoveryOpening > lastRecoveryOpening)
        if (!retryFailed) {
            if (ordinal != null) {
                if (ordinal <= highestConnectionOrdinal) return denied(GateReason.DUPLICATE_CONNECTION)
            } else {
                if (connection in attempts || attempts.size >= 64) return denied(GateReason.DUPLICATE_CONNECTION)
            }
        }
        if (!runCatching(acquisitionCurrent).getOrDefault(false)) return denied(GateReason.FGS_DENIED)
        val marked = store.transaction { current ->
            check(current.start == state) { "Consent changed during admission" }
            current.copy(start = state.copy(marker = ProcessMarker(processEpoch, ownPid, ownProcessName, clock.nowMillis()))) to Unit
        }
        if (marked.isFailure) return denied(GateReason.PERSISTENCE_FAILED)
        // A foreground opening can retire while the durable marker is being written. No
        // owner or connection attempt exists yet: conclude that marker without suppression,
        // and leave the opt-in available for a later real opening. Failure stays fail-closed.
        if (!runCatching(acquisitionCurrent).getOrDefault(false)) {
            if (finishMarker().isFailure) { locallyStopped = true; return denied(GateReason.PERSISTENCE_FAILED) }
            return denied(GateReason.FGS_DENIED)
        }
        // The link is consumed only by a successful start (below): a scheduling/transport
        // failure must leave this same link retryable by any later real event.
        if ((ingress == StartIngress.APP_OPEN || probe) && recoveryOpening != null)
            lastRecoveryOpening = maxOf(lastRecoveryOpening, recoveryOpening)
        failedConnection = null
        active = true
        activeConnection = admission
        val started = runCatching { owner.start(admission, state.consentGeneration) }.getOrDefault(false)
        if (!started) {
            // Scheduling/transport failure is not a withdrawal of the user's consent. The link
            // (consumption happens only on the successful start below).
            connectionFailed(admission)
            return denied(GateReason.START_FAILED)
        }
        // Manual verification is bounded by the visible explicit action. Reserve the
        // single ordinary attempt for the product session after successful verification.
        if (admission.purpose != ConnectionPurpose.VERIFICATION_ONLY) {
            if (ordinal != null) highestConnectionOrdinal = ordinal else attempts.add(connection)
        }
        return GateResult.Started(state.consentGeneration)
    }

    /** Makes the user's choice durable at once, even while a slow close holds this gate: every
     * admission re-reads it. stop() must still follow, to retire the owner and clean up.
     * [keepEarlier]: the notification cannot turn an earlier Disable or Forget into a Stop. */
    internal fun recordUserStop(reason: SuppressReason, keepEarlier: Boolean = false): Boolean {
        require(reason.userInitiated)
        userStopped = true
        return store.transaction { data ->
            (if (keepEarlier && data.start.userStop != null) data else data.copy(start = data.start.stopped(reason))) to Unit
        }.isSuccess
    }

    private fun StartState.stopped(reason: SuppressReason): StartState {
        val changed = if (reason.userInitiated) userStop != reason else interruption != reason
        return copy(
            enabled = if (reason == SuppressReason.DISABLED || reason == SuppressReason.UNPAIRED) false else enabled,
            userStop = if (reason.userInitiated) reason else userStop,
            interruption = if (reason.userInitiated) interruption else reason,
            consentGeneration = if (changed) Math.addExact(consentGeneration, 1) else consentGeneration)
    }

    /** Persist suppression BEFORE cleanup. Even failed persistence latches in this process.
     * Safe to call repeatedly. No automatic retry and no media commands in this policy. */
    @Synchronized fun stop(reason: SuppressReason = SuppressReason.USER_STOP): GateResult {
        failedConnection = null
        locallyStopped = true
        recoverableStop = false
        if (reason.userInitiated) userStopped = true
        val result = store.transaction { data ->
            val unpair = reason == SuppressReason.UNPAIRED
            val next = data.copy(start = data.start.stopped(reason),
                pairs = if (unpair) data.selectedPair?.let { data.pairs - it } ?: data.pairs else data.pairs,
                selectedPair = if (unpair) null else data.selectedPair)
            next to next.start.consentGeneration
        }
        active = false
        activeConnection = null
        cleanupPending = true
        outstanding = null
        settlement = null
        val cleanup = ownerCleanup()
        if (cleanup == OwnerCleanup.COMPLETE) cleanupPending = false
        // A technical failure after a Stop this process could not save is not a way back.
        recoverableStop = !userStopped && result.isSuccess
        // The marker stays unconcluded and cleanupPending latched until settleCleanup().
        if (cleanup == OwnerCleanup.OUTSTANDING) outstanding = Outstanding(disconnect = false, persisted = result.isSuccess)
        if (cleanup == OwnerCleanup.FAILED && result.isSuccess) return GateResult.Denied(GateReason.CLEANUP_FAILED)
        if (cleanup == OwnerCleanup.OUTSTANDING && result.isSuccess) return GateResult.Denied(GateReason.CLEANUP_PENDING)
        if (cleanup == OwnerCleanup.COMPLETE && result.isSuccess && finishMarker().isFailure) return GateResult.Denied(GateReason.PERSISTENCE_FAILED)
        return result.fold({ GateResult.Stopped(it) }, { GateResult.Denied(GateReason.PERSISTENCE_FAILED) })
    }

    private fun ownerCleanup(): OwnerCleanup = runCatching { owner.stop(); owner.cleanup() }.getOrDefault(OwnerCleanup.FAILED)

    /** Concludes a cleanup that stop()/disconnected() left with confirmations outstanding. The
     * owner calls it when they arrive; a caller that waited off-gate calls it for the final
     * answer. Idempotent. It never calls owner.stop() for a merely outstanding cleanup or for
     * the late failure of an explicit stop: those stay latched until an explicit stop/consent.
     * The late failure of an ordinary disconnect escalates exactly like a synchronous one, once. */
    @Synchronized fun settleCleanup(): GateResult {
        if (!cleanupPending) return settlement ?: store.snapshot().fold(
            { GateResult.Stopped(it.start.consentGeneration) }, { GateResult.Denied(GateReason.PERSISTENCE_FAILED) })
        val pending = outstanding ?: return GateResult.Denied(GateReason.CLEANUP_FAILED)
        val answer = runCatching { owner.cleanup() }.getOrDefault(OwnerCleanup.FAILED)
        // Elapsed time is never evidence that a reader, media port or service is gone.
        return when (answer) {
            OwnerCleanup.OUTSTANDING -> GateResult.Denied(GateReason.CLEANUP_PENDING)
            OwnerCleanup.FAILED -> {
                outstanding = null
                // A permission grant may have already cleared a recoverable
                // interruption while the final confirmation was pending.
                if (pending.disconnect || !locallyStopped) stop(SuppressReason.START_FAILED)
                GateResult.Denied(GateReason.CLEANUP_FAILED)
            }
            OwnerCleanup.COMPLETE -> {
                outstanding = null
                cleanupPending = false
                // A suppression that could not be written keeps its unconcluded marker: the next
                // process must still find the uncertainty this process only latched in memory.
                val settled: GateResult = if (!pending.persisted) GateResult.Denied(GateReason.PERSISTENCE_FAILED)
                    else finishMarker().fold({ GateResult.Stopped(it) }, {
                        if (pending.disconnect) locallyStopped = true
                        GateResult.Denied(GateReason.PERSISTENCE_FAILED)
                    })
                settlement = settled
                settled
            }
        }
    }

    /** A current channel failed while audio may still be connected. Cleanup has the same
     * confirmations as an ordinary disconnect; only cleanup uncertainty escalates to suppression.
     * No attempt or consent is reset here, and stale failures cannot retire a replacement owner. */
    @Synchronized fun connectionFailed(admission: ConnectionAdmission): GateResult {
        // A recovered owner can share both audio-link ID and consent with the failed owner.
        // Require the exact admitted ticket, rather than letting a late old worker retire it.
        if (activeConnection !== admission) return GateResult.Denied(GateReason.STALE_GENERATION)
        failedConnection = admission
        return disconnected(admission.connectionId, admission.expectedConsentGeneration)
    }

    /** Ordinary disconnect: opt-in retained; connection ID stays consumed. */
    @Synchronized fun disconnected(connectionId: String, expectedConsentGeneration: Long): GateResult {
        val connection = activeConnection ?: return GateResult.Denied(GateReason.STALE_GENERATION)
        if (connection.connectionId != connectionId || connection.expectedConsentGeneration != expectedConsentGeneration) return GateResult.Denied(GateReason.STALE_GENERATION)
        active = false
        activeConnection = null
        cleanupPending = true
        outstanding = null
        settlement = null
        val cleanup = ownerCleanup()
        if (cleanup == OwnerCleanup.COMPLETE) cleanupPending = false
        if (cleanup == OwnerCleanup.FAILED) {
            stop(SuppressReason.START_FAILED)
            return GateResult.Denied(GateReason.CLEANUP_FAILED)
        }
        if (cleanup == OwnerCleanup.OUTSTANDING) {
            // Opt-in retained and nothing suppressed: the outcome is decided by settleCleanup().
            outstanding = Outstanding(disconnect = true, persisted = true)
            return GateResult.Denied(GateReason.CLEANUP_PENDING)
        }
        val result = finishMarker()
        return result.fold({ GateResult.Stopped(it) }, { locallyStopped = true; GateResult.Denied(GateReason.PERSISTENCE_FAILED) })
    }

    private fun finishMarker() = store.transaction { data ->
        data.copy(start = data.start.copy(marker = data.start.marker?.copy(clean = true))) to data.start.consentGeneration
    }

    private fun query(): ExitHistory = if (apiLevel < 30) ExitHistory.Unavailable else runCatching { history.query() }.getOrDefault(ExitHistory.QueryFailed)
    private fun ownRecords(history: ExitHistory) = (history as? ExitHistory.Available)?.records.orEmpty().filter { it.key.processName == ownProcessName }
    private fun bounded(keys: List<ExitKey>) = keys.distinct().sortedWith(compareBy<ExitKey> { it.timestampMillis }.thenBy { it.pid }.thenBy { it.processName }.thenBy { it.reason }).takeLast(AirPodsRuntimeData.EXIT_LEDGER_LIMIT)
    private fun reconcile(state: StartState, history: ExitHistory, diagnostic: Boolean = false): StartState {
        val records = ownRecords(history)
        val freshStops = records.filter { it.cause == ExitCause.USER_REQUESTED && it.key !in state.consumedExits && it.key !in state.explicitlyAcknowledged }
        val oldMarker = state.marker?.takeIf { !it.clean && it.epoch != processEpoch }
        val explained = oldMarker != null && records.any {
            it.key.pid == oldMarker.pid && it.key.processName == oldMarker.processName &&
                it.key.timestampMillis >= oldMarker.startedAtMillis && it.cause == ExitCause.RELIABLE_OTHER
        }
        // Android process exits do not express a choice about AirPods controls.
        // Only a diagnostic session needs renewed authorization after such an exit.
        // Observation by product/platform code is independent of diagnostic consent.
        val diagnosticExit = diagnostic && records.any {
            it.cause == ExitCause.USER_REQUESTED && it.key !in state.explicitlyAcknowledged
        }
        val keys = state.consumedExits + freshStops.map { it.key }
        return state.copy(interruption = if (diagnosticExit && !state.blocked) SuppressReason.USER_REQUESTED_EXIT
            else state.interruption, consumedExits = bounded(keys),
            ledgerTruncated = state.ledgerTruncated || keys.distinct().size > AirPodsRuntimeData.EXIT_LEDGER_LIMIT,
            marker = if (explained) oldMarker?.copy(clean = true) else state.marker)
    }
}
