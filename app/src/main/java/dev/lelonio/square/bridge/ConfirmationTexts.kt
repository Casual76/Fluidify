// SPDX-License-Identifier: GPL-3.0-only
package dev.lelonio.square.bridge

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.lelonio.square.R
import dev.lelonio.square.data.AppLanguages
import dev.lelonio.square.data.TrackDto
import java.text.BreakIterator
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import retrofit2.HttpException

/**
 * What the person reads before saying yes to a write Aria asks for.
 *
 * Reads only, behind the same protections as the write itself. Whatever Spotify does not answer in
 * time is left out and the question still says what is true: a playlist's present name and the songs
 * come from Spotify or are not shown at all.
 */
internal suspend fun confirmationFor(tool: String, args: JsonObject, ctx: FluidifyBridgeContext): ConfirmationText? {
    val words = wordsIn(ctx.app, ctx.call.language)
    return when (tool) {
        "playlist_create" -> ConfirmationText(
            words.getString(R.string.aria_create_title, shown(args.text("name"), NAME_LENGTH)),
            words.getString(R.string.aria_create_detail))
        "playlist_rename" -> {
            val wanted = shown(args.text("name"), NAME_LENGTH)
            val present = readFromSpotify(args, ctx, emptyList()).name
            if (present != null) ConfirmationText(words.getString(R.string.aria_rename_title, present, wanted))
            else ConfirmationText(words.getString(R.string.aria_rename_unread_title, wanted),
                words.getString(R.string.aria_name_unread))
        }
        "playlist_append" -> {
            val uris = (args["uris"] as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.content.orEmpty() }
            val read = readFromSpotify(args, ctx, uris.take(SONGS_SHOWN))
            val count = uris.size
            val rest = count - read.songs.size - read.missing
            ConfirmationText(
                if (read.name != null) words.getQuantityString(R.plurals.aria_append_title, count, count, read.name)
                else words.getQuantityString(R.plurals.aria_append_unread_title, count, count),
                buildList {
                    if (read.name == null) add(words.getString(R.string.aria_name_unread))
                    addAll(read.songs)
                    if (read.songs.isNotEmpty() && rest > 0) add(words.getQuantityString(R.plurals.aria_more_songs, rest, rest))
                    if (read.missing > 0) add(words.getQuantityString(R.plurals.aria_missing_songs, read.missing, read.missing))
                }.joinToString("\n").ifEmpty { null })
        }
        else -> null
    }
}

/** The app's words in the language of the request, not of the phone; English for any other. */
private fun wordsIn(base: Context, language: String): Resources {
    val asked = Locale.forLanguageTag(language.replace('_', '-')).language
    val tag = asked.takeIf { code -> code.isNotEmpty() && AppLanguages.any { it.first == code } } ?: "en"
    val configuration = Configuration(base.resources.configuration)
    configuration.setLocales(LocaleList(Locale.forLanguageTag(tag)))
    return base.createConfigurationContext(configuration).resources
}

private class Read(val name: String? = null, val songs: List<String> = emptyList(), val missing: Int = 0)

/** Its own scope: a read that is too slow is no longer waited for, but a token refresh it started
 * still finishes and keeps the rotated credential. */
private val reads = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** A song Spotify says for certain it does not have, as against one not read. */
private const val MISSING = ""

