// SPDX-License-Identifier: GPL-3.0-or-later
// S7, Soloist's extras, written again from Square's: Smart Shuffle (ba665759,
// 6de91320: Connect's set_options with context_enhancement RECOMMENDATION, the
// queue entries marked enhanced_recommendation), Mix (1fe0d944, 705e9176: a
// mixed playlist played as itself is mixed by Soloist, which says so in its
// log), the Jam (7ae478f6, 2fa39b1d: social-connect, as the app's session) and
// the DJ (34f02214, 8e847e28: the DJ's playlist resolved by the lexicon
// session service, Soloist speaking between the songs).
package dev.lelonio.square.playback.soloist

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.Json

/** The contexts Soloist plays, and what Spotify does with them. */
object SoloistContexts {
    /** The session command of the app's own shuffle button with Soloist (S7 review, point 4). */
    const val SMART_SHUFFLE_COMMAND = "soloist.smart_shuffle"

    /** Spotify's DJ, a playlist only Spotify's own players (and Soloist) know how to play. */
    const val DJ_URI = "spotify:playlist:37i9dQZF1EYkqdzj48dyYq"

    /** In a queue item's metadata extras: Smart Shuffle recommended it (read by the app's queue). */
    const val RECOMMENDED_EXTRA = "soloist.recommended"

    /** Spotify's mark on a queue entry that Smart Shuffle put in (its web player reads it so). */
    const val RECOMMENDED = "enhanced_recommendation"

    /**
     * Keep the original Spotify link, including stations, liked songs and shows.
     * Only the app's placeholders lack a context the official player can resolve.
     */
    fun spotifyContext(appContext: String?): String? = dev.lelonio.square.data.playableContext(appContext)

    /** Smart Shuffle is Spotify's for playlists only (as in its app). */
    fun smartShuffleOffered(context: String?): Boolean = context?.startsWith("spotify:playlist:") == true && context != DJ_URI

    /**
     * Square's rule (705e9176): a list goes to Soloist as Spotify's context
     * only when **every** item says it comes from the same context **in its
     * own order** (`EXTRA_CONTEXT_ORDERED`); a sorted, filtered or mixed list
     * is the app's own. Each pair is (context, ordered).
     */
    fun contextFor(items: List<Pair<String?, Boolean>>): String? {
        val first = items.firstOrNull()?.first ?: return null
        if (items.any { (context, ordered) -> context != first || !ordered }) return null
        return spotifyContext(first)
    }

    /** Whether [entry] is a song Smart Shuffle recommended. */
    fun recommended(entry: SoloistQueueEntry): Boolean =
        entry.source?.contains(RECOMMENDED) == true || entry.provider == RECOMMENDED

    /**
     * The app's own shuffle button with Soloist (the `soloist.smart_shuffle`
     * session command), as in Spotify: off → shuffle → Smart Shuffle → off on
     * a playlist, plain on and off elsewhere. Returns (shuffle, smart).
     */
    fun cycle(shuffle: Boolean, smart: Boolean, offered: Boolean): Pair<Boolean, Boolean> = when {
        smart -> false to false
        shuffle && offered -> true to true
        shuffle -> false to false
        else -> true to false
    }

    /**
     * Shuffle asked through Media3 (the watch, Android Auto, Bluetooth, the
     * notification): done to the letter, and Smart Shuffle ends with any
     * change. Returns (shuffle, smart).
     */
    fun literal(enabled: Boolean, smart: Boolean): Pair<Boolean, Boolean> =
        if (enabled && smart) true to true else enabled to false
}

/** Connect commands for Soloist's device beyond the play of a list (SoloistMessages.connectPlay). */
object SoloistConnectCommands {
    /**
     * Shuffle, plain or smart, or off: the Connect `set_options` Spotify's
     * players send (Square 6de91320); Soloist's local commands have no word
     * for Smart Shuffle.
     */
    fun setShuffleMode(shuffle: Boolean, smart: Boolean): String = buildJsonObject {
        put("command", buildJsonObject {
            put("endpoint", "set_options")
            put("shuffling_context", shuffle || smart)
            put("modes", buildJsonObject { put("context_enhancement", if (smart) "RECOMMENDATION" else "NONE") })
            put("logging_params", buildJsonObject {})
        })
    }.toString()

