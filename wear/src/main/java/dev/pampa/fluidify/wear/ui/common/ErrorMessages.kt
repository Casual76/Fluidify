package dev.pampa.fluidify.wear.ui.common

import androidx.annotation.StringRes
import dev.pampa.fluidify.wear.R
import dev.pampa.fluidify.wear.playback.ActivePlayback
import dev.pampa.fluidify.wear.protocol.AckErrors

/**
 * The sentence for a command that failed, from the reason the phone (or the watch's own player)
 * gave. Every reason says something, an unknown one included: a failure nobody sees is how the
 * radio button seemed to do nothing at all.
 */
object ErrorMessages {

    @StringRes
    fun textFor(code: String): Int = when (code) {
        AckErrors.UNREACHABLE -> R.string.error_unreachable
        AckErrors.PHONE_OUTDATED -> R.string.phone_outdated
        AckErrors.PHONE_SIGNED_OUT -> R.string.engine_needs_phone
        AckErrors.PHONE_UNAVAILABLE -> R.string.error_phone_unavailable
        AckErrors.CONTROLS_RECONNECTING -> R.string.error_controls_reconnecting
        AckErrors.TRANSFER -> R.string.error_transfer
        AckErrors.INTERNAL -> R.string.error_command_unconfirmed
        AckErrors.NOTHING_TO_SKIP -> R.string.error_nothing_to_skip
        AckErrors.END_OF_QUEUE -> R.string.error_end_of_queue
        AckErrors.RADIO -> R.string.error_radio
        AckErrors.LIKE -> R.string.error_like
        AckErrors.PLAYLIST -> R.string.error_playlist
        AckErrors.PLAYLIST_UNCONFIRMED -> R.string.orologio_playlist_unconfirmed
        ActivePlayback.NO_OUTPUT -> R.string.error_no_output
        ActivePlayback.ENGINE_NEEDS_PHONE -> R.string.engine_needs_phone
        ActivePlayback.ENGINE_SIGNED_OUT -> R.string.engine_signed_out
        ActivePlayback.ENGINE_PREMIUM -> R.string.engine_premium
        ActivePlayback.ENGINE_FAILED -> R.string.engine_failed
        ActivePlayback.KEY_REFUSED -> R.string.key_refused
        ActivePlayback.KEY_REFUSED_ACCOUNT -> R.string.key_refused_account
        ActivePlayback.NOTHING_PLAYABLE -> R.string.rete_brani_non_disponibili
        ActivePlayback.MUSIC_ELSEWHERE -> R.string.orologio_music_elsewhere
        ActivePlayback.NOT_ON_WATCH -> R.string.error_not_on_watch
        AckErrors.CONTEXT, AckErrors.EMPTY -> R.string.error_context
        AckErrors.NOT_FOUND -> R.string.error_not_found
        AckErrors.NOT_IN_QUEUE -> R.string.error_not_in_queue
        AckErrors.QUEUE_SOURCE -> R.string.orologio_queue_source
        AckErrors.QUEUE_UNCONFIRMED -> R.string.orologio_queue_unconfirmed
        else -> R.string.error_generic
    }
}
