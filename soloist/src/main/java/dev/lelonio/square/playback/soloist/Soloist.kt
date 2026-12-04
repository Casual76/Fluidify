// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import dev.lelonio.square.playback.ConnectName
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The listener's Soloist choices, kept on the phone.
 *
 * The experimental switch is not here: it is the engine's Lab (FluidLab,
 * F8.92), which the app declares and passes on through [SoloistSwitch].
 */
class SoloistSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("soloist", Context.MODE_PRIVATE)

    var quality: QualitySettings
        get() = QualitySettings(wifi = choice(WIFI), mobile = choice(MOBILE))
        set(value) = prefs.edit().putString(WIFI, encode(value.wifi)).putString(MOBILE, encode(value.mobile)).apply()

    /** Soloist's own loudness normalisation; off keeps lossless bit-perfect. Follows the app's setting (S4). */
    var normalize: Boolean
        get() = prefs.getBoolean(NORMALIZE, false)
        set(value) = prefs.edit().putBoolean(NORMALIZE, value).apply()

    /**
     * «Soloist without normalisation (pure lossless)»: Soloist plays without
     * loudness normalisation even though the app normalises, so a lossless
     * stream can reach a USB DAC bit-perfect. Off by default and **not shown**
     * (S6): Alessio has not decided yet (S6-S7.md, questions). The playback
     * service reads it when Soloist is switched on ([SoloistUiOptions]).
     */
    var pureLossless: Boolean
        get() = prefs.getBoolean(PURE_LOSSLESS, false)
        set(value) = prefs.edit().putBoolean(PURE_LOSSLESS, value).apply()

    /**
     * Where the app's update manifest is (set by the app at start): the daily
     * renewal reads Fluidify's brake for Soloist from it.
     */
    var manifestUrl: String?
        get() = prefs.getString(MANIFEST, null)
        set(value) = prefs.edit().putString(MANIFEST, value).apply()

    private fun choice(key: String): QualityChoice =
        prefs.getString(key, null)?.toIntOrNull()?.let(SoloistQuality::ofLevel)?.let { QualityChoice.Fixed(it) } ?: QualityChoice.Automatic

    private fun encode(choice: QualityChoice): String = when (choice) {
        QualityChoice.Automatic -> "auto"
        is QualityChoice.Fixed -> choice.quality.level.toString()
    }

    private companion object {
        const val WIFI = "quality.wifi"
        const val MOBILE = "quality.mobile"
        const val NORMALIZE = "normalize"
        const val PURE_LOSSLESS = "pure-lossless"
        const val MANIFEST = "manifest.url"
    }
}

