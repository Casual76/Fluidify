package dev.pampa.fluidify.wear.standalone

/**
 * What the listener decides about the music on the watch, counted as it is decided and wherever that is: a pause from
 * the app, from the system's controls or from the headphones; the headphones taken off; the sleep timer run out; other
 * music, or another device for it. Music asked for before that, and still on its way (a list being read, the phone's
 * music moving here), is not wanted any more: whoever brings it asks [stands] before it touches the player.
 *
 * A call decides nothing, and the music it holds comes back by itself. Nor do Play, Next and Previous: they are about
 * the same music. Main thread.
 */
class WatchDecisions {
    private var made = 0

    /** Told of each as it is made: whether it was for silence, with no other music in its place. */
    var onDecided: (silence: Boolean) -> Unit = {}

    /** Other music, or another device for it. Answers the number it goes by, for [stands]. */
    fun chosen(): Int = decided(silence = false)

    fun silence() { decided(silence = true) }

    /** Whether nothing has been decided since [asked]. */
    fun stands(asked: Int): Boolean = asked == made

    private fun decided(silence: Boolean): Int {
        val number = ++made
        onDecided(silence)
        return number
    }
}
