// SPDX-License-Identifier: GPL-3.0-or-later
// What SoloistPlayer shows and sends, without Media3, so it can be tested on
// the JVM. The ideas are Square's (SoloistPlayer at 62633757: a new list held
// until play, handleSetMediaItems ~1219; queue edits with Connect's set_queue,
// 6fb47fa4), written again around Fluidify's pieces: the app's list is the
// queue shown, Soloist's window only corrects where it is.
package dev.lelonio.square.playback.soloist

/** One thing to tell Soloist, in order. */
sealed interface SoloistCommand {
    /** A WebSocket message ([SoloistMessages]). */
    data class Socket(val message: String) : SoloistCommand

    /** A list from a song, through Connect's play ([SoloistQueueSender.play]). */
    data class Play(val request: SoloistPlayRequest) : SoloistCommand

    /** Take [uid] out of Soloist's queue (`remove`) or move it in front of [before] (`move`; null: last). */
    data class Edit(val op: String, val uid: String, val before: String?) : SoloistCommand
}

/**
 * The queue as the player shows it, and the commands each request makes.
 *
 * - **The app's list is the queue**: the one asked for with [setItems] is
 *   shown whole (with what the app put in its items: the context, the
 *   artists), and Soloist's word only says where in it the music is. Soloist's
 *   own window (`queue_changed`, ten songs or so) is shown only when the music
 *   is outside the app's list (sent from a PC, autoplay after the end).
 * - **A new list waits for play**: [setItems] sends nothing while the player
 *   is paused; the play that follows sends the list once, playing. Sent
 *   paused, Connect's play (through Spotify's servers) raced the WebSocket's
 *   play (local) and usually won: the list stayed paused.
 * - **Edits** keep manual occurrences in the timeline, outside the
 *   context page. SoloistPlayer reconciles that FIFO against Connect,
 *   using socket additions only when there is no local timeline.
 */
class SoloistQueue<T>(private val uriOf: (T) -> String) {
    var status: String? = null
        private set
    var current: SoloistEntity? = null
        private set
    private var previous: List<SoloistEntity> = emptyList()
    private var upcoming: List<SoloistQueueEntry> = emptyList()

    private var list: List<T>? = null
    private var listIndex = 0
    private var context: String? = null

    /** The context of the list asked for (Spotify's own, or the app's). */
    val contextUri: String? get() = context

    /** A song of the list was taken out, moved or put in, here or on a PC: it is
     * no longer the context its items come from, and playing that would undo it. */
    internal var edited = false
        private set
    internal fun leaveContext() {
        context = null
        edited = true
    }

    /** The context Soloist says it plays (the DJ, a context sent from a PC), when it says one. */
    private var soloistContext: String? = null
    internal val soloistContextUri get() = soloistContext

    /**
     * The context Smart Shuffle would apply to: what Soloist plays, else the
     * list's. The DJ started after a playlist is the DJ, not that playlist.
     */
    val shuffleContext: String? get() = soloistContext ?: context

    /**
     * Soloist plays somebody else's choice (a playlist chosen on a PC): its
     * own window is the queue, also when a song of it is in the list here.
     */
    internal var theirs = false
        private set
    internal fun letGo() { theirs = true }

    /** Songs Spotify goes on with by itself after the end, as Soloist announced them. */
    private val autoplay = mutableSetOf<String>()
    internal fun chosenBySpotify(uri: String) = uri in autoplay

    /** Songs Soloist announced as queued by hand: once played, still not of the context. */
    private val byHand = mutableSetOf<String>()

    /**
     * Smart Shuffle is on (S7, Soloist's word on its options): Spotify's
     * order and recommendations are the queue, so Soloist's own window is
     * shown, not the app's list.
     */
    var smartShuffle = false
        private set
    private val recommended = mutableSetOf<String>()

    /** A song Smart Shuffle recommended (Spotify's mark, kept past the window). */
    fun isRecommended(uri: String): Boolean = uri in recommended

    /** A list asked for and not sent yet: it goes with the next play. */
    private var pending: Long? = null
    private var orderedRepeat: Int? = null

    /**
     * [pending] holds a list Soloist was given and has lost ([lost]), not a new
     * one: Soloist starting a song of its own again is its word, and wins.
     */
    private var resend = false

    /** Where the list held again after [lost] starts, while it waits for play. */
    val heldAfterLoss: Long? get() = pending.takeIf { resend }

    /** How many times Soloist has said it holds no song ([lost]): SoloistPlayer gives the focus back on each. */
    var losses = 0
        private set

    /** What the listener asked for last, shown until Soloist says otherwise. */
    private var wanted: Boolean? = null

