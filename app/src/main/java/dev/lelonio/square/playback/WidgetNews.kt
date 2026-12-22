// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player

/**
 * The home screen, which cannot ask.
 *
 * A widget is drawn by the launcher's process out of state the system stored, possibly long after this one has died,
 * so the only way for it to be right is for whatever knows the truth to write it down first. These are every moment
 * the truth changes: a different song, playing or not, the queue arriving or emptying, and a place in the song nobody
 * waited for, since the card counts by itself from the last one it was told.
 */
internal class WidgetNews(private val push: () -> Unit) : Player.Listener {
    override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = push()

    override fun onIsPlayingChanged(isPlaying: Boolean) = push()

    // Whatever moved it. A seek made on another device is no seek to Media3, which works the reason out from where the
    // position was, and calls it «internal»: the card went on counting from the old place until the next song (B-10).
    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) = push()

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = push()
}
