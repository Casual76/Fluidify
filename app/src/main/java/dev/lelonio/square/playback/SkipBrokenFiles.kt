// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player

/**
 * A file of the phone's that is gone, or that cannot be read, does not take the
 * rest of the list with it (R-18, 21/12): the next one plays, and [onSkipped]
 * says so, once for a run of them. Only while music is wanted, and not for ever:
 * after [LIMIT] files in a row the fault is somewhere else, and the player stays
 * where it stopped.
 */
internal class SkipBrokenFiles(private val player: Player, private val onSkipped: () -> Unit) : Player.Listener {
    private var broken = 0

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) broken = 0
    }

    override fun onPlayerError(error: PlaybackException) {
        if (!player.playWhenReady) return
        android.util.Log.w("PlaybackService", "a file could not be played: ${error.errorCodeName}")
        if (broken == 0) onSkipped()
        val timeline = player.currentTimeline
        val here = player.currentMediaItemIndex
        // The next one even on «repeat one»: the same file would fail again.
        val mode = if (player.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else player.repeatMode
        val next = if (here in 0 until timeline.windowCount)
            timeline.getNextWindowIndex(here, mode, player.shuffleModeEnabled) else C.INDEX_UNSET
        if (next == C.INDEX_UNSET || next == here || ++broken >= LIMIT) {
            broken = 0
            player.pause()
            return
        }
        player.seekTo(next, 0L)
        player.prepare()
    }

    companion object { const val LIMIT = 10 }
}
