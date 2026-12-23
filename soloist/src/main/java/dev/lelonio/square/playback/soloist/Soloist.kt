// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import androidx.core.content.ContextCompat
import dev.lelonio.square.playback.ConnectName
import dev.lelonio.square.data.SpotifyNetworkPolicy
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The listener's Soloist choices, kept on the phone.
 *
 * The experimental switch is not here: it is the engine's Lab (FluidLab,
 * F8.92), which the app declares and passes on through [SoloistSwitch].
 */
class SoloistSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("soloist", Context.MODE_PRIVATE)
    private val _downloads = MutableStateFlow(SoloistDownloads.from(prefs.getString(DOWNLOADS, null)))
    val downloads = _downloads.asStateFlow()

    fun setDownloads(choice: SoloistDownloads) {
        prefs.edit().putString(DOWNLOADS, choice.key).apply()
        _downloads.value = choice
    }

    var quality: QualitySettings
        get() = QualitySettings(wifi = choice(WIFI), mobile = choice(MOBILE))
        set(value) = prefs.edit().putString(WIFI, encode(value.wifi)).putString(MOBILE, encode(value.mobile)).apply()

    /**
     * Soloist follows Fluidify's always-on loudness normalisation, including
     * when the settings screen starts the engine before the playback link.
     */
    val normalize: Boolean get() = true

    private fun choice(key: String): QualityChoice =
        prefs.getString(key, null)?.toIntOrNull()?.let(SoloistQuality::ofLevel)?.let { QualityChoice.Fixed(it) } ?: QualityChoice.Automatic

    private fun encode(choice: QualityChoice): String = when (choice) {
        QualityChoice.Automatic -> "auto"
        is QualityChoice.Fixed -> choice.quality.level.toString()
    }

    private companion object {
        const val WIFI = "quality.wifi"
        const val MOBILE = "quality.mobile"
        const val DOWNLOADS = "playback.downloads"
    }
}

/** Android 8 exposes roaming on NetworkInfo, not the capabilities of a network. */
@Suppress("DEPRECATION")
private fun roaming(cm: ConnectivityManager?, caps: NetworkCapabilities?): Boolean =
    if (Build.VERSION.SDK_INT >= 28) caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING) != true
    else cm?.activeNetworkInfo?.isRoaming != false

/** Snapshot on a background thread. A missing network is never permission to stream a download. */
fun downloadNetworkOf(context: Context): DownloadNetwork = runCatching {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    cm?.getNetworkCapabilities(cm.activeNetwork)?.let { caps ->
        DownloadNetwork(
            validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
            wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
            metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
            roaming = roaming(cm, caps),
        )
    }
}.getOrNull() ?: DownloadNetwork()

