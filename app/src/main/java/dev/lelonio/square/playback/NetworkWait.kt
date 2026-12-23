// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import androidx.annotation.StringRes
import dev.lelonio.square.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The listener wants music, there is none to be heard, and what is missing is
 * the network: «In attesa della rete» (`R.string.rete_in_attesa`). Alessio,
 * 21/12: a song that is not on the phone waits and starts again by itself.
 *
 * An object, as [OfflineMode]: written by the service alone, read by whoever
 * shows a player. True only while the service means to start the music again;
 * a pause makes it false at once.
 */
object NetworkWait {
    /** What keeps the music the listener wants from coming. */
    enum class Missing {
        /** The network, by Android's word: «In attesa della rete». */
        NETWORK,

        /** There is a network, and the song does not come all the same: a key refused, a Wi-Fi that brings nothing (B-10). */
        SONG,
    }

    /**
     * What is said of it, in the same words wherever a player is shown: the notification, the player, the small one and
     * the widget. What is waited for, and then why it is not any more ([over]), until that song is played.
     */
    enum class Line(@StringRes val words: Int, val over: Boolean = false) {
        NETWORK(R.string.rete_in_attesa),
        SONG(R.string.rete_brano_riprovo),
        NETWORK_OVER(R.string.rete_non_tornata, over = true),
        SONG_OVER(R.string.rete_brano_non_caricato, over = true),
    }

    /** A wait that ended by its limit ([LIMIT_MS]): the song it left there with Play to press, and what had not come. */
    internal class Ended(val song: String?, val missing: Missing)

    private val _missing = MutableStateFlow<Missing?>(null)
    val missing: StateFlow<Missing?> = _missing.asStateFlow()

    private val _waiting = MutableStateFlow(false)

    /** [missing] is the network. */
    val waiting: StateFlow<Boolean> = _waiting.asStateFlow()

    private val _line = MutableStateFlow<Line?>(null)
    val line: StateFlow<Line?> = _line.asStateFlow()

    /**
     * How the last wait ended, for as long as that is what there is to say. Here and not in the service, which goes a few
     * minutes after it with nobody looking: whoever opens the app an hour later is told as well. Not after a new start of
     * the app, which has no such thing to remember.
     */
    internal var ended: Ended? = null
        private set

    /**
     * For how long music that does not come is still wanted: then the song is
     * left there with Play to press, and nothing starts by itself any more.
     * Taking a phone out of aeroplane mode three hours later is not asking for
     * music. A quarter of an hour, by Alessio's choice (22/12). The one place
     * where this is decided, for both players.
     */
    const val LIMIT_MS = 15 * 60_000L

    internal fun set(what: Missing?, ended: Ended? = null) {
        this.ended = ended
        _line.value = lineOf(what, ended)
        _missing.value = what
        _waiting.value = what == Missing.NETWORK
    }

    internal fun lineOf(what: Missing?, ended: Ended?): Line? = when (ended?.missing) {
        Missing.NETWORK -> Line.NETWORK_OVER
        Missing.SONG -> Line.SONG_OVER
        null -> when (what) {
            Missing.NETWORK -> Line.NETWORK
            Missing.SONG -> Line.SONG
            null -> null
        }
    }
}

/**
 * What to do about a Soloist that should be heard and is not (R-5, R-6).
 *
 * Asked a few times a second while Soloist is the session's player. The music
 * it holds in memory goes on whatever the network says; only its silence
 * counts:
 *
 *  - the song has a copy on the phone, and there is no network (or the listener
 *    wants the copy on this one): the copy, from the same place, at once;
 *  - it has a copy and Android says there is a network: the copy all the same,
 *    after [COPY_MS]. A Wi-Fi left behind is believed in for a good while after
 *    it has stopped bringing anything (A-3, 22/12);
 *  - no copy and no network: wait. No deadline runs, and nothing is given up;
 *  - a network, and still silence after [STALL_MS]: librespot, from the same
 *    place. That is also a Soloist which did not get over a change of network.
 *
 * It never starts music by itself: with no wish for it ([Facts.wanted]), after
 * a pause, during a call or with the headset taken off, there is nothing to do
 * and what was counted is forgotten.
 *
 * Pure: the service gives the facts and the time.
 */
internal class SoloistSilence(private val now: () -> Long) {
    enum class Step { NOTHING, WAIT, LEAVE }

    data class Facts(
        /** The listener wants music from Soloist now, and Android lets it play. */
        val wanted: Boolean,
        /** Grows each time a piece of music goes out (`SoloistAudio.audioWriteRevision`). */
        val written: Long,
        /** Android says the network works. */
        val network: Boolean,
        /** The song is on the phone too. */
        val copy: Boolean,
        /** On this network the listener's choice is the copy. */
        val copyPreferred: Boolean = false,
        /** A song just asked for has a deadline of its own, in SoloistPlayer. */
        val starting: Boolean = false,
    )

    private var written = -1L
    private var silentSince = 0L
    private var networkSince = 0L
    private var hadNetwork = true
    private var waited = false
    private var wasStarting = false

    fun reset() {
        written = -1L
        waited = false
    }

    fun update(facts: Facts): Step {
        val at = now()
        val started = wasStarting && !facts.starting
        wasStarting = facts.starting
        if (facts.network != hadNetwork) {
            hadNetwork = facts.network
            networkSince = at
        }
        if (!facts.wanted) {
            reset()
            return Step.NOTHING
        }
        if (facts.written != written) {
            written = facts.written
            silentSince = at
            waited = false
            return Step.NOTHING
        }
        // The time a song takes to begin is not a silence of its music: it is counted from when it should be heard (A2-12).
        if (started) silentSince = at
        val silent = at - silentSince
        if (silent < DRY_MS) return Step.NOTHING
        if (facts.copy && (!facts.network || facts.copyPreferred || !facts.starting && silent >= COPY_MS)) return Step.LEAVE
        if (!facts.network) {
            waited = true
            return Step.WAIT
        }
        // The song asked for a moment ago is given its own time, unless the network was away meanwhile.
        if (facts.starting && !waited) return Step.NOTHING
        if (at - maxOf(silentSince, networkSince) >= STALL_MS) return Step.LEAVE
        return if (waited) Step.WAIT else Step.NOTHING
    }

    companion object {
        /** No music for this long is the end of what Soloist had in memory: pieces of it go out many times a second. */
        const val DRY_MS = 1_200L

        /** The same with a copy on the phone, when Android says that the network works. */
        const val COPY_MS = 2_500L

        /** How long Soloist has to be heard again with a network there. */
        const val STALL_MS = 10_000L
    }
}
