// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Soloist's diagnostic record: the last [capacity] things that happened to it
 * (starts, exits and their codes, fallbacks and why, downloads and their
 * SHA-256, errors from its log, system calls the sandbox refused), for the
 * Soloist page and a problem report. Every line goes through
 * [SoloistKeys.redact] first: the key never gets in.
 */
class SoloistDiagnostics(
    private val capacity: Int = 400,
    private val now: () -> Long = System::currentTimeMillis,
    private val key: () -> String? = { null },
) {
    enum class Kind { ENGINE, PROCESS, LOG, SOCKET, DOWNLOAD, FALLBACK, AUDIO, PAIRING }

    data class Entry(val at: Long, val kind: Kind, val message: String)

    private val entries = ArrayDeque<Entry>()

    fun add(kind: Kind, message: String) {
        val clean = SoloistKeys.redact(message, key()).take(MAX_LINE)
        synchronized(entries) {
            entries.addLast(Entry(now(), kind, clean))
            while (entries.size > capacity) entries.removeFirst()
        }
    }

    fun entries(): List<Entry> = synchronized(entries) { entries.toList() }

    fun clear() = synchronized(entries) { entries.clear() }

    /** As text, oldest first, UTC times. */
    fun dump(): String {
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
        return entries().joinToString("\n") { "${format.format(Date(it.at))} ${it.kind.name.lowercase()} ${it.message}" }
    }

    private companion object {
        const val MAX_LINE = 600
    }
}
