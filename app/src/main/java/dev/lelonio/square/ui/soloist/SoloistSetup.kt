// SPDX-License-Identifier: GPL-3.0-or-later
// The guide's and the Soloist page's actions (S6). Square's guide (1e8b5716,
// 8e847e28) gives the steps; PR #277 the exact device name and «could not
// start»; the account check is the lesson of #261.
package dev.lelonio.square.ui.soloist

import android.content.Context
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.playback.SoloistFront
import dev.lelonio.square.playback.soloist.Soloist
import dev.lelonio.square.playback.soloist.SoloistFallback
import dev.lelonio.square.playback.soloist.SoloistGuide
import dev.lelonio.square.playback.soloist.SoloistGuideFacts
import dev.lelonio.square.playback.soloist.SoloistPage
import dev.lelonio.square.playback.soloist.SoloistPageState
import dev.lelonio.square.playback.soloist.SoloistRenewalWorker
import dev.lelonio.square.playback.soloist.SoloistRuntime
import dev.lelonio.square.playback.soloist.SoloistShareableLog
import dev.lelonio.square.playback.soloist.SoloistSwitch
import dev.lelonio.square.playback.soloist.phoneName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.drop

/**
 * What the guide does and remembers, for the whole process: a download or a
 * pairing it started goes on (and is still told) when the sheet is closed and
 * opened again. Nothing here runs on the main thread, and nothing touches
 * Soloist for someone who never opens the guide or the page ([Soloist] is
 * made at the first action).
 */
object SoloistSetup {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    enum class KeySave { SAVING, SAVED, INVALID, REFUSED, FAILED }

    /** What the guide's own actions add to the engine's facts. */
    data class Progress(
        val downloading: Boolean = false,
        val downloadFailed: Boolean = false,
        /** How much of it has arrived, 0 to 1; null until that is known (G3-24). */
        val downloaded: Float? = null,
        /** When the guide last asked for a pairing (0: never in this process). */
        val pairingAskedAt: Long = 0,
        val pairingTimedOut: Boolean = false,
        val notStarting: Boolean = false,
        val keySave: KeySave? = null,
    )

    private val _progress = MutableStateFlow(Progress())
    val progress: StateFlow<Progress> = _progress.asStateFlow()

    /** Asks for the guide (the Lab's switch turned on, the Soloist page, the renewal). */
    private val _guide = MutableStateFlow(false)
    val guideRequested: StateFlow<Boolean> = _guide.asStateFlow()

    fun openGuide() {
        _guide.value = true
    }

    fun closeGuide() {
        _guide.value = false
    }

    /** Asks for the Soloist page (the renewal notification's tap): taken by the settings. */
    private val _page = MutableStateFlow(false)
    val pageRequested: StateFlow<Boolean> = _page.asStateFlow()

    fun requestPage() {
        _page.value = true
    }

    fun pageTaken() {
        _page.value = false
    }

    private var watch: Job? = null

    /**
     * Follows the engine once: a pairing that ends with nobody signed in is said. One the PC
     * signed in is not «timed out», whatever ended it (the service gone, the ten minutes without
     * Fluidify reaching Soloist, a «Retry» after): its session is kept (review of 14/12).
     */
    private fun watch(soloist: Soloist) {
        if (watch != null) return
        watch = scope.launch {
            var wasPairing = soloist.engine.status.value.pairing
            soloist.engine.status.collect { status ->
                if (wasPairing && !status.pairing && !status.loggedIn && !cancelled && !soloist.engine.pairingKept()) {
                    _progress.update { it.copy(pairingTimedOut = true) }
                }
                if (status.running || status.loggedIn) _progress.update { it.copy(notStarting = false) }
                wasPairing = status.pairing
            }
        }
    }

    @Volatile
    private var cancelled = false

    /** The key, from the field to the vault; the field is emptied by the caller at once. */
    fun saveKey(context: Context, typed: String) {
        val accounts = (context.applicationContext as SquareApplication).accountLocalData
        val access = accounts.captureOnline()
        if (access == null) {
            _progress.update { it.copy(keySave = KeySave.REFUSED) }
            return
        }
        val soloist = Soloist.get(context)
        _progress.update { it.copy(keySave = KeySave.SAVING) }
        scope.launch {
            // Null for an empty field; an exception for what cannot be a key (spaces, a dash first).
            val clean = runCatching { dev.lelonio.square.playback.soloist.SoloistKeys.normalize(typed) }.getOrNull()
            if (clean == null) {
                _progress.update { it.copy(keySave = KeySave.INVALID) }
                return@launch
            }
            val result = runCatching { soloist.engine.setKey(clean) { accounts.isOnlineCurrent(access) } }
                .fold({ if (it) KeySave.SAVED else KeySave.REFUSED }, { KeySave.FAILED })
            _progress.update { it.copy(keySave = result) }
        }
    }

