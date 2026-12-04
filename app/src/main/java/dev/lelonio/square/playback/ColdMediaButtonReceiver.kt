@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import android.content.Context
import android.content.Intent
import androidx.media3.session.MediaButtonReceiver
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.PlaybackStore

/** Media3 starts a foreground service only when there is a queue this account can resume. */
class ColdMediaButtonReceiver internal constructor(private val hasAccount: (Context) -> Boolean) :
    MediaButtonReceiver() {

    constructor() : this(::hasAccountAccess)

    override fun shouldStartForegroundService(context: Context, intent: Intent): Boolean {
        if (PlaybackStore(context).load() == null || !hasAccount(context)) return false
        // The service and receiver are in the same process. Only this admitted broadcast
        // can ask for the temporary foreground notification while playback starts.
        intent.putExtra(EXTRA_RECEIPT, receipt)
        return true
    }

    companion object {
        private const val EXTRA_RECEIPT = "dev.lelonio.square.COLD_MEDIA_BUTTON_RECEIPT"
        private val receipt = java.util.UUID.randomUUID().toString()

        internal fun admitted(intent: Intent?): Boolean =
            intent?.action == Intent.ACTION_MEDIA_BUTTON && intent.getStringExtra(EXTRA_RECEIPT) == receipt

        internal fun hasAccountAccess(context: Context): Boolean = runCatching {
            val app = context.applicationContext as SquareApplication
            PlaybackService.accountAllowsDownloads && app.spotifySignedIn && app.accountLocalData.capture() != null
        }.getOrDefault(false)
    }
}
