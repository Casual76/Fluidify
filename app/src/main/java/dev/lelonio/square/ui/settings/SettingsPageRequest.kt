// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.settings

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A request, from outside the settings, to open them on one of their pages: the watch's notifications
 * ([WatchPageRequest]), and the way from the statistics to the switch that records the plays (F-24).
 *
 * A value the settings screen takes and clears, not an argument threaded through the activity and the
 * navigation: the screen may not exist yet when it is asked for (it is composed once the route is reached),
 * and a request made before then is still there when it is.
 */
internal object SettingsPageRequest {
    private val _pending = MutableStateFlow<SettingsPage?>(null)
    val pending: StateFlow<SettingsPage?> = _pending.asStateFlow()

    fun request(page: SettingsPage) {
        _pending.value = page
    }

    fun consume() {
        _pending.value = null
    }
}
