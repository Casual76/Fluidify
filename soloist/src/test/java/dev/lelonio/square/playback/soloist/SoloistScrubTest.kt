// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The page's log says Soloist's own words since 14/12 (it showed only fixed
 * labels, and «last error» was never written): with nothing that could tell
 * who the listener is. And the whole log lives only in a test build's file.
 */
class SoloistScrubTest {

    private fun clean(text: String) = SoloistScrub.clean(
        text,
        names = listOf("alice_99", null, "Alice.Rossi"),
        key = "sk-0123456789abcdef",
        home = "/data/user/0/dev.pampa.fluidify/files/soloist",
    )

    @Test
    fun `the account, e-mails, tokens, addresses and long numbers are taken out`() {
        val out = clean(
            "E [session] login failed for alice_99 (Alice.Rossi@example.com) token=AbC123xyz456 " +
                "from 192.168.1.44 mac 3c:22:fb:01:02:03 device 0123456789abcdef0123456789abcdef call 5551234567",
        )
        assertFalse(out, "alice" in out.lowercase())
        assertFalse(out, "example.com" in out)
        assertFalse(out, "AbC123xyz456" in out)
        assertFalse(out, "192.168.1.44" in out)
        assertFalse(out, "3c:22:fb" in out)
        assertFalse(out, "0123456789abcdef0123456789abcdef" in out)
        assertFalse(out, "5551234567" in out)
        assertTrue(out, "login failed for [account]" in out)
        assertTrue(out, "[ip]" in out && "[mac]" in out && "[id]" in out && "[n]" in out)
    }

    @Test
    fun `what tells how the control socket goes stays`() {
        assertEquals(
            "api: websocket server listening on 127.0.0.1:39716",
            clean("api: websocket server listening on 127.0.0.1:39716"),
        )
        assertEquals("ws: listening on [::1]:39716", clean("ws: listening on [::1]:39716"))
        // Times are not IPv6 addresses.
        assertEquals("retry at 14:21:17.123 in 2 s", clean("retry at 14:21:17.123 in 2 s"))
        assertEquals("Unable to initialize ZeroConf service", clean("Unable to initialize ZeroConf service"))
        assertEquals("guard control bind matched family=ipv4 len=16 epoll=moved", clean("guard control bind matched family=ipv4 len=16 epoll=moved"))
    }

    @Test
    fun `the key, the user in JSON and URLs, Spotify ids and the home are hidden`() {
        assertFalse(clean("args -k sk-0123456789abcdef -v").contains("sk-0123456789abcdef"))
        val json = clean("""Received addUser response: {"status":101,"userName":"bob","spotifyError":0}""")
        assertFalse(json, "bob" in json)
        assertTrue(json, "\"status\":101" in json)
        val url = clean("GET https://user:pw@api.spotify.com/v1/me?access_token=XYZ123abc&x=1 failed")
        assertEquals("GET https://api.spotify.com/v1/me?… failed", url)
        assertEquals("playing spotify:track:[id]", clean("playing spotify:track:4uLU6hMCjMI75M1A2tKUQC"))
        assertEquals("owner spotify:user:[account]", clean("owner spotify:user:someone"))
        assertEquals("cannot open ~/data/credentials.json", clean("cannot open /data/user/0/dev.pampa.fluidify/files/soloist/data/credentials.json"))
        assertEquals("Authorization: Bearer [hidden]", clean("Authorization: Bearer eyJhbGciOi"))
    }

    // ---- scrub cases: what the review of 14/12 (Gemini 4 Neon) found let through, and the like ----

    private fun assertHidden(out: String, vararg secrets: String) =
        secrets.forEach { assertFalse("«$it» left in: $out", it.lowercase() in out.lowercase()) }

