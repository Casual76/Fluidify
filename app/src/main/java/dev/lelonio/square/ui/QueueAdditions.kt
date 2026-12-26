package dev.lelonio.square.ui

import android.content.Context
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.lelonio.square.R
import dev.lelonio.square.data.AccountLocalDataCoordinator
import dev.lelonio.square.data.CatalogTrack

/**
 * Adds [tracks] to the queue with [add], which answers how many went (null: there is nothing to say), and says it.
 * None at all has its own words, said by the intents; see i06FailureMessage.
 */
internal fun addToQueueAndSay(
    context: Context,
    accounts: AccountLocalDataCoordinator,
    tracks: List<CatalogTrack>,
    add: (List<CatalogTrack>, (Int?) -> Unit) -> Unit,
) {
    val whose = accounts.capture()?.namespace
    fun go(rest: List<CatalogTrack>): Unit = add(rest) said@{ added ->
        if (added == null) return@said
        val left = rest.drop(added)
        val gone = tracks.size - left.size
        if (left.isEmpty()) AppNotices.say(context, context.getString(R.string.wf_root_queue_added),
            FluidNotificationTone.Success, group = "queue-added")
        else if (gone > 0) AppNotices.say(context,
            context.resources.getQuantityString(R.plurals.queue_added_part, gone, gone, tracks.size),
            FluidNotificationTone.Warning, group = "queue-added",
            // Again from the first that did not go: from the top it would put the others there twice (CB-4). And only
            // for who chose them: the notice may still be there with another account in.
            retry = { if (whose == accounts.capture()?.namespace) go(left) })
    }
    go(tracks)
}
