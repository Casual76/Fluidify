// SPDX-License-Identifier: GPL-3.0-or-later
// Alessio's renewal (D3): asked seven days before the build ends, done by
// itself from two days before. Square fetched every new build at once
// (SoloistDownload.fetch at each start, 1e8b5716).
package dev.lelonio.square.playback.soloist

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.lelonio.square.soloist.R
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the renewal remembers between runs. */
@Serializable
data class RenewalState(
    /** Last-Modified of the newer build the CDN offered, not yet installed. */
    val newer: String? = null,
    /** The listener was asked about [newer]. */
    val asked: Boolean = false,
    /** The listener said yes. */
    val accepted: Boolean = false,
)

/** Shows the question «update Soloist?» (a notification on the phone, nothing in tests). */
fun interface RenewalAsker {
    fun ask(daysLeft: Int)
}

/**
 * One pass of the renewal: asks the CDN once a day, asks the listener in the
 * last week, renews by itself in the last two days or once the build has
 * expired (librespot plays meanwhile). Every download goes through
 * [SoloistDownloader]'s checks.
 */
class SoloistUpdater(
    private val home: File,
    private val store: SoloistBuildStore,
    private val downloader: SoloistDownloader,
    private val asker: RenewalAsker,
    private val diagnostics: SoloistDiagnostics,
    /** A new build is in place (installed, or the previous one back): Soloist may run it. */
    private val onInstalled: () -> Unit,
    private val policy: () -> SoloistRemotePolicy = { SoloistRemotePolicy.NONE },
    private val now: () -> Long = System::currentTimeMillis,
    private val allowed: () -> Boolean = { true },
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val file get() = File(home, "renewal.json")

    fun state(): RenewalState = runCatching { json.decodeFromString(RenewalState.serializer(), file.readText()) }.getOrDefault(RenewalState())

    private fun save(state: RenewalState) {
        home.mkdirs()
        file.writeText(json.encodeToString(RenewalState.serializer(), state))
    }

    /** The listener said yes (from the notification or the Soloist page). */
    @Synchronized
    fun accept() { if (allowed()) save(state().copy(accepted = true)) }

    /**
     * One pass; returns the last step taken. Nothing happens unless Soloist is
     * [wanted] and [supported] on this phone, or while Fluidify's brake
     * suspends it. Two passes never overlap (two WorkManager runs may).
     */
    @Synchronized
    fun run(wanted: Boolean, supported: Boolean = true): RenewalStep {
        if (!wanted || !supported || !allowed() || policy().suspended) return RenewalStep.NOTHING
        var last = RenewalStep.NOTHING
        // A check that finds a newer build may lead straight to the question or
        // the renewal: a few steps at most, never a loop.
        repeat(3) {
            if (!allowed()) return last
            val step = next()
            if (step == RenewalStep.NOTHING) return last.takeIf { it != RenewalStep.NOTHING } ?: step
            last = step
            if (!take(step)) return step
        }
        return last
    }

    private fun next(): RenewalStep {
        val builds = store.read()
        val state = state()
        val current = builds.current
        return SoloistRenewal.step(
            now = maxOf(now(), store.effectiveNow()),
            hasBinary = current != null,
            expiresAt = current?.expiry(),
            checkedAt = builds.checkedAt,
            newerAvailable = state.newer != null,
            asked = state.asked,
            accepted = state.accepted,
            broken = store.isBroken(),
            blocked = current != null && !policy().allows(current.sha256),
        )
    }

    /** Takes [step]; true when another step may follow at once. */
    private fun take(step: RenewalStep): Boolean {
        val state = state()
        when (step) {
            RenewalStep.NOTHING -> return false
            RenewalStep.CHECK -> return when (val found = downloader.check()) {
                is SoloistFetch.Available -> {
                    if (state.newer != found.lastModified) save(RenewalState(newer = found.lastModified ?: "unknown"))
                    diagnostics.add(SoloistDiagnostics.Event.NEW_BUILD)
                    true
                }
                is SoloistFetch.Failed -> {
                    diagnostics.add(SoloistDiagnostics.Event.CHECK_FAILED)
                    false
                }
                else -> false
            }
            RenewalStep.ASK -> {
                SoloistRenewal.daysLeft(maxOf(now(), store.effectiveNow()), store.read().current?.expiry())?.let(asker::ask)
                save(state.copy(asked = true))
                diagnostics.add(SoloistDiagnostics.Event.ASKED)
                return false
            }
            RenewalStep.RENEW -> {
                renew(force = false)
                return false
            }
            RenewalStep.RENEW_NOW -> {
                val current = store.read().current
                val unusable = current != null && (store.isBroken() || !policy().allows(current.sha256))
                // A broken or blocked build: the one before, if it is whole, allowed and not expired.
                if (unusable && store.rollBack { allowed() && policy().allows(it) }) {
                    diagnostics.add(SoloistDiagnostics.Event.ROLLED_BACK)
                    onInstalled()
                    return true
                }
                // Forced (no If-Modified-Since) when there is nothing usable: an
                // expired build is replaced by a newer one, not by the same bytes.
                renew(force = current == null || unusable)
                return false
            }
        }
    }

    private fun renew(force: Boolean) {
        when (val result = downloader.fetch(force = force)) {
            is SoloistFetch.Installed -> {
                save(RenewalState())
                diagnostics.add(SoloistDiagnostics.Event.INSTALLED)
                onInstalled()
            }
            SoloistFetch.UpToDate -> {
                save(RenewalState())
                diagnostics.add(SoloistDiagnostics.Event.UP_TO_DATE)
            }
            is SoloistFetch.Failed -> diagnostics.add(SoloistDiagnostics.Event.DOWNLOAD_FAILED)
            is SoloistFetch.Available -> Unit
        }
    }
}

