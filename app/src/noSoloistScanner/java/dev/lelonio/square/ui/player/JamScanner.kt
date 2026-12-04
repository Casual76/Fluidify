// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.player

import android.content.Context

/**
 * A build without Soloist: no Jam, so no code scanner (and none of Google's
 * libraries for it, S7 review point 1). The real one is in src/soloistScanner.
 */
internal object JamScanner {
    const val AVAILABLE = false

    /** Third-party code this build carries for the scanner: none. */
    val licences: List<Pair<String, String>> = emptyList()

    fun scan(context: Context, onToken: (String) -> Unit, onProblem: (JamScanProblem) -> Unit) {
        onProblem(JamScanProblem.FAILED)
    }
}
