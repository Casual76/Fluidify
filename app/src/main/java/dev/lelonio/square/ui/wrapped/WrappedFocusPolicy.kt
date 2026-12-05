package dev.lelonio.square.ui.wrapped

/**
 * When the stories' music holds the audio focus: only while it really sounds.
 *
 * Holding it is what keeps Fluidify's own player paused ([AudioFocusController] in `core`): a
 * story that held it while silent (paused, muted, without music, failed, the app out of sight)
 * left a play from the notification, the headset or the watch with nothing to show for it. So the
 * focus is asked when a preview is ready to sound, and given back as soon as it is not, after the
 * short fade of the one that was playing.
 *
 * Pure, so the rules are tried on the computer (`WrappedFocusPolicyTest`); [WrappedAudio] keeps the
 * state and does what [step] says.
 */
internal object WrappedFocusPolicy {

    /** Where the request stands with Android. */
    enum class Held {
        /** Not asked, given back, or lost. */
        NONE,

        /** Granted: ours until given back or taken. */
        HELD,

        /** Asked during a call: Android grants it when the call ends (delayed gain). */
        WAITING,
    }

    enum class Step { REQUEST, ABANDON, NOTHING }

    data class State(
        /** The story on screen has music, and it has not failed. */
        val music: Boolean,
        /** Its preview is fetched and prepared. */
        val ready: Boolean,
        val paused: Boolean = false,
        val muted: Boolean = false,
        /** Taken for a while (a call, a navigation prompt): ours again when it ends. */
        val interrupted: Boolean = false,
        /** Taken for good (another player, Fluidify's own included): nothing more is asked. */
        val lost: Boolean = false,
        /** The preview that was playing is fading out. */
        val fading: Boolean = false,
        /** The song pill was tapped: Fluidify's player takes the focus from here. */
        val handingOver: Boolean = false,
        val held: Held = Held.NONE,
        /** A new focus request can only interrupt a player that can accept pause. */
        val focusRequestAllowed: Boolean = true,
    )

    private fun wants(s: State) = s.music && !s.paused && !s.muted && !s.lost && !s.handingOver

    /** What to do with the focus now. */
    fun step(s: State): Step = when {
        // Fluidify's player takes it, or the time for it runs out ([WrappedAudio.handOver]).
        s.handingOver -> Step.NOTHING
        wants(s) && s.ready -> when {
            s.held == Held.NONE && s.focusRequestAllowed -> Step.REQUEST
            s.held == Held.WAITING && !s.focusRequestAllowed -> Step.ABANDON
            else -> Step.NOTHING
        }
        // Under the fade the focus stays, or the song before the stories would play over it. The
        // next story's preview is usually ready by then (it is fetched while this one is read).
        s.fading && !s.lost -> Step.NOTHING
        // Silent for any other reason (paused, muted, no music, still loading, failed, lost):
        // given back, so Fluidify's own player is free again.
        s.held != Held.NONE -> Step.ABANDON
        else -> Step.NOTHING
    }

    /** Whether the preview plays now. */
    fun audible(s: State): Boolean = wants(s) && s.ready && !s.interrupted && s.held == Held.HELD
}
