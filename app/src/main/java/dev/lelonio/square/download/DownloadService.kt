package dev.lelonio.square.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.playback.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Keeps the download queue alive and says what it is doing.
 *
 * Separate from [PlaybackService] because the two have different lifetimes: a
 * playlist can be downloading with nothing playing, and music can play with
 * nothing left to download. Sharing one service would have meant either
 * notification saying the wrong thing, and a queue that died whenever the
 * listener stopped the music.
 *
 * It does need the engine, though — the audio comes down a librespot session —
 * so starting this also asks [PlaybackService] to connect. The engine belongs
 * to the process rather than to either service, so whichever asks first gets it
 * and the other simply finds it there.
 */
class DownloadService : android.app.Service() {

    private val container get() = application as SquareApplication
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watcher: Job? = null
    private var foreground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val expected = intent?.getStringExtra(EXTRA_ACCOUNT_SESSION)
        if (intent != null && container.accountLocalData.captureRequest(expected)?.let {
                container.accountLocalData.isOnlineCurrent(it)
            } != true) {
            // A queued A start/notification cannot wake or stop B. No promotion is owed after stopSelf.
            if (!foreground) stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            container.downloadQueue.stop()
            stop()
            return START_NOT_STICKY
        }

        // Do this before foreground promotion, session admission or waking the pump.
        if (container.downloadSettings.offlineMode.value ||
            (intent != null && !dev.lelonio.square.data.SpotifyNetworkPolicy.isCurrent(
                intent.getLongExtra(EXTRA_NETWORK_REVISION, -1L),
            ))) {
            stop()
            return START_NOT_STICKY
        }

        // A queued start may arrive after logout has invalidated the account.
        // Stop immediately; it must not revive the native download session.
        if (!PlaybackService.accountAllowsDownloads || container.accountLocalData.captureOnline() == null) {
            stop()
            return START_NOT_STICKY
        }

        // Up front and unconditionally: Android gives a service started into
        // the foreground a few seconds to say so, and the queue's first answer
        // may take longer than that if it has to wait for a session.
        if (!goForeground(container.downloadQueue.status.value)) {
            // A denied promotion must not start/revive native work without a foreground owner.
            try { container.downloadQueue.startRefused() } finally { stop() }
            return START_NOT_STICKY
        }

        // The audio comes down the librespot session, so there has to be one.
        // Harmless when there already is: the service guards its own repeated
        // connects.
        PlaybackService.connect(this)

        container.downloadQueue.wake()
        watch()
        // Re-created after a kill, the queue works out what it still owes from
        // the store; there is nothing in the intent worth keeping.
        return START_STICKY
    }

    private fun watch() {
        if (watcher?.isActive == true) return
        watcher = scope.launch {
            container.downloadQueue.status.collectLatest { status ->
                if (!status.running) {
                    stop()
                    return@collectLatest
                }
                notify(status)
            }
        }
    }

    private fun stop() {
        watcher?.cancel()
        watcher = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        foreground = false
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android's dataSync budget expired. Queue cancellation is non-blocking and
        // preserves wanted/completed files; stopSelf must not await a native transfer.
        try { container.downloadQueue.stop() } finally { stop() }
    }

    // --------------------------------------------------------- the notification

    private fun goForeground(status: DownloadQueue.Status): Boolean {
        if (foreground) return true
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                build(status),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                } else {
                    0
                },
            )
        } catch (denied: SecurityException) {
            android.util.Log.w("DownloadService", "Foreground promotion denied", denied)
            return false
        } catch (denied: IllegalStateException) {
            // Includes ForegroundServiceStartNotAllowedException without loading an API31 type.
            android.util.Log.w("DownloadService", "Foreground promotion unavailable", denied)
            return false
        }
        foreground = true
        return true
    }

    private fun notify(status: DownloadQueue.Status) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        // Posting is allowed to fail: without the notification permission there
        // is no notification, and the download is none the worse for it.
        runCatching { manager.notify(NOTIFICATION_ID, build(status)) }
    }

    /** In the language chosen in the app: before Android 13 a service only knows the phone's (G2-50). */
    private val words get() = (application as? dev.lelonio.square.SquareApplication)?.language?.wrap(this) ?: this

    private fun build(status: DownloadQueue.Status): Notification {
        val words = this.words
        val text = when (status.waiting) {
            DownloadQueue.Waiting.WIFI -> words.getString(R.string.download_waiting_wifi)
            DownloadQueue.Waiting.NETWORK -> words.getString(R.string.download_waiting_network)
            DownloadQueue.Waiting.ENGINE -> words.getString(R.string.download_waiting_engine)
            null -> words.getString(R.string.download_progress_count, status.done, status.total)
        }

        val notificationSession = container.accountLocalData.capture()?.requestSession
        val stop = PendingIntent.getService(
            this,
            0,
            Intent(this, DownloadService::class.java).setAction(ACTION_STOP)
                .setData(android.net.Uri.parse("fluidify://download-stop/${notificationSession.orEmpty()}"))
                .putExtra(EXTRA_ACCOUNT_SESSION, notificationSession),
            PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(words.getString(R.string.downloading))
            .setContentIntent(dev.lelonio.square.ui.downloads.DownloadsPageRequest.intent(this))
            .setContentText(text)
            // Indeterminate while waiting: a bar frozen at 30% reads as a stuck
            // download, and the reason is in the text right beside it.
            .setProgress(
                status.total.coerceAtLeast(1),
                status.done,
                status.waiting != null || status.total == 0,
            )
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .addAction(0, words.getString(R.string.cancel), stop)
            .build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        // Every time and not only the first: a channel that is there keeps what the listener chose for it and takes
        // the new name, which is how it follows the app's language (B-11).
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                words.getString(R.string.downloads),
                // Low: this is a progress bar, not news. It should be findable
                // in the shade and never interrupt anything.
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setShowBadge(false)
            },
        )
    }

    companion object {
        private const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 42
        private const val EXTRA_ACCOUNT_SESSION = "local-account-session"
        private const val EXTRA_NETWORK_REVISION = "spotify-network-revision"
        private const val ACTION_STOP = "dev.lelonio.square.action.STOP_DOWNLOADS"

        /**
         * Starts working through whatever the store says is owed.
         *
         * Safe to call whenever that might have changed — adding a playlist,
         * removing one, the app starting. A service already running simply
         * wakes its queue, which was going to ask the store again anyway.
         *
         * @return whether it was asked to start: Android refuses a service in
         *   the foreground to an app that is not on screen.
         */
        fun start(context: Context): Boolean {
            val app = context.applicationContext as SquareApplication
            if (app.downloadSettings.offlineMode.value) return false
            if (!PlaybackService.accountAllowsDownloads) return false
            val access = app.accountLocalData.captureOnline() ?: return false
            val intent = Intent(context, DownloadService::class.java)
                .putExtra(EXTRA_ACCOUNT_SESSION, access.requestSession)
                .putExtra(EXTRA_NETWORK_REVISION, dev.lelonio.square.data.SpotifyNetworkPolicy.revision)
            return runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }.isSuccess
        }
    }
}
