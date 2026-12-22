package dev.pampa.fluidify.wear.standalone

import androidx.annotation.StringRes
import dev.pampa.fluidify.wear.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The music wanted from the watch's own player does not come, or has been given up on: what is said
 * of it, in the phone's words (its NetworkWait). Told by [WatchPlaybackService] what the player is
 * doing, and by [LocalControls] when the waiting ends with nothing heard.
 */
class WatchWait {
    /** The wait that ended by its limit: said until a Play, or another song. */
    private class GaveUp(val song: String?, @StringRes val words: Int)

    private val _words = MutableStateFlow<Int?>(null)

    /** The line to say, or null. */
    val words: StateFlow<Int?> = _words.asStateFlow()

    private var gaveUp: GaveUp? = null
    private var online = true

    fun update(wanted: Boolean, waits: Boolean, online: Boolean, song: String?) {
        this.online = online
        gaveUp = gaveUp?.takeIf { !wanted && it.song == song }
        _words.value = gaveUp?.words ?: when {
            !waits -> null
            online -> R.string.rete_brano_riprovo
            else -> R.string.rete_in_attesa
        }
    }

    fun giveUp(song: String?) {
        val network = _words.value?.let { it == R.string.rete_in_attesa } ?: !online
        val ended = GaveUp(song, if (network) R.string.rete_non_tornata else R.string.rete_brano_non_caricato)
        gaveUp = ended
        _words.value = ended.words
    }

    /** The service is gone: nothing is being waited for any more; how the last wait ended stays. */
    fun stop() {
        _words.value = gaveUp?.words
    }

    /** The watch is not the player any more. */
    fun forget() {
        gaveUp = null
        _words.value = null
    }
}
