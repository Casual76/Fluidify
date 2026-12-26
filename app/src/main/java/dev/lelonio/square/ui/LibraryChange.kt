// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import android.content.Context
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationAction
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationResult
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.lelonio.square.R
import dev.lelonio.square.ui.components.CollectionKind

/** What an open page knows of itself that a tile of it does not; see `collectionContextActions`. */
internal class CollectionPageActions(
    /** Kept in the library, or followed; null while nobody has said. */
    val saved: Boolean?,
    val mine: Boolean?,
    /** Null until the whole list has arrived. */
    val onQueue: (() -> Unit)?,
    val onAddAll: (() -> Unit)?,
)

/**
 * Keeps a playlist, an album or an artist, or lets it go, and says how it went.
 *
 * Taking something out can be put back, so it is done at once and offered back with «Undo», without a
 * question first (the rule of F-15). A refusal is said: the entry used to fail without a word (F-11).
 */
internal suspend fun changeLibrary(
    context: Context,
    notifications: FluidNotificationHostState,
    uri: String,
    name: String,
    keep: Boolean,
    /** Null when nobody knows how it went, which has been said. */
    change: suspend (keep: Boolean) -> Boolean?,
) {
    val group = "library-change:$uri"
    val failed = { AppNotices.notification(context.getString(R.string.action_failed), FluidNotificationTone.Warning, group) }
    when (change(keep)) {
        true -> Unit
        false -> { notifications.show(failed()); return }
        null -> return
    }
    val title = name.ifBlank { context.getString(R.string.unnamed) }
    val artist = CollectionKind.of(uri) == CollectionKind.ARTIST
    if (keep) {
        val said = context.getString(if (artist) R.string.artist_now_followed else R.string.library_now_in, title)
        notifications.show(AppNotices.notification(said, FluidNotificationTone.Success, group))
        return
    }
    val said = context.getString(if (artist) R.string.artist_no_longer_followed else R.string.library_no_longer_in, title)
    if (notifications.offerUndo(context, said, group) && change(true) == false) notifications.show(failed())
}

/** A notice with «Undo», five seconds long; true when it was taken. */
internal suspend fun FluidNotificationHostState.offerUndo(context: Context, message: String, group: String): Boolean =
    offer(message, context.getString(R.string.undo), FluidNotificationTone.Info, group)

/** Something that did not work, with «Try again» on it; true when it was taken. */
internal suspend fun FluidNotificationHostState.offerRetry(context: Context, message: String, group: String): Boolean =
    offer(message, context.getString(R.string.retry), FluidNotificationTone.Warning, group)

internal suspend fun FluidNotificationHostState.offer(
    message: String, action: String, tone: FluidNotificationTone, group: String,
): Boolean = showForResult(FluidNotification(
    id = "$group-" + java.util.UUID.randomUUID(),
    title = "",
    message = message,
    tone = tone,
    inlineActions = listOf(FluidNotificationAction(action) {}),
    durationMillis = 5_000,
    replaceGroup = group,
)) is FluidNotificationResult.ActionPerformed
