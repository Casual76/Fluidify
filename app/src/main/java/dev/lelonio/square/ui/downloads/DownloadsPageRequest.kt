// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.downloads

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import dev.lelonio.square.ui.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The library, open on what is on the phone: what a press on the downloads' notification asks for (G2-27).
 *
 * A page of the library and not a route of its own, so it is asked for as the Watch page is
 * ([dev.lelonio.square.ui.settings.WatchPageRequest]): a flag beside the navigation, set before the library
 * may exist and still there when it does.
 */
internal object DownloadsPageRequest {
    const val ACTION = "dev.pampa.fluidify.DOWNLOADS"

    private val _pending = MutableStateFlow(false)
    val pending: StateFlow<Boolean> = _pending.asStateFlow()

    fun request() { _pending.value = true }

    fun consume() { _pending.value = false }

    /** What the notification does when it is pressed. */
    fun intent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, REQUEST,
        Intent(context, MainActivity::class.java).setAction(ACTION),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private const val REQUEST = 2112
}
