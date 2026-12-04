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
    /** Spotify's DJ, a playlist only Spotify's own players (and Soloist) know how to play. */
    const val DJ_URI = "spotify:playlist:37i9dQZF1EYkqdzj48dyYq"

    /** In a queue item's metadata extras: Smart Shuffle recommended it (read by the app's queue). */
    const val RECOMMENDED_EXTRA = "soloist.recommended"

    /** Spotify's mark on a queue entry that Smart Shuffle put in (its web player reads it so). */
    const val RECOMMENDED = "enhanced_recommendation"

    /**
     * The app's list played as Spotify's own context when it is one (a
     * playlist, an album, an artist): Soloist then mixes a playlist Spotify
     * mixes (Mix, 705e9176), Smart Shuffle has a context to recommend from,
     * and Spotify's history says where the songs came from. Anything else
     * (liked songs, a search, the app's own lists) stays the app's context.
     */
    fun spotifyContext(appContext: String?): String? = appContext?.takeIf { uri ->
        uri.startsWith("spotify:playlist:") || uri.startsWith("spotify:album:") || uri.startsWith("spotify:artist:")
    }

    /** Smart Shuffle is Spotify's for playlists only (as in its app). */
    fun smartShuffleOffered(context: String?): Boolean = context?.startsWith("spotify:playlist:") == true && context != DJ_URI

    /** Whether [entry] is a song Smart Shuffle recommended. */
    fun recommended(entry: SoloistQueueEntry): Boolean =
        entry.source?.contains(RECOMMENDED) == true || entry.provider == RECOMMENDED

    /**
     * What a press of the shuffle button does with Soloist on a playlist, as
     * in Spotify: off → shuffle → Smart Shuffle → off. The button asks Media3
     * for shuffle on or off ([enabled]); asked «off» while plain shuffle is on,
     * Smart Shuffle comes first. Elsewhere (an album, the app's lists) it is
     * plain shuffle. Returns (shuffle, smart).
     */
    fun onShuffleRequest(enabled: Boolean, shuffle: Boolean, smart: Boolean, offered: Boolean): Pair<Boolean, Boolean> = when {
        enabled -> true to smart
        offered && shuffle && !smart -> true to true
        else -> false to false
    }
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

    private val tokenPattern = Regex("""socialsession[/:]([A-Za-z0-9]{8,64})""")

    /** The token in a Jam link as shared («open.spotify.com/socialsession/…»), as a URI, or scanned from a QR. */
    fun tokenIn(text: String?): String? = text?.let { tokenPattern.find(it)?.groupValues?.get(1) }

    private val json = Json { ignoreUnknownKeys = true }

    /** A session out of social-connect's answer; null when it is not one. */
    fun parse(body: String?): JamSession? = runCatching {
        val root = json.parseToJsonElement(body ?: return null) as? JsonObject ?: return null
        val id = root.str("session_id") ?: return null
        val token = root.str("join_session_token") ?: return null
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
        session.ownedByMe -> JamStage.HOSTING
        else -> JamStage.GUEST
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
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
