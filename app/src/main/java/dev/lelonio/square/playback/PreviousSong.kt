// SPDX-License-Identifier: GPL-3.0-or-later
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.lelonio.square.playback

import androidx.media3.common.Player

/**
 * «Previous» as the app's own button does it (G2-31): the song before, or this one from its start when there is none.
 *
 * One answer for the card, for its command and for whoever draws the button. The start is asked for with whichever
 * of the two commands the player has: the built-in one can be wound and does not declare a default place, Soloist
 * and a video declare both, and the card asked only for the second and stayed out on the first song of every queue
 * (B-6).
 */
internal object PreviousSong {
    fun available(player: Player): Boolean = player.mediaItemCount > 0 && command(player) != null

    /** False when there was nothing to go back to, and nothing was asked. */
    fun go(player: Player): Boolean {
        if (player.mediaItemCount == 0) return false
        when (command(player)) {
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> player.seekToPreviousMediaItem()
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM -> player.seekTo(0L)
            Player.COMMAND_SEEK_TO_DEFAULT_POSITION -> player.seekToDefaultPosition()
            else -> return false
        }
        return true
    }

    private fun command(player: Player): Int? =
        (if (player.hasPreviousMediaItem() || player.showsAnotherDevice) listOf(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        else listOf(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_DEFAULT_POSITION))
            .firstOrNull(player::isCommandAvailable)
}

/** «Next», with the same answer for whoever draws it and whoever presses it. */
internal object NextSong {
    fun available(player: Player): Boolean = player.mediaItemCount > 0 &&
        player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) &&
        (player.hasNextMediaItem() || player.showsAnotherDevice)

    /** False when there was nothing to go on to, and nothing was asked. */
    fun go(player: Player): Boolean = available(player).also { if (it) player.seekToNextMediaItem() }
}

/**
 * The music is on another device, a speaker or a PC, and this player only shows it. What comes before and after is that
 * device's to know: some publish the song they are on and no list, and the two buttons went by the list. The app's own
 * always ask the device ([PlaybackTransport]), and so does the player here, with or without a song to go to.
 */
private val Player.showsAnotherDevice: Boolean get() {
    var player = this
    while (player is androidx.media3.common.ForwardingPlayer) player = player.wrappedPlayer
    return (player as? LibrespotPlayer)?.isRemotePlayback == true
}