    /** What the listener asked for last, kept: whether a new list starts playing. */
    var requested = false
        private set

    /** Music goes on, or is about to, by Soloist's word. */
    internal val playing get() = status == "playing" || status == "buffering"
    val playWhenReady: Boolean get() = wanted ?: playing

    val hasPending: Boolean get() = pending != null

    /** Where the list held for the next Play starts. */
    internal val heldAt: Long? get() = pending
    internal val waitingForPlay get() = pending != null && !resend
    internal val appIndex get() = listIndex
    internal val appItem get() = list?.getOrNull(listIndex)
    /** Repeat all: after the last song comes the first. */
    internal var cycles = false

    /** The row that follows the one playing. */
    internal val nextIndex: Int? get() {
        val size = list?.size ?: return null
        return (listIndex + 1).takeIf { it < size } ?: 0.takeIf { cycles && size > 1 }
    }
    internal val nextUri get() = nextIndex?.let { list?.get(it) }?.let(uriOf)
    internal val shownInApp get() = listShown() && !smartShuffle
    // An occurrence carries its provenance through edits and handovers.
    internal var manual: (T) -> Boolean = { false }

    /** A song queued by hand that Soloist is not known to have yet. */
    internal var waiting: (T) -> Boolean = { false }
    internal fun userRows() = list.orEmpty().drop(listIndex + 1).filter(manual)
    private fun page() = list.orEmpty().filterNot(manual)

    internal val listItem get() = page().firstOrNull()

    /** One song and nothing else, songs queued by hand aside. */
    internal val lone get() = page().size == 1

    /** A list of one song goes round here, the device having been given another one to repeat. */
    internal var roundAlone = false

    /** The list's own songs still to come, over and over when it repeats. A
     * lone song has no row of its own: repeating it is the device's job,
     * unless what it was given is a song queued by hand ([roundAlone]). */
    internal fun remainingUris(limit: Int): List<String> {
        val page = page()
        val rest = list.orEmpty().drop(listIndex + 1).filterNot(manual)
        val again = if (cycles && (page.size > 1 || roundAlone && page.isNotEmpty())) generateSequence { page }.flatten() else emptySequence()
        return (rest.asSequence() + again).take(limit).map(uriOf).toList()
    }

    /** Another song of the list chosen: what was queued by hand still comes next, wherever the song is. */
    private fun jump(target: Int) = go(target, listIndex)

    /**
     * How the songs the device has to come ([rows], the queue by hand aside)
     * differ from those shown here: rows compared, rows that differ, rows the
     * list doesn't have. Null when they are the same. A window that is not
     * [whole] says nothing of what comes after it.
     */
    fun difference(rows: List<String>, whole: Boolean): Difference? {
        val here = remainingUris(rows.size + list.orEmpty().size).filter(::playable)
        val size = when {
            !cycles -> if (whole) maxOf(rows.size, here.size) else rows.size
            current?.uri in rows -> rows.size
            else -> minOf(rows.size, list.orEmpty().drop(listIndex + 1).count { !manual(it) }) // not a song of the turn
        }
        val apart = (0 until size).count { rows.getOrNull(it) != here.getOrNull(it) }
        if (apart == 0 && (current == null || nowInList)) return null
        val known = list.orEmpty().map(uriOf).toSet()
        return Difference(size, apart, rows.count { it !in known })
    }

    data class Difference(val rows: Int, val apart: Int, val unknown: Int)

    internal fun holdsItems() = list.orEmpty()
    internal fun holds(uri: String) = list.orEmpty().any { uriOf(it) == uri }

    private val nowInList get() = list?.getOrNull(listIndex)?.let(uriOf) == current?.uri

    /** Only these travel through Connect: a file of the phone in a playlist never comes up. */
    private fun playable(uri: String) = uri.startsWith("spotify:track:") || uri.startsWith("spotify:episode:")

