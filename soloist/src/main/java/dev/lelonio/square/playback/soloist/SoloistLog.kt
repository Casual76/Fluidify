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
    // The Linux player probes PipeWire before it opens our PulseAudio sink (SQPCM).
    private val pipeWireProbe = Regex("""\bPipewire\s+initialization\s+failed!!\s*$""", RegexOption.IGNORE_CASE)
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
            if (events.isEmpty()) {
                val text = message(line)
                events += SoloistLogEvent.Problem(m.groupValues[1] == "E" && !pipeWireProbe.containsMatchIn(text), text)
            }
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
 * Soloist's own words as the app may keep, show and let leave the phone (14/12, and the re-check
 * of 14/12): the text of an error, a warning or a note, which reaches the page's log, its copy,
 * «Report a problem» and the last error. In two passes.
 *
 * The first takes out what it recognises, and says what it was: the key ([SoloistKeys.redact]),
 * the account's names and the phone's (`[device name]`), Soloist's home (`~`), a Cookie header
 * whole, a URL's user, query and fragment (relative ones too), an e-mail, «logged in as …», a
 * user's path, a token (Bearer, Basic, a JWT), a field that names a person, a device or a secret
 * (in JSON, escaped or not, in a form body; camelCase, lower case or of two words; its value whole
 * to the closing quote, an object or a list under it whole), an mDNS host name, an IP address (but
 * the loopback, which says how the control socket goes) and a MAC, the text in quotes but for a
 * JSON key and a few safe values (a device's or a track's name, final touches of 14/12), a long
 * hex, base64 or Spotify id, a long number, a phone number in groups.
 *
 * The second is the guarantee ([known]): twice a list of what to hide missed a case (the review
 * and the re-check of 14/12), so in the end only what a known, safe pattern says is kept, and all
 * else becomes `[hidden]`. At most [MAX] characters.
 *
 * The full text, untouched but for the key, is only in the test builds' file ([SoloistFullLog]);
 * the shareable log filters what is kept here once more ([SoloistShareableLog]).
 */
object SoloistScrub {
    const val MAX = 200
    const val HIDDEN = "[hidden]"
    const val DEVICE = "[device name]"

