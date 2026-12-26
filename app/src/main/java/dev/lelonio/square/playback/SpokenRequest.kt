// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import android.os.SystemClock
import androidx.media3.common.MediaItem
import dev.lelonio.square.data.RemoteConnect
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Music asked for by name, from an assistant or a car, that has to be looked for first. There is one rule: the words
 * stand until the listener decides something else. A pause, a skip, another place in the song, another list, another
 * device, the headphones taken off: from anywhere, and from when it is asked for, whenever it is then done. A call that
 * interrupts the music is nobody's decision, and a Play is one only for a device that is not this phone: see [pressed].
 *
 * One at a time, as there is one listener. On the main thread.
 */
internal class SpokenRequest(
    /** Who gave the words to the session: the Play they send behind them is for what is found. Null when nobody will. */
    private val from: Any? = null,
) {
    private val known = RemoteConnect.projection.value.permit != null
    private val device = elsewhere()

    /** That Play. Until it comes the songs are only to be got ready. */
    private val play = CompletableDeferred<Unit>()

    /** The last Play was somebody else's, for the music that is there until the songs take its place. */
    private val others = MutableStateFlow(false)

    /** Whether the songs are to be heard as they come. */
    val wanted: Boolean get() = play.isCompleted || others.value

    /** Until when that Play is waited for, by the clock: a timer stands still while the phone sleeps. */
    private var until = Long.MAX_VALUE

    init { current?.end(); current = this }

    /**
     * The device counts only for whoever knew it when the words came: in an app that has just started, a speaker left
     * on at home is heard of a moment later, and nobody has chosen it now.
     */
    val stands: Boolean get() = current === this && (play.isCompleted || SystemClock.elapsedRealtime() < until) &&
        (!known || elsewhere().let { it == null || it == device })

    fun requireStanding() {
        if (!stands) throw CancellationException("The listener has decided otherwise since")
    }

    /**
     * Waits for a Play that is for them: theirs, or anybody else's as soon as the music is known to be on this phone.
     * False when there is none in [limitMs].
     */
    suspend fun awaitPlay(limitMs: Long): Boolean {
        until = SystemClock.elapsedRealtime() + limitMs
        return withTimeoutOrNull(limitMs) {
            // Never there and then: it may be a pause, that ends all this when it is done; see [pressed].
            val anybodys = launch(Dispatchers.Main) {
                combine(others, RemoteConnect.projection) { pressed, music ->
                    pressed && music.permit != null && !music.elsewhere && stands
                }.first { it }
                play.complete(Unit)
            }
            play.await()
            anybodys.cancel()
        } != null
    }

    fun end() {
        if (current === this) current = null
        play.cancel()
    }

    companion object {
        private var current: SpokenRequest? = null
        private val heard = ThreadLocal<Boolean>()

        /** For what is done now and was asked for before, like what waited its turn behind a slow speaker: it has counted. */
        val Heard: CoroutineContext = heard.asContextElement(true)

        /** Something else is decided. [by] is said where it may be whoever gave the words, and is not to count against them. */
        fun decided(by: Any? = null) {
            if (heard.get() != true) current?.takeIf { by == null || by != it.from }?.end()
        }

        /**
         * A Play comes from [by]; or a pause, where nobody can tell yet, and that one is counted when it is done. With the
         * music on another device it is for that device, and decides. Here it starts what there is and takes nothing
         * back: whoever presses Play wants music, and the title was asked for. In a car the words may come from one app
         * and the Play from another.
         */
        fun pressed(by: Any) {
            if (elsewhere() != null) decided(by)
            current?.run { others.value = by != from }
        }

        /** Whether what reaches the player now is for words still being looked for, and not for the music that is there. */
        val waiting: Boolean get() = current?.run { from != null && !others.value && stands } == true && heard.get() != true

        /** A Play: whether it is for them. */
        fun plays(): Boolean = waiting.also { if (it) current?.play?.complete(Unit) }

        private fun elsewhere(): String? = RemoteConnect.projection.value.takeIf { it.elsewhere }?.activeDeviceId
    }
}

private const val QUEUE_AS_IT_IS = "sq/queue-as-it-is"

/**
 * What the session answers to words: the queue that is there, untouched. Handed back song by song it would be loaded
 * again, and taken from the device it is playing on. [I05PlaybackIntentPlayer] lets this one go by, and Media3, that
 * knows whether it was asked to play or only to get ready, does the rest.
 */
internal val QueueAsItIs: List<MediaItem> = listOf(MediaItem.Builder().setMediaId(QUEUE_AS_IT_IS).build())

internal val List<MediaItem>.isQueueAsItIs: Boolean get() = singleOrNull()?.mediaId == QUEUE_AS_IT_IS