/** The engine's view of Android: files, network, the phone's name. */
class AndroidSoloistHost(
    private val context: Context,
    private val settings: SoloistSettings,
    private val policySource: () -> SoloistRemotePolicy,
    private val username: () -> String?,
    private val audio: SoloistAudioPort?,
    /** The renewal, now: the build has expired, or none usable is left. */
    private val renewNow: () -> Unit = {},
) : SoloistHost {
    override val home: File = SoloistRuntime.home(context)
    override val nativeDir: File = SoloistRuntime.nativeDir(context)
    override val tmpDir: File = context.cacheDir
    override val testBuild: Boolean = ConnectName.isTestBuild(context.packageName)

    override fun openAudio(): File? = audio?.open()
    override fun closeAudio() {
        audio?.close()
    }

    override fun supported() = SoloistRuntime.isSupported(context)
    override fun wanted() = SoloistSwitch.current.wanted
    override fun online() = network()?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

    // SoloistConnectName resolves the commercial name from this hardware model.
    override fun deviceName(): String = Build.MODEL

    override fun appUsername(): String? = username()
    override fun prepareRuntime() {
        SoloistRuntime.install(context)
    }

    override fun writeResolver() = SoloistRuntime.writeResolver(context, home)

    override fun quality(): SoloistQuality = SoloistQualityPolicy.effective(settings.quality, qualityNetwork())
    override fun normalize() = settings.normalize
    override fun freeBytes(): Long = runCatching { StatFs(home.apply { mkdirs() }.path).availableBytes }.getOrDefault(0L)
    override fun policy() = policySource()
    override fun onExpired() = renewNow()
    override fun onBinaryUnusable() = renewNow()

    /** The network as the quality sees it (metered, roaming, data saver). */
    override fun qualityNetwork(): QualityNetwork {
        val caps = network()
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val metered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) != true
        return QualityNetwork(
            metered = metered,
            roaming = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING) == false,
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

/**
 * Choices about the Soloist screens that are Alessio's to make, kept in one
 * place so that each is a one-line change (S6).
 */
object SoloistUiOptions {
    /** The «pure lossless» switch ([SoloistSettings.pureLossless]) is not shown until Alessio decides. */
    const val SHOW_PURE_LOSSLESS = false
}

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
    val keys: SoloistKeyStore = VaultSoloistKeyStore(app)
    val store = SoloistBuildStore(SoloistRuntime.home(app))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val policyFile = SoloistPolicyFile(SoloistRuntime.home(app))

    /**
     * The remote brake, from the app's update manifest (S4 sets it each time
     * the manifest is read). Kept on disk, so the daily renewal and a fresh
     * process apply the last one read; a change is applied at once (a
     * Soloist suspended or running a blocked build is stopped).
     */
    @Volatile
    private var loadedPolicy: SoloistRemotePolicy? = null

    /** Read from disk at the first question, not when this is made (it may be made on the main thread). */
    var policy: SoloistRemotePolicy
        get() = loadedPolicy ?: policyFile.read().also { loadedPolicy = it }
        set(value) {
            if (value == loadedPolicy) return
            loadedPolicy = value
            policyFile.write(value)
            scope.launch { engine.reevaluate() }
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
        if (choice.wanted && !choice.remoteOff) {
            // No renewal on a phone or build that cannot run Soloist anyway.
            if (SoloistRuntime.isSupported(app)) SoloistRenewalWorker.schedule(app)
            engine.retry()
        } else {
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

    /** The account librespot is signed in to, for the account check (S4 wires it). */
    @Volatile
    var appUsername: () -> String? = { null }

    /**
     * Soloist's audio: libsqpulse's FIFO to an output of its own, untouched
     * (S3). Its music clock gives the player the position on the music.
     */
    val audioBridge: SoloistAudio by lazy {
        SoloistAudio(app).also { bridge -> bridge.onProblem = { diagnostics.add(SoloistDiagnostics.Kind.AUDIO, it) } }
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

    private var cachedKey: String? = null

    val diagnostics = SoloistDiagnostics(key = { cachedKey })

    val engine: SoloistEngine by lazy {
        SoloistEngine(
            host = AndroidSoloistHost(
                app, settings, { effectivePolicy() }, { appUsername() },
                object : SoloistAudioPort {
                    override fun open(): File? = audio?.open()
                    override fun close() {
                        audio?.close()
                    }
                },
                renewNow = { SoloistRenewalWorker.runNow(app, accept = false) },
            ),
            keys = object : SoloistKeyStore {
                override suspend fun get(): String? = keys.get().also { cachedKey = it }
                override suspend fun set(key: String?) {
                    keys.set(key)
                    cachedKey = SoloistKeys.normalize(key)
                }
            },
            store = store,
            launcher = ProcessLauncher,
            connector = OkHttpConnector(),
            announcer = NsdAnnouncer(app),
            strays = { SoloistStrays().killAll(it) },
            diagnostics = diagnostics,
            scope = scope,
        )
    }

    val updater: SoloistUpdater by lazy {
        SoloistUpdater(
            home = SoloistRuntime.home(app),
            store = store,
            downloader = SoloistDownloader(store, File(app.cacheDir, "soloist-download"), policy = { effectivePolicy() }),
            asker = NotificationAsker(app),
            diagnostics = diagnostics,
            onInstalled = { engine.onBuildInstalled() },
            policy = { effectivePolicy() },
        )
    }

    companion object {
        @Volatile
        private var instance: Soloist? = null

        fun get(context: Context): Soloist = instance ?: synchronized(this) {
            instance ?: Soloist(context).also { instance = it }
        }

        /** Soloist if something in this process has already made it, else null: reading never makes it. */
        fun existing(): Soloist? = instance
    }
}