    /**
     * Spotify's DJ, started as Spotify's apps start it (Square 8e847e28): the
     * DJ's context resolved through the lexicon session service; Soloist then
     * fetches the songs and the voice, and carries on by itself.
     */
    fun playDj(paused: Boolean = false): String = buildJsonObject {
        put("command", buildJsonObject {
            put("endpoint", "play")
            put("context", buildJsonObject {
                put("uri", SoloistContexts.DJ_URI)
                put("url", "hm://lexicon-session-provider/context-resolve/v2/session?contextUri=${SoloistContexts.DJ_URI}")
                put("metadata", buildJsonObject {})
            })
            put("play_origin", buildJsonObject {
                put("feature_identifier", "dj")
                put("feature_version", "1")
            })
            put("options", buildJsonObject {
                put("skip_to", buildJsonObject {})
                put("initially_paused", paused)
            })
        })
    }.toString()
}

// ------------------------------------------------------------------- the Jam

data class JamMember(
    val id: String,
    val name: String,
    val imageUrl: String?,
    val owner: Boolean,
    val me: Boolean,
)

data class JamSession(
    val id: String,
    val token: String,
    val members: List<JamMember>,
    val ownedByMe: Boolean,
    /** The device the Jam plays on, by name. */
    val hostDevice: String?,
) {
    /** What is shared to invite someone (and what the QR holds). */
    val link: String get() = Jam.link(token)
}

/** What the Jam section shows. */
enum class JamStage {
    /** Soloist does not play on this phone: the Jam is not offered (librespot cannot follow one). */
    UNAVAILABLE,

    /** No Jam: «Start a Jam», «Join a Jam». */
    IDLE,

    /** A request is under way. */
    BUSY,

    /** This phone runs the Jam: the QR, the link, who is in, «End». */
    HOSTING,

    /** In someone else's Jam: who runs it, who is in, «Leave». */
    GUEST,

    /** In a Jam, but Soloist no longer plays here: only «End» or «Leave», with a word why. */
    WITHOUT_SOLOIST,
}

/**
 * The Jam as Spotify's apps do it around a speaker that plays it (Square
 * 7ae478f6): social-connect, asked as the app's session; Soloist follows the
 * session by itself once it is in it. Only with Soloist: librespot does not
 * follow a Jam.
 */
object Jam {
    const val HOST = "https://spclient.wg.spotify.com"

    /** The paths Square found (2fa39b1d, 7ae478f6). */
    object Paths {
        const val CURRENT = "/social-connect/v2/sessions/current"
        fun start(device: String) = "/social-connect/v2/sessions/current_or_new?local_device_id=${enc(device)}&type=REMOTE"
        fun join(token: String, device: String) =
            "/social-connect/v2/sessions/join/${enc(token)}?playback_control=listen_and_control&join_type=deeplinking&local_device_id=${enc(device)}"
        fun leave(id: String) = "/social-connect/v3/sessions/${enc(id)}/leave"
        fun end(id: String) = "/social-connect/v3/sessions/${enc(id)}"

        // Path and query escaping (%20, not the form's «+»).
        private fun enc(text: String) = java.net.URLEncoder.encode(text, "UTF-8").replace("+", "%20")
    }

    fun link(token: String) = "https://open.spotify.com/socialsession/$token"

    private val uriToken = Regex("""^spotify:socialsession:([A-Za-z0-9]{8,64})$""")
    private val pathToken = Regex("""^/socialsession/([A-Za-z0-9]{8,64})/?$""")

    /**
     * The token of a Jam: only a link of `open.spotify.com` whose path is
     * `/socialsession/<token>` (any query), or `spotify:socialsession:<token>`.
     * Anything else (another site, another Spotify page) is not a Jam.
     */
    fun tokenIn(text: String?): String? {
        val trimmed = text?.trim()?.takeIf { it.isNotEmpty() && it.length <= 512 } ?: return null
        uriToken.matchEntire(trimmed)?.let { return it.groupValues[1] }
        val uri = runCatching { java.net.URI(trimmed) }.getOrNull() ?: return null
        if (uri.scheme?.lowercase() != "https" || uri.host?.lowercase() != "open.spotify.com") return null
        if (uri.port != -1 && uri.port != 443) return null
        return pathToken.matchEntire(uri.rawPath ?: return null)?.groupValues?.get(1)
    }

    /**
     * A line of the Jam's log: a fixed label of the request and the outcome,
     * never its path (the token, the session's id) nor its body.
     */
    fun logLine(label: String, status: Int?, error: String? = null): String =
        "jam $label: " + (status?.let { "HTTP $it" } ?: error ?: "no answer")

