// SPDX-License-Identifier: GPL-3.0-or-later
package dev.pampa.fluidify.wear.protocol.logic

/**
 * What a downloaded list has after its source was read again: the one place where a reading can take a song away, and so
 * delete it, on the phone and on the watch.
 *
 * A song leaves only on the word of a list that is [whole]: every page of it, as many entries as it says it has, and the
 * address of each. «I could not read it» never means «it was taken out». From any other list the songs that are new come
 * in, and those it does not have stay where they were, after the one they came after. An empty list says nothing: it is
 * far more often a request that half failed than a list somebody emptied.
 */
fun songsAfterReading(had: List<String>, read: List<String>, whole: Boolean): List<String> {
    if (read.isEmpty()) return had
    if (whole) return read
    val there = read.toSet()
    if (had.all { it in there }) return read
    val after = ArrayList(read)
    var before: String? = null
    for (song in had) {
        if (song !in there) after.add(after.lastIndexOf(before) + 1, song)
        before = song
    }
    return after
}
