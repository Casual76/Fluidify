// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.android

import android.os.Looper
import kotlinx.coroutines.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers

/** A fixture is closed when its workers are gone, not when they are asked to leave: the next one
 * reads the same preferences. Main keeps serving, because a worker may be returning to it. */
internal fun AirPodsAndroidController.finishWorkers() {
    fun job(scope: String) = ReflectionHelpers.getField<CoroutineScope>(this, scope).coroutineContext[Job]!!
    fun await(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!condition() && System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(1)
        }
        check(condition()) { "$what still running" }
    }
    // Stop, Disable and Forget outlive everything else on purpose: let them finish, then cancel.
    val choices = job("userChoices")
    await("choices") { choices.children.none() }
    val workers = job("processScope")
    workers.cancel()
    await("workers") { workers.isCompleted }
    // A teardown still queued on main concludes later, and must not switch off the next receiver.
    ReflectionHelpers.setField(this, "disposed", true)
}
