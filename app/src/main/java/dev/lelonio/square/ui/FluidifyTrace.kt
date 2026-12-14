package dev.lelonio.square.ui

import android.os.Build
import android.os.Trace
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * P0 (`docs/piano-4.0/ricontrollo-14-12/PRESTAZIONI.md`): what a measurement of a menu needs from the app.
 *
 * Two things the engine's bench cannot see. **When the finger landed**: a menu is opened by a tap,
 * and a trace that starts at the first frame of the pane has already lost the composition that the
 * tap caused. And **how much of the app woke up** for it: the bench has no root, so a menu that
 * recomposes the whole of [SquareApp] looks as cheap there as one that recomposes only itself.
 *
 * - [menuOpening] at the tap and [MenuFirstFrame] in the menu give one async section per opening,
 *   `fluidify.menu.open.<name>`, from the tap to the end of the menu's first drawn frame. It is what a
 *   Perfetto trace is cut on; `atrace` costs nothing when nobody records.
 * - [RecompositionMark] counts how often a composable body ran. The counts are read by the tests
 *   (aprire un menu non ricompone la radice) and, in a test build, by whoever attaches a debugger.
 *
 * Only in the builds that are measured (debug and dev). A release carries the calls and does nothing.
 */
internal object FluidifyTrace {
    /** The test builds, where measuring is the point: `debug` and `dev` (release without R8). */
    val enabled: Boolean = dev.lelonio.square.BuildConfig.DEBUG ||
        dev.lelonio.square.BuildConfig.BUILD_TYPE == "dev"

    private val cookies = AtomicInteger()
    private val open = ConcurrentHashMap<String, Int>()
    private val counts = ConcurrentHashMap<String, AtomicInteger>()
    /** The counts when each open menu was asked for, to say at its first frame what woke up for it. */
    private val countsAtOpening = ConcurrentHashMap<String, Map<String, Int>>()

    /**
     * The latest opening of each menu, as state: [MenuFirstFrame] is keyed on it, so every opening is waited
     * for on its own, the second one of a menu that is already on screen included. Written at the tap, on
     * the main thread, and read only by [MenuFirstFrame] (never by the root).
     *
     * One state per menu (ricontrollo, minore): it was one state map, and a read of a key of a state map is a
     * read of the whole map, so opening one menu woke the [MenuFirstFrame] of all the others.
     */
    private val openings = ConcurrentHashMap<String, MutableIntState>()

    private fun openingOf(menu: String): MutableIntState = openings.computeIfAbsent(menu) { mutableIntStateOf(0) }

    /** The bodies whose runs are reported with every opening (see [menuFirstFrame]). */
    val watched = listOf("root", "player-slot", "airpods-quick", "airpods-capsule")

    /** The section's name for [menu]: stable, so traces from two builds can be compared. */
    fun sectionName(menu: String) = "fluidify.menu.open.$menu"

    /**
     * The finger asked for [menu]. Called from the click, before the state that opens it is written.
     * A second opening of the same menu before the first frame of the first replaces it.
     */
    fun menuOpening(menu: String) {
        if (!enabled) return
        countsAtOpening[menu] = watched.associateWith(::count)
        val cookie = cookies.incrementAndGet()
        openingOf(menu).intValue = cookie
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        open.put(menu, cookie)?.let { previous -> Trace.endAsyncSection(sectionName(menu), previous) }
        Trace.beginAsyncSection(sectionName(menu), cookie)
    }

    /** The latest opening of [menu] (0: none yet). A snapshot read: see [openings]. */
    internal fun opening(menu: String): Int = openingOf(menu).intValue

    /**
     * The first frame of the opening [cookie] of [menu] has been drawn: closes the section [menuOpening]
     * began, if it is still that opening's, and writes to the log (tag `FluidifyTrace`) how many times each
     * [watched] body ran for it: `menu=airpods-quick root+0 player-slot+1 airpods-quick+2 airpods-capsule+0`.
     * The phone's measurement plan reads it with `adb logcat -s FluidifyTrace`.
     */
    fun menuFirstFrame(menu: String, cookie: Int) {
        if (!enabled || openingOf(menu).intValue != cookie) return
        countsAtOpening.remove(menu)?.let { before ->
            val woke = watched.joinToString(" ") { name -> "$name+${count(name) - (before[name] ?: 0)}" }
            runCatching { android.util.Log.i("FluidifyTrace", "menu=$menu $woke") }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        if (open.remove(menu, cookie)) Trace.endAsyncSection(sectionName(menu), cookie)
    }

    /** Whether the section of [menu] is still open (for the tests). */
    fun isOpen(menu: String): Boolean = open.containsKey(menu) || countsAtOpening.containsKey(menu)

    /** What woke up for [menu] since it was asked for, before its first frame (for the tests). */
    fun sinceOpening(menu: String, name: String): Int? = countsAtOpening[menu]?.let { count(name) - (it[name] ?: 0) }

    /** How many times the body marked [name] has run since the last [resetCounts]. */
    fun count(name: String): Int = counts[name]?.get() ?: 0

    fun resetCounts() = counts.clear()

    internal fun recomposed(name: String) {
        counts.getOrPut(name) { AtomicInteger() }.incrementAndGet()
    }
}

/**
 * Counts one run of the body this is called from, under [name].
 *
 * Not restartable and so not skippable: it runs exactly when its caller's body runs, which is what
 * is being counted. The count is taken after the composition is applied, so a composition that was
 * thrown away does not count.
 */
@Composable
@NonRestartableComposable
internal fun RecompositionMark(name: String) {
    if (FluidifyTrace.enabled) SideEffect { FluidifyTrace.recomposed(name) }
}

/**
 * Closes the trace section of [menu] once the menu has really been drawn (revisione, medio).
 *
 * The menus are drawn by a host, not where they are declared: a portal registers with the modal host in
 * an effect of the frame in which it becomes visible, and the host composes, lays out and draws the pane
 * in the **next** frame. Until the review the section closed at the start of that next frame, before the
 * host had composed or drawn anything, and the measures came out lower than the truth. Now it waits two
 * frames: `withFrameNanos` resumes at the start of a frame, after the previous one has been drawn, so the
 * second resumption is after the host's frame was drawn. The section covers the tap, the composition it
 * caused, the host's composition and the pane's first draw.
 *
 * [inPlace]: a pane drawn where it is declared, without a host (the earbuds' settings over the player), is
 * drawn in the frame it is composed in, and its section closes one frame after it (ricontrollo, minore: it
 * counted the host's frame it does not have).
 *
 * Keyed on each opening ([FluidifyTrace.opening]), not only on [visible]: a menu opened again while it
 * is still on screen (another track's menu over the first) is a new opening, waited for and closed on its
 * own. It used to stay open until the next opening ended it, with that much time in it.
 */
@Composable
internal fun MenuFirstFrame(menu: String, visible: Boolean, inPlace: Boolean = false) {
    if (!FluidifyTrace.enabled) return
    val opening = FluidifyTrace.opening(menu)
    LaunchedEffect(visible, opening) {
        if (!visible || opening == 0) return@LaunchedEffect
        if (!inPlace) withFrameNanos { } // The host's frame: the pane is composed and drawn in it.
        withFrameNanos { } // The one after: that frame has been drawn.
        FluidifyTrace.menuFirstFrame(menu, opening)
    }
}
