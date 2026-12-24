// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square

import kotlinx.coroutines.CoroutineExceptionHandler

/**
 * For the scopes that live as long as the app and serve something beside it: the widget, the watch, a tile. An error
 * nobody took there closed the whole app, music and all. It goes in the log, that one job ends, and the rest goes on.
 *
 * Not for a screen or for the player: there an error nobody expected has to be seen.
 */
internal fun loggedFailures(tag: String) = CoroutineExceptionHandler { _, failure ->
    android.util.Log.e(tag, "a job of its own ended badly", failure)
}