    /** How often the panel asks again for the account's Jam: in a Jam 5 s, else 20 s (Square). */
    fun refreshEveryMs(inJam: Boolean): Long = if (inJam) 5_000L else 20_000L

    private val json = Json { ignoreUnknownKeys = true }

    /** A session out of social-connect's answer; null when it is not one. */
    fun parse(body: String?, requireDetails: Boolean = false): JamSession? = runCatching {
        val root = json.parseToJsonElement(body ?: return null) as? JsonObject ?: return null
        val id = root.str("session_id") ?: return null
        val token = root.str("join_session_token") ?: return null
        if (requireDetails && (id.isBlank() || token.isBlank() || root.bool("is_session_owner") == null ||
                root["session_members"] !is JsonArray)) return null
        val owner = root.str("session_owner_id")
        val members = (root["session_members"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.map { m ->
            val memberId = m.str("id").orEmpty()
            JamMember(
                id = memberId,
                name = m.str("display_name")?.takeIf { it.isNotEmpty() } ?: m.str("username").orEmpty(),
                imageUrl = m.str("image_url")?.takeIf { it.isNotEmpty() },
                owner = memberId.isNotEmpty() && memberId == owner,
                me = m.bool("is_current_user") == true,
            )
        }
        JamSession(
            id = id,
            token = token,
            members = members,
            ownedByMe = root.bool("is_session_owner") == true,
            hostDevice = (root["host_device_info"] as? JsonObject)?.str("device_name")?.takeIf { it.isNotEmpty() },
        )
    }.getOrNull()

    /**
     * A session of the account's own with nobody else in it is not a Jam to
     * show: Spotify keeps one ready for a speaker like Soloist at all times
     * (Square 7ae478f6). Unless this phone started it in this run.
     */
    fun worthShowing(session: JamSession, startedHere: String?): Boolean =
        !session.ownedByMe || session.members.size > 1 || session.id == startedHere

    fun stage(soloistPlays: Boolean, busy: Boolean, session: JamSession?): JamStage = when {
        !soloistPlays && session == null -> JamStage.UNAVAILABLE
        busy -> JamStage.BUSY
        session == null -> JamStage.IDLE
        // In a Jam with Soloist gone: no QR, no invitation; only the way out, said why (review point 8).
        !soloistPlays -> JamStage.WITHOUT_SOLOIST
        session.ownedByMe -> JamStage.HOSTING
        else -> JamStage.GUEST
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
}

/**
 * What the device says of its shuffle, for what it is worth. While a song loads its word may still be how it was before
 * our Play or our button got there, which is nobody's choice; any other word that is not what we asked for is one.
 */
internal class DeviceShuffle {
    /** What we asked for last, or what it has said since. Off at first: that is how a process is born. */
    private var on = false
    /** It was, or may have been, the other way when we asked, and has not said it is as asked yet. */
    private var late = false

    fun ask(on: Boolean) {
        late = late || on != this.on
        this.on = on
    }

    /** False for the word of before. [loading]: our Play does not play yet. [sent]: it has left. */
    fun counts(said: Boolean, loading: Boolean, sent: Boolean): Boolean {
        late = loading && said != on && (late || !sent)
        if (!late) on = said
        return !late
    }
}

/**
 * Smart Shuffle for the whole process (S7): what the listener asked for last,
 * kept from one playlist to the next, and what Soloist says it is now (for
 * the player's mark).
 */
object SoloistShuffle {
    @Volatile
    var wanted = false
    val smart = kotlinx.coroutines.flow.MutableStateFlow(false)
}

/**
 * How SoloistPlayer asks for Android's audio focus (INT-3, «Da guardare»):
 * the listener's play takes a suspended focus back; Soloist's own word that
 * it plays (a play pressed on a PC, a late state) never does, as librespot's
 * echo (LibrespotPlayer, `requestFocus(takeBack = false)`): with the focus
 * suspended (a call, navigation, the Wrapped stories) it is paused again, and
 * the focus coming back resumes it. Without a focus everything plays.
 */
class SoloistFocusGate(private val focus: SoloistFocus?) {
    /** The listener asked for play (a button, the notification, a headset, the watch). */
    fun listenerPlays(): Boolean = focus?.request(takeBack = true) != false

    /** Soloist says by itself that it plays: false when it must be paused again. */
    fun echoPlays(): Boolean = focus?.request(takeBack = false) != false

    fun paused() {
        focus?.paused()
    }
}
