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
 * Made when the words arrive, and asked again before the music is touched.
 */
internal class SpokenRequest {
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

    companion object {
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