    private val email = Regex("""[A-Za-z0-9._%+-]+(?:@|%40)[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val loggedIn = Regex("""(?i)(logged in as\s+)(?:"[^"]*"?|'[^']*'?|[^\s'",;]+)""")
    private val spotifyUser = Regex("""(?i)(spotify:user:)[^\s:'",;]+""")
    private val userPath = Regex("""(?i)(/users?/)(?!\[)[^/\s?#"'<>]+""")
    private val spotifyId = Regex("""(?i)\b(spotify:(?!user:)[a-z]+:)[A-Za-z0-9]{16,}""")
    private val bearer = Regex("""(?i)\b(bearer\s+)(?!\[)[^\s'",;&]+""")
    private val basic = Regex("""(?i)\b(basic\s+)[A-Za-z0-9+/]{8,}={0,2}""")
    private val jwt = Regex("""\beyJ[A-Za-z0-9_-]{4,}\.[A-Za-z0-9_-]{4,}(?:\.[A-Za-z0-9_-]*)?""")
    // Every cookie of the header, not only the first («sp_t=…; sp_dc=…»): to the end of the line.
    private val cookie = Regex("""(?i)\b((?:set-)?cookie\s*:\s*)[^\r\n]*""")
    private val url = Regex("""(?i)\b([a-z][a-z0-9+.-]*://)(?:[^\s/?#@"'<>]*@)?([^\s?#"'<>]*)(\?[^\s#"'<>]*)?(#[^\s"'<>]*)?""")
    // A query or a fragment with a «name=value» in it, after a relative path or a bare name ("/zc?action=…").
    private val query = Regex("""(?<=[\w/.~%-])\?(?=[^\s#"'<>?]*=)[^\s#"'<>]*""")
    private val fragment = Regex("""(?<=[\w/.~%-])#(?=[^\s"'<>#]*=)[^\s"'<>]*""")
    private val mdnsHost = Regex("""(?i)(?<![\w.-])[a-z0-9][a-z0-9-]*\.local\b""")
    private val mac = Regex("""(?i)\b[0-9a-f]{2}(?:[:-][0-9a-f]{2}){5}\b""")
    private val ipv4 = Regex("""(?<![\w.])(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})(?![\w.])""")
    // Up to eight groups and a port ("…:7334:443" reads as a ninth group), or groups ending in an IPv4
    // ("64:ff9b::192.0.2.33": the prefix goes too); never a time with its fraction.
    private val ipv6 = Regex(
        """(?i)(?<![\w:.])(?:[0-9a-f]{0,4}(?::[0-9a-f]{0,4}){1,6}:\d{1,3}(?:\.\d{1,3}){3}|[0-9a-f]{0,4}(?::[0-9a-f]{0,4}){2,8})""" +
            """(?:%[\w.-]+)?(?::\d{1,5})?(?![\w:%]|\.\d)""",
    )
    private val loopbackWithPort = Regex("""::1?:\d{1,5}""")
    private val mappedLoopback = Regex("""(?i)^::ffff:127(?:\.\d{1,3}){3}(?::\d{1,5})?$""")
    // Groups that make a phone number together: three or more short ones ("+39 333 123 4567"), or two
    // with eight digits or more ("0571 123456", "3331-234567"; final touches of 14/12). A date stays, and
    // so does a decimal ("1234.5678": two groups by «.» are not a number to call).
    private val phoneGroups = Regex("""(?<![\p{L}\p{N}_.:/-])\+?\d{1,4}(?:[ .-]\d{1,8}){1,5}(?![\p{L}\p{N}_]|[.:-]\d)""")
    private val twoGroups = Regex("""\+?\d+[ -]\d+""")
    private val date = Regex("""\d{4}-\d{2}-\d{2}""")
    private val hex = Regex("""(?i)\b[0-9a-f]{16,}\b""")
    private val dashedId = Regex("""(?i)\b[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\b""")
    private val padded = Regex("""(?<![\w+/=-])[A-Za-z0-9+/_-]{12,}={1,2}(?![\w+/=-])""")
    private val opaque = Regex("""[A-Za-z0-9+/_-]{22,}={0,2}""")
    private val digits = Regex("""(?<![\w])\d{7,}(?![\w])""")
    private val space = Regex("""\s+""")

    // ---- fields: «name=value», «name: value», "name":"value", \"name\":\"value\", 'name': 'value', "two words": …

    private val fieldName = Regex("""(?<![\w.\\])(?:(\\?["'])([^"'\\\n]{1,64}?)\1|([A-Za-z_][\w.-]*(?: [A-Za-z][\w-]*)?))\s*[=:]\s*""")

    /** Words a field's name contains (any case, without «_», «-», «.») when its value may tell who the listener is. */
    private val sensitiveWords = listOf(
        "user", "name", "account", "login", "mail", "owner", "token", "password", "passwd", "passphrase", "pwd",
        "secret", "blob", "credential", "key", "auth", "cookie", "alias", "phone", "ssid", "sessionid", "signature",
    )
    private val marker = Regex("""\[(?:account|hidden|ip|id|n|mac|email|token|host|device name)]|${SoloistKeys.MASK}""")
    private val word = Regex("""\[(?:account|hidden|ip|id|n|mac|email|token|host|device name)]|[^\s,;&|)\]}"<>]+""")
    private val looksLikeField = Regex("""^["']?[A-Za-z_][\w.-]*["']?[=:]""")
    private val scheme = Regex("""(?i)bearer|basic|digest|negotiate|token""")
    private val kept = setOf("null", "true", "false")
    /** A file's name before «:» is not a field ("credentials.json: No such file"). */
    private val fileName = Regex("""(?i)\.(?:json|txt|log|so|sock|pid|port|addr|conf|cfg|xml|db|bin|dat|tmp|bak)$""")

    /** A bare word before «:» that is a field, not a module's tag ("user: …", not "login5: error …"). */
    private val fieldWords = setOf(
        "user", "username", "name", "account", "email", "mail", "owner", "login", "password", "passwd", "pwd", "passphrase",
        "token", "secret", "blob", "credential", "credentials", "key", "apikey", "cookie", "phone", "alias", "aliases", "ssid",
        "authorization", "signature",
    )

    /** A bare word in lower case that ends so is a field too: devicename, accesstoken, clientkey. */
    private val fieldEnds = listOf("name", "token", "key", "secret", "password", "passwd", "user", "mail", "cookie")

    /** Names of an identifier, as one word or two: sessionid, user id. */
    private val idNames = setOf("sessionid", "userid", "deviceid", "clientid", "accountid", "loginid", "ownerid", "playerid")

    /** Two words that make a field's name: «user id», «display name». */
    private val twoWordNames = idNames + setOf(
        "username", "devicename", "accountname", "displayname", "clienttoken", "clientkey", "accesstoken", "refreshtoken",
        "loginname", "fullname", "firstname", "lastname", "realname", "phonenumber", "emailaddress", "ownername", "hostname",
    )

    /**
     * Whether the value after this name may tell who the listener is. After «=», in quotes, or for a
     * compound name (camelCase, «_», «-», «.»), any name with one of [sensitiveWords] in it; a plain word
     * before «:» only if it is one of [fieldWords] or ends as one ([fieldEnds]): Soloist's modules tag
     * their lines «login5: …». Two words, if together they make a name ([twoWordNames]), or else by
     * the second alone ("bad token: …").
     */
    private fun sensitive(name: String, quoted: Boolean, equals: Boolean): Boolean {
        if (fileName.containsMatchIn(name)) return false
        val parts = name.trim().split(' ').filter(String::isNotEmpty)
        if (!quoted && parts.size == 2) {
            val joined = parts.joinToString("").lowercase().filter(Char::isLetterOrDigit)
            return joined in twoWordNames || sensitive(parts[1], quoted = false, equals = equals)
        }
        val plain = name.lowercase().filter(Char::isLetterOrDigit)
        if (plain in idNames) return true
        if (sensitiveWords.none { it in plain }) return false
        val compound = name.any { it == '_' || it == '-' || it == '.' } || name.drop(1).any(Char::isUpperCase)
        return equals || quoted || compound || plain in fieldWords ||
            plain.all(Char::isLetter) && fieldEnds.any { plain.length > it.length && plain.endsWith(it) }
    }

    /** Every sensitive field's value hidden; the other fields' values are read on, for the fields in them. */
    private fun hideFields(text: String): String {
        val out = StringBuilder(text.length)
        var at = 0
        while (at < text.length) {
            val field = fieldName.find(text, at) ?: break
            val end = field.range.last + 1
            out.append(text, at, end)
            at = end
            val quoted = field.groups[1] != null
            val name = if (quoted) field.groupValues[2] else field.groupValues[3]
            val equals = field.value.trimEnd().last() == '='
            if (!sensitive(name, quoted = quoted, equals = equals)) continue
            val (valueEnd, hidden) = value(text, end, oneWord = equals) ?: continue
            out.append(hidden)
            at = valueEnd
        }
        out.append(text, at, text.length)
        return out.toString()
    }

    /** Where the object or list at [start] closes, its quotes read; the end of the text if it was cut. */
    private fun closing(text: String, start: Int): Int {
        var depth = 0
        var quote: Char? = null
        var i = start
        while (i < text.length) {
            val c = text[i]
            if (quote != null) {
                if (c == '\\') i++ else if (c == quote) quote = null
            } else {
                when (c) {
                    '"', '\'' -> quote = c
                    '{', '[' -> depth++
                    '}', ']' -> if (--depth == 0) return i + 1
                }
            }
            i++
        }
        return text.length
    }

    /**
     * The value at [start] and what it becomes, or null to leave it (a marker, nothing, an empty
     * object). In quotes (or escaped quotes, «\"…\"»), to the closing one; an object or a list, whole,
     * whatever names and brackets are inside, to the end of the text if it was cut. Not quoted, one
     * word after «=» (a log quotes a value with spaces, a form body encodes them, and the words after
     * it are left to [known]), and the words up to a delimiter or the next field after «:»
     * («deviceName: Telefono di Mario, port=…»).
     */
    private fun value(text: String, start: Int, oneWord: Boolean): Pair<Int, String>? {
        if (start >= text.length) return null
        if (text.startsWith("\\\"", start)) {
            val close = text.indexOf("\\\"", start + 2)
            val end = if (close < 0) text.length else close + 2
            val inner = text.substring(start + 2, if (close < 0) text.length else close)
            if (inner.isEmpty() || inner.lowercase() in kept || marker.matches(inner)) return null
            return end to "\\\"$HIDDEN" + (if (close < 0) "" else "\\\"")
        }
        val first = text[start]
        if (first == '"' || first == '\'') {
            var i = start + 1
            while (i < text.length && text[i] != first) i += if (text[i] == '\\') 2 else 1
            val closed = i < text.length
            val inner = text.substring(start + 1, minOf(i, text.length))
            val end = if (closed) i + 1 else text.length
            val keep = inner.isEmpty() || inner.lowercase() in kept || marker.matches(inner)
            return end to if (keep) text.substring(start, end) else "$first$HIDDEN" + (if (closed) "$first" else "")
        }
        if (first == '{' || first == '[') {
            if (marker.matchAt(text, start) != null) return null
            val end = closing(text, start)
            if (text.substring(start, end).filterNot(Char::isWhitespace).length == 2) return null
            return end to HIDDEN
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
                else -> HIDDEN
            }
        }
        val joined = shown.fold(mutableListOf<String>()) { acc, w ->
            if (!(w == HIDDEN && acc.lastOrNull() == HIDDEN)) acc += w
            acc
        }.joinToString(" ")
        return at to joined
    }

    // ---- quoted text: what Soloist puts in quotes is a name (final touches of 14/12)

    /** The quotes Soloist and its libraries write, each with the one that closes it. */
    private val quotePairs = mapOf('"' to '"', '\'' to '\'', '«' to '»', '“' to '”', '‘' to '’')
    /** An enumeration's value, as JSON says a state: OK, SMARTPHONE, AUTH_FAILED. */
    private val enumValue = Regex("""[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)*""")
    /** An HTTP status with its reason: '404 Not Found'. */
    private val httpStatus = Regex("""[1-5]\d{2}(?: [A-Z][A-Za-z-]*){0,3}""")

    /**
     * Soloist puts in quotes the names of devices and tracks ("Device 'Living Room' became unavailable"):
     * made of the messages' words as they may be («Shape of You», «Let It Be»), [known] would let them
     * through. So the text in quotes ('…', "…", «…», “…”, ‘…’, \"…\") is hidden, but for a JSON key
     * (after «{» or «,», before «:»), nothing, a mark of the first pass, null, true, false, one
     * token of a safe shape ([shapes]: a version, a library, a Spotify host, a number) or a path or
     * URL in one piece (the first pass has cleaned it, and [known] reads its words), an
     * enumeration's value made of known words, an HTTP status. An apostrophe is not a quote: a
     * «'» glued to a letter before it does not open, one glued to a letter after it does not close.
     */
    private fun hideQuoted(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val escaped = c == '\\' && i + 1 < text.length && text[i + 1] == '"'
            val open = if (escaped) '"' else c
            val close = quotePairs[open]
            val apostrophe = open == '\'' || open == '‘'
            if (close == null || (!escaped && i > 0 && text[i - 1] == '\\') ||
                apostrophe && i > 0 && text[i - 1].isLetterOrDigit()
            ) {
                out.append(c)
                i++
                continue
            }
            val start = i + if (escaped) 2 else 1
            val end = closingQuote(text, start, close, escaped, apostrophe)
            if (end < 0) {
                out.append(c)
                i++
                continue
            }
            val inner = text.substring(start, end)
            val after = end + if (escaped) 2 else 1
            out.append(text, i, start)
            out.append(if (keepQuoted(text, i, after, inner, open)) inner else HIDDEN)
            out.append(text, end, after)
            i = after
        }
        return out.toString()
    }

    /** Where the quote opened before [start] closes on its line, or -1. */
    private fun closingQuote(text: String, start: Int, close: Char, escaped: Boolean, apostrophe: Boolean): Int {
        var j = start
        while (j < text.length && text[j] != '\n') {
            val ch = text[j]
            if (escaped) {
                if (ch == '\\' && j + 1 < text.length && text[j + 1] == '"') return j
            } else if (ch == '\\' && close == '"') {
                j++
            } else if (ch == close && !(apostrophe && j + 1 < text.length && text[j + 1].isLetterOrDigit())) {
                return j
            }
            j++
        }
        return -1
    }

    private fun keepQuoted(text: String, from: Int, after: Int, inner: String, open: Char): Boolean {
        if (inner.isEmpty() || inner.lowercase() in kept || marker.matches(inner)) return true
        if (open == '"' || open == '\'') {
            val before = text.substring(0, from).trimEnd().lastOrNull()
            val next = text.substring(after).trimStart().firstOrNull()
            if ((before == '{' || before == ',') && next == ':') return true
        }
        if (inner.none(Char::isWhitespace) && ('/' in inner || shapes.any { it.matchEntire(inner) != null })) return true
        if (enumValue.matches(inner) && inner.split('_').all(SoloistWords::knows)) return true
        return httpStatus.matches(inner)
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
        /** The phone's own names (the one the listener gave it, the model): said as [DEVICE], whole. */
        devices: List<String?> = emptyList(),
    ): String {
        var out = SoloistKeys.redact(text, key)
        home?.takeIf { it.length > 1 }?.let { out = out.replace(it, "~") }
        out = cookie.replace(out) { it.groupValues[1] + HIDDEN }
        // A URL's user and query first (a «user:pw@host» is not an e-mail), then e-mails, then the names.
        out = url.replace(out) { m ->
            val query = if (m.groupValues[3].isNotEmpty()) "?…" else ""
            m.groupValues[1] + m.groupValues[2] + query
        }
        out = query.replace(out, "?…")
        out = fragment.replace(out, "#…")
        out = email.replace(out, "[email]")
        // The longest first: a name inside another goes with it.
        val known = names.mapNotNull { it?.trim() }.map { it to "[account]" } + devices.mapNotNull { it?.trim() }.map { it to DEVICE }
        known.filter { it.first.length >= 2 }.distinctBy { it.first.lowercase() }.sortedByDescending { it.first.length }.forEach { (name, said) ->
            out = out.replace(Regex(Regex.escape(name), RegexOption.IGNORE_CASE), said)
        }
        out = loggedIn.replace(out) { it.groupValues[1] + "[account]" }
        out = spotifyUser.replace(out) { it.groupValues[1] + "[account]" }
        out = userPath.replace(out) { it.groupValues[1] + "[account]" }
        out = bearer.replace(out) { it.groupValues[1] + HIDDEN }
        out = basic.replace(out) { it.groupValues[1] + HIDDEN }
        out = jwt.replace(out, "[token]")
        out = hideFields(out)
        out = hideQuoted(out)
        out = mdnsHost.replace(out, "[host].local")
        out = mac.replace(out, "[mac]")
        // IPv6 first: «::ffff:192.168.1.5» goes whole, and so does «64:ff9b::192.0.2.33».
        out = ipv6.replace(out) { m ->
            val v = m.value
            val address = v.substringBefore('%')
            when {
                address == "::1" || address == "::" || loopbackWithPort.matches(v) || mappedLoopback.matches(address) -> v
                '.' in address || "::" in address || address.count { it == ':' } >= 5 -> "[ip]"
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
        out = phoneGroups.replace(out) { m ->
            val v = m.value
            val digits = v.count(Char::isDigit)
            val groups = v.count { it == ' ' || it == '.' || it == '-' } + 1
            when {
                date.matches(v) -> v
                groups == 2 -> if (digits >= 8 && twoGroups.matches(v)) "[n]" else v
                digits < 7 -> v
                else -> "[n]"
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
        out = known(out)
        out = space.replace(out, " ").trim()
        return cut(out)
    }

    // ---- the exclusion: only what a known, safe pattern says

    /**
     * What may stay, whole, where a word would start: the marks of the first pass, the loopback (the
     * control socket), Spotify's own hosts, dates, times, versions, hex constants, a symbol's glibc
     * version, a library's file name, an exception's class, a number of up to six digits with its unit.
     */
    private val shapes = listOf(
        Regex("""\[(?:account|hidden|ip|id|n|mac|email|token|host|device name)]"""),
        Regex(Regex.escape(SoloistKeys.MASK)),
        Regex("""(?i)(?:::ffff:)?127(?:\.\d{1,3}){3}(?::\d{1,5})?(?![\p{L}\p{N}_.:])"""),
        Regex("""0\.0\.0\.0(?::\d{1,5})?(?![\p{L}\p{N}_.:])"""),
        Regex("""::1?(?::\d{1,5})?(?![\p{L}\p{N}_.:])"""),
        Regex("""(?i)(?:[a-z0-9][a-z0-9-]{0,40}\.){0,4}(?:spotify|spotifycdn|scdn|spotilocal)\.(?:com|net|co|link)(?::\d{1,5})?(?![\p{L}\p{N}_-]|\.[\p{L}\p{N}])"""),
        Regex("""\d{4}-\d{2}-\d{2}(?:T\d{2}:\d{2}(?::\d{2}(?:[.,]\d{1,9})?)?Z?)?(?![\p{L}\p{N}_]|[.:-]\d)"""),
        Regex("""\d{1,2}:\d{2}(?::\d{2})?(?:[.,]\d{1,9})?(?![\p{L}\p{N}_:]|[.,]\d)"""),
        Regex("""(?i)v?\d{1,4}(?:\.\d{1,4}){1,2}(?:-(?:alpha|beta|rc|dev|snapshot|release|debug)\d{0,3})?(?![\p{L}\p{N}_]|[.:-][\p{L}\p{N}])"""),
        // At most eight hex digits: a longer one may be an address or an id (final touches of 14/12).
        Regex("""(?i)0x[0-9a-f]{1,8}(?![\p{L}\p{N}_])"""),
        Regex("""[A-Za-z_][A-Za-z0-9_]{0,63}@{1,2}GLIBC_\d+(?:\.\d+){0,2}(?![\p{L}\p{N}_.])"""),
        Regex("""(?i)(?:lib[a-z0-9_+-]{1,40}|ld-linux[a-z0-9_-]{0,20}|ld-android)\.so(?:\.\d{1,3}){0,3}(?![\p{L}\p{N}_.])"""),
        Regex("""[A-Z][A-Za-z0-9]{0,60}(?:Exception|Error|Throwable)(?![\p{L}\p{N}_])"""),
        Regex(
            """(?i)[-+]?\d{1,6}(?:\.\d{1,6})?(?:ms|us|ns|s|sec|secs|min|mins|h|kb|kib|mb|mib|gb|gib|b|bps|kbps|mbps|hz|khz|mhz|db|ch|bit|bits|x|k|st|nd|rd|th|px|dp|%)?""" +
                """(?![\p{L}\p{N}_]|[.:][\p{L}\p{N}])""",
        ),
    )
    private val wordAt = Regex("""[\p{L}\p{N}\p{M}]+""")
    // What is glued to a word that is not known goes with it: mario.rossi, Mario's, db8:85a3, Galaxy-S25.
    private val glued = Regex("""(?:[._:@%+'’\-][\p{L}\p{N}\p{M}]+)+""")
    private val gluedNumber = Regex("""\d{4,}""")
    private val collapse = Regex("""\[hidden](?:[\s._:@%+'’\-]*\[hidden])+""")

    /**
     * [text] as the exclusion keeps it (re-check of 14/12): every word known ([SoloistWords]), every
     * shape known ([shapes]), punctuation and spaces; a word not known becomes `[hidden]` with what
     * is glued to it, a run of seven digits or more `[n]`, and hidden things side by side one
     * `[hidden]`. What it returns it returns unchanged ([SoloistDiagnostics] passes every detail
     * through it again).
     */
    fun known(text: String): String {
        val out = StringBuilder(text.length + 16)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c.isWhitespace()) {
                out.append(c)
                i++
                continue
            }
            // A known word does not let a long number glued to it through: user_482913, user-482913.
            if ((c == '_' || c == '-' || c == '.') && i > 0 && text[i - 1].isLetter()) {
                val number = gluedNumber.matchAt(text, i + 1)
                if (number != null) {
                    out.append(c).append("[n]")
                    i = number.range.last + 1
                    continue
                }
            }
            val shape = shapes.firstNotNullOfOrNull { it.matchAt(text, i) }
            if (shape != null) {
                out.append(shape.value)
                i = shape.range.last + 1
                continue
            }
            val found = wordAt.matchAt(text, i)
            if (found == null) {
                val n = if (c.isHighSurrogate() && i + 1 < text.length) 2 else 1
                out.append(text, i, i + n)
                i += n
                continue
            }
            val end = found.range.last + 1
            if (SoloistWords.knows(found.value)) {
                out.append(found.value)
                i = end
                continue
            }
            val tail = glued.matchAt(text, end)
            out.append(if (tail == null && found.value.length >= 7 && found.value.all(Char::isDigit)) "[n]" else HIDDEN)
            i = tail?.range?.last?.plus(1) ?: end
        }
        return collapse.replace(out, HIDDEN)
    }

    private fun Char.inToken() = isLetterOrDigit() || this in "._:@%+'’/-[]‹›"

    /** At most [MAX] characters, cut between two words: what is left is read the same by [known]. */
    private fun cut(text: String): String {
        if (text.length <= MAX) return text
        var head = text.take(MAX - 1)
        if (text[MAX - 1].inToken() && head.last().inToken()) {
            val whole = head.trimEnd { it.inToken() }
            if (whole.length >= MAX / 2) head = whole
        }
        return head.trimEnd() + "…"
    }
}