/** The engine's view of Android: files, network, the phone's name. */
class AndroidSoloistHost(
    private val context: Context,
    private val settings: SoloistSettings,
    private val policySource: () -> SoloistRemotePolicy,
    private val username: () -> String?,
    private val audio: SoloistAudioPort?,
    /** The renewal, now: the build has expired, or none usable is left. */
    private val renewNow: () -> Unit = {},
    private val readBrake: () -> Unit = {},
    private val brakeAdmission: (() -> Unit) -> Unit = { it() },
) : SoloistHost {
    override val home: File = SoloistRuntime.home(context)
    override val nativeDir: File = SoloistRuntime.nativeDir(context)
    override val tmpDir: File = context.cacheDir
    override val testBuild: Boolean = ConnectName.isTestBuild(context.packageName)
    override val fullLog: Boolean = SoloistFullLog.allowed(
        (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0,
        context.packageName,
    )

    override fun openAudio(): File? = audio?.open()
    override fun closeAudio() {
        audio?.close()
    }

    override fun supported() = SoloistRuntime.isSupported(context)
    override fun wanted() = SoloistSwitch.current.wanted
    override fun networkAllowed() = runCatching { SpotifyNetworkPolicy.checkAllowed() }.isSuccess
    override fun online() = networkAllowed() && network()?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

    // SoloistConnectName resolves the commercial name from this hardware model.
    override fun deviceName(): String = Build.MODEL

    // The name the listener chose, as SoloistSetup's privateNames: kept out of what leaves the phone.
    override fun phoneName(): String? = dev.lelonio.square.playback.soloist.phoneName(context).takeIf { !it.equals(Build.MODEL, ignoreCase = true) }

    override fun appUsername(): String? = username()
    override fun prepareRuntime() {
        SoloistRuntime.install(context)
    }

    override fun writeResolver() = SoloistRuntime.writeResolver(context, home)

    override fun quality(): SoloistQuality = SoloistQualityPolicy.effective(settings.quality, qualityNetwork())
    override fun normalize() = settings.normalize
    override fun freeBytes(): Long = runCatching { StatFs(home.apply { mkdirs() }.path).availableBytes }.getOrDefault(0L)
    override fun policy() = policySource()
    override fun elapsedRealtime() = android.os.SystemClock.elapsedRealtime()
    override fun refreshBrake() = readBrake()
    override fun admitWithBrake(block: () -> Unit) = brakeAdmission(block)
    override fun onExpired() = renewNow()
    override fun onBinaryUnusable() = renewNow()

    /** The network as the quality sees it (metered, roaming, data saver). */
    override fun qualityNetwork(): QualityNetwork {
        val caps = network()
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val metered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) != true
        return QualityNetwork(
            metered = metered,
            roaming = roaming(connectivity, caps),
            dataSaver = connectivity?.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED,
        )
    }

    private fun network(): NetworkCapabilities? = runCatching {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        connectivity?.getNetworkCapabilities(connectivity.activeNetwork)
    }.getOrNull()
}

/** The phone's name as the user set it (Settings → About phone), else its model. */
fun phoneName(context: Context): String =
    runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()
        ?.takeIf { it.isNotBlank() } ?: Build.MODEL

/** Where the audio bridge plugs in (S3): it makes the FIFO Soloist writes to, and reads it. */
interface SoloistAudioPort {
    fun open(): File?
    fun close()
}

/**
 * Soloist's pieces for the whole process: one engine, one updater, one
 * diagnostics record. The playback service (S4) asks it which engine plays
 * and drives it; until then nothing starts Soloist.
 */
class Soloist private constructor(context: Context) {
    private val app = context.applicationContext
    val settings = SoloistSettings(app)
    private val keys: SoloistKeyStore = VaultSoloistKeyStore(app)
    val store = SoloistBuildStore(SoloistRuntime.home(app))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val requests = SoloistNetwork()
    private val policyLock = Any()
    private val policyFile = SoloistPolicyFile(SoloistRuntime.home(app))
    private val brake = SoloistBrake(android.os.SystemClock::elapsedRealtime, ::readPolicy)

    /**
     * The remote brake, from the app's update manifest (S4 sets it each time
     * the manifest is read). Kept on disk, so the daily renewal and a fresh
     * process apply the last one read; a change is applied at once (a
     * Soloist suspended or running a blocked build is stopped).
     */
    @Volatile
    private var loadedPolicy: SoloistRemotePolicy? = null

    /** Read from disk at the first question, not when this is made (it may be made on the main thread). */
    val policy: SoloistRemotePolicy
        get() = loadedPolicy ?: synchronized(policyLock) {
            loadedPolicy ?: policyFile.read().also { loadedPolicy = it }
        }

    fun refreshPolicy(force: Boolean = false) {
        awaitPolicy(force)
        engine.reevaluate()
    }

    private fun awaitPolicy(force: Boolean = false) {
        if (!requests.allowed(forPolicy = true) || manifestUrl == null) return
        brake.refresh(force)
    }

    private fun readPolicy() {
        val lease = runCatching { requests.capture(forPolicy = true) }.getOrNull() ?: return
        val url = manifestUrl ?: return
        val manifest = SoloistManifest.fetch(url, lease) ?: return
        val candidate = SoloistRemotePolicy.parseOrNull(manifest, app.packageName) ?: return
        synchronized(policyLock) {
            if (runCatching { lease.check() }.isFailure || candidate == policy) return
            loadedPolicy = candidate
            runCatching { policyFile.write(candidate) }
        }
    }


