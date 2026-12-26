package dev.pampa.fluidify.wear.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Something the watch asks the phone to do.
 *
 * Every command is fire-and-acknowledge: the watch applies it to its own copy of
 * the state at once, so the button answers the finger, and the phone's
 * [CommandAck] confirms it or takes it back. Values are absolute wherever they
 * can be (a position, a volume level, a shuffle state) rather than deltas, so a
 * command delivered twice does no harm.
 */
@Serializable
sealed interface Command {

    @Serializable @SerialName("play")
    data object Play : Command

    @Serializable @SerialName("pause")
    data object Pause : Command

    @Serializable @SerialName("toggle")
    data object TogglePlay : Command

    @Serializable @SerialName("next")
    data object Next : Command

    @Serializable @SerialName("prev")
    data object Previous : Command

    @Serializable @SerialName("seek")
    data class SeekTo(val positionMs: Long) : Command

    @Serializable @SerialName("shuffle")
    data class SetShuffle(val enabled: Boolean) : Command

    @Serializable @SerialName("repeat")
    data class SetRepeat(val mode: RepeatMode) : Command

    @Serializable @SerialName("like")
    data class SetLiked(val uri: String, val liked: Boolean) : Command

    /** [level] is 0..1. [deviceId] null means whatever is playing now. */
    @Serializable @SerialName("vol")
    data class SetVolume(val level: Float, val deviceId: String? = null) : Command

    @Serializable @SerialName("playctx")
    data class PlayContext(
        val contextUri: String,
        val startTrackUri: String? = null,
        val shuffle: Boolean = false,
        val label: String = "",
    ) : Command

    @Serializable @SerialName("playidx")
    data class PlayQueueIndex(val index: Int, val uri: String) : Command

    @Serializable @SerialName("enqueue")
    data class AddToQueue(val uri: String) : Command

    @Serializable @SerialName("radio")
    data class StartRadio(val seedUri: String) : Command

    @Serializable @SerialName("transfer")
    data class Transfer(val deviceId: String) : Command

    /** Adds [trackUri] at the end of [playlistUri], one of the account's own playlists. */
    @Serializable @SerialName("add-to-playlist")
    data class AddToPlaylist(val playlistUri: String, val trackUri: String) : Command

    /** Pins (or unpins) a playlist to the top of the library, on the phone and so on the watch. */
    @Serializable @SerialName("pin")
    data class SetPinned(val uri: String, val pinned: Boolean) : Command

    /** Exactly one of the three: [minutes], [atTrackEnd] or [cancel]. */
    @Serializable @SerialName("sleep")
    data class SleepTimer(
        val minutes: Int? = null,
        val atTrackEnd: Boolean = false,
        val cancel: Boolean = false,
    ) : Command
}

@Serializable
data class CommandEnvelope(
    val id: Long,
    val command: Command,
    val accountSession: String? = null,
)

@Serializable
data class CommandAck(
    val id: Long,
    val ok: Boolean,
    val error: String? = null,
    /** The first snapshot seq that already reflects this command, when there is one. */
    val appliedSeq: Long? = null,
    val sentAtEpochMs: Long = 0,
)

/**
 * The reasons a command can fail, as [CommandAck.error] carries them.
 *
 * The watch turns each into a sentence on its screen, so an unknown one still shows something
 * ("did not work") rather than nothing — which is what a silent failure looked like before.
 */
object AckErrors {
    /** The phone could not be reached, or did not answer in time. Never sent by a phone. */
    const val UNREACHABLE = "unreachable"

    /** The phone is there, but its Fluidify is too old for this. Never sent by a phone. */
    const val PHONE_OUTDATED = "phone-outdated"

    /** The phone is there, and nobody is signed in on it. Never sent by a phone. */
    const val PHONE_SIGNED_OUT = "phone-signed-out"

    /** The phone's player could not be started. */
    const val PHONE_UNAVAILABLE = "phone-unavailable"

    /** The phone's player is still running while its control channel reconnects. */
    const val CONTROLS_RECONNECTING = "controls-reconnecting"

    /** The device did not take the playback. */
    const val TRANSFER = "transfer"

    /** Nothing loaded to skip in (the account's last song, not playing anywhere). */
    const val NOTHING_TO_SKIP = "nothing-to-skip"

    /** The last song of a queue that does not repeat: there is no next. */
    const val END_OF_QUEUE = "end-of-queue"

    /** A radio could not be made from this song. */
    const val RADIO = "radio"

    /** The heart could not be set. */
    const val LIKE = "like"

    /** The track could not be added to the playlist (not the account's, or the write failed). */
    const val PLAYLIST = "playlist"

    /**
     * The track was sent to the playlist and nobody said whether it went in: neither "added" nor "not added" would be
     * true. As with [QUEUE_UNCONFIRMED], a watch from before it says "did not work", the text for a reason it does not know.
     */
    const val PLAYLIST_UNCONFIRMED = "playlist-unconfirmed"

    /** The playlist or album could not be played. */
    const val CONTEXT = "context"

    const val NOT_FOUND = "not-found"
    const val EMPTY = "empty"
    const val NOT_IN_QUEUE = "not-in-queue"

    /** The song was not queued: the phone is playing its own files, whose queue takes no others. */
    const val QUEUE_SOURCE = "queue-source"

    /**
     * The song was sent and nobody said whether it went in, in time or at all: neither "added" nor
     * "not added" would be true. A watch from before it says "did not work", as for any reason it
     * does not know, and has no button that asks.
     */
    const val QUEUE_UNCONFIRMED = "queue-unconfirmed"

    /**
     * A command (or question) this phone does not know: a newer watch's, whose type was never
     * registered here, or one whose fields it cannot read. Answered at once with this, from the
     * envelope's id alone, so the watch says "the phone cannot do that" and does not wait out its
     * timeout and call the phone unreachable.
     */
    const val UNSUPPORTED = "unsupported"

    /** A sleep timer asked for with none of its three settings. */
    const val BAD_TIMER = "bad-timer"

    /**
     * Something went wrong on the phone that the watch could do nothing about. The cause stays in
     * the phone's log: an exception's own message has no business crossing to another device
     * (it can carry a path, a URI or a token).
     */
    const val INTERNAL = "internal"
}

