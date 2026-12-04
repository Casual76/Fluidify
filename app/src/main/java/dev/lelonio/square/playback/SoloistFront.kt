// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Whether Soloist is the session's player now, for the whole process: the
 * player screen (S6) and the watch's snapshot (S5) say which engine plays.
 * Set by [SoloistLink]; outside it so that readers need no Media3 opt-in.
 */
object SoloistFront {
    val active = MutableStateFlow(false)
}