    private fun observeNetwork() {
        SpotifyNetworkPolicy.observe { offline ->
            networkController.onNetworkChanged(offline)
        }
    }

    /**
     * The brake as it applies now: [policy] (from the manifest's `soloist`
     * object, with its blocked builds), suspended as well while the Lab's
     * remote off switch (`experiment.soloist.off`) is on.
     */
    fun effectivePolicy(): SoloistRemotePolicy = policy.withRemoteOff(SoloistSwitch.current.remoteOff)

    /**
     * The Lab changed (the listener's switch, or the developer's remote one):
     * the daily renewal runs only while Soloist is wanted and not switched off,
     * a Soloist that should no longer run is stopped, and one switched on
     * again gets a fresh start (its crashes forgotten). Off the main thread.
     */
    fun onSwitch(choice: SoloistChoice) {
        if (choice.wanted && !choice.remoteOff && !SpotifyNetworkPolicy.manual.value) {
            // No renewal on a phone or build that cannot run Soloist anyway.
            if (SoloistRuntime.isSupported(app)) SoloistRenewalWorker.schedule(app)
            engine.retry()
        } else {
            engine.killForNetworkStop()
            requests.cancel()
            SoloistRenewalWorker.cancel(app)
        }
        engine.reevaluate()
    }

    /**
     * The exact name the phone has in the Spotify app while it pairs: the
     * guide shows it word for word (Square PR #277), so the right one is
     * chosen among the devices (#261).
     */
    fun connectName(): String =
        SoloistConnectName.of(Build.MODEL, ConnectName.isTestBuild(app.packageName))

    /**
     * Soloist's audio: libsqpulse's FIFO to an output of its own, untouched
     * (S3). Its music clock gives the player the position on the music.
     */
    val audioBridge: SoloistAudio by lazy {
        SoloistAudio(app).also { bridge ->
            bridge.onProblem = { diagnostics.add(SoloistDiagnostics.Event.AUDIO_ERROR) }
            bridge.accountConfirmed = { engine.mayBeHeard() }
            engine.quietMs = { bridge.quietMs }
        }
    }

    /** Soloist's volume and Android's media volume kept as one while Soloist runs. */
    val volumeBridge: SoloistVolumeBridge by lazy { SoloistVolumeBridge(app, engine, audioBridge) }

    /** The audio port the engine opens at each start; replaceable for a probe. */
    @Volatile
    var audio: SoloistAudioPort? = object : SoloistAudioPort {
        override fun open(): File? = audioBridge.open()?.also { volumeBridge.start() }
        override fun close() {
            volumeBridge.stop()
            audioBridge.close()
        }
    }

    val diagnostics = SoloistDiagnostics()

    private val engineLazy = lazy {
        SoloistEngine(
            host = AndroidSoloistHost(
                app, settings, { effectivePolicy() }, { verifiedUsername.takeIf { pendingCleanups.value == 0 } },
                object : SoloistAudioPort {
                    override fun open(): File? = audio?.open()
                    override fun close() {
                        audio?.close()
                    }
                },
                renewNow = { SoloistRenewalWorker.runNow(app, accept = false) },
                readBrake = { awaitPolicy() },
                brakeAdmission = brake::admit,
            ),
            keys = keys,
            store = store,
            launcher = ProcessLauncher,
            connector = PrivateSocketConnector(SoloistRuntime.home(app)),
            announcer = NsdAnnouncer(app) { event, detail -> diagnostics.add(event, detail) },
            strays = { SoloistStrays().killAll(it) },
            cleanOnStart = { cleanStraysOnStartup(app) },
            diagnostics = diagnostics,
            scope = scope,
        )
    }

    val engine: SoloistEngine get() = engineLazy.value

    private val _downloaded = MutableStateFlow<Float?>(null)

    /** How much of the build under way has arrived, 0 to 1; null while the CDN has not said how long it is. The last
     * value stays after the end: whoever shows it listens for as long as its own download lasts. */
    val downloaded = _downloaded.asStateFlow()

