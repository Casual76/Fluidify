package dev.lelonio.square.ui

import android.os.Build
import android.os.Trace
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.SideEffect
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
 *   `fluidify.menu.open.<name>`, from the tap to the frame after the first one the menu was drawn in.
 *   It is what a Perfetto trace is cut on; `atrace` costs nothing when nobody records.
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
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val cookie = cookies.incrementAndGet()
        open.put(menu, cookie)?.let { previous -> Trace.endAsyncSection(sectionName(menu), previous) }
        Trace.beginAsyncSection(sectionName(menu), cookie)
    }

    /**
     * The first frame with [menu] on screen has been drawn: closes the section [menuOpening] began, and
     * writes to the log (tag `FluidifyTrace`) how many times each [watched] body ran for this opening:
     * `menu=airpods-quick root+0 player-slot+1 airpods-quick+2 airpods-capsule+0`. The phone's
     * measurement plan reads it with `adb logcat -s FluidifyTrace`.
     */
    fun menuFirstFrame(menu: String) {
        if (!enabled) return
        countsAtOpening.remove(menu)?.let { before ->
            val woke = watched.joinToString(" ") { name -> "$name+${count(name) - (before[name] ?: 0)}" }
            runCatching { android.util.Log.i("FluidifyTrace", "menu=$menu $woke") }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val cookie = open.remove(menu) ?: return
        Trace.endAsyncSection(sectionName(menu), cookie)
    }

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
 * Closes the trace section of [menu] once it has been on screen for a frame.
 *
 * `withFrameNanos` resumes at the start of the frame *after* the one the menu was first drawn in, so
 * the section covers the tap, the composition it caused, and the whole first frame of the menu.
 */
@Composable
internal fun MenuFirstFrame(menu: String, visible: Boolean) {
    if (!FluidifyTrace.enabled) return
    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        withFrameNanos { }
        FluidifyTrace.menuFirstFrame(menu)
    }
}
