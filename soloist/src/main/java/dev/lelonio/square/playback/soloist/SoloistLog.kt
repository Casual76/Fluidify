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

    /**
     * A line of libsqguard (`SQGUARD ...`) or the launcher's word that it
     * refused to run as Crashpad's handler: Fluidify's own, with no address
     * but the loopback marker and nothing of the account.
     */
    data class Guard(val text: String) : SoloistLogEvent

    /**
     * A line that says how the pairing or the control channel goes and that no
     * event above carries (14/12: what tells H2 from H4 at the next test on the
     * phone). Its text still goes through [SoloistScrub] before it is kept.
     */
    data class Note(val about: About, val text: String) : SoloistLogEvent {
        enum class About { PAIRING, CONTROL }
    }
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
    private val pairingNote = Regex("""(?i)addUser|zeroconf|--pair\b|credentials|getInfo""")
    // Not a «listening on» line: with a good port it is the WebSocket event, with a bad one nothing.
    private val controlNote = Regex("""(?i)^(?!.*websocket server listening)(?:.*websocket|ws:|api:)""")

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
        when {
            line.startsWith("SQGUARD") -> events += SoloistLogEvent.Guard(line.removePrefix("SQGUARD").trim())
            line.startsWith("SQLAUNCH crashpad") -> events += SoloistLogEvent.Guard(line.removePrefix("SQLAUNCH").trim())
            line.startsWith("SQLAUNCH") -> events += SoloistLogEvent.LaunchError(line.removePrefix("SQLAUNCH").trim())
        }
        level.find(line)?.let { m ->
            if (events.isEmpty()) events += SoloistLogEvent.Problem(m.groupValues[1] == "E", message(line))
        }
        // A note only where nothing else says it: the lines above keep reading as one event each.
        if (events.isEmpty() || events.all { it is SoloistLogEvent.DeviceId }) {
            val text = message(line)
            when {
                pairingNote.containsMatchIn(text) -> events += SoloistLogEvent.Note(SoloistLogEvent.Note.About.PAIRING, text)
                controlNote.containsMatchIn(text) -> events += SoloistLogEvent.Note(SoloistLogEvent.Note.About.CONTROL, text)
            }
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

/**
 * Soloist's own words as the app may keep and show them (14/12): the text of
 * an error, a warning or a note, with what could tell who the listener is
 * taken out. The key ([SoloistKeys.redact]) and the account's names first,
 * then what looks like one: a URL's user, query and fragment (relative ones
 * too), an e-mail, «logged in as …», a user's path, a token (Bearer, Basic,
 * a JWT), a field that names a person, a device or a secret (in JSON, in a
 * form body, camelCase or not, its value whole up to the closing quote), an
 * mDNS host name, an IP address (but the loopback, which says how the control
 * socket goes) and a MAC, a long hex, base64 or Spotify id (with or without
 * digits), a long number; Soloist's home becomes `~`. At most [MAX] characters.
 *
 * The full text, untouched but for the key, is only in the test builds' file
 * ([SoloistFullLog]); the shareable log filters what is kept here once more
 * ([SoloistShareableLog]).
 */
object SoloistScrub {
    const val MAX = 200

    private val email = Regex("""[A-Za-z0-9._%+-]+(?:@|%40)[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val loggedIn = Regex("""(?i)(logged in as\s+)(?:"[^"]*"?|'[^']*'?|[^\s'",;]+)""")
    private val spotifyUser = Regex("""(?i)(spotify:user:)[^\s:'",;]+""")
    private val userPath = Regex("""(?i)(/users?/)(?!\[)[^/\s?#"'<>]+""")
    private val spotifyId = Regex("""(?i)\b(spotify:(?!user:)[a-z]+:)[A-Za-z0-9]{16,}""")
    private val bearer = Regex("""(?i)\b(bearer\s+)(?!\[)[^\s'",;&]+""")
    private val basic = Regex("""(?i)\b(basic\s+)[A-Za-z0-9+/]{8,}={0,2}""")
    private val jwt = Regex("""\beyJ[A-Za-z0-9_-]{4,}\.[A-Za-z0-9_-]{4,}(?:\.[A-Za-z0-9_-]*)?""")
    private val url = Regex("""(?i)\b([a-z][a-z0-9+.-]*://)(?:[^\s/?#@"'<>]*@)?([^\s?#"'<>]*)(\?[^\s#"'<>]*)?(#[^\s"'<>]*)?""")
    // A query or a fragment with a «name=value» in it, after a relative path or a bare name ("/zc?action=…").
    private val query = Regex("""(?<=[\w/.~%-])\?(?=[^\s#"'<>?]*=)[^\s#"'<>]*""")
    private val fragment = Regex("""(?<=[\w/.~%-])#(?=[^\s"'<>#]*=)[^\s"'<>]*""")
    private val mdnsHost = Regex("""(?i)(?<![\w.-])[a-z0-9][a-z0-9-]*\.local\b""")
    private val mac = Regex("""(?i)\b[0-9a-f]{2}(?:[:-][0-9a-f]{2}){5}\b""")
    private val ipv4 = Regex("""(?<![\w.])(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})(?![\w.])""")
    // Up to eight groups and a port ("…:7334:443" reads as a ninth group); never a time with its fraction.
    private val ipv6 = Regex("""(?i)(?<![\w:.])[0-9a-f]{0,4}(?::[0-9a-f]{0,4}){2,8}(?:%[\w.-]+)?(?::\d{1,5})?(?![\w:%]|\.\d)""")
    private val loopbackWithPort = Regex("""::1?:\d{1,5}""")
    private val hex = Regex("""(?i)\b[0-9a-f]{16,}\b""")
    private val dashedId = Regex("""(?i)\b[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\b""")
    private val padded = Regex("""(?<![\w+/=-])[A-Za-z0-9+/_-]{12,}={1,2}(?![\w+/=-])""")
    private val opaque = Regex("""[A-Za-z0-9+/_-]{22,}={0,2}""")
    private val digits = Regex("""(?<![\w])\d{7,}(?![\w])""")
    private val space = Regex("""\s+""")

    // ---- fields: «name=value», «name: value», "name":"value", 'name': 'value'

    private val fieldName = Regex("""(?<![\w.])(["']?)([A-Za-z][\w.-]*)\1\s*[=:]\s*""")

    /** Words a field's name contains (any case, without «_», «-», «.») when its value may tell who the listener is. */
    private val sensitiveWords = listOf(
        "user", "name", "account", "login", "mail", "owner", "token", "password", "passwd", "passphrase", "pwd",
        "secret", "blob", "credential", "key", "auth", "cookie", "alias", "phone", "ssid", "sessionid", "signature",
    )
    private val marker = Regex("""\[(?:account|hidden|ip|id|n|mac|email|token|host)]|${SoloistKeys.MASK}""")
    private val word = Regex("""\[(?:account|hidden|ip|id|n|mac|email|token|host)]|[^\s,;&|)\]}"<>]+""")
    private val looksLikeField = Regex("""^["']?[A-Za-z][\w.-]*["']?[=:]""")
    private val scheme = Regex("""(?i)bearer|basic|digest|negotiate|token""")
    private val kept = setOf("null", "true", "false")

    /** A bare word before «:» that is a field, not a module's tag ("user: …", not "login5: error …"). */
    private val fieldWords = setOf(
        "user", "username", "name", "account", "email", "mail", "owner", "login", "password", "passwd", "pwd", "passphrase",
        "token", "secret", "blob", "credential", "credentials", "key", "apikey", "cookie", "phone", "alias", "aliases", "ssid",
        "authorization", "signature",
    )

    /**
     * Whether the value after this name may tell who the listener is. After «=», in quotes, or for a
     * compound name (camelCase, «_», «-», «.»), any name with one of [sensitiveWords] in it; a plain word
     * before «:» only if it is one of [fieldWords] (Soloist's modules tag their lines «login5: …»).
     */
    private fun sensitive(name: String, quoted: Boolean, equals: Boolean): Boolean {
        val plain = name.lowercase().filter(Char::isLetterOrDigit)
        if (sensitiveWords.none { it in plain }) return false
        val compound = name.any { it == '_' || it == '-' || it == '.' } || name.drop(1).any(Char::isUpperCase)
        return equals || quoted || compound || plain in fieldWords
    }

    /** Every sensitive field's value hidden; the other fields' values are read on, for the fields in them. */
    private fun hideFields(text: String): String {
        val out = StringBuilder(text.length)
        var at = 0
        while (at < text.length) {
            val name = fieldName.find(text, at) ?: break
            val end = name.range.last + 1
            out.append(text, at, end)
            at = end
            val equals = '=' in name.value
            if (!sensitive(name.groupValues[2], quoted = name.groupValues[1].isNotEmpty(), equals = equals)) continue
            val (valueEnd, hidden) = value(text, end, oneWord = equals) ?: continue
            out.append(hidden)
            at = valueEnd
        }
        out.append(text, at, text.length)
        return out.toString()
    }

    /**
     * The value at [start] and what it becomes, or null to leave it (an object, a marker, nothing).
     * Not quoted, it is one word after «=» (a log quotes a value with spaces, a form body encodes
     * them: «token=abc from …» goes on), and the words up to a delimiter or the next field after «:»
     * («deviceName: Telefono di Mario, port=…»).
     */
    private fun value(text: String, start: Int, oneWord: Boolean): Pair<Int, String>? {
        if (start >= text.length) return null
        val first = text[start]
        if (first == '"' || first == '\'') {
            var i = start + 1
            while (i < text.length && text[i] != first) i += if (text[i] == '\\') 2 else 1
            val closed = i < text.length
            val inner = text.substring(start + 1, minOf(i, text.length))
            val end = if (closed) i + 1 else text.length
            val keep = inner.isEmpty() || inner.lowercase() in kept || marker.matches(inner)
            return end to if (keep) text.substring(start, end) else "$first[hidden]" + (if (closed) "$first" else "")
        }
        if (first == '{') return null
        if (first == '[') {
            if (marker.matchAt(text, start) != null) return null
            val close = text.indexOf(']', start)
            if (close < 0 || '{' in text.substring(start, close)) return null
            return close + 1 to "[hidden]"
        }
        val words = mutableListOf<String>()
        var at = start
        var next: MatchResult? = word.matchAt(text, at) ?: return null
        while (next != null) {
            words += next.value
            at = next.range.last + 1
            var gap = at
            while (gap < text.length && (text[gap] == ' ' || text[gap] == '\t')) gap++
            if (gap == at || oneWord) break
            next = word.matchAt(text, gap)?.takeUnless { looksLikeField.containsMatchIn(it.value) }
            if (next != null) at = gap
        }
        val shown = words.mapIndexed { i, w ->
            when {
                marker.matches(w) -> w
                i == 0 && words.size > 1 && scheme.matches(w) -> w
                w.lowercase() in kept && words.size == 1 -> w
                else -> "[hidden]"
            }
        }
        val joined = shown.fold(mutableListOf<String>()) { acc, w ->
            if (!(w == "[hidden]" && acc.lastOrNull() == "[hidden]")) acc += w
            acc
        }.joinToString(" ")
        return at to joined
    }

    /** A run of letters with no digits that switches case as random text does, not as words do. */
    private fun looksRandom(run: String): Boolean {
        val letters = run.count(Char::isLetter)
        if (letters < 20 || run.none(Char::isUpperCase) || run.none(Char::isLowerCase)) return false
        val switches = run.zipWithNext().count { (a, b) -> a.isLetter() && b.isLetter() && a.isUpperCase() != b.isUpperCase() }
        return switches * 3 >= letters
    }

    fun clean(
        text: String,
        names: List<String?> = emptyList(),
        key: String? = null,
        home: String? = null,
    ): String {
        var out = SoloistKeys.redact(text, key)
        home?.takeIf { it.length > 1 }?.let { out = out.replace(it, "~") }
        // A URL's user and query first (a «user:pw@host» is not an e-mail), then e-mails, then the names.
        out = url.replace(out) { m ->
            val query = if (m.groupValues[3].isNotEmpty()) "?…" else ""
            m.groupValues[1] + m.groupValues[2] + query
        }
        out = query.replace(out, "?…")
        out = fragment.replace(out, "#…")
        out = email.replace(out, "[email]")
        names.filterNotNull().map(String::trim).filter { it.length >= 2 }.distinct().sortedByDescending { it.length }.forEach { name ->
            out = out.replace(Regex(Regex.escape(name), RegexOption.IGNORE_CASE), "[account]")
        }
        out = loggedIn.replace(out) { it.groupValues[1] + "[account]" }
        out = spotifyUser.replace(out) { it.groupValues[1] + "[account]" }
        out = userPath.replace(out) { it.groupValues[1] + "[account]" }
        out = bearer.replace(out) { it.groupValues[1] + "[hidden]" }
        out = basic.replace(out) { it.groupValues[1] + "[hidden]" }
        out = jwt.replace(out, "[token]")
        out = hideFields(out)
        out = mdnsHost.replace(out, "[host].local")
        out = mac.replace(out, "[mac]")
        // IPv6 first: «::ffff:192.168.1.5» keeps its prefix and loses its address.
        out = ipv6.replace(out) { m ->
            val v = m.value
            val address = v.substringBefore('%')
            when {
                address == "::1" || address == "::" || loopbackWithPort.matches(v) -> v
                "::" in address || address.count { it == ':' } >= 5 -> "[ip]"
                else -> v
            }
        }
        out = ipv4.replace(out) { m ->
            val parts = (1..4).map { m.groupValues[it].toInt() }
            when {
                parts.any { it > 255 } -> m.value
                parts[0] == 127 || parts.all { it == 0 } -> m.value
                else -> "[ip]"
            }
        }
        out = spotifyId.replace(out) { it.groupValues[1] + "[id]" }
        out = dashedId.replace(out, "[id]")
        out = hex.replace(out, "[id]")
        out = padded.replace(out) { m -> if (m.value.any(Char::isLetter)) "[id]" else m.value }
        out = opaque.replace(out) { m ->
            val v = m.value
            if (v.any(Char::isDigit) && v.any(Char::isLetter) || looksRandom(v)) "[id]" else v
        }
        out = digits.replace(out, "[n]")
        out = space.replace(out, " ").trim()
        return if (out.length > MAX) out.take(MAX - 1).trimEnd() + "…" else out
    }
}