private suspend fun readFromSpotify(args: JsonObject, ctx: FluidifyBridgeContext, uris: List<String>): Read {
    val late = AtomicBoolean()
    var authority: BridgeNetworkOperation? = null
    var name: String? = null
    val songs = AtomicReferenceArray<String>(uris.size)
    val job = reads.launch {
        try {
            val history = ctx.history
            val lease = history.session.value.access ?: return@launch
            val account = currentAccount(lease, args.text("account"), false)
            val generation = ctx.tokens.generation
            val operation = ctx.networkOperation ?: BridgeNetworkOperation.capture {
                if (history.session.value.access != lease || ctx.tokens.generation != generation)
                    throw BridgeFailure("account_revoked")
            }
            synchronized(late) { authority = operation }
            operation.check()
            val token = operation.token { ctx.tokens.validAccessToken(it) }
            fun admitted(): Boolean { operation.check(); return !late.get() }
            if (!admitted()) return@launch
            val api = ctx.spotifyApi(token, operation)
            if (api.me().id != account || !admitted()) return@launch
            supervisorScope {
                val playlist = args.text("playlistId")
                if (playlist.matches(PLAYLIST_ID)) launch {
                    runCatching {
                        val found = shown(api.playlist(playlist, "id,uri,name").name, NAME_LENGTH)
                        synchronized(late) { name = found }
                    }
                }
                uris.forEachIndexed { index, uri ->
                    if (uri.matches(TRACK_URI)) launch {
                        try { songs.set(index, line(api.track(uri.substringAfterLast(':')))) }
                        catch (e: HttpException) { if (e.code() == 400 || e.code() == 404) songs.set(index, MISSING) }
                        catch (_: Exception) { }
                    }
                }
            }
        } catch (_: Exception) {
            // Not read: the question says so.
        }
    }
    withTimeoutOrNull(CONFIRMATION_READ_MILLIS) { job.join() }
    late.set(true)
    val operation = synchronized(late) { authority } ?: return Read()
    return try {
        // Nothing read under a lease that has since been revoked is shown.
        operation.publish {
            val answered = (0 until songs.length()).mapNotNull(songs::get)
            Read(synchronized(late) { name }, answered.filter { it != MISSING }, answered.count { it == MISSING })
        }
    } catch (_: Exception) { Read() }
}

private fun line(track: TrackDto): String = listOf(
    shown(track.name, SONG_LENGTH),
    track.artists.joinToString(", ") { it.name }.let { if (it.isBlank()) "" else shown(it, SONG_LENGTH) },
).filter { it.isNotEmpty() }.joinToString(" · ")

private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.content.orEmpty()

/**
 * A name as it goes inside a sentence: one line, no control or direction characters, none of the
 * quotation marks the sentences close names with, cut at [limit].
 */
internal fun shown(text: String, limit: Int): String {
    val kept = StringBuilder()
    var rightToLeft = false
    text.codePoints().forEach { c ->
        when {
            Character.isWhitespace(c) || Character.isSpaceChar(c) || c == 0x85 -> kept.append(' ')
            c in QUOTES -> kept.append('\'')
            // The two joiners are format characters that emoji and Indic scripts are spelled with.
            c != 0x200C && c != 0x200D && Character.getType(c).toByte() in HIDDEN -> {}
            else -> {
                kept.appendCodePoint(c)
                val direction = Character.getDirectionality(c)
                if (direction == Character.DIRECTIONALITY_RIGHT_TO_LEFT ||
                    direction == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) rightToLeft = true
            }
        }
    }
    var name = kept.toString().replace(SPACES, " ").trim()
    if (name.length > limit) {
        val characters = BreakIterator.getCharacterInstance().apply { setText(name) }
        name = name.substring(0, characters.preceding(limit + 1)).trimEnd() + "…"
    }
    if (name.isEmpty()) return "…"
    // Isolated, so a name written right to left cannot reorder the sentence around it.
    return if (rightToLeft) "\u2068$name\u2069" else name
}

internal const val CONFIRMATION_READ_MILLIS = 3_000L
private const val NAME_LENGTH = 60
private const val SONG_LENGTH = 40
private const val SONGS_SHOWN = 3
private val SPACES = Regex(" +")
private val PLAYLIST_ID = Regex("[A-Za-z0-9]{1,100}")
private val TRACK_URI = Regex("spotify:track:[A-Za-z0-9]{1,100}")
private val QUOTES = "«»‹›“”„‟\"＂〝〞".map { it.code }.toSet()
private val HIDDEN = setOf(Character.CONTROL, Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE)
