package dev.lelonio.square.playback

/**
 * What the shared player needs to know about the app it runs in.
 *
 * Implemented by the phone's Application and the watch's. The player used to
 * cast its context to the phone's Application to read one setting; in :core it
 * asks this instead, so the same player can run on a watch.
 */
interface CoreHost {

    /**
     * Whether the listener left the streaming quality on automatic. Only then
     * may the player step the bitrate down and up with the connection
     * ([BandwidthWatch]); a fixed choice is the listener's to make.
     */
    val qualityIsAutomatic: Boolean

    /**
     * Spotify is refusing the keys songs need to play (C18), said once for a
     * run of refusals. [accountWide] when it has refused this account every key
     * since the app started, where waiting will not help. The player has no
     * words of its own; the app says it, the way it says its other playback
     * errors. Nothing by default.
     */
    fun onPlaybackRefused(accountWide: Boolean) {}

    /**
     * The music has stopped because the songs left are not to be had with this
     * account, one after the other: said, or the button goes back to play for
     * no reason anybody can see (C-3). Nothing by default.
     */
    fun onNothingPlayable() {}

    /**
     * Play was pressed and went nowhere: the player holds nothing and the music is on another
     * device, which keeps it. The button goes back to play; an app whose screen does not show
     * that device says why. Nothing by default.
     */
    fun onMusicKeptElsewhere() {}
}

/** The three bitrates Spotify offers this client, in kbps. */
object BitrateSteps {
    const val HIGH = 320
    const val MEDIUM = 160
    const val LOW = 96
}