    val updater: SoloistUpdater by lazy {
        SoloistUpdater(
            home = SoloistRuntime.home(app),
            store = store,
            downloader = SoloistDownloader(store, File(app.cacheDir, "soloist-download"), policy = { effectivePolicy() },
                progress = { _downloaded.value = it }, network = requests),
            asker = NotificationAsker(app),
            diagnostics = diagnostics,
            onInstalled = { engine.onBuildInstalled() },
            policy = { effectivePolicy() },
            allowed = { requests.allowed() },
        )
    }

    private val networkController = SoloistNetworkController(
        scope = scope,
        isOffline = { SpotifyNetworkPolicy.manual.value },
        isWanted = { SoloistSwitch.current.wanted && !SoloistSwitch.current.remoteOff },
        revokeRequests = { requests.revoke() },
        cancelNetworkCalls = { upTo -> if (upTo != null) requests.cancelCalls(upTo) else requests.cancelCalls() },
        revokeEngine = { if (engineLazy.isInitialized()) engineLazy.value.revokeForNetworkStop() else null },
        finishEngineStop = { revoked ->
            if (engineLazy.isInitialized()) {
                val e = engineLazy.value
                if (revoked != null) e.finishNetworkStop(revoked)
                e.reevaluate()
            }
        },
        cancelRenewal = { SoloistRenewalWorker.cancel(app) },
        scheduleRenewal = {
            if (SoloistRuntime.isSupported(app) && !SpotifyNetworkPolicy.manual.value) {
                SoloistRenewalWorker.schedule(app)
            }
        },
    )

    init {
        if (SoloistRuntime.isSupported(app)) {
            observeNetwork()
            ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (intent.action == Intent.ACTION_TIME_CHANGED) scope.launch { engine.onClockChanged() }
                }
            }, IntentFilter(Intent.ACTION_TIME_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        }
    }

    companion object {
        @Volatile private var manifestUrl: String? = null

        /** Set by Application before the service, guide or renewal can ask to start. */
        fun configurePolicySource(url: String) {
            manifestUrl = url
        }

        @Volatile
        private var instance: Soloist? = null

        fun get(context: Context): Soloist = instance ?: synchronized(this) {
            instance ?: Soloist(context).also { instance = it }
        }

        /** Soloist if something in this process has already made it, else null: reading never makes it. */
        fun existing(): Soloist? = instance

        private val startupCleanupLock = Any()
        private var startupCleaned = false

        /** Also called before a launch, so app startup cleanup cannot kill its new child. */
        fun cleanStraysOnStartup(context: Context) {
            synchronized(startupCleanupLock) {
                if (startupCleaned) return
                val home = SoloistRuntime.home(context)
                if (home.isDirectory) SoloistStrays().killAll(home)
                startupCleaned = true
            }
        }

        @Volatile private var verifiedUsername: String? = null
        private val pendingCleanups = kotlinx.coroutines.flow.MutableStateFlow(0)
        private val ready = kotlinx.coroutines.flow.MutableStateFlow(false)
        val accountReady: kotlinx.coroutines.flow.StateFlow<Boolean> get() = ready
        private val accountCleanup = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val cleanupMutex = kotlinx.coroutines.sync.Mutex()

        /** Synchronous admission change, followed by ordered key and session cleanup off the UI. */
        @Synchronized
        fun publishAccount(context: Context, username: String?, revoke: Boolean, initial: Boolean, initialOwner: String?) {
            val reconcile = initial && (VaultSoloistKeyStore.hasSavedRecord(context) ||
                File(SoloistRuntime.home(context), "engine.json").isFile)
            if (revoke || reconcile) pendingCleanups.value++
            verifiedUsername = username
            ready.value = username != null && pendingCleanups.value == 0
            if (!revoke && !reconcile) return
            val soloist = instance ?: get(context)
            accountCleanup.launch {
                cleanupMutex.lock()
                try {
                    if (revoke) {
                        soloist.engine.onAppAccountChanged()
                        soloist.engine.clearKey()
                    } else {
                        soloist.engine.reconcileAccount(initialOwner)
                    }
                } finally {
                    cleanupMutex.unlock()
                    synchronized(Companion) {
                        pendingCleanups.value--
                        ready.value = verifiedUsername != null && pendingCleanups.value == 0
                    }
                }
            }
        }

        suspend fun awaitAccountCleanup() {
            pendingCleanups.first { it == 0 }
        }

    }
}

