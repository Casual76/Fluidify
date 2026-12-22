package dev.lelonio.square.auth

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dev.lelonio.square.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import android.app.PendingIntent

/** Keeps the process serving the loopback socket while Spotify is on screen. */
class SpotifyLoginKeepAlive : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val request = pendingStart
        if (request == null || request.id != intent?.getIntExtra(EXTRA_REQUEST, 0)) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val words = (application as? dev.lelonio.square.SquareApplication)?.language?.wrap(this) ?: this
        val promoted = runCatching {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, words.getString(R.string.spotify_login_in_progress), NotificationManager.IMPORTANCE_LOW),
            )
            val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(words.getString(R.string.spotify_login_in_progress))
                // Back to the app, which is waiting for the answer from the browser.
                .setContentIntent(packageManager.getLaunchIntentForPackage(packageName)?.let {
                    PendingIntent.getActivity(this, NOTIFICATION_ID, it,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                })
                .setOngoing(true)
                .setSilent(true)
                .build()
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        }.onFailure { Log.w(TAG, "Could not promote sign-in service: ${it.javaClass.simpleName}") }.isSuccess
        request.ready.complete(promoted)
        if (!promoted) stopSelf(startId)
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    companion object {
        private const val TAG = "SpotOAuth"
        private const val CHANNEL_ID = "spotify_login"
        private const val NOTIFICATION_ID = 4_301
        private const val EXTRA_REQUEST = "request"
        private data class Start(val id: Int, val ready: CompletableDeferred<Boolean> = CompletableDeferred())
        private var nextId = 0
        private var pendingStart: Start? = null

        // Called with the listener mutex held. Start while the host activity is
        // visible, and wait for promotion before handing the screen to the browser.
        // startService allows cancellation even before onStartCommand is delivered.
        internal suspend fun <T> whileSigningIn(context: Context, block: suspend () -> T): T =
            withContext(Dispatchers.Main.immediate) {
                val request = Start(++nextId)
                val intent = Intent(context, SpotifyLoginKeepAlive::class.java).putExtra(EXTRA_REQUEST, request.id)
                pendingStart = request
                try {
                    val started = runCatching { context.startService(intent) }.onFailure {
                        Log.w(TAG, "Could not start sign-in service: ${it.javaClass.simpleName}")
                    }.getOrNull()
                    if (started != null && withTimeoutOrNull(2_500) { request.ready.await() } != true) {
                        Log.w(TAG, "Sign-in service did not reach the foreground")
                    }
                    block()
                } finally {
                    pendingStart = null
                    context.stopService(intent)
                }
            }
    }
}
