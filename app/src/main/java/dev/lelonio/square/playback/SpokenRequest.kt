// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import androidx.media3.common.MediaItem
import dev.lelonio.square.data.RemoteConnect
import kotlinx.coroutines.CancellationException

/**
 * Music asked for by name, from an assistant or a car: it has to be looked for first, and the listener may decide
 * something else before it is found. A pause, a skip, another device for the music: whatever it is came later, and it
 * is what counts. Another list chosen meanwhile is [QueueSelection]'s to tell.
 *
 * Made when the words arrive, and asked again before the music is touched. On the main thread, as the session is.
 */
internal class SpokenRequest(
    /** The Play and Pause that whoever said the words sent behind them, before anything else was decided. */
    private var behind: Int = 0,
) {
    private val said = decisions
    private val known = RemoteConnect.projection.value.permit != null
    private val device = elsewhere()

    /**
     * The device counts only for whoever knew it when the words came: in an app that has just started, a speaker left
     * on at home is heard of a moment later, and nobody has chosen it now.
     */
    val stands: Boolean get() = said == decisions && (!known || elsewhere().let { it == null || it == device })

    fun requireStanding() {
        if (!stands) throw CancellationException("The listener has decided otherwise since")
    }

    /** Another of [behind], as it arrives: it waits for its turn. */
    fun pressed() { if (stands) behind++ }

    /**
     * Lets go of words that are not wanted any more, by [refuse]. A controller of Media3's sends the title, «get ready»
     * and Play all together, and the last two wait for the first to be answered: it was refused, they went on all the
     * same, and the music that had just been paused started again. They have their turn inside [refuse], and there the
     * Play that came with the words goes nowhere. One pressed after the decision is another thing, and plays.
     */
    fun letGo(refuse: () -> Unit) {
        leaving = this
        try { refuse() } finally { leaving = null }
    }

    companion object {
        private var leaving: SpokenRequest? = null

        /** Whether what the player is being asked for came with words that are being let go of. */
        val leftOver: Boolean get() = leaving.let { it != null && it.behind > 0 }

        /** A Play or a Pause has its turn: whether it was one of those. */
        fun turn(): Boolean = leftOver.also { if (it) leaving!!.behind-- }

        @Volatile private var decisions = 0L

        /** Told by the session's own player, for what is pressed anywhere, and by whoever sends the music to a device. */
        fun decided() { decisions++ }

        private fun elsewhere(): String? = RemoteConnect.projection.value.takeIf { it.elsewhere }?.activeDeviceId
    }
}

private const val QUEUE_AS_IT_IS = "sq/queue-as-it-is"

/**
 * «Play some music», with a queue already there: the answer is that very queue, untouched. Handed back song by song it
 * would be loaded again, and taken from the device it is playing on. [I05PlaybackIntentPlayer] lets this one go by, and
 * Media3, that knows whether it was asked to play or only to get ready, does the rest.
 */
internal val QueueAsItIs: List<MediaItem> = listOf(MediaItem.Builder().setMediaId(QUEUE_AS_IT_IS).build())

internal val List<MediaItem>.isQueueAsItIs: Boolean get() = singleOrNull()?.mediaId == QUEUE_AS_IT_IS
