// SPDX-License-Identifier: GPL-3.0-or-later
// The life of Soloist as Square runs it (SoloistEngine.kt at 62633757: start,
// stop, the relaunch after an exit and the giving up, 82820389; signed in when
// the WebSocket says so, 73158056; the sign-in retry, 45a76710; the strays,
// 6de91320), written again around Fluidify's pieces: the build checked before
// every start, the key from the vault, the announcement only while pairing,
// one Connect name of its own, the account check, the diagnostics, the
// renewal told when a build runs out.
package dev.lelonio.square.playback.soloist

import dev.antigravity.fluidengine.vault.VaultException
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What the engine needs from Android and from the rest of the app; faked in tests. */
interface SoloistHost {
    /** Soloist's home ([SoloistRuntime.home]). */
    val home: File
    val nativeDir: File
    val tmpDir: File

    /** The FIFO libsqpulse writes to, made by the audio bridge; null runs Soloist without audio to the app. */
    fun openAudio(): File?
    fun closeAudio()

    /** Whether this build and phone can run Soloist ([SoloistRuntime.isSupported]). */
    fun supported(): Boolean

    /** The listener's choice (the experimental switch). */
    fun wanted(): Boolean

    fun online(): Boolean
    fun networkAllowed(): Boolean = true

    /** The phone's name, for Soloist's own Connect name. */
    fun deviceName(): String?

    /**
     * The name the listener gave the phone (Android's «Device name»), when it is not the model: never
     * in what leaves the phone, not even in part (re-check of 14/12). Null when there is none.
     */
    fun phoneName(): String? = null
    val testBuild: Boolean

    /** Whether everything Soloist writes is kept in a private file ([SoloistFullLog]): debuggable test builds only. */
    val fullLog: Boolean get() = false

    /** The account the app (librespot) is signed in to, if known. */
    fun appUsername(): String?

    /** Links, certificates and dirs ([SoloistRuntime.install]). */
    fun prepareRuntime()

    /** The network's DNS servers, written to `r` ([SoloistRuntime.writeResolver]). */
    fun writeResolver()

    /** The quality the listener chose for the network the phone is on, and whether Soloist normalises loudness. */
    fun quality(): SoloistQuality
    fun qualityNetwork(): QualityNetwork = QualityNetwork(metered = false)
    fun normalize(): Boolean
    fun freeBytes(): Long
    fun policy(): SoloistRemotePolicy
    fun elapsedRealtime(): Long = System.nanoTime() / 1_000_000
    fun refreshBrake() = Unit
    fun admitWithBrake(block: () -> Unit) = block()

    /** The build in use has run out (exit 10): the renewal should run now. */
    fun onExpired() = Unit

    /** The build in use is broken or refused and no earlier one can stand in: the renewal should fetch one now. */
    fun onBinaryUnusable() = Unit
}

/** Soloist as the rest of the app sees it. */
data class SoloistStatus(
    val running: Boolean = false,
    val loggedIn: Boolean = false,
    /** The process and account survived, but control is waiting for a new WebSocket. */
    val reconnecting: Boolean = false,
    val active: Boolean? = null,
    /** "playing", "paused", "buffering", "idle", from the WebSocket. */
    val playback: String? = null,
    /** The account Soloist says it is in (its log), remembered across runs. */
    val account: String? = null,
    val accountMatch: AccountMatch = AccountMatch.UNKNOWN,
    val connectName: String? = null,
    val deviceId: String? = null,
    val pairing: Boolean = false,
    val announced: Boolean = false,
    val expiresInDays: Int? = null,
    /** The quality the running Soloist was started with. */
    val quality: SoloistQuality? = null,
    val codec: String? = null,
    val bitrateKbps: Int? = null,
    /** Soloist's volume, 0..100. */
    val volume: Int? = null,
    val ownCrossfade: Boolean = false,
    val automix: Boolean = false,
    val speechNext: Boolean = false,
    /** Given up on until something changes; librespot plays. */
    val gaveUp: Boolean = false,
    val expired: Boolean = false,
    /** What Soloist said last before an exit it was not asked for. */
    val lastError: String? = null,
) {
    /** Signed in to another account than the app's: the Soloist page offers to forget the pairing. */
    val otherAccount: Boolean get() = accountMatch == AccountMatch.DIFFERENT

    val playing: Boolean get() = playback == "playing" || playback == "buffering"
}

/**
 * Starts, watches and stops Soloist.
 *
 * **Threads.** [start] returns at once (the launch runs in the background);
 * [stop], [restart], [forgetPairing] and the first [facts] (the key read from
 * the vault) block for a moment (up to five seconds for a Soloist that will
 * not stop): S4 calls them off the main thread.
 */