    /**
     * Fetches the build now, through the same checks as the renewal (only
     * Spotify's CDN, size, ELF, SHA-256 recorded). Nothing while Soloist is
     * not switched on, or is switched off from afar.
     */
    fun download(context: Context) {
        val app = context.applicationContext
        val soloist = Soloist.get(app)
        if (_progress.value.downloading) return
        _progress.update { it.copy(downloading = true, downloadFailed = false, downloaded = null) }
        scope.launch {
            // From the next value on: the one there is belongs to the download before.
            val follow = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                soloist.downloaded.drop(1).collect { share -> _progress.update { it.copy(downloaded = share) } }
            }
            runCatching {
                soloist.updater.accept()
                soloist.updater.run(SoloistSwitch.current.wanted, SoloistRuntime.isSupported(app))
            }
            follow.cancelAndJoin()
            val ok = soloist.store.read().current != null && soloist.store.verifiedBinary() != null
            if (ok) soloist.engine.retry()
            _progress.update { it.copy(downloading = false, downloadFailed = !ok, downloaded = null) }
        }
    }

    /** The guide's third step: Soloist announced on the Wi-Fi until the Spotify app picks it. */
    fun pair(context: Context) = pair(context, forgetFirst = false)

    /**
     * «Forget and connect again»: the session forgotten, then a new pairing, one after the other
     * on one coroutine. Two of them (forget, pair) could run the other way round, and the forgetting
     * then took the new pairing away (review of 14/12).
     */
    fun forgetAndPair(context: Context) = pair(context, forgetFirst = true)

    private fun pair(context: Context, forgetFirst: Boolean) {
        val soloist = Soloist.get(context)
        watch(soloist)
        cancelled = false
        val at = System.currentTimeMillis()
        _progress.update {
            (if (forgetFirst) Progress() else it).copy(pairingAskedAt = at, pairingTimedOut = false, notStarting = false)
        }
        scope.launch {
            if (forgetFirst) soloist.engine.forgetPairing()
            soloist.engine.retry()
            soloist.engine.startPairing()
            delay(SoloistGuide.START_GRACE_MS)
            val status = soloist.engine.status.value
            if (_progress.value.pairingAskedAt == at && !status.running && !status.loggedIn && !cancelled) {
                _progress.update { it.copy(notStarting = true) }
            }
        }
    }

    fun cancelPairing(context: Context) {
        val soloist = Soloist.get(context)
        cancelled = true
        _progress.update { it.copy(pairingAskedAt = 0, pairingTimedOut = false) }
        scope.launch { soloist.engine.stopPairing() }
    }

    /** «Retry»: Soloist's crashes forgotten and started again if it may run. */
    fun retry(context: Context) {
        val soloist = Soloist.get(context)
        _progress.update { it.copy(notStarting = false, pairingTimedOut = false) }
        scope.launch {
            soloist.engine.retry()
            soloist.engine.start()
        }
    }

    /** «Forget the pairing» (another account, or signing Soloist out): the next use pairs again. */
    fun forget(context: Context) {
        val soloist = Soloist.get(context)
        _progress.value = Progress()
        scope.launch { soloist.engine.forgetPairing() }
    }

    /** «Update now» from the page: the renewal, as if the notification had been answered yes. */
    fun updateNow(context: Context) {
        SoloistRenewalWorker.runNow(context.applicationContext, accept = true)
    }

    /** The guide's facts, read off the main thread (the first read of the key goes to the vault). */
    fun guideFacts(context: Context): SoloistGuideFacts {
        val soloist = Soloist.get(context)
        val engine = soloist.engine
        val facts = engine.facts()
        val status = engine.status.value
        val progress = _progress.value
        return SoloistGuideFacts(
            hasKey = facts.hasKey,
            hasBinary = facts.hasBinary,
            downloading = progress.downloading,
            downloadFailed = progress.downloadFailed,
            pairing = status.pairing,
            signedIn = engine.savedPairingConfirmed(),
            paired = facts.signedIn,
            unreachable = facts.unreachable,
            account = status.accountMatch,
            gaveUp = status.gaveUp,
            expired = status.expired,
            notRunningAfterStart = progress.notStarting,
            pairingTimedOut = progress.pairingTimedOut,
        )
    }

    /** The Soloist page, read off the main thread. */
    fun page(context: Context): SoloistPageState {
        val soloist = Soloist.get(context)
        val engine = soloist.engine
        val facts = engine.facts()
        val status = engine.status.value
        return SoloistPage.state(
            status = status,
            decision = SoloistFallback.decide(facts),
            localReason = SoloistFront.localReason,
            front = SoloistFront.active.value,
            build = soloist.store.read().current,
            now = System.currentTimeMillis(),
            audio = soloist.audioBridge.state.value,
            normalize = soloist.settings.normalize,
            signedInOnce = facts.signedIn,
            savedPairingConfirmed = !status.running && facts.signedIn && engine.savedPairingConfirmed(),
        )
    }

    /** The log as it may leave the phone (the page's «Copy»). */
    fun shareableLog(context: Context): String {
        val soloist = Soloist.get(context)
        return SoloistShareableLog.dump(
            soloist.diagnostics.entries(),
            soloist.engine.status.value.account,
            names = privateNames(context),
        )
    }

    /**
     * Soloist's section of «Report a problem» (engine R25, F8.94), asked for
     * only when the listener sends the report, off the main thread. It never
     * makes Soloist: in a process where nothing used it there is no log yet,
     * and the section says so.
     */
    fun reportSection(context: Context): String {
        val soloist = Soloist.existing()
        return SoloistShareableLog.report(
            choice = SoloistSwitch.current,
            made = soloist != null,
            buildSha = soloist?.let { runCatching { it.store.read().current?.sha256 }.getOrNull() },
            entries = soloist?.diagnostics?.entries().orEmpty(),
            account = soloist?.let { runCatching { it.engine.status.value.account }.getOrNull() },
            names = privateNames(context),
        )
    }

    /** The phone's name when the listener gave it one (Soloist announces it when it pairs); the model is not private. */
    private fun privateNames(context: Context): List<String> =
        listOfNotNull(phoneName(context).takeIf { !it.equals(android.os.Build.MODEL, ignoreCase = true) })
}
