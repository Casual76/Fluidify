// SPDX-License-Identifier: GPL-3.0-or-later
// The lines read are those Square reads (SoloistEngine.readLog, fa0666d7,
// 1e8b5716, 8e847e28, 6de91320, 45a76710); the reader is Fluidify's.
package dev.lelonio.square.playback.soloist

/**
 * What Soloist says about itself in its log that its WebSocket does not.
 *
 * These are debug lines, not an interface (risk R9 of the plan): any of them
 * may change with a new build. So the reader is tolerant: colour codes and
 * the time and level prefix are ignored, each pattern looks for its words
 * anywhere in the line, a line that matches nothing is simply not an event,
 * and nothing the engine needs to work depends on a line alone (the WebSocket
 * says when Soloist is signed in, the exit code says when its build expired).
 */
sealed interface SoloistLogEvent {
    /** Soloist's Connect sign-in server (ZeroConf), to be announced for it. */
    data class ZeroConf(val port: Int, val path: String) : SoloistLogEvent

    /** Days the build has left; 0 or less once it has expired. */
    data class Expires(val days: Int) : SoloistLogEvent

    data class LoggedIn(val username: String) : SoloistLogEvent

    data class DeviceId(val id: String) : SoloistLogEvent

    data class WebSocket(val port: Int) : SoloistLogEvent

    data class Codec(val name: String) : SoloistLogEvent

    data class Bitrate(val kbps: Int) : SoloistLogEvent

    /** curl could not resolve (6) or reach (7) a host: no network when it signed in. */
    data class NetworkError(val curlCode: Int) : SoloistLogEvent

    /** The DJ's voice ([speech] true) or music is what Soloist prepares next. */
    data class Speech(val speech: Boolean) : SoloistLogEvent

    /** Soloist mixes the next transition itself (a Mix playlist). */
    data object Automix : SoloistLogEvent

    /** Soloist's own crossfade (the account's setting) is on or off for the next song. */
    data class OwnCrossfade(val on: Boolean) : SoloistLogEvent

    /** A system call the app sandbox refused, caught by libsqaudit. */
    data class Seccomp(val syscall: Int) : SoloistLogEvent

    /** The format a stream opened with, from libsqpulse. */
    data class Pcm(val format: Int, val rate: Int, val channels: Int, val supported: Boolean) : SoloistLogEvent

    /** The launcher could not start Soloist (SQLAUNCH ...). */
    data class LaunchError(val message: String) : SoloistLogEvent

    /** An error or a warning line, kept for the diagnostics and the last error shown. */
    data class Problem(val error: Boolean, val message: String) : SoloistLogEvent
}

object SoloistLog {
    private val colour = Regex("\u001B\\[[0-9;?]*[A-Za-z]")
    private val zeroconf = Regex("""ZeroConf service on port (\d{1,5}) path (\S+)""", RegexOption.IGNORE_CASE)
    private val expires = Regex("""expires in (-?\d+) days?""", RegexOption.IGNORE_CASE)
    private val expired = Regex("""\b(client|build) (has )?expired\b""", RegexOption.IGNORE_CASE)
    private val account = Regex("""logged in as ['"]?([^\s'"]+)""", RegexOption.IGNORE_CASE)
    private val device = Regex("""device_id[=:]\s*['"]?([0-9a-fA-F-]{8,})""")
    private val socket = Regex("""websocket server listening on (?:127\.0\.0\.1|localhost|\[::1\]):(\d{1,5})""", RegexOption.IGNORE_CASE)
    private val codec = Regex("""\bcodec:\s*(\w+)""", RegexOption.IGNORE_CASE)
    private val bitrate = Regex("""average bitrate:\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val curl = Regex("""CURL error:\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val seccomp = Regex("""SQSECCOMP syscall=(\d+)""")
    private val pcm = Regex("""^SQPCM (-?\d+) (\d+) (\d+)( unsupported)?""")
    private val level = Regex("""\s([EW])\s\[""")

    /** The line as it reads without terminal colours. */
    fun clean(raw: String): String = raw.replace(colour, "").trimEnd()

    /** Every event in [raw] (one line can say two things). */
    fun read(raw: String): List<SoloistLogEvent> {
        val line = clean(raw)
        if (line.isBlank()) return emptyList()
        val events = mutableListOf<SoloistLogEvent>()
        zeroconf.find(line)?.let { m -> m.port(1)?.let { events += SoloistLogEvent.ZeroConf(it, m.groupValues[2]) } }
        expires.find(line)?.let { m -> m.groupValues[1].toIntOrNull()?.let { events += SoloistLogEvent.Expires(it) } }
            ?: expired.find(line)?.let { events += SoloistLogEvent.Expires(0) }
        account.find(line)?.let { events += SoloistLogEvent.LoggedIn(it.groupValues[1]) }
        device.find(line)?.let { events += SoloistLogEvent.DeviceId(it.groupValues[1].lowercase()) }
        socket.find(line)?.let { m -> m.port(1)?.let { events += SoloistLogEvent.WebSocket(it) } }
        bitrate.find(line)?.let { m -> m.groupValues[1].toIntOrNull()?.takeIf { it > 0 }?.let { events += SoloistLogEvent.Bitrate(it) } }
        codec.find(line)?.let { events += SoloistLogEvent.Codec(it.groupValues[1].lowercase()) }
        curl.find(line)?.let { m ->
            m.groupValues[1].toIntOrNull()?.takeIf { it == 6 || it == 7 }?.let { events += SoloistLogEvent.NetworkError(it) }
        }
        if ("GainCalculator" in line && "is_speech" in line) {
            when {
                Regex("""is_speech:\s*true""").containsMatchIn(line) -> events += SoloistLogEvent.Speech(true)
                Regex("""is_speech:\s*false""").containsMatchIn(line) -> events += SoloistLogEvent.Speech(false)
            }
        }
        if ("calculateAutoTransition" in line && line.endsWith("YES")) events += SoloistLogEvent.Automix
        if ("getAudioTransition" in line) {
            when {
                "crossfade" in line -> events += SoloistLogEvent.OwnCrossfade(true)
                "gapless" in line -> events += SoloistLogEvent.OwnCrossfade(false)
            }
        }
        seccomp.find(line)?.let { m -> m.groupValues[1].toIntOrNull()?.let { events += SoloistLogEvent.Seccomp(it) } }
        pcm.find(line)?.let { m ->
            val f = m.groupValues[1].toIntOrNull()
            val r = m.groupValues[2].toIntOrNull()
            val c = m.groupValues[3].toIntOrNull()
            if (f != null && r != null && c != null) events += SoloistLogEvent.Pcm(f, r, c, m.groupValues[4].isEmpty())
        }
        if (line.startsWith("SQLAUNCH")) events += SoloistLogEvent.LaunchError(line.removePrefix("SQLAUNCH").trim())
        level.find(line)?.let { m ->
            if (events.isEmpty()) events += SoloistLogEvent.Problem(m.groupValues[1] == "E", message(line))
        }
        return events
    }

    /** What a log line says, without its time, level and source prefix ("... E [src] message"). */
    fun message(line: String): String {
        val clean = clean(line)
        val bracket = clean.indexOf("] ")
        return (if (bracket >= 0) clean.substring(bracket + 2) else clean).trim()
    }

    private fun MatchResult.port(group: Int): Int? = groupValues[group].toIntOrNull()?.takeIf { it in 1..65535 }
}
