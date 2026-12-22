// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

/**
 * The level of librespot's own samples, which two things lower for a while: a
 * notification that asks the music to step back ([duck]), and the end of a
 * sleep timer ([fade]). Two levels that multiply, as Soloist's (A-7, 22/12).
 *
 * Each of them used to read the engine's volume, lower it, and put back what it
 * had read. With the two at once one put back what the other had lowered, and
 * the next play was at a level of chance, with the phone's slider where it
 * should be. Nothing else touches that volume any more (R-11), so it stayed so
 * until the app was closed.
 *
 * The level they lower is read when the first of them begins and put back when
 * the last of them ends.
 */
class EngineLevel(private val read: () -> Int?, private val write: (Int) -> Unit) {
    private var whole: Int? = null

    var duck = 1f
        @Synchronized set(value) { if (field != value) { field = value; apply() } }

    var fade = 1f
        @Synchronized set(value) { if (field != value) { field = value; apply() } }

    private fun apply() {
        val level = whole ?: read() ?: return
        write((level * duck * fade).toInt())
        whole = level.takeUnless { duck == 1f && fade == 1f }
    }
}
