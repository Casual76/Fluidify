package dev.lelonio.square.playback

import androidx.media3.common.Player

/**
 * What swiping the app out of the recents does to the music (R10, from Square
 * 951f8bf1 by Lelonio).
 *
 * The rule of this app is that the gesture stops it: a player that goes on after
 * its app has been dismissed is a player the gesture did not reach. With the
 * setting on (off by default) music that is playing goes on instead, whichever
 * player has it: librespot, the phone's own files, a video, or Soloist. The
 * notification is still there to stop it.
 *
 * "Playing" includes a moment of buffering with play wanted, a skip made just
 * before the swipe: the song the listener chose is on its way, and the gesture
 * taking it away is exactly what the setting is for. Paused music has nothing to
 * keep, and the service goes as it always did.
 */
internal object KeepPlayingOnClose {
    fun keepsService(settingOn: Boolean, playWhenReady: Boolean, playbackState: Int): Boolean =
        settingOn && playWhenReady &&
            (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING)
}