    /**
     * The device's order becomes the list: [rows] follow the song playing.
     * The songs already here keep their items, [make] makes the others. Past
     * the end of a window that is not [whole] come the songs it doesn't name.
     */
    fun adopt(rows: List<String>, whole: Boolean, make: (String) -> T) {
        val items = list?.takeIf { it.isNotEmpty() } ?: return
        val now = current?.uri ?: uriOf(items[listIndex])
        val pool = items.filterIndexed { i, item -> (i != listIndex || uriOf(item) != now) && !manual(item) }.toMutableList()
        fun item(uri: String): T {
            val at = pool.indexOfFirst { uriOf(it) == uri }
            return if (at >= 0) pool.removeAt(at) else make(uri)
        }
        val users = userRows()
        val start = list.orEmpty().firstOrNull { !manual(it) }?.let(uriOf)
        val here = items[listIndex].takeIf { uriOf(it) == now } ?: item(now)
        // A repeating context goes round: one turn of it is the list, which the song playing may not be in.
        val turn = if (!cycles) rows.size
            else (1 until rows.size).firstOrNull { turn -> (turn until rows.size).all { rows[it] == rows[it - turn] } } ?: rows.size
        val round = cycles && rows.getOrNull(turn - 1) == now
        val next = rows.take(if (round) turn - 1 else turn).map(::item)
        val coming = rows.toSet()
        if (round) {
            val songs = listOf(here) + next
            val first = songs.indexOfFirst { uriOf(it) == start }.coerceAtLeast(0)
            val turned = songs.drop(first) + songs.take(first)
            listIndex = if (first == 0) 0 else songs.size - first
            list = turned.take(listIndex + 1) + users + turned.drop(listIndex + 1)
            return
        }
        val old = items.take(if (here === items[listIndex]) listIndex else listIndex + 1)
        val before = old.filter { item -> !manual(item) && pool.any { it === item } && uriOf(item) !in coming }
        val rest = if (whole || turn < rows.size) emptyList() else pool.filter { item -> before.none { it === item } }
        listIndex = before.size
        list = before + here + users + next + rest
    }

    /**
     * After a move: the songs queued by hand stay together, ahead of the
     * list's. The block that landed at [at] takes after the songs it fell
     * among. Back come the items made one thing (first) and the other (second,
     * as they were).
     */
    internal fun settleNature(at: Int, size: Int, byHand: (T) -> T, byList: (T) -> T): Pair<List<T>, List<T>> {
        val rows = list.orEmpty().toMutableList()
        val made = mutableListOf<T>()
        val undone = mutableListOf<T>()
        val block = maxOf(at, listIndex + 1) until minOf(at + size, rows.size)
        if (at <= listIndex || block.isEmpty()) return made to undone
        fun queued(i: Int) { if (!manual(rows[i])) { rows[i] = byHand(rows[i]); made += rows[i] } }
        fun listed(i: Int) { if (manual(rows[i])) { undone += rows[i]; rows[i] = byList(rows[i]) } }
        val before = block.first - 1
        if (before > listIndex && !manual(rows[before])) block.forEach(::listed)
        else if (rows.getOrNull(block.last + 1)?.let(manual) == true) block.forEach(::queued)
        // A mixed block at the border, or a song of the list left among those queued.
        val last = rows.indices.lastOrNull { it > listIndex && manual(rows[it]) } ?: listIndex
        for (i in listIndex + 1..last) queued(i)
        list = rows
        return made to undone
    }

    /** The items [change] gives back something for take its place. */
    internal fun replaceItems(change: (T) -> T?) {
        val remade = java.util.IdentityHashMap<T, T>()
        list = list?.map { item -> change(item)?.also { remade[item] = it } ?: item }
        if (remade.isNotEmpty()) sorted = sorted?.map { remade[it] ?: it }
    }

    /** The list's own songs as they were before a shuffle, to go back to. Null when there was none. */
    private var sorted: List<T>? = null
    internal val shuffled get() = sorted != null

    /** The order shown was made here, not by the device. */
    internal var shuffledHere = false
        private set

    /** Just asked for, and not sent yet: a shuffle already on is still to be given to it. */
    internal var fresh = false

    /** The order shown now is the one to go back to: the device is about to give another. */
    internal fun rememberOrder() { if (sorted == null) sorted = page() }
    internal fun forgetOrder() { sorted = null }