/** The daily pass, run by WorkManager whether the app is open or not, on any network. */
class SoloistRenewalWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val soloist = Soloist.get(applicationContext)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            // Fluidify's brake first, from the manifest the app reads for its own updates.
            // The Lab's remote off switch (experiment.soloist.off) is read here too: this may run
            // with no screen of the app open since the phone started.
            if (!SoloistSwitch.current.wanted ||
                dev.lelonio.square.data.SpotifyNetworkPolicy.manual.value) return@withContext
            soloist.refreshPolicy(force = true)
            ensureActive()
            if (inputData.getBoolean(ACCEPT, false)) soloist.updater.accept()
            soloist.updater.run(SoloistSwitch.current.wanted, SoloistRuntime.isSupported(applicationContext))
        }
        return Result.success()
    }

    companion object {
        const val ACCEPT = "accept"
        private const val PERIODIC = "soloist-renewal"
        private const val NOW = "soloist-renewal-now"

        /** Once a day while Soloist is chosen; [cancel] when it is not. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SoloistRenewalWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
            WorkManager.getInstance(context).cancelUniqueWork(NOW)
        }

        /** A pass now ([accept]: the listener said yes). */
        fun runNow(context: Context, accept: Boolean) {
            if (!SoloistSwitch.current.wanted || dev.lelonio.square.data.SpotifyNetworkPolicy.manual.value) return
            val request = OneTimeWorkRequestBuilder<SoloistRenewalWorker>()
                .setInputData(workDataOf(ACCEPT to accept))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
        }
    }
}

/** The notification's «Update» button. Not exported: only the app's own notification reaches it. */
class SoloistRenewalReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_UPDATE) return
        NotificationManagerCompat.from(context).cancel(NotificationAsker.ID)
        SoloistRenewalWorker.runNow(context, accept = true)
    }

    companion object {
        const val ACTION_UPDATE = "dev.lelonio.square.soloist.UPDATE"
    }
}

/** The question as a notification. Without the permission it is not shown; the two-day rule still renews. */
class NotificationAsker(private val context: Context) : RenewalAsker {
    override fun ask(daysLeft: Int) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.soloist_channel), NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
        val update = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, SoloistRenewalReceiver::class.java).setAction(SoloistRenewalReceiver.ACTION_UPDATE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // A tap opens Fluidify on the Soloist page (S6), where the days left and «Update» are:
        // the app's own launcher activity, asked with an action of its own.
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            it.setAction(ACTION_OPEN_PAGE)
            PendingIntent.getActivity(context, 1, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val text = context.resources.getQuantityString(R.plurals.soloist_renewal_text, daysLeft, daysLeft)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(context.getString(R.string.soloist_renewal_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.soloist_renewal_update), update)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(ID, notification) }
    }

    companion object {
        const val CHANNEL = "soloist"
        const val ID = 0x5010

        /** The action the app's main activity takes as «open the Soloist page» (the renewal's tap). */
        const val ACTION_OPEN_PAGE = "dev.pampa.fluidify.SOLOIST_PAGE"
    }
}

/** Fluidify's own update manifest, fetched for the brake only: HTTPS, small, no redirect elsewhere. */
object SoloistManifest {
    private const val MAX_BYTES = 256 * 1024

    internal fun fetch(url: String, lease: SoloistNetwork.Lease): String? = runCatching {
        val parsed = with(okhttp3.HttpUrl.Companion) { url.toHttpUrl() }
        if (!parsed.isHttps) return null
        val client = okhttp3.OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
        lease.execute(client.newCall(okhttp3.Request.Builder().url(parsed).build())) { response ->
            val finalHost = response.request.url.host
            if (!response.isSuccessful || finalHost != parsed.host) return@execute null
            val body = response.body ?: return@execute null
            if (body.contentLength() > MAX_BYTES) return@execute null
            val source = body.source()
            // More than the cap is not Fluidify's manifest.
            if (source.request(MAX_BYTES + 1L)) return@execute null
            source.readUtf8()
        }
    }.getOrNull()
}