/**
 * Handles [SpotifyNetworkPolicy] transitions without blocking or throwing on the caller's thread.
 * Logical revocation of network leases and engine generation is lock-free on the caller's thread;
 * call cancellation, process teardown, `/proc` stray scans and WorkManager updates are serialized
 * on [ioDispatcher].
 */
internal class SoloistNetworkController(
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val isOffline: () -> Boolean,
    private val isWanted: () -> Boolean,
    private val revokeRequests: () -> Long?,
    private val cancelNetworkCalls: (Long?) -> Unit = {},
    private val revokeEngine: () -> Long?,
    private val finishEngineStop: (Long?) -> Unit,
    private val cancelRenewal: () -> Unit,
    private val scheduleRenewal: () -> Unit,
) {
    private val lock = Any()
    private val epoch = AtomicLong(0L)
    private var stopPending = false
    private var revokedRequestGeneration: Long? = null
    private var revokedGeneration: Long? = null
    private var dirty = false
    private var activeWorker: Any? = null

    fun onNetworkChanged(offline: Boolean) {
        epoch.incrementAndGet()
        val revokedReq = if (offline) runCatching { revokeRequests() }.getOrNull() else null
        val revokedEng = if (offline) runCatching { revokeEngine() }.getOrNull() else null
        val startToken = synchronized(lock) {
            if (offline) {
                stopPending = true
                if (revokedReq != null) {
                    val prev = revokedRequestGeneration
                    revokedRequestGeneration = if (prev == null) revokedReq else maxOf(prev, revokedReq)
                }
                if (revokedEng != null) revokedGeneration = revokedEng
            }
            dirty = true
            if (activeWorker == null) Any().also { activeWorker = it } else null
        }
        if (startToken != null) launchWorker(startToken)
    }

    private fun launchWorker(token: Any) {
        val launched = runCatching {
            scope.launch(ioDispatcher) {
                try {
                    drain(token)
                } finally {
                    synchronized(lock) {
                        if (activeWorker === token) activeWorker = null
                    }
                }
            }
        }
        if (launched.isFailure) {
            synchronized(lock) {
                if (activeWorker === token) activeWorker = null
            }
        }
    }

    private fun drain(token: Any) {
        while (true) {
            val (mustStop, revokedReq, revokedEng) = synchronized(lock) {
                val pending = stopPending
                val reqGen = revokedRequestGeneration
                val engGen = revokedGeneration
                stopPending = false
                revokedRequestGeneration = null
                revokedGeneration = null
                dirty = false
                Triple(pending, reqGen, engGen)
            }
            if (mustStop) {
                runCatching { cancelNetworkCalls(revokedReq) }
                runCatching { finishEngineStop(revokedEng) }
                runCatching { cancelRenewal() }
            }
            val observedEpoch = epoch.get()
            val currentlyOffline = runCatching { isOffline() }.getOrDefault(true)
            if (currentlyOffline) {
                if (!mustStop) {
                    val gen = runCatching { revokeRequests() }.getOrNull()
                    runCatching { cancelNetworkCalls(gen) }
                    runCatching { finishEngineStop(null) }
                    runCatching { cancelRenewal() }
                }
            } else {
                val hasPendingStop = synchronized(lock) { stopPending }
                if (!hasPendingStop &&
                    runCatching { isWanted() }.getOrDefault(false) &&
                    !runCatching { isOffline() }.getOrDefault(true)
                ) {
                    runCatching { scheduleRenewal() }
                    if (epoch.get() != observedEpoch ||
                        synchronized(lock) { stopPending } ||
                        runCatching { isOffline() }.getOrDefault(true)
                    ) {
                        runCatching { cancelRenewal() }
                    }
                }
            }
            val more = synchronized(lock) {
                if (dirty || stopPending) true else {
                    if (activeWorker === token) activeWorker = null
                    false
                }
            }
            if (!more) break
        }
    }
}
