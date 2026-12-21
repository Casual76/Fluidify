// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * The record of what Soloist did, shown on its page and copied from there.
 * Each entry is an event's fixed label, and since 14/12 may carry Soloist's
 * own words after it ([add] with a detail): passed through [SoloistScrub] by
 * the engine, so with no account, token, address or long number, and through
 * its exclusion once more here ([SoloistScrub.known], re-check of 14/12):
 * whatever a caller passes, only what a known pattern says enters the record.
 * A detail said again right after itself is one entry, «×N».
 */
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
        LOG_WARNING(Kind.LOG, "process warned"),
        GUARD(Kind.PROCESS, "guard"),
        PAIR_NOTE(Kind.PAIRING, "pairing"),
        CONTROL_NOTE(Kind.SOCKET, "control"),
        ACCOUNT_SEEN(Kind.ENGINE, "account seen"),
        PAIR_EXIT(Kind.PAIRING, "pairing process ended"),
        PAIR_REGISTERED(Kind.PAIRING, "announcement registered"),
        PAIR_REGISTRATION_FAILED(Kind.PAIRING, "announcement failed"),
        NO_CONTROL(Kind.PAIRING, "connected, but Fluidify cannot reach Soloist: stopped, session kept"),
        ACCOUNT_MISMATCH(Kind.FALLBACK, "account mismatch"),
        ACCOUNT_CONFIRMED(Kind.ENGINE, "account confirmed"),
        NETWORK_RETRY(Kind.ENGINE, "retrying sign-in after network error"),
        SIGNED_OUT(Kind.ENGINE, "Soloist says it is signed out, starting again to be sure"),
        SOCKET_CONNECTING(Kind.SOCKET, "control connection attempt"),
        SOCKET_OPENED(Kind.SOCKET, "control connection opened"),
        SOCKET_FAILED(Kind.SOCKET, "control connection failed"),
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

    /** The last detailed entry and how many times in a row it was said. */
    private var repeated: Pair<String, Int>? = null

    fun add(event: Event) = append(event, event.label)

    /** The event with Soloist's words after it ([detail], cleaned by [SoloistScrub], kept only as [SoloistScrub.known] lets it). */
    fun add(event: Event, detail: String) {
        val message = if (detail.isBlank()) event.label else "${event.label}: ${SoloistScrub.known(detail)}"
        synchronized(entries) {
            val last = entries.lastOrNull()
            val (said, times) = repeated ?: ("" to 0)
            if (last != null && said == message && last.kind == event.kind) {
                val now = times + 1
                repeated = message to now
                entries[entries.size - 1] = Entry(now(), event.kind, "$message ×$now")
                return
            }
            repeated = message to 1
            entries.addLast(Entry(now(), event.kind, message))
            while (entries.size > capacity) entries.removeFirst()
        }
    }

    fun pcm(format: Int, rate: Int, channels: Int, supported: Boolean) {
        if (!supported || format !in 0..31 || rate !in 8_000..384_000 || channels !in 1..8) {
            append(Event.PCM_FORMAT, "unsupported stream format")
            return
        }
        append(Event.PCM_FORMAT, "stream format $format, $rate Hz, $channels ch")
    }

    private fun append(event: Event, message: String) {
        synchronized(entries) {
            repeated = null
            entries.addLast(Entry(now(), event.kind, message))
            while (entries.size > capacity) entries.removeFirst()
        }
    }

    fun entries(): List<Entry> = synchronized(entries) { entries.toList() }

    fun clear() = synchronized(entries) {
        entries.clear()
        repeated = null
    }

    fun dump(): String {
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
        return entries().joinToString("\n") { "${format.format(Date(it.at))} ${it.kind.name.lowercase()} ${it.message}" }
    }
}