    @Test
    fun `a quoted value is hidden up to its closing quote, spaces and escaped quotes included`() {
        val json = clean("""getInfo: {"status":101,"device_name": "Telefono di Mario Rossi","spotifyError":0}""")
        assertHidden(json, "Telefono", "Mario", "Rossi")
        assertTrue(json, """"device_name": "[hidden]"""" in json)
        assertTrue(json, """"status":101""" in json && """"spotifyError":0""" in json)
        val single = clean("device_name='Telefono di Mario Rossi' port=43210")
        assertHidden(single, "Telefono", "Mario", "Rossi")
        assertTrue(single, "port=43210" in single)
        val escaped = clean("""{"remoteName":"Mario \"il Grande\" Rossi","status":101}""")
        assertHidden(escaped, "Mario", "Grande", "Rossi")
        assertTrue(escaped, """"status":101""" in escaped)
        // Not quoted: up to the next field or the end of the clause.
        val bare = clean("zeroconf: deviceName: Telefono di Mario Rossi, port=43210")
        assertHidden(bare, "Telefono", "Mario", "Rossi")
        assertTrue(bare, "port=43210" in bare)
        val words = clean("user: Mario Rossi status=ok")
        assertHidden(words, "Mario", "Rossi")
        assertTrue(words, "status=ok" in words)
        // After «=» a value is one word: what follows is read on.
        assertEquals("token=[hidden] from [ip] in 2 s", clean("token=AbC123xyz from 192.168.1.44 in 2 s"))
        // A line cut before the closing quote.
        assertHidden(clean("""addUser: {"deviceName":"Telefono di Mario"""), "Telefono", "Mario")
        assertHidden(clean("""session: logged in as "Mario Rossi" (premium)"""), "Mario", "Rossi")
    }

    @Test
    fun `ZeroConf's and camelCase fields are hidden, and what tells the pairing stays`() {
        val info = clean(
            """getInfo response: {"status":101,"statusString":"OK","spotifyError":0,"version":"2.10.0",""" +
                """"deviceType":"SMARTPHONE","activeUser":"mario.rossi","remoteName":"Salotto di Mario",""" +
                """"displayName":"Mario Rossi","publicKey":"QUJDREVGR0hJSktMTU5PUA","accountReq":"PREMIUM"}""",
        )
        assertHidden(info, "mario", "Salotto", "Rossi", "QUJDREVGR0hJSktMTU5PUA", "PREMIUM")
        listOf(""""status":101""", """"spotifyError":0""", """"deviceType":"SMARTPHONE"""", """"version":"2.10.0"""", """"activeUser":"[hidden]"""")
            .forEach { assertTrue(info, it in info) }
        // An empty user says the pairing did not happen (H2): it stays empty.
        assertEquals("""{"status":101,"activeUser":""}""", clean("""{"status":101,"activeUser":""}"""))
        val fields = mapOf(
            "activeUser" to "mario.rossi", "remoteName" to "Salotto", "deviceName" to "Telefono", "displayName" to "Mariolino",
            "clientKey" to "ClientKeyValue", "publicKey" to "PublicKeyValue", "accessToken" to "AccessValue",
            "refreshToken" to "RefreshValue", "apiKey" to "ApiKeyValue", "loginId" to "LoginValue", "userName" to "bobby",
        )
        for ((field, value) in fields) {
            for (line in listOf("$field=$value", "$field: $value", "\"$field\":\"$value\"", "'$field': '$value'")) {
                assertHidden(clean("zc $line done"), value)
            }
        }
    }

    @Test
    fun `canonical_username is a user field too`() {
        assertHidden(clean("canonical_username=mario.rossi"), "mario")
        assertHidden(clean("""{"canonical_username":"mario.rossi","status":101}"""), "mario")
        assertHidden(clean("canonical_username: mario.rossi"), "mario")
    }

    @Test
    fun `a relative URL's query and fragment go, as an absolute one's`() {
        assertEquals("POST /zc?… 200", clean("POST /zc?action=addUser&userName=mario&blob=AbC&clientKey=XyZ 200"))
        assertEquals("GET zc?… failed", clean("GET zc?action=getInfo&deviceId=0011 failed"))
        assertEquals("redirect /callback#… seen", clean("redirect /callback#access_token=AbCdEf&expires_in=3600 seen"))
        val json = clean("""{"path":"/zc?action=addUser&userName=mario","status":101}""")
        assertHidden(json, "mario")
        assertTrue(json, """"status":101""" in json)
        // The quote ends an absolute URL's query too: what follows it stays.
        assertEquals("""{"url":"https://api.spotify.com/v1/me?…","status":101}""", clean("""{"url":"https://api.spotify.com/v1/me?x=1","status":101}"""))
        // A form body, as addUser sends it.
        val body = clean("body action=addUser&userName=mario.rossi&blob=QWxhZGRpbjpvcGVuIHNlc2FtZQ&clientKey=Zm9vYmFy&tokenType=accesstoken")
        assertHidden(body, "mario", "QWxhZGRpbjpvcGVuIHNlc2FtZQ", "Zm9vYmFy")
        assertTrue(body, "action=addUser" in body)
    }

    @Test
    fun `tokens without digits are hidden too, JWTs and base64`() {
        val jwt = "eyJhbGciOiJSUzIi.eyJzdWIiOiJtYXJpbyJ.SflKxwRJSMeKKFQTfwpMeJfPOkyJVadQssw"
        val out = clean("session $jwt rejected")
        assertHidden(out, "eyJ", "SflKxwRJSMeKKFQTfwpMeJfPOkyJVadQssw")
        assertTrue(out, out.startsWith("session ") && out.endsWith(" rejected"))
        assertHidden(clean("blob AbCdEfGhIjKlMnOpQr== sent"), "AbCdEfGhIjKlMnOpQr")
        assertHidden(clean("cookie value QwErTyUiOpAsDfGhJkLzXcVbNmQwErTy"), "QwErTyUiOpAsDfGhJkLzXcVbNmQwErTy")
        // The words of a program are not tokens.
        val words = "SocketTimeoutException: IllegalArgumentException in AudioTrackCallbackHandler"
        assertEquals(words, clean(words))
    }

    @Test
    fun `an IPv6 address with eight groups and a port is hidden, the loopback stays`() {
        assertEquals("peer [ip] lost", clean("peer 2001:db8:85a3:0:0:8a2e:370:7334:443 lost"))
        assertEquals("peer [ip] lost", clean("peer fe80:0:0:0:1c2b:3c4d:5e6f:7a8b:39716 lost"))
        assertEquals("peer [[ip]]:443 lost", clean("peer [2001:db8::1]:443 lost"))
        assertHidden(clean("mdns on fe80::1c2b:3c4d%wlan0"), "1c2b", "fe80")
        assertHidden(clean("mapped ::ffff:192.168.1.5"), "192.168")
        assertEquals("ws: listening on [::1]:39716", clean("ws: listening on [::1]:39716"))
        assertEquals("bound ::ffff:127.0.0.1:39716", clean("bound ::ffff:127.0.0.1:39716"))
        assertEquals("retry at 14:21:17 in 2 s", clean("retry at 14:21:17 in 2 s"))
    }

    @Test
    fun `other ways a name or a secret reached the log are closed too`() {
        assertEquals(
            "GET https://api.spotify.com/v1/users/[account]/playlists",
            clean("GET https://api.spotify.com/v1/users/mario.rossi/playlists"),
        )
        assertEquals("open /user/[account]", clean("open /user/mario.rossi"))
        assertHidden(clean("sent to mario.rossi%40example.com"), "mario", "example.com")
        assertEquals("resolved [host].local", clean("resolved Marios-MacBook-Pro.local"))
        assertEquals("Authorization: Basic [hidden]", clean("Authorization: Basic bWFyaW86c2VncmV0bw=="))
        assertHidden(clean("""{"aliases":["Salotto di Mario","Cucina"],"status":101}"""), "Salotto", "Cucina")
        assertHidden(clean("""{"user":{"name":"Mario Rossi","id":7}}"""), "Mario", "Rossi")
        // Both cookies, not only the first (re-check of 14/12).
        assertEquals("Cookie: [hidden]", clean("Cookie: sp_dc=AQBxyzSecret; sp_t=abc"))
        assertHidden(clean("phoneNumber: +39 333 1234567"), "333", "+39")
        assertTrue(clean("_spotify-connect._tcp.local. registered").contains("_spotify-connect._tcp.local"))
    }

    @Test
    fun `the lines that tell the pairing and the channel stay as they are`() {
        listOf(
            "Received addUser response: {\"status\":101,\"spotifyError\":0,\"statusString\":\"OK\"}",
            "Started ZeroConf service on port 43567 path /zc",
            "No credentials found, run with --pair first",
            "control bind matched family=ipv4 len=16 epoll=moved",
            "control option level=6 opt=1 taken as set",
            "listen refused family=2 port=0 where=any type=1",
            "bind unmatched family=10 len=28 port=39716 where=other type=1",
            "api: websocket server listening on 127.0.0.1:39716",
            "GET /zc?… 200",
            "symbol lookup error: memcpy@GLIBC_2.14 not found",
            // A module's tag is not a field.
            "login5: error 13 at 14:21:40",
            "session: auth failed: invalid credentials (code 3)",
        ).forEach { assertEquals(it, clean(it)) }
    }

    // ---- the re-check of 14/12 (Gemini 4 Neon, NEON-2): what the list of cases still let through ----

    @Test
    fun `a Cookie header is hidden whole, the cookies after the first included`() {
        assertEquals("GET /v1/me Cookie: [hidden]", clean("GET /v1/me Cookie: sp_t=abc; sp_dc=AQBxyzSecret"))
        assertHidden(clean("cookie: sp_dc=AQBxyzSecret;sp_t=abc; sp_key=QwErTyZx"), "AQBxyzSecret", "abc", "QwErTyZx")
        assertHidden(clean("Set-Cookie: sp_dc=AQBxyzSecret; Path=/; HttpOnly"), "AQBxyzSecret")
    }

    @Test
    fun `a value with spaces after = is hidden whole`() {
        assertEquals("device_name=[hidden]", clean("device_name=Telefono di Mario"))
        assertEquals("zc remoteName=[hidden] status=101", clean("zc remoteName=Salotto di Mario Rossi status=101"))
    }

    @Test
    fun `fields in lower case, of two words, and keys with a space or a leading underscore are fields too`() {
        mapOf(
            "devicename: Kitchen Speaker" to "devicename: [hidden]",
            "sessionid: 4fJkLmNoPq" to "sessionid: [hidden]",
            "accesstoken: QwErTyUiOp" to "accesstoken: [hidden]",
            "user id: marta.rossi" to "user id: [hidden]",
            "user name: Marta Speaker" to "user name: [hidden]",
            "display name: Speaker" to "display name: [hidden]",
            """{"user name": "Marta Speaker", "status": 101}""" to """{"user name": "[hidden]", "status": 101}""",
            """{"_user":"marta","status":101}""" to """{"_user":"[hidden]","status":101}""",
            """{"_username": "Speaker"}""" to """{"_username": "[hidden]"}""",
        ).forEach { (line, cleaned) -> assertEquals(line, cleaned, clean(line)) }
        // A module's tag is still not a field.
        assertEquals("login5: error 13", clean("login5: error 13"))
    }

    @Test
    fun `escaped JSON, objects under a name and arrays cut or with a bracket inside are hidden`() {
        val escaped = clean("""body {\"username\":\"marta\",\"status\":101}""")
        assertHidden(escaped, "marta")
        assertTrue(escaped, "status" in escaped && "101" in escaped)
        assertHidden(clean("""{\"user\":{\"name\":\"Marta Speaker\"}}"""), "Marta", "Speaker")
        assertEquals(
            """{"user":[hidden],"status":101}""",
            clean("""{"user":{"id":"marta","display":"Marta Speaker","plan":"premium"},"status":101}"""),
        )
        assertEquals("""{"aliases":[hidden],"status":101}""", clean("""{"aliases":["Mar]ta","Salotto di Marta"],"status":101}"""))
        assertEquals("""{"aliases":[hidden]""", clean("""{"aliases":["Marta","Salotto"""))
        assertEquals("""{"user":[hidden]""", clean("""{"user":{"name":"Marta Speaker","id":7"""))
    }

    @Test
    fun `an IPv6 address with an IPv4 inside is hidden whole, its prefix too`() {
        assertEquals("peer [ip] lost", clean("peer 64:ff9b::192.0.2.33 lost"))
        assertEquals("peer [ip] port 443", clean("peer 2001:db8:85a3::192.168.1.5 port 443"))
        assertEquals("via [[ip]]:443", clean("via [2001:db8:85a3:8d3::203.0.113.9]:443"))
        assertEquals("bound ::ffff:127.0.0.1:39716", clean("bound ::ffff:127.0.0.1:39716"))
    }

    @Test
    fun `the phone's own names are said as such, whole, before anything else takes a piece of them`() {
        assertEquals(
            "announced as [device name] · Soloist (Fluidify), device_name=[device name]",
            SoloistScrub.clean(
                "announced as Telefono di Mario · Soloist (Fluidify), device_name=Telefono di Mario",
                devices = listOf("Telefono di Mario", null, "SM-S931B"),
            ),
        )
    }

    // ---- the exclusion: only what a known, safe pattern says is kept ----

    @Test
    fun `what no known pattern says is hidden, in any language and any shape`() {
        assertEquals(
            "E [player] cannot play [hidden] by [hidden] on [hidden]: rate 44100 Hz",
            clean("E [player] cannot play Bohemian Rhapsody by Queen on Salotto di Marta: rate 44100 Hz"),
        )
        assertEquals("device [hidden] not found", clean("device Телефон Марии not found"))
        assertEquals("device [hidden] not found", clean("device 電話 not found"))
        assertEquals("got [hidden] and [hidden]", clean("got x7Gh2Kq9 and QwErTy"))
        assertEquals("from [hidden] at 14:21:40", clean("from MarioRossi's Pixel at 14:21:40"))
        // Short numbers groups that make a phone number together.
        assertHidden(clean("call 333 123 4567 now"), "333 123", "4567")
    }

    @Test
    fun `the lines that tell what happened stay as they are`() {
        listOf(
            "api: websocket server listening on 127.0.0.1:39716",
            "Started ZeroConf service on port 43567 path /zc",
            "Unable to initialize ZeroConf service",
            "Received addUser response: {\"status\":101,\"spotifyError\":0,\"statusString\":\"OK\"}",
            "getInfo response: {\"status\":101,\"version\":\"2.10.0\",\"deviceType\":\"SMARTPHONE\",\"activeUser\":\"\"}",
            "No credentials found, run with --pair first",
            "CURL error: 6 (Could not resolve host: apresolve.spotify.com)",
            "Failed to connect to ap-gew4.spotify.com port 4070 after 10003 ms: Connection refused",
            "Timeout was reached",
            "SSL connect error",
            "login5: error 13 at 14:21:40",
            "session: auth failed: invalid credentials (code 3)",
            "symbol lookup error: memcpy@GLIBC_2.14 not found",
            "dlopen failed: library \"libsqc.so\" not found",
            "cannot open ~/data/credentials.json: No such file or directory",
            "SocketTimeoutException: failed to connect to /127.0.0.1 (port 39716) from /127.0.0.1 (port 45678) after 10000ms",
            "ErrnoException: connect failed: ECONNREFUSED (Connection refused)",
            "ProtocolException: Expected HTTP 101 response but was '404 Not Found'",
            "pa_context_connect() failed: Connection refused",
            "AudioTrack write failed: -32 (EPIPE)",
            "audio sink underrun, 512 frames dropped",
            "client expires in 42 days",
            "codec: flac, average bitrate: 1411",
            "track unavailable, skipping to next",
            "control bind matched family=ipv4 len=16 epoll=moved",
            "listen refused family=2 port=0 where=any type=1",
            "control option level=6 opt=1 taken as set",
            "retry at 14:21:17.123 in 2 s",
            "ws: listening on [::1]:39716",
            "bound ::ffff:127.0.0.1:39716",
            "Soloist's sign-in server is up (port 43567)",
            "_spotify-connect._tcp.local. registered",
            "mapping refused, trying the loader on the memfd",
        ).forEach { line ->
            assertEquals(line, clean(line))
            // Cleaned twice is cleaned once.
            assertEquals(line, clean(clean(line)))
        }
    }

    @Test
    fun `a line with data keeps its words and loses the data`() {
        mapOf(
            "Unable to bind for alice_99 at 192.168.1.20" to "Unable to bind for [account] at [ip]",
            "Track spotify:track:4uLU6hMCjMI75M1A2tKUQC is not available in your country" to
                "Track spotify:track:[id] is not available in your country",
            "Received addUser request from Pixel 7 di Marta" to "Received addUser request from [hidden] 7 [hidden]",
            "std::runtime_error: failed to open /data/user/0/dev.pampa.fluidify/files/soloist/cache/index.db" to
                "std::runtime_error: failed to open ~/cache/index.db",
            "getInfo response: {\"deviceID\":\"0123456789abcdef0123456789abcdef01234567\",\"remoteName\":\"Galaxy S25 · Soloist (Fluidify)\"," +
                "\"publicKey\":\"QUJDREVGR0hJSktMTU5PUA\",\"activeUser\":\"\"}" to
                "getInfo response: {\"deviceID\":\"[hidden]\",\"remoteName\":\"[hidden]\",\"publicKey\":\"[hidden]\",\"activeUser\":\"\"}",
            // Quoted by Soloist: hidden even when made only of the messages' words (final touches of 14/12).
            "Device 'Living Room' became unavailable" to "Device '[hidden]' became unavailable",
        ).forEach { (line, cleaned) -> assertEquals(line, cleaned, clean(line)) }
    }

    // ---- the final touches of 14/12: what the check before merging still let through ----

    @Test
    fun `what Soloist puts in quotes, a device's or a song's name, is hidden even when made of known words`() {
        mapOf(
            "Device 'Living Room' became unavailable" to "Device '[hidden]' became unavailable",
            "cannot play \"Shape of You\" on 'Max Walker's speaker'" to "cannot play \"[hidden]\" on '[hidden]'",
            "now playing «Let It Be», next 'Shape of You'" to "now playing «[hidden]», next '[hidden]'",
            "track “Let It Be” skipped" to "track “[hidden]” skipped",
            "transfer to 'Max Walker's speaker' failed: Connection refused" to "transfer to '[hidden]' failed: Connection refused",
            // In JSON the keys stay, a value that tells a name goes, whatever its key.
            """{"status":101,"title":"Let It Be","device":"Living Room"}""" to """{"status":101,"title":"[hidden]","device":"[hidden]"}""",
            """body {\"track\":\"Shape of You\",\"status\":101}""" to """body {\"track\":\"[hidden]\",\"status\":101}""",
            """{'title': 'Let It Be', 'status': 101}""" to """{'title': '[hidden]', 'status': 101}""",
        ).forEach { (line, cleaned) ->
            assertEquals(line, cleaned, clean(line))
            assertEquals(line, cleaned, clean(cleaned))
        }
        // An apostrophe is not a quote, and what a quote says of the program stays.
        listOf(
            "Soloist's sign-in server is up (port 43567)",
            "ProtocolException: Expected HTTP 101 response but was '404 Not Found'",
            "dlopen failed: library \"libsqc.so\" not found",
            "getInfo response: {\"status\":101,\"version\":\"2.10.0\",\"deviceType\":\"SMARTPHONE\",\"activeUser\":\"\"}",
            "Received addUser response: {\"status\":101,\"spotifyError\":0,\"statusString\":\"OK\"}",
            "Could not resolve host: 'apresolve.spotify.com'",
            "state \"\" is empty, value \"[hidden]\" stays",
        ).forEach { assertEquals(it, clean(it)) }
    }

    @Test
    fun `a phone number in two groups goes, and a long hex constant or number glued to a known word`() {
        assertEquals("call [n] now", clean("call 0571 123456 now"))
        assertEquals("call [n] now", clean("call 3331 234567 now"))
        assertEquals("call [n] now", clean("call 0571-123456 now"))
        assertHidden(clean("call +39 0571 123456"), "0571", "123456", "+39")
        assertHidden(clean("call 1234 5678"), "1234 5678")
        // Two short groups, a port, a version, a decimal and a time stay.
        listOf(
            "frames 512 1024 dropped",
            "Failed to connect to ap-gew4.spotify.com port 4070 after 10003 ms: Connection refused",
            "position 1234.5678 s",
            "retry at 14:21:17.123 in 2 s",
            "version 2.10.0",
        ).forEach { assertEquals(it, clean(it)) }
        // A constant of up to eight hex digits stays; a longer one may be an address or an id.
        assertEquals("fault at 0x7f3a12bc", clean("fault at 0x7f3a12bc"))
        assertEquals("fault at [hidden]", clean("fault at 0x7f3a12bc4"))
        assertEquals("fault at [hidden]", clean("fault at 0x00007f3a12bc4567"))
        // A known word does not let the long number glued to it through.
        assertEquals("session of user_[n] closed", clean("session of user_482913 closed"))
        assertEquals("session of user-[n] closed", clean("session of user-482913 closed"))
        assertEquals("session of [hidden] closed", clean("session of user482913 closed"))
        assertEquals("session of user_[n] closed", clean(clean("session of user_482913 closed")))
        // A short one stays: x86_64, login5, slot_12.
        listOf("abi x86_64", "login5: error 13", "slot_12 ready").forEach { assertEquals(it, clean(it)) }
        // A path or a URL in quotes is read as one outside them.
        listOf(
            "cannot open '~/data/credentials.json'",
            """{"url":"https://api.spotify.com/v1/me?…","status":101}""",
        ).forEach { assertEquals(it, clean(it)) }
    }

    @Test
    fun `every line the guard and the launcher write stays readable`() {
        val format = Regex(""""(SQ(?:GUARD|LAUNCH) (?:[^"\\]|\\.)*)"""")
        val lines = listOf("runtime/c/guard.c", "runtime/c/launch.c").flatMap { path ->
            val text = (File(path).takeIf(File::isFile) ?: File("soloist/$path")).readText()
            format.findAll(text).map { it.groupValues[1] }.toList()
        }
        assertTrue("${lines.size} lines", lines.size >= 20)
        for (raw in lines) {
            // Numbers for the numbers, a word for the words (a path, strerror()).
            val line = raw.removeSuffix("\\n").replace("%d", "7").replace("%u", "16").replace("%s", "loopback").substringAfter(' ')
            assertEquals(raw, line, clean(line))
        }
    }

    @Test
    fun `the record's own words pass unchanged`() {
        val fixed = SoloistDiagnostics.Event.values().map { it.label } + listOf(
            "pairing", "playback", "code 0, pairing, after 12 s", "code 143, playback, after 600 s",
            "code 0, Soloist saved its session (3 files)", "code 0, but Soloist saved no session", "code 1, nothing kept",
            "Soloist's WebSocket is listening", "Soloist's sign-in server is up (port 43567)", "syscall 293",
            "same", "different", "unknown", "port 43210, name as asked", "port 43210, name changed by Android",
            "code 3", "withdrawal, code 0", "IllegalArgumentException", "SocketTimeoutException: connect to [ip] timed out",
        )
        fixed.forEach { assertEquals(it, clean(it)) }
    }

    @Test
    fun `a detail enters the record only as the exclusion lets it`() {
        val diagnostics = SoloistDiagnostics(now = { 0L })
        diagnostics.add(SoloistDiagnostics.Event.LOG_PROBLEM, "Unable to reach Salotto di Marta")
        diagnostics.add(SoloistDiagnostics.Event.SOCKET_FAILED, "SocketTimeoutException: connect to [ip] timed out")
        assertEquals(
            listOf(
                "process reported a problem: Unable to reach [hidden]",
                "control connection failed: SocketTimeoutException: connect to [ip] timed out",
            ),
            diagnostics.entries().map { it.message },
        )
    }

    // ---- end of the scrub cases ----

    @Test
    fun `a long line is cut and words are not glued`() {
        val out = clean("E [x] " + "word ".repeat(100))
        assertTrue(out.length <= SoloistScrub.MAX)
        assertTrue(out.endsWith("…"))
        assertEquals("a b", clean("a \t\n b"))
    }

    @Test
    fun `the log reads the guard's and the pairing's lines, and keeps reading the old ones as one event`() {
        assertEquals(
            SoloistLogEvent.Guard("control bind matched family=ipv4 len=16 epoll=moved"),
            SoloistLog.read("SQGUARD control bind matched family=ipv4 len=16 epoll=moved").single(),
        )
        assertEquals(SoloistLogEvent.Guard("crashpad handler not started"), SoloistLog.read("SQLAUNCH crashpad handler not started").single())
        assertEquals(
            SoloistLogEvent.Note(SoloistLogEvent.Note.About.PAIRING, "Received addUser response: {\"status\":101}"),
            SoloistLog.read("12:00 I [zc] Received addUser response: {\"status\":101}").single(),
        )
        assertEquals(
            SoloistLogEvent.Note(SoloistLogEvent.Note.About.CONTROL, "api: websocket server stopped"),
            SoloistLog.read("I [api] api: websocket server stopped").single(),
        )
        // An error about the pairing is a problem, with its words.
        assertEquals(
            SoloistLogEvent.Problem(true, "Unable to initialize ZeroConf service"),
            SoloistLog.read("12:00 E [zc] Unable to initialize ZeroConf service").single(),
        )
        // The lines read before are still one event each.
        assertEquals(SoloistLogEvent.ZeroConf(43567, "/zc"), SoloistLog.read("I [zeroconf] Started ZeroConf service on port 43567 path /zc").single())
        assertEquals(SoloistLogEvent.WebSocket(39716), SoloistLog.read("I [api] api: websocket server listening on 127.0.0.1:39716").single())
        assertEquals(SoloistLogEvent.LaunchError("build rejected"), SoloistLog.read("SQLAUNCH build rejected").single())
        assertTrue(SoloistLog.read("I [core] nothing to see").isEmpty())
    }

    @Test
    fun `a detail said again in a row is one entry, the fixed labels stay as they were`() {
        var t = 0L
        val diagnostics = SoloistDiagnostics(now = { t++ })
        repeat(3) { diagnostics.add(SoloistDiagnostics.Event.LOG_PROBLEM, "Unable to initialize ZeroConf service") }
        diagnostics.add(SoloistDiagnostics.Event.SOCKET_CONNECTING)
        diagnostics.add(SoloistDiagnostics.Event.SOCKET_CONNECTING)
        diagnostics.add(SoloistDiagnostics.Event.LOG_PROBLEM, "Unable to initialize ZeroConf service")
        assertEquals(
            listOf(
                "process reported a problem: Unable to initialize ZeroConf service ×3",
                "control connection attempt",
                "control connection attempt",
                "process reported a problem: Unable to initialize ZeroConf service",
            ),
            diagnostics.entries().map { it.message },
        )
    }

    @Test
    fun `only a debuggable test build keeps the whole log, and it can be deleted`() {
        assertTrue(SoloistFullLog.allowed(debuggable = true, packageName = "dev.pampa.fluidify.e4"))
        assertFalse("release", SoloistFullLog.allowed(debuggable = false, packageName = "dev.pampa.fluidify"))
        assertFalse("dev: not debuggable, run-as cannot read it", SoloistFullLog.allowed(debuggable = false, packageName = "dev.pampa.fluidify.e4"))
        assertFalse(SoloistFullLog.allowed(debuggable = true, packageName = "dev.pampa.fluidify"))

        val home = Files.createTempDirectory("full").toFile().apply { deleteOnExit() }
        val log = SoloistFullLog(home, maxBytes = 64)
        log.mark("start playback")
        repeat(5) { log.line("line $it with some words") }
        log.close()
        assertTrue(log.file.isFile && log.previous.isFile)
        assertTrue(log.file.length() <= 64)
        log.delete()
        assertFalse(log.file.exists() || log.previous.exists())
    }

    @Test
    fun `the announcement's report never says the name`() {
        assertEquals("port 43210, name as asked", NsdReport.registered("Galaxy S25 · Soloist (Fluidify)", "Galaxy S25 · Soloist (Fluidify)", 43210))
        assertEquals("port 43210, name changed by Android", NsdReport.registered("Mario’s phone · Soloist", "Mario’s phone · Soloist (2)", 43210))
    }

    @Test
    fun `a control connection that is never taken gives up in time, and only one waits at once`() {
        val bounded = BoundedConnect(timeoutMs = 200)
        val release = java.util.concurrent.CountDownLatch(1)
        var abandoned = 0
        val started = System.nanoTime()
        val timeout = runCatching { bounded.run(connect = { release.await() }, abandon = { abandoned++ }) }.exceptionOrNull()
        assertTrue(timeout is java.net.SocketTimeoutException)
        assertTrue((System.nanoTime() - started) / 1_000_000 < 2_000)
        assertEquals(1, abandoned)
        // The first still waits: a second is refused at once, not left waiting too.
        val second = runCatching { bounded.run(connect = {}, abandon = {}) }.exceptionOrNull()
        assertTrue(second is java.io.IOException && second !is java.net.SocketTimeoutException)
        release.countDown()
        val until = System.currentTimeMillis() + 2_000
        var ok = false
        while (!ok && System.currentTimeMillis() < until) {
            ok = runCatching { bounded.run(connect = {}, abandon = {}) }.isSuccess
            if (!ok) Thread.sleep(10)
        }
        assertTrue("free again once the first ended", ok)
        val refused = runCatching { bounded.run(connect = { throw java.io.IOException("Connection refused") }, abandon = {}) }.exceptionOrNull()
        assertEquals("Connection refused", refused?.message)
    }

    @Test
    fun `a control connection given up by its caller is abandoned, and the connector says busy until it ends`() {
        val bounded = BoundedConnect(timeoutMs = 10_000)
        val release = java.util.concurrent.CountDownLatch(1)
        val abandoned = java.util.concurrent.atomic.AtomicInteger()
        var failure: Throwable? = null
        val caller = Thread {
            failure = runCatching {
                bounded.run(connect = { release.await() }, abandon = { abandoned.incrementAndGet(); release.countDown() })
            }.exceptionOrNull()
        }
        caller.start()
        val until = System.currentTimeMillis() + 2_000
        while (!bounded.busy && System.currentTimeMillis() < until) Thread.sleep(5)
        assertTrue(bounded.busy)
        // OkHttp's call cancelled: the caller's thread interrupted.
        caller.interrupt()
        caller.join(2_000)
        assertFalse(caller.isAlive)
        assertTrue("$failure", failure is java.io.InterruptedIOException)
        assertEquals(1, abandoned.get())
        val free = System.currentTimeMillis() + 2_000
        while (bounded.busy && System.currentTimeMillis() < free) Thread.sleep(5)
        assertFalse("still busy after the socket was abandoned", bounded.busy)
    }

    @Test
    fun `what a run writes to the whole log after it was deleted is dropped`() {
        val home = Files.createTempDirectory("full").toFile().apply { deleteOnExit() }
        val log = SoloistFullLog(home)
        val run = log.epoch()
        log.mark("start playback", run)
        log.line("I [session] logged in as alice", run)
        assertTrue(log.file.isFile)
        log.delete()
        log.line("I [audio] a line read before the deletion", run)
        log.mark("exit code 143", run)
        assertFalse(log.file.exists())
        // The next run writes again.
        log.mark("start playback", log.epoch())
        assertTrue(log.file.isFile)
    }
}
