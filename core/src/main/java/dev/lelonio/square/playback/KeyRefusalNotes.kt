package dev.lelonio.square.playback

import android.content.Context

/**
 * Whether Spotify refuses this account every audio key (C18, from Square
 * e71a746c): remembered across restarts, so a fresh start does not tell the
 * listener to wait a few minutes all over again, and forgotten as soon as a
 * song plays, on sign-out and on a change of account.
 *
 * Read from disk once and then kept in memory: it is asked about on every
 * `playing` event, and a SharedPreferences read there is a lock and a map
 * lookup on the player's looper for an answer that almost never changes.
 */
object KeyRefusalNotes {
    private const val FILE = "square_keys"
    private const val ACCOUNT_REFUSED = "account_refused"

    @Volatile private var cached: Boolean? = null

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun accountRefused(context: Context): Boolean =
        cached ?: prefs(context).getBoolean(ACCOUNT_REFUSED, false).also { cached = it }

    /** Written only when it changes. */
    fun setAccountRefused(context: Context, refused: Boolean) {
        if (accountRefused(context) == refused) return
        cached = refused
        prefs(context).edit().apply {
            if (refused) putBoolean(ACCOUNT_REFUSED, true) else remove(ACCOUNT_REFUSED)
        }.apply()
    }

    /** Sign-out or another account: what was learnt about this one goes. */
    fun forget(context: Context) {
        cached = false
        prefs(context).edit().clear().apply()
    }
}
