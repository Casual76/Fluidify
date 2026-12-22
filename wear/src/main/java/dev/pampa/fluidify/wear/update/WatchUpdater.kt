package dev.pampa.fluidify.wear.update

import android.util.Log
import dev.pampa.fluidify.wear.standalone.Route
import dev.pampa.fluidify.wear.standalone.NetworkBroker
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import dev.antigravity.fluidengine.foundation.compareVersions
import dev.lelonio.square.update.WatchApkValidation
import dev.pampa.fluidify.wear.BuildConfig
import dev.pampa.fluidify.wear.protocol.UpdateCheckReply
import dev.pampa.fluidify.wear.protocol.UpdateOffer
import dev.pampa.fluidify.wear.protocol.UpdatePhase
import dev.pampa.fluidify.wear.protocol.UpdateStatus
import dev.pampa.fluidify.wear.protocol.WearCodec
import dev.pampa.fluidify.wear.protocol.WearPaths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.io.File

/**
 * APK and install state survive screen-off, process death and failed installations.
 *
 * [playingLocally] says whether the watch's own player is playing a song, which is when an
 * install must wait: replacing the app replaces its process, and the music stops with it. It is
 * asked, never kept, and the default (never) is for callers with no player to ask.
 */
class WatchUpdater(
    private val context: Context,
    private val playingLocally: () -> Boolean = { false },
    /**
     * The watch's own network, for fetching a build over Wi-Fi instead of over Bluetooth (see
     * [fetchOverWifi]). Asked for only when an offer comes with somewhere to fetch from; null
     * keeps every transfer on Bluetooth.
     */
    private val network: () -> NetworkBroker? = { null },
) {
    private val prefs = context.getSharedPreferences("watch_update", Context.MODE_PRIVATE)
    private val messages by lazy { Wearable.getMessageClient(context) }
    private val channels by lazy { Wearable.getChannelClient(context) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val directory = File(context.filesDir, "watch-update").apply { mkdirs() }
    private val target = File(directory, "incoming.apk")
    private val ready = File(directory, "ready.apk")
    private val _status = MutableStateFlow(restoreStatus())
    val status: StateFlow<UpdateStatus?> = _status.asStateFlow()
    private var progress: Job? = null
    private var expiry: Job? = null

    /** Waits for the watch's own music to stop before installing; see [installOrDefer]. */
    private var deferred: Job? = null

    /** A build being fetched over the watch's own Wi-Fi; see [fetchOverWifi]. */
    private var wifiFetch: Job? = null

    /** The release notes of the version now running, and which version that is. */
    data class News(val version: String, val notes: String)

    private val _news = MutableStateFlow(WhatsNew.pending(context))

    /**
     * What the update that was just installed brought, until it has been read ([dismissNews]).
     * Null when there is nothing to show: no update lately, no notes with it, or already read.
     */
    val news: StateFlow<News?> = _news.asStateFlow()

    /** The notes have been read: the row goes, and so does the notification that pointed at them. */
    fun dismissNews() {
        prefs.edit().remove(WhatsNew.KEY_NEWS_VERSION).remove(WhatsNew.KEY_NEWS).apply()
        _news.value = null
        WatchUpdateNotifications.cancelUpdated(context)
    }

    /** What the "Check for updates" row is doing; see [requestCheck]. */
    sealed interface Check {
        data object Idle : Check
        data object Asking : Check
        data class UpToDate(val version: String) : Check

        /** The phone found [version] and is fetching it: the offer follows. */
        data class Coming(val version: String) : Check

        /** The phone answered that it could not tell. */
        data object Failed : Check

        /** Nothing answered: no phone in reach, or one from before this existed. */
        data object Unreachable : Check
    }

    private val _check = MutableStateFlow<Check>(Check.Idle)
    val check: StateFlow<Check> = _check.asStateFlow()

    init {
        scheduleExpiry()
        // A build that was held back for the music, and a process that died meanwhile: the wait
        // goes on, because nothing else would start it again.
        _status.value?.let { if (it.isWaitingForPlayback()) waitForSilence() }
    }

    /**
     * Asks the phone, through [send], to check for an update now, and waits a few seconds for
     * its answer.
     *
     * [send] is whatever delivers the request (it is the link's, which this class does not
     * know); false means it did not go. No answer in [CHECK_REPLY_MS] is the same as not going:
     * a phone from before this message ignores it, and from here that looks like a phone that
     * is not there. The outcome is shown for a few seconds and then the row goes back to idle.
     */
    fun requestCheck(send: suspend () -> Boolean) {
        if (_check.value == Check.Asking) return
        _check.value = Check.Asking
        scope.launch {
            val sent = send()
            val answered = sent && withTimeoutOrNull(CHECK_REPLY_MS) { _check.first { it != Check.Asking } } != null
            if (!answered) _check.value = Check.Unreachable
            val shown = _check.value
            delay(if (shown is Check.Coming) COMING_SHOWN_MS else RESULT_SHOWN_MS)
            _check.compareAndSet(shown, Check.Idle)
        }
    }

    /** The phone's answer to [requestCheck]. Ignored when nothing was asked. */
    fun onCheckReply(reply: UpdateCheckReply) {
        _check.update { current ->
            if (current != Check.Asking) {
                current
            } else when (reply.result) {
                UpdateCheckReply.UP_TO_DATE -> Check.UpToDate(reply.versionName.ifBlank { BuildConfig.VERSION_NAME })
                UpdateCheckReply.UPDATE -> Check.Coming(reply.versionName)
                else -> Check.Failed
            }
        }
    }

    /** The phone's choice when it has made one known (see [AutoUpdatePrefs]), the watch's own otherwise. */
    var autoUpdate: Boolean
        get() = AutoUpdatePrefs.fromPhone(context) ?: prefs.getBoolean(KEY_AUTO, true)
        /** Chosen on the watch, which only offers it with no phone to choose. */
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO, value).apply()
            AutoUpdatePrefs.takeOver(context)
        }

    val canRetry: Boolean get() = ready.isFile && prefs.contains(KEY_READY_VERSION)

    suspend fun onOffer(fromNode: String, offer: UpdateOffer) = lock.withLock {
        val order = compareVersions(offer.versionName, BuildConfig.VERSION_NAME)
        val decline = when {
            !offer.sha256.isSha256() -> "missing-checksum"
            offer.sizeBytes <= 0 -> "invalid-size"
            offer.requestedByUser && order < 0 -> "older"
            !offer.requestedByUser && order <= 0 -> "already-current"
            !offer.requestedByUser && !autoUpdate -> "auto-update-off"
            else -> null
        }
        if (decline != null) {
            reply(fromNode, UpdateStatus(UpdatePhase.DECLINE, offer.versionName, reason = decline))
            return@withLock
        }
        // What the build brings, written down now: it is the next process that will want it.
        if (offer.changelog.isNotBlank()) {
            prefs.edit().putString(WhatsNew.KEY_NOTES_VERSION, offer.versionName).putString(WhatsNew.KEY_NOTES, offer.changelog).apply()
        }
        val current = _status.value
        if (current?.phase in listOf(UpdatePhase.RECEIVING, UpdatePhase.INSTALLING, UpdatePhase.AWAITING_CONFIRMATION)) {
            if (current?.versionName == offer.versionName) {
                prefs.edit().putString(KEY_NODE, fromNode).commit()
                if (current.phase == UpdatePhase.AWAITING_CONFIRMATION) {
                    WatchUpdateNotifications.show(context, current,
                        WatchInstallConfirmationActivity.find(context, prefs.getInt(KEY_SESSION, -1)), canRetry)
                }
                reply(fromNode, current)
            } else reply(fromNode, UpdateStatus(UpdatePhase.DECLINE, offer.versionName, reason = "busy"))
            return@withLock
        }
        prefs.edit().putString(KEY_NODE, fromNode).commit()
        // A full transfer can outlive this process before onInputClosed finishes checking it.
        if (target.isFile && prefs.getString(KEY_VERSION, null) == offer.versionName &&
            target.length() == offer.sizeBytes && WatchApkValidation.reject(context, target, offer.versionName, offer.sha256) == null) {
            target.copyTo(ready, overwrite = true)
            target.delete()
            prefs.edit().putString(KEY_READY_VERSION, offer.versionName).putString(KEY_READY_SHA, offer.sha256).remove(KEY_VERSION).commit()
            expiry?.cancel()
        }
        if (ready.isFile && prefs.getString(KEY_READY_VERSION, null) == offer.versionName &&
            prefs.getString(KEY_READY_SHA, null).equals(offer.sha256, ignoreCase = true) &&
            WatchApkValidation.reject(context, ready, offer.versionName, offer.sha256) == null) {
            // Tell the phone to wait for installation, not send the same bytes again.
            installOrDefer()
            return@withLock
        }
        prefs.edit().putString(KEY_VERSION, offer.versionName).putString(KEY_SHA, offer.sha256)
            .putLong(KEY_AT, System.currentTimeMillis()).putLong(KEY_SIZE, offer.sizeBytes).commit()
        target.delete()
        scheduleExpiry()
        val broker = offer.downloadUrl.takeIf { it.startsWith("https://") }?.let { network() }
        if (broker != null) {
            // The watch fetches it itself; the phone is told so, and sends nothing.
            report(UpdateStatus(UpdatePhase.ACCEPT, offer.versionName, reason = UpdateStatus.REASON_WIFI))
            wifiFetch?.cancel()
            wifiFetch = scope.launch { fetchOverWifi(offer, broker) }
        } else {
            report(UpdateStatus(UpdatePhase.ACCEPT, offer.versionName))
        }
    }

    /**
     * Fetches the offered build straight from the release, over the watch's own Wi-Fi.
     *
     * Bluetooth moves a 24 MB APK in minutes; Wi-Fi in seconds. The Wi-Fi is asked for exactly
     * as a music download asks for it ([NetworkBroker.acquire] with Wi-Fi preferred): switched on
     * if it was off, and let go of the moment the download is over, so the radio is on for the
     * download and not after. A watch already on its Wi-Fi keeps it, as it was.
     *
     * Anything that goes wrong — no Wi-Fi within the wait, a download that fails or arrives the
     * wrong size — hands over to Bluetooth: a plain [UpdatePhase.ACCEPT], and the phone sends the
     * build the way it always has. The checksum and the signature are checked here as for a
     * transfer, and a file that fails them fails the update rather than retrying the same bytes.
     */
    private suspend fun fetchOverWifi(offer: UpdateOffer, broker: NetworkBroker) {
        val version = offer.versionName
        var fetched = false
        val route = broker.acquire(timeoutMs = WIFI_WAIT_MS, preferWifi = true)
        try {
            if (route == Route.WIFI) {
                report(UpdateStatus(UpdatePhase.RECEIVING, version, 0f, reason = UpdateStatus.REASON_WIFI))
                val throttle = ProgressThrottle()
                fetched = runCatching {
                    downloadUpdate(offer.downloadUrl, target, offer.sizeBytes) { fraction ->
                        val percent = (fraction * 100).toInt()
                        if (throttle.accept(percent, android.os.SystemClock.elapsedRealtime())) {
                            report(UpdateStatus(UpdatePhase.RECEIVING, version, fraction, reason = UpdateStatus.REASON_WIFI))
                        }
                    }
                }.onFailure { if (it is CancellationException) throw it }
                    .getOrElse {
                        Log.i(TAG, "Wi-Fi download failed: ${it.javaClass.simpleName}")
                        false
                    }
            } else {
                Log.i(TAG, "no Wi-Fi for the update ($route): over Bluetooth")
            }
        } finally {
            withContext(NonCancellable) { broker.release(preferWifi = true) }
        }
        lock.withLock {
            // Another offer, or an expiry, may have come while the bytes were arriving.
            if (prefs.getString(KEY_VERSION, null) != version) return@withLock
            if (!fetched) {
                target.delete()
                report(UpdateStatus(UpdatePhase.ACCEPT, version))
                return@withLock
            }
            val sha = prefs.getString(KEY_SHA, "").orEmpty()
            WatchApkValidation.reject(context, target, version, sha)?.let { fail(version, it); return@withLock }
            target.copyTo(ready, overwrite = true)
            target.delete()
            prefs.edit().putString(KEY_READY_VERSION, version).putString(KEY_READY_SHA, sha).remove(KEY_VERSION).commit()
            expiry?.cancel()
            installOrDefer()
        }
    }

    suspend fun onChannelOpened(channel: ChannelClient.Channel) = lock.withLock {
        // Already coming over Wi-Fi: an older phone, which reads that accept as a plain one, sends
        // anyway, and both would write the same file.
        if (wifiFetch?.isActive == true) {
            channels.close(channel).await()
            return@withLock
        }
        val version = acceptedVersion(channel.nodeId) ?: run { channels.close(channel).await(); return@withLock }
        report(UpdateStatus(UpdatePhase.RECEIVING, version))
        try {
            progress?.cancel()
            progress = scope.launch {
                val throttle = ProgressThrottle()
                var lastBytes = -1L
                var lastByteAt = android.os.SystemClock.elapsedRealtime()
                val startedAt = lastByteAt
                while (isActive) {
                    val now = android.os.SystemClock.elapsedRealtime()
                    val bytes = target.length()
                    if (bytes != lastBytes) {
                        lastBytes = bytes
                        lastByteAt = now
                    }
                    if (now - lastByteAt > STALL_MS || now - startedAt > TRANSFER_DEADLINE_MS) {
                        fail(version, "transfer-timeout")
                        runCatching { channels.close(channel).await() }
                        break
                    }
                    val fraction = (bytes.toFloat() / prefs.getLong(KEY_SIZE, 1).coerceAtLeast(1)).coerceIn(0f, 1f)
                    // Each report is a write to the disk, a notification and a message over Bluetooth:
                    // not one for every percent.
                    if (throttle.accept((fraction * 100).toInt(), now)) report(UpdateStatus(UpdatePhase.RECEIVING, version, fraction))
                    delay(PROGRESS_POLL_MS)
                }
            }
            channels.receiveFile(channel, Uri.fromFile(target), false).await()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { progress?.cancel(); fail(version, "receive: ${error.message}") }
    }

    suspend fun onInputClosed(channel: ChannelClient.Channel, closeReason: Int) = lock.withLock {
        progress?.cancelAndJoin()
        progress = null
        try {
            val version = acceptedVersion(channel.nodeId) ?: return@withLock
            if (closeReason != ChannelClient.ChannelCallback.CLOSE_REASON_NORMAL || target.length() != prefs.getLong(KEY_SIZE, -1)) {
                fail(version, "transfer-interrupted")
                return@withLock
            }
            val sha = prefs.getString(KEY_SHA, "").orEmpty()
            WatchApkValidation.reject(context, target, version, sha)?.let { fail(version, it); return@withLock }
            target.copyTo(ready, overwrite = true)
            target.delete()
            prefs.edit().putString(KEY_READY_VERSION, version).putString(KEY_READY_SHA, sha).remove(KEY_VERSION).commit()
            expiry?.cancel()
            installOrDefer()
        } finally {
            withContext(NonCancellable) { runCatching { channels.close(channel).await() } }
        }
    }

    /** Shared by Bluetooth updates and the charging-only standalone updater. */
    suspend fun installDownloaded(file: File, version: String, sha: String): Boolean = lock.withLock {
        WatchApkValidation.reject(context, file, version, sha)?.let { fail(version, it); return@withLock false }
        file.copyTo(ready, overwrite = true)
        prefs.edit().putString(KEY_READY_VERSION, version).putString(KEY_READY_SHA, sha).commit()
        installOrDefer()
        _status.value?.phase != UpdatePhase.FAILED
    }

    /** A visible tap may resume Android's pending confirmation; otherwise retry the cached APK. */
    fun confirmOrRetry() {
        if (!context.packageManager.canRequestPackageInstalls()) {
            runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return
        }
        val session = prefs.getInt(KEY_SESSION, -1)
        if (_status.value?.phase == UpdatePhase.AWAITING_CONFIRMATION && session >= 0) {
            val pending = WatchInstallConfirmationActivity.find(context, session)
            if (pending != null && runCatching { pending.send(); true }.getOrDefault(false)) return
        }
        scope.launch { lock.withLock { installReady() } }
    }

    /**
     * Installs the build that is ready, unless the watch is playing music by itself.
     *
     * Installing replaces the app's process, and a song playing from the watch's own engine goes
     * with it: an update nobody is waiting for is not worth a song cut in the middle. So while it
     * plays, the APK is kept (it is on the disk already) and the phone is told, as an
     * [UpdatePhase.ACCEPT] that says [UpdateStatus.REASON_WAITING_PLAYBACK]: no new phase, which an
     * older phone could not decode, and one it already reads as "yes". The install then happens
     * once nothing has played for [QUIET_BEFORE_INSTALL_MS] (see [waitForSilence]).
     *
     * What the person asks for by touch (see [confirmOrRetry]) is not held back: they are looking
     * at it, and they chose now.
     */
    private suspend fun installOrDefer() {
        val version = prefs.getString(KEY_READY_VERSION, null) ?: return
        if (!playingLocally()) {
            installReady()
            return
        }
        report(UpdateStatus(UpdatePhase.ACCEPT, version, reason = UpdateStatus.REASON_WAITING_PLAYBACK))
        waitForSilence()
    }

    /**
     * Polls the player until it has been quiet for [QUIET_BEFORE_INSTALL_MS], then installs.
     *
     * Polled and not observed: the player may not exist yet when this starts (nothing builds it
     * until something plays), and it can be built and start playing later. The status is looked at
     * again at the end, under the lock: a newer offer, a retry by hand or a failure may have
     * changed it, and then there is nothing left to do.
     */
    private fun waitForSilence() {
        if (deferred?.isActive == true) return
        deferred = scope.launch {
            var quietSince = -1L
            while (isActive) {
                val now = android.os.SystemClock.elapsedRealtime()
                if (playingLocally()) {
                    quietSince = -1L
                } else {
                    if (quietSince < 0) quietSince = now
                    if (now - quietSince >= QUIET_BEFORE_INSTALL_MS) break
                }
                delay(PLAYBACK_POLL_MS)
            }
            lock.withLock {
                if (_status.value?.isWaitingForPlayback() == true) installReady()
            }
        }
    }

    private fun UpdateStatus.isWaitingForPlayback(): Boolean =
        phase == UpdatePhase.ACCEPT && reason == UpdateStatus.REASON_WAITING_PLAYBACK

    private suspend fun installReady() {
        val version = prefs.getString(KEY_READY_VERSION, null) ?: return
        val sha = prefs.getString(KEY_READY_SHA, "").orEmpty()
        WatchApkValidation.reject(context, ready, version, sha)?.let { fail(version, it); return }
        if (!context.packageManager.canRequestPackageInstalls()) {
            fail(version, "install-permission")
            return
        }
        val manager = context.packageManager.packageInstaller
        val old = prefs.getInt(KEY_SESSION, -1)
        if (old >= 0) runCatching { manager.abandonSession(old) }
        try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                setPackageSource(PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE)
                setSize(ready.length())
            }
            val id = manager.createSession(params)
            prefs.edit().putInt(KEY_SESSION, id).commit()
            report(UpdateStatus(UpdatePhase.INSTALLING, version))
            manager.openSession(id).use { session ->
                ready.inputStream().use { input -> session.openWrite("base.apk", 0, ready.length()).use { output ->
                    input.copyTo(output); session.fsync(output)
                } }
                val callback = Intent(context, WatchInstallResultReceiver::class.java).putExtra("session", id)
                val pending = PendingIntent.getBroadcast(context, id, callback, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                session.commit(pending.intentSender)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { fail(version, error.message ?: "install") }
    }

    suspend fun onInstallResult(intent: Intent) = lock.withLock {
        val id = intent.getIntExtra("session", -1)
        if (id != prefs.getInt(KEY_SESSION, -2)) return@withLock
        val version = prefs.getString(KEY_READY_VERSION, null) ?: return@withLock
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmation = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                if (confirmation == null) { fail(version, "confirmation-unavailable"); return@withLock }
                val pending = WatchInstallConfirmationActivity.create(context, id, confirmation)
                report(UpdateStatus(UpdatePhase.AWAITING_CONFIRMATION, version))
                WatchUpdateNotifications.show(context, _status.value!!, pending)
            }
            PackageInstaller.STATUS_SUCCESS -> {
                report(UpdateStatus(UpdatePhase.INSTALLED, version))
                ready.delete()
                prefs.edit().remove(KEY_READY_VERSION).remove(KEY_READY_SHA).remove(KEY_SESSION).commit()
            }
            else -> fail(version, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "install")
        }
    }

    private suspend fun fail(version: String, reason: String) {
        prefs.edit().remove(KEY_VERSION).commit()
        report(UpdateStatus(UpdatePhase.FAILED, version, reason = reason))
    }

    private fun acceptedVersion(node: String): String? = prefs.getString(KEY_VERSION, null)?.takeIf {
        node == prefs.getString(KEY_NODE, null) && System.currentTimeMillis() - prefs.getLong(KEY_AT, 0) < OFFER_TTL_MS
    }

    private fun restoreStatus(): UpdateStatus? = runCatching {
        prefs.getString(KEY_STATUS, null)?.let { WearCodec.json.decodeFromString(UpdateStatus.serializer(), it) }
    }.getOrNull()?.let { status ->
        when {
            compareVersions(BuildConfig.VERSION_NAME, status.versionName) > 0 -> null
            // Held back for the music, with the APK still on the disk: still waiting, not interrupted.
            status.isWaitingForPlayback() && ready.isFile -> status
            status.phase == UpdatePhase.RECEIVING || status.phase == UpdatePhase.ACCEPT ->
                status.copy(phase = UpdatePhase.FAILED, reason = "transfer-interrupted")
            status.phase == UpdatePhase.INSTALLING && context.packageManager.packageInstaller.getSessionInfo(prefs.getInt(KEY_SESSION, -1))?.isCommitted != true ->
                status.copy(phase = if (BuildConfig.VERSION_NAME == status.versionName) UpdatePhase.INSTALLED else UpdatePhase.FAILED, reason = "install-interrupted")
            else -> status
        }
    }

    private fun scheduleExpiry() {
        expiry?.cancel()
        val version = prefs.getString(KEY_VERSION, null) ?: return
        expiry = scope.launch {
            delay((OFFER_TTL_MS - (System.currentTimeMillis() - prefs.getLong(KEY_AT, 0))).coerceAtLeast(0))
            lock.withLock { if (prefs.getString(KEY_VERSION, null) == version) fail(version, "offer-expired") }
        }
    }

    private suspend fun report(status: UpdateStatus) {
        _status.value = status
        prefs.edit().putString(KEY_STATUS, WearCodec.json.encodeToString(UpdateStatus.serializer(), status)).apply()
        WatchUpdateNotifications.show(context, status, canRetry = canRetry)
        prefs.getString(KEY_NODE, null)?.let { reply(it, status) }
    }
    fun onPhoneHello(node: String) {
        if (node != prefs.getString(KEY_NODE, null)) return
        _status.value?.let { status -> scope.launch { reply(node, status) } }
    }
    private suspend fun reply(node: String, status: UpdateStatus) {
        withTimeoutOrNull(REPLY_WAIT_MS) {
            runCatching { messages.sendMessage(node, WearPaths.UPDATE_STATUS, WearCodec.encode(UpdateStatus.serializer(), status)).await() }
        }
    }
    companion object {
        /** How long to wait for the watch's Wi-Fi to come up before Bluetooth gets its turn. */
        private const val WIFI_WAIT_MS = 15_000L
        private const val TAG = "WatchUpdater"
        private const val KEY_AUTO = "auto"
        private const val KEY_VERSION = "version"
        private const val KEY_SHA = "sha256"
        private const val KEY_NODE = "node"
        private const val KEY_AT = "offered_at"
        private const val KEY_SIZE = "size"
        private const val KEY_STATUS = "status"
        private const val KEY_READY_VERSION = "ready_version"
        private const val KEY_READY_SHA = "ready_sha"
        private const val KEY_SESSION = "session"
        private const val OFFER_TTL_MS = 30 * 60_000L

        /** How long nothing must have played before an install that waited goes ahead. */
        private const val QUIET_BEFORE_INSTALL_MS = 30_000L

        /** How often the wait looks at the player. */
        private const val PLAYBACK_POLL_MS = 5_000L

        /** How long the phone is given to answer a "check for updates". */
        private const val CHECK_REPLY_MS = 10_000L

        /** How long the outcome of a check stays on the row, and "on its way" a little longer. */
        private const val RESULT_SHOWN_MS = 4_000L
        private const val COMING_SHOWN_MS = 15_000L

        /** A transfer that moves no bytes for this long is dead. */
        private const val STALL_MS = 30_000L

        /** The longest a transfer may take, however steadily it goes. */
        private const val TRANSFER_DEADLINE_MS = 15 * 60_000L
        private const val PROGRESS_POLL_MS = 1_000L

        /** How long the phone is given to take a status message. */
        private const val REPLY_WAIT_MS = 5_000L
    }
}
