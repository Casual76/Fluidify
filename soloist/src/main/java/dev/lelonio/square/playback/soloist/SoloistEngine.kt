// SPDX-License-Identifier: GPL-3.0-or-later
// The life of Soloist as Square runs it (SoloistEngine.kt at 62633757: start,
// stop, the relaunch after an exit and the giving up, 82820389; signed in when
// the WebSocket says so, 73158056; the sign-in retry, 45a76710; the strays,
// 6de91320), written again around Fluidify's pieces: the build checked before
// every start, the key from the vault, the announcement only while pairing,
// one Connect name of its own, the account check, the diagnostics.
package dev.lelonio.square.playback.soloist

import java.io.File
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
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

    /** The phone's name, for Soloist's own Connect name. */
    fun deviceName(): String?
    val testBuild: Boolean

    /** The account the app (librespot) is signed in to, if known. */
    fun appUsername(): String?

    /** Links, certificates and dirs ([SoloistRuntime.install]). */
    fun prepareRuntime()

    /** The network's DNS servers, written to `r` ([SoloistRuntime.writeResolver]). */
    fun writeResolver()

    /** The quality for the network the phone is on, and whether Soloist normalises loudness. */
    fun quality(): SoloistQuality
    fun normalize(): Boolean
    fun freeBytes(): Long
    fun policy(): SoloistRemotePolicy
}

