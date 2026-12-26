// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.downloads

import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.AccountLocalDataCoordinator
import dev.lelonio.square.ui.AppNotices
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** A failed tap belongs to the account that made it. Never show raw storage errors to the next one. */
internal fun CoroutineScope.launchDownloadChange(
    app: SquareApplication,
    access: AccountLocalDataCoordinator.Access,
    change: suspend () -> Unit,
) = launch {
    if (!app.accountLocalData.isCurrent(access)) return@launch
    try {
        change()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        if (app.accountLocalData.isCurrent(access)) {
            AppNotices.say(app, app.words.getString(R.string.action_failed_retry), FluidNotificationTone.Warning)
        }
    }
}