class SoloistEngine(
    private val host: SoloistHost,
    private val keys: SoloistKeyStore,
    private val store: SoloistBuildStore,
    private val launcher: SoloistLauncher,
    private val connector: SoloistConnector,
    private val announcer: SoloistAnnouncer,
    private val strays: (File) -> Int,
    val diagnostics: SoloistDiagnostics,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Where blocking work runs (the launch, the reading of the log); a plain call in tests. */
    private val background: (String, () -> Unit) -> Unit = { name, work -> thread(name = name, isDaemon = true) { work() } },
    private val cleanOnStart: () -> Unit = {},
) {
    private val _status = MutableStateFlow(SoloistStatus())
    val status: StateFlow<SoloistStatus> = _status.asStateFlow()

    private val _events = MutableSharedFlow<SoloistEvent>(extraBufferCapacity = 128, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Everything Soloist's WebSocket says, for the player (S4). */
    val events: SharedFlow<SoloistEvent> = _events.asSharedFlow()

    private data class ActiveBuilds(val launching: String? = null, val running: String? = null) {
        fun shas(): Set<String> = when {
            launching != null && running != null -> setOf(launching, running)
            launching != null -> setOf(launching)
            running != null -> setOf(running)
            else -> emptySet()
        }
    }

    private val lock = Any()
    @Volatile private var process: SoloistProcess? = null
    @Volatile private var pendingProcess: SoloistProcess? = null
    private val keyMutex = Mutex()
    @Volatile private var launching = false
    private val activeBuilds = AtomicReference(ActiveBuilds())
    private var pairStartQueued = false

    /** Bumped by every [stop] or network revocation: lock-free so callers never wait on launch I/O. */
    private val generation = AtomicLong(0L)
    val processGeneration get() = generation.get()

    /** Connect's picture at the last `set_queue`: until it changes, it says nothing of what became of it. */
    @Volatile internal var writtenOver: QueueSnapshot? = null

    /** Whether songs Fluidify queued may be waiting on the device, whose queue
     * outlives the app and Soloist itself. Null until a picture has told. */
    @Volatile internal var holdsOurs: Boolean? = null

    /** Songs (context, song) Soloist's own version of a playlist doesn't have: the app's list goes by itself. */
    internal val missing: MutableSet<Pair<String, String?>> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** What Soloist calls a context it was given, where it has a name of its own for it. */
    internal val knownAs: MutableMap<String, String> = java.util.concurrent.ConcurrentHashMap()

    /** The songs Soloist has named lately, to show those only it knows. */
    private val named = object : LinkedHashMap<String, SoloistEntity>() {
        override fun removeEldestEntry(eldest: Map.Entry<String, SoloistEntity>) = size > NAMED
    }
    internal fun named(uri: String): SoloistEntity? = synchronized(named) { named[uri] }
    private fun remember(entries: List<SoloistEntity?>) = synchronized(named) {
        // A queue's row may say less of a song than its own word did.
        entries.forEach { if (it?.name != null) named[it.uri] = it.copy(durationMs = it.durationMs ?: named[it.uri]?.durationMs) }
    }

    @Volatile
    private var channel: SoloistChannel? = null
    @Volatile private var startedAt = 0L

    /** A local socket can be ready slightly before Connect knows this device. */
    internal fun inRegistrationWindow(): Boolean =
        status.value.running && clock() - startedAt in 0L..10_000L
    @Volatile private var expiredSaid = false
    private var networkRetryDelay: Long? = null

    /** The SHA-256 of the build the running Soloist was started from. */
    private val runningSha: String? get() = activeBuilds.get().running
    @Volatile private var runningBuild: SoloistBuild? = null
    private var runningPairMode = false
    private var listenerLog = PlaybackListenerLog()
    @Volatile private var runningOwner: String? = null
    @Volatile private var runningUsername: String? = null
    @Volatile private var rebinding = false
    private val socketGeneration = AtomicLong(0L)
    private var socketPort = 0
    private var socketAuthenticated = false

    // Per-process evidence only. A refusal during pairing, or a failure of
    // the control listener itself, must still be reported.
    private class PlaybackListenerLog {
        private var controlListening = false
        private var refused = false
        var provisionalError = false

        fun observe(line: String) {
            if (line == "control listening") controlListening = true
            if (line.startsWith("listen refused ")) {
                refused = controlListening && EXTRA_LISTENER.matches(line)
            }
        }

        fun secondaryFailure(message: String): Boolean {
            val matches = refused && message == "Failed to initialize webserver"
            refused = false
            return matches
        }

        private companion object {
            val EXTRA_LISTENER = Regex("""listen refused family=2 port=\d{1,5} where=any type=1""")
        }
    }

    // A queued event or the last full state before a track_changed cannot
    // authorize a resume. Capture the receive counter under the socket lock.
    internal data class Snapshot(val ticket: Long, val revision: Long, val state: SoloistEvent.PlaybackState)
    @Volatile private var confirmedState: Snapshot? = null
    private var stateRevision = 0L

    internal fun playbackOn(ticket: Long): Snapshot? =
        confirmedState?.takeIf { it.ticket == ticket && ticket == controlTicket() }

    @Synchronized
    internal fun requestState(ticket: Long): Long? {
        val before = stateRevision
        return before.takeIf { send(SoloistMessages.getState(), ticket) }
    }

    /** One line in the private log of a test build: counts, states and times, never a song. */
    fun queueNote(text: String) {
        playbackLogEpoch?.let { fullLog?.mark("S2 $text", it) }
    }
    internal val tracing get() = fullLog != null && playbackLogEpoch != null

    /** For how long no music has gone out, for [noteGap]; the audio side knows it. */
    @Volatile internal var quietMs: () -> Long = { 0L }
    @Volatile private var inGap = false

    /**
     * What Soloist says from the moment the network goes, or its music stops, until it is heard again with a network:
     * the one thing about a gap that only a phone can tell. In the private log of a test build, states and times only.
     */
    private fun noteGap(said: String) {
        if (!tracing) return
        val online = host.online()
        val quiet = quietMs()
        val silent = quiet >= GAP_QUIET_MS
        if (online && !silent && !inGap) return
        val signedIn = _status.value.loggedIn
        inGap = !online || silent || !signedIn
        queueNote("gap: Soloist says $said, network=${if (online) "yes" else "no"} signed_in=${if (signedIn) "yes" else "no"} " +
            "quiet_ms=$quiet${if (inGap) "" else ", over"}")
    }

    private fun gapWord(event: SoloistEvent): String? = when (event) {
        is SoloistEvent.AuthState -> if (event.loggedIn) "signed in" else "not signed in"
        is SoloistEvent.PlaybackState -> gapStatus(event.status)
        is SoloistEvent.PlaybackChanged -> gapStatus(event.status)
        is SoloistEvent.TrackChanged -> if (event.item == null) "no song" else "a song begins"
        else -> null
    }

    private fun gapStatus(status: String?): String = status?.takeIf { it in GAP_STATES } ?: "another state"

    /** The rows of the last window from the WebSocket, to set beside Connect's. */
    @Volatile internal var socketRows = -1
        private set

    // A manual or focus pause belongs to this process, across socket generations. The
    // main thread records it without waiting for the engine or a Connect send.
    private class PendingPause(val launch: Long) { var sentOn: Long? = null }
    private val focusPause = AtomicReference<PendingPause?>(null)

    private var zeroConf: SoloistLogEvent.ZeroConf? = null
    private var pairingJob: Job? = null
    @Volatile private var pairingDeadline: Long? = null
    /** The ten minutes an unconfirmed session has to be reached, outside a pairing ([watchControl]). */
    private var controlJob: Job? = null

    /**
     * When those ten minutes end ([SoloistHost.elapsedRealtime]): set at the first start of an
     * attempt, kept through the restarts within it (a network error, an exit, a new quality), so
     * they cannot make the ten minutes last for ever (review of 14/12); cleared by the account
     * confirmed, the session forgotten, «Retry», and a [stop] asked from outside (offline by hand,
     * Soloist off in the Lab, the service released): the next start is a new attempt (re-check).
     */
    @Volatile private var controlDeadline: Long? = null

    /** The wait before the next try to reach a lost control socket: doubled at each, back to the first once Soloist speaks. */
    private var socketRetryMs = SOCKET_RETRY_FIRST_MS

    /** Soloist's whole output, in debuggable test builds only. */
    private val fullLog: SoloistFullLog? = if (host.fullLog) SoloistFullLog(host.home) else null
    @Volatile private var fullLogChecked = false
    @Volatile private var playbackLogEpoch: Long? = null

    /** Connect accepts delivery. Soloist answers separately on its socket. */
    fun linkInternalTrack(enabled: Boolean) = !host.testBuild || enabled

    fun connectPlay(request: SoloistPlayRequest, linkInternalTrack: Boolean = request.linkInternalTrack): String {
        val link = this.linkInternalTrack(linkInternalTrack)
        val body = SoloistMessages.connectPlay(request, link)
        playbackLogEpoch?.let { fullLog?.play(request, link, it) }
        return body
    }
    private var expiryJob: Job? = null
    private var restartJob: Job? = null
    private var portJob: Job? = null

    /** A new build is in place while the old one plays: started again once nothing plays. */
    @Volatile
    private var restartWhenIdle = false
    private val crashes = SoloistCrashPolicy()
    private val signInRetry = SignInRetry(clock)
    val qualityWatch = SoloistQualityWatch(clock)

    /** The song in front has sounded. Until then a buffering is its loading, not a stall of the network. */
    @Volatile private var sounded = false

    init {
        store.activeShas = { activeBuilds.get().shas() }
        store.launchInFlight = { launching }
    }

    // ------------------------------------------------------------ the choice

    /** Everything the choice of engine depends on, now. */
    fun facts(): SoloistFacts {
        val state = readState()
        val status = _status.value
        val builds = store.read()
        val current = builds.current
        val owner = owner()
        val running = runningSha
        val sha = running ?: current?.sha256
        val deadline = builds.deadlines[sha] ?: listOfNotNull(runningBuild, current, builds.previous)
            .firstOrNull { it.sha256 == sha }?.expiry()
        return SoloistFacts(
            wanted = host.wanted(),
            supported = host.supported(),
            suspended = !host.policy().allows(sha),
            hasKey = owner != null && hasKey(owner),
            hasBinary = running != null || store.launchCandidate() != null,
            signedIn = owner != null && state.owner == owner && state.paired,
            unreachable = owner != null && state.owner == owner && state.paired && state.unreachable,
            account = if (status.otherAccount || owner != null && owner == runningOwner) status.accountMatch else AccountMatch.UNKNOWN,
            gaveUp = status.gaveUp,
            expired = expired(builds, deadline),
            online = host.online(),
            networkAllowed = host.networkAllowed(),
        )
    }

    /** Who plays now; see [SoloistFallback.decide]. */
    fun decision(): EngineDecision = SoloistFallback.decide(facts())

    /** The owner of the saved key, empty for an absent key and null before reading the vault. */
    @Volatile
    private var keyOwner: String? = null

    private fun hasKey(owner: String): Boolean =
        owner == (keyOwner ?: runBlocking { keyMutex.withLock { readKeyIfRecoverable()?.owner } })

    /** Called with keyMutex held. A legacy or damaged record has no provable owner. */
    private suspend fun readKey(): SoloistOwnedKey? {
        val raw = keys.get()
        val saved = raw?.let(SoloistOwnedKey::decode)
        if (raw != null && saved == null) keys.set(null)
        keyOwner = saved?.owner.orEmpty()
        return saved
    }

    /** Called with keyMutex held. Treats lost/corrupt vault data as absent without wiping on read. */
    private suspend fun readKeyIfRecoverable(): SoloistOwnedKey? = try {
        readKey()
    } catch (error: VaultException) {
        if (!isUnrecoverableVaultError(error)) throw error
        null
    }

    /**
     * Asks again whether Soloist should run, after any change of what it
     * depends on (an account found to be another, a pairing that ended without
     * a sign-in, the brake, the switch): one that should not is stopped. Not
     * started here: who plays decides that (S4).
     */
    @Synchronized
    fun reevaluate() {
        val running = synchronized(lock) { process != null || pendingProcess != null || launching }
        if (!running && !_status.value.pairing) return
        val allowed = host.wanted() && host.networkAllowed() && host.policy().allows(runningSha) && owner() != null
        val facts = if (allowed) facts() else null
        if (facts == null || !SoloistFallback.shouldRun(facts, _status.value.pairing)) {
            when {
                !_status.value.pairing -> stop(force = true)
                // After the PC's sign-in, a Soloist that will not run (two exits, given up) is not a
                // pairing nobody answered: stopped, the session kept, «Retry» (review of 14/12). What the
                // listener or the remote brake took away still forgets it all, as in S8: the switch and
                // the network (facts null), and the brake, on the build even between two runs (re-check).
                facts != null && !facts.expired && !facts.suspended && pairedAwaitingControl() -> noControl()
                else -> forgetPairing()
            }
            if (facts?.expired == true) {
                _status.update { it.copy(expired = true) }
                host.onExpired()
            }
        }
    }

    // ------------------------------------------------------------- lifecycle

    /** Signal first, even if a callback holds the engine monitor while writing to disk. */
    internal fun killForNetworkStop() = synchronized(lock) {
        generation.incrementAndGet()
        (process ?: pendingProcess)?.kill()
    }

    /** Immediate, completely lock-free logical revocation on the caller's thread. */
    internal fun revokeForNetworkStop(): Long? {
        val active = process != null || pendingProcess != null || launching || _status.value.pairing
        if (!active) return null
        val revoked = generation.incrementAndGet()
        socketGeneration.incrementAndGet()
        return revoked
    }

    /** Completes a network stop off the caller's thread without killing a newer online session. */
    internal fun finishNetworkStop(revokedGeneration: Long) {
        synchronized(lock) {
            if (generation.get() != revokedGeneration && host.networkAllowed()) return
            (process ?: pendingProcess)?.kill()
        }
        synchronized(this) {
            val shouldStop = synchronized(lock) {
                val active = process != null || pendingProcess != null || launching || _status.value.pairing
                active && (generation.get() == revokedGeneration || !host.networkAllowed())
            }
            if (shouldStop) {
                if (_status.value.pairing) forgetPairing() else stop(force = true)
            }
        }
        runCatching { store.flushPendingClockFloor() }
    }

    /** Cold start only. A real request still follows the chosen quality
     * on every network and the regular admission checks in launch(). */
    fun canWarmUp(): Boolean = host.quality() == SoloistQuality.LOSSLESS &&
        host.online() && SoloistFallback.shouldRun(facts(), pairing = false)

    /** Called once on entry to settings, off the UI thread. */
    fun playbackCacheBytes(): Long? = runCatching { SoloistPlaybackCache.inspect(host.home) }.getOrNull()

    /** Serialised with launch and stop. Never interrupt playback or touch the pairing. */
    @Synchronized
    fun clearPlaybackCache(): SoloistCacheResult {
        if (launching || process != null || pendingProcess != null || status.value.pairing) return SoloistCacheResult.BUSY
        return runCatching {
            SoloistPlaybackCache.inspect(host.home, clear = true)
            SoloistCacheResult.CLEARED
        }.getOrDefault(SoloistCacheResult.ERROR)
    }

    /** Starts Soloist if it should run and is not running. */
    @Synchronized
    fun start() {
        val launch: Long
        synchronized(lock) {
            if (launching || process?.isAlive() == true) return
            launching = true
            launch = generation.incrementAndGet()
            writtenOver = null
        }
        background("soloist-launch") {
            try {
                launch(launch)
            } catch (t: Throwable) {
                if (synchronized(lock) { generation.get() == launch }) diagnostics.add(SoloistDiagnostics.Event.START_FAILED)
            } finally {
                val pairNext = synchronized(lock) {
                    activeBuilds.updateAndGet { it.copy(launching = null) }
                    launching = false
                    pairStartQueued.also { pairStartQueued = false }
                }
                if (pairNext) start()
            }
        }
    }

    /**
     * Stops it, asked: no relaunch, no giving up. A launch under way is called off. Asked from
     * outside, it also ends the attempt's ten minutes to be reached ([controlDeadline]): the next
     * start has its own (re-check of 14/12).
     */
    @Synchronized
    fun stop(force: Boolean = false) = stop(force, restarting = false)

    /** [restarting]: one of the engine's own restarts, within the same attempt and its ten minutes. */
    @Synchronized
    private fun stop(force: Boolean, restarting: Boolean) {
        if (!restarting) controlDeadline = null
        restartOwed = false
        val running: SoloistProcess?
        synchronized(lock) {
            generation.incrementAndGet()
            running = process ?: pendingProcess
            process = null
            pendingProcess = null
            pairStartQueued = false
            runningUsername = null
            restartJob?.cancel()
            portJob?.cancel()
            expiryJob?.cancel()
            controlJob?.cancel()
        }
        if (force) running?.kill()
        signInRetry.onCancelled()
        restartWhenIdle = false
        socketGeneration.incrementAndGet()
        socketAuthenticated = false
        val closing = channel
        channel = null
        closing?.close()
        host.closeAudio()
        running?.let {
            val gone = SoloistStop.stop(it)
            diagnostics.add(if (gone) SoloistDiagnostics.Event.STOPPED else SoloistDiagnostics.Event.STOP_FAILED)
        }
        val killed = strays(host.home)
        if (killed > 0) diagnostics.add(SoloistDiagnostics.Event.STRAYS_STOPPED)
        val hadRunning = running != null || runningSha != null
        withdraw()
        activeBuilds.updateAndGet { it.copy(running = null) }
        runningBuild = null
        runningOwner = null
        runningPairMode = false
        qualityWaits = false
        _status.update {
            SoloistStatus(
                accountMatch = AccountMatch.UNKNOWN, gaveUp = it.gaveUp, expired = it.expired,
                lastError = it.lastError, expiresInDays = it.expiresInDays,
                // A restart in the middle of a pairing (the sign-in retry) goes on pairing.
                pairing = it.pairing,
            )
        }
        if (hadRunning) {
            if (force) {
                runCatching { store.persistClockFloorIfIdle() }
            } else {
                runCatching { store.effectiveNow(persist = true) }
                runCatching { store.prune() }
            }
        }
    }

    /** For what Soloist reads only when it starts (the quality, the normalisation, a new build). */
    @Synchronized
    fun restart() {
        stop(force = false, restarting = true)
        start()
    }

    /**
     * Something changed that may let Soloist run again: a key, a new build, the choice made again.
     * Under the engine's lock, as every other writer of `engine.json` (forgetting the pairing, a new
     * one, the account confirmed): read and written back in one go, so a session forgotten
     * meanwhile never comes back (review of 14/12).
     */
    @Synchronized
    fun retry() {
        crashes.reset()
        // Connected, not reached (14/12): «Retry» gives Soloist another ten minutes to answer.
        controlDeadline = null
        val owner = owner()
        val state = readState()
        if (state.unreachable && owner != null && state.owner == owner) writeState(state.copy(unreachable = false))
        _status.update { it.copy(gaveUp = false, expired = facts().expired, lastError = null) }
        diagnostics.add(SoloistDiagnostics.Event.RETRY)
    }

    internal suspend fun reconcileAccount(username: String?) {
        val owner = username?.let(::accountDigest)
        keyMutex.withLock {
            val saved = readKeyIfRecoverable()
            if (saved != null && saved.owner != owner) {
                keys.set(null)
                keyOwner = ""
            }
        }
        if (stateFile.isFile && (owner == null || readState().owner != owner)) onAppAccountChanged()
    }

    internal suspend fun clearKey() = keyMutex.withLock {
        keys.set(null)
        keyOwner = ""
    }

    /** False if the verified access captured by the caller can no longer authorize this write. */
    suspend fun setKey(value: String?, accessIsCurrent: () -> Boolean): Boolean {
        val accepted = keyMutex.withLock {
            val owner = owner() ?: return@withLock false
            fun current() = accessIsCurrent() && owner() == owner
            if (!current()) return@withLock false
            var unrecoverable = false
            val previous = try {
                readKey()?.takeIf { it.owner == owner }
            } catch (error: VaultException) {
                if (!isUnrecoverableVaultError(error)) throw error
                unrecoverable = true
                null
            }
            if (!current() || readState().owner?.let { it != owner } == true) return@withLock false
            val next = SoloistKeys.normalize(value)?.let { SoloistOwnedKey(owner, it) }
            withContext(NonCancellable) {
                val committed = try {
                    keys.set(next?.encode())
                    current()
                } catch (error: Exception) {
                    if (!unrecoverable && error !is VaultException.Unavailable) keys.set(previous?.encode())
                    throw error
                }
                if (!committed) keys.set(previous?.encode())
                keyOwner = (if (committed) next else previous)?.owner.orEmpty()
                committed
            }
        }
        if (accepted) retry()
        return accepted
    }

    private fun saveState(state: EngineState) {
        host.home.mkdirs()
        writeAtomically(stateFile, STATE_JSON.encodeToString(EngineState.serializer(), state))
    }

    /**
     * A new build is in place (the renewal installed it, or the previous one is
     * back). Soloist running keeps the file it opened: it is started again now
     * if nothing plays, else as soon as nothing does.
     */
    fun onBuildInstalled() {
        retry()
        val running = synchronized(lock) { process?.isAlive() == true }
        if (!running) return
        if (!host.policy().allows(runningSha)) {
            reevaluate()
            return
        }
        val candidate = store.read().current ?: return
        if (!host.policy().allows(candidate.sha256) || candidate.expiry() <= store.effectiveNow()) return
        if (_status.value.playing || holdRestarts()) {
            restartWhenIdle = true
            diagnostics.add(SoloistDiagnostics.Event.RESTART_DEFERRED)
        } else {
            diagnostics.add(SoloistDiagnostics.Event.RESTARTING)
            restart()
        }
    }

    /**
     * The network or the playback changed: Soloist reads its quality only when
     * it starts, so a different one (another network, a network that does not
     * keep up) takes a new run, made only while nothing plays. S4 calls it on
     * network changes; the engine itself after each change of playback.
     */
    /**
     * True while the app has a queue in front on Soloist (S4 review, point 5):
     * a restart would lose it (a new process starts with nothing), so the
     * restarts the app decides (a new quality, a new build) wait until it is
     * false; [onReleasedFront] then does what waited.
     */
    @Volatile
    var holdRestarts: () -> Boolean = { false }

    /** Nothing of the app's is in front on Soloist any more: the restart that waited, now. */
    fun onReleasedFront() {
        if (restartWhenIdle && !_status.value.playing) {
            restartWhenIdle = false
            diagnostics.add(SoloistDiagnostics.Event.RESTARTING)
            restart()
        } else {
            checkQuality()
        }
    }

    fun checkQuality() {
        val online = host.online()
        noteGap("(the network changes)")
        // No network is no choice of one: the quality of the next is known when it is there.
        if (!online) return
        // Soloist reads its name servers from a file, and keeps the old network's otherwise (R-5).
        if (_status.value.running) runCatching { host.writeResolver() }
        qualityWatch.onNetwork(host.qualityNetwork())
        // Before the quality, or it could start over twice for the same network.
        if (restartOwed && !holdRestarts()) return restartSilent()
        restartOwed = false
        val status = _status.value
        val wanted = qualityWatch.effective(host.quality())
        val differs = status.quality != null && status.quality != wanted
        if (SoloistQualityWatch.restartNow(status.quality, wanted, status.playing) && !holdRestarts()) {
            diagnostics.add(SoloistDiagnostics.Event.QUALITY_CHANGED)
            qualityWaits = false
            restart()
        } else qualityWaits = differs
    }

    /**
     * Soloist runs at another quality than the one for this network, and a new
     * run would interrupt a song: the service lets the song end, gives the next
     * one to librespot, and this restarts meanwhile (21/12, Alessio: the change
     * between Wi-Fi and mobile data is made between two songs).
     */
    @Volatile
    var qualityWaits = false
        private set

    /** A restart asked for with no network: it is for the next one ([checkQuality]). */
    @Volatile private var restartOwed = false

    /**
     * The service took the music back from a Soloist that had gone silent: it starts over, when there is a network to
     * start with. Without one it only failed, and tried again every minute until it was switched off (A-16).
     */
    fun restartSilent() {
        restartOwed = false
        if (!_status.value.running || _status.value.pairing || holdRestarts()) return
        if (!host.online()) {
            restartOwed = true
            return
        }
        diagnostics.add(SoloistDiagnostics.Event.RESTARTING)
        restart()
    }

    private fun launch(launch: Long) {
        if (fullLog == null && !fullLogChecked) {
            // A release build never keeps Soloist's whole output (14/12).
            fullLogChecked = true
            runCatching { SoloistFullLog.deleteIn(host.home) }
        }
        if (!host.wanted() || !host.supported() || !host.networkAllowed()) return
        synchronized(this) {
            // The ten minutes to be reached ended before this start (a restart that waited, a start
            // asked meanwhile): stopped there, not a 33 MB process started only to be stopped.
            if (generation.get() == launch && controlExpired()) {
                noControl()
                return
            }
        }
        host.refreshBrake()
        if (generation.get() != launch) return
        val username = host.appUsername()?.takeIf(String::isNotBlank) ?: return
        val owner = accountDigest(username)
        val state = readState()
        if (rebinding) return
        val pairing = _status.value.pairing && !state.paired
        val pairDeadline = if (pairing) pairingDeadline ?: return else null
        val facts = facts()
        if (!SoloistFallback.shouldRun(facts, _status.value.pairing)) {
            // A broken or refused build: the one before, or the renewal.
            if (facts.wanted && facts.supported && !facts.hasBinary || facts.suspended && !host.policy().suspended) {
                recoverBinary()
            }
            if (facts.expired) host.onExpired()
            return
        }
        if (state.owner != owner) return
        val candidate = store.pinLaunchCandidate { sha -> activeBuilds.updateAndGet { it.copy(launching = sha) } } ?: return
        val (build, file) = candidate
        val sha = build.sha256
        if (!host.policy().allows(sha)) return
        if (buildExpired(build)) {
            reportLaunchExpiry()
            return
        }
        store.effectiveNow()
        runCatching { store.prune(setOf(sha)) }
        val secret = runBlocking { keyMutex.withLock { readKeyIfRecoverable()?.takeIf { it.owner == owner }?.secret } }
        if (secret == null) {
            diagnostics.add(SoloistDiagnostics.Event.NO_KEY)
            return
        }
        val name = SoloistConnectName.of(host.deviceName(), host.testBuild)
        val quality = qualityWatch.effective(host.quality())
        cleanOnStart()
        val fifo = synchronized(this) {
            if (generation.get() != launch || owner != owner()) return
            val killed = strays(host.home)
            if (killed > 0) diagnostics.add(SoloistDiagnostics.Event.STRAYS_STOPPED)
            host.prepareRuntime()
            host.writeResolver()
            SoloistPrefs.write(host.home, quality, host.normalize())
            if (pairing) null else host.openAudio()
        }
        val spec = SoloistLaunchSpec(
            command = SoloistRuntime.command(host.nativeDir, host.home, file) +
                SoloistArgs.of(name, host.home, SoloistCache.sizeMb(host.freeBytes()), secret, pairing = pairing),
            environment = SoloistRuntime.environment(host.nativeDir, host.home, host.tmpDir, fifo),
            directory = host.home,
            build = candidate,
            pairing = pairing,
            pairingDeadline = pairDeadline,
            onSpawned = { child ->
                synchronized(lock) {
                    if (generation.get() != launch) throw SoloistBuildRejected("launch cancelled")
                    pendingProcess = child
                    activeBuilds.updateAndGet { it.copy(running = sha) }
                }
            },
            admit = { approve ->
                host.admitWithBrake {
                    synchronized(lock) {
                        if (generation.get() != launch || owner() != owner || !host.wanted() ||
                            !host.networkAllowed() || !host.policy().allows(sha)) throw SoloistBuildRejected("launch revoked")
                        if (pairDeadline != null && host.elapsedRealtime() >= pairDeadline) {
                            throw SoloistBuildRejected("pairing expired")
                        }
                        if (buildExpired(build)) throw SoloistLaunchExpired()
                        // Its ten minutes to be reached may end while the build is streamed, after the
                        // launch's own check: not approved then (final touches of 14/12).
                        if (controlExpired()) throw SoloistControlExpired()
                        if (generation.get() != launch || !host.networkAllowed()) throw SoloistBuildRejected("launch revoked")
                        approve()
                        if (generation.get() != launch || !host.networkAllowed()) {
                            pendingProcess?.kill()
                            throw SoloistBuildRejected("launch revoked")
                        }
                    }
                }
            },
        )
        networkRetryDelay = null
        zeroConf = null
        val started = try {
            launcher.start(spec)
        } catch (error: Exception) {
            synchronized(lock) {
                if (generation.get() == launch) {
                    pendingProcess = null
                    activeBuilds.updateAndGet { it.copy(running = null) }
                }
            }
            host.closeAudio()
            if (error is SoloistControlExpired) {
                // Stopped there, the session kept, as when the ten minutes end before the start.
                synchronized(this) { if (generation.get() == launch) noControl() }
            }
            if (generation.get() == launch) {
                if (error is SoloistLaunchExpired) reportLaunchExpiry()
                else if (error is SoloistBuildRejected && store.verifiedBinary() == null) recoverBinary()
            }
            throw error
        }
        val calledOff = synchronized(lock) {
            if (generation.get() != launch || owner() != owner || !host.wanted() || !host.networkAllowed() ||
                !host.policy().allows(sha) || buildExpired(build)) {
                true
            } else {
                process = started
                expiredSaid = false
                pendingProcess = null
                startedAt = clock()
                activeBuilds.updateAndGet { it.copy(running = sha, launching = null) }
                runningBuild = build
                runningPairMode = pairing
                listenerLog = PlaybackListenerLog()
                runningOwner = owner
                runningUsername = username
                _status.update { it.copy(running = true, expired = false, connectName = name, lastError = null, quality = quality) }
                false
            }
        }
        if (calledOff) {
            // Stopped while it was being started: it does not stay.
            started.kill()
            SoloistStop.stop(started)
            host.closeAudio()
            synchronized(lock) {
                if (generation.get() == launch) {
                    pendingProcess = null
                    activeBuilds.updateAndGet { it.copy(running = null) }
                    diagnostics.add(SoloistDiagnostics.Event.LAUNCH_CANCELLED)
                }
            }
            if (generation.get() == launch && buildExpired(build)) reportLaunchExpiry()
            return
        }
        val fullLogEpoch = synchronized(this) {
            if (!isGeneration(launch)) return
            diagnostics.add(SoloistDiagnostics.Event.STARTED, if (pairing) "pairing" else "playback")
            watchExpiry(launch, build)
            if (!pairing) {
                socketRetryMs = SOCKET_RETRY_FIRST_MS
                watchPortFile(launch)
                if (!_status.value.pairing && !state.confirmed) watchControl(launch)
            }
            // Taken under the lock that forgetting the session takes too: what this run writes
            // to the whole log after a «Forget» (or a sign-out) is dropped, not a new file.
            fullLog?.epoch().also { playbackLogEpoch = it.takeUnless { pairing } }
        }
        background("soloist-log") { follow(started, launch, secret, pairing, fullLogEpoch) }
    }

    private class SoloistLaunchExpired : java.io.IOException("launch expired")

    private class SoloistControlExpired : java.io.IOException("ten minutes to be reached ended")

    private fun reportLaunchExpiry() {
        _status.update { it.copy(expired = true) }
        host.onExpired()
    }

    private fun expired(builds: SoloistBuilds, deadline: Long?): Boolean =
        store.isExpired(builds, deadline)

    private fun buildExpired(build: SoloistBuild): Boolean {
        val builds = store.read()
        return expired(builds, builds.deadlines[build.sha256] ?: build.expiry())
    }

    private fun watchExpiry(launch: Long, build: SoloistBuild) {
        expiryJob?.cancel()
        expiryJob = scope.launch {
            while (true) {
                if (!isGeneration(launch)) return@launch
                val builds = store.read()
                val deadline = builds.deadlines[build.sha256] ?: build.expiry()
                if (expired(builds, deadline)) {
                    onClockChanged()
                    return@launch
                }
                delay((deadline - store.currentTime()).coerceAtLeast(1))
            }
        }
    }

    /** A wall clock change can invalidate a running build or move its deadline closer. */
    fun onClockChanged() {
        val revoked = synchronized(lock) {
            val build = runningBuild
            if (build == null || !buildExpired(build)) null else {
                process?.kill()
                generation.incrementAndGet()
            }
        }
        // Persist the highest observed floor to disk on both rollbacks and forward jumps so a
        // subsequent process restart cannot re-admit a rolled-back wall clock.
        runCatching { store.effectiveNow(persist = true) }
        synchronized(this) {
            if (revoked != null) {
                if (generation.get() != revoked) return
                if (_status.value.pairing) forgetPairing() else stop(force = true)
                reportLaunchExpiry()
            } else {
                val build = runningBuild ?: return
                val launch = generation.get()
                if (isGeneration(launch)) watchExpiry(launch, build)
            }
        }
    }

    /** The build in use cannot run: the one before if it is whole and allowed, else the renewal is told. */
    private fun recoverBinary() {
        if (store.read().current == null) return
        if (store.rollBack(::canRestoreBuild)) {
            diagnostics.add(SoloistDiagnostics.Event.ROLLED_BACK)
            retry()
            scheduleRestart(100)
        } else {
            diagnostics.add(SoloistDiagnostics.Event.RENEWAL_NEEDED)
            host.onBinaryUnusable()
        }
    }

    private fun canRestoreBuild(sha: String) = host.wanted() && host.networkAllowed() && host.policy().allows(sha)

    /** Reads what Soloist writes until it exits, then decides what comes next. */
    private fun follow(running: SoloistProcess, launch: Long, key: String? = null, pairing: Boolean = false, epoch: Long? = null) {
        val log = Channel<SoloistLogEvent>(Channel.UNLIMITED)
        val full = fullLog.takeIf { epoch != null }
        full?.mark("start ${if (pairing) "pairing (--pair)" else "playback"} pid=${running.pid}", epoch)
        thread(name = "soloist-log-reader", isDaemon = true) {
            try {
                running.output.bufferedReader().forEachLine { line ->
                    val events = SoloistLog.read(line)
                    if (full != null) {
                        // Three adjacent PCM fields look like a phone number to the
                        // text filter. Only retain the parsed format, never the tail.
                        val pcm = events.filterIsInstance<SoloistLogEvent.Pcm>().firstOrNull()
                        val text = if (pcm == null) scrub(line, key) else {
                            "SQPCM ${pcm.format} ${pcm.rate} ${pcm.channels}" + if (pcm.supported) "" else " unsupported"
                        }
                        full.line(text, epoch)
                    }
                    for (event in events) {
                        if (event is SoloistLogEvent.Expires && event.days <= 0) {
                            synchronized(lock) {
                                if (generation.get() == launch && process === running && !expiredSaid) {
                                    expiredSaid = true
                                    running.kill()
                                }
                            }
                        }
                        log.trySend(event)
                    }
                }
            } catch (_: java.io.IOException) {
                // The process may close its output when stopped.
            } finally {
                log.close()
            }
        }
        // Account confirmation and expiry bookkeeping can wait for a renewal on disk.
        // The reader can still see an expiry and stop this exact process while they wait.
        runCatching {
            runBlocking {
                for (event in log) synchronized(this@SoloistEngine) {
                    if (isGeneration(launch)) onLogEvent(event, launch, key)
                }
            }
        }
        log.cancel()
        val code = runCatching { running.waitFor() }.getOrNull()
        // Not after a «Forget» or a sign-out (the epoch moved on): the file they deleted stays deleted.
        full?.mark("exit code ${code ?: "?"}", epoch)
        full?.close()
        synchronized(this) {
            if (!isGeneration(launch)) return
            val sha = runningSha
            val pairMode = runningPairMode
            val owner = runningOwner
            val ranFor = clock() - startedAt
            synchronized(lock) {
                process = null
                activeBuilds.updateAndGet { it.copy(running = null) }
                runningBuild = null
                runningPairMode = false
                runningOwner = null
                runningUsername = null
                generation.incrementAndGet()
            }
            portJob?.cancel()
            expiryJob?.cancel()
            socketGeneration.incrementAndGet()
            val closing = channel
            channel = null
            closing?.close()
            withdraw()
            host.closeAudio()
            _status.update { it.copy(running = false, loggedIn = false, reconnecting = false, active = null, playback = null, quality = null,
                account = null, deviceId = null, accountMatch = AccountMatch.UNKNOWN) }
            diagnostics.add(
                SoloistDiagnostics.Event.EXITED,
                "code ${code ?: "?"}, ${if (pairMode) "pairing" else "playback"}, after ${ranFor / 1000} s",
            )
            if (!host.wanted() || !host.networkAllowed() || owner != owner()) return
            runCatching { store.effectiveNow(persist = true) }
            runCatching { store.prune() }
            if (code == SoloistCrashPolicy.EXIT_EXPIRED || expiredSaid) {
                onExpiredExit(sha)
                return
            }
            if (pairMode) {
                if (code == 0 && _status.value.pairing) {
                    // H2 of 14/12: an exit 0 with nothing saved is a pairing that did not happen.
                    val saved = sessionFiles()
                    diagnostics.add(
                        SoloistDiagnostics.Event.PAIR_EXIT,
                        if (saved > 0) "code 0, Soloist saved its session ($saved files)" else "code 0, but Soloist saved no session",
                    )
                    writeState(readState().copy(paired = true))
                    keepPairingOpenAtLeast(CONTROL_GRACE_MS)
                    scheduleRestart(100)
                } else {
                    diagnostics.add(SoloistDiagnostics.Event.PAIR_EXIT, "code ${code ?: "?"}, nothing kept")
                    cancelPairing()
                    clearSession()
                }
                return
            }
            when (val action = crashes.onExit(code, ranFor, expiredSaid)) {
                is ExitAction.Restart -> scheduleRestart(networkRetryDelay ?: action.afterMs)
                is ExitAction.GiveUp -> {
                    if (sha == store.read().current?.sha256 && store.rollBack(::canRestoreBuild)) {
                        retry()
                        scheduleRestart(100)
                    } else _status.update { it.copy(gaveUp = true, expired = action.expired) }
                }
            }
        }
    }

    /**
     * Starts Soloist again in [afterMs], within the same attempt. If its ten minutes to be reached
     * end first ([controlDeadline]), it stops there instead, with the session kept, and nothing is
     * started (re-check of 14/12).
     */
    private fun scheduleRestart(afterMs: Long) {
        val expected = generation.get()
        val at = host.elapsedRealtime() + afterMs
        restartJob?.cancel()
        restartJob = scope.launch {
            while (true) {
                val now = host.elapsedRealtime()
                val deadline = controlDeadline
                delay(((if (deadline != null && deadline in now + 1 until at) deadline else at) - now).coerceAtLeast(0))
                synchronized(this@SoloistEngine) {
                    if (generation.get() != expected) return@launch
                    if (controlExpired()) {
                        noControl()
                        return@launch
                    }
                    if (host.elapsedRealtime() >= at) {
                        start()
                        return@launch
                    }
                }
            }
        }
    }

    private fun isGeneration(expected: Long): Boolean =
        synchronized(lock) { generation.get() == expected && process != null }

    /**
     * The build Soloist ran has expired. If a newer one is in place already
     * (installed while the old one played), it starts with that; otherwise
     * that build is marked expired, librespot plays, and the renewal runs now.
     */
    private fun onExpiredExit(sha: String?) {
        sha?.let(store::markExpired)
        val current = store.read().current
        if (sha != null && current != null && current.sha256 != sha && current.expiry() > store.effectiveNow() && store.verifiedBinary() != null) {
            diagnostics.add(SoloistDiagnostics.Event.BUILD_EXPIRED)
            crashes.reset()
            scheduleRestart(SoloistCrashPolicy.RESTART_AFTER_MS)
            return
        }
        _status.update { it.copy(gaveUp = true, expired = true) }
        diagnostics.add(SoloistDiagnostics.Event.BUILD_EXPIRED)
        host.onExpired()
    }

    private fun onLogEvent(event: SoloistLogEvent, launch: Long, key: String? = null) {
        when (event) {
            is SoloistLogEvent.WebSocket -> if (!runningPairMode) {
                diagnostics.add(SoloistDiagnostics.Event.CONTROL_NOTE, "Soloist's WebSocket is listening")
                connect(event.port, launch)
            }
            is SoloistLogEvent.ZeroConf -> {
                zeroConf = event
                diagnostics.add(SoloistDiagnostics.Event.PAIR_NOTE, "Soloist's sign-in server is up (port ${event.port})")
                if (runningPairMode && _status.value.pairing) announce()
            }
            is SoloistLogEvent.Expires -> {
                // On the record of the build this Soloist runs, not of one installed since.
                runningSha?.let { store.recordExpiry(it, event.days) }
                _status.update { it.copy(expiresInDays = event.days) }
                if (!expiredSaid) runningBuild?.let { watchExpiry(launch, it) }
            }
            is SoloistLogEvent.LoggedIn -> onAccount(event.username)
            is SoloistLogEvent.DeviceId -> _status.update { it.copy(deviceId = event.id) }
            is SoloistLogEvent.Codec -> _status.update { it.copy(codec = event.name) }
            is SoloistLogEvent.Bitrate -> _status.update { it.copy(bitrateKbps = event.kbps) }
            is SoloistLogEvent.NetworkError -> onNetworkError()
            is SoloistLogEvent.Speech -> _status.update { it.copy(speechNext = event.speech) }
            SoloistLogEvent.Automix -> _status.update { it.copy(automix = true) }
            is SoloistLogEvent.OwnCrossfade -> _status.update { it.copy(ownCrossfade = event.on) }
            is SoloistLogEvent.Seccomp -> diagnostics.add(SoloistDiagnostics.Event.SYSCALL_REFUSED, "syscall ${event.syscall}")
            is SoloistLogEvent.Pcm -> diagnostics.pcm(event.format, event.rate, event.channels, event.supported)
            is SoloistLogEvent.LaunchError -> {
                val text = scrub(event.message, key)
                diagnostics.add(SoloistDiagnostics.Event.LAUNCH_ERROR, text)
                listenerLog.provisionalError = false
                _status.update { it.copy(lastError = text) }
            }
            is SoloistLogEvent.Problem -> {
                val text = scrub(event.message, key)
                val secondary = event.error && !runningPairMode && listenerLog.secondaryFailure(event.message)
                val kind = if (event.error && !secondary) SoloistDiagnostics.Event.LOG_PROBLEM else SoloistDiagnostics.Event.LOG_WARNING
                diagnostics.add(kind, text)
                if (secondary) {
                    // The private channel can authenticate before or after this
                    // line. Do not mask an unrelated error in either ordering.
                    if (_status.value.lastError == null && (!socketAuthenticated || !accountConfirmed())) {
                        listenerLog.provisionalError = true
                        _status.update { it.copy(lastError = text) }
                    }
                } else if (event.error) {
                    listenerLog.provisionalError = false
                    _status.update { it.copy(lastError = text) }
                }
            }
            is SoloistLogEvent.Guard -> {
                listenerLog.observe(event.text)
                diagnostics.add(SoloistDiagnostics.Event.GUARD, scrub(event.text, key))
            }
            is SoloistLogEvent.Note -> diagnostics.add(
                if (event.about == SoloistLogEvent.Note.About.PAIRING) SoloistDiagnostics.Event.PAIR_NOTE else SoloistDiagnostics.Event.CONTROL_NOTE,
                scrub(event.text, key),
            )
        }
    }

    /**
     * Soloist's words as they may be kept and shown: see [SoloistScrub]. The phone's own names go in
     * whole: hidden word by word, a part of one would be left for the shareable log's filter not to find.
     */
    private fun scrub(text: String, key: String?): String = SoloistScrub.clean(
        text,
        names = listOf(_status.value.account, host.appUsername(), runningUsername),
        key = key,
        home = host.home.path,
        devices = listOf(host.phoneName(), host.deviceName()),
    )

    /** Files Soloist keeps in its data dir, its own bookkeeping aside: a count, never a name. */
    private fun sessionFiles(): Int = runCatching {
        File(host.home, "data").walkTopDown()
            .count { it.isFile && it.name !in setOf("ws.port", "ws.addr", "soloist.pid") }
    }.getOrDefault(0)

    private fun onAccount(username: String) {
        val match = SoloistAccountCheck.match(username, host.appUsername())
        _status.update { it.copy(account = username, accountMatch = match) }
        if (match == AccountMatch.DIFFERENT) stopForOtherAccount()
        else if (match == AccountMatch.SAME && _status.value.loggedIn) confirmAccount()
        diagnostics.add(SoloistDiagnostics.Event.ACCOUNT_SEEN, match.name.lowercase())
    }

    /** The sighting belongs to the account that fetched it and to this process's device. */
    @Synchronized
    fun onAppDevices(seen: Boolean, appUser: String? = host.appUsername(), device: String? = _status.value.deviceId) {
        val status = _status.value
        if (device == null || status.deviceId != device || !status.loggedIn || status.otherAccount ||
            appUser == null || appUser != host.appUsername() || owner() != runningOwner) return
        val match = SoloistAccountCheck.match(status.account, appUser, seen)
        _status.update { it.copy(accountMatch = match) }
        if (match == AccountMatch.DIFFERENT) stopForOtherAccount()
        else if (match == AccountMatch.SAME) confirmAccount()
    }

    @Synchronized
    fun onAppAccountChanged() {
        forgetPairing()
        diagnostics.clear()
    }

    private fun stopForOtherAccount() {
        forgetPairing()
        _status.update { it.copy(accountMatch = AccountMatch.DIFFERENT) }
        diagnostics.add(SoloistDiagnostics.Event.ACCOUNT_MISMATCH)
    }

    private fun confirmAccount() {
        if (expiredSaid) return
        val state = readState()
        val owner = owner()
        if (owner != null && state.owner == owner && runningOwner == owner) {
            if (!state.confirmed || state.unreachable) writeState(state.copy(confirmed = true, unreachable = false))
            controlJob?.cancel()
            controlDeadline = null
            runningSha?.let(store::confirmLaunch)
            diagnostics.add(SoloistDiagnostics.Event.ACCOUNT_CONFIRMED)
            if (_status.value.pairing) finishPairing()
            refreshAfterReconnect()
        }
    }

    /** Shared gate for volume, Connect and Jam. The sound and the commands to this process go by [mayBeHeard]. */
    fun accountConfirmed(): Boolean = _status.value.loggedIn && sameAccountRuns()

    /** This run is of the app's account, and has been seen to be. */
    private fun sameAccountRuns(): Boolean {
        val snapshot = _status.value
        val username = host.appUsername()
        return !expiredSaid && username != null && username == runningUsername && snapshot.running &&
            snapshot.accountMatch == AccountMatch.SAME && host.wanted() && host.networkAllowed() &&
            host.policy().allows(runningSha)
    }

    /**
     * Soloist, confirmed as the app's account, says that it is not signed in while the phone has no network. What it
     * still has in memory is that account's: it is the same run, and nobody signs in without a network. Over when it
     * is signed in again, or a while after the network is back ([doubtSignOut]): it takes Soloist some seconds to
     * sign in, and the music in memory was cut off in the middle by the very network it was waiting for (D-3, 22/12).
     * Whoever else signed in meanwhile would say so first, and [sameAccountRuns] would not hold.
     */
    @Volatile private var signedOutOffline = false

    /**
     * Whether what comes out of Soloist may be heard. The gate was [accountConfirmed] alone: a Soloist that takes the
     * loss of the network for a sign-out was silenced with minutes of music still in its memory (R-6).
     */
    fun mayBeHeard(): Boolean = (_status.value.loggedIn || signedOutOffline) && sameAccountRuns()

    /** This channel is of a Soloist signed in, or of the same one that says it is not for want of a network. */
    private fun channelIsOurs() = socketAuthenticated || signedOutOffline

    private fun onNetworkError() {
        // A new run would lose the music it still has in memory: it starts over with the network (see doubtSignOut).
        if (_status.value.loggedIn || signedOutOffline && sameAccountRuns()) return
        val wait = signInRetry.onNetworkError() ?: return
        networkRetryDelay = wait
        // It cannot reach Spotify: whether it is signed in is not known (see doubtSignOut).
        signedOutMs = 0
        diagnostics.add(SoloistDiagnostics.Event.NETWORK_RETRY)
        val expected = generation.get()
        restartJob?.cancel()
        restartJob = scope.launch {
            delay(wait)
            synchronized(this@SoloistEngine) {
                if (isGeneration(expected) && controlExpired()) {
                    noControl()
                } else if (isGeneration(expected) && !_status.value.loggedIn && host.wanted() && host.networkAllowed()) {
                    signInRetry.onRestarted()
                    restart()
                }
            }
        }
    }

    // ------------------------------------------------------------ WebSocket

    /**
     * Soloist writes its port to `data/ws.port`, steadier than its log: read a few times after a
     * start (0.5, 1, 2, 4, 8 s), and after a lost connection tried again from [first] on, each wait
     * twice the one before up to [SOCKET_RETRY_MAX_MS]. While an earlier connect still waits in
     * the connector ([SoloistConnector.busy]) no new one starts, and that wait does not count:
     * on 14/12 the failures came every half second and pushed every other line out of the log.
     */
    private fun watchPortFile(launch: Long, knownPort: Int? = null, first: Long = SOCKET_RETRY_FIRST_MS) {
        portJob?.cancel()
        portJob = scope.launch {
            var wait = first
            var tries = 0
            while (tries < PORT_TRIES) {
                delay(wait)
                wait = (wait * 2).coerceAtMost(SOCKET_RETRY_MAX_MS)
                synchronized(this@SoloistEngine) {
                    if (!isGeneration(launch)) return@launch
                    if (channel != null) return@launch
                    if (connector.busy) return@synchronized
                    tries++
                    (knownPort ?: SoloistArgs.readPort(host.home))?.let { connect(it, launch) }
                }
            }
        }
    }

    private fun connect(port: Int, launch: Long) {
        if (channel != null || runningPairMode || !isGeneration(launch)) return
        val ticket = socketGeneration.incrementAndGet()
        socketPort = port
        socketAuthenticated = false
        // An attempt is not an open channel (14/12): «opened» only once Soloist answers the handshake.
        diagnostics.add(SoloistDiagnostics.Event.SOCKET_CONNECTING)
        val opening = connector.connect(
            port,
            onOpen = {
                synchronized(this) {
                    if (ticket == socketGeneration.get() && isGeneration(launch)) diagnostics.add(SoloistDiagnostics.Event.SOCKET_OPENED)
                }
            },
            onText = { text ->
                synchronized(this) {
                    if (ticket == socketGeneration.get() && isGeneration(launch)) {
                        // Soloist speaks on this channel: the next loss is tried again at once.
                        socketRetryMs = SOCKET_RETRY_FIRST_MS
                        onSocketText(text)
                    }
                }
            },
            onClosed = { cause ->
                synchronized(this) {
                    socketLost(ticket, launch, cause)
                }
            },
        )
        if (ticket != socketGeneration.get() || !isGeneration(launch)) {
            opening.close()
            return
        }
        channel = opening
        refreshAfterReconnect()
    }

    private fun socketLost(ticket: Long, launch: Long, cause: Throwable? = null) {
        if (ticket != socketGeneration.get() || !isGeneration(launch)) return
        if (cause != null) {
            val said = cause.message?.let { scrub(it, null).take(80) }
            diagnostics.add(SoloistDiagnostics.Event.SOCKET_FAILED, listOfNotNull(cause.javaClass.simpleName, said).joinToString(": "))
        }
        socketGeneration.incrementAndGet()
        socketAuthenticated = false
        val closing = channel
        channel = null
        if (!_status.value.reconnecting) watchReconnect(launch)
        _status.update { it.copy(reconnecting = true, active = null) }
        closing?.close()
        val wait = socketRetryMs
        socketRetryMs = (wait * 2).coerceAtMost(SOCKET_RETRY_MAX_MS)
        watchPortFile(launch, socketPort, first = wait)
    }

    /**
     * The channel is down and stays down: with nothing playing, or a song that
     * librespot has taken over meanwhile, Soloist starts over (R-7, 21/12). The
     * waits between the tries grow to half a minute with no end to them, and
     * nobody restarted it. Music that plays is left alone: it does not need the
     * channel. Nor before the first sign-in, which has its own ten minutes.
     */
    private fun watchReconnect(launch: Long) {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            while (true) {
                delay(RECONNECT_RESTART_MS)
                synchronized(this@SoloistEngine) {
                    val status = _status.value
                    if (!isGeneration(launch) || !status.reconnecting) return@launch
                    if (status.loggedIn && !status.pairing && (status.playback != "playing" || !holdRestarts())) {
                        diagnostics.add(SoloistDiagnostics.Event.RESTARTING)
                        restart()
                        return@launch
                    }
                }
            }
        }
    }

    private var reconnectJob: Job? = null

    internal fun requestFocusPause() {
        focusPause.set(PendingPause(generation.get()))
    }

    /** A deliberate play supersedes even a pause that could not yet be sent. */
    internal fun cancelPendingPause() = focusPause.set(null)

    /** Called in command order, and again at authentication if the socket was lost. */
    @Synchronized
    internal fun flushFocusPause() {
        val pause = focusPause.get() ?: return
        val ticket = socketGeneration.get()
        if (pause.launch != generation.get()) {
            focusPause.compareAndSet(pause, null)
            return
        }
        if (pause.sentOn == ticket || !channelIsOurs() || !mayBeHeard()) return
        val opened = channel ?: return
        pause.sentOn = ticket
        if (!opened.send(SoloistMessages.pause())) socketLost(ticket, pause.launch)
    }

    @Synchronized
    private fun finishFocusPause() {
        val pause = focusPause.get() ?: return
        if (pause.sentOn == socketGeneration.get()) focusPause.compareAndSet(pause, null)
    }

    private fun refreshAfterReconnect() {
        if (!socketAuthenticated || !accountConfirmed()) return
        if (listenerLog.provisionalError) {
            listenerLog.provisionalError = false
            _status.update { it.copy(lastError = null) }
        }
        flushFocusPause()
        if (!_status.value.reconnecting) return
        val opened = channel ?: return
        val launch = generation.get()
        val ticket = socketGeneration.get()
        if (!opened.send(SoloistMessages.getState()) || !opened.send(SoloistMessages.getQueue())) {
            socketLost(ticket, launch)
        } else if (ticket == socketGeneration.get()) {
            _status.update { it.copy(reconnecting = false) }
        }
    }

    private fun onSocketText(text: String) {
        val event = SoloistMessages.parse(text) ?: return
        if (event is SoloistEvent.AuthState) {
            socketAuthenticated = event.loggedIn
            onAuth(event.loggedIn, event.active)
            refreshAfterReconnect()
        }
        gapWord(event)?.let(::noteGap)
        // The music it is heard with goes on, and stops, and gives way to the next song, as at any other time.
        if (!mayBeHeard()) return
        when (event) {
            is SoloistEvent.PlaybackState -> {
                if (channelIsOurs()) confirmedState = Snapshot(socketGeneration.get(), ++stateRevision, event)
                _status.update { it.copy(active = event.active ?: it.active, volume = event.volume ?: it.volume) }
                remember(listOf(event.item))
                event.status?.let(::onPlayback)
            }
            is SoloistEvent.QueueChanged -> {
                socketRows = event.upcoming.size
                remember((event.previous + event.upcoming).map { it.item })
            }
            is SoloistEvent.TrackChanged -> {
                confirmedState = null
                sounded = false
                remember(listOf(event.item))
            }
            is SoloistEvent.PlaybackChanged -> onPlayback(event.status)
            is SoloistEvent.DeviceChanged -> _status.update { it.copy(active = event.active ?: it.active) }
            is SoloistEvent.VolumeChanged -> _status.update { it.copy(volume = event.volume) }
            is SoloistEvent.Error -> diagnostics.add(SoloistDiagnostics.Event.SOCKET_ERROR)
            else -> Unit
        }
        playbackLogEpoch?.let { fullLog?.reply(event, it) }
        _events.tryEmit(event)
    }

    private fun onPlayback(playback: String) {
        if (playback == "paused" || playback == "idle") finishFocusPause()
        val expected = generation.get()
        val was = _status.value.playback
        _status.update { it.copy(playback = playback) }
        // A song that waits because there is no network says nothing of what the network can carry.
        if (playback == "buffering" && was == "playing" && sounded && host.online()) qualityWatch.onBuffering()
        if (playback == "playing") sounded = true
        if (!_status.value.playing && was != playback) {
            if (restartWhenIdle && !holdRestarts()) {
                restartWhenIdle = false
                diagnostics.add(SoloistDiagnostics.Event.RESTARTING)
                scope.launch { synchronized(this@SoloistEngine) { if (isGeneration(expected)) restart() } }
            } else {
                scope.launch { synchronized(this@SoloistEngine) { if (isGeneration(expected)) checkQuality() } }
            }
        }
    }

    /**
     * Signed in, as the WebSocket says: from the Spotify app (the guide's last
     * step) it says so long before its log names the account, which it does
     * at its next start (Square, 73158056).
     */
    private fun onAuth(loggedIn: Boolean, active: Boolean?) {
        val was = _status.value.loggedIn
        _status.update { it.copy(loggedIn = loggedIn, active = active ?: it.active) }
        // Said again it is the same word, and takes nothing back (A2-5).
        signedOutOffline = !loggedIn && (was && !host.online() || signedOutOffline && sameAccountRuns())
        if (loggedIn) {
            signOutJob?.cancel()
            signOutJob = null
        }
        if (loggedIn && !was) {
            signInRetry.onSignedIn()
            if (_status.value.accountMatch == AccountMatch.SAME) confirmAccount()
        } else if (was && !loggedIn) {
            doubtSignOut()
        }
    }

    private var signOutJob: Job? = null
    private var signedOutMs = 0L

    /**
     * Soloist was signed in and says it is not any more. Forgetting the pairing
     * at the first word meant doing it again from a PC, for what may be a bad
     * moment of the network (R-17, 21/12). So Soloist starts again with its
     * session kept, and only one that stays out for [SIGN_OUT_MS], with a
     * network there and up all the while, has really been signed out.
     *
     * One that went out with the network gets [SIGN_IN_AGAIN_MS] of network
     * first, to sign in by itself: a new run loses the music it has in memory.
     */
    private fun doubtSignOut() {
        if (signOutJob?.isActive == true) return
        diagnostics.add(SoloistDiagnostics.Event.SIGNED_OUT)
        val account = runningOwner
        signedOutMs = 0
        var restarted = false
        var backMs = 0L
        signOutJob = scope.launch {
            while (true) {
                synchronized(this@SoloistEngine) {
                    val status = _status.value
                    if (status.loggedIn || account == null || account != owner() || !readState().paired) {
                        signedOutOffline = false
                        return@launch
                    }
                    if (!host.online()) backMs = 0
                    else if (host.networkAllowed() && status.running) {
                        if (signedOutOffline && backMs < SIGN_IN_AGAIN_MS) {
                            backMs += SIGN_OUT_STEP_MS
                        } else if (!restarted) {
                            signedOutOffline = false
                            restarted = true
                            diagnostics.add(SoloistDiagnostics.Event.RESTARTING)
                            restart()
                        } else if (signedOutMs >= SIGN_OUT_MS) {
                            forgetPairing()
                            return@launch
                        } else signedOutMs += SIGN_OUT_STEP_MS
                    }
                }
                delay(SIGN_OUT_STEP_MS)
            }
        }
    }

    /**
     * A new list or context was sent to Soloist: whether it mixes it is said
     * anew by its log (Mix, S7; Square 705e9176 resets it with each play).
     */
    fun onPlaySent() {
        cancelPendingPause()
        sounded = false
        _status.update { it.copy(automix = false) }
    }

    /** Sends [message] (from [SoloistMessages]); false while control is unavailable. */
    @Synchronized
    fun send(message: String): Boolean {
        if (message == SoloistMessages.play()) cancelPendingPause()
        return send(message, socketGeneration.get())
    }

    /** Check again under the same lock as stop, after any wait on the worker. */
    @Synchronized
    fun sendCleanupPause(launch: Long, device: String, allowed: () -> Boolean) {
        if (generation.get() == launch && status.value.deviceId == device && allowed()) {
            send(SoloistMessages.pause())
        }
    }

    internal fun controlTicket(): Long? = socketGeneration.get().takeUnless { _status.value.reconnecting }

    @Synchronized
    internal fun send(message: String, ticket: Long): Boolean {
        // Whoever may be heard can be paused, and played again from its memory (A2-1).
        if (ticket != controlTicket() || !mayBeHeard()) return false
        val opened = channel ?: return false
        val launch = generation.get()
        if (opened.send(message)) return true
        socketLost(ticket, launch)
        return false
    }

    // ------------------------------------------------------------- pairing

    /**
     * The guide's third step: Soloist is announced on the network (only now)
     * until the Spotify app on another device signs it in, or [timeoutMs].
     */
    @Synchronized
    fun startPairing(timeoutMs: Long = PAIRING_TIMEOUT_MS) {
        val duration = timeoutMs.coerceIn(0, PAIRING_TIMEOUT_MS)
        val deadline = host.elapsedRealtime() + duration
        val owner = owner() ?: return
        if (!host.wanted() || !host.networkAllowed() || host.policy().suspended) return
        rebinding = true
        try {
            forgetPairing()
            if (owner != owner()) return
            writeState(EngineState(owner = owner))
            pairingDeadline = deadline
            _status.update { it.copy(pairing = true) }
        } finally {
            rebinding = false
        }
        armPairingTimer(deadline)
        val queued = synchronized(lock) {
            if (launching) pairStartQueued = true
            launching
        }
        if (!queued) start()
    }

    /**
     * The pairing ends before its time (the guide's «Stop waiting», the
     * service going away). Before the PC has signed Soloist in, nothing is
     * kept, as in S8. After (14/12, Alessio's choice to confirm): the session
     * the PC gave is kept, Soloist stopped, and the next start has its ten
     * minutes to be reached ([watchControl]).
     */
    @Synchronized
    fun stopPairing() {
        if (!_status.value.pairing) return
        if (pairedAwaitingControl()) {
            cancelPairing()
            stop(force = true)
        } else {
            forgetPairing()
        }
    }

    private fun armPairingTimer(deadline: Long) {
        pairingJob?.cancel()
        pairingJob = scope.launch {
            delay((deadline - host.elapsedRealtime()).coerceAtLeast(0))
            synchronized(this@SoloistEngine) { if (_status.value.pairing) pairingWindowEnded() }
        }
    }

    /** After the PC's sign-in, at least [ms] for Fluidify to reach Soloist, however late in the ten minutes it came. */
    private fun keepPairingOpenAtLeast(ms: Long) {
        val deadline = pairingDeadline ?: return
        val least = host.elapsedRealtime() + ms
        if (deadline < least) {
            pairingDeadline = least
            armPairingTimer(least)
        }
    }

    /**
     * The ten minutes are over. Nobody signed Soloist in: everything is
     * forgotten (S8). Signed in by the PC, but never reached by Fluidify
     * (14/12, the S25): [noControl].
     */
    private fun pairingWindowEnded() {
        if (pairedAwaitingControl()) noControl() else forgetPairing()
    }

    /**
     * Outside a pairing, an unconfirmed session (after «Retry», or an app started again) gets the
     * same ten minutes, counted from its first start ([controlDeadline]): a restart within them
     * watches the rest, and one after them ends at once.
     */
    private fun watchControl(launch: Long) {
        controlJob?.cancel()
        val deadline = controlDeadline ?: (host.elapsedRealtime() + CONTROL_TIMEOUT_MS).also { controlDeadline = it }
        controlJob = scope.launch {
            delay((deadline - host.elapsedRealtime()).coerceAtLeast(0))
            synchronized(this@SoloistEngine) {
                if (isGeneration(launch) && !_status.value.pairing && pairedAwaitingControl()) noControl()
            }
        }
    }

    /** The ten minutes of an unconfirmed session outside a pairing are over ([watchControl]). */
    private fun controlExpired(): Boolean {
        val deadline = controlDeadline ?: return false
        return host.elapsedRealtime() >= deadline && !_status.value.pairing && pairedAwaitingControl()
    }

    /** The PC gave Soloist this account's session (its files are kept), confirmed or not. */
    fun pairingKept(): Boolean {
        val state = readState()
        val owner = owner()
        return owner != null && state.owner == owner && state.paired
    }

    /** The PC gave Soloist this account's session, and Fluidify has not confirmed it yet. */
    private fun pairedAwaitingControl(): Boolean {
        val state = readState()
        val owner = owner()
        return owner != null && state.owner == owner && state.paired && !state.confirmed
    }

    /**
     * Alessio's choice of 14/12, to confirm: connected, but Fluidify could
     * not talk to Soloist. Soloist stops; its session is **kept** (not
     * deleted, as before, for a fault of the phone's side); the guide and the
     * page say so, with «Retry». It still goes with signing out, another
     * account (S8's check) and «Forget and connect again».
     */
    private fun noControl() {
        cancelPairing()
        stop(force = true)
        val state = readState()
        if (state.paired) writeState(state.copy(unreachable = true))
        diagnostics.add(SoloistDiagnostics.Event.NO_CONTROL)
    }

    private fun cancelPairing() {
        pairingDeadline = null
        pairingJob?.cancel()
        _status.update { it.copy(pairing = false) }
        withdraw()
    }

    private fun finishPairing() {
        diagnostics.add(SoloistDiagnostics.Event.PAIR_FINISHED)
        pairingJob?.cancel()
        pairingDeadline = null
        withdraw()
        _status.update { it.copy(pairing = false) }
    }

    private fun announce() {
        val service = zeroConf ?: return
        val name = SoloistConnectName.of(host.deviceName(), host.testBuild)
        announcer.announce(name, service.port, service.path)
        _status.update { it.copy(announced = true) }
        diagnostics.add(SoloistDiagnostics.Event.PAIR_ADVERTISED)
    }

    private fun withdraw() {
        if (!_status.value.announced) return
        announcer.withdraw()
        _status.update { it.copy(announced = false) }
    }

    // ---------------------------------------------------------------- state

    @kotlinx.serialization.Serializable
    internal data class EngineState(
        val paired: Boolean = false,
        val owner: String? = null,
        val confirmed: Boolean = false,
        /** Paired, but Fluidify could not reach Soloist in its ten minutes: kept stopped until «Retry» (14/12). */
        val unreachable: Boolean = false,
    )

    fun savedPairingConfirmed(): Boolean {
        val state = readState()
        return state.confirmed && state.owner != null && state.owner == owner()
    }

    private fun owner(): String? = host.appUsername()?.takeIf(String::isNotBlank)?.let(::accountDigest)

    private val stateFile get() = File(host.home, "engine.json")

    private fun readState(): EngineState =
        runCatching { STATE_JSON.decodeFromString(EngineState.serializer(), stateFile.readText()) }.getOrDefault(EngineState())

    private fun writeState(state: EngineState) {
        runCatching { saveState(state) }
    }

    /**
     * Forgets the pairing: Soloist's stored session (its data dir) and the
     * account remembered. For another account than the app's, or a listener
     * who signs Soloist out; the next use goes through the pairing again.
     */
    @Synchronized
    fun forgetPairing() {
        cancelPairing()
        stop(force = true)
        clearSession()
    }

    private fun clearSession() {
        controlDeadline = null
        signOutJob?.cancel()
        signOutJob = null
        writeState(EngineState())
        File(host.home, "data").deleteRecursively()
        File(host.home, "cache").deleteRecursively()
        File(host.home, SoloistArgs.CONTROL_SOCKET).delete()
        writtenOver = null
        holdsOurs = null
        missing.clear()
        knownAs.clear()
        synchronized(named) { named.clear() }
        // Written by the builds up to round 7.
        host.home.listFiles()?.filter { it.name.startsWith("s2-") && it.isFile }?.forEach { it.delete() }
        // It may name the account: it goes with the session.
        fullLog?.delete() ?: SoloistFullLog.deleteIn(host.home)
        _status.value = SoloistStatus()
    }

    companion object {
        internal fun accountDigest(identity: String): String =
            java.security.MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }

        private const val NAMED = 300

        const val PAIRING_TIMEOUT_MS = 10 * 60_000L

        /** How long an unconfirmed session may run to be reached, outside a pairing (14/12). */
        const val CONTROL_TIMEOUT_MS = 10 * 60_000L

        /** What is left at least, after the PC's sign-in, to reach Soloist within a pairing. */
        const val CONTROL_GRACE_MS = 2 * 60_000L

        /** The first wait before trying a lost control socket again, and the longest. */
        const val SOCKET_RETRY_FIRST_MS = 500L
        const val SOCKET_RETRY_MAX_MS = 30_000L

        /** How long the channel may stay down before a Soloist nobody is listening to starts over. */
        const val RECONNECT_RESTART_MS = 15_000L

        /** How long a Soloist that says it is signed out has to come back in, with a network, before it is believed. */
        const val SIGN_OUT_MS = 60_000L

        /** No music for this long is a gap worth a line. */
        private const val GAP_QUIET_MS = 800L
        private val GAP_STATES = setOf("playing", "paused", "buffering", "idle", "loading", "stopped", "ended")

        private const val SIGN_OUT_STEP_MS = 5_000L

        /** How long a Soloist that lost its session with the network has to find it again, once that is back. */
        private const val SIGN_IN_AGAIN_MS = 15_000L

        /** How many times the port file is read, or a lost socket tried, before waiting for the log again. */
        private const val PORT_TRIES = 5

        // In the companion: the status is made from the saved state while the
        // instance's own properties are still being initialised.
        private val STATE_JSON = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    }
}
