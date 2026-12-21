// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player

/**
 * The one way in for a list somebody chose (R-1, R-2 and R-13, 21/12).
 *
 * Which player can play it is decided first ([ensure], the service's
 * `ensurePlayerFor`), then the list goes to the player that is there
 * afterwards ([live]). The app, the car and an assistant come through Media3,
 * which asks [ensure] in `onSetMediaItems` and loads the list itself; the
 * watch, the radio and the widget come through here. Written on the player
 * that happened to be there, a playlist chosen on the watch went to the player
 * of the phone's files, which cannot open it, and the watch was told «done».
 *
 * @return whether the player took the list, on the song chosen.
 */
internal suspend fun playSelection(
    ensure: suspend (String?) -> Unit,
    live: () -> Player?,
    items: List<MediaItem>,
    start: Int,
    positionMs: Long = 0L,
    shuffle: Boolean? = null,
): Boolean {
    val chosen = items.getOrNull(start) ?: return false
    ensure(chosen.mediaId)
    val player = live() ?: return false
    if (!player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) return false
    player.setMediaItems(items, start, positionMs)
    shuffle?.let { player.shuffleModeEnabled = it }
    player.prepare()
    player.play()
    return player.currentMediaItem?.mediaId == chosen.mediaId
}
