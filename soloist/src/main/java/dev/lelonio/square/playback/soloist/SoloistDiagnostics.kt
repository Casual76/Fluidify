// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** The exported record contains only event templates and bounded audio fields. */
class SoloistDiagnostics(
    private val capacity: Int = 400,
    private val now: () -> Long = System::currentTimeMillis,
) {
    enum class Kind { ENGINE, PROCESS, LOG, SOCKET, DOWNLOAD, FALLBACK, AUDIO, PAIRING }

    enum class Event(val kind: Kind, val label: String) {
        START_FAILED(Kind.ENGINE, "start failed"),
        STOPPED(Kind.PROCESS, "stopped"),
        STOP_FAILED(Kind.PROCESS, "process stop failed"),
        STRAYS_STOPPED(Kind.PROCESS, "leftover processes stopped"),
        RETRY(Kind.ENGINE, "retry requested"),
        RESTART_DEFERRED(Kind.ENGINE, "build restart deferred while playing"),
        RESTARTING(Kind.ENGINE, "restarting"),
        QUALITY_CHANGED(Kind.ENGINE, "quality changed"),
        NO_KEY(Kind.ENGINE, "missing key"),
        LAUNCH_CANCELLED(Kind.PROCESS, "launch cancelled"),
        STARTED(Kind.PROCESS, "started"),
        EXITED(Kind.PROCESS, "exited"),
        ROLLED_BACK(Kind.DOWNLOAD, "previous build restored"),
        RENEWAL_NEEDED(Kind.DOWNLOAD, "renewal needed"),
        BUILD_EXPIRED(Kind.FALLBACK, "build expired"),
        SYSCALL_REFUSED(Kind.LOG, "sandbox refused a system call"),
        LAUNCH_ERROR(Kind.PROCESS, "launcher reported an error"),
        LOG_PROBLEM(Kind.LOG, "process reported a problem"),
        ACCOUNT_MISMATCH(Kind.FALLBACK, "account mismatch"),
        ACCOUNT_CONFIRMED(Kind.ENGINE, "account confirmed"),
        NETWORK_RETRY(Kind.ENGINE, "retrying sign-in after network error"),
        SOCKET_OPENED(Kind.SOCKET, "control connection opened"),
        SOCKET_ERROR(Kind.SOCKET, "control error"),
        PAIR_FINISHED(Kind.PAIRING, "pairing completed"),
        PAIR_ADVERTISED(Kind.PAIRING, "pairing advertised"),
        NEW_BUILD(Kind.DOWNLOAD, "new build available"),
        CHECK_FAILED(Kind.DOWNLOAD, "update check failed"),
        ASKED(Kind.DOWNLOAD, "update offered"),
        INSTALLED(Kind.DOWNLOAD, "build installed"),
        UP_TO_DATE(Kind.DOWNLOAD, "build up to date"),
        DOWNLOAD_FAILED(Kind.DOWNLOAD, "download failed"),
        AUDIO_ERROR(Kind.AUDIO, "audio error"),
        PCM_FORMAT(Kind.AUDIO, "stream format"),
    }

    data class Entry(val at: Long, val kind: Kind, val message: String)
    private val entries = ArrayDeque<Entry>()

    fun add(event: Event) = append(event, event.label)

    fun pcm(format: Int, rate: Int, channels: Int, supported: Boolean) {
        if (!supported || format !in 0..31 || rate !in 8_000..384_000 || channels !in 1..8) {
            append(Event.PCM_FORMAT, "unsupported stream format")
            return
        }
        append(Event.PCM_FORMAT, "stream format $format, $rate Hz, $channels ch")
    }

    private fun append(event: Event, message: String) {
        synchronized(entries) {
            entries.addLast(Entry(now(), event.kind, message))
            while (entries.size > capacity) entries.removeFirst()
        }
    }

    fun entries(): List<Entry> = synchronized(entries) { entries.toList() }

    fun clear() = synchronized(entries) { entries.clear() }

    fun dump(): String {
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
        return entries().joinToString("\n") { "${format.format(Date(it.at))} ${it.kind.name.lowercase()} ${it.message}" }
    }
}