/** Soloist as the rest of the app sees it. */
data class SoloistStatus(
    val running: Boolean = false,
    val loggedIn: Boolean = false,
    val active: Boolean? = null,
    /** The account Soloist says it is in (its log), remembered across runs. */
    val account: String? = null,
    val accountMatch: AccountMatch = AccountMatch.UNKNOWN,
    val connectName: String? = null,
    val deviceId: String? = null,
    val pairing: Boolean = false,
    val announced: Boolean = false,
    val expiresInDays: Int? = null,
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
)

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
) {
    private val _status = MutableStateFlow(SoloistStatus(account = readState().account))
    val status: StateFlow<SoloistStatus> = _status.asStateFlow()

    private val _events = MutableSharedFlow<SoloistEvent>(extraBufferCapacity = 128, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Everything Soloist's WebSocket says, for the player (S4). */
    val events: SharedFlow<SoloistEvent> = _events.asSharedFlow()

    private val lock = Any()
    private var process: SoloistProcess? = null
    private var launching = false
    @Volatile
    private var channel: SoloistChannel? = null
    private var startedAt = 0L
    private var expiredSaid = false
    private var zeroConf: SoloistLogEvent.ZeroConf? = null
    private var pairingJob: Job? = null
    private var restartJob: Job? = null
    private var portJob: Job? = null
    private var key: String? = null
    private val crashes = SoloistCrashPolicy()
    private val signInRetry = SignInRetry(clock)
    private val recent = ArrayDeque<String>()

    // ------------------------------------------------------------ the choice

    /** Everything the choice of engine depends on, now. */
    fun facts(): SoloistFacts {
        val state = readState()
        val status = _status.value
        return SoloistFacts(
            wanted = host.wanted(),
            supported = host.supported(),
            suspended = host.policy().let { !it.allows(store.read().current?.sha256) },
            hasKey = hasKey(),
            hasBinary = store.read().current != null && store.binary.isFile,
            signedIn = status.loggedIn || state.paired,
            account = status.accountMatch,
            gaveUp = status.gaveUp,
            expired = status.expired,
            online = host.online(),
        )
    }

    /** Who plays now; see [SoloistFallback.decide]. */
    fun decision(): EngineDecision = SoloistFallback.decide(facts())

    /** Whether there is a key, read from the vault once and then kept (the vault is not read on every question). */
    @Volatile
    private var keyPresent: Boolean? = null

    private fun hasKey(): Boolean = key != null || (keyPresent ?: (runBlocking { keys.get() } != null).also { keyPresent = it })

    // ------------------------------------------------------------- lifecycle

    /** Starts Soloist if it should run and is not running. */
    fun start() {
        synchronized(lock) {
            if (launching || process?.isAlive() == true) return
            launching = true
        }
        background("soloist-launch") {
            try {
                launch()
            } catch (t: Throwable) {
                diagnostics.add(SoloistDiagnostics.Kind.ENGINE, "start failed: ${t.javaClass.simpleName}: ${t.message}")
            } finally {
                synchronized(lock) { launching = false }
            }
        }
    }

    /** Stops it, asked: no relaunch, no giving up. */
    fun stop() {
        val running: SoloistProcess?
        synchronized(lock) {
            running = process
            process = null
            restartJob?.cancel()
            portJob?.cancel()
        }
        channel?.close()
        channel = null
        running?.let {
            val gone = SoloistStop.stop(it)
            diagnostics.add(SoloistDiagnostics.Kind.PROCESS, if (gone) "stopped" else "did not stop")
        }
        val killed = strays(host.home)
        if (killed > 0) diagnostics.add(SoloistDiagnostics.Kind.PROCESS, "killed $killed left running")
        withdraw()
        host.closeAudio()
        _status.update { SoloistStatus(account = it.account, accountMatch = it.accountMatch, gaveUp = it.gaveUp, expired = it.expired, lastError = it.lastError, expiresInDays = it.expiresInDays) }
    }

    /** For what Soloist reads only when it starts (the quality, the normalisation). */
    fun restart() {
        stop()
        start()
    }

    /** Something changed that may let Soloist run again: a key, a new build, the choice made again. */
    fun retry() {
        crashes.reset()
        _status.update { it.copy(gaveUp = false, expired = false, lastError = null) }
        diagnostics.add(SoloistDiagnostics.Kind.ENGINE, "retry")
    }

    suspend fun setKey(value: String?) {
        keys.set(value)
        key = null
        keyPresent = null
        retry()
    }

    private fun launch() {
        val decision = decision()
        val pairing = _status.value.pairing
        if (!SoloistFallback.shouldRun(facts(), pairing)) {
            diagnostics.add(SoloistDiagnostics.Kind.ENGINE, "not started: ${decision.reason}")
            return
        }
        val killed = strays(host.home)
        if (killed > 0) diagnostics.add(SoloistDiagnostics.Kind.PROCESS, "killed $killed left running")
        host.prepareRuntime()
        val binary = store.verifiedBinary()
        if (binary == null) {
            diagnostics.add(SoloistDiagnostics.Kind.ENGINE, "not started: the binary is not the one recorded")
            return
        }
        val sha = store.read().current?.sha256
        if (!host.policy().allows(sha)) {
            diagnostics.add(SoloistDiagnostics.Kind.ENGINE, "not started: build $sha refused by Fluidify")
            return
        }
        val secret = runBlocking { keys.get() }
        if (secret == null) {
            diagnostics.add(SoloistDiagnostics.Kind.ENGINE, "not started: no key")
            return
        }
        key = secret
        host.writeResolver()
        val written = SoloistPrefs.write(host.home, host.quality(), host.normalize())
        val fifo = host.openAudio()
        val name = SoloistConnectName.of(host.deviceName(), host.testBuild)
        val spec = SoloistLaunchSpec(
            command = SoloistRuntime.command(host.nativeDir, host.home) +
                SoloistArgs.of(name, host.home, SoloistCache.sizeMb(host.freeBytes()), secret),
            environment = SoloistRuntime.environment(host.nativeDir, host.home, host.tmpDir, fifo),
            directory = host.home,
        )
        expiredSaid = false
        zeroConf = null
        val started = launcher.start(spec)
        synchronized(lock) {
            process = started
            startedAt = clock()
        }
        _status.update { it.copy(running = true, connectName = name, lastError = null) }
        diagnostics.add(
            SoloistDiagnostics.Kind.PROCESS,
            "started pid ${started.pid} (${host.quality()}, normalise ${host.normalize()}, prefs of $written accounts): ${spec.printable(secret)}",
        )
        watchPortFile()
        background("soloist-log") { follow(started) }
    }

    /** Reads what Soloist writes until it exits, then decides what comes next. */
    private fun follow(running: SoloistProcess) {
        runCatching {
            running.output.bufferedReader().forEachLine { line -> onLine(line) }
        }
        val code = runCatching { running.waitFor() }.getOrNull()
        val asked: Boolean
        val ranFor: Long
        synchronized(lock) {
            asked = process !== running
            ranFor = clock() - startedAt
            if (!asked) process = null
        }
        channel?.takeIf { !asked }?.close()
        if (!asked) channel = null
        diagnostics.add(SoloistDiagnostics.Kind.PROCESS, "exited $code after ${ranFor / 1000} s${if (asked) " (asked)" else ""}")
        if (asked) return
        withdraw()
        host.closeAudio()
        val said = synchronized(recent) { recent.lastOrNull { "error" in it.lowercase() } ?: recent.lastOrNull() }
        _status.update { it.copy(running = false, loggedIn = false, active = null, lastError = said?.let(SoloistLog::message)) }
        if (!host.wanted()) return
        when (val action = crashes.onExit(code, ranFor, expiredSaid)) {
            is ExitAction.Restart -> {
                diagnostics.add(SoloistDiagnostics.Kind.ENGINE, "starting again in ${action.afterMs} ms")
                restartJob = scope.launch {
                    delay(action.afterMs)
                    start()
                }
            }
            is ExitAction.GiveUp -> {
                _status.update { it.copy(gaveUp = true, expired = action.expired) }
                diagnostics.add(
                    SoloistDiagnostics.Kind.FALLBACK,
                    if (action.expired) "build expired: librespot plays until a new one" else "gave up: two exits soon after starting",
                )
            }
        }
    }

    private fun onLine(raw: String) {
        val line = SoloistKeys.redact(SoloistLog.clean(raw), key)
        synchronized(recent) {
            recent.addLast(line)
            while (recent.size > 30) recent.removeFirst()
        }
        for (event in SoloistLog.read(raw)) onLogEvent(event, line)
    }

    private fun onLogEvent(event: SoloistLogEvent, line: String) {
        when (event) {
            is SoloistLogEvent.WebSocket -> connect(event.port)
            is SoloistLogEvent.ZeroConf -> {
                zeroConf = event
                if (_status.value.pairing) announce()
            }
            is SoloistLogEvent.Expires -> {
                store.recordExpiry(event.days)
                if (event.days <= 0) expiredSaid = true
                _status.update { it.copy(expiresInDays = event.days) }
            }
            is SoloistLogEvent.LoggedIn -> onAccount(event.username)
            is SoloistLogEvent.DeviceId -> _status.update { it.copy(deviceId = event.id) }
            is SoloistLogEvent.Codec -> _status.update { it.copy(codec = event.name) }
            is SoloistLogEvent.Bitrate -> _status.update { it.copy(bitrateKbps = event.kbps) }
            is SoloistLogEvent.NetworkError -> onNetworkError()
            is SoloistLogEvent.Speech -> _status.update { it.copy(speechNext = event.speech) }
            SoloistLogEvent.Automix -> _status.update { it.copy(automix = true) }
            is SoloistLogEvent.OwnCrossfade -> _status.update { it.copy(ownCrossfade = event.on) }
            is SoloistLogEvent.Seccomp -> diagnostics.add(SoloistDiagnostics.Kind.LOG, "sandbox refused system call ${event.syscall}")
            is SoloistLogEvent.Pcm -> diagnostics.add(
                SoloistDiagnostics.Kind.AUDIO,
                "stream format ${event.format}, ${event.rate} Hz, ${event.channels} ch${if (event.supported) "" else " (not supported)"}",
            )
            is SoloistLogEvent.LaunchError -> diagnostics.add(SoloistDiagnostics.Kind.PROCESS, "launcher: ${event.message}")
            is SoloistLogEvent.Problem -> diagnostics.add(SoloistDiagnostics.Kind.LOG, line)
        }
    }

    private fun onAccount(username: String) {
        val match = SoloistAccountCheck.match(username, host.appUsername())
        writeState(readState().copy(account = username, paired = true))
        _status.update { it.copy(account = username, accountMatch = match) }
        diagnostics.add(SoloistDiagnostics.Kind.ENGINE, "signed in; account ${match.name.lowercase()} as the app's")
    }

    /** From S5: Soloist's device seen, or not, in the app account's Connect devices. */
    fun onAppDevices(seen: Boolean) {
        val match = SoloistAccountCheck.match(_status.value.account, host.appUsername(), seen)
        _status.update { it.copy(accountMatch = match) }
    }

    private fun onNetworkError() {
        if (_status.value.loggedIn) return
        val wait = signInRetry.onNetworkError() ?: return
        diagnostics.add(SoloistDiagnostics.Kind.ENGINE, "sign-in failed on the network: starting again in ${wait / 1000} s")
        restartJob = scope.launch {
            delay(wait)
            if (!_status.value.loggedIn && process?.isAlive() == true && host.wanted()) {
                signInRetry.onRestarted()
                restart()
            }
        }
    }

    // ------------------------------------------------------------ WebSocket

    /** Soloist writes its port to `data/ws.port`, steadier than its log: read a few times after a start. */
    private fun watchPortFile() {
        portJob?.cancel()
        portJob = scope.launch {
            for (wait in longArrayOf(500, 1_000, 2_000, 4_000, 8_000)) {
                delay(wait)
                if (channel != null || process?.isAlive() != true) return@launch
                SoloistArgs.readPort(host.home)?.let { connect(it) }
            }
        }
    }

    @Synchronized
    private fun connect(port: Int) {
        if (channel != null) return
        channel = connector.connect(
            port,
            onText = ::onSocketText,
            onClosed = { error ->
                channel = null
                if (error != null) diagnostics.add(SoloistDiagnostics.Kind.SOCKET, "closed: ${error.javaClass.simpleName}")
            },
        )
        diagnostics.add(SoloistDiagnostics.Kind.SOCKET, "connected on $port")
    }

    private fun onSocketText(text: String) {
        val event = SoloistMessages.parse(text) ?: return
        when (event) {
            is SoloistEvent.AuthState -> onAuth(event.loggedIn, event.active)
            is SoloistEvent.PlaybackState -> {
                _status.update { it.copy(active = event.active ?: it.active, volume = event.volume ?: it.volume) }
                if (!_status.value.loggedIn) onAuth(true, event.active)
            }
            is SoloistEvent.DeviceChanged -> _status.update { it.copy(active = event.active ?: it.active) }
            is SoloistEvent.VolumeChanged -> _status.update { it.copy(volume = event.volume) }
            is SoloistEvent.Error -> diagnostics.add(SoloistDiagnostics.Kind.SOCKET, "Soloist says: ${event.message}")
            else -> Unit
        }
        _events.tryEmit(event)
    }

    /**
     * Signed in, as the WebSocket says: from the Spotify app (the guide's last
     * step) it says so long before its log names the account, which it does
     * at its next start (Square, 73158056).
     */
    private fun onAuth(loggedIn: Boolean, active: Boolean?) {
        val was = _status.value.loggedIn
        _status.update { it.copy(loggedIn = loggedIn, active = active ?: it.active) }
        if (loggedIn && !was) {
            signInRetry.onSignedIn()
            val state = readState()
            if (!state.paired) writeState(state.copy(paired = true))
            if (_status.value.pairing) finishPairing()
        }
    }

    /** Sends [message] (from [SoloistMessages]); false without a connection. */
    fun send(message: String): Boolean = channel?.send(message) ?: false

    // ------------------------------------------------------------- pairing

    /**
     * The guide's third step: Soloist is announced on the network (only now)
     * until the Spotify app on another device signs it in, or [timeoutMs].
     */
    fun startPairing(timeoutMs: Long = PAIRING_TIMEOUT_MS) {
        _status.update { it.copy(pairing = true) }
        diagnostics.add(SoloistDiagnostics.Kind.PAIRING, "pairing as ${SoloistConnectName.of(host.deviceName(), host.testBuild)}")
        pairingJob?.cancel()
        pairingJob = scope.launch {
            delay(timeoutMs)
            if (_status.value.pairing) {
                diagnostics.add(SoloistDiagnostics.Kind.PAIRING, "pairing timed out")
                stopPairing()
            }
        }
        if (zeroConf != null && process?.isAlive() == true) announce() else start()
    }

    fun stopPairing() {
        pairingJob?.cancel()
        withdraw()
        _status.update { it.copy(pairing = false) }
    }

    private fun finishPairing() {
        diagnostics.add(SoloistDiagnostics.Kind.PAIRING, "signed in: announcement withdrawn")
        stopPairing()
    }

    private fun announce() {
        val service = zeroConf ?: return
        val name = SoloistConnectName.of(host.deviceName(), host.testBuild)
        announcer.announce(name, service.port, service.path)
        _status.update { it.copy(announced = true) }
        diagnostics.add(SoloistDiagnostics.Kind.PAIRING, "announced on port ${service.port}")
    }

    private fun withdraw() {
        if (!_status.value.announced) return
        announcer.withdraw()
        _status.update { it.copy(announced = false) }
    }

    // ---------------------------------------------------------------- state

    @kotlinx.serialization.Serializable
    internal data class EngineState(val paired: Boolean = false, val account: String? = null)

    private val stateFile get() = File(host.home, "engine.json")

    private fun readState(): EngineState =
        runCatching { STATE_JSON.decodeFromString(EngineState.serializer(), stateFile.readText()) }.getOrDefault(EngineState())

    private fun writeState(state: EngineState) {
        runCatching {
            host.home.mkdirs()
            stateFile.writeText(STATE_JSON.encodeToString(EngineState.serializer(), state))
        }
    }

    /** Forgets the pairing (the listener signs Soloist out, or another account is wanted). */
    fun forgetPairing() {
        stop()
        writeState(EngineState())
        File(host.home, "data").deleteRecursively()
        _status.value = SoloistStatus()
        diagnostics.add(SoloistDiagnostics.Kind.PAIRING, "pairing forgotten")
    }

    companion object {
        const val PAIRING_TIMEOUT_MS = 10 * 60_000L

        // In the companion: the status is made from the saved state while the
        // instance's own properties are still being initialised.
        private val STATE_JSON = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    }
}
