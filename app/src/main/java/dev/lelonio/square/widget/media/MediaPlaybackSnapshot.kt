/*
 * Ported from Pampa Widgets (com.pampa.widgets.widget.media), the same author's widget app.
 *
 * Kept as close to its source as the move allows, so a fix there can be diffed in here. What
 * changed is where the music comes from: that app reads whatever session is playing through a
 * notification listener, because it is a widget for other people's players. This one *is* the
 * player, so the snapshot is handed to it by the playback service and there is no listener, no
 * permission and no package to resolve.
 */
package dev.lelonio.square.widget.media

import android.graphics.Bitmap
import dev.lelonio.square.playback.NetworkWait

enum class MediaPlaybackAvailability {
  PermissionRequired,
  AppMissing,
  NoSession,
  Active,
}

enum class MediaControlAction {
  /** What the button said when it was pressed: by the time it lands the music may have stopped, or started, by itself. */
  Play,
  Pause,
  /** The button of a card drawn by a version before 3.0.2, until it is drawn again. */
  TogglePlayPause,
  Next,
  Previous,
}

data class MediaPlaybackSnapshot(
  val availability: MediaPlaybackAvailability,
  val title: String = "",
  val artist: String = "",
  val album: String = "",
  val mediaId: String = "",
  val sourceLabel: String = "",
  val packageName: String = "",
  val isPlaying: Boolean = false,
  val canPlayPause: Boolean = false,
  val canSkipNext: Boolean = false,
  val canSkipPrevious: Boolean = false,
  val artwork: Bitmap? = null,
  val artworkUri: String = "",
  val artworkKey: String = "",
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val lastPositionUpdateTimeMs: Long = 0L,
  val playbackSpeed: Float = 0f,
  val isFromCache: Boolean = false,
  val isBuffering: Boolean = false,
  val positionKnown: Boolean = true,
  /** What the music is waited for, or why it is not any more: said in the place of «loading», or of «paused» (B-20). */
  val wait: NetworkWait.Line? = null,
) {
  /** The song is going, and with it whatever counts its seconds. Not while it is being fetched. */
  val clockRuns: Boolean get() = isPlaying && !isBuffering && playbackSpeed > 0f

  /** The same song further on, at [nowMs] on the system's clock. */
  fun at(nowMs: Long): MediaPlaybackSnapshot {
    if (!clockRuns) return this
    val gone = ((nowMs - lastPositionUpdateTimeMs).coerceAtLeast(0L) * playbackSpeed).toLong()
    val end = durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
    return copy(positionMs = (positionMs + gone).coerceAtMost(end), lastPositionUpdateTimeMs = nowMs)
  }

  /** How long until the song's end at [nowMs], in the phone's time and not in the song's; for ever when nobody knows. */
  fun leftAt(nowMs: Long): Long {
    if (durationMs <= 0L || playbackSpeed <= 0f) return Long.MAX_VALUE
    return kotlin.math.ceil((durationMs - at(nowMs).positionMs).coerceAtLeast(0L) / playbackSpeed.toDouble()).toLong()
  }

  /** Stable identity used to reject late artwork and cache entries from another track. */
  val trackKey: String
    get() {
      val packagePart = packageName.identityPart()
      val mediaPart = mediaId.identityPart()
      if (packagePart.isNotBlank() && mediaPart.isNotBlank()) {
        return "$packagePart|id:$mediaPart"
      }
      val titlePart = title.identityPart()
      val artistPart = artist.identityPart()
      val albumPart = album.identityPart()
      if (packagePart.isBlank() && titlePart.isBlank() && artistPart.isBlank()) return ""
      return "$packagePart|track:$titlePart|$artistPart|$albumPart"
    }
}

private fun String.identityPart(): String =
  trim().lowercase().replace(Regex("\\s+"), " ")