    /** The list in no order, from the song playing on, or as it was before. Null: there is no such order to go back to.
     * [steps]: the songs already asked for and not there yet, which stay the next ones. Among the others, all those
     * before them would count as heard. */
    internal fun shuffle(on: Boolean, steps: Collection<String> = emptyList()): Unit? {
        val items = list?.takeIf { it.isNotEmpty() } ?: return Unit
        val now = items[listIndex]
        val users = userRows()
        if (on) {
            rememberOrder()
            val rest = page().filter { it !== now }.shuffled()
            val asked = steps.mapNotNull { uri -> rest.firstOrNull { uriOf(it) == uri } }
            list = listOf(now) + users + asked + rest.filter { item -> asked.none { it === item } }
            listIndex = 0
            shuffledHere = true
            return Unit
        }
        val before = sorted ?: return null
        val here = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<T, Boolean>()).apply { addAll(page()) }
        val songs = before.filter(here::remove).toMutableList()
        // Put in since: after the song it follows here.
        page().let { page ->
            page.forEachIndexed { i, item ->
                if (here.remove(item)) songs.add(songs.indexOfFirst { it === page.getOrNull(i - 1) } + 1, item)
            }
        }
        var at = songs.indexOfFirst { it === now }
        if (at < 0) {
            // A song queued by hand: where it came in, after the list's last one played.
            at = songs.indexOfFirst { it === items.take(listIndex).lastOrNull { item -> !manual(item) } } + 1
            songs.add(at, now)
        }
        list = songs.take(at + 1) + users + songs.drop(at + 1)
        listIndex = at
        sorted = null
        shuffledHere = false
        return Unit
    }

    /** The order to go back to and, for each song shown, its place there. The songs
     * queued by hand have none, and come last. Null when it is the one shown. */
    internal fun originalOrder(): Pair<List<T>, List<Int>>? {
        val items = list ?: return null
        val before = sorted ?: return null
        val places = java.util.IdentityHashMap<T, Int>()
        val shown = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<T, Boolean>()).apply { addAll(items) }
        val order = (before.filter(shown::contains) + items.filter { item -> before.none { it === item } })
        order.forEachIndexed { i, item -> places[item] = i }
        return (order to items.map { places.getValue(it) }).takeIf { places.size == items.size && order.size == items.size }
    }

    /** Goes to row [at]. Songs queued by hand that have been played, up to row
     * [played], leave the list. The others come next, also when it starts over,
     * and so do those Soloist went past before it was given them. */
    private fun go(at: Int, played: Int = maxOf(at, listIndex)) {
        val items = list ?: return
        val users = items.filterIndexed { i, item -> i != at && manual(item) && (i > played || i > listIndex && waiting(item)) }
        val rows = items.filterIndexed { i, item -> i == at || !manual(item) }
        listIndex = at - items.take(at).count(manual)
        list = rows.take(listIndex + 1) + users + rows.drop(listIndex + 1)
    }

    internal fun updateUsers(rows: List<T>) {
        val items = list?.takeIf { it.isNotEmpty() } ?: return
        val after = listIndex + 1
        list = items.take(after) + rows + items.drop(after).filterNot(manual)
    }

    /** The list before an edit, to put back what could not be sent. */
    internal inner class Kept {
        val items = list.orEmpty()
        val contextUri = context
        val edited = this@SoloistQueue.edited
    }

    /** Takes back additions that could not be sent. They are all still to come. */
    internal fun withdraw(items: List<T>) {
        list = list?.filterNot { item -> items.any { it === item } }
    }

    /** As before an edit of the songs to come. */
    internal fun restore(before: Kept) {
        list = before.items
        context = before.contextUri
        edited = before.edited
    }

    /** Puts back what an unsent edit took away or moved: each song after the
     * one that preceded it, whatever else has happened to the list since. */
    internal fun undo(before: Kept, changed: List<T>) {
        val now = list?.toMutableList() ?: return
        val here = now.getOrNull(listIndex) ?: return
        fun at(item: T) = now.indexOfFirst { it === item }
        for (item in changed) {
            if (item === here) continue
            at(item).takeIf { it >= 0 }?.let(now::removeAt)
            val after = before.items.take(before.items.indexOfFirst { it === item }).lastOrNull { at(it) >= 0 }
            now.add(after?.let { at(it) + 1 } ?: 0, item)
        }
        list = now
        listIndex = at(here)
        if (now == before.items) {
            context = before.contextUri
            edited = before.edited
        }
    }

    /** [was] again, for the list as it is now. */
    internal fun requestNow(was: SoloistPlayRequest) =
        (playRequest(list.orEmpty(), listIndex, was.positionMs, was.paused, was.orderedRepeat) as SoloistCommand.Play).request

    private fun playRequest(items: List<T>, index: Int, at: Long, paused: Boolean, repeat: Int? = null): SoloistCommand {
        // Manual additions are in the queue, never also in a context page.
        val page = items.filterIndexed { i, item -> i == index || !manual(item) }
        val selected = index - items.take(index).count(manual)
        return SoloistCommand.Play(SoloistPlayRequest(page.map(uriOf), selected, at, paused,
            context.takeUnless { manual(items[index]) }, repeat, consumeManual = manual(items[index])))
    }

    /** What is shown: the app's items, or Soloist's own, and where the music is in them. */
    data class Shown<T>(val app: List<T>?, val soloist: List<SoloistEntity>, val index: Int) {
        val size: Int get() = app?.size ?: soloist.size
        fun uri(i: Int, uriOf: (T) -> String): String? = app?.getOrNull(i)?.let(uriOf) ?: soloist.getOrNull(i)?.uri
    }

    private fun listShown(): Boolean {
        val items = list?.takeUnless { theirs } ?: return false
        if (items.isEmpty()) return false
        val now = current ?: return true
        return pending != null || uriOf(items[listIndex]) == now.uri
    }

    fun shown(): Shown<T> {
        // A list held since Soloist lost it is what the next play sends, so it
        // is what is shown, Smart Shuffle or not (see lost).
        if ((!smartShuffle || hasPending) && listShown()) return Shown(list, emptyList(), listIndex)
        val window = previous + listOfNotNull(current) + upcoming.mapNotNull { it.item }
        return Shown(null, window, if (current == null) -1 else previous.size)
    }

    /** Soloist's own window, each song with where it comes from: `queue` for those queued by hand,
     * `autoplay` for Spotify's choices after the end. */
    internal fun window(): List<Pair<SoloistEntity, String?>> =
        (previous + listOfNotNull(current)).map { it to "queue".takeIf { _ -> it.uri in byHand } } +
        upcoming.mapNotNull { entry -> entry.item?.let { it to entry.source } }

    /** The UID of row [index] of that window, for the songs still to come. */
    internal fun rowUid(index: Int): String? = upcoming.getOrNull(index - previous.size - 1)?.uid

    // ------------------------------------------------------------ Soloist's word

    /**
     * True when [event] changed what is shown. [positionMs] is where the music
     * was before it: where a list Soloist has lost starts again; see [lost].
     */
    fun onEvent(event: SoloistEvent, preserveHandoverOrder: Boolean = false, positionMs: Long = 0L): Boolean {
        when (event) {
            is SoloistEvent.PlaybackState -> {
                status = event.status ?: status
                wanted = null
                // Before the song: a loss in the same word has the last say on Smart Shuffle.
                if (!preserveHandoverOrder) event.options?.smartShuffle?.let { smartShuffle = it }
                // No song, and not about to have one: a new process, or the
                // device taken off the account. A state while one loads keeps it.
                event.item?.let(::playing) ?: run { if (status != "playing" && status != "buffering") lost(positionMs) }
                event.context?.uri?.takeIf { it.isNotEmpty() }?.let { soloistContext = it }
            }
            is SoloistEvent.ContextChanged -> event.context?.uri?.takeIf { it.isNotEmpty() }?.let { soloistContext = it } ?: return false
            is SoloistEvent.OptionsChanged -> {
                if (preserveHandoverOrder) return false
                event.options.smartShuffle?.let { smartShuffle = it } ?: return false
            }
            is SoloistEvent.TrackChanged -> event.item?.let(::playing) ?: lost(positionMs)
            is SoloistEvent.PlaybackChanged -> {
                status = event.status
                wanted = null
            }
            is SoloistEvent.QueueChanged -> {
                // A-A-B: a repeated state/track message for A is ambiguous.
                // Advance only when the previous A enters history and the
                // next occurrence actually leaves the upcoming window.
                val now = current?.uri
                val first = upcoming.firstOrNull()
                if (now != null && pending == null && !theirs && nextUri == now &&
                    first?.item?.uri == now && event.previous.firstOrNull()?.item?.uri == now &&
                    first.uid != null && first.uid != event.upcoming.firstOrNull()?.uid &&
                    event.upcoming.firstOrNull()?.uid == upcoming.getOrNull(1)?.uid &&
                    (previous.size < event.previous.size || previous.lastOrNull()?.uri != now)
                ) nextIndex?.let(::go)
                previous = event.previous.mapNotNull { it.item }.reversed()
                upcoming = event.upcoming.filter { it.item != null }
                upcoming.forEach { if (it.source == "autoplay") it.item?.uri?.let(autoplay::add) }
                // The list here goes as rows of its own (fluidify-s2-), the songs queued by hand do not.
                upcoming.forEach { if (it.source == "queue" && it.uid?.startsWith("fluidify-s2-") != true) it.item?.uri?.let(byHand::add) }
                upcoming.filter(SoloistContexts::recommended).forEach { entry -> entry.item?.uri?.let(recommended::add) }
            }
            else -> return false
        }
        return true
    }

    /**
     * Soloist says it holds no song: a new process (a restart, a crash) or
     * Spotify taking its device off the account. Whatever it was given went
     * with it, and a bare play or a step would go to nothing, which is how the
     * song on screen stayed silent. So the app's list, which is what the screen
     * shows once Soloist holds nothing, is held again at the song on screen,
     * and the next play sends it whole, as for a new list: from where the
     * music stopped when that song was Soloist's last, else from its start.
     *
     * Nothing is sent from here, and nothing starts until the listener asks:
     * the device may have gone to someone else, who keeps it. A song Soloist
     * starts afterwards is its own word and wins; see [playing].
     *
     * What the listener asked for before went with the music: [requested]
     * falls, so a list set from now on (a restore, a list chosen while paused)
     * waits for play instead of starting by itself; and so does what Soloist
     * last said it was doing: the button shows play even when the song goes
     * with no idle before it, and a song Soloist plays afterwards is a new
     * start (SoloistPlayer asks for the focus again). Smart Shuffle was Soloist's
     * word on a queue it no longer holds: off, so the list that play sends is
     * the one shown; Soloist turns it on again after that play when the
     * listener wants it (SoloistPlayer.run, SoloistShuffle.wanted).
     */
    private fun lost(positionMs: Long) {
        val was = current
        val ours = list?.getOrNull(listIndex)?.let(uriOf)?.let { was == null || it == was.uri } == true
        current = null
        losses++
        requested = false
        wanted = null
        status = "idle"
        smartShuffle = false
        if (list.isNullOrEmpty() || pending != null) return
        // Run on past the end, a position held while playing starts the song over.
        val at = positionMs.coerceAtLeast(0).let { p -> if (was?.durationMs?.let { p >= it } == true) 0L else p }
        pending = if (ours) at else 0L
        resend = true
        theirs = false
    }

    /** Soloist plays [item]: where it is in the app's list (the next one first), if it is there. */
    private fun playing(item: SoloistEntity) {
        // A song of Soloist's own again: the list held since it was lost stands down.
        if (resend) {
            resend = false
            pending = null
        }
        if (item.uri == current?.uri) {
            if (item.durationMs != null) current = item
            return
        }
        // Its queue follows in another word: until then the song that begins was there a second time, as the next one,
        // and stayed so if Soloist ended in between. Nothing to do when that word has come first.
        current?.takeIf { was -> upcoming.firstOrNull()?.item?.uri == item.uri && previous.lastOrNull()?.uri != was.uri }?.let {
            previous = previous + it
            upcoming = upcoming.drop(1)
        }
        current = item
        val items = list ?: return
        if (pending != null || theirs) return
        val at = when {
            items.getOrNull(listIndex)?.let(uriOf) == item.uri -> return
            nextUri == item.uri -> nextIndex
            else -> (listIndex until items.size).firstOrNull { uriOf(items[it]) == item.uri }
                ?: items.indexOfFirst { uriOf(it) == item.uri }.takeIf { it >= 0 }
        }
        at?.let(::go)
    }

    // ------------------------------------------------------------ the app's asks

    fun setItems(items: List<T>, start: Int, positionMs: Long, contextUri: String?): List<SoloistCommand> {
        orderedRepeat = null
        val retained = userRows().let { rows ->
            if (!theirs) return@let rows
            // Somebody else's list plays: what is still queued by hand is Soloist's
            // word (taken out, or played since), not the list let go.
            val still = upcoming.filter { it.source == "queue" }.mapNotNullTo(mutableListOf()) { it.item?.uri }
            rows.filter { still.remove(uriOf(it)) }
        }
        list = items.toList()
        listIndex = start.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        if (items.isNotEmpty() && retained.isNotEmpty() && items.none(manual)) updateUsers(retained)
        context = contextUri
        edited = false
        sorted = null
        shuffledHere = false
        fresh = true
        soloistContext = null
        theirs = false
        autoplay.clear()
        byHand.clear()
        // A new list: the marks of the last one's recommendations go with it.
        recommended.clear()
        pending = positionMs.coerceAtLeast(0)
        resend = false
        if (items.isEmpty()) {
            pending = null
            return emptyList()
        }
        return if (requested) flush() else emptyList()
    }

    /** [original]: for each of [items] its place before they were shuffled. */
    fun stageHandover(items: List<T>, index: Int, positionMs: Long, contextUri: String?, repeatMode: Int, original: List<Int>? = null) {
        stop()
        current = null
        status = null
        smartShuffle = false
        setItems(items, index, positionMs, contextUri)
        orderedRepeat = repeatMode
        if (original?.size == items.size) sorted = items.indices.sortedBy(original::get).map(items::get).filterNot(manual)
    }

    /** Hold an interrupted Play until the next permitted play. */
    fun restage(positionMs: Long, repeatMode: Int? = null, item: T? = null): Boolean {
        if (list.isNullOrEmpty()) return false
        if (item != null) list.orEmpty().indexOfFirst { it === item }.takeIf { it >= 0 }?.let { listIndex = it }
        current = null
        status = "paused"
        smartShuffle = false
        pending = positionMs.coerceAtLeast(0)
        resend = false
        theirs = false
        orderedRepeat = repeatMode
        return true
    }

    internal fun stageNext(): Boolean = stage(nextIndex)

    /** The list held for the next Play, from the start of its [row]. */
    internal fun stage(row: Int?): Boolean {
        go(row ?: return false)
        return restage(0)
    }

    /** Soloist plays by itself, and nobody has to press Play on the list held for it any more: its word is
     * followed. [ours] is false for a list made of the rows it had told: its own are shown again. */
    internal fun standDown(ours: Boolean) {
        pending = null
        resend = false
        orderedRepeat = null
        if (!ours) letGo()
    }

    fun updateStagedRepeat(repeatMode: Int): Boolean {
        if (orderedRepeat == null || pending == null) return false
        orderedRepeat = repeatMode
        return true
    }

    fun setPlayWhenReady(play: Boolean, showRequest: Boolean = true): List<SoloistCommand> {
        requested = play
        wanted = play.takeIf { showRequest || pending != null }
        if (pending != null) return if (play) flush() else emptyList()
        return listOf(SoloistCommand.Socket(if (play) SoloistMessages.play() else SoloistMessages.pause()))
    }

    /** The wish for music, with nothing sent for it: a list held until the network can bring it. */
    internal fun wish(play: Boolean) {
        requested = play
        wanted = play
    }

    /** Stopped: nothing more is asked of Soloist here (whoever let it go decides, see SoloistLink). */
    fun stop() {
        requested = false
        wanted = false
    }

    private fun flush(): List<SoloistCommand> {
        val at = pending ?: return emptyList()
        pending = null
        resend = false
        val items = list ?: return emptyList()
        // The last window belongs to the old selection. Never let it hide
        // the new timeline while the Play is in flight or rejected.
        current = null
        status = null
        previous = emptyList()
        upcoming = emptyList()
        smartShuffle = false
        val repeat = orderedRepeat
        orderedRepeat = null
        return listOf(playRequest(items, listIndex, at, paused = false, repeat))
    }

    fun seek(index: Int?, positionMs: Long, allowSkip: Boolean? = null): List<SoloistCommand> {
        val shown = shown()
        val here = shown.index
        val target = index ?: here
        val at = positionMs.coerceAtLeast(0)
        if (pending != null) {
            if (shown.app != null && target in shown.app.indices && target != listIndex) jump(target)
            pending = at
            return emptyList()
        }
        // The list shown, and no song of it on Soloist yet: sent, and not
        // started. A step or a seek would go to whatever Soloist held before,
        // so the list goes again, whole, at the song chosen: now if the
        // listener wants music, else with the next play.
        if (shown.app != null && current == null) {
            if (target !in shown.app.indices) return emptyList()
            if (target != listIndex) jump(target)
            pending = at
            return if (requested) flush() else emptyList()
        }
        return when {
            target == here -> listOf(SoloistCommand.Socket(SoloistMessages.seek(at)))
            target == (if (shown.app != null) nextIndex else here + 1) && at <= 0 && (allowSkip ?: (shown.app == null || SoloistContexts.spotifyContext(context) != null)) ->
                listOf(SoloistCommand.Socket(SoloistMessages.skipNext()))
            // The single-track Play has no history for the items before the selection.
            target == here - 1 && at <= 0 && (allowSkip ?: (shown.app == null || SoloistContexts.spotifyContext(context) != null)) ->
                listOf(SoloistCommand.Socket(SoloistMessages.skipPrevious()))
            target in 0 until shown.size -> {
                val paused = !playWhenReady
                val uris = (0 until shown.size).mapNotNull { shown.uri(it, uriOf) }
                if (shown.app != null) {
                    jump(target)
                    wanted = !paused
                    current = null
                    status = null
                    previous = emptyList()
                    upcoming = emptyList()
                    smartShuffle = false
                }
                listOf(if (shown.app != null) playRequest(list.orEmpty(), listIndex, at, paused)
                    else SoloistCommand.Play(SoloistPlayRequest(uris, target, at, paused)))
            }
            else -> emptyList()
        }
    }

    fun add(index: Int, items: List<T>): List<SoloistCommand> {
        // Added to an empty player (Android Auto with nothing queued): a new list, which
        // waits for play like any other, not songs queued behind nothing.
        if (list == null && current == null && pending == null) return setItems(items, 0, 0, null)
        list?.takeIf { listShown() || pending != null }?.let { now ->
            val queued = items.all(manual)
            val at = if (queued) listIndex + 1 + userRows().size else index.coerceIn(0, now.size)
            list = now.take(at) + items + now.drop(at)
            if (at <= listIndex && now.isNotEmpty()) listIndex += items.size
            if (!queued) leaveContext()
        }
        if (pending != null) return emptyList()
        return items.map(uriOf)
            .filter { it.startsWith("spotify:track:") || it.startsWith("spotify:episode:") }
            .map { SoloistCommand.Socket(SoloistMessages.addToQueue(it)) }
    }

    fun remove(from: Int, to: Int): List<SoloistCommand> {
        val shown = shown()
        val end = to.coerceAtMost(shown.size)
        if (from >= end) return emptyList()
        // Everything at once: the player emptied as it is let go.
        if (from == 0 && end >= shown.size) {
            list = null
            pending = null
            resend = false
            return emptyList()
        }
        val here = shown.index
        val commands = if (pending != null || here < 0) emptyList() else (from until end)
            .filter { it > here }
            .mapNotNull { i -> uidAt(i - here - 1, shown.uri(i, uriOf)) }
            .map { SoloistCommand.Edit("remove", it, null) }
        if (shown.app != null) {
            val now = shown.app
            if (now.subList(from, end).any { !manual(it) }) leaveContext()
            list = now.filterIndexed { i, _ -> i !in from until end }
            listIndex = when {
                listIndex >= end -> listIndex - (end - from)
                listIndex >= from -> from
                else -> listIndex
            }.coerceIn(0, ((list?.size ?: 1) - 1).coerceAtLeast(0))
        } else if (here >= 0) {
            val gone = (from until end).filter { it > here }.map { it - here - 1 }.toSet()
            upcoming = upcoming.filterIndexed { i, _ -> i !in gone }
        }
        return commands
    }

    fun move(from: Int, to: Int, newIndex: Int): List<SoloistCommand> {
        val shown = shown()
        val size = shown.size
        val end = to.coerceAtMost(size)
        if (from >= end || newIndex < 0) return emptyList()
        val order = (0 until size).toMutableList()
        val block = order.subList(from, end).toList()
        order.subList(from, end).clear()
        val at = newIndex.coerceAtMost(order.size)
        order.addAll(at, block)
        val here = shown.index
        val commands = mutableListOf<SoloistCommand>()
        // Only what is still to come, and only to a place still to come.
        if (pending == null && here >= 0 && from > here && at > here) {
            val after = order.getOrNull(at + block.size)
            val before = after?.let { uidAt(it - here - 1, shown.uri(it, uriOf)) }
            val uids = block.map { uidAt(it - here - 1, shown.uri(it, uriOf)) }
            if (uids.all { it != null } && (after == null || before != null)) {
                uids.forEach { commands += SoloistCommand.Edit("move", it!!, before) }
            }
        }
        if (shown.app != null) {
            val now = shown.app
            if (block.any { !manual(now[it]) }) leaveContext()
            list = order.map { now[it] }
            listIndex = order.indexOf(listIndex).coerceAtLeast(0)
        } else if (here >= 0 && from > here && at > here) {
            val window = upcoming
            upcoming = order.drop(here + 1).mapNotNull { window.getOrNull(it - here - 1) }
        }
        return commands
    }

    /**
     * What librespot takes back when Soloist lets go (S7 review, point 5): the
     * app's list, with its context, on the song Soloist plays if it is one of
     * the list's (and at [positionMs]), else on the last one of the list that
     * played, from its start. Smart Shuffle's recommendations do not become
     * songs of the list. Null without an app list (music sent from a PC).
     */
    fun handover(positionMs: Long): Handover<T>? {
        val items = list?.takeIf { it.isNotEmpty() } ?: return null
        val now = current?.uri
        val at = now?.let { uri ->
            listIndex.takeIf { uriOf(items[it]) == uri } ?: items.indices.firstOrNull { uriOf(items[it]) == uri }
        }
        // A list held since Soloist lost it starts where it was left; see lost.
        val from = if (at != null) positionMs.coerceAtLeast(0) else pending ?: 0L
        return Handover(items, at ?: listIndex.coerceIn(0, items.lastIndex), from, context)
    }

    data class Handover<T>(val items: List<T>, val index: Int, val positionMs: Long, val contextUri: String?)

    /** The uid of Soloist's upcoming song at [offset], if it is [uri]; else of the first [uri] there. */
    private fun uidAt(offset: Int, uri: String?): String? {
        if (uri == null) return null
        upcoming.getOrNull(offset)?.takeIf { it.item?.uri == uri }?.uid?.let { return it }
        return upcoming.firstOrNull { it.item?.uri == uri && !it.uid.isNullOrEmpty() }?.uid
    }
}
