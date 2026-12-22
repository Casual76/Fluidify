// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.data

import android.content.Context
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * The hearts nobody has answered for yet, kept on the phone until somebody does.
 *
 * Written before the heart is sent and taken off when the account says yes or no. The app looks again while it is
 * open; closed in between it forgot, and with a fresh copy of Liked Songs the heart stayed empty over a song the
 * account had taken. Each account's own ([AccountLocalDataCoordinator.Access.namespace]), and gone when it signs out.
 */
internal class UnconfirmedLikes(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
    private val serializer = MapSerializer(String.serializer(), String.serializer())

    /** The songs of [owner], each with its title: it is what the app says if one was not taken. */
    fun of(owner: String): Map<String, String> = prefs.getString(owner, null)
        ?.let { text -> runCatching { Json.decodeFromString(serializer, text) }.getOrNull() }.orEmpty()

    fun add(owner: String, uri: String, title: String) = write(owner, of(owner) + (uri to title))

    fun remove(owner: String, uri: String) {
        val kept = of(owner)
        if (uri in kept) write(owner, kept - uri)
    }

    fun clear() = prefs.edit().clear().apply()

    private fun write(owner: String, kept: Map<String, String>) =
        if (kept.isEmpty()) prefs.edit().remove(owner).apply()
        else prefs.edit().putString(owner, Json.encodeToString(serializer, kept)).apply()

    private companion object {
        const val FILE_NAME = "unconfirmed_likes"
    }
}
