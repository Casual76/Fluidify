package dev.pampa.fluidify.wear.standalone

/**
 * What the listener decides about the music on the watch, counted as it is decided and wherever that is: a pause from
 * the app, from the system's controls or from the headphones' button; the sleep timer run out; other music, or another
 * device for it. Music asked for before that, and still on its way (a list being read, the phone's music moving here),
 * is not wanted any more: whoever brings it asks [stands] before it touches the player.
 *
 * A call decides nothing, and the music it holds comes back by itself. Nor do Play, Next and Previous: they are about
 * the same music. Nor do headphones that are gone, which nobody may have touched: what was asked for with them on is
 * still wanted, and only does not begin without them; see [withoutHeadphones]. Main thread.
 */
class WatchDecisions(private val router: () -> OutputRouter? = { null }) {
    private var made = 0

    /** What the music last asked for was to be heard from, as it was at the tap. */
    private var askedOn: LocalOutput? = null

    /** That was headphones, and they have gone since. */
    private var headphonesGone = false

    /** Told of each as it is made: whether it was for silence, with no other music in its place. */
    var onDecided: (silence: Boolean) -> Unit = {}

    /** Told once, when the headphones the music was asked for on have gone. */
    var onHeadphonesGone: () -> Unit = {}

    /** Other music, or another device for it. Answers the number it goes by, for [stands]. */
    fun chosen(): Int {
        played()
        return decided(silence = false)
    }

    /** Play: no other music, but asked for on what there is now. */
    fun played() {
        askedOn = router()?.bestNow()
        headphonesGone = false
    }

    fun silence() { decided(silence = true) }

    /** Whether nothing has been decided since [asked]. */
    fun stands(asked: Int): Boolean = asked == made

    /**
     * Whether the music last asked for was for headphones that are not there any more. Looked at when the music is
     * ready, by whoever is about to start it: Android tells of headphones taken off only while something sounds.
     */
    fun withoutHeadphones(): Boolean {
        router()?.refresh()
        outputsChanged()
        return headphonesGone
    }

    /** The outputs are not what they were, or whoever follows them has only now begun to. */
    fun outputsChanged() { if (router()?.stillThereFor(askedOn) == false) headphonesOff() }

    /** Android says they are off, a moment before they leave its list of outputs. */
    fun headphonesOff() {
        if (headphonesGone || askedOn?.kind != LocalOutput.Kind.HEADPHONES) return
        headphonesGone = true
        onHeadphonesGone()
    }

    private fun decided(silence: Boolean): Int {
        val number = ++made
        onDecided(silence)
        return number
    }
}
