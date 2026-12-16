// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods.runtime.android

import android.os.Looper
import kotlinx.coroutines.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers

/** A fixture is closed when its workers are gone, not when they are asked to leave: the next one
 * reads the same preferences. Main keeps serving, because a worker may be returning to it. */
internal fun AirPodsAndroidController.finishWorkers() {
    val job = ReflectionHelpers.getField<CoroutineScope>(this, "processScope").coroutineContext[Job]!!
    job.cancel()
    val end = System.nanoTime() + 5_000_000_000
    while (!job.isCompleted && System.nanoTime() < end) {
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(1)
    }
    check(job.isCompleted) { "workers still running" }
}
